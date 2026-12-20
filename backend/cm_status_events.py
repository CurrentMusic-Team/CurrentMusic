"""Editorial service incidents and scheduled maintenance, separate from probe data."""
from contextlib import closing
import sqlite3
import time

import cm_db
import cm_permissions as permissions
import cm_status_notifications

SCHEMA = """
CREATE TABLE IF NOT EXISTS status_events (
    id INTEGER PRIMARY KEY AUTOINCREMENT,
    kind TEXT NOT NULL,
    state TEXT NOT NULL,
    title TEXT NOT NULL,
    description TEXT NOT NULL,
    affected TEXT NOT NULL,
    impact TEXT NOT NULL,
    starts_at INTEGER NOT NULL,
    planned_end INTEGER,
    closed_at INTEGER,
    created_at INTEGER NOT NULL,
    updated_at INTEGER NOT NULL,
    published_at INTEGER,
    deleted_at INTEGER,
    revision INTEGER NOT NULL DEFAULT 1
);
CREATE TABLE IF NOT EXISTS status_event_updates (
    id INTEGER PRIMARY KEY AUTOINCREMENT,
    event_id INTEGER NOT NULL REFERENCES status_events(id),
    actor_id INTEGER NOT NULL,
    action TEXT NOT NULL,
    state TEXT NOT NULL,
    note TEXT NOT NULL,
    created_at INTEGER NOT NULL
);
CREATE INDEX IF NOT EXISTS idx_status_event_updates ON status_event_updates(event_id, id);
"""
TRANSITIONS = {
    "incident": {"investigating": ("identified", "monitoring", "resolved"),
                 "identified": ("investigating", "monitoring", "resolved"),
                 "monitoring": ("investigating", "identified", "resolved"), "resolved": ()},
    "maintenance": {"scheduled": ("in_progress", "completed", "cancelled"),
                    "in_progress": ("completed", "cancelled"), "completed": (), "cancelled": ()},
}
CLOSED = {"resolved", "completed", "cancelled"}
IMPACTS = {"notice", "degraded", "outage"}


def _error(status, message):
    raise permissions.Error(status, message)


def _field(body, key, label, limit, required=False):
    value = body.get(key, "")
    if not isinstance(value, str) or len(value.strip()) > limit or (required and not value.strip()):
        _error(400, f"{label}格式无效，最多 {limit} 字")
    # XML 1.0 feeds and status snapshot are both written from this text.
    if any(ord(char) < 32 and char not in "\r\n\t" or 0xD800 <= ord(char) <= 0xDFFF or ord(char) in (0xFFFE, 0xFFFF)
           for char in value):
        _error(400, f"{label}包含无效字符")
    return value.strip()


def _fields(body, now, kind=None):
    if not isinstance(body, dict):
        _error(400, "请填写服务事件信息")
    received_kind = body.get("kind")
    if not isinstance(received_kind, str) or received_kind not in TRANSITIONS or (kind and kind != received_kind):
        _error(400, "请选择事件类型，保存后类型固定")
    kind = received_kind
    title = _field(body, "title", "标题", 100, True)
    description = _field(body, "description", "正文", 4000, True)
    affected = _field(body, "affected", "影响范围", 160)
    impact = body.get("impact")
    if not isinstance(impact, str) or impact not in IMPACTS:
        _error(400, "请选择影响程度")
    start, end = body.get("startsAt"), body.get("plannedEnd")
    latest = now + 366 * 86400
    if type(start) is not int or not 946684800 <= start <= latest:
        _error(400, "请选择有效的开始时间")
    if kind == "maintenance" and (type(end) is not int or not start < end <= latest):
        _error(400, "预计结束时间须晚于开始时间")
    return kind, title, description, affected, impact, start, end if kind == "maintenance" else None


def _public_fields(event):
    return {"id": event["id"], "kind": event["kind"], "state": event["state"], "title": event["title"],
            "description": event["description"], "affected": event["affected"], "impact": event["impact"],
            "startsAt": event["starts_at"], "plannedEnd": event["planned_end"], "closedAt": event["closed_at"],
            "publishedAt": event["published_at"], "updatedAt": event["updated_at"]}


def _details(db, row):
    event = _public_fields(row)
    event.update(revision=row["revision"], deletedAt=row["deleted_at"],
                 nextStates=TRANSITIONS[row["kind"]][row["state"]])
    event["updates"] = [dict(id=r["id"], action=r["action"], state=r["state"], note=r["note"],
                             at=r["created_at"], actorId=r["actor_id"])
                        for r in db.execute("""SELECT * FROM status_event_updates WHERE event_id=?
                                               ORDER BY id DESC LIMIT 80""", (row["id"],))]
    return event


def _row(db, event_id):
    row = db.execute("SELECT * FROM status_events WHERE id=?", (event_id,)).fetchone()
    if row is None:
        _error(404, "事件不存在")
    return row


def _editor_grants(db, actor_id):
    user = db.execute("SELECT id, is_admin, is_super, is_owner, disabled FROM users WHERE id=?", (actor_id,)).fetchone()
    if not user:
        return set()
    values = permissions.overrides(actor_id, db)
    return {key for key in ("status.draft", "status.publish") if permissions.allowed(dict(user), key, values)}


def _record(db, event_id, actor_id, action, state, now, note=""):
    db.execute("""INSERT INTO status_event_updates(event_id,actor_id,action,state,note,created_at)
                  VALUES (?,?,?,?,?,?)""", (event_id, actor_id, action, state, note, now))


def list_events(visibility, before):
    filters = {"all": "deleted_at IS NULL", "draft": "deleted_at IS NULL AND published_at IS NULL",
               "published": "deleted_at IS NULL AND published_at IS NOT NULL", "deleted": "deleted_at IS NOT NULL"}
    if visibility not in filters or not 0 < before <= 2**63 - 1:
        _error(400, "筛选条件或分页游标无效")
    with closing(cm_db.connect()) as db:
        rows = db.execute("SELECT * FROM status_events WHERE " + filters[visibility] +
                          " AND id < ? ORDER BY id DESC LIMIT 31", (before,)).fetchall()
        return {"items": [dict(_public_fields(row), revision=row["revision"], deletedAt=row["deleted_at"])
                          for row in rows[:30]],
                "nextBefore": rows[29]["id"] if len(rows) > 30 else None}


def get_event(event_id):
    with closing(cm_db.connect()) as db:
        db.execute("BEGIN")
        return _details(db, _row(db, event_id))


def create_draft(actor_id, body):
    now = int(time.time())
    kind, *values = _fields(body, now)
    with closing(cm_db.connect()) as db, db:
        db.execute("BEGIN IMMEDIATE")
        if "status.draft" not in _editor_grants(db, actor_id):
            _error(403, "当前账号没有创建事件草稿的权限")
        state = next(iter(TRANSITIONS[kind]))
        event_id = db.execute("""
            INSERT INTO status_events(kind,state,title,description,affected,impact,starts_at,planned_end,created_at,updated_at)
            VALUES (?,?,?,?,?,?,?,?,?,?)""", (kind, state, *values, now, now)).lastrowid
        _record(db, event_id, actor_id, "draft", state, now)
        return _details(db, _row(db, event_id))


def change_event(actor_id, event_id, action, body):
    if not isinstance(body, dict) or type(body.get("revision")) is not int:
        _error(400, "需要有效的事件版本号")
    now = int(time.time())
    with closing(cm_db.connect()) as db, db:
        db.execute("BEGIN IMMEDIATE")
        grants = _editor_grants(db, actor_id)
        if not grants:
            _error(403, "当前账号没有这项事件操作权限")
        row = _row(db, event_id)
        draft_action = not row["published_at"] and action in ("edit", "delete", "restore")
        if ("status.draft" if draft_action else "status.publish") not in grants:
            _error(403, "当前账号没有这项事件操作权限")
        if body["revision"] != row["revision"]:
            _error(409, "该事件已被更新，请重新加载后再操作")
        if bool(row["deleted_at"]) != (action == "restore"):
            _error(409, "事件已删除或已经恢复")
        state = row["state"]
        note = ""
        if action == "edit":
            _, title, description, affected, impact, start, end = _fields(body, now, row["kind"])
            if row["closed_at"] is not None and start > row["closed_at"]:
                _error(400, "开始时间不得晚于结束时间")
            if row["published_at"] and row["kind"] == "incident" and start > now:
                _error(400, "故障开始时间不得晚于当前时间")
            db.execute("""UPDATE status_events SET title=?,description=?,affected=?,impact=?,starts_at=?,planned_end=?
                          WHERE id=?""", (title, description, affected, impact, start, end, event_id))
        elif action == "publish":
            if row["published_at"]:
                _error(409, "事件已发布")
            if row["kind"] == "incident" and row["starts_at"] > now:
                _error(400, "故障开始时间不得晚于当前时间")
            db.execute("UPDATE status_events SET published_at=? WHERE id=?", (now, event_id))
        elif action == "update":
            if not row["published_at"]:
                _error(409, "请先发布事件")
            desired = body.get("state")
            if not isinstance(desired, str) or (desired != state and desired not in TRANSITIONS[row["kind"]][state]):
                _error(400, "不支持此事件状态变更")
            if desired == "in_progress" and row["starts_at"] > now:
                _error(400, "维护开始前可先修改计划时间")
            note = _field(body, "note", "进展", 2000, True)
            state = desired
            closed_at = (row["closed_at"] or now) if desired in CLOSED else None
            db.execute("UPDATE status_events SET state=?,closed_at=? WHERE id=?", (state, closed_at, event_id))
        elif action in ("delete", "restore"):
            db.execute("UPDATE status_events SET deleted_at=? WHERE id=?", (now if action == "delete" else None, event_id))
        else:
            _error(400, "未知的事件操作")
        db.execute("UPDATE status_events SET revision=revision+1,updated_at=? WHERE id=?", (now, event_id))
        _record(db, event_id, actor_id, action, state, now, note)
        updated = _row(db, event_id)
        event = _details(db, updated)
        if action != "edit" or any(updated[k] != row[k] for k in (
                "title", "description", "affected", "impact", "starts_at", "planned_end")):
            cm_status_notifications.editorial_changed(db, event, action, note, now)
        return event


def public_events(db, since):
    """Read published events and public timeline entries using a read-only connection."""
    db.row_factory = sqlite3.Row
    rows = db.execute("""SELECT * FROM status_events
                         WHERE published_at IS NOT NULL AND deleted_at IS NULL
                           AND (closed_at IS NULL OR closed_at>=?)
                         ORDER BY starts_at DESC, id DESC LIMIT 100""", (since,)).fetchall()
    if not rows:
        return []
    events = {row["id"]: dict(_public_fields(row), updates=[]) for row in rows}
    marks = ",".join("?" for _ in rows)
    for row in db.execute(f"""SELECT * FROM status_event_updates
                             WHERE event_id IN ({marks}) AND action IN ('publish','update')
                             ORDER BY id DESC""", tuple(events)):
        updates = events[row["event_id"]]["updates"]
        if len(updates) < 30:
            updates.append(dict(id=row["id"], state=row["state"], note=row["note"], at=row["created_at"]))
    return list(events.values())
