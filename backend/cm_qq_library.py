"""Personal CurrentMusic data for the QQ Music catalogue."""

from contextlib import closing
import json
import re
import time

import cm_db
import cm_qq
import cm_qq_catalog
import cm_qq_playback


SCHEMA = """
CREATE TABLE IF NOT EXISTS qq_library_tracks (
  id TEXT PRIMARY KEY,
  resource TEXT NOT NULL
);
CREATE TABLE IF NOT EXISTS qq_favorites (
  seq INTEGER PRIMARY KEY AUTOINCREMENT,
  user_id INTEGER NOT NULL REFERENCES users(id) ON DELETE CASCADE,
  track_id TEXT NOT NULL REFERENCES qq_library_tracks(id),
  UNIQUE (user_id, track_id)
);
CREATE INDEX IF NOT EXISTS idx_qq_favorite_user ON qq_favorites(user_id, seq DESC);
CREATE TABLE IF NOT EXISTS qq_playlists (
  id INTEGER PRIMARY KEY AUTOINCREMENT,
  user_id INTEGER NOT NULL REFERENCES users(id) ON DELETE CASCADE,
  name TEXT NOT NULL,
  description TEXT NOT NULL DEFAULT ''
);
CREATE INDEX IF NOT EXISTS idx_qq_playlist_user ON qq_playlists(user_id, id DESC);
CREATE TABLE IF NOT EXISTS qq_playlist_tracks (
  seq INTEGER PRIMARY KEY AUTOINCREMENT,
  playlist_id INTEGER NOT NULL REFERENCES qq_playlists(id) ON DELETE CASCADE,
  track_id TEXT NOT NULL REFERENCES qq_library_tracks(id),
  UNIQUE (playlist_id, track_id)
);
CREATE TABLE IF NOT EXISTS qq_plays (
  id INTEGER PRIMARY KEY AUTOINCREMENT,
  user_id INTEGER NOT NULL REFERENCES users(id) ON DELETE CASCADE,
  track_id TEXT NOT NULL REFERENCES qq_library_tracks(id),
  elapsed_ms INTEGER NOT NULL DEFAULT 0,
  started_at INTEGER NOT NULL DEFAULT 0
);
CREATE INDEX IF NOT EXISTS idx_qq_recent ON qq_plays(user_id, track_id, id DESC);
CREATE TABLE IF NOT EXISTS qq_roaming_skips (
  id INTEGER PRIMARY KEY AUTOINCREMENT,
  user_id INTEGER NOT NULL REFERENCES users(id) ON DELETE CASCADE,
  track_id TEXT NOT NULL,
  UNIQUE (user_id, track_id)
);
CREATE INDEX IF NOT EXISTS idx_qq_roaming_skip_user ON qq_roaming_skips(user_id, id DESC);
"""


def _connection():
    conn = cm_db.connect()
    conn.execute("PRAGMA foreign_keys=ON")
    return closing(conn)


def _track_resource(song):
    return {
        "provider": "qqmusic",
        "id": song["id"],
        "kind": "song",
        "name": song.get("name") or "",
        "artists": song.get("artists") or "",
        "album": song.get("album") or "",
        "artwork": song.get("pic") or song.get("artwork") or "",
        "durationMs": int(song.get("duration") or song.get("durationMs") or 0),
        "qq_id": str(song.get("qq_id") or ""),
        "videoId": str(song.get("mv") or song.get("videoId") or ""),
    }


def _save_resources(conn, rows):
    conn.executemany(
        "INSERT OR IGNORE INTO qq_library_tracks(id, resource) VALUES(?, ?)",
        [(row["id"], json.dumps(row, ensure_ascii=False)) for row in rows],
    )


def cached_qq_id(songmid):
    if not isinstance(songmid, str) or not cm_qq_catalog.ID.fullmatch(songmid):
        return ""
    with _connection() as conn:
        row = conn.execute("SELECT resource FROM qq_library_tracks WHERE id=?", (songmid,)).fetchone()
    if not row:
        return ""
    try:
        data = json.loads(row[0])
    except (TypeError, ValueError):
        return ""
    qq_id = str(data.get("qq_id") or "")
    return qq_id if re.fullmatch(r"[1-9][0-9]{0,14}", qq_id) else ""


def _new_resources(ids):
    ids = list(dict.fromkeys(ids))
    if not ids:
        return []
    marks = ",".join("?" for _ in ids)
    with _connection() as conn:
        known = {row[0] for row in conn.execute(f"SELECT id FROM qq_library_tracks WHERE id IN ({marks})", ids)}
    missing = [ident for ident in ids if ident not in known]
    if not missing:
        return []
    resources = []
    for i in range(0, len(missing), 100):
        chunk = missing[i:i + 100]
        try:
            found = cm_qq_catalog.read("/song/detail", {"ids": ",".join(chunk)}, None, cm_qq.call, cm_qq.Error)
        except cm_qq.Error as exc:
            status = 503 if exc.status == 503 else 502 if exc.status >= 500 else exc.status
            raise cm_qq_playback.Error(status, "upstream_error", exc.body.get("error") or "QQ 音乐曲目资料暂不可用") from None
        songs = found.get("songs") or []
        by_id = {song["id"]: _track_resource(song) for song in songs if isinstance(song, dict) and song.get("id")}
        if any(ident not in by_id for ident in chunk):
            raise cm_qq_playback.Error(404, "not_found", "未找到所选 QQ 音乐曲目")
        resources.extend(by_id[ident] for ident in chunk)
    return resources


def _page(rows, offset, limit, normalize):
    return {
        "items": [normalize(row) for row in rows[:limit]],
        "nextOffset": offset + limit if len(rows) > limit else None,
    }


def _track(row):
    return json.loads(row["resource"])


def _playlist(row):
    return {
        "id": f"qqp_{row['id']}",
        "kind": "playlist",
        "name": row["name"],
        "description": row["description"],
        "trackCount": row["track_count"],
        "artwork": "",
        "artists": "",
        "album": "",
        "durationMs": 0,
        "videoId": "",
    }


def _playlist_id(value):
    if not isinstance(value, str) or not re.fullmatch(r"qqp_[1-9][0-9]{0,18}", value) or int(value[4:]) >= 2**63:
        raise cm_qq_playback.Error(400, "invalid_input", "QQ 个人歌单 ID 格式错误")
    return int(value[4:])


def _owned(conn, uid, pid):
    row = conn.execute(
        """SELECT p.*, (SELECT COUNT(*) FROM qq_playlist_tracks t WHERE t.playlist_id=p.id)
           AS track_count FROM qq_playlists p WHERE id=? AND user_id=?""",
        (pid, uid),
    ).fetchone()
    if not row:
        raise cm_qq_playback.Error(404, "not_found", "歌单不存在")
    return row


def favorites(uid, offset, limit):
    with _connection() as conn:
        conn.execute("BEGIN")
        rows = conn.execute(
            """SELECT q.resource FROM qq_favorites f JOIN qq_library_tracks q ON q.id=f.track_id
               WHERE f.user_id=? ORDER BY f.seq DESC LIMIT ? OFFSET ?""",
            (uid, limit + 1, offset),
        ).fetchall()
        result = _page(rows, offset, limit, _track)
        result["total"] = conn.execute("SELECT COUNT(*) FROM qq_favorites WHERE user_id=?", (uid,)).fetchone()[0]
        return result


def favorite_status(uid, ids):
    marks = ",".join("?" for _ in ids)
    with _connection() as conn:
        selected = conn.execute(
            f"SELECT track_id FROM qq_favorites WHERE user_id=? AND track_id IN ({marks})",
            (uid, *ids),
        ).fetchall()
    return {"selectedIds": [row[0] for row in selected]}


def favorite_set(uid, ident, selected):
    rows = _new_resources([ident]) if selected else []
    with _connection() as conn, conn:
        if selected:
            _save_resources(conn, rows)
            conn.execute("INSERT OR IGNORE INTO qq_favorites(user_id, track_id) VALUES(?, ?)", (uid, ident))
        else:
            conn.execute("DELETE FROM qq_favorites WHERE user_id=? AND track_id=?", (uid, ident))
    import cm_aggregate
    cm_aggregate.sync_favorite_track(uid, 'qqmusic', ident, selected, origin='server')
    return {"selected": selected}


def playlists(uid, offset, limit):
    with _connection() as conn:
        rows = conn.execute(
            """SELECT p.*, (SELECT COUNT(*) FROM qq_playlist_tracks t WHERE t.playlist_id=p.id)
               AS track_count FROM qq_playlists p WHERE user_id=? ORDER BY id DESC LIMIT ? OFFSET ?""",
            (uid, limit + 1, offset),
        ).fetchall()
    return _page(rows, offset, limit, _playlist)


def playlist(uid, ident, offset, limit):
    pid = _playlist_id(ident)
    with _connection() as conn:
        conn.execute("BEGIN")
        resource = _playlist(_owned(conn, uid, pid))
        rows = conn.execute(
            """SELECT q.resource FROM qq_playlist_tracks t JOIN qq_library_tracks q ON q.id=t.track_id
               WHERE t.playlist_id=? ORDER BY t.seq LIMIT ? OFFSET ?""",
            (pid, limit + 1, offset),
        ).fetchall()
    page = _page(rows, offset, limit, _track)
    return {"resource": resource, "tracks": page["items"], "nextOffset": page["nextOffset"]}


def _add_tracks(conn, pid, ids):
    conn.executemany(
        "INSERT OR IGNORE INTO qq_playlist_tracks(playlist_id, track_id) VALUES(?, ?)",
        [(pid, ident) for ident in ids],
    )


def playlist_create(uid, name, description, ids):
    tracks = _new_resources(ids) if ids else []
    with _connection() as conn, conn:
        pid = conn.execute(
            "INSERT INTO qq_playlists(user_id, name, description) VALUES(?, ?, ?)",
            (uid, name, description),
        ).lastrowid
        _save_resources(conn, tracks)
        _add_tracks(conn, pid, ids)
        return {"resource": _playlist(_owned(conn, uid, pid))}


def playlist_edit(uid, ident, name, description):
    pid = _playlist_id(ident)
    with _connection() as conn, conn:
        result = conn.execute(
            """UPDATE qq_playlists SET name=?, description=COALESCE(?, description)
               WHERE id=? AND user_id=?""",
            (name, description, pid, uid),
        )
        if not result.rowcount:
            raise cm_qq_playback.Error(404, "not_found", "歌单不存在")
        return {"resource": _playlist(_owned(conn, uid, pid))}


def playlist_delete(uid, ident):
    with _connection() as conn, conn:
        result = conn.execute(
            "DELETE FROM qq_playlists WHERE id=? AND user_id=?",
            (_playlist_id(ident), uid),
        )
        if not result.rowcount:
            raise cm_qq_playback.Error(404, "not_found", "歌单不存在")
    return {"ok": True}


def playlist_tracks(uid, ident, ids, selected):
    pid = _playlist_id(ident)
    with _connection() as conn:
        _owned(conn, uid, pid)
    rows = _new_resources(ids) if selected else []
    with _connection() as conn, conn:
        conn.execute("BEGIN IMMEDIATE")
        _owned(conn, uid, pid)
        if selected:
            _save_resources(conn, rows)
            _add_tracks(conn, pid, ids)
        else:
            conn.executemany(
                "DELETE FROM qq_playlist_tracks WHERE playlist_id=? AND track_id=?",
                [(pid, track) for track in ids],
            )
    return {"ok": True}


def recent(uid, offset, limit):
    with _connection() as conn:
        rows = conn.execute(
            """SELECT t.resource FROM (
                 SELECT track_id, MAX(id) AS last_id FROM qq_plays
                 WHERE user_id=? GROUP BY track_id ORDER BY last_id DESC LIMIT ? OFFSET ?
               ) AS p JOIN qq_library_tracks AS t ON t.id=p.track_id ORDER BY p.last_id DESC""",
            (uid, limit + 1, offset),
        ).fetchall()
    return _page(rows, offset, limit, _track)


def record(uid, ident, play_id, elapsed_ms):
    track_meta = None
    if play_id is None:
        tracks = _new_resources([ident])
        if tracks:
            track_meta = tracks[0]
        with _connection() as conn, conn:
            _save_resources(conn, tracks)
            play_id = conn.execute(
                "INSERT INTO qq_plays(user_id, track_id, started_at) VALUES(?, ?, ?)",
                (uid, ident, int(time.time())),
            ).lastrowid
    else:
        with _connection() as conn, conn:
            result = conn.execute(
                """UPDATE qq_plays SET elapsed_ms=MAX(elapsed_ms, ?)
                   WHERE id=? AND user_id=? AND track_id=?""",
                (elapsed_ms, play_id, uid, ident),
            )
            if not result.rowcount:
                raise cm_qq_playback.Error(404, "not_found", "播放记录不存在")
            row = conn.execute("SELECT resource FROM qq_library_tracks WHERE id=?", (ident,)).fetchone()
            if row:
                track_meta = _track(row)
    if track_meta is None:
        with _connection() as conn:
            row = conn.execute("SELECT resource FROM qq_library_tracks WHERE id=?", (ident,)).fetchone()
            if row:
                track_meta = _track(row)
    info = track_meta or {}
    cm_db.upsert_listening(
        uid,
        "qqmusic",
        track_id=ident,
        name=info.get("name") or "",
        artists=info.get("artists") or "",
        album=info.get("album") or "",
        pic=info.get("artwork") or "",
        duration=int(info.get("durationMs") or 0),
    )
    return {"ok": True, "playId": str(play_id)}


def summary(uid, limit):
    now = int(time.time())
    today = (now + 8 * 3600) // 86400 * 86400 - 8 * 3600
    week = today - 6 * 86400
    with _connection() as conn:
        conn.execute("BEGIN")
        totals = conn.execute(
            """SELECT COALESCE(SUM(elapsed_ms),0) AS totalMs,
               COALESCE(SUM(CASE WHEN started_at>=? THEN elapsed_ms ELSE 0 END),0) AS weekMs,
               COUNT(DISTINCT CASE WHEN started_at>=? THEN track_id END) AS todayTracks,
               COUNT(DISTINCT track_id) AS totalTracks, COUNT(*) AS plays
               FROM qq_plays WHERE user_id=? AND elapsed_ms>0""",
            (week, today, uid),
        ).fetchone()
        ranks = conn.execute(
            """SELECT t.resource, p.plays, p.elapsed FROM (
                 SELECT track_id, COUNT(*) AS plays, SUM(elapsed_ms) AS elapsed
                 FROM qq_plays WHERE user_id=? AND elapsed_ms>0 AND started_at>=?
                 GROUP BY track_id ORDER BY plays DESC, MAX(id) DESC LIMIT ?
               ) p JOIN qq_library_tracks t ON t.id=p.track_id
               ORDER BY p.plays DESC, p.elapsed DESC, p.track_id""",
            (uid, week, limit),
        ).fetchall()
    return {
        **dict(totals),
        "rank": [{**_track(row), "plays": row["plays"], "listenedMs": row["elapsed"]} for row in ranks],
    }


def roaming_exclusions(uid):
    with _connection() as conn:
        return {row[0] for row in conn.execute("SELECT track_id FROM qq_roaming_skips WHERE user_id=?", (uid,))}


def roaming_skip(uid, ident):
    with _connection() as conn, conn:
        conn.execute("INSERT OR IGNORE INTO qq_roaming_skips(user_id, track_id) VALUES (?, ?)", (uid, ident))
        conn.execute(
            """DELETE FROM qq_roaming_skips WHERE user_id=? AND id NOT IN
               (SELECT id FROM qq_roaming_skips WHERE user_id=? ORDER BY id DESC LIMIT 500)""",
            (uid, uid),
        )
    return {"ok": True}
