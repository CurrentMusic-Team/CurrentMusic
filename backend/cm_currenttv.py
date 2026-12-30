"""CurrentTV catalogue and bounded HLS relay through a local LibreTV instance."""
from collections import OrderedDict
from dataclasses import dataclass, field
import hashlib
from http.client import HTTPException
import ipaddress
import json
import os
import re
import secrets
import threading
import time
from urllib.error import HTTPError
from urllib.parse import parse_qs, urlencode, urljoin, urlsplit
from urllib.request import HTTPRedirectHandler, ProxyHandler, Request, build_opener

import cm_db
import cm_kugou
import cm_usage


OPERATIONS = ('catalog.sources', 'catalog.search', 'catalog.video', 'playback.video', 'playback.resolve')
VIDEO_ID = re.compile(r'(s[0-9a-f]{16}):([A-Za-z0-9_-]{1,80})')
RANGE = re.compile(r'bytes=(?:[0-9]{1,12}-[0-9]{0,12}|-[0-9]{1,12})')
MAX_JSON = 8 * 1024 * 1024
MAX_PLAYLIST = 1024 * 1024
TICKET_TTL = 7200
MAX_TICKETS = 128
MAX_TARGETS = 4096
MAX_ALL_TARGETS = 16384
MAX_TARGET_BYTES = 8 * 1024 * 1024
MAX_CACHE_BYTES = 16 * 1024 * 1024


class Error(Exception):
    def __init__(self, status, code, message):
        super().__init__(message)
        self.status, self.code = status, code


class _NoRedirect(HTTPRedirectHandler):
    def redirect_request(self, *_args):
        return None


_opener = build_opener(ProxyHandler({}), _NoRedirect())
_upstreams = threading.BoundedSemaphore(4)
_media_streams = threading.BoundedSemaphore(24)
_lock = threading.RLock()
_cache = OrderedDict()
_tickets = {}


def base():
    address = os.environ.get('CM_CURRENTTV_BASE', '').rstrip('/')
    if re.fullmatch(r'http://127\.0\.0\.1:[1-9][0-9]{0,4}', address) and int(address.rsplit(':', 1)[1]) < 65536:
        return address
    return ''


def playback_enabled():
    return bool(base() and os.environ.get('CM_CURRENTTV_PLAYBACK') == '1')


def capabilities():
    return {'id': 'currenttv', 'name': 'CurrentTV', 'version': 1, 'resourceKinds': ['video'],
            'catalog': bool(base()), 'playback': playback_enabled(),
            'operations': [name for name in OPERATIONS if not name.startswith('playback.') or playback_enabled()] if base() else []}


def _call(path, params=None, payload=None):
    if not base():
        raise Error(503, 'currenttv_unavailable', 'CurrentTV 服务暂未启用')
    if not _upstreams.acquire(blocking=False):
        raise Error(503, 'currenttv_busy', 'CurrentTV 请求繁忙，请稍后重试')
    try:
        url = base() + path + ('?' + urlencode(params) if params else '')
        data = json.dumps(payload, ensure_ascii=False).encode() if payload is not None else None
        request = Request(url, data=data, headers={'Accept': 'application/json', 'Content-Type': 'application/json'})
        try:
            with _opener.open(request, timeout=25) as response:
                raw = response.read(MAX_JSON + 1)
                if response.status != 200 or len(raw) > MAX_JSON:
                    raise ValueError('invalid response')
                result = json.loads(raw)
                if not isinstance(result, dict):
                    raise ValueError('invalid response')
                return result
        except HTTPError as exc:
            status = exc.code
            exc.close()
            if status == 404:
                raise Error(404, 'not_found', '未找到对应的影视资源') from None
            if status in (401, 403, 503):
                raise Error(503, 'currenttv_unavailable', 'LibreTV 服务未就绪或需要配置访问验证') from None
        except (OSError, ValueError, HTTPException):
            pass
        raise Error(502, 'currenttv_upstream_error', 'LibreTV 上游暂不可用')
    finally:
        _upstreams.release()


def _cached(key, load, ttl=60):
    key = base(), key
    with _lock:
        value = _cache.get(key)
        if value and value[0] > time.monotonic():
            _cache.move_to_end(key)
            return value[1]
    value = load()
    size = len(json.dumps(value, ensure_ascii=False).encode())
    if size > MAX_CACHE_BYTES:
        return value
    with _lock:
        _cache[key] = time.monotonic() + ttl, value, size
        _cache.move_to_end(key)
        while len(_cache) > 32 or sum(row[2] for row in _cache.values()) > MAX_CACHE_BYTES:
            _cache.popitem(last=False)
    return value


def _text(value, limit=300):
    return str(value or '').replace('\x00', '')[:limit]


def _url(value):
    if not isinstance(value, str) or len(value) > 8192 or any(ord(c) < 33 for c in value) or '\\' in value:
        return ''
    try:
        url = urlsplit(value)
        if url.scheme not in ('http', 'https') or not url.hostname or url.username or url.password or url.fragment:
            return ''
        if url.port not in (None, 80, 443):
            return ''
        if url.hostname.lower() == 'localhost' or url.hostname.lower().endswith(('.localhost', '.local')):
            return ''
        try:
            if not ipaddress.ip_address(url.hostname).is_global:
                return ''
        except ValueError:
            pass
        return value
    except ValueError:
        return ''


def _sources():
    def load():
        status = _call('/api/status')
        if status.get('verified') is not True:
            raise Error(503, 'currenttv_unavailable', 'LibreTV 需要配置本机访问权限')
        result = {}
        rows = status.get('defaultSources')
        if not isinstance(rows, list):
            raise Error(502, 'currenttv_upstream_error', 'LibreTV 片源目录格式错误')
        for row in rows[:50]:
            if not isinstance(row, dict) or row.get('isAdult') or not _url(row.get('url')):
                continue
            ident = 's' + hashlib.sha256(row['url'].rstrip('/').encode()).hexdigest()[:16]
            result.setdefault(ident, row)
        return result
    return _cached('sources', load)


def sources():
    return {'items': [{'id': ident, 'name': _text(row.get('name')), 'kind': 'source', 'provider': 'currenttv'}
                      for ident, row in _sources().items()], 'nextOffset': None}


def _integer(data, name, lo, hi, default):
    value = data.get(name, default)
    if type(value) is not int or not lo <= value <= hi:
        raise Error(400, 'invalid_input', f'{name} 超出允许范围')
    return value


def _reference(value):
    match = VIDEO_ID.fullmatch(value) if isinstance(value, str) else None
    if not match:
        raise Error(400, 'invalid_input', '需要片源与影视资源的组合 ID')
    source = _sources().get(match[1])
    if not source:
        raise Error(404, 'source_unavailable', '此片源已不在本站配置中')
    return match[1], match[2], source


def _resource(source_id, ident, info):
    return {'id': source_id + ':' + ident, 'provider': 'currenttv', 'kind': 'video',
            'name': _text(info.get('name') or info.get('title')), 'artwork': _url(info.get('pic') or info.get('cover')),
            'sourceId': source_id, 'sourceName': _text(info.get('sourceName')),
            'category': _text(info.get('typeName'), 100), 'year': _text(info.get('year'), 20),
            'area': _text(info.get('area'), 100), 'remarks': _text(info.get('remarks'))}


def search(data):
    query = data.get('query')
    if (not isinstance(query, str) or not 1 <= len(query.strip()) <= 100
            or any(ord(c) < 32 for c in query) or data.get('kind', 'video') != 'video'):
        raise Error(400, 'invalid_input', '需要影视关键词，kind 仅支持 video')
    offset = _integer(data, 'offset', 0, 1000, 0)
    limit = _integer(data, 'limit', 1, 50, 20)
    configured = _sources()
    if not configured:
        raise Error(503, 'currenttv_unavailable', 'CurrentTV 尚未配置可用片源')
    selected = data.get('sources', list(configured))
    if (not isinstance(selected, list) or not 1 <= len(selected) <= 50
            or any(not isinstance(key, str) or key not in configured for key in selected)):
        raise Error(400, 'invalid_input', 'sources 需要本站片源 ID 数组')
    selected = sorted(set(selected))
    key = 'search:' + hashlib.sha256(json.dumps([query.strip(), selected], ensure_ascii=False).encode()).hexdigest()

    def load():
        upstream = _call('/api/search', payload={'wd': query.strip(), 'sources': [configured[key] for key in selected],
                                               'filterAdult': True})
        by_key = {configured[key]['key']: key for key in selected}
        items, seen = [], set()
        rows = upstream.get('list')
        if not isinstance(rows, list):
            raise Error(502, 'currenttv_upstream_error', 'LibreTV 搜索结果格式错误')
        for row in rows[:2000]:
            if not isinstance(row, dict) or row.get('isAdult') or row.get('sourceKey') not in by_key:
                continue
            source_id = by_key[row['sourceKey']]
            ident = str(row.get('vodId') or '')
            if not re.fullmatch(r'[A-Za-z0-9_-]{1,80}', ident) or (source_id, ident) in seen:
                continue
            seen.add((source_id, ident))
            items.append(_resource(source_id, ident, row))
        failures = [{'sourceId': by_key[row['sourceKey']], 'code': 'source_timeout' if row.get('timedOut') else 'source_error'}
                    for row in (upstream.get('failures') or []) if isinstance(row, dict) and row.get('sourceKey') in by_key]
        if not items and {row['sourceId'] for row in failures} == set(selected):
            raise Error(502, 'currenttv_upstream_error', '当前选中的影视片源均不可用，请稍后重试')
        return items, failures

    items, failures = _cached(key, load)
    return {'items': items[offset:offset + limit], 'nextOffset': offset + limit if offset + limit < len(items) else None,
            'total': len(items), 'failures': failures, 'partial': bool(failures)}


def _detail(ident):
    source_id, video_id, source = _reference(ident)

    def load():
        upstream = _call('/api/detail', {'id': video_id, 'source': json.dumps(source, ensure_ascii=False)})
        info, raw = upstream.get('videoInfo'), upstream.get('episodes')
        if not isinstance(info, dict) or not isinstance(raw, list) or len(raw) > 5000:
            raise Error(502, 'currenttv_upstream_error', 'LibreTV 详情格式错误')
        urls = [_url(value) for value in raw]
        if not urls or not any(urls):
            raise Error(404, 'playback_unavailable', '该资源暂无可用分集')
        resource = _resource(source_id, video_id, {**info, 'sourceName': source.get('name')})
        resource.update(description=_text(info.get('desc'), 10000), director=_text(info.get('director'), 1000),
                        actors=_text(info.get('actor'), 2000))
        return resource, urls
    return _cached('detail:' + ident, load)


def detail(ident):
    resource, urls = _detail(ident)
    return {'resource': resource, 'episodes': [{'id': str(index), 'index': index, 'name': f'第 {index} 集',
                                              'available': bool(url)} for index, url in enumerate(urls, 1)]}


@dataclass
class Ticket:
    uid: int
    expires: float
    targets: list = field(default_factory=list)
    indices: dict = field(default_factory=dict)
    target_bytes: int = 0

    def __post_init__(self):
        self.target_bytes = sum(len(value.encode()) for value in self.targets)


def _expire():
    for key in [key for key, value in _tickets.items() if value.expires <= time.monotonic()]:
        del _tickets[key]


def resolve(data, uid, origin):
    if not playback_enabled():
        raise Error(404, 'unsupported_operation', 'CurrentTV 播放尚未启用')
    account = cm_db.get_user(uid) if uid else None
    if not account:
        raise Error(401, 'authorization_required', '请先登录后播放')
    if not cm_kugou.authorized_user(account):
        raise Error(403, 'playback_denied', '当前账号的播放权限已被限制')
    address = urlsplit(origin)
    if (address.scheme != 'https' or not address.hostname or address.username or address.password
            or address.path or address.query or address.fragment):
        raise Error(503, 'https_required', 'CurrentTV 播放需要 HTTPS 服务地址')
    ident = data.get('id')
    resource, urls = _detail(ident)
    episode = _integer(data, 'episode', 1, len(urls), 1)
    if not urls[episode - 1]:
        raise Error(404, 'playback_unavailable', '该分集暂无可用播放地址')
    token = secrets.token_urlsafe(24)
    target = urls[episode - 1]
    with _lock:
        _expire()
        if (len(_tickets) >= MAX_TICKETS or sum(len(row.targets) for row in _tickets.values()) >= MAX_ALL_TARGETS
                or sum(row.target_bytes for row in _tickets.values()) + len(target.encode()) > MAX_TARGET_BYTES):
            raise Error(503, 'currenttv_busy', 'CurrentTV 播放繁忙，请稍后重试')
        _tickets[token] = Ticket(uid, time.monotonic() + TICKET_TTL, [target], {target: 0})
    return {'url': origin + '/cm/currenttv/media/' + token + '/0',
            'format': 'hls' if urlsplit(target).path.lower().endswith('.m3u8') else 'mp4',
            'resourceId': resource['id'], 'episode': episode, 'expiresIn': TICKET_TTL}


def operation(name, data, uid=0, origin=''):
    if name not in OPERATIONS or not base():
        raise Error(404, 'unsupported_operation', '该服务未开放此 CurrentTV 能力')
    if not isinstance(data, dict):
        raise Error(400, 'invalid_input', 'input 需要 JSON 对象')
    if any(key in data for key in ('url', 'source', 'sourceUrl', 'baseUrl', 'filterAdult')):
        raise Error(400, 'invalid_input', '仅允许本站片源和资源 ID')
    if name == 'catalog.sources':
        return sources()
    if name == 'catalog.search':
        return search(data)
    if name == 'catalog.video':
        return detail(data.get('id'))
    return resolve(data, uid, origin)


def _rewrite(text, ticket, token, parent_url):
    if not text.lstrip('\ufeff').startswith('#EXTM3U'):
        raise Error(502, 'currenttv_upstream_error', '上游未返回有效的 HLS 清单')

    def child(uri):
        parsed = urlsplit(uri)
        if (not parsed.netloc or parsed.netloc == urlsplit(base()).netloc) and parsed.path == '/api/proxy':
            values = parse_qs(parsed.query).get('url') or []
            if len(values) != 1:
                raise Error(502, 'currenttv_upstream_error', '上游 HLS 地址格式错误')
            target = _url(values[0])
        else:
            target = _url(urljoin(parent_url, uri))
        if not target:
            raise Error(502, 'currenttv_upstream_error', '上游 HLS 地址不可用')
        with _lock:
            if target not in ticket.indices:
                if (len(ticket.targets) >= MAX_TARGETS or sum(len(row.targets) for row in _tickets.values()) >= MAX_ALL_TARGETS
                        or sum(row.target_bytes for row in _tickets.values()) + len(target.encode()) > MAX_TARGET_BYTES):
                    raise Error(503, 'currenttv_busy', 'HLS 清单超过当前服务容量')
                ticket.indices[target] = len(ticket.targets)
                ticket.targets.append(target)
                ticket.target_bytes += len(target.encode())
            return f'/cm/currenttv/media/{token}/{ticket.indices[target]}'

    lines = []
    for line in text.splitlines():
        if line.startswith('#'):
            line = re.sub(r'\bURI="([^"\r\n]+)"', lambda match: 'URI="' + child(match[1]) + '"', line)
        elif line.strip():
            line = child(line.strip())
        lines.append(line)
    return ('\n'.join(lines) + '\n').encode()


def stream(handler, token, index):
    if not _media_streams.acquire(blocking=False):
        raise Error(503, 'currenttv_busy', 'CurrentTV 媒体连接繁忙，请稍后重试')
    try:
        return _stream(handler, token, index)
    finally:
        _media_streams.release()


def _stream(handler, token, index):
    with _lock:
        _expire()
        ticket = _tickets.get(token)
        if not ticket or not 0 <= index < len(ticket.targets):
            raise Error(410, 'media_expired', '播放地址已到期，请重新解析')
        target = ticket.targets[index]
    if not playback_enabled() or not cm_kugou.authorized_user(cm_db.get_user(ticket.uid)):
        raise Error(403, 'playback_denied', '播放权限已失效')
    headers = {'Accept': '*/*'}
    requested = handler.headers.get('Range')
    if requested:
        if not RANGE.fullmatch(requested):
            raise Error(416, 'invalid_range', '仅支持单段 Range')
        if not urlsplit(target).path.lower().endswith('.m3u8'):
            headers['Range'] = requested
    request = Request(base() + '/api/proxy?' + urlencode({'url': target}), headers=headers)
    try:
        response = _opener.open(request, timeout=25)
    except HTTPError as exc:
        status = exc.code
        exc.close()
        raise Error(416 if status == 416 else 502, 'media_unavailable', 'LibreTV 媒体上游暂不可用') from None
    except (OSError, HTTPException):
        raise Error(502, 'media_unavailable', 'LibreTV 媒体上游暂不可用') from None
    with response:
        if response.status not in (200, 206):
            raise Error(502, 'media_unavailable', 'LibreTV 媒体上游暂不可用')
        content_type = response.headers.get('Content-Type', '').split(';')[0].lower()
        playlist = 'mpegurl' in content_type or urlsplit(target).path.lower().endswith('.m3u8')
        payload = None
        if playlist:
            try:
                payload = response.read(MAX_PLAYLIST + 1)
                if len(payload) > MAX_PLAYLIST:
                    raise ValueError('large playlist')
                payload = _rewrite(payload.decode('utf-8-sig'), ticket, token, target)
            except (OSError, ValueError, UnicodeError, HTTPException):
                raise Error(502, 'currenttv_upstream_error', '上游 HLS 清单不可用') from None
        elif not content_type.startswith(('audio/', 'video/')):
            content_type = 'application/octet-stream'
        length = response.headers.get('Content-Length', '')
        length = length if re.fullmatch(r'[0-9]{1,12}', length) else ''
        content_range = response.headers.get('Content-Range', '')
        if response.status == 206 and not re.fullmatch(r'bytes [0-9]{1,12}-[0-9]{1,12}/(?:[0-9]{1,12}|\*)', content_range):
            raise Error(502, 'media_unavailable', '上游返回了无效的媒体范围')
        handler.send_response(200 if playlist else response.status)
        handler.send_header('Content-Type', 'application/vnd.apple.mpegurl' if playlist else content_type)
        handler.send_header('Cache-Control', 'no-store')
        handler.send_header('X-Content-Type-Options', 'nosniff')
        handler.send_header('Access-Control-Allow-Origin', '*')
        handler.send_header('Access-Control-Expose-Headers', 'Content-Length, Content-Range, Accept-Ranges')
        if payload is not None:
            handler.send_header('Content-Length', str(len(payload)))
        else:
            if length:
                handler.send_header('Content-Length', length)
            if response.status == 206:
                handler.send_header('Content-Range', content_range)
            if response.headers.get('Accept-Ranges') == 'bytes':
                handler.send_header('Accept-Ranges', 'bytes')
            if not length:
                handler.close_connection = True
                handler.send_header('Connection', 'close')
        handler.end_headers()
        if handler.command == 'HEAD':
            return
        try:
            if payload is not None:
                cm_usage.write_audio(handler, payload, platform="currenttv")
            else:
                while chunk := response.read(64 * 1024):
                    cm_usage.write_audio(handler, chunk, platform="currenttv")
        except (OSError, HTTPException):
            handler.close_connection = True
