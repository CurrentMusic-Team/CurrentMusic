"""CurrentMusicX CI feature polls: voting, adoption decisions, and immutable history."""
from contextlib import closing
import re
import time

import cm_db
import cm_permissions as permissions

CHANNELS = ("ci", "stable", "all")
VOTE_CHANNELS = ("", "ci", "stable")
STATUSES = ("draft", "active", "closed", "archived")
CREATE_STATUSES = ("draft", "active")
PUBLIC_STATUSES = ("active", "closed", "all")
DECISIONS = ("pending", "adopted", "removed", "iterating")
VOTES = ("like", "dislike")
RECORD_ACTIONS = ("vote", "change", "withdraw")

_FEATURE_KEY_RE = re.compile(r"^[A-Za-z0-9][A-Za-z0-9._:-]{0,63}$")
_VERSION_RE = re.compile(r"^[vV]?(\d+)\.(\d+)\.(\d+)(?:-ci\.(\d+))?(?:\+[A-Za-z0-9._-]+)?$")

SCHEMA = """
CREATE TABLE IF NOT EXISTS x_feature_polls (
    id INTEGER PRIMARY KEY AUTOINCREMENT,
    feature_key TEXT NOT NULL DEFAULT '',
    title TEXT NOT NULL,
    summary TEXT NOT NULL DEFAULT '',
    detail TEXT NOT NULL DEFAULT '',
    channel TEXT NOT NULL DEFAULT 'ci',
    min_version TEXT NOT NULL DEFAULT '',
    status TEXT NOT NULL DEFAULT 'active',
    decision TEXT NOT NULL DEFAULT 'pending',
    decision_note TEXT NOT NULL DEFAULT '',
    pinned INTEGER NOT NULL DEFAULT 0,
    starts_at INTEGER NOT NULL DEFAULT 0,
    ends_at INTEGER,
    like_count INTEGER NOT NULL DEFAULT 0,
    dislike_count INTEGER NOT NULL DEFAULT 0,
    created_by INTEGER NOT NULL,
    updated_by INTEGER NOT NULL,
    closed_at INTEGER,
    decided_at INTEGER,
    created_at INTEGER NOT NULL,
    updated_at INTEGER NOT NULL,
    revision INTEGER NOT NULL DEFAULT 1
);
CREATE INDEX IF NOT EXISTS idx_x_polls_status_channel
    ON x_feature_polls(status, channel, pinned DESC, id DESC);
CREATE INDEX IF NOT EXISTS idx_x_polls_feature_key
    ON x_feature_polls(feature_key);

CREATE TABLE IF NOT EXISTS x_feature_poll_votes (
    poll_id INTEGER NOT NULL REFERENCES x_feature_polls(id),
    user_id INTEGER NOT NULL REFERENCES users(id) ON DELETE CASCADE,
    vote TEXT NOT NULL CHECK(vote IN ('like', 'dislike')),
    comment TEXT NOT NULL DEFAULT '',
    app_version TEXT NOT NULL DEFAULT '',
    channel TEXT NOT NULL DEFAULT '',
    created_at INTEGER NOT NULL,
    updated_at INTEGER NOT NULL,
    PRIMARY KEY (poll_id, user_id)
) WITHOUT ROWID;
CREATE INDEX IF NOT EXISTS idx_x_poll_votes_poll_updated
    ON x_feature_poll_votes(poll_id, updated_at DESC);

CREATE TABLE IF NOT EXISTS x_feature_poll_vote_records (
    id INTEGER PRIMARY KEY AUTOINCREMENT,
    poll_id INTEGER NOT NULL REFERENCES x_feature_polls(id),
    user_id INTEGER NOT NULL,
    action TEXT NOT NULL CHECK(action IN ('vote', 'change', 'withdraw')),
    previous_vote TEXT NOT NULL DEFAULT '',
    vote TEXT NOT NULL DEFAULT '',
    comment TEXT NOT NULL DEFAULT '',
    app_version TEXT NOT NULL DEFAULT '',
    channel TEXT NOT NULL DEFAULT '',
    created_at INTEGER NOT NULL
);
CREATE INDEX IF NOT EXISTS idx_x_poll_vote_records_poll_id
    ON x_feature_poll_vote_records(poll_id, id DESC);
CREATE INDEX IF NOT EXISTS idx_x_poll_vote_records_user_id
    ON x_feature_poll_vote_records(user_id, id DESC);

CREATE TABLE IF NOT EXISTS x_feature_poll_admin_logs (
    id INTEGER PRIMARY KEY AUTOINCREMENT,
    poll_id INTEGER NOT NULL REFERENCES x_feature_polls(id),
    actor_id INTEGER NOT NULL,
    action TEXT NOT NULL,
    status TEXT NOT NULL,
    decision TEXT NOT NULL,
    note TEXT NOT NULL DEFAULT '',
    created_at INTEGER NOT NULL
);
CREATE INDEX IF NOT EXISTS idx_x_poll_admin_logs_poll_id
    ON x_feature_poll_admin_logs(poll_id, id DESC);
"""


def _error(status, message):
    raise permissions.Error(status, message)


def _clean_text(value, label, limit, required=False):
    if value is None:
        value = ""
    if not isinstance(value, str):
        _error(400, f"{label}格式无效")
    text = value.strip()
    if required and not text:
        _error(400, f"请填写{label}")
    if len(text) > limit:
        _error(400, f"{label}过长，最多 {limit} 字")
    if any(
        (ord(ch) < 32 and ch not in "\r\n\t")
        or 0xD800 <= ord(ch) <= 0xDFFF
        or ord(ch) in (0xFFFE, 0xFFFF)
        for ch in text
    ):
        _error(400, f"{label}包含无效字符")
    return text


def _clean_feature_key(value):
    if value is None or value == "":
        return ""
    if not isinstance(value, str):
        _error(400, "featureKey 格式无效")
    key = value.strip()
    if key and not _FEATURE_KEY_RE.fullmatch(key):
        _error(400, "featureKey 仅允许字母、数字及 . _ : -，最长 64 字符")
    return key


def _parse_version(raw):
    if not isinstance(raw, str):
        return None
    m = _VERSION_RE.fullmatch(raw.strip())
    if not m:
        return None
    major, minor, patch, ci = m.groups()
    return (int(major), int(minor), int(patch), 1 if ci is not None else 0, int(ci) if ci is not None else 0)


def _clean_min_version(value):
    if value is None or value == "":
        return ""
    if not isinstance(value, str):
        _error(400, "minVersion 格式无效")
    text = value.strip()
    if not text:
        return ""
    if len(text) > 64 or _parse_version(text) is None:
        _error(400, "minVersion 格式无效，示例：1.3.6 或 1.3.6-ci.323")
    return text


def _clean_app_version(value):
    if value is None or value == "":
        return ""
    return _clean_text(value, "客户端版本", 64)


def _clean_vote_channel(value):
    if value is None or value == "":
        return ""
    if not isinstance(value, str):
        _error(400, "channel 格式无效")
    ch = value.strip().lower()
    if ch not in VOTE_CHANNELS:
        _error(400, "channel 仅支持 ci 或 stable")
    return ch


def _counts(like_count, dislike_count):
    like = max(0, int(like_count or 0))
    dislike = max(0, int(dislike_count or 0))
    total = like + dislike
    return {
        "like": like,
        "dislike": dislike,
        "total": total,
        "approvalRate": round(like / total, 4) if total else None,
    }


def _accepting_votes(row, now):
    if row["status"] != "active":
        return False
    if row["starts_at"] and row["starts_at"] > now:
        return False
    if row["ends_at"] is not None and now >= row["ends_at"]:
        return False
    return True


def _vote_out(row):
    if not row:
        return None
    return {
        "vote": row["vote"],
        "comment": row["comment"],
        "appVersion": row["app_version"],
        "channel": row["channel"],
        "createdAt": row["created_at"],
        "updatedAt": row["updated_at"],
    }


def _poll_public_out(row, now, my_vote=None):
    return {
        "id": row["id"],
        "featureKey": row["feature_key"],
        "title": row["title"],
        "summary": row["summary"],
        "detail": row["detail"],
        "channel": row["channel"],
        "minVersion": row["min_version"],
        "status": row["status"],
        "acceptingVotes": _accepting_votes(row, now),
        "decision": row["decision"],
        "decisionNote": row["decision_note"],
        "pinned": bool(row["pinned"]),
        "startsAt": row["starts_at"],
        "endsAt": row["ends_at"],
        "closedAt": row["closed_at"],
        "decidedAt": row["decided_at"],
        "createdAt": row["created_at"],
        "updatedAt": row["updated_at"],
        "counts": _counts(row["like_count"], row["dislike_count"]),
        "myVote": _vote_out(my_vote),
    }


def _poll_admin_out(row, now, created_by_name="", record_count=0):
    data = _poll_public_out(row, now)
    data.pop("myVote", None)
    data.update({
        "revision": row["revision"],
        "createdBy": row["created_by"],
        "updatedBy": row["updated_by"],
        "createdByName": created_by_name or "",
        "recordCount": int(record_count or 0),
    })
    return data


def _require_poll(db, poll_id):
    row = db.execute("SELECT * FROM x_feature_polls WHERE id=?", (poll_id,)).fetchone()
    if row is None:
        _error(404, "投票不存在")
    return row


def _record_admin_log(db, poll_id, actor_id, action, status, decision, now, note=""):
    db.execute(
        """INSERT INTO x_feature_poll_admin_logs
           (poll_id, actor_id, action, status, decision, note, created_at)
           VALUES (?,?,?,?,?,?,?)""",
        (poll_id, actor_id, action, status, decision, note, now),
    )


def _validate_meta(body, is_create=False):
    if not isinstance(body, dict):
        _error(400, "请求体须为 JSON 对象")
    title = _clean_text(body.get("title"), "投票标题", 80, required=True)
    summary = _clean_text(body.get("summary"), "功能简介", 600)
    detail = _clean_text(body.get("detail"), "详细说明", 4000)
    feature_key = _clean_feature_key(body.get("featureKey"))
    raw_channel = body.get("channel", "ci")
    if not isinstance(raw_channel, str) or raw_channel.strip().lower() not in CHANNELS:
        _error(400, "channel 仅支持 ci、stable 或 all")
    channel = raw_channel.strip().lower()
    min_version = _clean_min_version(body.get("minVersion"))
    pinned = body.get("pinned", False)
    if type(pinned) is not bool:
        _error(400, "pinned 须为布尔值")
    starts_at = body.get("startsAt", 0)
    if starts_at is None:
        starts_at = 0
    if type(starts_at) is not int or starts_at < 0 or starts_at > 4102444800:
        _error(400, "startsAt 须为有效的 Unix 秒时间戳或 0")
    ends_at = body.get("endsAt", None)
    if ends_at is not None:
        if type(ends_at) is not int or ends_at <= 0 or ends_at > 4102444800:
            _error(400, "endsAt 须为有效的 Unix 秒时间戳或 null")
        if starts_at and ends_at <= starts_at:
            _error(400, "截止时间须晚于开始时间")
    status = "active"
    if is_create:
        raw_status = body.get("status", "active")
        if not isinstance(raw_status, str) or raw_status not in CREATE_STATUSES:
            _error(400, "创建时 status 仅支持 draft 或 active")
        status = raw_status
    return {
        "feature_key": feature_key,
        "title": title,
        "summary": summary,
        "detail": detail,
        "channel": channel,
        "min_version": min_version,
        "pinned": 1 if pinned else 0,
        "starts_at": starts_at,
        "ends_at": ends_at,
        "status": status,
    }


def _validate_int_range(value, label, minimum, maximum):
    if type(value) is not int or not minimum <= value <= maximum:
        _error(400, f"{label} 须为 {minimum} 至 {maximum} 的整数")
    return value


def _version_matches(min_version, app_version):
    if not min_version:
        return True
    target = _parse_version(min_version)
    if target is None:
        return False
    current = _parse_version(app_version)
    if current is None:
        return False
    return current >= target


# ---------- Public / Client API ----------

def list_public_polls(user_id, channel="ci", status="active", app_version="", unvoted_only=False, limit=20):
    channel = (channel or "ci").strip().lower()
    status = (status or "active").strip().lower()
    if channel not in CHANNELS:
        _error(400, "channel 仅支持 ci、stable 或 all")
    if status not in PUBLIC_STATUSES:
        _error(400, "status 仅支持 active、closed 或 all")
    _validate_int_range(limit, "limit", 1, 50)
    app_version = _clean_app_version(app_version)
    now = int(time.time())

    where = []
    params = []
    if channel == "ci":
        where.append("p.channel IN ('ci', 'all')")
    elif channel == "stable":
        where.append("p.channel IN ('stable', 'all')")

    if status == "active":
        where.append("p.status = 'active' AND (p.starts_at = 0 OR p.starts_at <= ?) AND (p.ends_at IS NULL OR p.ends_at > ?)")
        params.extend([now, now])
    elif status == "closed":
        where.append("(p.status = 'closed' OR (p.status = 'active' AND p.ends_at IS NOT NULL AND p.ends_at <= ?))")
        params.append(now)
    else:
        where.append("p.status IN ('active', 'closed') AND (p.starts_at = 0 OR p.starts_at <= ?)")
        params.append(now)

    join_sql = ""
    select_vote = ""
    if user_id:
        join_sql = "LEFT JOIN x_feature_poll_votes v ON v.poll_id = p.id AND v.user_id = ?"
        select_vote = (
            ", v.vote AS my_vote, v.comment AS my_comment, v.app_version AS my_app_version,"
            " v.channel AS my_channel, v.created_at AS my_created_at, v.updated_at AS my_updated_at"
        )
        params = [user_id] + params
        if unvoted_only:
            where.append("v.user_id IS NULL")

    sql = (
        f"SELECT p.*{select_vote} FROM x_feature_polls p {join_sql}"
        f" WHERE {' AND '.join(where)}"
        " ORDER BY p.pinned DESC, p.id DESC"
    )
    with closing(cm_db.connect()) as db:
        rows = db.execute(sql, tuple(params)).fetchall()

    items = []
    for row in rows:
        if not _version_matches(row["min_version"], app_version):
            continue
        my_vote = None
        if user_id and row["my_vote"] is not None:
            my_vote = {
                "vote": row["my_vote"],
                "comment": row["my_comment"],
                "appVersion": row["my_app_version"],
                "channel": row["my_channel"],
                "createdAt": row["my_created_at"],
                "updatedAt": row["my_updated_at"],
            }
        item = _poll_public_out(row, now)
        item["myVote"] = my_vote
        items.append(item)
        if len(items) >= limit:
            break
    return {
        "items": items,
        "count": len(items),
        "authenticated": bool(user_id),
        "serverTime": now,
    }


def get_public_poll(poll_id, user_id):
    now = int(time.time())
    with closing(cm_db.connect()) as db:
        row = db.execute("SELECT * FROM x_feature_polls WHERE id=?", (poll_id,)).fetchone()
        if row is None or row["status"] == "draft":
            _error(404, "投票不存在")
        vote_row = None
        if user_id:
            vote_row = db.execute(
                "SELECT * FROM x_feature_poll_votes WHERE poll_id=? AND user_id=?",
                (poll_id, user_id),
            ).fetchone()
    item = _poll_public_out(row, now, vote_row)
    item["authenticated"] = bool(user_id)
    item["serverTime"] = now
    return item


def cast_vote(poll_id, user_id, body):
    if not isinstance(body, dict):
        _error(400, "请求体须为 JSON 对象")
    vote = body.get("vote")
    if not isinstance(vote, str) or vote not in VOTES:
        _error(400, "vote 仅支持 like 或 dislike")
    comment = _clean_text(body.get("comment"), "投票理由", 300)
    app_version = _clean_app_version(body.get("appVersion"))
    channel = _clean_vote_channel(body.get("channel"))
    now = int(time.time())

    with closing(cm_db.connect()) as db, db:
        db.execute("BEGIN IMMEDIATE")
        poll = _require_poll(db, poll_id)
        if not _accepting_votes(poll, now):
            _error(409, "该投票尚未开始或已结束")
        existing = db.execute(
            "SELECT * FROM x_feature_poll_votes WHERE poll_id=? AND user_id=?",
            (poll_id, user_id),
        ).fetchone()
        if existing and existing["vote"] == vote and existing["comment"] == comment:
            return {
                "ok": True,
                "changed": False,
                "action": "unchanged",
                "pollId": poll_id,
                "counts": _counts(poll["like_count"], poll["dislike_count"]),
                "myVote": _vote_out(existing),
            }
        if existing:
            prev_vote = existing["vote"]
            action = "change"
            db.execute(
                """UPDATE x_feature_poll_votes
                   SET vote=?, comment=?, app_version=?, channel=?, updated_at=?
                   WHERE poll_id=? AND user_id=?""",
                (vote, comment, app_version, channel, now, poll_id, user_id),
            )
            if vote != prev_vote:
                like_delta = 1 if vote == "like" else -1
                dislike_delta = -like_delta
                db.execute(
                    """UPDATE x_feature_polls
                       SET like_count=MAX(0, like_count + ?),
                           dislike_count=MAX(0, dislike_count + ?),
                           updated_at=?
                       WHERE id=?""",
                    (like_delta, dislike_delta, now, poll_id),
                )
            else:
                db.execute("UPDATE x_feature_polls SET updated_at=? WHERE id=?", (now, poll_id))
        else:
            prev_vote = ""
            action = "vote"
            db.execute(
                """INSERT INTO x_feature_poll_votes
                   (poll_id, user_id, vote, comment, app_version, channel, created_at, updated_at)
                   VALUES (?,?,?,?,?,?,?,?)""",
                (poll_id, user_id, vote, comment, app_version, channel, now, now),
            )
            col = "like_count" if vote == "like" else "dislike_count"
            db.execute(
                f"UPDATE x_feature_polls SET {col}={col}+1, updated_at=? WHERE id=?",
                (now, poll_id),
            )

        db.execute(
            """INSERT INTO x_feature_poll_vote_records
               (poll_id, user_id, action, previous_vote, vote, comment, app_version, channel, created_at)
               VALUES (?,?,?,?,?,?,?,?,?)""",
            (poll_id, user_id, action, prev_vote, vote, comment, app_version, channel, now),
        )
        updated_poll = db.execute(
            "SELECT like_count, dislike_count FROM x_feature_polls WHERE id=?", (poll_id,)
        ).fetchone()
        updated_vote = db.execute(
            "SELECT * FROM x_feature_poll_votes WHERE poll_id=? AND user_id=?",
            (poll_id, user_id),
        ).fetchone()
    return {
        "ok": True,
        "changed": True,
        "action": action,
        "pollId": poll_id,
        "counts": _counts(updated_poll["like_count"], updated_poll["dislike_count"]),
        "myVote": _vote_out(updated_vote),
    }


def withdraw_vote(poll_id, user_id, body=None):
    app_version = ""
    channel = ""
    if isinstance(body, dict):
        app_version = _clean_app_version(body.get("appVersion"))
        channel = _clean_vote_channel(body.get("channel"))
    now = int(time.time())

    with closing(cm_db.connect()) as db, db:
        db.execute("BEGIN IMMEDIATE")
        poll = _require_poll(db, poll_id)
        if not _accepting_votes(poll, now):
            _error(409, "该投票已结束，无法撤回投票")
        existing = db.execute(
            "SELECT * FROM x_feature_poll_votes WHERE poll_id=? AND user_id=?",
            (poll_id, user_id),
        ).fetchone()
        if not existing:
            return {
                "ok": True,
                "withdrawn": False,
                "pollId": poll_id,
                "counts": _counts(poll["like_count"], poll["dislike_count"]),
                "myVote": None,
            }
        prev_vote = existing["vote"]
        db.execute(
            "DELETE FROM x_feature_poll_votes WHERE poll_id=? AND user_id=?",
            (poll_id, user_id),
        )
        col = "like_count" if prev_vote == "like" else "dislike_count"
        db.execute(
            f"UPDATE x_feature_polls SET {col}=MAX(0, {col}-1), updated_at=? WHERE id=?",
            (now, poll_id),
        )
        db.execute(
            """INSERT INTO x_feature_poll_vote_records
               (poll_id, user_id, action, previous_vote, vote, comment, app_version, channel, created_at)
               VALUES (?,?,?,?,?,?,?,?,?)""",
            (
                poll_id,
                user_id,
                "withdraw",
                prev_vote,
                "",
                "",
                app_version or existing["app_version"],
                channel or existing["channel"],
                now,
            ),
        )
        updated_poll = db.execute(
            "SELECT like_count, dislike_count FROM x_feature_polls WHERE id=?", (poll_id,)
        ).fetchone()
    return {
        "ok": True,
        "withdrawn": True,
        "pollId": poll_id,
        "counts": _counts(updated_poll["like_count"], updated_poll["dislike_count"]),
        "myVote": None,
    }


# ---------- Admin API ----------

def _admin_details(db, poll_id, now):
    row = db.execute(
        """SELECT p.*, COALESCE(NULLIF(u.nickname, ''), u.username, '') AS created_by_name,
                  (SELECT COUNT(*) FROM x_feature_poll_vote_records r WHERE r.poll_id = p.id) AS record_count
           FROM x_feature_polls p
           LEFT JOIN users u ON u.id = p.created_by
           WHERE p.id = ?""",
        (poll_id,),
    ).fetchone()
    if row is None:
        _error(404, "投票不存在")
    item = _poll_admin_out(row, now, row["created_by_name"], row["record_count"])
    breakdown_rows = db.execute(
        """SELECT CASE WHEN app_version = '' THEN '未知版本' ELSE app_version END AS ver,
                  SUM(CASE WHEN vote = 'like' THEN 1 ELSE 0 END) AS likes,
                  SUM(CASE WHEN vote = 'dislike' THEN 1 ELSE 0 END) AS dislikes
           FROM x_feature_poll_votes
           WHERE poll_id = ?
           GROUP BY ver
           ORDER BY (likes + dislikes) DESC, ver DESC""",
        (poll_id,),
    ).fetchall()
    item["versionBreakdown"] = [
        {
            "appVersion": r["ver"],
            "like": int(r["likes"] or 0),
            "dislike": int(r["dislikes"] or 0),
            "total": int((r["likes"] or 0) + (r["dislikes"] or 0)),
        }
        for r in breakdown_rows
    ]
    log_rows = db.execute(
        """SELECT l.*, COALESCE(u.username, '') AS actor_username,
                  COALESCE(u.nickname, '') AS actor_nickname
           FROM x_feature_poll_admin_logs l
           LEFT JOIN users u ON u.id = l.actor_id
           WHERE l.poll_id = ?
           ORDER BY l.id DESC
           LIMIT 50""",
        (poll_id,),
    ).fetchall()
    item["adminLogs"] = [
        {
            "id": r["id"],
            "actorId": r["actor_id"],
            "actorUsername": r["actor_username"],
            "actorNickname": r["actor_nickname"],
            "action": r["action"],
            "status": r["status"],
            "decision": r["decision"],
            "note": r["note"],
            "at": r["created_at"],
        }
        for r in log_rows
    ]
    return item


def admin_list_polls(status="all", channel="all", decision="all", query="", limit=30, offset=0):
    status = (status or "all").strip().lower()
    channel = (channel or "all").strip().lower()
    decision = (decision or "all").strip().lower()
    if status not in ("all", *STATUSES):
        _error(400, "无效的 status 筛选值")
    if channel not in ("all", *CHANNELS):
        _error(400, "无效的 channel 筛选值")
    if decision not in ("all", *DECISIONS):
        _error(400, "无效的 decision 筛选值")
    _validate_int_range(limit, "limit", 1, 100)
    if type(offset) is not int or offset < 0:
        _error(400, "offset 须为非负整数")
    keyword = (query or "").strip()
    now = int(time.time())

    where = []
    params = []
    if status != "all":
        where.append("p.status = ?")
        params.append(status)
    if channel != "all":
        where.append("p.channel = ?")
        params.append(channel)
    if decision != "all":
        where.append("p.decision = ?")
        params.append(decision)
    if keyword:
        like = f"%{keyword}%"
        where.append("(p.title LIKE ? OR p.feature_key LIKE ? OR p.summary LIKE ?)")
        params.extend([like, like, like])
    where_sql = f" WHERE {' AND '.join(where)}" if where else ""

    with closing(cm_db.connect()) as db:
        total = db.execute(f"SELECT COUNT(*) FROM x_feature_polls p{where_sql}", tuple(params)).fetchone()[0]
        rows = db.execute(
            f"""SELECT p.*, COALESCE(NULLIF(u.nickname, ''), u.username, '') AS created_by_name,
                       (SELECT COUNT(*) FROM x_feature_poll_vote_records r WHERE r.poll_id = p.id) AS record_count
                FROM x_feature_polls p
                LEFT JOIN users u ON u.id = p.created_by
                {where_sql}
                ORDER BY p.pinned DESC, p.id DESC
                LIMIT ? OFFSET ?""",
            (*params, limit, offset),
        ).fetchall()
        summary_row = db.execute(
            """SELECT COUNT(*) AS total_polls,
                      SUM(CASE WHEN status='active' THEN 1 ELSE 0 END) AS active_polls,
                      SUM(CASE WHEN status='closed' THEN 1 ELSE 0 END) AS closed_polls,
                      SUM(CASE WHEN decision='adopted' THEN 1 ELSE 0 END) AS adopted_polls,
                      SUM(CASE WHEN decision='removed' THEN 1 ELSE 0 END) AS removed_polls,
                      SUM(like_count + dislike_count) AS total_votes
               FROM x_feature_polls"""
        ).fetchone()
    return {
        "items": [_poll_admin_out(r, now, r["created_by_name"], r["record_count"]) for r in rows],
        "total": int(total),
        "limit": limit,
        "offset": offset,
        "summary": {
            "totalPolls": int(summary_row["total_polls"] or 0),
            "activePolls": int(summary_row["active_polls"] or 0),
            "closedPolls": int(summary_row["closed_polls"] or 0),
            "adoptedPolls": int(summary_row["adopted_polls"] or 0),
            "removedPolls": int(summary_row["removed_polls"] or 0),
            "totalVotes": int(summary_row["total_votes"] or 0),
        },
    }


def admin_get_poll(poll_id):
    now = int(time.time())
    with closing(cm_db.connect()) as db:
        db.execute("BEGIN")
        return _admin_details(db, poll_id, now)


def admin_create_poll(actor_id, body):
    meta = _validate_meta(body, is_create=True)
    now = int(time.time())
    with closing(cm_db.connect()) as db, db:
        db.execute("BEGIN IMMEDIATE")
        poll_id = db.execute(
            """INSERT INTO x_feature_polls
               (feature_key, title, summary, detail, channel, min_version, status,
                pinned, starts_at, ends_at, created_by, updated_by, created_at, updated_at, revision)
               VALUES (?,?,?,?,?,?,?,?,?,?,?,?,?,?,1)""",
            (
                meta["feature_key"],
                meta["title"],
                meta["summary"],
                meta["detail"],
                meta["channel"],
                meta["min_version"],
                meta["status"],
                meta["pinned"],
                meta["starts_at"],
                meta["ends_at"],
                actor_id,
                actor_id,
                now,
                now,
            ),
        ).lastrowid
        _record_admin_log(db, poll_id, actor_id, "create", meta["status"], "pending", now)
        return _admin_details(db, poll_id, now)


def admin_update_poll(actor_id, poll_id, body):
    if not isinstance(body, dict) or type(body.get("revision")) is not int:
        _error(400, "需要有效的版本号 revision")
    meta = _validate_meta(body, is_create=False)
    now = int(time.time())
    with closing(cm_db.connect()) as db, db:
        db.execute("BEGIN IMMEDIATE")
        row = _require_poll(db, poll_id)
        if body["revision"] != row["revision"]:
            _error(409, "投票已被更新，请重新加载后再操作")
        db.execute(
            """UPDATE x_feature_polls
               SET feature_key=?, title=?, summary=?, detail=?, channel=?, min_version=?,
                   pinned=?, starts_at=?, ends_at=?, updated_by=?, updated_at=?, revision=revision+1
               WHERE id=?""",
            (
                meta["feature_key"],
                meta["title"],
                meta["summary"],
                meta["detail"],
                meta["channel"],
                meta["min_version"],
                meta["pinned"],
                meta["starts_at"],
                meta["ends_at"],
                actor_id,
                now,
                poll_id,
            ),
        )
        _record_admin_log(db, poll_id, actor_id, "edit", row["status"], row["decision"], now)
        return _admin_details(db, poll_id, now)


def admin_set_status(actor_id, poll_id, body):
    if not isinstance(body, dict) or type(body.get("revision")) is not int:
        _error(400, "需要有效的版本号 revision")
    status = body.get("status")
    if not isinstance(status, str) or status not in STATUSES:
        _error(400, "status 仅支持 draft、active、closed 或 archived")
    note = _clean_text(body.get("note"), "操作备注", 500)
    now = int(time.time())
    with closing(cm_db.connect()) as db, db:
        db.execute("BEGIN IMMEDIATE")
        row = _require_poll(db, poll_id)
        if body["revision"] != row["revision"]:
            _error(409, "投票已被更新，请重新加载后再操作")
        if status == "active" and row["ends_at"] is not None and row["ends_at"] <= now:
            _error(400, "截止时间已过，请先调整或清空截止时间后再重新开启")
        closed_at = (row["closed_at"] or now) if status in ("closed", "archived") else None
        db.execute(
            """UPDATE x_feature_polls
               SET status=?, closed_at=?, updated_by=?, updated_at=?, revision=revision+1
               WHERE id=?""",
            (status, closed_at, actor_id, now, poll_id),
        )
        _record_admin_log(db, poll_id, actor_id, "status", status, row["decision"], now, note)
        return _admin_details(db, poll_id, now)


def admin_set_decision(actor_id, poll_id, body):
    if not isinstance(body, dict) or type(body.get("revision")) is not int:
        _error(400, "需要有效的版本号 revision")
    decision = body.get("decision")
    if not isinstance(decision, str) or decision not in DECISIONS:
        _error(400, "decision 仅支持 pending、adopted、removed 或 iterating")
    decision_note = _clean_text(body.get("decisionNote"), "采纳结论说明", 1000)
    close_poll = body.get("closePoll", False)
    if type(close_poll) is not bool:
        _error(400, "closePoll 须为布尔值")
    now = int(time.time())
    with closing(cm_db.connect()) as db, db:
        db.execute("BEGIN IMMEDIATE")
        row = _require_poll(db, poll_id)
        if body["revision"] != row["revision"]:
            _error(409, "投票已被更新，请重新加载后再操作")
        new_status = row["status"]
        closed_at = row["closed_at"]
        if close_poll and row["status"] in ("draft", "active"):
            new_status = "closed"
            closed_at = row["closed_at"] or now
        decided_at = None if decision == "pending" else now
        db.execute(
            """UPDATE x_feature_polls
               SET decision=?, decision_note=?, decided_at=?, status=?, closed_at=?,
                   updated_by=?, updated_at=?, revision=revision+1
               WHERE id=?""",
            (decision, decision_note, decided_at, new_status, closed_at, actor_id, now, poll_id),
        )
        _record_admin_log(db, poll_id, actor_id, "decision", new_status, decision, now, decision_note)
        return _admin_details(db, poll_id, now)


def admin_list_votes(poll_id, vote="all", limit=50, offset=0):
    vote = (vote or "all").strip().lower()
    if vote not in ("all", *VOTES):
        _error(400, "vote 筛选仅支持 all、like 或 dislike")
    _validate_int_range(limit, "limit", 1, 100)
    if type(offset) is not int or offset < 0:
        _error(400, "offset 须为非负整数")
    where = ["v.poll_id = ?"]
    params = [poll_id]
    if vote != "all":
        where.append("v.vote = ?")
        params.append(vote)
    where_sql = " AND ".join(where)
    with closing(cm_db.connect()) as db:
        _require_poll(db, poll_id)
        total = db.execute(f"SELECT COUNT(*) FROM x_feature_poll_votes v WHERE {where_sql}", tuple(params)).fetchone()[0]
        rows = db.execute(
            f"""SELECT v.*, COALESCE(u.username, '') AS username, COALESCE(u.nickname, '') AS nickname
                FROM x_feature_poll_votes v
                LEFT JOIN users u ON u.id = v.user_id
                WHERE {where_sql}
                ORDER BY v.updated_at DESC, v.user_id DESC
                LIMIT ? OFFSET ?""",
            (*params, limit, offset),
        ).fetchall()
    return {
        "items": [
            {
                "userId": r["user_id"],
                "username": r["username"],
                "nickname": r["nickname"],
                "vote": r["vote"],
                "comment": r["comment"],
                "appVersion": r["app_version"],
                "channel": r["channel"],
                "createdAt": r["created_at"],
                "updatedAt": r["updated_at"],
            }
            for r in rows
        ],
        "total": int(total),
        "limit": limit,
        "offset": offset,
    }


def admin_list_records(poll_id=None, action="all", user_id=None, before=2**63 - 1, limit=50):
    action = (action or "all").strip().lower()
    if action not in ("all", *RECORD_ACTIONS):
        _error(400, "action 筛选仅支持 all、vote、change 或 withdraw")
    _validate_int_range(limit, "limit", 1, 100)
    if type(before) is not int or not 0 < before <= 2**63 - 1:
        _error(400, "无效的分页游标 before")
    where = ["r.id < ?"]
    params = [before]
    if poll_id is not None:
        where.append("r.poll_id = ?")
        params.append(poll_id)
    if action != "all":
        where.append("r.action = ?")
        params.append(action)
    if user_id is not None:
        where.append("r.user_id = ?")
        params.append(user_id)
    where_sql = " AND ".join(where)
    with closing(cm_db.connect()) as db:
        if poll_id is not None:
            _require_poll(db, poll_id)
        rows = db.execute(
            f"""SELECT r.*, COALESCE(u.username, '') AS username, COALESCE(u.nickname, '') AS nickname,
                       COALESCE(p.title, '') AS poll_title, COALESCE(p.feature_key, '') AS feature_key
                FROM x_feature_poll_vote_records r
                LEFT JOIN users u ON u.id = r.user_id
                LEFT JOIN x_feature_polls p ON p.id = r.poll_id
                WHERE {where_sql}
                ORDER BY r.id DESC
                LIMIT ?""",
            (*params, limit + 1),
        ).fetchall()
    page = rows[:limit]
    return {
        "items": [
            {
                "id": r["id"],
                "pollId": r["poll_id"],
                "pollTitle": r["poll_title"],
                "featureKey": r["feature_key"],
                "userId": r["user_id"],
                "username": r["username"],
                "nickname": r["nickname"],
                "action": r["action"],
                "previousVote": r["previous_vote"],
                "vote": r["vote"],
                "comment": r["comment"],
                "appVersion": r["app_version"],
                "channel": r["channel"],
                "createdAt": r["created_at"],
            }
            for r in page
        ],
        "nextBefore": page[-1]["id"] if len(rows) > limit else None,
    }
