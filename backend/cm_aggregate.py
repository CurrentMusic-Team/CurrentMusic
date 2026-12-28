"""CurrentMusic's account-owned, provider-aware library and legacy projections."""

from contextlib import closing, contextmanager
import json
import re
import time
from urllib.parse import urlsplit

import cm_db
import cm_kugou
import cm_kugou_library
import cm_ncm
import cm_qq
import cm_qq_catalog


PROVIDERS = ('netease', 'kugou')
TRACK_PROVIDERS = ('netease', 'kugou', 'qqmusic', 'qishui', 'bilibili')
PROVIDER_LABELS = {
    'netease': '网易云音乐',
    'kugou': '酷狗概念版',
    'qqmusic': 'QQ 音乐',
    'qishui': '汽水音乐',
    'bilibili': '哔哩哔哩',
}
MODES = ('auto', 'native', 'aggregate')
ORIGINS = ('server', 'direct')
FAVORITES_PLAYLIST_NAME = '流声聚合歌单'
FAVORITES_PLAYLIST_DESC = '全平台「我喜欢」自动聚合歌单'

KUGOU_ID_RE = re.compile(r'[a-f0-9]{32}(?:-[1-9][0-9]{0,14})?')
KUGOU_FULL_ID_RE = re.compile(r'[a-f0-9]{32}-[1-9][0-9]{0,14}')
QISHUI_ID_RE = re.compile(r'[0-9]{1,30}')
BILIBILI_ID_RE = re.compile(r'BV[0-9a-zA-Z]{10}(?::[1-9][0-9]{0,17})?')

_META_STR_KEYS = ('albumId', 'bvid', 'cid', 'qq_id', 'albumMid', 'mediaMid', 'mvVid', 'hash', 'kugouAlbumId')
_META_INT_KEYS = ('previewClipStartMs', 'uploaderMid', 'albumAudioId', 'audioId', 'fileId')
_META_LIST_KEYS = ('artistIds', 'singerMids')

SCHEMA = """
CREATE TABLE IF NOT EXISTS library_migrations (name TEXT PRIMARY KEY);
CREATE TABLE IF NOT EXISTS library_preferences (
    user_id INTEGER NOT NULL, provider TEXT NOT NULL, mode TEXT NOT NULL,
    PRIMARY KEY (user_id, provider)
);
CREATE TABLE IF NOT EXISTS aggregate_playlists (
    playlist_id INTEGER PRIMARY KEY, kugou_alias INTEGER UNIQUE,
    version INTEGER NOT NULL DEFAULT 1, legacy_public INTEGER NOT NULL DEFAULT 1,
    shared INTEGER NOT NULL DEFAULT 0
);
CREATE TABLE IF NOT EXISTS aggregate_user_favorites (
    user_id INTEGER PRIMARY KEY REFERENCES users(id) ON DELETE CASCADE,
    playlist_id INTEGER NOT NULL UNIQUE REFERENCES playlists(id) ON DELETE CASCADE
);
CREATE TABLE IF NOT EXISTS aggregate_external_tracks (
    provider TEXT NOT NULL, id TEXT NOT NULL, resource TEXT NOT NULL,
    updated_at INTEGER NOT NULL DEFAULT 0,
    PRIMARY KEY (provider, id)
);
CREATE TABLE IF NOT EXISTS qq_library_tracks (
    id TEXT PRIMARY KEY, resource TEXT NOT NULL
);
CREATE TABLE IF NOT EXISTS playlist_import_requests (
    user_id INTEGER NOT NULL, request_id TEXT NOT NULL, source_key TEXT NOT NULL, playlist_id INTEGER NOT NULL,
    skipped_count INTEGER NOT NULL DEFAULT 0,
    PRIMARY KEY (user_id, request_id)
);
CREATE TABLE IF NOT EXISTS aggregate_tracks (
    playlist_id INTEGER NOT NULL, provider TEXT NOT NULL, track_id TEXT NOT NULL, position INTEGER NOT NULL,
    origin TEXT NOT NULL DEFAULT 'server',
    direct_only INTEGER NOT NULL DEFAULT 0,
    PRIMARY KEY (playlist_id, provider, track_id)
);
CREATE INDEX IF NOT EXISTS aggregate_track_order ON aggregate_tracks(playlist_id, position);
CREATE TRIGGER IF NOT EXISTS aggregate_playlist_added AFTER INSERT ON playlists
WHEN COALESCE(NEW.source, 'local') <> 'ncm' BEGIN
    INSERT INTO aggregate_playlists(playlist_id) VALUES (NEW.id);
END;
CREATE TRIGGER IF NOT EXISTS aggregate_playlist_changed AFTER UPDATE OF name, description, cover ON playlists BEGIN
    UPDATE aggregate_playlists SET version=version+1 WHERE playlist_id=NEW.id;
END;
CREATE TRIGGER IF NOT EXISTS aggregate_playlist_removed AFTER DELETE ON playlists BEGIN
    DELETE FROM playlist_tracks WHERE playlist_id=OLD.id;
    DELETE FROM aggregate_tracks WHERE playlist_id=OLD.id;
    DELETE FROM aggregate_user_favorites WHERE playlist_id=OLD.id;
    DELETE FROM kugou_playlist_tracks WHERE playlist_id=(SELECT kugou_alias FROM aggregate_playlists WHERE playlist_id=OLD.id);
    DELETE FROM kugou_playlists WHERE id=(SELECT kugou_alias FROM aggregate_playlists WHERE playlist_id=OLD.id);
    DELETE FROM aggregate_playlists WHERE playlist_id=OLD.id;
END;
CREATE TRIGGER IF NOT EXISTS aggregate_netease_track_removed AFTER DELETE ON playlist_tracks BEGIN
    DELETE FROM aggregate_tracks WHERE playlist_id=OLD.playlist_id AND provider='netease' AND track_id=CAST(OLD.ncm_id AS TEXT);
    UPDATE aggregate_playlists SET version=version+1 WHERE playlist_id=OLD.playlist_id;
END;
CREATE TRIGGER IF NOT EXISTS aggregate_kugou_playlist_added AFTER INSERT ON kugou_playlists BEGIN
    INSERT INTO playlists(user_id,name,description,source,created_at,updated_at)
        VALUES (NEW.user_id,NEW.name,NEW.description,'local',unixepoch(),unixepoch());
    UPDATE aggregate_playlists SET kugou_alias=NEW.id, legacy_public=0 WHERE playlist_id=last_insert_rowid();
END;
CREATE TRIGGER IF NOT EXISTS aggregate_kugou_playlist_changed AFTER UPDATE OF name, description ON kugou_playlists BEGIN
    UPDATE playlists SET name=NEW.name,description=NEW.description,updated_at=unixepoch()
        WHERE id=(SELECT playlist_id FROM aggregate_playlists WHERE kugou_alias=NEW.id);
END;
CREATE TRIGGER IF NOT EXISTS aggregate_kugou_playlist_removed AFTER DELETE ON kugou_playlists BEGIN
    DELETE FROM playlists WHERE id=(SELECT playlist_id FROM aggregate_playlists WHERE kugou_alias=OLD.id);
END;
CREATE TRIGGER IF NOT EXISTS aggregate_kugou_track_removed AFTER DELETE ON kugou_playlist_tracks BEGIN
    DELETE FROM aggregate_tracks WHERE provider='kugou' AND track_id=OLD.track_id
        AND playlist_id=(SELECT playlist_id FROM aggregate_playlists WHERE kugou_alias=OLD.playlist_id);
    UPDATE aggregate_playlists SET version=version+1 WHERE kugou_alias=OLD.playlist_id;
END;
"""

_TRIGGERS_V2 = """
DROP TRIGGER IF EXISTS aggregate_netease_track_added;
CREATE TRIGGER aggregate_netease_track_added AFTER INSERT ON playlist_tracks
WHEN EXISTS (SELECT 1 FROM aggregate_playlists WHERE playlist_id=NEW.playlist_id) BEGIN
    INSERT OR IGNORE INTO aggregate_tracks(playlist_id, provider, track_id, position, origin, direct_only)
        VALUES (NEW.playlist_id, 'netease', CAST(NEW.ncm_id AS TEXT),
            (SELECT COALESCE(MAX(position),0)+1 FROM aggregate_tracks WHERE playlist_id=NEW.playlist_id),
            'server', 0);
    UPDATE aggregate_playlists SET version=version+1 WHERE playlist_id=NEW.playlist_id;
END;
DROP TRIGGER IF EXISTS aggregate_kugou_track_added;
CREATE TRIGGER aggregate_kugou_track_added AFTER INSERT ON kugou_playlist_tracks BEGIN
    INSERT OR IGNORE INTO aggregate_tracks(playlist_id, provider, track_id, position, origin, direct_only)
        SELECT a.playlist_id, 'kugou', NEW.track_id,
            (SELECT COALESCE(MAX(position),0)+1 FROM aggregate_tracks WHERE playlist_id=a.playlist_id),
            'server', 0
        FROM aggregate_playlists a WHERE a.kugou_alias=NEW.playlist_id;
    UPDATE aggregate_playlists SET version=version+1 WHERE kugou_alias=NEW.playlist_id;
END;
DROP TRIGGER IF EXISTS aggregate_playlist_removed;
CREATE TRIGGER aggregate_playlist_removed AFTER DELETE ON playlists BEGIN
    DELETE FROM playlist_tracks WHERE playlist_id=OLD.id;
    DELETE FROM aggregate_tracks WHERE playlist_id=OLD.id;
    DELETE FROM aggregate_user_favorites WHERE playlist_id=OLD.id;
    DELETE FROM kugou_playlist_tracks WHERE playlist_id=(SELECT kugou_alias FROM aggregate_playlists WHERE playlist_id=OLD.id);
    DELETE FROM kugou_playlists WHERE id=(SELECT kugou_alias FROM aggregate_playlists WHERE playlist_id=OLD.id);
    DELETE FROM aggregate_playlists WHERE playlist_id=OLD.id;
END;
"""


class Error(cm_kugou.Error):
    pass


def fail(status, code, message):
    raise Error(status, code, message)


@contextmanager
def transaction(write=False):
    with closing(cm_db.connect()) as conn, conn:
        conn.execute('BEGIN IMMEDIATE' if write else 'BEGIN')
        yield conn


def engine_supported_platforms():
    platforms = ['netease']
    import cm_qq_playback
    import cm_ytmusic
    if cm_qq_playback.playback_enabled():
        platforms.append('qqmusic')
    if cm_kugou.playback_enabled():
        platforms.append('kugou')
    if cm_ytmusic.playback_enabled():
        platforms.append('ytmusic')
    return platforms


def _compute_direct_only(provider, origin):
    if origin != 'direct':
        return 0
    return 0 if provider in set(engine_supported_platforms()) else 1


def _normalize_origin(value, default='server'):
    if value is None or value == '':
        return default
    if value not in ORIGINS:
        fail(400, 'invalid_input', '无效的曲目来源标记')
    return value


def _normalize_provider_filter(value):
    if value is None or value == '' or value == 'all':
        return None
    if value not in TRACK_PROVIDERS:
        fail(400, 'invalid_input', '无效的平台筛选参数')
    return value


def ensure_favorites_playlist(conn, uid):
    row = conn.execute("""SELECT uf.playlist_id FROM aggregate_user_favorites uf
                          JOIN playlists p ON p.id=uf.playlist_id
                          JOIN aggregate_playlists a ON a.playlist_id=uf.playlist_id
                          WHERE uf.user_id=?""", (uid,)).fetchone()
    if row is not None:
        return int(row[0])
    now = int(time.time())
    pid = conn.execute(
        '''INSERT INTO playlists(user_id,name,description,cover,source,created_at,updated_at)
           VALUES (?,?,?,?,?,?,?)''',
        (uid, FAVORITES_PLAYLIST_NAME, FAVORITES_PLAYLIST_DESC, '', 'local', now, now),
    ).lastrowid
    conn.execute('INSERT OR IGNORE INTO aggregate_playlists(playlist_id, legacy_public) VALUES (?, 0)', (pid,))
    conn.execute('UPDATE aggregate_playlists SET legacy_public=0 WHERE playlist_id=?', (pid,))
    conn.execute('INSERT OR REPLACE INTO aggregate_user_favorites(user_id, playlist_id) VALUES (?, ?)', (uid, pid))
    return int(pid)


def ensure_favorites_playlist_for_user(uid):
    with transaction(write=True) as conn:
        return ensure_favorites_playlist(conn, uid)


def _table_exists(conn, name):
    return conn.execute("SELECT 1 FROM sqlite_master WHERE type='table' AND name=?", (name,)).fetchone() is not None


def _migrate_v2_favorites(conn):
    marker = conn.execute("INSERT OR IGNORE INTO library_migrations VALUES ('aggregate-favorites-v2')")
    if not marker.rowcount:
        return
    if not _table_exists(conn, 'users'):
        return
    has_likes = _table_exists(conn, 'likes')
    has_favs = _table_exists(conn, 'favs')
    has_kugou = _table_exists(conn, 'kugou_favorites')
    has_qq = _table_exists(conn, 'qq_favorites')
    engine_set = set(engine_supported_platforms())
    user_ids = [int(row[0]) for row in conn.execute('SELECT id FROM users ORDER BY id').fetchall()]
    for uid in user_ids:
        pid = ensure_favorites_playlist(conn, uid)
        existing_max = conn.execute(
            'SELECT COALESCE(MAX(position), 0) FROM aggregate_tracks WHERE playlist_id=?', (pid,)
        ).fetchone()[0]
        pos = int(existing_max)
        added = 0
        seen = {(row[0], row[1]) for row in conn.execute(
            'SELECT provider, track_id FROM aggregate_tracks WHERE playlist_id=?', (pid,)
        ).fetchall()}
        entries = []
        if has_likes:
            for row in conn.execute(
                'SELECT ncm_id FROM likes WHERE user_id=? ORDER BY created_at DESC, rowid DESC', (uid,)
            ):
                entries.append(('netease', str(row[0])))
        if has_favs:
            for row in conn.execute(
                'SELECT ncm_id FROM favs WHERE user_id=? ORDER BY created_at DESC, rowid DESC', (uid,)
            ):
                entries.append(('netease', str(row[0])))
        if has_kugou:
            for row in conn.execute(
                'SELECT track_id FROM kugou_favorites WHERE user_id=? ORDER BY seq DESC', (uid,)
            ):
                entries.append(('kugou', str(row[0])))
        if has_qq:
            for row in conn.execute(
                'SELECT track_id FROM qq_favorites WHERE user_id=? ORDER BY seq DESC', (uid,)
            ):
                entries.append(('qqmusic', str(row[0])))
        for provider, track_id in entries:
            key = (provider, track_id)
            if key in seen:
                continue
            seen.add(key)
            pos += 1
            if provider == 'netease' and re.fullmatch(r'[1-9][0-9]{0,18}', track_id):
                conn.execute('INSERT OR IGNORE INTO playlist_tracks(playlist_id, ncm_id) VALUES (?, ?)',
                             (pid, int(track_id)))
            conn.execute(
                '''INSERT OR IGNORE INTO aggregate_tracks(playlist_id, provider, track_id, position, origin, direct_only)
                   VALUES (?, ?, ?, ?, 'server', ?)''',
                (pid, provider, track_id, pos, 0 if provider in engine_set else 0),
            )
            added += 1
        if added:
            conn.execute('UPDATE aggregate_playlists SET version=version+1 WHERE playlist_id=?', (pid,))


def migrate(conn):
    conn.executescript(SCHEMA)
    with conn:
        conn.execute('BEGIN IMMEDIATE')
        cols = {row[1] for row in conn.execute('PRAGMA table_info(aggregate_tracks)')}
        if 'origin' not in cols:
            conn.execute("ALTER TABLE aggregate_tracks ADD COLUMN origin TEXT NOT NULL DEFAULT 'server'")
        if 'direct_only' not in cols:
            conn.execute('ALTER TABLE aggregate_tracks ADD COLUMN direct_only INTEGER NOT NULL DEFAULT 0')
        conn.executescript(_TRIGGERS_V2)
        marker = conn.execute("INSERT OR IGNORE INTO library_migrations VALUES ('aggregate-v1')")
        if marker.rowcount:
            conn.execute("""INSERT OR IGNORE INTO aggregate_playlists(playlist_id)
                            SELECT id FROM playlists WHERE COALESCE(source,'local') <> 'ncm'""")
            conn.execute("""INSERT OR IGNORE INTO aggregate_tracks(playlist_id, provider, track_id, position, origin, direct_only)
                            SELECT t.playlist_id,'netease',CAST(t.ncm_id AS TEXT),t.seq,'server',0
                            FROM playlist_tracks t JOIN aggregate_playlists a ON a.playlist_id=t.playlist_id""")
            for row in conn.execute('SELECT id,user_id,name,description FROM kugou_playlists ORDER BY id').fetchall():
                ident = conn.execute("""INSERT INTO playlists(user_id,name,description,source,created_at,updated_at)
                    VALUES (?,?,?,'local',0,0)""", (row['user_id'], row['name'], row['description'])).lastrowid
                conn.execute('UPDATE aggregate_playlists SET kugou_alias=?,legacy_public=0 WHERE playlist_id=?', (row['id'], ident))
                conn.execute("""INSERT OR IGNORE INTO aggregate_tracks(playlist_id, provider, track_id, position, origin, direct_only)
                                SELECT ?, 'kugou', track_id, seq, 'server', 0
                                FROM kugou_playlist_tracks WHERE playlist_id=?""", (ident, row['id']))
        _migrate_v2_favorites(conn)


def integer_id(value):
    value = str(value)
    if not re.fullmatch(r'[1-9][0-9]{0,18}', value) or int(value) >= 2**63:
        fail(400, 'invalid_input', '无效的资源 ID')
    return int(value)


def track_ref(value):
    if not isinstance(value, dict):
        fail(400, 'invalid_input', '需要带平台标识的曲目')
    provider, ident = value.get('provider'), value.get('id')
    if provider == 'netease':
        return provider, str(integer_id(ident))
    if provider == 'kugou' and isinstance(ident, str):
        norm = ident.strip().lower()
        if KUGOU_ID_RE.fullmatch(norm):
            return provider, norm
    if provider == 'qqmusic' and isinstance(ident, str):
        norm = ident.strip()
        if cm_qq_catalog.ID.fullmatch(norm):
            return provider, norm
    if provider == 'qishui' and isinstance(ident, str):
        norm = ident.strip()
        if QISHUI_ID_RE.fullmatch(norm):
            return provider, norm
    if provider == 'bilibili' and isinstance(ident, str):
        norm = ident.strip()
        if BILIBILI_ID_RE.fullmatch(norm):
            return provider, norm
    fail(400, 'invalid_input', '无效的曲目平台或 ID')


def track_refs(values, maximum=50, allow_empty=False):
    if not isinstance(values, list) or not (0 if allow_empty else 1) <= len(values) <= maximum:
        fail(400, 'invalid_input', '无效的曲目列表长度')
    return list(dict.fromkeys(track_ref(value) for value in values))


def _clean_text(value, limit=300):
    if not isinstance(value, str):
        return ''
    cleaned = ''.join(ch for ch in value if ord(ch) >= 32 or ch == '\t').strip()
    return cleaned[:limit]


def _clean_artwork(value):
    if not isinstance(value, str):
        return ''
    url = value.strip()
    if not url or len(url) > 2048 or any(ord(ch) < 32 for ch in url):
        return ''
    try:
        parsed = urlsplit(url)
    except ValueError:
        return ''
    if parsed.scheme not in ('http', 'https') or not parsed.hostname or parsed.username or parsed.password:
        return ''
    return url


def _clean_duration(value):
    if isinstance(value, bool):
        return 0
    if isinstance(value, (int, float)) and 0 <= value <= 86400000 * 7:
        return int(value)
    if isinstance(value, str) and value.isdigit() and int(value) <= 86400000 * 7:
        return int(value)
    return 0


def _normalize_client_meta(provider, ident, raw):
    if not isinstance(raw, dict):
        return None
    name = _clean_text(raw.get('name'), 300)
    artists = _clean_text(raw.get('artists'), 300)
    album = _clean_text(raw.get('album'), 300)
    artwork = _clean_artwork(raw.get('artwork') or raw.get('pic') or '')
    duration = _clean_duration(raw.get('durationMs') if 'durationMs' in raw else raw.get('duration', 0))
    raw_meta = raw.get('meta') if isinstance(raw.get('meta'), dict) else {}
    meta = {}
    for key in _META_STR_KEYS:
        val = raw_meta.get(key) if key in raw_meta else raw.get(key)
        if val is not None and val != '':
            text = _clean_text(str(val), 120)
            if text:
                meta[key] = text
    for key in _META_INT_KEYS:
        val = raw_meta.get(key) if key in raw_meta else raw.get(key)
        if isinstance(val, int) and not isinstance(val, bool) and 0 <= val < 2**63:
            meta[key] = val
        elif isinstance(val, str) and val.isdigit() and int(val) < 2**63:
            meta[key] = int(val)
    for key in _META_LIST_KEYS:
        val = raw_meta.get(key) if key in raw_meta else raw.get(key)
        if isinstance(val, list):
            items = [_clean_text(str(item), 80) for item in val[:30] if isinstance(item, (str, int))]
            items = [item for item in items if item]
            if items:
                meta[key] = items
    has_explicit_data = bool(name or artists or album or artwork or duration or meta)
    if not has_explicit_data:
        return None
    if provider == 'bilibili':
        if ':' in ident:
            bvid, cid = ident.split(':', 1)
            meta.setdefault('bvid', bvid)
            meta.setdefault('cid', cid)
        else:
            meta.setdefault('bvid', ident)
    elif provider == 'kugou':
        if '-' in ident:
            h, aa_id = ident.split('-', 1)
            meta.setdefault('hash', h)
            if aa_id.isdigit():
                meta.setdefault('albumAudioId', int(aa_id))
        else:
            meta.setdefault('hash', ident)
    video_id = _clean_text(str(raw.get('videoId') or raw.get('mv') or meta.get('mvVid') or ''), 80)
    resource_dict = {
        'provider': provider,
        'id': ident,
        'kind': 'song',
        'name': name,
        'artists': artists,
        'album': album,
        'artwork': artwork,
        'durationMs': duration,
    }
    if video_id:
        resource_dict['videoId'] = video_id
    if provider == 'qqmusic' and meta.get('qq_id'):
        resource_dict['qq_id'] = meta['qq_id']
    if meta:
        resource_dict['meta'] = meta
    return resource_dict


def _save_external_track(conn, provider, ident, resource_dict):
    if not resource_dict:
        return
    if not resource_dict.get('name'):
        existing = conn.execute(
            'SELECT resource FROM aggregate_external_tracks WHERE provider=? AND id=?', (provider, ident)
        ).fetchone()
        if existing:
            prev = json.loads(existing[0])
            merged_meta = {**(prev.get('meta') or {}), **(resource_dict.get('meta') or {})}
            merged = {**prev, **{k: v for k, v in resource_dict.items() if v not in ('', 0, None, {})}}
            if merged_meta:
                merged['meta'] = merged_meta
            resource_dict = merged
    conn.execute(
        '''INSERT INTO aggregate_external_tracks(provider, id, resource, updated_at)
           VALUES (?, ?, ?, ?)
           ON CONFLICT(provider, id) DO UPDATE SET resource=excluded.resource, updated_at=excluded.updated_at''',
        (provider, ident, json.dumps(resource_dict, ensure_ascii=False), int(time.time())),
    )


def page(rows, offset, limit):
    return {'items': rows[:limit], 'nextOffset': offset + limit if len(rows) > limit else None}


def track_rows(conn, refs):
    normalized = []
    for item in refs:
        if len(item) >= 4:
            normalized.append((item[0], item[1], item[2] or 'server', int(item[3] or 0)))
        else:
            normalized.append((item[0], item[1], 'server', 0))
    netease = [int(ident) for provider, ident, _, _ in normalized if provider == 'netease' and re.fullmatch(r'[1-9][0-9]{0,18}', ident)]
    kugou = [ident for provider, ident, _, _ in normalized if provider == 'kugou']
    qqmusic = [ident for provider, ident, _, _ in normalized if provider == 'qqmusic']
    ext_refs = [(provider, ident) for provider, ident, _, _ in normalized]
    data = {}
    if netease:
        marks = ','.join('?' for _ in netease)
        for row in conn.execute(f'SELECT * FROM songs WHERE ncm_id IN ({marks})', netease):
            data['netease', str(row['ncm_id'])] = {
                'name': row['name'], 'artists': row['artists'], 'album': row['album'],
                'artwork': row['pic'], 'durationMs': row['duration'],
            }
    for provider, ids, table in (('kugou', kugou, 'kugou_tracks'), ('qqmusic', qqmusic, 'qq_library_tracks')):
        if ids:
            marks = ','.join('?' for _ in ids)
            for row in conn.execute(f'SELECT id,resource FROM {table} WHERE id IN ({marks})', ids):
                data[provider, row['id']] = json.loads(row['resource'])
    if ext_refs:
        by_provider = {}
        for provider, ident in ext_refs:
            by_provider.setdefault(provider, []).append(ident)
        for provider, ids in by_provider.items():
            uniq = list(dict.fromkeys(ids))
            marks = ','.join('?' for _ in uniq)
            for row in conn.execute(
                f'SELECT id, resource FROM aggregate_external_tracks WHERE provider=? AND id IN ({marks})',
                [provider, *uniq],
            ):
                ext_doc = json.loads(row['resource'])
                key = (provider, row['id'])
                if key not in data:
                    data[key] = ext_doc
                else:
                    existing = data[key]
                    if not existing.get('name') and ext_doc.get('name'):
                        existing.update({k: v for k, v in ext_doc.items() if k != 'meta'})
                    if ext_doc.get('meta'):
                        existing['meta'] = {**(existing.get('meta') or {}), **ext_doc['meta']}
    engine_set = set(engine_supported_platforms())
    out = []
    for provider, ident, origin, direct_only in normalized:
        base = dict(data.get((provider, ident), {'name': '歌曲资料暂不可用'}))
        effective_direct = (origin == 'direct' or bool(direct_only)) and (provider not in engine_set)
        base.update({
            'provider': provider,
            'id': ident,
            'kind': 'song',
            'origin': origin,
            'directOnly': effective_direct,
            'playbackMode': 'direct' if effective_direct else 'engine',
        })
        out.append(base)
    return out


def qq_track(song):
    return {'provider': 'qqmusic', 'id': song['id'], 'kind': 'song',
            'name': song['name'], 'artists': song['artists'], 'album': song['album'],
            'artwork': song['pic'], 'durationMs': song['duration'],
            'qq_id': song['qq_id'], 'videoId': str(song['mv'] or '')}


def prepare_tracks(refs, client_meta=None):
    client_meta = client_meta or {}
    with transaction() as conn:
        missing = [(row['provider'], row['id']) for row in track_rows(conn, refs) if 'durationMs' not in row]
    netease = [ident for provider, ident in missing if provider == 'netease' and (provider, ident) not in client_meta]
    kugou = [ident for provider, ident in missing if provider == 'kugou' and KUGOU_FULL_ID_RE.fullmatch(ident) and (provider, ident) not in client_meta]
    qqmusic = [ident for provider, ident in missing if provider == 'qqmusic' and (provider, ident) not in client_meta]
    if netease:
        found = cm_ncm.song_detail(netease)
        if {str(row['ncm_id']) for row in found} != set(netease):
            fail(404, 'track_not_found', '找不到部分网易云曲目')
        cm_db.upsert_songs_many(found)
    qq_rows = []
    if qqmusic:
        try:
            found = cm_qq_catalog.read('/song/detail', {'ids': ','.join(qqmusic)}, None, cm_qq.call, cm_qq.Error)
        except cm_qq.Error as exc:
            fail(503 if exc.status == 503 else 502, 'upstream_error', 'QQ 音乐曲目资料暂不可用')
        if {row['id'] for row in found['songs']} != set(qqmusic):
            fail(404, 'track_not_found', '找不到部分 QQ 音乐曲目')
        qq_rows = [qq_track(row) for row in found['songs']]
    return (cm_kugou.tracks(kugou) if kugou else [], qq_rows)


def _save_meta_for_ref(conn, provider, ident, doc):
    if not doc:
        return
    if provider == 'netease' and doc.get('name') and re.fullmatch(r'[1-9][0-9]{0,18}', ident):
        cm_db.upsert_song({
            'ncm_id': int(ident),
            'name': doc['name'],
            'artists': doc.get('artists') or '',
            'album': doc.get('album') or '',
            'pic': doc.get('artwork') or '',
            'duration': int(doc.get('durationMs') or 0),
        }, conn=conn)
    elif provider == 'kugou' and KUGOU_FULL_ID_RE.fullmatch(ident) and doc.get('name'):
        cm_kugou_library._save_resources(conn, [doc])
    elif provider == 'qqmusic' and doc.get('name'):
        conn.execute('INSERT OR IGNORE INTO qq_library_tracks(id,resource) VALUES (?,?)',
                     (ident, json.dumps(doc, ensure_ascii=False)))
    _save_external_track(conn, provider, ident, doc)


_SELECT = """SELECT p.*,a.kugou_alias,a.version,a.shared,a.legacy_public,
    (uf.playlist_id IS NOT NULL) AS is_favorites,
    (SELECT COUNT(*) FROM aggregate_tracks t WHERE t.playlist_id=p.id) AS track_count
    FROM playlists p
    JOIN aggregate_playlists a ON a.playlist_id=p.id
    LEFT JOIN aggregate_user_favorites uf ON uf.playlist_id=p.id"""


def resource(row):
    is_fav = bool(row['is_favorites'])
    return {'id': f"aggregate:{row['id']}", 'kind': 'playlist', 'source': 'aggregate',
            'name': row['name'], 'description': row['description'], 'artwork': row['cover'],
            'trackCount': row['track_count'], 'version': row['version'], 'shared': bool(row['shared']),
            'editable': True, 'liked': is_fav, 'isFavorites': is_fav, 'deletable': not is_fav}


def owned(conn, uid, pid, version=None):
    row = conn.execute(_SELECT + ' WHERE p.id=? AND p.user_id=?', (pid, uid)).fetchone()
    if row is None:
        fail(404, 'not_found', '歌单不存在')
    if version is not None and (type(version) is not int or version != row['version']):
        fail(409, 'revision_conflict', '歌单已经更新，请刷新后重试')
    return row


def provider_counts(conn, pid):
    rows = conn.execute(
        'SELECT provider, COUNT(*) FROM aggregate_tracks WHERE playlist_id=? GROUP BY provider',
        (pid,),
    ).fetchall()
    return {row[0]: int(row[1]) for row in rows if row[1]}


def list_playlists(uid, offset, limit):
    with transaction(write=True) as conn:
        ensure_favorites_playlist(conn, uid)
    with transaction() as conn:
        rows = conn.execute(
            _SELECT + ' WHERE p.user_id=? ORDER BY (uf.playlist_id IS NOT NULL) DESC, p.created_at DESC, p.id DESC LIMIT ? OFFSET ?',
            (uid, limit + 1, offset),
        )
        return page([resource(row) for row in rows], offset, limit)


def legacy_alias(uid, alias):
    with transaction() as conn:
        row = conn.execute(_SELECT + ' WHERE p.user_id=? AND a.kugou_alias=?', (uid, alias)).fetchone()
        if row is None:
            fail(404, 'not_found', '歌单不存在')
        return {'resource': resource(row)}


def visibility(pid):
    with transaction() as conn:
        return conn.execute('SELECT legacy_public,shared FROM aggregate_playlists WHERE playlist_id=?', (pid,)).fetchone()


def detail(uid, pid, offset, limit, shared=False, provider_filter=None):
    selected_provider = _normalize_provider_filter(provider_filter)
    with transaction() as conn:
        if shared:
            row = conn.execute(_SELECT + ' WHERE p.id=? AND a.shared=1', (pid,)).fetchone()
            if row is None:
                fail(404, 'not_found', '歌单不存在或未开启分享')
        else:
            row = owned(conn, uid, pid)
        if selected_provider:
            tracks = conn.execute(
                '''SELECT provider,track_id,origin,direct_only FROM aggregate_tracks
                   WHERE playlist_id=? AND provider=?
                   ORDER BY position,provider,track_id LIMIT ? OFFSET ?''',
                (pid, selected_provider, limit + 1, offset),
            )
        else:
            tracks = conn.execute(
                '''SELECT provider,track_id,origin,direct_only FROM aggregate_tracks
                   WHERE playlist_id=?
                   ORDER BY position,provider,track_id LIMIT ? OFFSET ?''',
                (pid, limit + 1, offset),
            )
        result = page(track_rows(conn, [tuple(track) for track in tracks]), offset, limit)
        counts = provider_counts(conn, pid)
        return {
            'resource': {**resource(row), 'editable': not shared},
            'tracks': result['items'],
            'providerCounts': counts,
            'enginePlatforms': engine_supported_platforms(),
            'nextOffset': result['nextOffset'],
        }


def _append(conn, row, refs, new_resources, *, origin='server', client_meta=None):
    kugou, qqmusic = new_resources
    client_meta = client_meta or {}
    cm_kugou_library._save_resources(conn, kugou)
    conn.executemany('INSERT OR IGNORE INTO qq_library_tracks(id,resource) VALUES (?,?)',
                     [(track['id'], json.dumps(track, ensure_ascii=False)) for track in qqmusic])
    pid = row['id']
    for provider, ident in refs:
        direct_only = _compute_direct_only(provider, origin)
        meta_doc = client_meta.get((provider, ident))
        if meta_doc:
            _save_meta_for_ref(conn, provider, ident, meta_doc)
        if provider == 'netease':
            conn.execute('INSERT OR IGNORE INTO playlist_tracks(playlist_id,ncm_id) VALUES (?,?)', (pid, int(ident)))
            conn.execute('UPDATE aggregate_tracks SET origin=?, direct_only=? WHERE playlist_id=? AND provider=? AND track_id=?',
                         (origin, direct_only, pid, provider, ident))
        elif provider == 'kugou' and row['kugou_alias'] is not None and KUGOU_FULL_ID_RE.fullmatch(ident):
            conn.execute('INSERT OR IGNORE INTO kugou_playlist_tracks(playlist_id,track_id) VALUES (?,?)', (row['kugou_alias'], ident))
            conn.execute('UPDATE aggregate_tracks SET origin=?, direct_only=? WHERE playlist_id=? AND provider=? AND track_id=?',
                         (origin, direct_only, pid, provider, ident))
        else:
            conn.execute(
                """INSERT OR IGNORE INTO aggregate_tracks(playlist_id, provider, track_id, position, origin, direct_only)
                   SELECT ?,?,?,COALESCE(MAX(position),0)+1,?,?
                   FROM aggregate_tracks WHERE playlist_id=?""",
                (pid, provider, ident, origin, direct_only, pid),
            )


def create(uid, name, description, refs, *, snapshot=None):
    resources = prepare_tracks(refs)
    with transaction(write=True) as conn:
        if snapshot is not None:
            saved = conn.execute("SELECT * FROM playlists WHERE id=? AND user_id=? AND source='ncm'", (snapshot, uid)).fetchone()
            if saved is None:
                fail(404, 'not_found', '歌单快照不存在')
            name, description, cover = saved['name'], saved['description'], saved['cover']
            refs = [('netease', str(row[0])) for row in conn.execute(
                'SELECT ncm_id FROM playlist_tracks WHERE playlist_id=? ORDER BY seq', (snapshot,))]
        else:
            cover = ''
        return _create(conn, uid, name, description, cover, refs, resources)


def _create(conn, uid, name, description, cover, refs, resources):
    now = int(time.time())
    pid = conn.execute('''INSERT INTO playlists(user_id,name,description,cover,created_at,updated_at)
                          VALUES (?,?,?,?,?,?)''', (uid, name, description, cover, now, now)).lastrowid
    conn.execute('UPDATE aggregate_playlists SET legacy_public=0 WHERE playlist_id=?', (pid,))
    _append(conn, owned(conn, uid, pid), refs, resources)
    return {'resource': resource(owned(conn, uid, pid))}


def _import_result(conn, uid, request_id, source_key):
    row = conn.execute('''SELECT playlist_id,source_key,skipped_count FROM playlist_import_requests
                          WHERE user_id=? AND request_id=?''', (uid, request_id)).fetchone()
    if row is None:
        return None
    if row['source_key'] != source_key:
        fail(409, 'import_request_conflict', '此导入编号已用于另一份来源歌单')
    return {'resource': resource(owned(conn, uid, row['playlist_id'])), 'skippedCount': row['skipped_count']}


def import_result(uid, request_id, source_key):
    with transaction() as conn:
        return _import_result(conn, uid, request_id, source_key)


def import_copy(uid, request_id, source_key, playlist, tracks, netease_songs, skipped_count=0):
    by_ref = {}
    for track in tracks:
        by_ref.setdefault(track_ref(track), track)
    refs = list(by_ref)
    resources = ([by_ref[ref] for ref in refs if ref[0] == 'kugou'],
                 [by_ref[ref] for ref in refs if ref[0] == 'qqmusic'])
    with transaction(write=True) as conn:
        previous = _import_result(conn, uid, request_id, source_key)
        if previous is not None:
            return previous
        cm_db.upsert_songs_many(netease_songs, conn=conn)
        result = _create(conn, uid, playlist['name'], playlist['description'], playlist['artwork'], refs, resources)
        pid = int(result['resource']['id'].split(':')[1])
        conn.execute('INSERT INTO playlist_import_requests VALUES (?,?,?,?,?)', (uid, request_id, source_key, pid, skipped_count))
        return {**result, 'skippedCount': skipped_count}


def modify(uid, pid, action, body):
    version = body.get('version')
    if type(version) is not int or version < 1:
        fail(400, 'invalid_input', '需要歌单版本号')
    origin = _normalize_origin(body.get('origin'), default='server')
    raw_tracks = body.get('tracks')
    refs = track_refs(raw_tracks, 10000 if action == 'order' else 50, action == 'order') if action in ('add', 'remove', 'order') else []
    client_meta = {}
    if action == 'add' and isinstance(raw_tracks, list):
        for item in raw_tracks:
            ref = track_ref(item)
            doc = _normalize_client_meta(ref[0], ref[1], item)
            if doc:
                client_meta[ref] = doc
    with transaction() as conn:
        row = owned(conn, uid, pid, version)
        if action == 'delete' and row['is_favorites']:
            fail(403, 'not_deletable', '系统流声聚合歌单不可删除')
    resources = prepare_tracks(refs, client_meta=client_meta) if action == 'add' else ([], [])
    with transaction(write=True) as conn:
        row = owned(conn, uid, pid, version)
        if action == 'delete':
            if row['is_favorites']:
                fail(403, 'not_deletable', '系统流声聚合歌单不可删除')
            conn.execute('DELETE FROM playlists WHERE id=?', (pid,))
            conn.execute('DELETE FROM playlist_tracks WHERE playlist_id=?', (pid,))
            if row['kugou_alias'] is not None:
                conn.execute('DELETE FROM kugou_playlist_tracks WHERE playlist_id=?', (row['kugou_alias'],))
            return {'ok': True}
        if action == 'edit':
            name = value_text(body.get('name', row['name']), 60, required=True)
            description = value_text(body.get('description', row['description']), 300)
            if row['kugou_alias'] is not None:
                conn.execute('UPDATE kugou_playlists SET name=?,description=? WHERE id=?', (name, description, row['kugou_alias']))
            else:
                conn.execute('UPDATE playlists SET name=?,description=? WHERE id=?', (name, description, pid))
            if 'shared' in body:
                conn.execute('UPDATE aggregate_playlists SET shared=? WHERE playlist_id=?', (flag(body, 'shared'), pid))
        if action == 'add':
            _append(conn, row, refs, resources, origin=origin, client_meta=client_meta)
        if action == 'remove':
            for provider, ident in refs:
                if provider == 'netease':
                    conn.execute('DELETE FROM playlist_tracks WHERE playlist_id=? AND ncm_id=?', (pid, int(ident)))
                elif provider == 'kugou' and row['kugou_alias'] is not None:
                    conn.execute('DELETE FROM kugou_playlist_tracks WHERE playlist_id=? AND track_id=?', (row['kugou_alias'], ident))
                else:
                    conn.execute('DELETE FROM aggregate_tracks WHERE playlist_id=? AND provider=? AND track_id=?', (pid, provider, ident))
        if action == 'order':
            existing = {tuple(item) for item in conn.execute('SELECT provider,track_id FROM aggregate_tracks WHERE playlist_id=?', (pid,))}
            if set(refs) != existing or len(body['tracks']) != len(refs):
                fail(400, 'invalid_input', '排序需要每首曲目各出现一次')
            conn.executemany('UPDATE aggregate_tracks SET position=? WHERE playlist_id=? AND provider=? AND track_id=?',
                             [(pos, pid, provider, ident) for pos, (provider, ident) in enumerate(refs, 1)])
        conn.execute('UPDATE aggregate_playlists SET version=version+1 WHERE playlist_id=?', (pid,))
        conn.execute('UPDATE playlists SET updated_at=? WHERE id=?', (int(time.time()), pid))
        return {'resource': resource(owned(conn, uid, pid))}


def value_text(value, maximum, required=False):
    if not isinstance(value, str) or len(value) > maximum or (required and not value.strip()):
        fail(400, 'invalid_input', '文本为空或长度超出限制')
    return value.strip()


def flag(body, name):
    value = body.get(name)
    if type(value) is not bool:
        fail(400, 'invalid_input', f'{name} 必须是布尔值')
    return value


def sync_favorite_track(uid, provider, ident, selected, *, origin='server', track_meta=None):
    provider, ident = track_ref({'provider': provider, 'id': ident})
    origin = _normalize_origin(origin, default='server')
    direct_only = _compute_direct_only(provider, origin)
    meta_doc = _normalize_client_meta(provider, ident, track_meta) if selected else None
    with transaction(write=True) as conn:
        pid = ensure_favorites_playlist(conn, uid)
        if selected:
            if meta_doc:
                _save_meta_for_ref(conn, provider, ident, meta_doc)
            if provider == 'netease':
                conn.execute('INSERT OR IGNORE INTO playlist_tracks(playlist_id, ncm_id) VALUES (?, ?)',
                             (pid, int(ident)))
            existing = conn.execute(
                'SELECT origin, direct_only FROM aggregate_tracks WHERE playlist_id=? AND provider=? AND track_id=?',
                (pid, provider, ident),
            ).fetchone()
            if existing is None:
                conn.execute(
                    '''INSERT OR IGNORE INTO aggregate_tracks(playlist_id, provider, track_id, position, origin, direct_only)
                       SELECT ?,?,?,COALESCE(MAX(position),0)+1,?,?
                       FROM aggregate_tracks WHERE playlist_id=?''',
                    (pid, provider, ident, origin, direct_only, pid),
                )
            elif existing['origin'] != origin or int(existing['direct_only']) != direct_only:
                conn.execute(
                    'UPDATE aggregate_tracks SET origin=?, direct_only=? WHERE playlist_id=? AND provider=? AND track_id=?',
                    (origin, direct_only, pid, provider, ident),
                )
        else:
            if provider == 'netease':
                conn.execute('DELETE FROM playlist_tracks WHERE playlist_id=? AND ncm_id=?', (pid, int(ident)))
            conn.execute('DELETE FROM aggregate_tracks WHERE playlist_id=? AND provider=? AND track_id=?',
                         (pid, provider, ident))
        conn.execute('UPDATE aggregate_playlists SET version=version+1 WHERE playlist_id=?', (pid,))
        conn.execute('UPDATE playlists SET updated_at=? WHERE id=?', (int(time.time()), pid))
        return pid


def list_favorites(uid, offset, limit, provider_filter=None):
    _normalize_provider_filter(provider_filter)
    with transaction(write=True) as conn:
        pid = ensure_favorites_playlist(conn, uid)
    data = detail(uid, pid, offset, limit, provider_filter=provider_filter)
    return {
        'resource': data['resource'],
        'items': data['tracks'],
        'providerCounts': data['providerCounts'],
        'enginePlatforms': data['enginePlatforms'],
        'nextOffset': data['nextOffset'],
    }


def selected_favorites(uid, refs):
    with transaction(write=True) as conn:
        pid = ensure_favorites_playlist(conn, uid)
    with transaction() as conn:
        found = set()
        by_provider = {}
        for provider, ident in refs:
            by_provider.setdefault(provider, []).append(ident)
        for provider, ids in by_provider.items():
            marks = ','.join('?' for _ in ids)
            for row in conn.execute(
                f'SELECT track_id FROM aggregate_tracks WHERE playlist_id=? AND provider=? AND track_id IN ({marks})',
                [pid, provider, *ids],
            ):
                found.add((provider, row[0]))
        return [{'provider': provider, 'id': ident} for provider, ident in refs if (provider, ident) in found]


def set_favorite(uid, ref, selected, *, origin='server', track_meta=None):
    provider, ident = ref
    if provider not in TRACK_PROVIDERS:
        fail(400, 'wrong_platform', '不支持收藏此平台曲目')
    origin = _normalize_origin(origin, default='server')
    direct_only = _compute_direct_only(provider, origin)
    meta_doc = _normalize_client_meta(provider, ident, track_meta) if selected else None
    client_meta = {ref: meta_doc} if meta_doc else {}
    resources = ([], [])
    if selected and provider in ('netease', 'kugou', 'qqmusic') and (not meta_doc or not meta_doc.get('name')):
        try:
            resources = prepare_tracks([ref], client_meta={})
        except Error:
            if origin == 'server' and provider in ('netease', 'kugou') and (
                provider == 'netease' or KUGOU_FULL_ID_RE.fullmatch(ident)
            ):
                raise
            resources = ([], [])
    kugou_rows, qq_rows = resources
    with transaction(write=True) as conn:
        pid = ensure_favorites_playlist(conn, uid)
        if selected:
            if meta_doc:
                _save_meta_for_ref(conn, provider, ident, meta_doc)
            if provider == 'netease':
                conn.execute('INSERT OR IGNORE INTO likes(user_id,ncm_id,created_at) VALUES (?,?,?)',
                             (uid, int(ident), int(time.time())))
                conn.execute('INSERT OR IGNORE INTO playlist_tracks(playlist_id,ncm_id) VALUES (?,?)',
                             (pid, int(ident)))
            elif provider == 'kugou' and KUGOU_FULL_ID_RE.fullmatch(ident):
                if kugou_rows:
                    cm_kugou_library._save_resources(conn, kugou_rows)
                if conn.execute('SELECT 1 FROM kugou_tracks WHERE id=?', (ident,)).fetchone():
                    conn.execute('INSERT OR IGNORE INTO kugou_favorites(user_id,track_id) VALUES (?,?)', (uid, ident))
            elif provider == 'qqmusic':
                if qq_rows:
                    conn.executemany('INSERT OR IGNORE INTO qq_library_tracks(id,resource) VALUES (?,?)',
                                     [(t['id'], json.dumps(t, ensure_ascii=False)) for t in qq_rows])
                if conn.execute('SELECT 1 FROM qq_library_tracks WHERE id=?', (ident,)).fetchone():
                    conn.execute('INSERT OR IGNORE INTO qq_favorites(user_id,track_id) VALUES (?,?)', (uid, ident))
            existing = conn.execute(
                'SELECT 1 FROM aggregate_tracks WHERE playlist_id=? AND provider=? AND track_id=?',
                (pid, provider, ident),
            ).fetchone()
            if existing is None:
                conn.execute(
                    '''INSERT OR IGNORE INTO aggregate_tracks(playlist_id, provider, track_id, position, origin, direct_only)
                       SELECT ?,?,?,COALESCE(MAX(position),0)+1,?,?
                       FROM aggregate_tracks WHERE playlist_id=?''',
                    (pid, provider, ident, origin, direct_only, pid),
                )
            else:
                conn.execute(
                    'UPDATE aggregate_tracks SET origin=?, direct_only=? WHERE playlist_id=? AND provider=? AND track_id=?',
                    (origin, direct_only, pid, provider, ident),
                )
        else:
            if provider == 'netease':
                conn.execute('DELETE FROM likes WHERE user_id=? AND ncm_id=?', (uid, int(ident)))
                conn.execute('DELETE FROM playlist_tracks WHERE playlist_id=? AND ncm_id=?', (pid, int(ident)))
            elif provider == 'kugou':
                conn.execute('DELETE FROM kugou_favorites WHERE user_id=? AND track_id=?', (uid, ident))
            elif provider == 'qqmusic':
                conn.execute('DELETE FROM qq_favorites WHERE user_id=? AND track_id=?', (uid, ident))
            conn.execute('DELETE FROM aggregate_tracks WHERE playlist_id=? AND provider=? AND track_id=?',
                         (pid, provider, ident))
        conn.execute('UPDATE aggregate_playlists SET version=version+1 WHERE playlist_id=?', (pid,))
        conn.execute('UPDATE playlists SET updated_at=? WHERE id=?', (int(time.time()), pid))
    return {'selected': selected, 'directOnly': bool(direct_only), 'playbackMode': 'direct' if direct_only else 'engine'}


def sync_favorites_batch(uid, provider, raw_tracks, *, origin='direct', mode='merge'):
    if provider not in TRACK_PROVIDERS:
        fail(400, 'invalid_input', '不支持的音乐平台')
    origin = _normalize_origin(origin, default='direct')
    if mode != 'merge':
        fail(400, 'invalid_input', '不支持的同步模式')
    if not isinstance(raw_tracks, list) or len(raw_tracks) > 500:
        fail(400, 'invalid_input', '单次同步曲目数量须在 0–500 之间')
    items = {}
    for raw in raw_tracks:
        if not isinstance(raw, dict):
            fail(400, 'invalid_input', '曲目项必须是 JSON 对象')
        item_provider = raw.get('provider', provider)
        if item_provider != provider:
            fail(400, 'wrong_platform', '批量同步须使用同一平台曲目')
        ref = track_ref({'provider': provider, 'id': raw.get('id')})
        if ref not in items:
            items[ref] = _normalize_client_meta(provider, ref[1], raw)
    direct_only = _compute_direct_only(provider, origin)
    with transaction(write=True) as conn:
        pid = ensure_favorites_playlist(conn, uid)
        existing = {
            row[0] for row in conn.execute(
                'SELECT track_id FROM aggregate_tracks WHERE playlist_id=? AND provider=?',
                (pid, provider),
            ).fetchall()
        }
        pos = int(conn.execute(
            'SELECT COALESCE(MAX(position), 0) FROM aggregate_tracks WHERE playlist_id=?', (pid,)
        ).fetchone()[0])
        added = 0
        now = int(time.time())
        for (_, ident), doc in items.items():
            if doc:
                _save_meta_for_ref(conn, provider, ident, doc)
            if provider == 'netease' and re.fullmatch(r'[1-9][0-9]{0,18}', ident):
                conn.execute('INSERT OR IGNORE INTO likes(user_id, ncm_id, created_at) VALUES (?, ?, ?)',
                             (uid, int(ident), now))
                conn.execute('INSERT OR IGNORE INTO playlist_tracks(playlist_id, ncm_id) VALUES (?, ?)',
                             (pid, int(ident)))
            elif provider == 'kugou' and KUGOU_FULL_ID_RE.fullmatch(ident):
                if conn.execute('SELECT 1 FROM kugou_tracks WHERE id=?', (ident,)).fetchone():
                    conn.execute('INSERT OR IGNORE INTO kugou_favorites(user_id, track_id) VALUES (?, ?)', (uid, ident))
            elif provider == 'qqmusic':
                if conn.execute('SELECT 1 FROM qq_library_tracks WHERE id=?', (ident,)).fetchone():
                    conn.execute('INSERT OR IGNORE INTO qq_favorites(user_id, track_id) VALUES (?, ?)', (uid, ident))
            if ident not in existing:
                pos += 1
                conn.execute(
                    '''INSERT OR IGNORE INTO aggregate_tracks(playlist_id, provider, track_id, position, origin, direct_only)
                       VALUES (?, ?, ?, ?, ?, ?)''',
                    (pid, provider, ident, pos, origin, direct_only),
                )
                existing.add(ident)
                added += 1
            else:
                conn.execute(
                    'UPDATE aggregate_tracks SET origin=?, direct_only=? WHERE playlist_id=? AND provider=? AND track_id=?',
                    (origin, direct_only, pid, provider, ident),
                )
        if added:
            conn.execute('UPDATE aggregate_playlists SET version=version+1 WHERE playlist_id=?', (pid,))
            conn.execute('UPDATE playlists SET updated_at=? WHERE id=?', (now, pid))
        row = owned(conn, uid, pid)
        counts = provider_counts(conn, pid)
        return {
            'resource': resource(row),
            'added': added,
            'total': row['track_count'],
            'providerCounts': counts,
            'enginePlatforms': engine_supported_platforms(),
        }
