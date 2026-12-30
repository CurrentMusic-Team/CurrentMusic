"""Aggregate API requests and song traffic without retaining request details."""
from collections import defaultdict
from contextlib import closing
from datetime import datetime, timedelta, timezone
import re
import threading
import time

import cm_db

SCHEMA = """
CREATE TABLE IF NOT EXISTS usage_hourly (
    hour INTEGER PRIMARY KEY,
    api_calls INTEGER NOT NULL DEFAULT 0,
    served_bytes INTEGER NOT NULL DEFAULT 0,
    direct_bytes INTEGER NOT NULL DEFAULT 0
);
CREATE TABLE IF NOT EXISTS usage_hourly_platform (
    hour INTEGER NOT NULL,
    platform TEXT NOT NULL,
    served_bytes INTEGER NOT NULL DEFAULT 0,
    direct_bytes INTEGER NOT NULL DEFAULT 0,
    PRIMARY KEY (hour, platform)
);
CREATE TABLE IF NOT EXISTS usage_started (
    id INTEGER PRIMARY KEY CHECK(id = 1),
    started_at INTEGER NOT NULL
);
CREATE TABLE IF NOT EXISTS usage_audio_receipts (
    session TEXT PRIMARY KEY,
    bytes INTEGER NOT NULL,
    updated_at INTEGER NOT NULL,
    platform TEXT NOT NULL DEFAULT 'other'
);
CREATE INDEX IF NOT EXISTS usage_audio_receipts_age ON usage_audio_receipts(updated_at);
"""
PLATFORM_DEFS = (
    ("netease", "网易云音乐"),
    ("qqmusic", "QQ 音乐"),
    ("kugou", "酷狗概念版"),
    ("bilibili", "哔哩哔哩"),
    ("ytmusic", "YouTube Music"),
    ("currenttv", "CurrentTV 影视"),
    ("other", "历史 / 未归类"),
)
PLATFORM_IDS = tuple(pid for pid, _ in PLATFORM_DEFS)
VALID_PLATFORMS = set(PLATFORM_IDS)
TZ = timezone(timedelta(hours=8))
HOUR = 3600
RECEIPT_TTL = 2 * 86400
MAX_AUDIO_BYTES = 1024 ** 3
IGNORED_API_ROOTS = {"", "avatar", "decor", "developer", "station", "usage"}
IGNORED_API_PATHS = {"/health", "/network/probe", "/ncm/song/url/health", "/admin/traffic"}
_pending = defaultdict(lambda: [0, 0])
_pending_platform = defaultdict(int)
_lock = threading.Lock()
_flush_lock = threading.Lock()
_next_cleanup = 0


def _hour(now):
    return int(now) // HOUR * HOUR


def _normalize_platform(platform):
    return platform if isinstance(platform, str) and platform in VALID_PLATFORMS else "other"


def note_api(path):
    if path.split("/", 2)[1] not in IGNORED_API_ROOTS and path not in IGNORED_API_PATHS:
        with _lock:
            _pending[_hour(time.time())][0] += 1


def write_audio(handler, chunk, platform="other"):
    handler.wfile.write(chunk)
    if not chunk:
        return
    norm = _normalize_platform(platform)
    hour = _hour(time.time())
    size = len(chunk)
    with _lock:
        _pending[hour][1] += size
        _pending_platform[(hour, norm)] += size


def flush():
    global _next_cleanup
    with _flush_lock:
        with _lock:
            batch = dict(_pending)
            _pending.clear()
            platform_batch = dict(_pending_platform)
            _pending_platform.clear()
        now = int(time.time())
        if not batch and not platform_batch and now < _next_cleanup:
            return
        try:
            with closing(cm_db.connect()) as conn, conn:
                if batch:
                    conn.executemany("""
                        INSERT INTO usage_hourly(hour, api_calls, served_bytes) VALUES(?, ?, ?)
                        ON CONFLICT(hour) DO UPDATE SET api_calls=api_calls+excluded.api_calls,
                            served_bytes=served_bytes+excluded.served_bytes
                        """, ((hour, *values) for hour, values in batch.items()))
                if platform_batch:
                    conn.executemany("""
                        INSERT INTO usage_hourly_platform(hour, platform, served_bytes) VALUES(?, ?, ?)
                        ON CONFLICT(hour, platform) DO UPDATE SET served_bytes=served_bytes+excluded.served_bytes
                        """, ((hour, platform, served) for (hour, platform), served in platform_batch.items()))
                if now >= _next_cleanup:
                    conn.execute("DELETE FROM usage_audio_receipts WHERE updated_at < ?", (now - RECEIPT_TTL,))
            if now >= _next_cleanup:
                _next_cleanup = now + HOUR
        except Exception:
            with _lock:
                for hour, (calls, served) in batch.items():
                    _pending[hour][0] += calls
                    _pending[hour][1] += served
                for key, served in platform_batch.items():
                    _pending_platform[key] += served
            raise


def report_audio(body, now=None):
    """Apply the increase of a cumulative report once, including concurrent retries."""
    if not isinstance(body, dict) or not ({"session", "bytes"} <= set(body) <= {"session", "bytes", "platform"}):
        raise ValueError("无效的歌曲流量上报")
    session, size = body["session"], body["bytes"]
    if not isinstance(session, str) or not re.fullmatch(r"[a-f0-9]{32}", session):
        raise ValueError("无效的流量会话")
    if type(size) is not int or not 0 < size <= MAX_AUDIO_BYTES:
        raise ValueError("歌曲流量超出范围")
    if "platform" in body:
        platform = body["platform"]
        if not isinstance(platform, str) or platform not in VALID_PLATFORMS:
            raise ValueError("无效的平台标识")
    else:
        platform = "other"
    now = int(time.time() if now is None else now)
    with closing(cm_db.connect()) as conn, conn:
        conn.execute("BEGIN IMMEDIATE")
        previous = conn.execute(
            "SELECT bytes, platform FROM usage_audio_receipts WHERE session=?", (session,)
        ).fetchone()
        if previous and previous[0] >= size:
            return
        resolved = previous[1] if previous and previous[1] in VALID_PLATFORMS and previous[1] != "other" else platform
        delta = size - (previous[0] if previous else 0)
        hour = _hour(now)
        conn.execute("""
            INSERT INTO usage_audio_receipts(session, bytes, updated_at, platform) VALUES(?, ?, ?, ?)
            ON CONFLICT(session) DO UPDATE SET bytes=excluded.bytes, updated_at=excluded.updated_at,
                platform=excluded.platform
            """, (session, size, now, resolved))
        conn.execute("""
            INSERT INTO usage_hourly(hour, direct_bytes) VALUES(?, ?)
            ON CONFLICT(hour) DO UPDATE SET direct_bytes=direct_bytes+excluded.direct_bytes
            """, (hour, delta))
        conn.execute("""
            INSERT INTO usage_hourly_platform(hour, platform, direct_bytes) VALUES(?, ?, ?)
            ON CONFLICT(hour, platform) DO UPDATE SET direct_bytes=direct_bytes+excluded.direct_bytes
            """, (hour, resolved, delta))


def snapshot(now=None):
    now = int(time.time() if now is None else now)
    local = datetime.fromtimestamp(now, TZ)
    today = local.replace(hour=0, minute=0, second=0, microsecond=0)
    year = today.replace(month=1, day=1)
    month = today.replace(day=1)
    week = today - timedelta(days=today.weekday())
    current_hour = _hour(now)
    earliest_hour = int(min(year, week).timestamp())
    with _flush_lock:
        with _lock:
            pending = {hour: tuple(values) for hour, values in _pending.items()}
            pending_platform = dict(_pending_platform)
        with closing(cm_db.connect()) as conn:
            since = conn.execute("SELECT started_at FROM usage_started WHERE id=1").fetchone()[0]
            rows = {r[0]: list(r[1:]) for r in conn.execute(
                "SELECT hour, api_calls, served_bytes, direct_bytes FROM usage_hourly WHERE hour BETWEEN ? AND ?",
                (earliest_hour, current_hour))}
            platform_rows = defaultdict(lambda: defaultdict(lambda: [0, 0]))
            for hour, platform, served, direct in conn.execute(
                "SELECT hour, platform, served_bytes, direct_bytes FROM usage_hourly_platform "
                "WHERE hour BETWEEN ? AND ?",
                (earliest_hour, current_hour),
            ):
                norm = _normalize_platform(platform)
                entry = platform_rows[hour][norm]
                entry[0] += served
                entry[1] += direct
        for hour, (calls, served) in pending.items():
            if earliest_hour <= hour <= current_hour:
                row = rows.setdefault(hour, [0, 0, 0])
                row[0] += calls
                row[1] += served
        for (hour, platform), served in pending_platform.items():
            if earliest_hour <= hour <= current_hour and served:
                platform_rows[hour][_normalize_platform(platform)][0] += served

    for hour, (_, total_served, total_direct) in rows.items():
        per_plat = platform_rows[hour]
        known_served = sum(v[0] for v in per_plat.values())
        known_direct = sum(v[1] for v in per_plat.values())
        rem_served = max(0, total_served - known_served)
        rem_direct = max(0, total_direct - known_direct)
        if rem_served or rem_direct:
            other = per_plat["other"]
            other[0] += rem_served
            other[1] += rem_direct

    def metrics(values):
        return dict(zip(("apiCalls", "servedBytes", "directEstimatedBytes"), values))

    def plat_metrics(values):
        return {"servedBytes": values[0], "directEstimatedBytes": values[1]}

    def period(start, grain):
        buckets = {}
        bucket_platforms = {}
        cursor = start
        start_ts = int(start.timestamp())
        while cursor <= local:
            ts = int(cursor.timestamp())
            buckets[ts] = [0, 0, 0]
            bucket_platforms[ts] = defaultdict(lambda: [0, 0])
            if grain == "month":
                cursor = (cursor.replace(day=28) + timedelta(days=4)).replace(day=1)
            else:
                cursor += timedelta(hours=1) if grain == "hour" else timedelta(days=1)
        for hour, values in rows.items():
            if hour < start_ts:
                continue
            key = datetime.fromtimestamp(hour, TZ)
            if grain != "hour":
                key = key.replace(hour=0, day=1 if grain == "month" else key.day)
            ts = int(key.timestamp())
            for index, value in enumerate(values):
                buckets[ts][index] += value
            for platform, pvals in platform_rows.get(hour, {}).items():
                if pvals[0] or pvals[1]:
                    entry = bucket_platforms[ts][platform]
                    entry[0] += pvals[0]
                    entry[1] += pvals[1]
        totals_by_platform = {pid: [0, 0] for pid in PLATFORM_IDS}
        series = []
        for ts, values in buckets.items():
            sparse = {}
            for pid in PLATFORM_IDS:
                pvals = bucket_platforms[ts].get(pid)
                if pvals and (pvals[0] or pvals[1]):
                    sparse[pid] = plat_metrics(pvals)
                    totals_by_platform[pid][0] += pvals[0]
                    totals_by_platform[pid][1] += pvals[1]
            series.append({"t": ts, **metrics(values), "platforms": sparse})
        return {
            "start": start_ts,
            "total": metrics(map(sum, zip(*buckets.values()))),
            "platforms": {pid: plat_metrics(totals_by_platform[pid]) for pid in PLATFORM_IDS},
            "series": series,
        }

    return {
        "generatedAt": now,
        "since": since,
        "timezone": "Asia/Shanghai",
        "platforms": [{"id": pid, "label": label} for pid, label in PLATFORM_DEFS],
        "periods": {
            "year": period(year, "month"), "month": period(month, "day"),
            "week": period(week, "day"), "day": period(today, "hour"),
        },
    }
