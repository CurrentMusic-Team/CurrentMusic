"""YouTube Music catalogue, lyrics and ticketed audio streaming via the local adapter."""
from collections import OrderedDict
from dataclasses import dataclass
from http.client import HTTPException
import ipaddress
import json
import os
from pathlib import Path
import re
import secrets
import socket
import threading
import time
import unicodedata
from urllib.error import HTTPError
from urllib.parse import parse_qs, urlencode, urljoin, urlsplit
from urllib.request import HTTPRedirectHandler, ProxyHandler, Request, build_opener

import cm_db
import cm_kugou


OPERATIONS = (
    'catalog.search', 'catalog.track', 'catalog.video', 'catalog.album',
    'catalog.artist', 'catalog.playlist', 'discover.suggest', 'track.lyrics',
    'playback.qualities', 'playback.resolve',
)
SEARCH_TYPES = ('song', 'video', 'album', 'artist', 'playlist')
SEARCH_FILTER = {
    'song': 'songs', 'video': 'videos', 'album': 'albums',
    'artist': 'artists', 'playlist': 'playlists',
}
QUALITIES = ('high', 'standard')
FORMATS = ('auto', 'opus', 'm4a')
VIDEO_ID = re.compile(r'[A-Za-z0-9_-]{11}')
BROWSE_ID = re.compile(r'[A-Za-z0-9_-]{2,160}')
BYTES = re.compile(r'bytes=(?:[0-9]{1,12}-[0-9]{0,12}|-[0-9]{1,12})')
CONTENT_RANGE = re.compile(r'bytes (?:([0-9]{1,12})-([0-9]{1,12})|\*)/([0-9]{1,12})')
DURATION_TEXT = re.compile(r'(?:(\d{1,3}):)?(\d{1,2}):(\d{2})')
ASCII_POLLUTION = re.compile(
    r'\b(?:live|cover|remix|dj|karaoke|ktv|instrumental|acoustic|sped\s*up|slowed|nightcore|8d|piano\s*version)\b',
    re.IGNORECASE,
)
CJK_POLLUTION = re.compile(r'(?:翻唱|伴奏|纯音乐|純音樂|吉他版|钢琴版|鋼琴版|现场版|現場版)')
BRACKET_SEGMENT = re.compile(r'\([^)]*\)|\[[^\]]*\]|【[^】]*】|（[^）]*）')
ARTIST_SPLIT = re.compile(r'[/、,，&]')
IMAGE_HOSTS = ('.googleusercontent.com', '.ytimg.com', '.ggpht.com')
MAX_JSON = 8 * 1024 * 1024
MAX_CACHE_ITEMS = 128
MAX_CACHE_BYTES = 16 * 1024 * 1024
MAX_TICKETS = 2048
MAX_AUDIO_SIZE = 128 * 1024 * 1024
MAX_TICKET_TTL = 480


class Error(Exception):
    """Domain error mapped to HTTP status and machine-readable code."""

    def __init__(self, status, code, message):
        super().__init__(message)
        self.status, self.code = status, code


class _NoRedirect(HTTPRedirectHandler):
    def redirect_request(self, *_args):
        return None


_opener = build_opener(ProxyHandler({}), _NoRedirect())
_cache_lock = threading.RLock()
_cache = OrderedDict()
_ticket_lock = threading.Lock()
_tickets = {}
_media_slots = threading.BoundedSemaphore(32)


@dataclass
class Ticket:
    uid: int
    expires: float
    mime: str
    url: str
    max_size: int = MAX_AUDIO_SIZE


def base():
    """Return the validated loopback base URL for the standalone ytmusic-api service."""
    address = os.environ.get('CM_YTMUSIC_BASE', '').strip().rstrip('/')
    if re.fullmatch(r'http://127\.0\.0\.1:[1-9][0-9]{0,4}', address) and int(address.rsplit(':', 1)[1]) < 65536:
        return address
    return ''


def token_path():
    return os.environ.get('CM_YTMUSIC_TOKEN_FILE', '').strip()


def playback_enabled():
    return bool(base() and os.environ.get('CM_YTMUSIC_PLAYBACK') == '1')


def require_login():
    return os.environ.get('CM_YTMUSIC_REQUIRE_LOGIN') == '1'


def authorized(uid):
    account = cm_db.get_user(uid) if uid else None
    return cm_kugou.authorized_user(account)


def capabilities():
    """Describe enabled YouTube Music catalogue and playback operations."""
    enabled = bool(base())
    playback = playback_enabled()
    return {
        'id': 'ytmusic',
        'name': 'YouTube Music',
        'version': 1,
        'resourceKinds': list(SEARCH_TYPES),
        'catalog': enabled,
        'playback': playback,
        'operations': [name for name in OPERATIONS if not name.startswith('playback.') or playback] if enabled else [],
    }


def _token():
    path_str = token_path()
    if not path_str:
        raise Error(503, 'ytmusic_unavailable', 'YouTube Music 服务凭据未配置')
    try:
        with Path(path_str).open('r', encoding='ascii') as source:
            if os.fstat(source.fileno()).st_mode & 0o077:
                raise ValueError('insecure token permissions')
            value = source.read(4097).strip()
        if not 32 <= len(value) <= 4096 or not re.fullmatch(r'[\x21-\x7e]+', value):
            raise ValueError('invalid token value')
        return value
    except (OSError, ValueError):
        raise Error(503, 'ytmusic_unavailable', 'YouTube Music 服务凭据未就绪') from None


def _call(path, params=None, timeout=48):
    if not base():
        raise Error(503, 'ytmusic_unavailable', 'YouTube Music 服务暂未启用')
    token = _token()
    url = base() + path + ('?' + urlencode(params) if params else '')
    request = Request(url, headers={'Accept': 'application/json', 'Authorization': 'Bearer ' + token})
    try:
        try:
            response = _opener.open(request, timeout=timeout)
        except HTTPError as error:
            response = error
        with response:
            status = response.status
            raw = response.read(MAX_JSON + 1)
            if len(raw) > MAX_JSON:
                raise ValueError('response too large')
            result = json.loads(raw)
        if status == 200 and isinstance(result, dict):
            return result
        code = result.get('code') if isinstance(result, dict) else ''
        if status == 400:
            raise Error(400, 'invalid_input', '请求参数格式错误')
        if status == 401 and code == 'youtube_cookie_invalid_or_expired':
            raise Error(503, 'ytmusic_login_expired', 'YouTube Music 服务端登录态已失效，请重新导入 Cookie')
        if status == 401:
            raise Error(503, 'ytmusic_unavailable', 'YouTube Music 服务认证失败')
        if status == 404:
            raise Error(404, 'not_found', '未找到对应的 YouTube Music 资源')
        if status == 409 or (status == 503 and code == 'youtube_login_required'):
            raise Error(503, 'ytmusic_login_required', 'YouTube Music 当前需要配置登录 Cookie 后播放')
        if status == 422 and code == 'youtube_format_unavailable':
            raise Error(422, 'playback_format_unavailable', '当前曲目没有所选格式的音轨')
        if status == 503:
            raise Error(503, 'ytmusic_busy', 'YouTube Music 服务暂时繁忙，请稍后重试')
        if status == 504:
            raise Error(504, 'ytmusic_upstream_timeout', 'YouTube Music 上游响应超时')
    except (OSError, ValueError, HTTPException):
        pass
    raise Error(502, 'ytmusic_upstream_error', 'YouTube Music 上游暂不可用')


def _cached(key, load, ttl):
    scoped = base(), key
    with _cache_lock:
        entry = _cache.get(scoped)
        if entry and entry[0] > time.monotonic():
            _cache.move_to_end(scoped)
            return entry[1]
    value = load()
    size = len(json.dumps(value, ensure_ascii=False).encode())
    if size > MAX_CACHE_BYTES:
        return value
    with _cache_lock:
        _cache[scoped] = time.monotonic() + ttl, value, size
        _cache.move_to_end(scoped)
        while len(_cache) > MAX_CACHE_ITEMS or sum(row[2] for row in _cache.values()) > MAX_CACHE_BYTES:
            _cache.popitem(last=False)
    return value


def _text(value, limit=300):
    return str(value or '').replace('\x00', '').strip()[:limit]


def _integer(data, name, lo, hi, default):
    value = data.get(name, default)
    if type(value) is not int or not lo <= value <= hi:
        raise Error(400, 'invalid_input', f'{name} 超出允许范围')
    return value


def _valid_image_url(value):
    if not isinstance(value, str) or len(value) > 4096 or any(ord(c) < 33 for c in value):
        return ''
    try:
        parsed = urlsplit(value)
        host = (parsed.hostname or '').lower()
        if (parsed.scheme == 'https' and parsed.port is None and not parsed.username and not parsed.password
                and not parsed.fragment and host.endswith(IMAGE_HOSTS)):
            return value
    except ValueError:
        pass
    return ''


def _image(value):
    if isinstance(value, str):
        return _valid_image_url(value)
    if isinstance(value, dict):
        return _image(value.get('thumbnails') or value.get('url'))
    if not isinstance(value, list):
        return ''
    best_url = ''
    best_width = -1
    for entry in value:
        if not isinstance(entry, dict):
            continue
        candidate = _valid_image_url(entry.get('url'))
        if not candidate:
            continue
        width = entry.get('width') if type(entry.get('width')) is int else 0
        if width >= best_width:
            best_url, best_width = candidate, width
    return best_url


def _duration_ms(row):
    for key in ('duration_seconds', 'lengthSeconds'):
        raw = row.get(key)
        if type(raw) is int and raw >= 0:
            return raw * 1000
        if isinstance(raw, str) and raw.isdigit():
            return int(raw) * 1000
    text = row.get('duration')
    if isinstance(text, str):
        matched = DURATION_TEXT.fullmatch(text.strip())
        if matched:
            hours = int(matched[1] or 0)
            minutes = int(matched[2])
            seconds = int(matched[3])
            return (hours * 3600 + minutes * 60 + seconds) * 1000
    return 0


def _artists(row):
    entries = row.get('artists')
    names, ids = [], []
    if isinstance(entries, list):
        for entry in entries:
            if isinstance(entry, dict):
                name = _text(entry.get('name'), 120)
                if name:
                    names.append(name)
                aid = entry.get('id')
                if isinstance(aid, str) and BROWSE_ID.fullmatch(aid):
                    ids.append(aid)
            elif isinstance(entry, str) and entry.strip():
                names.append(_text(entry, 120))
    if not names:
        author = row.get('author')
        if isinstance(author, dict):
            name = _text(author.get('name'), 120)
            if name:
                names.append(name)
            aid = author.get('id')
            if isinstance(aid, str) and BROWSE_ID.fullmatch(aid):
                ids.append(aid)
        elif isinstance(author, str) and author.strip():
            names.append(_text(author, 120))
    return _text(' / '.join(names), 300), list(dict.fromkeys(ids))


def _album_info(row, fallback_album='', fallback_album_id=''):
    album = row.get('album')
    if isinstance(album, dict):
        name = _text(album.get('name'), 300)
        aid = album.get('id') if isinstance(album.get('id'), str) and BROWSE_ID.fullmatch(album.get('id')) else ''
        return name or fallback_album, aid or fallback_album_id
    if isinstance(album, str) and album.strip():
        return _text(album, 300), fallback_album_id
    return fallback_album, fallback_album_id


def _song_item(row, kind='song', fallback_album='', fallback_album_id='', fallback_artwork=''):
    if not isinstance(row, dict):
        return None
    vid = row.get('videoId')
    if not isinstance(vid, str) or not VIDEO_ID.fullmatch(vid):
        return None
    name = _text(row.get('title') or row.get('name'), 300)
    if not name:
        return None
    artists, artist_ids = _artists(row)
    album_name, album_id = _album_info(row, fallback_album, fallback_album_id)
    artwork = _image(row.get('thumbnails') or row.get('thumbnail')) or fallback_artwork
    item = {
        'id': vid,
        'provider': 'ytmusic',
        'kind': kind,
        'name': name,
        'artists': artists,
        'album': album_name,
        'artwork': artwork,
        'durationMs': _duration_ms(row),
        'videoId': vid,
        'originalUrl': f'https://music.youtube.com/watch?v={vid}',
    }
    if album_id:
        item['albumId'] = album_id
    if artist_ids:
        item['artistIds'] = artist_ids
    if 'isExplicit' in row:
        item['isExplicit'] = bool(row.get('isExplicit'))
    return item


def _album_item(row):
    if not isinstance(row, dict):
        return None
    bid = row.get('browseId') or row.get('id')
    if not isinstance(bid, str) or not BROWSE_ID.fullmatch(bid):
        return None
    name = _text(row.get('title') or row.get('name'), 300)
    if not name:
        return None
    artists, artist_ids = _artists(row)
    item = {
        'id': bid,
        'provider': 'ytmusic',
        'kind': 'album',
        'name': name,
        'artists': artists,
        'album': '',
        'artwork': _image(row.get('thumbnails')),
        'durationMs': 0,
        'videoId': '',
        'originalUrl': f'https://music.youtube.com/browse/{bid}',
    }
    if artist_ids:
        item['artistIds'] = artist_ids
    if row.get('year'):
        item['year'] = _text(row.get('year'), 20)
    return item


def _artist_item(row):
    if not isinstance(row, dict):
        return None
    bid = row.get('browseId') or row.get('channelId') or row.get('id')
    if not isinstance(bid, str) or not BROWSE_ID.fullmatch(bid):
        return None
    name = _text(row.get('artist') or row.get('name') or row.get('title'), 300)
    if not name:
        return None
    return {
        'id': bid,
        'provider': 'ytmusic',
        'kind': 'artist',
        'name': name,
        'artists': '',
        'album': '',
        'artwork': _image(row.get('thumbnails')),
        'durationMs': 0,
        'videoId': '',
        'originalUrl': f'https://music.youtube.com/channel/{bid}',
    }


def _playlist_item(row):
    if not isinstance(row, dict):
        return None
    pid = row.get('browseId') or row.get('id') or row.get('playlistId')
    if not isinstance(pid, str) or not BROWSE_ID.fullmatch(pid):
        return None
    name = _text(row.get('title') or row.get('name'), 300)
    if not name:
        return None
    artists, _ = _artists(row)
    item = {
        'id': pid,
        'provider': 'ytmusic',
        'kind': 'playlist',
        'name': name,
        'artists': artists,
        'album': '',
        'artwork': _image(row.get('thumbnails')),
        'durationMs': 0,
        'videoId': '',
        'originalUrl': f'https://music.youtube.com/playlist?list={pid.removeprefix("VL")}',
    }
    count = row.get('trackCount') if type(row.get('trackCount')) is int else row.get('itemCount')
    if type(count) is int and count >= 0:
        item['trackCount'] = count
    return item


def _extract_video_id(query):
    try:
        parsed = urlsplit(query)
    except ValueError:
        return ''
    host = (parsed.hostname or '').lower()
    if parsed.scheme not in ('http', 'https'):
        return ''
    if host in ('music.youtube.com', 'www.youtube.com', 'youtube.com', 'm.youtube.com'):
        if parsed.path.rstrip('/') == '/watch':
            vid = (parse_qs(parsed.query).get('v') or [''])[0]
            return vid if VIDEO_ID.fullmatch(vid) else ''
        matched = re.fullmatch(r'/(?:shorts|embed)/([A-Za-z0-9_-]{11})', parsed.path)
        return matched[1] if matched else ''
    if host == 'youtu.be':
        vid = parsed.path.lstrip('/').split('/', 1)[0]
        return vid if VIDEO_ID.fullmatch(vid) else ''
    return ''


def _video_id(value):
    if not isinstance(value, str) or not VIDEO_ID.fullmatch(value):
        raise Error(400, 'invalid_input', '需要 11 位 YouTube 视频 ID')
    return value


def _browse_id(value):
    if not isinstance(value, str) or not BROWSE_ID.fullmatch(value):
        raise Error(400, 'invalid_input', '需要有效的 YouTube Music 资源 ID')
    return value


def search(data):
    """Search YouTube Music songs, videos, albums, artists or playlists."""
    query = data.get('query')
    kind = data.get('kind', 'song')
    if (not isinstance(query, str) or not 1 <= len(query.strip()) <= 200
            or any(ord(c) < 32 for c in query) or kind not in SEARCH_TYPES):
        raise Error(400, 'invalid_input', '需要有效的搜索词和资源类型')
    query = query.strip()
    offset = _integer(data, 'offset', 0, 1000, 0)
    limit = _integer(data, 'limit', 1, 50, 20)
    if kind in ('song', 'video'):
        direct_id = _extract_video_id(query)
        if direct_id:
            item = detail(direct_id, 'video' if kind == 'video' else 'song')['resource']
            return {'items': [item] if offset == 0 else [], 'nextOffset': None}
    normalizer = {
        'song': lambda row: _song_item(row, 'song'),
        'video': lambda row: _song_item(row, 'video'),
        'album': _album_item,
        'artist': _artist_item,
        'playlist': _playlist_item,
    }[kind]

    def load():
        upstream = _call('/v1/search', {'q': query, 'filter': SEARCH_FILTER[kind], 'limit': 100})
        rows = []
        for entry in upstream.get('items') or []:
            item = normalizer(entry)
            if item:
                rows.append(item)
        return rows

    items = _cached(f'search:{kind}:{query}', load, 300)
    page = items[offset:offset + limit]
    return {'items': page, 'nextOffset': offset + len(page) if offset + len(page) < len(items) else None}


def detail(ident, kind='song'):
    """Fetch normalized metadata for one YouTube Music track or video."""
    vid = _video_id(ident)

    def load():
        return _call('/v1/song', {'videoId': vid})

    upstream = _cached(f'song:{vid}', load, 900)
    details = upstream.get('details')
    if not isinstance(details, dict) or not _text(details.get('title')):
        raise Error(404, 'not_found', '未找到对应的 YouTube Music 曲目')
    item = _song_item(details, kind)
    if not item:
        raise Error(404, 'not_found', '未找到对应的 YouTube Music 曲目')
    return {'resource': item, 'playabilityStatus': _text(upstream.get('playabilityStatus'), 64)}


def album(ident, offset=0, limit=50):
    """Fetch album metadata and tracks."""
    bid = _browse_id(ident)

    def load():
        upstream = _call('/v1/album', {'browseId': bid})
        resource = _album_item({**upstream, 'browseId': bid})
        if not resource:
            raise Error(404, 'not_found', '未找到对应的 YouTube Music 专辑')
        if upstream.get('description'):
            resource['description'] = _text(upstream.get('description'), 2000)
        if type(upstream.get('trackCount')) is int:
            resource['trackCount'] = upstream['trackCount']
        tracks = []
        for row in upstream.get('tracks') or []:
            item = _song_item(row, 'song', resource['name'], bid, resource['artwork'])
            if item:
                tracks.append(item)
        return resource, tracks

    resource, tracks = _cached(f'album:{bid}', load, 900)
    page = tracks[offset:offset + limit]
    return {'resource': resource, 'tracks': page, 'albums': [],
            'nextOffset': offset + len(page) if offset + len(page) < len(tracks) else None}


def artist(ident, offset=0, limit=50):
    """Fetch artist metadata, top tracks and albums."""
    bid = _browse_id(ident)

    def load():
        upstream = _call('/v1/artist', {'browseId': bid})
        resource = _artist_item({**upstream, 'browseId': bid})
        if not resource:
            raise Error(404, 'not_found', '未找到对应的 YouTube Music 歌手')
        if upstream.get('description'):
            resource['description'] = _text(upstream.get('description'), 2000)
        if upstream.get('subscribers'):
            resource['subscribers'] = _text(upstream.get('subscribers'), 64)
        tracks = []
        for row in ((upstream.get('songs') or {}).get('results') or []):
            item = _song_item(row, 'song')
            if item:
                tracks.append(item)
        albums, seen = [], set()
        for bucket in ('albums', 'singles'):
            for row in ((upstream.get(bucket) or {}).get('results') or []):
                item = _album_item(row)
                if item and item['id'] not in seen:
                    seen.add(item['id'])
                    if not item['artists']:
                        item['artists'] = resource['name']
                    albums.append(item)
        return resource, tracks, albums

    resource, tracks, albums = _cached(f'artist:{bid}', load, 900)
    page = tracks[offset:offset + limit]
    return {'resource': resource, 'tracks': page, 'albums': albums,
            'nextOffset': offset + len(page) if offset + len(page) < len(tracks) else None}


def playlist(ident, offset=0, limit=50):
    """Fetch public YouTube Music playlist metadata and tracks."""
    pid = _browse_id(ident)

    def load():
        upstream = _call('/v1/playlist', {'playlistId': pid, 'limit': 100})
        resource = _playlist_item({**upstream, 'browseId': pid})
        if not resource:
            raise Error(404, 'not_found', '未找到对应的 YouTube Music 歌单')
        if upstream.get('description'):
            resource['description'] = _text(upstream.get('description'), 2000)
        tracks = []
        for row in upstream.get('tracks') or []:
            item = _song_item(row, 'song')
            if item:
                tracks.append(item)
        return resource, tracks

    resource, tracks = _cached(f'playlist:{pid}', load, 600)
    page = tracks[offset:offset + limit]
    return {'resource': resource, 'tracks': page, 'albums': [],
            'nextOffset': offset + len(page) if offset + len(page) < len(tracks) else None}


def suggest(data):
    """Fetch search suggestions for a query string."""
    query = data.get('query')
    if not isinstance(query, str) or not 1 <= len(query.strip()) <= 100 or any(ord(c) < 32 for c in query):
        raise Error(400, 'invalid_input', '需要 1–100 字符的搜索词')
    query = query.strip()

    def load():
        upstream = _call('/v1/suggest', {'q': query})
        return [item.strip()[:200] for item in (upstream.get('items') or [])
                if isinstance(item, str) and item.strip()][:20]

    return {'items': _cached(f'suggest:{query}', load, 300)}


def lyrics(ident):
    """Fetch and normalize YouTube Music lyrics (timed first, plain fallback)."""
    vid = _video_id(ident)

    def load():
        return _call('/v1/lyrics', {'videoId': vid})

    upstream = _cached(f'lyrics:{vid}', load, 1800)
    raw = upstream.get('lyrics')
    if not isinstance(raw, dict):
        return {'id': vid, 'isYrc': False, 'wordLevel': False, 'source': 'none', 'hasTimestamps': False, 'lines': []}
    attribution = _text(raw.get('source'), 200)
    body = raw.get('lyrics')
    lines = []
    if raw.get('hasTimestamps') is True and isinstance(body, list):
        last_t = -1
        for entry in body:
            if not isinstance(entry, dict):
                continue
            txt = _text(entry.get('text'), 500)
            if not txt:
                continue
            raw_t = entry.get('startTime') if entry.get('startTime') is not None else entry.get('start_time')
            t = max(0, int(raw_t)) if type(raw_t) is int else 0
            if t <= last_t:
                t = last_t + 1
            last_t = t
            lines.append({'t': t, 'txt': txt, 'trans': '', 'roma': ''})
        if lines:
            return {'id': vid, 'isYrc': False, 'wordLevel': False, 'source': 'ytmusic:timed',
                    'hasTimestamps': True, 'lines': lines, 'attribution': attribution}
    if isinstance(body, str) and body.strip():
        for raw_line in body.splitlines():
            txt = raw_line.strip()
            if txt:
                lines.append({'t': 0, 'txt': txt[:500], 'trans': '', 'roma': ''})
        if lines:
            return {'id': vid, 'isYrc': False, 'wordLevel': False, 'source': 'ytmusic:plain',
                    'hasTimestamps': False, 'lines': lines, 'attribution': attribution}
    return {'id': vid, 'isYrc': False, 'wordLevel': False, 'source': 'none', 'hasTimestamps': False, 'lines': []}


def _origin(origin):
    address = urlsplit(origin)
    if address.scheme != 'https' or not address.hostname or any((address.username, address.password, address.path, address.query, address.fragment)):
        raise Error(503, 'https_required', 'YouTube Music 播放需要 HTTPS 服务地址')
    return origin + '/cm/ytmusic/media/'


def _upstream_media(url):
    if not isinstance(url, str) or len(url) > 8192 or any(ord(c) < 33 for c in url):
        return False
    try:
        parsed = urlsplit(url)
        host = (parsed.hostname or '').lower()
        return (parsed.scheme == 'https' and host.endswith('.googlevideo.com')
                and not (parsed.username or parsed.password or parsed.port or parsed.fragment))
    except ValueError:
        return False


def _address_ok(url):
    if not _upstream_media(url):
        return False
    try:
        entries = socket.getaddrinfo(urlsplit(url).hostname, 443, type=socket.SOCK_STREAM)
        return bool(entries) and all(ipaddress.ip_address(entry[4][0]).is_global for entry in entries)
    except (OSError, ValueError):
        return False


def _publish(token, ticket):
    now = time.monotonic()
    with _ticket_lock:
        for key in [key for key, row in _tickets.items() if row.expires <= now]:
            del _tickets[key]
        if len(_tickets) >= MAX_TICKETS:
            raise Error(503, 'ytmusic_busy', 'YouTube Music 播放暂时繁忙')
        _tickets[token] = ticket


def _mime_and_format(ext, codec):
    ext = str(ext or '').lower()
    codec = str(codec or '').lower()
    if ext == 'm4a' or codec.startswith('mp4a'):
        return 'm4a', 'audio/mp4'
    if ext == 'ogg':
        return 'ogg', 'audio/ogg'
    return 'webm', 'audio/webm'


def qualities(ident):
    _video_id(ident)
    return {'levels': list(QUALITIES), 'formats': list(FORMATS)}


def resolve(data, uid, origin):
    """Resolve an upstream audio URL and issue an expiring CurrentMusic media ticket."""
    ident = _video_id(data.get('id'))
    quality = data.get('quality', 'auto')
    if quality not in ('auto', *QUALITIES):
        raise Error(400, 'invalid_input', '不支持该音质档位')
    fmt = data.get('format', 'auto')
    if fmt not in FORMATS:
        raise Error(400, 'invalid_input', '不支持该音频封装格式')
    prefix = _origin(origin)
    upstream = _call('/v1/stream', {
        'videoId': ident,
        'quality': quality,
        'format': fmt,
        'requireLogin': '1' if require_login() else '0',
    })
    url = upstream.get('url', '')
    if not _address_ok(url):
        raise Error(502, 'ytmusic_upstream_error', 'YouTube Music 上游媒体地址无效')
    expires_at = upstream.get('expiresAt')
    ttl = min(MAX_TICKET_TTL, expires_at - int(time.time()) - 10) if type(expires_at) is int else 300
    if ttl <= 10:
        raise Error(502, 'ytmusic_upstream_error', '上游媒体地址即将到期，请重试')
    fmt_name, mime = _mime_and_format(upstream.get('extension'), upstream.get('codec'))
    token = secrets.token_urlsafe(24)
    _publish(token, Ticket(uid, time.monotonic() + ttl, mime, url=url))
    return {
        'url': prefix + token,
        'provider': 'ytmusic',
        'id': ident,
        'quality': 'standard' if quality == 'standard' else 'high',
        'format': fmt_name,
        'codec': _text(upstream.get('codec'), 64),
        'bitrate': int(round(float(upstream.get('bitrateKbps') or 0) * 1000)),
        'durationMs': int(round(float(upstream.get('durationSec') or 0) * 1000)),
        'expiresIn': ttl,
        'usedLoginCookies': bool(upstream.get('usedLoginCookies')),
    }


def _normalize_match_title(text):
    value = unicodedata.normalize('NFKC', str(text or '')).lower()
    value = BRACKET_SEGMENT.sub(' ', value)
    parts = []
    for ch in value:
        parts.append(ch if ch.isalnum() else ' ')
    return ' '.join(''.join(parts).split())


def _compact_match_text(text):
    value = unicodedata.normalize('NFKC', str(text or '')).lower()
    return ''.join(ch for ch in value if ch.isalnum())


def _match_pollution_tags(text):
    value = unicodedata.normalize('NFKC', str(text or ''))
    tags = {re.sub(r'\s+', ' ', hit.lower()) for hit in ASCII_POLLUTION.findall(value)}
    tags.update(CJK_POLLUTION.findall(value))
    return tags


def _text_overlap_score(left, right):
    a = _compact_match_text(left)
    b = _compact_match_text(right)
    if not a or not b:
        return 0.0
    if a == b:
        return 1.0
    if a in b or b in a:
        return 0.85
    chars_a, chars_b = set(a), set(b)
    return len(chars_a & chars_b) / max(len(chars_a), len(chars_b))


def _primary_artist_name(artists):
    return ARTIST_SPLIT.split(str(artists or ''), 1)[0].strip()


def _build_match_query(title, artist=''):
    clean_title = _normalize_match_title(title) or str(title or '').strip()
    primary_artist = _primary_artist_name(artist)
    return ' '.join(part for part in (clean_title, primary_artist) if part)[:120].strip()


def _pick_match(items, title, artist='', duration_ms=0):
    if not isinstance(items, list) or not items or not str(title or '').strip():
        return None
    orig_tags = _match_pollution_tags(title)
    orig_title = _normalize_match_title(title) or str(title).strip()
    orig_artist = _primary_artist_name(artist)
    expected_ms = duration_ms if type(duration_ms) is int and duration_ms > 0 else 0
    max_diff = max(5000, min(12000, expected_ms * 0.04)) if expected_ms > 0 else float('inf')

    best = None
    best_score = -1.0
    for rank, cand in enumerate(items[:10]):
        if not isinstance(cand, dict):
            continue
        ident = str(cand.get('id') or '')
        if not VIDEO_ID.fullmatch(ident):
            continue
        cand_name = str(cand.get('name') or '')
        cand_tags = _match_pollution_tags(cand_name)
        if any(tag not in orig_tags for tag in cand_tags):
            continue
        cand_ms = cand.get('durationMs') if type(cand.get('durationMs')) is int and cand.get('durationMs') > 0 else 0
        diff = abs(cand_ms - expected_ms) if (expected_ms > 0 and cand_ms > 0) else 0
        if expected_ms > 0 and cand_ms > 0 and diff > max_diff:
            continue

        title_overlap = _text_overlap_score(orig_title, _normalize_match_title(cand_name) or cand_name)
        artist_overlap = _text_overlap_score(orig_artist, cand.get('artists') or '') if orig_artist else 0.0
        strict_top = rank < 2 and expected_ms > 0 and cand_ms > 0 and diff <= 5000
        if title_overlap < 0.2 and not strict_top:
            continue

        score = title_overlap * 55.0 + artist_overlap * 25.0 + max(0, 3 - rank) * 4.0
        if expected_ms > 0 and cand_ms > 0:
            score += max(0.0, 1.0 - diff / max_diff) * 20.0
        if score > best_score:
            best_score = score
            best = cand
    return best


def resolve_match(title, artist='', duration_ms=0, quality='auto', fmt='auto', *, uid=0, origin=''):
    """Search YouTube Music by track metadata and resolve the best matching stream."""
    if not isinstance(title, str) or not 1 <= len(title.strip()) <= 200 or any(ord(c) < 32 for c in title):
        raise Error(400, 'invalid_input', '需要有效的歌曲标题')
    if artist is not None and (not isinstance(artist, str) or len(artist) > 200 or any(ord(c) < 32 for c in artist)):
        raise Error(400, 'invalid_input', '歌手参数格式错误')
    if type(duration_ms) is not int or duration_ms < 0 or duration_ms > 24 * 60 * 60 * 1000:
        raise Error(400, 'invalid_input', 'durationMs 超出允许范围')
    if quality not in ('auto', *QUALITIES):
        raise Error(400, 'invalid_input', '不支持该音质档位')
    if fmt not in FORMATS:
        raise Error(400, 'invalid_input', '不支持该音频封装格式')
    query = _build_match_query(title, artist or '')
    if not query:
        raise Error(400, 'invalid_input', '需要有效的歌曲标题')
    found = search({'query': query, 'kind': 'song', 'limit': 10})
    candidate = _pick_match(found.get('items') or [], title, artist or '', duration_ms)
    if not candidate:
        raise Error(502, 'playback_match_failed', 'YouTube Music 未匹配到可播放曲目')
    resolved = resolve({'id': candidate['id'], 'quality': quality, 'format': fmt}, uid, origin)
    return {
        **resolved,
        'sourceTitle': candidate.get('name') or '',
        'expectedDurationMs': duration_ms,
    }


def operation(name, data, uid, origin):
    """Dispatch a YouTube Music operation after capability and permission checks."""
    if name not in OPERATIONS or not base() or (name.startswith('playback.') and not playback_enabled()):
        raise Error(404, 'unsupported_operation', '该服务未开放此 YouTube Music 能力')
    if not isinstance(data, dict):
        raise Error(400, 'invalid_input', '需要提交对象')
    if name == 'catalog.search':
        return search(data)
    if name == 'discover.suggest':
        return suggest(data)
    if name in ('catalog.track', 'catalog.video'):
        return detail(data.get('id'), 'video' if name == 'catalog.video' else 'song')
    if name == 'catalog.album':
        return album(data.get('id'), _integer(data, 'offset', 0, 1000, 0), _integer(data, 'limit', 1, 50, 30))
    if name == 'catalog.artist':
        return artist(data.get('id'), _integer(data, 'offset', 0, 1000, 0), _integer(data, 'limit', 1, 50, 30))
    if name == 'catalog.playlist':
        return playlist(data.get('id'), _integer(data, 'offset', 0, 1000, 0), _integer(data, 'limit', 1, 50, 30))
    if name == 'track.lyrics':
        return lyrics(data.get('id'))
    if name.startswith('playback.') and not authorized(uid):
        raise Error(403, 'account_access_restricted', '当前账号没有播放权限')
    if name == 'playback.qualities':
        return qualities(data.get('id'))
    if name == 'playback.resolve':
        return resolve(data, uid, origin)
    raise Error(404, 'unsupported_operation', '该服务未开放此 YouTube Music 能力')


def _open_media(url, byte_range='', head=False):
    headers = {'User-Agent': 'Mozilla/5.0', 'Accept-Encoding': 'identity'}
    if byte_range:
        headers['Range'] = byte_range
    for _ in range(3):
        if not _address_ok(url):
            break
        try:
            return _opener.open(Request(url, headers=headers, method='HEAD' if head else 'GET'), timeout=12)
        except HTTPError as error:
            if error.code == 416:
                return error
            with error:
                if error.code not in (301, 302, 303, 307, 308) or not error.headers.get('Location'):
                    break
                url = urljoin(url, error.headers['Location'])
    raise Error(502, 'ytmusic_upstream_error', 'YouTube Music 媒体暂不可用')


def _media_headers(response, byte_range, head, limit):
    status = response.status
    length = response.headers.get('Content-Length', '')
    span = response.headers.get('Content-Range', '')
    if status == 200 and not byte_range and re.fullmatch(r'[0-9]{1,12}', length):
        if 0 < int(length) <= limit:
            return 200, int(length), ''
    match = CONTENT_RANGE.fullmatch(span)
    if match and (total := int(match[3])) <= limit:
        if status == 416 and byte_range and match[1] is None:
            return 416, 0, span
        if status == 206 and match[1] is not None:
            start, end = int(match[1]), int(match[2])
            span_length = end - start + 1
            if 0 <= start <= end < total and (not length or length == str(span_length)):
                if byte_range:
                    return 206, span_length, span
                if start == 0 and end == (0 if head else total - 1):
                    return 200, total, ''
    raise Error(502, 'ytmusic_upstream_error', 'YouTube Music 未返回完整媒体')


def _media_response(handler, status, mime, length, content_range=''):
    handler.send_response(status)
    handler.send_header('Content-Type', mime)
    handler.send_header('Content-Length', str(length))
    handler.send_header('Accept-Ranges', 'bytes')
    if content_range:
        handler.send_header('Content-Range', content_range)
    handler.send_header('Access-Control-Allow-Origin', '*')
    handler.send_header('Access-Control-Expose-Headers', 'Accept-Ranges, Content-Length, Content-Range')
    handler.send_header('Referrer-Policy', 'no-referrer')
    handler.send_header('Cache-Control', 'no-store')
    handler.end_headers()


def stream(handler, token):
    """Proxy bounded audio bytes for an active ticket with GET, HEAD and single Range."""
    with _ticket_lock:
        ticket = _tickets.get(token)
    if not ticket or ticket.expires <= time.monotonic():
        raise Error(410, 'ytmusic_media_expired', '播放地址已过期，请重新取址')
    if not playback_enabled() or not authorized(ticket.uid):
        raise Error(403, 'account_access_restricted', '当前账号没有播放权限')
    head = getattr(handler, 'head_only', False) or getattr(handler, 'command', '') == 'HEAD'
    byte_range = handler.headers.get('Range', '')
    if byte_range and not BYTES.fullmatch(byte_range):
        raise Error(416, 'invalid_range', '仅支持单段字节范围')
    if not _media_slots.acquire(blocking=False):
        raise Error(503, 'ytmusic_busy', 'YouTube Music 播放暂时繁忙')
    try:
        try:
            response = _open_media(ticket.url, byte_range, head)
        except OSError:
            raise Error(502, 'ytmusic_upstream_error', 'YouTube Music 媒体暂不可用') from None
        try:
            status, remaining, content_range = _media_headers(response, byte_range, head, ticket.max_size)
        except Error:
            response.close()
            raise
        with response:
            _media_response(handler, status, ticket.mime, remaining, content_range)
            if head:
                return
            try:
                while remaining:
                    chunk = response.read(min(65536, remaining))
                    if not chunk:
                        handler.close_connection = True
                        break
                    handler.wfile.write(chunk)
                    remaining -= len(chunk)
            except OSError:
                handler.close_connection = True
    except OSError:
        raise Error(502, 'ytmusic_upstream_error', 'YouTube Music 媒体暂不可用') from None
    finally:
        _media_slots.release()
