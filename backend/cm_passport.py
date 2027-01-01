"""CurrentStation 通行证（统一登录平台）——协议层。

职责划分：
  · 本文件只放**协议与安全**相关的纯函数（scope 解析、PKCE 校验、令牌生成/哈希、
    回调地址匹配、令牌端点限流），不碰 HTTP、不碰 sqlite；
  · 数据存取在 cm_db.passport_*，路由与响应在 cm_server.py 的 /passport/* 一节。

对接方式：OAuth 2.0 授权码 + PKCE（RFC 6749 / 7636 / 7009 / 7662），
机密客户端（有 client_secret）可用 client_secret 代替 PKCE；公开客户端（App / 原生）
必须带 code_challenge。详细文档见 /api-docs/reference/guide-passport-api/ 与 docs/passport-api.md。
"""
import hashlib
import re
import secrets
import threading
import time
from urllib.parse import urlsplit

# ---------- 参数 ----------

CODE_TTL = 60                 # 授权码有效期（秒）：只够一次跳转，短到重放窗口可忽略
ACCESS_TTL = 2 * 3600         # 访问令牌 2 小时
REFRESH_TTL = 30 * 86400      # 刷新令牌 30 天；每次刷新都轮换（旧的立即失效）
CLIENT_SECRET_BYTES = 32

# scope 目录：跨产品通用（openid/profile/email/phone/offline_access）；
# 产品专属 scope 直接加在这个表里，第三方申请不到未登记的 scope。
SCOPES = {
    "openid":         {"label": "登录身份", "desc": "把你的 CurrentStation 通行证标识（sub）告诉应用", "required": True},
    "profile":        {"label": "公开资料", "desc": "昵称、头像、个人简介", "required": False},
    "email":          {"label": "邮箱（脱敏）", "desc": "如 a***@qq.com，不会给出完整邮箱", "required": False},
    "phone":          {"label": "手机号（脱敏）", "desc": "如 138****8000，不会给出完整号码", "required": False},
    "offline_access": {"label": "长期授权", "desc": "允许应用在你不在线时刷新令牌（30 天）", "required": False},
}
MUSIC_SCOPES = {
    "music.play": ("播放音乐", "取得服务允许的音频和视频地址"),
    "music.library.read": ("读取音乐库", "查看收藏、个人歌单和推荐"),
    "music.library.write": ("编辑音乐库", "按你的操作修改收藏和歌单"),
    "music.history.read": ("读取播放历史", "查看最近播放的曲目"),
    "music.history.write": ("记录播放历史", "保存播放记录和进度"),
    "music.comment.write": ("发表音乐评论", "按你的操作提交评论"),
    "music.download": ("下载音乐", "获取服务允许下载的项目"),
    "music.cloud.read": ("读取云盘", "查看账号的云盘曲目"),
}
SCOPES.update({key: {"label": label, "desc": desc, "required": False}
               for key, (label, desc) in MUSIC_SCOPES.items()})
MCP_ADMIN_SCOPES = {
    "mcp.admin.read": ("查看后台管理信息", "只读查看运营概览、流量用量、公告、投票、客户端版本、用户、在线设备、捐赠、举报、服务事件、AI 状态与审计日志"),
    "mcp.admin.announcements": ("管理站内公告", "发布、编辑、置顶、下线和恢复站内客户端公告"),
    "mcp.admin.polls": ("管理 CurrentMusicX 投票", "创建、编辑、切换状态和记录 CurrentMusicX 新功能投票采纳结论"),
    "mcp.admin.status": ("管理服务状态事件", "起草、编辑、发布、更新、移除和恢复服务状态事件"),
    "mcp.admin.users": ("管理用户资料与会话", "设置用户头衔与积分等级、强制下线及禁用或恢复账号（受角色层级保护）"),
    "mcp.admin.ops": ("执行后台运营维护", "处理好友举报、调整与测试 AI 配置、管理落雪共享令牌及清理站点缓存"),
}
SCOPES.update({key: {"label": label, "desc": desc, "required": False}
               for key, (label, desc) in MCP_ADMIN_SCOPES.items()})
MCP_OAUTH_SCOPES = ("openid", "profile", "offline_access", *MCP_ADMIN_SCOPES.keys())
MCP_DEFAULT_SCOPE = " ".join(MCP_OAUTH_SCOPES)
DEFAULT_SCOPE = "openid profile"
GRANT_TYPES = ("authorization_code", "refresh_token", "client_credentials")
PKCE_METHODS = ("S256", "plain")     # plain 仅为兼容，文档里不推荐
TOKEN_ALPHABET_BYTES = 32


class PassportError(Exception):
    """协议错误：error 用 OAuth 的标准错误码，desc 给人类看（中文）。"""

    def __init__(self, error, desc="", status=400):
        super().__init__(desc or error)
        self.error, self.desc, self.status = error, desc, status


# ---------- 时间 / 令牌 ----------

def now():
    return int(time.time())


def new_token(kind="at"):
    """生成明文令牌：cs_at_/cs_rt_ 前缀便于日志里一眼分辨，也便于误泄露时被扫描到。"""
    return f"cs_{kind}_{secrets.token_urlsafe(TOKEN_ALPHABET_BYTES)}"


def new_client_id():
    return "cs_app_" + secrets.token_hex(6)


def new_mcp_client_id():
    return "cs_mcp_" + secrets.token_hex(8)


def new_client_secret():
    return "cs_sk_" + secrets.token_urlsafe(CLIENT_SECRET_BYTES)


def hash_token(t):
    """令牌/授权码/客户端密钥统一只存 sha256（高熵随机值，无需加盐慢哈希）。"""
    return hashlib.sha256((t or "").encode()).hexdigest()


def new_grant_id():
    return "csg_" + secrets.token_hex(8)


# ---------- scope ----------

def scope_names(raw):
    """规范化 scope 字符串：去重、保序、白名单过滤。"""
    out = []
    for s in str(raw or "").replace(",", " ").split():
        if s in SCOPES and s not in out:
            out.append(s)
    return out


def parse_scope(raw, allowed=None, app_scopes=None):
    """校验请求的 scope：必须全部已登记，且不超过应用被授予的 scope 上限。"""
    want = scope_names(raw) or scope_names(DEFAULT_SCOPE)
    bad = [s for s in str(raw or "").replace(",", " ").split() if s and s not in SCOPES]
    if bad:
        raise PassportError("invalid_scope", f"不支持的 scope：{','.join(bad)}")
    if app_scopes is not None:
        limit = set(scope_names(app_scopes))
        over = [s for s in want if s not in limit]
        if over:
            raise PassportError("invalid_scope", f"该应用无权申请：{','.join(over)}")
    if allowed is not None:
        over = [s for s in want if s not in set(allowed)]
        if over:
            raise PassportError("invalid_scope", f"当前请求不允许：{','.join(over)}")
    return " ".join(want)


def has_scope(scope, name):
    return name in scope_names(scope)


def has_music_scope(scope):
    return not MUSIC_SCOPES.keys().isdisjoint(scope_names(scope))


def has_mcp_admin_scope(scope):
    return not MCP_ADMIN_SCOPES.keys().isdisjoint(scope_names(scope))


def mcp_default_scope(app_scopes=None):
    """MCP 授权省略 scope 时的默认值，严格受限于应用允许的 scope。"""
    if app_scopes is None:
        return MCP_DEFAULT_SCOPE
    allowed = set(scope_names(app_scopes))
    picked = [s for s in MCP_OAUTH_SCOPES if s in allowed]
    return " ".join(picked) if picked else MCP_DEFAULT_SCOPE


# ---------- PKCE / 客户端 ----------

def check_pkce(challenge, method, verifier):
    """校验 PKCE（RFC 7636 §4.6）。challenge 为空 = 机密客户端流程，不校验。"""
    if not challenge:
        return True
    if not verifier:
        raise PassportError("invalid_grant", "缺少 code_verifier")
    m = (method or "S256").upper()
    if m not in ("S256", "PLAIN"):
        raise PassportError("invalid_request", "code_challenge_method 只支持 S256")
    if m == "S256":
        import base64
        digest = hashlib.sha256(verifier.encode()).digest()
        got = base64.urlsafe_b64encode(digest).rstrip(b"=").decode()
    else:
        got = verifier
    # 定长比较，避免时序侧信道
    return secrets.compare_digest(got, challenge)


def check_code_challenge(challenge, method):
    """发起授权时校验 challenge 形态（S256 必须是 43~128 位 base64url）。"""
    if not challenge:
        return "", ""
    m = (method or "S256").upper()
    if m not in ("S256", "PLAIN"):
        raise PassportError("invalid_request", "code_challenge_method 只支持 S256")
    if m == "S256":
        import re
        if not re.fullmatch(r"[A-Za-z0-9\-_]{43,128}", challenge):
            raise PassportError("invalid_request", "code_challenge 格式不正确（S256 需 43~128 位 base64url）")
    return challenge, m


# ---------- 回调地址 ----------

_LOOPBACK_HOSTS = ("localhost", "127.0.0.1", "::1")
_CUSTOM_SCHEME_RE = re.compile(r"^[a-z][a-z0-9+.-]{1,31}$")
_DISALLOWED_SCHEMES = frozenset({
    "http", "https", "javascript", "data", "vbscript", "file", "blob", "about", "ftp", "mailto", "tel",
})


def is_loopback_host(host):
    return (host or "").lower() in _LOOPBACK_HOSTS


def validate_mcp_redirect_uri(uri):
    """校验 MCP 客户端回调地址：支持 https、RFC 8252 回环 http，以及安全桌面自定义 Scheme。"""
    if not isinstance(uri, str):
        return False
    if not uri or len(uri) > 500:
        return False
    if any(ch.isspace() or ord(ch) < 32 or ord(ch) == 127 for ch in uri):
        return False
    if "*" in uri:
        return False
    try:
        sp = urlsplit(uri)
    except Exception:  # noqa: BLE001
        return False
    if sp.fragment:
        return False
    scheme = (sp.scheme or "").lower()
    if scheme == "https":
        return bool(sp.netloc and sp.hostname)
    if scheme == "http":
        return bool(sp.netloc and is_loopback_host(sp.hostname))
    if not _CUSTOM_SCHEME_RE.fullmatch(scheme) or scheme in _DISALLOWED_SCHEMES:
        return False
    return bool(sp.netloc or sp.path)


def redirect_match(app_redirects, uri, allow_loopback_port=False):
    """回调地址必须**精确匹配**已登记项（不做通配，防开放重定向）。
    localhost / 127.0.0.1 允许 http（本机调试），其余必须 https。
    allow_loopback_port=True 时（MCP 客户端），按 RFC 8252 §7.3 允许无端口回环登记匹配任意端口。"""
    if not uri:
        return False
    redirects = list(app_redirects or [])
    if allow_loopback_port:
        if not validate_mcp_redirect_uri(uri):
            return False
        if uri in redirects:
            return True
        try:
            sp = urlsplit(uri)
        except Exception:  # noqa: BLE001
            return False
        if sp.scheme.lower() == "http" and is_loopback_host(sp.hostname):
            for reg_uri in redirects:
                try:
                    reg = urlsplit(reg_uri)
                except Exception:  # noqa: BLE001
                    continue
                if (
                    reg.scheme.lower() == "http"
                    and reg.hostname == sp.hostname
                    and reg.port is None
                    and reg.path == sp.path
                    and reg.query == sp.query
                    and not reg.fragment
                ):
                    return True
        return False
    try:
        sp = urlsplit(uri)
    except Exception:  # noqa: BLE001
        return False
    if sp.scheme not in ("http", "https") or not sp.netloc or sp.fragment:
        return False
    if sp.scheme == "http" and not is_loopback_host(sp.hostname):
        return False
    return uri in redirects


# ---------- 令牌端点限流 ----------
# /passport/token 是唯一"能被暴力尝试"的端点（换码 / 刷令牌 / 猜密钥）。
# 这里按「客户端 + 来源 IP」做滑动窗口：正常客户端一次授权只换一两次令牌，
# 触发限流的基本只有误用与攻击。全局 300 次/分钟的粗限流在 cm_server 里。

_RL_LOCK = threading.Lock()
_RL_BUCKETS = {}
_RL_MAX = 30            # 窗口内最多 30 次
_RL_WINDOW = 60.0
_RL_KEEP = 4096         # 桶数量上限（防内存被刷爆）

_DCR_RL_LOCK = threading.Lock()
_DCR_RL_BUCKETS = {}
_DCR_RL_MAX = 20        # 单 IP 每小时最多动态注册 20 个 MCP 客户端
_DCR_RL_WINDOW = 3600.0
_DCR_RL_KEEP = 2048


def _sliding_limited(lock, buckets, key, max_hits, window, keep):
    now_t = time.time()
    with lock:
        b = buckets.get(key)
        if b is None:
            if len(buckets) >= keep:
                for k in sorted(buckets, key=lambda k: buckets[k][-1])[: keep // 2]:
                    buckets.pop(k, None)
            b = buckets[key] = []
        while b and now_t - b[0] > window:
            b.pop(0)
        if len(b) >= max_hits:
            return True
        b.append(now_t)
        return False


def rate_limited(key):
    return _sliding_limited(_RL_LOCK, _RL_BUCKETS, key, _RL_MAX, _RL_WINDOW, _RL_KEEP)


def dcr_rate_limited(key):
    return _sliding_limited(_DCR_RL_LOCK, _DCR_RL_BUCKETS, key, _DCR_RL_MAX, _DCR_RL_WINDOW, _DCR_RL_KEEP)


# ---------- 用户信息 ----------

def mask_email(v):
    s = str(v or "")
    if "@" not in s:
        return ""
    name, _, host = s.partition("@")
    return (name[:1] or "") + "***@" + host


def mask_phone(v):
    s = str(v or "")
    return s[:3] + "****" + s[-4:] if len(s) >= 7 else ""


def userinfo(user, scope, sub):
    """按 scope 裁剪用户信息（RFC 7662/OIDC 的习惯字段名）。"""
    out = {"sub": sub}
    if has_scope(scope, "profile"):
        out.update({
            "nickname": user.get("nickname") or "",
            "avatar": user.get("avatar") or "",
            "bio": user.get("bio") or "",
            "title": user.get("title") or "",      # 站内头衔（管理员授予；''=无）
            "created_at": user.get("created_at") or 0,
        })
    if has_scope(scope, "email"):
        out["email"] = mask_email(user.get("email"))
    if has_scope(scope, "phone"):
        out["phone"] = mask_phone(user.get("phone"))
    return out
