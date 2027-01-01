"""CurrentMusic 后台管理远程 MCP Server（Streamable HTTP + OAuth 2.1）。

职责划分：
  · OAuth 2.1 发现元数据（RFC 9728 Protected Resource / RFC 8414 Authorization Server）
  · 动态客户端注册（RFC 7591 DCR），写入 passport_apps（前缀 cs_mcp_）
  · 授权桥接（校验参数后 302 跳转至 /app/#/passport/authorize 复用现有登录与同意页）
  · Bearer 鉴权（强制校验 mcp.admin.* scope、可选 RFC 8707 resource 与实时管理员角色）
  · MCP Streamable HTTP（JSON-RPC 2.0）：tools/list、tools/call、resources/list、resources/read
  · 全部工具执行前再次校验 `OAuth Scope ∩ 实时 cm_permissions`，并写入 passport_events 审计
"""
from dataclasses import dataclass
import json
import logging
import os
import re
import secrets
import threading
import time
from urllib.parse import quote, urlencode, urlsplit

import cm_ai
import cm_db
import cm_lx
import cm_passport
import cm_permissions
import cm_social
import cm_status_events
import cm_traffic
import cm_usage
import cm_x_polls

log = logging.getLogger("cm.mcp")

SUPPORTED_PROTOCOLS = ("2025-11-25", "2025-06-18", "2025-03-26", "2024-11-05")
DEFAULT_PROTOCOL = "2025-06-18"
SERVER_INFO = {"name": "currentmusic-admin", "version": "1.0.0"}
SERVER_INSTRUCTIONS = (
    "CurrentMusic（流声音乐）后台管理 MCP 服务。"
    "调用工具时均受当前管理员的 OAuth 授权范围与实时后台权限双重约束。"
    "变更站内公告、CurrentMusicX 投票状态/结论、服务状态事件或用户状态前，建议先读取对应详情确认当前状态与 revision。"
    "出于安全考虑，角色权限变更、密码重置、捐赠增删及私有反馈诊断附件下载未通过 MCP 开放，请在 Web 后台手动操作。"
)
MAX_MCP_BODY = 512 * 1024
SESSION_TTL = 4 * 3600
SESSION_KEEP = 4096

_SESSION_LOCK = threading.Lock()
_SESSIONS = {}


class McpAuthError(Exception):
    def __init__(self, status, www_authenticate, message):
        super().__init__(message)
        self.status = status
        self.www_authenticate = www_authenticate
        self.message = message


class McpToolError(Exception):
    def __init__(self, message):
        super().__init__(message)


@dataclass
class AuthContext:
    user: dict
    grant: dict
    scopes: set
    perm_values: dict
    origin: str
    ip: str
    ua: str
    releases_dir: str = ""
    x_releases_dir: str = ""


@dataclass(frozen=True)
class ToolDef:
    name: str
    title: str
    description: str
    scope: str
    permission: str | None
    schema: dict
    read_only: bool
    destructive: bool
    handler: object


# ---------- OAuth 2.1 元数据与资源校验 ----------

def normalize_resource(origin, resource_path="/mcp"):
    return f"{origin.rstrip('/')}{resource_path}"


def valid_resource_targets(origin):
    base = origin.rstrip("/")
    return {f"{base}/mcp", f"{base}/cm/mcp"}


def validate_resource(origin, raw_resource):
    """校验 RFC 8707 resource 参数：空串表示未指定；指定时必须指向本站 MCP 入口。"""
    if raw_resource is None:
        return ""
    value = str(raw_resource).strip().rstrip("/")
    if not value:
        return ""
    if value not in valid_resource_targets(origin):
        raise cm_passport.PassportError("invalid_target", "resource 参数与当前 MCP 服务不匹配", 400)
    return value


def protected_resource_metadata(origin, resource_path="/mcp"):
    base = origin.rstrip("/")
    return {
        "resource": normalize_resource(base, resource_path),
        "authorization_servers": [base],
        "bearer_methods_supported": ["header"],
        "scopes_supported": list(cm_passport.MCP_OAUTH_SCOPES),
        "resource_name": "CurrentMusic Admin MCP",
        "resource_documentation": f"{base}/api-docs/reference/guide-admin-mcp-api/",
    }


def authorization_server_metadata(origin):
    base = origin.rstrip("/")
    return {
        "issuer": base,
        "authorization_endpoint": f"{base}/cm/mcp/oauth/authorize",
        "token_endpoint": f"{base}/cm/mcp/oauth/token",
        "registration_endpoint": f"{base}/cm/mcp/oauth/register",
        "revocation_endpoint": f"{base}/cm/passport/revoke",
        "response_types_supported": ["code"],
        "response_modes_supported": ["query"],
        "grant_types_supported": ["authorization_code", "refresh_token"],
        "token_endpoint_auth_methods_supported": ["none", "client_secret_basic", "client_secret_post"],
        "code_challenge_methods_supported": ["S256"],
        "scopes_supported": list(cm_passport.MCP_OAUTH_SCOPES),
    }


def www_authenticate_header(origin, resource_path="/mcp", error=None, description=None, scope=None):
    base = origin.rstrip("/")
    meta_url = f"{base}/.well-known/oauth-protected-resource{resource_path}"
    parts = [
        'realm="CurrentMusic Admin MCP"',
        f'resource_metadata="{meta_url}"',
    ]
    if error:
        parts.append(f'error="{error}"')
    if description:
        safe = "".join(ch if 0x20 <= ord(ch) <= 0x7E else "" for ch in str(description))
        safe = safe.replace("\\", "").replace('"', "'").strip()[:160]
        if safe:
            parts.append(f'error_description="{safe}"')
    if scope:
        parts.append(f'scope="{scope}"')
    return "Bearer " + ", ".join(parts)


# ---------- RFC 7591 动态客户端注册 ----------

def register_dynamic_client(body, ip, ua):
    if cm_passport.dcr_rate_limited(ip):
        raise cm_passport.PassportError("too_many_requests", "客户端注册过于频繁，请稍后再试", 429)
    if not isinstance(body, dict):
        raise cm_passport.PassportError("invalid_client_metadata", "请求体须为 JSON 对象", 400)

    raw_redirects = body.get("redirect_uris")
    if not isinstance(raw_redirects, list) or not raw_redirects:
        raise cm_passport.PassportError("invalid_redirect_uri", "redirect_uris 须为非空数组", 400)
    if len(raw_redirects) > 10:
        raise cm_passport.PassportError("invalid_redirect_uri", "redirect_uris 最多允许 10 项", 400)
    redirects = []
    for uri in raw_redirects:
        if not isinstance(uri, str) or not cm_passport.validate_mcp_redirect_uri(uri.strip()):
            raise cm_passport.PassportError(
                "invalid_redirect_uri",
                "回调地址须为 https、回环 http 或安全的桌面自定义协议，且不含通配符与 fragment",
                400,
            )
        clean = uri.strip()
        if clean not in redirects:
            redirects.append(clean)

    client_name = str(body.get("client_name") or "MCP Client").strip()[:60] or "MCP Client"
    auth_method = str(body.get("token_endpoint_auth_method") or "none").strip()
    if auth_method not in ("none", "client_secret_post", "client_secret_basic"):
        raise cm_passport.PassportError(
            "invalid_client_metadata",
            "token_endpoint_auth_method 仅支持 none、client_secret_post 或 client_secret_basic",
            400,
        )

    grant_types = body.get("grant_types")
    if grant_types is None:
        grant_types = ["authorization_code", "refresh_token"]
    elif not isinstance(grant_types, list) or not grant_types:
        raise cm_passport.PassportError("invalid_client_metadata", "grant_types 须为非空数组", 400)
    allowed_grants = {"authorization_code", "refresh_token"}
    if any(not isinstance(g, str) or g not in allowed_grants for g in grant_types) or "authorization_code" not in grant_types:
        raise cm_passport.PassportError(
            "invalid_client_metadata",
            "grant_types 须包含 authorization_code 且仅支持 authorization_code、refresh_token",
            400,
        )
    grant_types = list(dict.fromkeys(grant_types))

    response_types = body.get("response_types")
    if response_types is None:
        response_types = ["code"]
    elif not isinstance(response_types, list) or not response_types:
        raise cm_passport.PassportError("invalid_client_metadata", "response_types 须为非空数组", 400)
    if any(r != "code" for r in response_types):
        raise cm_passport.PassportError("invalid_client_metadata", "response_types 仅支持 code", 400)
    response_types = ["code"]

    raw_scope = str(body.get("scope") or "").strip()
    if raw_scope:
        scope = cm_passport.parse_scope(raw_scope, allowed=cm_passport.MCP_OAUTH_SCOPES)
    else:
        scope = cm_passport.MCP_DEFAULT_SCOPE

    client_id = cm_passport.new_mcp_client_id()
    client_secret = "" if auth_method == "none" else cm_passport.new_client_secret()
    issued_at = cm_passport.now()

    cm_db.passport_app_create(
        client_id,
        client_name,
        cm_passport.hash_token(client_secret) if client_secret else "",
        redirects,
        scope,
        owner_uid=0,
        homepage=str(body.get("client_uri") or "")[:300],
        logo=str(body.get("logo_uri") or "")[:300],
        first_party=0,
    )
    cm_db.passport_event(
        "mcp.dcr",
        client_id,
        0,
        ip,
        ua,
        f"name={client_name} auth={auth_method}",
    )

    resp = {
        "client_id": client_id,
        "client_id_issued_at": issued_at,
        "client_name": client_name,
        "redirect_uris": redirects,
        "grant_types": grant_types,
        "response_types": response_types,
        "token_endpoint_auth_method": auth_method,
        "scope": scope,
    }
    if client_secret:
        resp["client_secret"] = client_secret
        resp["client_secret_expires_at"] = 0
    return 201, resp


# ---------- 授权桥接 ----------

def authorize_redirect_url(origin, query):
    """校验 /mcp/oauth/authorize 请求参数并返回 /app/#/passport/authorize 跳转地址。"""
    response_type = str(query.get("response_type") or "code").strip()
    if response_type != "code":
        raise cm_passport.PassportError("unsupported_response_type", "response_type 仅支持 code", 400)

    client_id = str(query.get("client_id") or "").strip()
    app = cm_db.passport_app_get(client_id)
    if not app or app["disabled"]:
        raise cm_passport.PassportError("invalid_client", "应用不存在或已停用", 400)

    redirect_uri = str(query.get("redirect_uri") or "").strip()
    redirects = json.loads(app["redirects"] or "[]")
    if not cm_passport.redirect_match(redirects, redirect_uri, allow_loopback_port=True):
        raise cm_passport.PassportError("invalid_request", "redirect_uri 与登记的回调地址不一致", 400)

    challenge, method_c = cm_passport.check_code_challenge(
        str(query.get("code_challenge") or ""),
        query.get("code_challenge_method") or "S256",
    )
    if not challenge or method_c != "S256":
        raise cm_passport.PassportError("invalid_request", "后台管理 MCP 授权必须使用 S256 PKCE", 400)

    resource = validate_resource(origin, query.get("resource"))
    raw_scope = str(query.get("scope") or "").strip()
    if raw_scope:
        scope = cm_passport.parse_scope(raw_scope, app_scopes=app["scopes"])
        if not cm_passport.has_mcp_admin_scope(scope):
            raise cm_passport.PassportError("invalid_scope", "至少需要申请一项 mcp.admin.* 后台权限", 400)
    else:
        scope = cm_passport.mcp_default_scope(app["scopes"])

    params = {
        "response_type": "code",
        "client_id": client_id,
        "redirect_uri": redirect_uri,
        "scope": scope,
        "code_challenge": challenge,
        "code_challenge_method": method_c,
    }
    state = str(query.get("state") or "")[:200]
    if state:
        params["state"] = state
    if resource:
        params["resource"] = resource
    return f"{origin.rstrip('/')}/app/#/passport/authorize?{urlencode(params, quote_via=quote)}"


# ---------- Bearer 鉴权 ----------

def authenticate_bearer(handler, origin, resource_path="/mcp"):
    auth = handler.headers.get("Authorization", "")
    token = auth[7:].strip() if auth.startswith("Bearer ") else ""
    if not token:
        raise McpAuthError(
            401,
            www_authenticate_header(origin, resource_path),
            "需要 CurrentStation OAuth Bearer 令牌",
        )
    grant = cm_db.passport_grant_by_access(cm_passport.hash_token(token))
    if not grant or grant["access_expires"] < cm_passport.now():
        raise McpAuthError(
            401,
            www_authenticate_header(origin, resource_path, error="invalid_token", description="Invalid or expired access token"),
            "访问令牌无效或已过期",
        )
    if not grant["uid"]:
        raise McpAuthError(
            401,
            www_authenticate_header(origin, resource_path, error="invalid_token", description="Admin user token required"),
            "需要管理员用户授权令牌",
        )
    if not cm_passport.has_mcp_admin_scope(grant["scope"]):
        raise McpAuthError(
            401,
            www_authenticate_header(
                origin, resource_path,
                error="insufficient_scope",
                description="Missing mcp.admin scope",
                scope="mcp.admin.read",
            ),
            "令牌不包含后台管理 MCP 权限（mcp.admin.*）",
        )
    grant_resource = (grant.get("resource") or "").strip().rstrip("/")
    if grant_resource and grant_resource not in valid_resource_targets(origin):
        raise McpAuthError(
            401,
            www_authenticate_header(origin, resource_path, error="invalid_token", description="Token audience mismatch"),
            "令牌受众与当前 MCP 服务不匹配",
        )
    user = cm_db.get_user(grant["uid"])
    if not user or user.get("disabled") or cm_permissions.role_rank(user) < 0:
        cm_db.passport_grant_revoke(gid=grant["id"])
        raise McpAuthError(
            401,
            www_authenticate_header(origin, resource_path, error="invalid_token", description="Admin privileges revoked"),
            "账号已停用或不再具备管理员权限，授权已撤销",
        )
    cm_db.passport_grant_touch(grant["id"])
    perm_values = cm_permissions.overrides(user["id"]) if cm_permissions.role_rank(user) == 0 else {}
    return AuthContext(
        user=user,
        grant=grant,
        scopes=set(cm_passport.scope_names(grant["scope"])),
        perm_values=perm_values,
        origin=origin.rstrip("/"),
        ip="",
        ua=handler.headers.get("User-Agent", ""),
    )


# ---------- 内部会话管理 ----------

def _new_session(uid, grant_id, protocol):
    sid = secrets.token_urlsafe(24)
    now_t = time.time()
    with _SESSION_LOCK:
        if len(_SESSIONS) >= SESSION_KEEP:
            expired = [k for k, v in _SESSIONS.items() if now_t - v["last_seen"] > SESSION_TTL]
            for k in expired:
                _SESSIONS.pop(k, None)
            if len(_SESSIONS) >= SESSION_KEEP:
                for k in sorted(_SESSIONS, key=lambda key: _SESSIONS[key]["last_seen"])[: SESSION_KEEP // 2]:
                    _SESSIONS.pop(k, None)
        _SESSIONS[sid] = {"uid": uid, "grant_id": grant_id, "protocol": protocol, "last_seen": now_t}
    return sid


def _touch_session(sid, uid, grant_id):
    if not sid:
        return None
    now_t = time.time()
    with _SESSION_LOCK:
        rec = _SESSIONS.get(sid)
        if not rec or rec["uid"] != uid or rec["grant_id"] != grant_id:
            return None
        if now_t - rec["last_seen"] > SESSION_TTL:
            _SESSIONS.pop(sid, None)
            return None
        rec["last_seen"] = now_t
        return rec["protocol"]


def _delete_session(sid, uid, grant_id):
    if not sid:
        return False
    with _SESSION_LOCK:
        rec = _SESSIONS.get(sid)
        if rec and rec["uid"] == uid and rec["grant_id"] == grant_id:
            _SESSIONS.pop(sid, None)
            return True
    return False


# ---------- 校验与辅助函数 ----------

def _require_int(args, key, minimum=1, maximum=2**53 - 1, default=None):
    if key not in args or args[key] is None:
        if default is not None:
            return default
        raise McpToolError(f"缺少整数参数：{key}")
    val = args[key]
    if type(val) is not int or not (minimum <= val <= maximum):
        raise McpToolError(f"参数 {key} 须为 {minimum} 至 {maximum} 的整数")
    return val


def _require_bool(args, key, default=None):
    if key not in args or args[key] is None:
        if default is not None:
            return default
        raise McpToolError(f"缺少布尔参数：{key}")
    val = args[key]
    if type(val) is not bool:
        raise McpToolError(f"参数 {key} 须为布尔值")
    return val


def _opt_str(args, key, default="", max_len=4000):
    val = args.get(key, default)
    if val is None:
        return default
    if not isinstance(val, str):
        raise McpToolError(f"参数 {key} 须为字符串")
    return val.strip()[:max_len]


def _ann_writable(user, aid):
    a = cm_db.ann_get(aid)
    if not a:
        raise McpToolError("公告不存在")
    if not (user.get("is_super") or a["user_id"] == user["id"]):
        raise McpToolError("只能管理自己发布的公告")
    return a


def _ann_payload(args):
    title = _opt_str(args, "title", max_len=100)
    body = _opt_str(args, "body", max_len=4000)
    link = _opt_str(args, "link", max_len=500)
    if not title:
        raise McpToolError("请填写公告标题")
    if len(title) > 60:
        raise McpToolError("标题过长（最多 60 字）")
    if link and not re.match(r"^https?://", link):
        raise McpToolError("链接需以 http:// 或 https:// 开头")
    pinned = _require_bool(args, "pinned", default=False)
    return title, body, link, 1 if pinned else 0


def _load_release_json(fp):
    try:
        if fp and os.path.isfile(fp):
            with open(fp, "r", encoding="utf-8") as f:
                return json.load(f)
    except (OSError, ValueError):
        pass
    return {}


def _clients_snapshot(releases_dir, x_releases_dir):
    cur = _load_release_json(os.path.join(releases_dir, "latest.json") if releases_dir else "")
    cmx = _load_release_json(os.path.join(x_releases_dir, "latest.json") if x_releases_dir else "")
    cur_file = os.path.basename(cur.get("fileName") or "")
    cur["mirrored"] = bool(cur_file and releases_dir and os.path.isfile(os.path.join(releases_dir, cur_file)))
    cur["downloadPath"] = "/download/latest"

    xapk = dict(cmx.get("apk") or {})
    x_file = os.path.basename(xapk.get("fileName") or "")
    xapk["mirrored"] = bool(x_file and x_releases_dir and os.path.isfile(os.path.join(x_releases_dir, x_file)))
    cmx["apk"] = xapk
    cmx["mirrored"] = xapk["mirrored"]
    cmx["downloadPath"] = "/x/download/latest"
    hist = []
    for h in (cmx.get("history") or [])[:12]:
        h = dict(h)
        hf = os.path.basename(h.get("apkName") or "")
        h["mirrored"] = bool(hf and x_releases_dir and os.path.isfile(os.path.join(x_releases_dir, hf)))
        hist.append(h)
    cmx["history"] = hist
    return {"generatedAt": int(time.time()), "current": cur, "cmx": cmx}


def _overview_snapshot(releases_dir):
    out = cm_db.admin_overview()
    rel = _load_release_json(os.path.join(releases_dir, "latest.json") if releases_dir else "")
    if rel:
        out["release"] = {
            "version": rel.get("version"),
            "versionCode": rel.get("versionCode"),
            "publishedAt": rel.get("publishedAt"),
            "size": rel.get("size"),
        }
    return out


def _announcements_snapshot(ctx, include_removed=True, limit=50):
    u = ctx.user
    is_super = bool(u.get("is_super"))
    is_owner = bool(u.get("is_owner"))
    can_write = cm_permissions.allowed(u, "announcements.write", ctx.perm_values)
    items = []
    for a in cm_db.ann_list(include_removed=include_removed, limit=limit):
        items.append({
            "id": a["id"],
            "title": a["title"],
            "body": a["body"],
            "link": a["link"],
            "pinned": bool(a["pinned"]),
            "removed": bool(a["removed"]),
            "createdAt": a["createdAt"],
            "updatedAt": a["updatedAt"],
            "authorId": a["user_id"],
            "author": a.get("author_nickname") or a.get("author_username") or "",
            "canEdit": can_write and (is_super or a["user_id"] == u["id"]),
        })
    return {"items": items, "count": len(items), "isSuper": is_super, "isOwner": is_owner}


def _status_tool_visible(ctx):
    return (
        cm_permissions.allowed(ctx.user, "status.draft", ctx.perm_values)
        or cm_permissions.allowed(ctx.user, "status.publish", ctx.perm_values)
    )


def _tool_permitted(ctx, tool):
    if tool.scope not in ctx.scopes:
        return False
    if tool.permission is None:
        return cm_permissions.role_rank(ctx.user) >= 0
    if tool.permission == "status.draft_or_publish":
        return _status_tool_visible(ctx)
    return cm_permissions.allowed(ctx.user, tool.permission, ctx.perm_values)


# ---------- 工具处理器 ----------

def _t_admin_get_me(ctx, _args):
    staff = cm_permissions.for_staff(ctx.user)
    return {
        "user": {
            "id": ctx.user["id"],
            "username": ctx.user.get("username") or "",
            "nickname": ctx.user.get("nickname") or "",
            "role": staff["role"],
            "canManagePolicy": staff["canManage"],
        },
        "effectiveAdminPermissions": staff["permissions"],
        "oauthClientId": ctx.grant["app_key"],
        "oauthScopes": sorted(ctx.scopes),
    }


def _t_admin_get_overview(ctx, _args):
    return _overview_snapshot(ctx.releases_dir)


def _t_admin_get_usage(_ctx, _args):
    return cm_usage.snapshot()


def _t_admin_get_traffic(_ctx, _args):
    return cm_traffic.snapshot(os.environ.get("CM_TRAFFIC_LOG", ""))


def _t_admin_get_clients(ctx, _args):
    return _clients_snapshot(ctx.releases_dir, ctx.x_releases_dir)


def _t_announcements_list(ctx, args):
    include_removed = _require_bool(args, "includeRemoved", default=True)
    limit = _require_int(args, "limit", 1, 200, default=50)
    return _announcements_snapshot(ctx, include_removed=include_removed, limit=limit)


def _t_announcement_create(ctx, args):
    title, body, link, pinned = _ann_payload(args)
    aid = cm_db.ann_create(ctx.user["id"], title, body, link, pinned)
    log.info("MCP 公告发布 user=%s id=%s", ctx.user["id"], aid)
    a = cm_db.ann_get(aid)
    return {
        "ok": True,
        "id": aid,
        "announcement": {
            "id": a["id"],
            "title": a["title"],
            "body": a["body"],
            "link": a["link"],
            "pinned": bool(a["pinned"]),
            "removed": bool(a["removed"]),
            "createdAt": a["createdAt"],
            "updatedAt": a["updatedAt"],
        },
    }


def _t_announcement_update(ctx, args):
    aid = _require_int(args, "id", 1)
    a = _ann_writable(ctx.user, aid)
    merged = {
        "title": args.get("title", a["title"]),
        "body": args.get("body", a["body"]),
        "link": args.get("link", a["link"]),
        "pinned": args.get("pinned", bool(a["pinned"])),
    }
    title, body, link, pinned = _ann_payload(merged)
    cm_db.ann_update(a["id"], title=title, body=body, link=link, pinned=pinned)
    updated = cm_db.ann_get(a["id"])
    return {
        "ok": True,
        "announcement": {
            "id": updated["id"],
            "title": updated["title"],
            "body": updated["body"],
            "link": updated["link"],
            "pinned": bool(updated["pinned"]),
            "removed": bool(updated["removed"]),
            "updatedAt": updated["updatedAt"],
        },
    }


def _t_announcement_set_pinned(ctx, args):
    aid = _require_int(args, "id", 1)
    a = _ann_writable(ctx.user, aid)
    pinned = _require_bool(args, "pinned")
    cm_db.ann_update(a["id"], pinned=pinned)
    return {"ok": True, "id": aid, "pinned": pinned}


def _t_announcement_remove(ctx, args):
    aid = _require_int(args, "id", 1)
    a = _ann_writable(ctx.user, aid)
    cm_db.ann_update(a["id"], removed=1)
    return {"ok": True, "id": aid, "removed": True}


def _t_announcement_restore(ctx, args):
    aid = _require_int(args, "id", 1)
    a = _ann_writable(ctx.user, aid)
    cm_db.ann_update(a["id"], removed=0)
    return {"ok": True, "id": aid, "removed": False}


def _t_polls_list(_ctx, args):
    return cm_x_polls.admin_list_polls(
        _opt_str(args, "status", "all", 20),
        _opt_str(args, "channel", "all", 20),
        _opt_str(args, "decision", "all", 20),
        _opt_str(args, "query", "", 100),
        _require_int(args, "limit", 1, 100, default=30),
        _require_int(args, "offset", 0, 100000, default=0),
    )


def _t_poll_get(_ctx, args):
    return cm_x_polls.admin_get_poll(_require_int(args, "pollId", 1))


def _t_poll_list_votes(_ctx, args):
    return cm_x_polls.admin_list_votes(
        _require_int(args, "pollId", 1),
        _opt_str(args, "vote", "all", 20),
        _require_int(args, "limit", 1, 100, default=50),
        _require_int(args, "offset", 0, 100000, default=0),
    )


def _t_poll_list_records(_ctx, args):
    poll_id = _require_int(args, "pollId", 1) if args.get("pollId") is not None else None
    user_id = _require_int(args, "userId", 1) if args.get("userId") is not None else None
    before = _require_int(args, "before", 1, 2**63 - 1, default=2**63 - 1)
    limit = _require_int(args, "limit", 1, 100, default=50)
    return cm_x_polls.admin_list_records(poll_id, _opt_str(args, "action", "all", 20), user_id, before, limit)


def _t_poll_create(ctx, args):
    return cm_x_polls.admin_create_poll(ctx.user["id"], args)


def _t_poll_update(ctx, args):
    poll_id = _require_int(args, "pollId", 1)
    payload = {k: v for k, v in args.items() if k != "pollId"}
    return cm_x_polls.admin_update_poll(ctx.user["id"], poll_id, payload)


def _t_poll_set_status(ctx, args):
    poll_id = _require_int(args, "pollId", 1)
    payload = {k: v for k, v in args.items() if k != "pollId"}
    return cm_x_polls.admin_set_status(ctx.user["id"], poll_id, payload)


def _t_poll_set_decision(ctx, args):
    poll_id = _require_int(args, "pollId", 1)
    payload = {k: v for k, v in args.items() if k != "pollId"}
    return cm_x_polls.admin_set_decision(ctx.user["id"], poll_id, payload)


def _t_status_events_list(_ctx, args):
    visibility = _opt_str(args, "visibility", "all", 20)
    before = _require_int(args, "before", 1, 2**63 - 1, default=2**63 - 1)
    return cm_status_events.list_events(visibility, before)


def _t_status_event_get(_ctx, args):
    return cm_status_events.get_event(_require_int(args, "eventId", 1))


def _t_status_event_create_draft(ctx, args):
    return cm_status_events.create_draft(ctx.user["id"], args)


def _t_status_event_manage(ctx, args):
    event_id = _require_int(args, "eventId", 1)
    action = _opt_str(args, "action", "", 20)
    if action not in ("edit", "publish", "update", "delete", "restore"):
        raise McpToolError("action 仅支持 edit、publish、update、delete 或 restore")
    payload = {k: v for k, v in args.items() if k not in ("eventId", "action")}
    return cm_status_events.change_event(ctx.user["id"], event_id, action, payload)


def _t_users_list(_ctx, args):
    query = _opt_str(args, "query", "", 100)
    limit = _require_int(args, "limit", 1, 100, default=20)
    offset = _require_int(args, "offset", 0, 100000, default=0)
    sort = _opt_str(args, "sort", "reg", 20)
    return cm_db.admin_list_users(query, limit, offset, sort)


def _t_sessions_list(_ctx, args):
    limit = _require_int(args, "limit", 1, 100, default=100)
    return {"sessions": cm_db.admin_all_sessions(limit)}


def _t_donations_list(_ctx, args):
    query = _opt_str(args, "query", "", 100)
    limit = _require_int(args, "limit", 1, 100, default=20)
    offset = _require_int(args, "offset", 0, 100000, default=0)
    sort = _opt_str(args, "sort", "recent", 20)
    return cm_db.admin_list_donations(query, limit, offset, sort)


def _t_passport_audit_events(_ctx, args):
    limit = _require_int(args, "limit", 1, 500, default=100)
    uid = _require_int(args, "uid", 0, 2**53 - 1, default=0)
    app_key = _opt_str(args, "appKey", "", 64)
    return {"events": cm_db.passport_events(limit, uid=uid, app_key=app_key)}


def _t_user_set_title(ctx, args):
    uid = _require_int(args, "userId", 1)
    title = args.get("title", "")
    if not isinstance(title, str):
        raise McpToolError("title 须为字符串")
    return cm_permissions.mutate_user(ctx.user["id"], uid, "title", {"title": title})


def _t_user_set_progression(ctx, args):
    uid = _require_int(args, "userId", 1)
    points = _require_int(args, "points", 0)
    level = _require_int(args, "level", 1)
    return cm_permissions.mutate_user(ctx.user["id"], uid, "progression", {"points": points, "level": level})


def _t_user_kick_sessions(ctx, args):
    uid = _require_int(args, "userId", 1)
    return cm_permissions.mutate_user(ctx.user["id"], uid, "kick", {})


def _t_user_set_disabled(ctx, args):
    uid = _require_int(args, "userId", 1)
    disabled = _require_bool(args, "disabled")
    return cm_permissions.mutate_user(ctx.user["id"], uid, "disable", {"on": disabled})


def _t_social_reports_list(ctx, args):
    status = _opt_str(args, "status", "pending", 20)
    before = _require_int(args, "before", 0, 2**63 - 1, default=0)
    return cm_social.review_reports(
        "GET",
        "/admin/social/reports",
        {"status": status, "before": str(before)},
        None,
        ctx.user["id"],
    )


def _t_social_report_review(ctx, args):
    rid = _require_int(args, "reportId", 1)
    status = _opt_str(args, "status", "", 20)
    return cm_social.review_reports(
        "PUT",
        f"/admin/social/reports/{rid}",
        {},
        {"status": status},
        ctx.user["id"],
    )


def _t_ai_status_get(_ctx, _args):
    return cm_ai.admin_status()


def _t_ai_history_list(_ctx, args):
    uid = _require_int(args, "userId", 1, 2**63 - 1) if args.get("userId") is not None else None
    before = _require_int(args, "before", 1, 2**63 - 1) if args.get("before") is not None else None
    scope = _opt_str(args, "scope", "", 20)
    limit = _require_int(args, "limit", 1, 50, default=20)
    if scope not in ("", "chat", "player"):
        raise McpToolError("scope 仅支持 ''、chat 或 player")
    result = cm_ai.admin_history(uid=uid, scope=scope, before=before, limit=limit)
    if result is None:
        raise McpToolError("用户不存在")
    return result


def _t_ai_settings_update(_ctx, args):
    enabled = _require_bool(args, "enabled")
    effort = _opt_str(args, "effort", "", 20)
    if effort not in cm_ai.ZAI_EFFORTS:
        raise McpToolError(f"effort 仅支持：{', '.join(cm_ai.ZAI_EFFORTS)}")
    cm_db.set_ai_settings(enabled, effort)
    return cm_ai.admin_status()


def _t_ai_provider_test(_ctx, args):
    provider = _opt_str(args, "provider", "", 20)
    if provider not in ("zai", "deepseek"):
        raise McpToolError("provider 仅支持 zai 或 deepseek")
    return cm_ai.probe_provider(provider)


def _t_lx_shared_tokens_list(_ctx, _args):
    return {"items": cm_db.lx_shared_token_list()}


def _t_lx_shared_token_manage(ctx, args):
    action = _opt_str(args, "action", "", 20)
    if action == "create":
        label = _opt_str(args, "label", "", 120)
        expires_at = _require_int(args, "expiresAt", 0, 4102444800, default=0)
        days = args.get("days", 0)
        if isinstance(days, bool) or not isinstance(days, (int, float)) or days < 0:
            raise McpToolError("days 须为非负数字")
        if days > 0:
            expires_at = int(time.time() + days * 86400)
        if expires_at and expires_at <= time.time():
            raise McpToolError("到期时间必须晚于当前时间")
        token = cm_db.lx_shared_token_issue(ctx.user["id"], ctx.user["id"], label=label, expires_at=expires_at)
        api_base = cm_lx.normalize_api_base(ctx.origin + "/cm") if hasattr(cm_lx, "normalize_api_base") else f"{ctx.origin}/cm"
        return {
            "ok": True,
            "token": token,
            "sourceUrl": f"{api_base}/lx/source.js?token={token}",
            "expiresAt": expires_at,
        }
    if action in ("revoke", "delete"):
        token_id = _require_int(args, "id", 1)
        ok = cm_db.lx_shared_token_revoke(token_id) if action == "revoke" else cm_db.lx_shared_token_delete(token_id)
        if not ok:
            raise McpToolError("令牌不存在或已撤销")
        return {"ok": True, "id": token_id, "action": action}
    raise McpToolError("action 仅支持 create、revoke 或 delete")


def _t_system_cache_clear(ctx, args):
    scope = _opt_str(args, "scope", "aux", 10)
    if scope not in ("aux", "all"):
        raise McpToolError("scope 仅支持 aux 或 all")
    conn = cm_db.connect()
    try:
        if scope == "all":
            cur = conn.execute("DELETE FROM cache")
        else:
            cur = conn.execute(
                "DELETE FROM cache WHERE k LIKE 'lyric:%' OR k LIKE 'comments:%'"
                " OR k LIKE 'cfloor:%' OR k LIKE 'cc:%' OR k LIKE 'detail:%'"
                " OR k LIKE 'daily:%' OR k LIKE 'hot:%' OR k LIKE 'foryou:%'"
                " OR k LIKE 'ncmpl:%'"
            )
        conn.commit()
        cleared = cur.rowcount
    finally:
        conn.close()
    log.info("MCP 管理员 %s 清理缓存 scope=%s 共 %s 条", ctx.user.get("username"), scope, cleared)
    return {"ok": True, "scope": scope, "cleared": cleared}


# ---------- 工具注册表 ----------

def _obj_schema(properties=None, required=None):
    schema = {"type": "object", "properties": properties or {}, "additionalProperties": False}
    if required:
        schema["required"] = list(required)
    return schema


TOOLS = (
    # 身份与概览
    ToolDef("admin_get_me", "查看当前管理员身份", "返回当前授权管理员角色、有效后台权限与本次 OAuth Scope。",
            "mcp.admin.read", None, _obj_schema(), True, False, _t_admin_get_me),
    ToolDef("admin_get_overview", "查看运营概览", "查看站点用户总数、注册趋势、播放趋势、角色分布与用户来源分布。",
            "mcp.admin.read", "overview.read", _obj_schema(), True, False, _t_admin_get_overview),
    ToolDef("admin_get_usage", "查看 API 与平台流量", "查看年/月/周/日维度的 API 调用量与各平台歌曲流量聚合。",
            "mcp.admin.read", "overview.read", _obj_schema(), True, False, _t_admin_get_usage),
    ToolDef("admin_get_traffic", "查看出站流量快照", "读取站点 Nginx 出站流量统计（未配置 CM_TRAFFIC_LOG 时返回 available=false）。",
            "mcp.admin.read", "overview.read", _obj_schema(), True, False, _t_admin_get_traffic),
    ToolDef("admin_get_clients", "查看客户端版本状态", "查看 CurrentMusic 与 CurrentMusicX 的最新版本、镜像状态与历史发布。",
            "mcp.admin.read", "clients.read", _obj_schema(), True, False, _t_admin_get_clients),

    # 公告管理
    ToolDef("announcements_list", "列出站内公告", "查看全部站内客户端公告（可选含已下线），含置顶、作者与 canEdit 权限标记。",
            "mcp.admin.read", "announcements.read", _obj_schema({
                "includeRemoved": {"type": "boolean", "description": "是否包含已移除公告，默认 true"},
                "limit": {"type": "integer", "minimum": 1, "maximum": 200, "description": "返回条数上限，默认 50"},
            }), True, False, _t_announcements_list),
    ToolDef("announcement_create", "发布站内公告", "发布新的站内客户端弹窗公告（标题必填，正文支持 Markdown）。",
            "mcp.admin.announcements", "announcements.write", _obj_schema({
                "title": {"type": "string", "minLength": 1, "maxLength": 60, "description": "公告标题（最多 60 字）"},
                "body": {"type": "string", "maxLength": 4000, "description": "公告正文（支持 Markdown，最多 4000 字）"},
                "link": {"type": "string", "maxLength": 500, "description": "可选详情链接（须以 http:// 或 https:// 开头）"},
                "pinned": {"type": "boolean", "description": "是否置顶，默认 false"},
            }, ["title"]), False, False, _t_announcement_create),
    ToolDef("announcement_update", "编辑站内公告", "编辑已有公告（普通管理员仅限自己发布的，超管/站长可编辑全部）。",
            "mcp.admin.announcements", "announcements.write", _obj_schema({
                "id": {"type": "integer", "minimum": 1, "description": "公告 ID"},
                "title": {"type": "string", "minLength": 1, "maxLength": 60, "description": "新标题（留空保留原值）"},
                "body": {"type": "string", "maxLength": 4000, "description": "新正文（不传保留原值）"},
                "link": {"type": "string", "maxLength": 500, "description": "新链接（传空串清空，不传保留原值）"},
                "pinned": {"type": "boolean", "description": "是否置顶（不传保留原值）"},
            }, ["id"]), False, False, _t_announcement_update),
    ToolDef("announcement_set_pinned", "置顶/取消置顶公告", "设置指定公告的置顶状态。",
            "mcp.admin.announcements", "announcements.write", _obj_schema({
                "id": {"type": "integer", "minimum": 1, "description": "公告 ID"},
                "pinned": {"type": "boolean", "description": "true 为置顶，false 为取消置顶"},
            }, ["id", "pinned"]), False, False, _t_announcement_set_pinned),
    ToolDef("announcement_remove", "下线站内公告", "软删除指定公告（公开接口不再下发，可用 announcement_restore 恢复）。",
            "mcp.admin.announcements", "announcements.write", _obj_schema({
                "id": {"type": "integer", "minimum": 1, "description": "公告 ID"},
            }, ["id"]), False, True, _t_announcement_remove),
    ToolDef("announcement_restore", "恢复站内公告", "恢复已软删除的站内公告。",
            "mcp.admin.announcements", "announcements.write", _obj_schema({
                "id": {"type": "integer", "minimum": 1, "description": "公告 ID"},
            }, ["id"]), False, False, _t_announcement_restore),

    # CurrentMusicX 新功能投票
    ToolDef("polls_list", "列出新功能投票", "筛选与分页查询 CurrentMusicX 新功能投票列表及总览统计。",
            "mcp.admin.read", "x_polls.read", _obj_schema({
                "status": {"type": "string", "enum": ["all", "draft", "active", "closed", "archived"]},
                "channel": {"type": "string", "enum": ["all", "ci", "stable"]},
                "decision": {"type": "string", "enum": ["all", "pending", "adopted", "removed", "iterating"]},
                "query": {"type": "string", "maxLength": 100, "description": "按标题、featureKey 或简介搜索"},
                "limit": {"type": "integer", "minimum": 1, "maximum": 100},
                "offset": {"type": "integer", "minimum": 0},
            }), True, False, _t_polls_list),
    ToolDef("poll_get", "查看投票详情", "获取单条 CurrentMusicX 新功能投票详情，含票数、revision、版本分布与管理日志。",
            "mcp.admin.read", "x_polls.read", _obj_schema({
                "pollId": {"type": "integer", "minimum": 1},
            }, ["pollId"]), True, False, _t_poll_get),
    ToolDef("poll_list_votes", "查看投票明细", "查看指定投票的当前有效票与用户留言。",
            "mcp.admin.read", "x_polls.read", _obj_schema({
                "pollId": {"type": "integer", "minimum": 1},
                "vote": {"type": "string", "enum": ["all", "like", "dislike"]},
                "limit": {"type": "integer", "minimum": 1, "maximum": 100},
                "offset": {"type": "integer", "minimum": 0},
            }, ["pollId"]), True, False, _t_poll_list_votes),
    ToolDef("poll_list_records", "查看投票流水", "查看全局或指定投票的完整投票/改票/撤回历史流水（游标分页）。",
            "mcp.admin.read", "x_polls.read", _obj_schema({
                "pollId": {"type": "integer", "minimum": 1},
                "action": {"type": "string", "enum": ["all", "vote", "change", "withdraw"]},
                "userId": {"type": "integer", "minimum": 1},
                "before": {"type": "integer", "minimum": 1},
                "limit": {"type": "integer", "minimum": 1, "maximum": 100},
            }), True, False, _t_poll_list_records),
    ToolDef("poll_create", "创建新功能投票", "创建 CurrentMusicX 新功能投票（status 仅支持 draft 或 active）。",
            "mcp.admin.polls", "x_polls.write", _obj_schema({
                "title": {"type": "string", "minLength": 1, "maxLength": 80},
                "summary": {"type": "string", "maxLength": 600},
                "detail": {"type": "string", "maxLength": 4000},
                "featureKey": {"type": "string", "maxLength": 64},
                "channel": {"type": "string", "enum": ["ci", "stable", "all"]},
                "minVersion": {"type": "string", "maxLength": 64},
                "status": {"type": "string", "enum": ["draft", "active"]},
                "pinned": {"type": "boolean"},
                "startsAt": {"type": "integer", "minimum": 0},
                "endsAt": {"type": ["integer", "null"], "minimum": 1},
            }, ["title"]), False, False, _t_poll_create),
    ToolDef("poll_update", "编辑新功能投票", "编辑投票元数据（需先通过 poll_get 获取当前 revision 乐观锁版本号）。",
            "mcp.admin.polls", "x_polls.write", _obj_schema({
                "pollId": {"type": "integer", "minimum": 1},
                "revision": {"type": "integer", "minimum": 1},
                "title": {"type": "string", "minLength": 1, "maxLength": 80},
                "summary": {"type": "string", "maxLength": 600},
                "detail": {"type": "string", "maxLength": 4000},
                "featureKey": {"type": "string", "maxLength": 64},
                "channel": {"type": "string", "enum": ["ci", "stable", "all"]},
                "minVersion": {"type": "string", "maxLength": 64},
                "pinned": {"type": "boolean"},
                "startsAt": {"type": "integer", "minimum": 0},
                "endsAt": {"type": ["integer", "null"], "minimum": 1},
            }, ["pollId", "revision", "title"]), False, False, _t_poll_update),
    ToolDef("poll_set_status", "切换投票状态", "变更投票状态为 draft/active/closed/archived（需 revision）。",
            "mcp.admin.polls", "x_polls.write", _obj_schema({
                "pollId": {"type": "integer", "minimum": 1},
                "revision": {"type": "integer", "minimum": 1},
                "status": {"type": "string", "enum": ["draft", "active", "closed", "archived"]},
                "note": {"type": "string", "maxLength": 500},
            }, ["pollId", "revision", "status"]), False, False, _t_poll_set_status),
    ToolDef("poll_set_decision", "记录投票采纳结论", "记录功能采纳结论（pending/adopted/removed/iterating），可选同时结票 closePoll。",
            "mcp.admin.polls", "x_polls.write", _obj_schema({
                "pollId": {"type": "integer", "minimum": 1},
                "revision": {"type": "integer", "minimum": 1},
                "decision": {"type": "string", "enum": ["pending", "adopted", "removed", "iterating"]},
                "decisionNote": {"type": "string", "maxLength": 1000},
                "closePoll": {"type": "boolean"},
            }, ["pollId", "revision", "decision"]), False, False, _t_poll_set_decision),

    # 服务状态事件
    ToolDef("status_events_list", "列出服务状态事件", "按发布状态查询服务故障与计划维护事件。",
            "mcp.admin.read", "status.read", _obj_schema({
                "visibility": {"type": "string", "enum": ["all", "draft", "published", "deleted"]},
                "before": {"type": "integer", "minimum": 1},
            }), True, False, _t_status_events_list),
    ToolDef("status_event_get", "查看服务事件详情", "获取事件详情、可转移状态 nextStates 与更新历史。",
            "mcp.admin.read", "status.read", _obj_schema({
                "eventId": {"type": "integer", "minimum": 1},
            }, ["eventId"]), True, False, _t_status_event_get),
    ToolDef("status_event_create_draft", "创建服务事件草稿", "创建故障或计划维护事件草稿（发布需通过 status_event_manage）。",
            "mcp.admin.status", "status.draft", _obj_schema({
                "kind": {"type": "string", "enum": ["incident", "maintenance"]},
                "title": {"type": "string", "minLength": 1, "maxLength": 100},
                "description": {"type": "string", "minLength": 1, "maxLength": 4000},
                "affected": {"type": "string", "maxLength": 160},
                "impact": {"type": "string", "enum": ["notice", "degraded", "outage"]},
                "startsAt": {"type": "integer", "minimum": 946684800},
                "plannedEnd": {"type": ["integer", "null"]},
            }, ["kind", "title", "description", "impact", "startsAt"]), False, False, _t_status_event_create_draft),
    ToolDef("status_event_manage", "管理服务状态事件", "编辑、发布、追加进展/变更状态、删除或恢复服务事件（严格校验 revision 与事务内权限）。",
            "mcp.admin.status", "status.draft_or_publish", _obj_schema({
                "eventId": {"type": "integer", "minimum": 1},
                "action": {"type": "string", "enum": ["edit", "publish", "update", "delete", "restore"]},
                "revision": {"type": "integer", "minimum": 1},
                "kind": {"type": "string", "enum": ["incident", "maintenance"]},
                "title": {"type": "string", "maxLength": 100},
                "description": {"type": "string", "maxLength": 4000},
                "affected": {"type": "string", "maxLength": 160},
                "impact": {"type": "string", "enum": ["notice", "degraded", "outage"]},
                "startsAt": {"type": "integer"},
                "plannedEnd": {"type": ["integer", "null"]},
                "state": {"type": "string"},
                "note": {"type": "string", "maxLength": 2000},
            }, ["eventId", "action", "revision"]), False, False, _t_status_event_manage),

    # 用户、设备、捐赠与审计
    ToolDef("users_list", "查询用户列表", "搜索、排序与分页查看站点用户账号信息（不含密码与会话令牌）。",
            "mcp.admin.read", "users.read", _obj_schema({
                "query": {"type": "string", "maxLength": 100},
                "limit": {"type": "integer", "minimum": 1, "maximum": 100},
                "offset": {"type": "integer", "minimum": 0},
                "sort": {"type": "string", "enum": ["reg", "reg_asc", "name", "active", "sessions", "likes", "plays", "role"]},
            }), True, False, _t_users_list),
    ToolDef("sessions_list", "查看在线设备", "查看全站近期在线设备会话（不含令牌明文，最多 100 条）。",
            "mcp.admin.read", "sessions.read", _obj_schema({
                "limit": {"type": "integer", "minimum": 1, "maximum": 100},
            }), True, False, _t_sessions_list),
    ToolDef("donations_list", "查看捐赠记录", "查询捐赠记录列表与统计汇总。",
            "mcp.admin.read", "donations.read", _obj_schema({
                "query": {"type": "string", "maxLength": 100},
                "limit": {"type": "integer", "minimum": 1, "maximum": 100},
                "offset": {"type": "integer", "minimum": 0},
                "sort": {"type": "string", "enum": ["recent", "recent_asc", "amount", "user_total", "user_count", "name"]},
            }), True, False, _t_donations_list),
    ToolDef("passport_audit_events", "查看通行证与 MCP 审计", "查看 OAuth 通行证授权与 MCP 工具调用审计日志。",
            "mcp.admin.read", "developer.manage", _obj_schema({
                "limit": {"type": "integer", "minimum": 1, "maximum": 500},
                "uid": {"type": "integer", "minimum": 0},
                "appKey": {"type": "string", "maxLength": 64},
            }), True, False, _t_passport_audit_events),
    ToolDef("user_set_title", "设置用户头衔", "设置或清空指定用户头衔（严格遵守角色层级保护，不能修改自己或同级/上级账号）。",
            "mcp.admin.users", "users.profile", _obj_schema({
                "userId": {"type": "integer", "minimum": 1},
                "title": {"type": "string", "maxLength": 32, "description": "传空串表示清空头衔"},
            }, ["userId", "title"]), False, False, _t_user_set_title),
    ToolDef("user_set_progression", "设置用户积分等级", "调整指定用户的活跃积分与等级（7 表示 Lv.6 Plus，受角色层级保护）。",
            "mcp.admin.users", "users.profile", _obj_schema({
                "userId": {"type": "integer", "minimum": 1},
                "points": {"type": "integer", "minimum": 0},
                "level": {"type": "integer", "minimum": 1, "maximum": 7},
            }, ["userId", "points", "level"]), False, False, _t_user_set_progression),
    ToolDef("user_kick_sessions", "强制下线用户", "注销指定用户的全部在线会话并撤销其对应通行证授权（受角色层级保护）。",
            "mcp.admin.users", "sessions.revoke", _obj_schema({
                "userId": {"type": "integer", "minimum": 1},
            }, ["userId"]), False, True, _t_user_kick_sessions),
    ToolDef("user_set_disabled", "禁用或恢复用户账号", "禁用或恢复指定账号（禁用时同步下线其会话，受角色层级保护）。",
            "mcp.admin.users", "users.security", _obj_schema({
                "userId": {"type": "integer", "minimum": 1},
                "disabled": {"type": "boolean"},
            }, ["userId", "disabled"]), False, True, _t_user_set_disabled),

    # 运营维护
    ToolDef("social_reports_list", "查看好友举报", "按处理状态分页查看好友举报队列。",
            "mcp.admin.read", "chat.moderate", _obj_schema({
                "status": {"type": "string", "enum": ["pending", "resolved", "dismissed"]},
                "before": {"type": "integer", "minimum": 0},
            }), True, False, _t_social_reports_list),
    ToolDef("social_report_review", "处理好友举报", "将待处理好友举报标记为 resolved 或 dismissed。",
            "mcp.admin.ops", "chat.moderate", _obj_schema({
                "reportId": {"type": "integer", "minimum": 1},
                "status": {"type": "string", "enum": ["resolved", "dismissed"]},
            }, ["reportId", "status"]), False, False, _t_social_report_review),
    ToolDef("ai_status_get", "查看 AI 模型状态", "查看主模型与回退模型的配置状态（不返回密钥）。",
            "mcp.admin.read", "ai.read", _obj_schema(), True, False, _t_ai_status_get),
    ToolDef("ai_history_list", "查看 AI 对话记录", "分页查看近期 AI 对话消息，支持按 userId 与 scope 筛选。",
            "mcp.admin.read", "ai.history", _obj_schema({
                "userId": {"type": "integer", "minimum": 1},
                "before": {"type": "integer", "minimum": 1},
                "scope": {"type": "string", "enum": ["", "chat", "player"]},
                "limit": {"type": "integer", "minimum": 1, "maximum": 50},
            }), True, False, _t_ai_history_list),
    ToolDef("ai_settings_update", "更新 AI 模型设置", "保存 z.ai 启用状态与思考强度（low/high/max）。",
            "mcp.admin.ops", "ai.write", _obj_schema({
                "enabled": {"type": "boolean"},
                "effort": {"type": "string", "enum": list(cm_ai.ZAI_EFFORTS)},
            }, ["enabled", "effort"]), False, False, _t_ai_settings_update),
    ToolDef("ai_provider_test", "测试 AI 模型连通性", "测试指定模型提供方（zai 或 deepseek）的连通性。",
            "mcp.admin.ops", "ai.write", _obj_schema({
                "provider": {"type": "string", "enum": ["zai", "deepseek"]},
            }, ["provider"]), False, False, _t_ai_provider_test),
    ToolDef("lx_shared_tokens_list", "查看落雪共享令牌", "列出落雪公用音源令牌状态（不含明文）。",
            "mcp.admin.read", "links.read", _obj_schema(), True, False, _t_lx_shared_tokens_list),
    ToolDef("lx_shared_token_manage", "管理落雪共享令牌", "签发、撤销或删除落雪公用音源令牌。",
            "mcp.admin.ops", "links.write", _obj_schema({
                "action": {"type": "string", "enum": ["create", "revoke", "delete"]},
                "id": {"type": "integer", "minimum": 1, "description": "revoke/delete 时必填"},
                "label": {"type": "string", "maxLength": 120, "description": "create 时可选备注"},
                "days": {"type": "number", "minimum": 0, "description": "create 时有效天数（0 表示不过期）"},
                "expiresAt": {"type": "integer", "minimum": 0, "description": "create 时 Unix 秒时间戳（0 表示不过期）"},
            }, ["action"]), False, True, _t_lx_shared_token_manage),
    ToolDef("system_cache_clear", "清理站点缓存", "清理辅助缓存（aux：歌词/评论/详情等）或全部缓存（all）。",
            "mcp.admin.ops", "system.cache", _obj_schema({
                "scope": {"type": "string", "enum": ["aux", "all"], "description": "默认 aux"},
            }), False, True, _t_system_cache_clear),
)

TOOL_MAP = {t.name: t for t in TOOLS}


def _tool_descriptor(tool):
    return {
        "name": tool.name,
        "title": tool.title,
        "description": tool.description,
        "inputSchema": tool.schema,
        "annotations": {
            "title": tool.title,
            "readOnlyHint": tool.read_only,
            "destructiveHint": tool.destructive,
            "openWorldHint": tool.name == "ai_provider_test",
        },
    }


# ---------- 只读 MCP Resources ----------

RESOURCES = (
    ("cm://admin/me", "当前管理员身份与权限", "当前授权账号角色、权限列表与 OAuth Scope", "mcp.admin.read", None),
    ("cm://admin/overview", "运营概览", "用户统计、注册与播放趋势、来源分布", "mcp.admin.read", "overview.read"),
    ("cm://admin/announcements", "站内公告列表", "含已下线公告的完整管理列表", "mcp.admin.read", "announcements.read"),
    ("cm://admin/polls", "CurrentMusicX 投票列表", "投票摘要与总览计数", "mcp.admin.read", "x_polls.read"),
    ("cm://admin/clients", "客户端版本状态", "CurrentMusic 与 CurrentMusicX 发布镜像元数据", "mcp.admin.read", "clients.read"),
)


def _resource_allowed(ctx, scope, permission):
    if scope not in ctx.scopes:
        return False
    if permission is None:
        return cm_permissions.role_rank(ctx.user) >= 0
    return cm_permissions.allowed(ctx.user, permission, ctx.perm_values)


def _read_resource(ctx, uri):
    for r_uri, _name, _desc, scope, permission in RESOURCES:
        if r_uri == uri:
            if not _resource_allowed(ctx, scope, permission):
                raise McpToolError("无权读取该资源")
            if uri == "cm://admin/me":
                data = _t_admin_get_me(ctx, {})
            elif uri == "cm://admin/overview":
                data = _overview_snapshot(ctx.releases_dir)
            elif uri == "cm://admin/announcements":
                data = _announcements_snapshot(ctx, include_removed=True, limit=100)
            elif uri == "cm://admin/polls":
                data = cm_x_polls.admin_list_polls("all", "all", "all", "", 50, 0)
            elif uri == "cm://admin/clients":
                data = _clients_snapshot(ctx.releases_dir, ctx.x_releases_dir)
            else:
                raise McpToolError("未知资源")
            return {
                "contents": [{
                    "uri": uri,
                    "mimeType": "application/json",
                    "text": json.dumps(data, ensure_ascii=False, indent=2),
                }]
            }
    raise McpToolError(f"资源不存在：{uri}")


# ---------- JSON-RPC 2.0 分发 ----------

def _rpc_result(msg_id, result):
    return {"jsonrpc": "2.0", "id": msg_id, "result": result}


def _rpc_error(msg_id, code, message, data=None):
    err = {"code": code, "message": message}
    if data is not None:
        err["data"] = data
    return {"jsonrpc": "2.0", "id": msg_id, "error": err}


def _handle_rpc_message(ctx, msg):
    """处理单条 JSON-RPC 2.0 消息；通知返回 (None, None)，请求返回 (response_dict, new_session_id|None)。"""
    if not isinstance(msg, dict) or msg.get("jsonrpc") != "2.0":
        return _rpc_error(msg.get("id") if isinstance(msg, dict) else None, -32600, "Invalid Request"), None
    method = msg.get("method")
    if not isinstance(method, str):
        return _rpc_error(msg.get("id"), -32600, "Invalid Request: missing method"), None
    is_notification = "id" not in msg
    msg_id = msg.get("id")
    params = msg.get("params")
    if params is None:
        params = {}
    if not isinstance(params, dict):
        if is_notification:
            return None, None
        return _rpc_error(msg_id, -32602, "Invalid params: expected object"), None

    if is_notification:
        return None, None

    if method == "initialize":
        requested = str(params.get("protocolVersion") or "").strip()
        negotiated = requested if requested in SUPPORTED_PROTOCOLS else DEFAULT_PROTOCOL
        session_id = _new_session(ctx.user["id"], ctx.grant["id"], negotiated)
        return _rpc_result(msg_id, {
            "protocolVersion": negotiated,
            "capabilities": {
                "tools": {"listChanged": False},
                "resources": {"listChanged": False},
            },
            "serverInfo": SERVER_INFO,
            "instructions": SERVER_INSTRUCTIONS,
        }), session_id

    if method == "ping":
        return _rpc_result(msg_id, {}), None

    if method == "tools/list":
        visible = [_tool_descriptor(t) for t in TOOLS if _tool_permitted(ctx, t)]
        return _rpc_result(msg_id, {"tools": visible}), None

    if method == "tools/call":
        name = params.get("name")
        arguments = params.get("arguments")
        if not isinstance(name, str) or not name:
            return _rpc_error(msg_id, -32602, "Invalid params: tool name required"), None
        if arguments is None:
            arguments = {}
        if not isinstance(arguments, dict):
            return _rpc_error(msg_id, -32602, "Invalid params: arguments must be an object"), None

        tool = TOOL_MAP.get(name)
        if tool is None:
            return _rpc_error(msg_id, -32602, f"未知工具：{name}"), None
        # 每次调用重新读取实时权限，确保权限回收即时生效
        fresh_user = cm_db.get_user(ctx.user["id"])
        if not fresh_user or fresh_user.get("disabled") or cm_permissions.role_rank(fresh_user) < 0:
            cm_db.passport_grant_revoke(gid=ctx.grant["id"])
            return _rpc_result(msg_id, {
                "content": [{"type": "text", "text": "错误：账号已停用或不再具备管理员权限"}],
                "isError": True,
            }), None
        ctx.user = fresh_user
        ctx.perm_values = (
            cm_permissions.overrides(fresh_user["id"])
            if cm_permissions.role_rank(fresh_user) == 0
            else {}
        )
        if not _tool_permitted(ctx, tool):
            cm_db.passport_event("mcp.tool", ctx.grant["app_key"], fresh_user["id"], ctx.ip, ctx.ua,
                                 f"tool={name} ok=false reason=forbidden")
            return _rpc_result(msg_id, {
                "content": [{"type": "text", "text": f"权限不足：当前授权或后台权限不允许调用 {name}"}],
                "isError": True,
            }), None

        try:
            result = tool.handler(ctx, arguments)
            cm_db.passport_event("mcp.tool", ctx.grant["app_key"], fresh_user["id"], ctx.ip, ctx.ua,
                                 f"tool={name} ok=true")
            text = json.dumps(result, ensure_ascii=False, indent=2)
            payload = {"content": [{"type": "text", "text": text}], "isError": False}
            if isinstance(result, dict):
                payload["structuredContent"] = result
            return _rpc_result(msg_id, payload), None
        except (McpToolError, cm_permissions.Error, cm_social.Error, ValueError) as exc:
            cm_db.passport_event("mcp.tool", ctx.grant["app_key"], fresh_user["id"], ctx.ip, ctx.ua,
                                 f"tool={name} ok=false reason=error")
            return _rpc_result(msg_id, {
                "content": [{"type": "text", "text": str(exc)}],
                "isError": True,
            }), None
        except Exception as exc:  # noqa: BLE001
            log.exception("MCP 工具执行失败 tool=%s", name)
            cm_db.passport_event("mcp.tool", ctx.grant["app_key"], fresh_user["id"], ctx.ip, ctx.ua,
                                 f"tool={name} ok=false reason=exception:{type(exc).__name__}")
            return _rpc_result(msg_id, {
                "content": [{"type": "text", "text": f"工具执行失败：{type(exc).__name__}"}],
                "isError": True,
            }), None

    if method == "resources/list":
        items = [
            {"uri": uri, "name": name, "description": desc, "mimeType": "application/json"}
            for uri, name, desc, scope, permission in RESOURCES
            if _resource_allowed(ctx, scope, permission)
        ]
        return _rpc_result(msg_id, {"resources": items}), None

    if method == "resources/read":
        uri = params.get("uri")
        if not isinstance(uri, str) or not uri:
            return _rpc_error(msg_id, -32602, "Invalid params: uri required"), None
        try:
            return _rpc_result(msg_id, _read_resource(ctx, uri)), None
        except (McpToolError, cm_permissions.Error) as exc:
            return _rpc_error(msg_id, -32002, str(exc)), None

    return _rpc_error(msg_id, -32601, f"Method not found: {method}"), None


# ---------- HTTP 传输辅助 ----------

def _origin_matches(origin_header, expected_origin):
    """浏览器跨站 Origin 校验（防 DNS Rebinding / CSRF）；无 Origin 头放行桌面/CLI 客户端。"""
    if not origin_header:
        return True
    try:
        got = urlsplit(origin_header.strip())
        exp = urlsplit(expected_origin.strip())
    except Exception:  # noqa: BLE001
        return False
    if not got.scheme or not got.netloc:
        return False
    got_port = got.port or (443 if got.scheme.lower() == "https" else 80)
    exp_port = exp.port or (443 if exp.scheme.lower() == "https" else 80)
    return (
        got.scheme.lower() == exp.scheme.lower()
        and (got.hostname or "").lower() == (exp.hostname or "").lower()
        and got_port == exp_port
    )


def _send_raw(handler, status, body_bytes, content_type, extra_headers=None):
    handler.send_response(status)
    if content_type:
        handler.send_header("Content-Type", content_type)
    handler.send_header("Cache-Control", "no-store")
    handler.send_header("Access-Control-Allow-Origin", "*")
    handler.send_header("Access-Control-Expose-Headers", "MCP-Session-Id, WWW-Authenticate")
    for k, v in (extra_headers or {}).items():
        handler.send_header(k, v)
    handler.send_header("Content-Length", str(len(body_bytes)))
    handler.end_headers()
    if body_bytes and not getattr(handler, "head_only", False):
        handler.wfile.write(body_bytes)


def _send_json(handler, status, obj, extra_headers=None):
    raw = json.dumps(obj, ensure_ascii=False).encode("utf-8")
    _send_raw(handler, status, raw, "application/json; charset=utf-8", extra_headers)


def _prefers_sse(handler):
    accept = (handler.headers.get("Accept") or "").lower()
    return "text/event-stream" in accept and "application/json" not in accept and "*/*" not in accept


def _send_rpc(handler, status, obj, session_id=None, protocol=None):
    headers = {"MCP-Protocol-Version": protocol or DEFAULT_PROTOCOL}
    if session_id:
        headers["MCP-Session-Id"] = session_id
    if _prefers_sse(handler):
        frame = f"event: message\ndata: {json.dumps(obj, ensure_ascii=False)}\n\n".encode("utf-8")
        _send_raw(handler, status, frame, "text/event-stream; charset=utf-8", headers)
    else:
        _send_json(handler, status, obj, headers)


def handle_mcp_http(handler, method, origin, ip, releases_dir="", x_releases_dir="", resource_path="/mcp"):
    """处理 GET / POST / DELETE /mcp。"""
    origin_hdr = handler.headers.get("Origin", "")
    if origin_hdr and not _origin_matches(origin_hdr, origin):
        return _send_json(handler, 403, {"error": "不允许的 Origin"})

    try:
        ctx = authenticate_bearer(handler, origin, resource_path=resource_path)
    except McpAuthError as exc:
        return _send_json(
            handler,
            exc.status,
            {"error": exc.message},
            extra_headers={"WWW-Authenticate": exc.www_authenticate},
        )

    ctx.ip = ip
    ctx.releases_dir = releases_dir
    ctx.x_releases_dir = x_releases_dir

    if method == "GET":
        return _send_json(
            handler,
            405,
            {"error": "此 MCP 服务不使用 GET SSE 流，请使用 POST JSON-RPC"},
            extra_headers={"Allow": "POST, DELETE, OPTIONS"},
        )

    if method == "DELETE":
        sid = (handler.headers.get("MCP-Session-Id") or "").strip()
        _delete_session(sid, ctx.user["id"], ctx.grant["id"])
        return _send_raw(handler, 204, b"", None)

    if method != "POST":
        return _send_json(handler, 405, {"error": "Method not allowed"}, extra_headers={"Allow": "POST, DELETE, OPTIONS"})

    raw_len = handler.headers.get("Content-Length") or "0"
    if not raw_len.isdecimal() or int(raw_len) > MAX_MCP_BODY:
        return _send_json(handler, 400, _rpc_error(None, -32700, "Parse error: invalid Content-Length"))
    length = int(raw_len)
    if length <= 0:
        return _send_json(handler, 400, _rpc_error(None, -32700, "Parse error: empty request body"))
    try:
        payload = json.loads(handler.rfile.read(length).decode("utf-8"))
    except (ValueError, UnicodeDecodeError):
        return _send_json(handler, 400, _rpc_error(None, -32700, "Parse error: invalid JSON"))

    req_sid = (handler.headers.get("MCP-Session-Id") or "").strip()
    protocol = _touch_session(req_sid, ctx.user["id"], ctx.grant["id"]) or (
        handler.headers.get("MCP-Protocol-Version") or DEFAULT_PROTOCOL
    )

    if isinstance(payload, list):
        if not payload:
            return _send_json(handler, 400, _rpc_error(None, -32600, "Invalid Request: empty batch"))
        responses = []
        new_sid = None
        for item in payload:
            resp, sid = _handle_rpc_message(ctx, item)
            if sid:
                new_sid = sid
            if resp is not None:
                responses.append(resp)
        if not responses:
            return _send_raw(handler, 202, b"", None, extra_headers={"MCP-Protocol-Version": protocol})
        return _send_rpc(handler, 200, responses, session_id=new_sid, protocol=protocol)

    resp, new_sid = _handle_rpc_message(ctx, payload)
    if resp is None:
        return _send_raw(handler, 202, b"", None, extra_headers={"MCP-Protocol-Version": protocol})
    out_proto = resp.get("result", {}).get("protocolVersion") if isinstance(resp.get("result"), dict) else None
    return _send_rpc(handler, 200, resp, session_id=new_sid or (req_sid or None), protocol=out_proto or protocol)
