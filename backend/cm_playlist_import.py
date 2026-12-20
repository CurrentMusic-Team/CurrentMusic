"""Read a complete upstream playlist before creating a CurrentMusic copy."""

import hashlib
from itertools import islice
import re
import time
from urllib.parse import parse_qs, urlsplit
from uuid import UUID

import cm_aggregate as aggregate
import cm_db
import cm_kugou_catalog
import cm_ncm
import cm_qq
import cm_qq_catalog
from cm_native_library import NativeLibrary


MAX_TRACKS = 1000
PAGE_SIZE = 100
LIST_LIMIT = 10000


def _incomplete():
    aggregate.fail(502, 'upstream_incomplete', '音乐平台未返回完整歌单，请稍后重试')


def _rows(value):
    if not isinstance(value, list) or any(not isinstance(row, dict) for row in value):
        _incomplete()
    return value


def _count(value):
    if type(value) is int and value >= 0:
        return value
    if isinstance(value, str) and re.fullmatch(r'[0-9]{1,10}', value):
        return int(value)
    _incomplete()


def _bounded(count):
    if count > MAX_TRACKS:
        aggregate.fail(413, 'playlist_too_large', f'单次最多导入 {MAX_TRACKS} 首歌曲')
    return count


def _id(value):
    value = str(value)
    return value if re.fullmatch(r'[1-9][0-9]{0,18}', value) and int(value) < 2**63 else None


def _qq_id(value):
    ident = _id(value)
    return ident if ident and int(ident) <= 2**53 - 1 else None


def _text(value):
    return value.strip() if isinstance(value, str) else ''


def _artwork(value):
    try:
        path = urlsplit(_text(value))
        if path.scheme in ('http', 'https') and path.hostname and path.username is None:
            return path._replace(fragment='').geturl()[:500]
    except ValueError:
        pass
    return ''


def _playlist(name, description, artwork, count):
    return {'name': _text(name)[:60] or '未命名歌单', 'description': _text(description)[:300],
            'artwork': _artwork(artwork), 'trackCount': count}


def _source_id(value):
    if isinstance(value, str):
        provider, _, ident = value.partition(':')
        if provider in aggregate.PROVIDERS and _id(ident):
            return provider, ident
        if provider == 'qqmusic' and (_qq_id(ident) or (ident.startswith('dir:') and _qq_id(ident[4:]))):
            return provider, ident
    aggregate.fail(400, 'invalid_input', '无效的来源歌单 ID')


def _public_id(value):
    if isinstance(value, str) and 0 < len(value) <= 2048 and not any(ord(ch) < 32 for ch in value):
        try:
            link = urlsplit(value.strip())
            if link.scheme not in ('http', 'https') or link.username is not None or link.port is not None:
                raise ValueError
            host, path = link.hostname, link.path.rstrip('/')
            options = parse_qs(link.query, keep_blank_values=True)
            if host in ('music.163.com', 'y.music.163.com', 'm.music.163.com'):
                if path == '' and link.fragment.startswith('/playlist?'):
                    fragment = urlsplit(link.fragment)
                    path, options = fragment.path, parse_qs(fragment.query, keep_blank_values=True)
                if path in ('/playlist', '/m/playlist') and len(ids := options.get('id', [])) == 1 and _id(ids[0]):
                    return 'netease', ids[0]
            if host in ('y.qq.com', 'i2.y.qq.com'):
                match = re.fullmatch(r'/(?:n/ryqq/playlist/([0-9]+)|n/yqq/playlist/([0-9]+)\.html|a/playlist/([0-9]+))', path)
                if match and (ident := _qq_id(next(value for value in match.groups() if value))):
                    return 'qqmusic', ident
            if host == 'i.y.qq.com' and path == '/n2/m/share/details/taoge.html':
                ids = options.get('id', [])
                if len(ids) == 1 and _qq_id(ids[0]):
                    return 'qqmusic', ids[0]
            if host == 'activity.kugou.com' and re.fullmatch(r'/share/v-[a-z0-9]+/index\.html', path):
                ids = options.get('global_specialid', [])
                if len(ids) == 1 and len(ids[0]) <= 80 and cm_kugou_catalog._COLLECTION.fullmatch(ids[0]):
                    return 'kugou', ids[0]
        except ValueError:
            pass
    aggregate.fail(400, 'unsupported_playlist_url', '请粘贴受支持的公开歌单完整链接，短链接请先展开')


def _qq_session(headers, uid):
    sessions = headers.get_all('X-QQ-Session', []) if headers is not None else []
    if len(sessions) != 1 or not cm_qq.SESSION.fullmatch(sessions[0].strip()):
        aggregate.fail(403, 'binding_required', '请先扫码登录 QQ 音乐')
    session = sessions[0].strip()
    if not cm_db.qq_session_owned_by(cm_qq._digest(session), uid):
        aggregate.fail(403, 'binding_required', 'QQ 音乐会话与当前账号不匹配，请重新扫码')
    return session


def _qq_read(path, query, session=None):
    try:
        status, data, _ = cm_qq.call('GET', path, query, session=session)
    except cm_qq.Error as exc:
        aggregate.fail(exc.status, 'upstream_error', 'QQ 音乐暂不可用')
    if status in (401, 403) and session:
        aggregate.fail(403, 'binding_required', 'QQ 音乐会话已失效，请重新扫码')
    if status == 404:
        aggregate.fail(404, 'not_found', 'QQ 音乐歌单不存在或无法读取')
    if status != 200:
        aggregate.fail(502, 'upstream_error', 'QQ 音乐暂不可用')
    return data


def _qq_source_rows(session, deadline):
    offset, seen = 0, set()
    while offset <= LIST_LIMIT:
        _check_time(deadline)
        data = _qq_read('/user/playlist', {'favoriteOffset': offset} if offset else {}, session)
        if data.get('code') != 200:
            _incomplete()
        for row in _rows(data.get('playlist')):
            tid = _qq_id(row.get('tid') or row.get('dissid'))
            dirid = _qq_id(row.get('dirId') or row.get('dirid')) if 'dirName' in row else None
            if not tid and not dirid:
                continue
            ident = tid or 'dir:' + dirid
            if ident not in seen:
                seen.add(ident)
                yield ident, row, {key: value for key, value in (('tid', tid), ('dirid', dirid)) if value}
        if data.get('more') is False:
            return
        next_offset = data.get('nextFavoriteOffset')
        if type(next_offset) is not int or next_offset <= offset:
            _incomplete()
        offset = next_offset
    _incomplete()


def _qq_resource(ident, row):
    count = row.get('songNum', row.get('songnum'))
    return {'sourceId': 'qqmusic:' + ident, 'provider': 'qqmusic',
            **_playlist(row.get('dirName') or row.get('name'), row.get('desc') or row.get('description'),
                        row.get('picUrl') or row.get('logo') or row.get('albumPicUrl'),
                        _count(count) if count is not None else None)}


def sources(uid, provider, offset, limit, headers):
    if provider in aggregate.PROVIDERS:
        native = NativeLibrary(uid, provider)
        rows, next_offset, _ = native.playlists(offset, limit)
        return {'items': [{'sourceId': item['id'], 'provider': provider,
                           **_playlist(item['name'], item['description'], item['artwork'], item['trackCount'])}
                          for item in map(native.resource, rows)], 'nextOffset': next_offset}
    if provider == 'qqmusic':
        rows = _qq_source_rows(_qq_session(headers, uid), time.monotonic() + 45)
        items = [_qq_resource(ident, row) for ident, row, _ in islice(rows, offset, offset + limit + 1)]
        return aggregate.page(items, offset, limit)
    aggregate.fail(400, 'invalid_input', '需要有效的音乐平台')


def _check_time(deadline):
    if time.monotonic() >= deadline:
        aggregate.fail(504, 'upstream_timeout', '读取歌单超时，请重试')


def _paginated(fetch, page_size, deadline):
    tracks, offset, expected, current_revision = [], 0, None, None
    seen_pages = set()
    while True:
        _check_time(deadline)
        batch, total, more, revision = fetch(offset)
        _bounded(total)
        if expected is not None and (expected != total or revision != current_revision):
            aggregate.fail(409, 'revision_conflict', '来源歌单已更新，请重试')
        expected, current_revision = total, revision
        signature = tuple(track['id'] for track in batch)
        if (len(batch) > page_size or offset + len(batch) > total
                or (offset < total and not batch) or (offset and signature in seen_pages)):
            _incomplete()
        seen_pages.add(signature)
        tracks.extend(batch)
        offset += len(batch)
        if not more and offset == total:
            return tracks
        if not more or offset >= total:
            _incomplete()


def _netease_request(path, params):
    try:
        data = cm_ncm.call(path, params, with_cookie=False, retries=0, bypass_cache=True)
    except cm_ncm.NcmError as exc:
        if exc.status_code in (401, 403, 404):
            aggregate.fail(404, 'not_found', '网易云歌单不存在或未公开')
        aggregate.fail(502, 'upstream_error', '网易云歌单暂不可用')
    if data.get('code') != 200:
        aggregate.fail(404, 'not_found', '网易云歌单不存在或未公开')
    return data


def _netease_copy(ident, native, deadline):
    read = native.request if native else _netease_request
    data = read('/playlist/detail', {'id': ident})
    row = data.get('playlist') or {}
    if _id(row.get('id')) != ident or (native is None and row.get('privacy') not in (0, '0')):
        aggregate.fail(404, 'not_found', '网易云歌单不存在或未公开')
    count = _bounded(_count(row.get('trackCount')))
    ids = _rows(row.get('trackIds', []))
    ordered_ids = [_id(track.get('id')) for track in ids]
    if len(ordered_ids) != count or None in ordered_ids:
        _incomplete()
    known = {_id(track.get('id')): track for track in _rows(row.get('tracks', []))}
    songs = []
    for offset in range(0, count, PAGE_SIZE):
        _check_time(deadline)
        chunk = ordered_ids[offset:offset + PAGE_SIZE]
        if not all(ident in known for ident in chunk):
            details = read('/song/detail', {'ids': ','.join(dict.fromkeys(chunk))})
            for track in _rows(details.get('songs')):
                known[_id(track.get('id'))] = track
        if not all(ident in known for ident in chunk):
            _incomplete()
        songs.extend(known[ident] for ident in chunk)
    tracks = [NativeLibrary._netease_track(song) for song in songs]
    metadata = [cm_ncm._norm_song(song) for song in songs]
    return _playlist(row.get('name'), row.get('description'), row.get('coverImgUrl'), count), tracks, metadata


def _kugou_copy(ident, native, resource, row, deadline):
    if native is None:
        result = cm_kugou_catalog._read('/playlist/detail', {'ids': ident})
        if result.get('status') != 1:
            aggregate.fail(502, 'upstream_error', '酷狗歌单暂不可用')
        resource = next((item for raw in _rows(result.get('data') or [])
                         if raw.get('is_pri') in (0, '0')
                         and (item := cm_kugou_catalog._playlist(raw)) and item['id'] == ident), None)
        if resource is None:
            aggregate.fail(404, 'not_found', '酷狗歌单不存在或未公开')

    if resource.get('trackCount') is not None:
        _bounded(_count(resource['trackCount']))

    def fetch(offset):
        if offset % PAGE_SIZE:
            _incomplete()
        page = offset // PAGE_SIZE + 1
        if native:
            data = native.request('/playlist/track/all/new', {
                'listid': ident, 'type': row.get('type', 0), 'page': page, 'pagesize': PAGE_SIZE,
            })
            songs = _rows(data.get('info'))
        else:
            result = cm_kugou_catalog._read('/playlist/track/all', {'id': ident, 'page': page, 'pagesize': PAGE_SIZE})
            if result.get('status') != 1:
                aggregate.fail(502, 'upstream_error', '酷狗歌单暂不可用')
            data = result.get('data') or {}
            if _count(data.get('begin_idx', offset)) != offset:
                _incomplete()
            songs = _rows(data.get('songs'))
        count = _count(data.get('count'))
        tracks = []
        for song in songs:
            track = cm_kugou_catalog._collection_song(song)
            if track:
                tracks.append(dict(track, provider='kugou'))
            elif song.get('shield') in (1, '1') and (file_id := _id(song.get('fileid'))):
                tracks.append({'id': 'shielded:' + file_id, 'shielded': True})
            else:
                _incomplete()
        return tracks, count, offset + len(songs) < count, data.get('list_ver')

    tracks = _paginated(fetch, PAGE_SIZE, deadline)
    original_count = resource.get('trackCount')
    if original_count is not None and _count(original_count) != len(tracks):
        aggregate.fail(409, 'revision_conflict', '来源歌单已更新，请重试')
    available = [track for track in tracks if not track.get('shielded')]
    playlist = _playlist(resource.get('name'), resource.get('description'), resource.get('artwork'), len(available))
    return playlist, available, [], len(tracks) - len(available)


def _qq_tracks(rows):
    tracks = []
    for row in _rows(rows):
        song = cm_qq_catalog._song(row)
        if not song['id']:
            _incomplete()
        tracks.append(aggregate.qq_track(song))
    return tracks


def _qq_private_tracks(params, session, deadline):
    def fetch(offset):
        data = _qq_read('/user/playlist-detail', {**params, 'offset': offset, 'limit': PAGE_SIZE}, session)
        if data.get('code') != 200 or type(data.get('more')) is not bool:
            _incomplete()
        return _qq_tracks(data.get('songs')), _count(data.get('total')), data['more'], None

    return _paginated(fetch, PAGE_SIZE, deadline)


def _qq_catalog_playlist(ident, session=None):
    data = _qq_read('/getSongListDetail', {'disstid': ident}, session).get('response') or {}
    if data.get('code') == 0:
        for row in _rows(data.get('cdlist', [])):
            if _qq_id(row.get('disstid') or row.get('dissid')) == ident:
                return row
    return None


def _qq_complete_catalog(ident, row, get_session, deadline):
    count = _bounded(_count(row.get('total_song_num')))
    tracks = _qq_tracks(row.get('songlist'))
    if len(tracks) < count:
        # This endpoint can truncate long playlists.
        complete = _qq_private_tracks({'tid': ident}, get_session(), deadline)
        if [track['id'] for track in complete[:len(tracks)]] != [track['id'] for track in tracks]:
            aggregate.fail(409, 'revision_conflict', '来源歌单已更新，请重试')
        tracks = complete
    if len(tracks) != count:
        _incomplete()
    return _playlist(row.get('dissname'), row.get('desc'), row.get('logo'), count), tracks, []


def _qq_public_copy(ident, uid, headers, deadline):
    row = _qq_catalog_playlist(ident)
    if row is None or row.get('dir_show') not in (1, '1'):
        aggregate.fail(404, 'not_found', 'QQ 音乐歌单不存在或未公开')
    return _qq_complete_catalog(ident, row, lambda: _qq_session(headers, uid), deadline)


def _from_account(provider, ident, uid, headers, deadline):
    if provider == 'qqmusic':
        session = _qq_session(headers, uid)
        for source, row, params in _qq_source_rows(session, deadline):
            if source == ident:
                resource = _qq_resource(source, row)
                if resource['trackCount'] is not None:
                    _bounded(resource['trackCount'])
                if 'dirName' not in row and params.get('tid'):
                    catalog = _qq_catalog_playlist(ident, session)
                    if catalog is not None:
                        return _qq_complete_catalog(ident, catalog, lambda: session, deadline)
                tracks = _qq_private_tracks(params, session, deadline)
                if resource['trackCount'] not in (None, len(tracks)):
                    aggregate.fail(409, 'revision_conflict', '来源歌单已更新，请重试')
                return resource, tracks, []
        aggregate.fail(404, 'not_found', '绑定账号中未找到歌单')
    native = NativeLibrary(uid, provider)
    row, resource, _ = native.locate(ident)
    _check_time(deadline)
    if provider == 'netease':
        return _netease_copy(ident, native, deadline)
    return _kugou_copy(ident, native, resource, row, deadline)


def import_playlist(uid, body, headers):
    inputs = [field for field in ('snapshotId', 'sourceId', 'url') if field in body]
    if len(inputs) != 1 or cm_qq._credentials_in(body):
        aggregate.fail(400, 'invalid_input', '需要且只能指定一个歌单来源')
    field = inputs[0]
    if field == 'snapshotId':
        return aggregate.create(uid, '', '', [], snapshot=aggregate.integer_id(body[field]))
    try:
        request_id = str(UUID(body.get('requestId')))
    except (ValueError, TypeError, AttributeError):
        aggregate.fail(400, 'invalid_input', 'requestId 必须为 UUID')

    provider, ident = (_source_id if field == 'sourceId' else _public_id)(body[field])
    source_key = hashlib.sha256(f'{field}:{provider}:{ident}'.encode()).hexdigest()
    previous = aggregate.import_result(uid, request_id, source_key)
    if previous is not None:
        return previous

    deadline = time.monotonic() + 55
    if field == 'sourceId':
        copy = _from_account(provider, ident, uid, headers, deadline)
    elif provider == 'netease':
        copy = _netease_copy(ident, None, deadline)
    elif provider == 'kugou':
        copy = _kugou_copy(ident, None, None, None, deadline)
    else:
        copy = _qq_public_copy(ident, uid, headers, deadline)
    _check_time(deadline)
    return aggregate.import_copy(uid, request_id, source_key, *copy)
