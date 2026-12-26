"""Account capability overrides and the administrative API's permission map."""
from contextlib import closing
import json
import re
import time

import cm_db

# (label, category, default for an account with the corresponding role)
ADMIN = {
    "overview.read": ("查看运营概览与站点流量", "运营", True),
    "announcements.read": ("查看全部客户端公告", "运营", True),
    "announcements.write": ("发布及维护客户端公告", "运营", True),
    "status.read": ("查看服务事件和草稿", "运营", False),
    "status.draft": ("创建、编辑和删除事件草稿", "运营", False),
    "status.publish": ("发布、编辑、更新、删除和恢复公开事件", "运营", False),
    "x_polls.read": ("查看 CurrentMusicX 新功能投票与投票记录", "运营", True),
    "x_polls.write": ("创建、编辑、结票和记录功能采纳结论", "运营", True),
    "diagnostics.read": ("查看和下载反馈诊断附件", "运营", True),
    "users.read": ("查看用户列表与账号信息", "账号", True),
    "users.profile": ("设置用户头衔、积分和等级", "账号", True),
    "users.security": ("禁用账号和重置密码", "账号", True),
    "sessions.read": ("查看在线设备", "账号", True),
    "sessions.revoke": ("强制下线用户", "账号", True),
    "donations.read": ("查看捐赠记录", "账号", True),
    "donations.delete": ("删除捐赠记录", "账号", True),
    "clients.read": ("查看客户端版本", "系统", True),
    "ai.read": ("查看 AI 模型设置", "系统", True),
    "ai.write": ("更改 AI 模型设置或测试连通性", "系统", True),
    "ai.history": ("查看用户 AI 对话记录", "系统", True),
    "bilibili.manage": ("管理哔哩哔哩歌曲关联", "系统", True),
    "system.cache": ("清理站点缓存", "系统", True),
    "developer.manage": ("管理全部通行证应用与查看授权审计", "系统", True),
    "links.read": ("查看落雪共享令牌清单", "系统", True),
    "links.write": ("创建、撤销或删除落雪共享令牌", "系统", True),
    "chat.moderate": ("在聊天室 @ 全体成员和删除他人消息", "运营", True),
}
ACCESS = {
    "access.community": ("发表、评论和点赞社区帖子及歌曲评论", "账号功能", True),
    "access.chat": ("在公共聊天室发言、上传图片和删除自己的消息", "账号功能", True),
    "access.rooms": ("访问需登录的一起听功能", "账号功能", True),
    "access.playback": ("通过本站获取播放、MV、音频下载或投屏地址", "账号功能", True),
    "access.library": ("访问本人歌单、收藏、网易云红心和私人漫游", "账号功能", True),
    "access.ai": ("使用 CurrentMusicAI 对话与播放器问答", "账号功能", True),
    "access.developer": ("登记、编辑及管理本人开发者应用", "账号功能", True),
}
POLICY_MANAGER = "policy.manage"
SCHEMA = """
CREATE TABLE IF NOT EXISTS account_permissions (
    user_id INTEGER NOT NULL REFERENCES users(id) ON DELETE CASCADE,
    permission TEXT NOT NULL,
    enabled INTEGER NOT NULL CHECK(enabled IN (0, 1)),
    PRIMARY KEY (user_id, permission)
) WITHOUT ROWID;
CREATE TABLE IF NOT EXISTS account_permission_revisions (
    user_id INTEGER PRIMARY KEY REFERENCES users(id) ON DELETE CASCADE,
    revision INTEGER NOT NULL
);
CREATE TABLE IF NOT EXISTS account_permission_audit (
    id INTEGER PRIMARY KEY AUTOINCREMENT,
    user_id INTEGER NOT NULL,
    actor_id INTEGER NOT NULL,
    created_at INTEGER NOT NULL,
    changes TEXT NOT NULL
);
CREATE INDEX IF NOT EXISTS idx_account_permission_audit ON account_permission_audit(user_id, id);
"""


class Error(Exception):
    def __init__(self, status, message):
        super().__init__(message)
        self.status = status


def role_rank(user):
    for key, rank in (("is_owner", 2), ("is_super", 1), ("is_admin", 0)):
        if user and user.get(key):
            return rank
    return -1


def overrides(uid, conn=None):
    if conn is None:
        with closing(cm_db.connect()) as db:
            return overrides(uid, db)
    return {permission: bool(enabled) for permission, enabled in conn.execute(
        "SELECT permission, enabled FROM account_permissions WHERE user_id=?", (uid,))}


def _effective(user, permission, values):
    rank = role_rank(user)
    if permission == POLICY_MANAGER:
        return rank >= 1
    if permission in ADMIN and rank < 0:
        return False
    if permission not in ADMIN and permission not in ACCESS:
        return False
    if rank >= 1:
        return True
    return values.get(permission, (ADMIN.get(permission) or ACCESS[permission])[2])


def allowed(user, permission, values=None):
    if not user or user.get("disabled"):
        return False
    if values is None:
        # Hierarchy-protected accounts and non-admin roles are decided without a DB read.
        if permission == POLICY_MANAGER or role_rank(user) >= 1 or (permission in ADMIN and role_rank(user) < 0):
            return _effective(user, permission, {})
        values = overrides(user["id"])
    return _effective(user, permission, values)


def for_staff(user):
    values = overrides(user["id"]) if role_rank(user) == 0 else {}
    return {"permissions": [key for key in ADMIN if _effective(user, key, values)],
            "canManage": role_rank(user) >= 1, "id": user["id"], "role": ("admin", "super", "owner")[role_rank(user)]}


def _account(db, uid):
    row = db.execute("SELECT id, username, nickname, is_admin, is_super, is_owner, disabled FROM users WHERE id=?", (uid,)).fetchone()
    return dict(row) if row else None


def _target(db, actor_id, uid):
    actor = _account(db, actor_id)
    if not allowed(actor, POLICY_MANAGER):
        raise Error(403, "只有站长和超级管理员可以管理权限")
    user = _account(db, uid)
    if user is None:
        raise Error(404, "目标账号不存在")
    if role_rank(user) >= 1:
        raise Error(403, "站长和超级管理员使用受保护的角色权限")
    return user


def _revision(db, uid):
    row = db.execute("SELECT revision FROM account_permission_revisions WHERE user_id=?", (uid,)).fetchone()
    return row[0] if row else 0


def _account_details(db, user):
    uid = user["id"]
    values = overrides(uid, db)
    policy = dict(ACCESS)
    if role_rank(user) == 0:
        policy.update(ADMIN)
    return {
        "user": {"id": uid, "username": user["username"], "nickname": user["nickname"],
                 "role": "admin" if role_rank(user) == 0 else "user"},
        "revision": _revision(db, uid),
        "permissions": [{"key": key, "label": label, "group": group, "default": default,
                         "override": values.get(key), "effective": _effective(user, key, values)}
                        for key, (label, group, default) in policy.items()],
        "history": [{"actorId": row["actor_id"], "at": row["created_at"], "changes": json.loads(row["changes"])}
                    for row in db.execute("""SELECT actor_id, created_at, changes FROM account_permission_audit
                                             WHERE user_id=? ORDER BY id DESC LIMIT 12""", (uid,))],
    }


def read_account(actor_id, uid):
    with closing(cm_db.connect()) as db:
        db.execute("BEGIN")
        return _account_details(db, _target(db, actor_id, uid))


def update_account(actor_id, uid, body):
    if (not isinstance(body, dict) or type(body.get("revision")) is not int
            or not isinstance(body.get("overrides"), dict)):
        raise Error(400, "需要权限设置及有效的版本号")
    changes = body["overrides"]
    with closing(cm_db.connect()) as db, db:
        db.execute("BEGIN IMMEDIATE")
        target = _target(db, actor_id, uid)
        revision = _revision(db, uid)
        if revision != body["revision"]:
            raise Error(409, "权限已变更，请重新加载后保存")
        permitted = ACCESS.keys() | (ADMIN.keys() if role_rank(target) == 0 else set())
        if any(key not in permitted or (value is not None and type(value) is not bool)
               for key, value in changes.items()):
            raise Error(400, "存在无效的权限项，或账号角色已变更")
        previous = overrides(uid, db)
        audit = {}
        for key, value in changes.items():
            if value == previous.get(key):
                continue
            if value is None:
                db.execute("DELETE FROM account_permissions WHERE user_id=? AND permission=?", (uid, key))
            else:
                db.execute("""INSERT INTO account_permissions VALUES (?,?,?)
                              ON CONFLICT(user_id, permission) DO UPDATE SET enabled=excluded.enabled""", (uid, key, value))
            audit[key] = {"from": previous.get(key), "to": value}
        if audit:
            db.execute("""INSERT INTO account_permission_revisions VALUES (?,?)
                          ON CONFLICT(user_id) DO UPDATE SET revision=excluded.revision""", (uid, revision + 1))
            db.execute("INSERT INTO account_permission_audit(user_id,actor_id,created_at,changes) VALUES (?,?,?,?)",
                       (uid, actor_id, int(time.time()), json.dumps(audit)))
        return _account_details(db, target)


def admin_permission(path, method):
    """Protect administrative routes independently of their HTTP response format."""
    if path == "/admin/access/me":
        return None
    if path.startswith("/admin/access/"):
        return POLICY_MANAGER
    if path in ("/admin/overview", "/admin/traffic"):
        return "overview.read"
    if path.startswith("/admin/announcements") or (path.startswith("/announcements") and method != "GET"):
        return "announcements.read" if method == "GET" else "announcements.write"
    if path == "/admin/clients":
        return "clients.read"
    if path == "/admin/sessions":
        return "sessions.read"
    if path.startswith("/admin/bilibili/"):
        return "bilibili.manage"
    if path == "/admin/cache/clear":
        return "system.cache"
    if path == "/admin/users":
        return "users.read"
    user = re.fullmatch(r"/admin/users/\d+/(\w+)", path)
    if user:
        return {"progression": "users.profile", "title": "users.profile",
                "disable": "users.security", "password": "users.security",
                "kick": "sessions.revoke"}.get(user[1], POLICY_MANAGER)
    if path.startswith("/admin/donations"):
        return {"GET": "donations.read", "DELETE": "donations.delete"}.get(method, POLICY_MANAGER)
    if path.startswith("/admin/social/"):
        return "chat.moderate"
    if path.startswith("/admin/feedback/"):
        return "diagnostics.read"
    if path == "/admin/ai/history":
        return "ai.history"
    if path.startswith("/admin/ai"):
        return "ai.read" if method == "GET" else "ai.write"
    if path.startswith("/admin/status/events"):
        if method == "GET":
            return "status.read"
        if method == "POST" and path.endswith(("/publish", "/updates")):
            return "status.publish"
        return None  # Draft and live operations are distinguished inside a write transaction.
    if path == "/passport/events":
        return "developer.manage"
    if path == "/lx/shared" or path.startswith("/lx/shared/"):
        return "links.read" if method == "GET" else "links.write"
    if path == "/admin/x/polls" or path.startswith("/admin/x/polls/"):
        return "x_polls.read" if method == "GET" else "x_polls.write"
    if path == "/admin" or path.startswith("/admin/"):
        return POLICY_MANAGER
    return None


def access_permission(path, method, is_media, private_ncm_playlist=False):
    if path in ("/ncm/comment", "/ncm/comment/like") or (
            (path.startswith(("/posts/", "/ncmbind/comment")) or path == "/posts") and method != "GET"):
        return "access.community"
    if path.startswith("/chat/") and method != "GET":
        return "access.chat"
    if path == "/rooms" or path.startswith("/rooms/"):
        return "access.rooms"
    if is_media or path.startswith(("/audio-sources", "/lx/source.js")) or re.fullmatch(r"/cast/\d+", path):
        return "access.playback"
    if private_ncm_playlist or path in ("/ncm/likelist", "/ncm/like", "/ncm/like/v1") or path.startswith((
            "/playlists", "/likes", "/favs", "/roaming", "/ncmbind/like", "/ncmbind/playlist", "/ncmbind/sync", "/ncmbind/import")):
        return "access.library"
    if path.startswith("/ai/"):
        return "access.ai"
    if path.startswith("/passport/apps"):
        return "access.developer"
    return None


def mutate_user(actor_id, uid, action, body):
    """Check authority and target rank under the same lock as the account write."""
    import secrets
    import cm_levels

    if not isinstance(body, dict):
        raise Error(400, "请求体须为 JSON 对象")
    policy = admin_permission(f"/admin/users/{uid}/{action}", "POST")
    # Password hashing does not need to hold the SQLite write lock.
    password_change = None
    if action == "password":
        password = body.get("password")
        if not isinstance(password, str) or not 6 <= len(password) <= 64:
            raise Error(400, "密码长度需 6~64 位")
        salt = secrets.token_hex(8)
        password_change = (cm_db.hash_password(password, salt), salt)
    on = body.get("on", True)
    if action in ("disable", "admin", "super", "owner") and type(on) is not bool:
        raise Error(400, "on 须为布尔值")
    with closing(cm_db.connect()) as db, db:
        db.execute("BEGIN IMMEDIATE")
        actor, target = _account(db, actor_id), _account(db, uid)
        if not allowed(actor, policy, overrides(actor_id, db)):
            raise Error(403, "当前账号没有这项管理权限")
        if not target:
            raise Error(404, "目标账号不存在")
        rank, target_rank = role_rank(actor), role_rank(target)
        if actor_id == uid:
            raise Error(403, "不能通过管理接口修改自己的账号")
        role_change = action in ("admin", "super", "owner")
        if not role_change and target_rank >= rank:
            raise Error(403, "只能修改角色等级低于自己的账号")
        result = {"ok": True}
        if action == "progression":
            points, level = body.get("points"), body.get("level")
            if type(points) is not int or not 0 <= points <= cm_levels.MAX_POINTS:
                raise Error(400, f"积分须为 0 至 {cm_levels.MAX_POINTS} 的整数")
            if type(level) is not int or not 1 <= level <= cm_levels.PLUS_LEVEL:
                raise Error(400, f"等级须为 1 至 {cm_levels.PLUS_LEVEL} 的整数")
            db.execute("UPDATE users SET points=?,level=? WHERE id=?", (points, level, uid))
            result.update(points=points, level=level)
        elif action == "title":
            title = cm_db.clean_title(body.get("title"))
            if len(title) > cm_db.TITLE_MAX:
                raise Error(400, f"头衔最多 {cm_db.TITLE_MAX} 字")
            db.execute("UPDATE users SET title=? WHERE id=?", (title, uid))
            result["title"] = title
        elif action == "password":
            db.execute("UPDATE users SET pass_hash=?, salt=?, token_hash='' WHERE id=?", (*password_change, uid))
        elif action == "disable":
            db.execute("UPDATE users SET disabled=? WHERE id=?", (on, uid))
            result["disabled"] = on
        elif action == "admin":
            if target_rank > 0:
                raise Error(403, "请先撤销目标账号的高级角色")
            db.execute("UPDATE users SET is_admin=? WHERE id=?", (on, uid))
            result["isAdmin"] = on
        elif action == "super":
            if rank < 1 or target_rank == 2:
                raise Error(403, "只有站长或超管可以变更超级管理员")
            if on:
                db.execute("UPDATE users SET is_admin=1,is_super=1 WHERE id=?", (uid,))
            else:
                if db.execute("SELECT COUNT(*) FROM users WHERE is_super=1").fetchone()[0] <= 1:
                    raise Error(400, "至少保留一位超级管理员")
                db.execute("UPDATE users SET is_super=0 WHERE id=?", (uid,))
            result["isSuper"] = on
        elif action == "owner":
            if rank != 2:
                raise Error(403, "只有站长可以变更站长角色")
            if on:
                db.execute("UPDATE users SET is_admin=1,is_super=1,is_owner=1 WHERE id=?", (uid,))
            else:
                if db.execute("SELECT COUNT(*) FROM users WHERE is_owner=1").fetchone()[0] <= 1:
                    raise Error(400, "至少保留一位站长")
                db.execute("UPDATE users SET is_owner=0 WHERE id=?", (uid,))
            result["isOwner"] = on
        if action in ("password", "kick") or (action == "disable" and on):
            db.execute("UPDATE passport_grants SET revoked=1 WHERE uid=? AND sid IN "
                       "(SELECT token_hash FROM sessions WHERE user_id=?)", (uid, uid))
            count = db.execute("DELETE FROM sessions WHERE user_id=?", (uid,)).rowcount
            if action == "kick":
                result["kicked"] = count
        if role_change and role_rank(_account(db, uid)) != target_rank:
            db.execute("""INSERT INTO account_permission_revisions VALUES (?,1)
                          ON CONFLICT(user_id) DO UPDATE SET revision=revision+1""", (uid,))
            db.execute("INSERT INTO account_permission_audit(user_id,actor_id,created_at,changes) VALUES (?,?,?,?)",
                       (uid, actor_id, int(time.time()), json.dumps({
                           "role": {"from": ("user", "admin", "super", "owner")[target_rank + 1],
                                    "to": ("user", "admin", "super", "owner")[role_rank(_account(db, uid)) + 1]},
                       })))
        return result
