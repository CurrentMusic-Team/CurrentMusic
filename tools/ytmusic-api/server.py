"""Authenticated loopback YouTube Music API; upstream work runs in bounded processes."""
from contextlib import suppress
import hmac
from http.server import BaseHTTPRequestHandler, ThreadingHTTPServer
import importlib.metadata
import json
import os
from pathlib import Path
import re
import signal
import subprocess
import sys
import tempfile
import threading
from urllib.parse import parse_qs, urlsplit

from cookie_store import load_cookie_jar


VIDEO_ID = re.compile(r'[A-Za-z0-9_-]{11}')
PLAYLIST_ID = re.compile(r'[A-Za-z0-9_-]{2,160}')
BROWSE_ID = re.compile(r'[A-Za-z0-9_-]{2,160}')
SLOTS = threading.BoundedSemaphore(2)
TIMEOUT = 45


class Error(Exception):
    def __init__(self, status, code):
        self.status, self.code = status, code


def credential(name):
    directory = os.environ.get('CREDENTIALS_DIRECTORY', '/etc/currentmusic/ytmusic')
    path = Path(directory) / name
    try:
        with path.open('rb') as source:
            if os.fstat(source.fileno()).st_mode & 0o077:
                raise Error(503, 'insecure_credential_permissions')
            value = source.read(1024 * 1024 + 1)
        if len(value) > 1024 * 1024:
            raise Error(503, 'credential_too_large')
        return value
    except FileNotFoundError:
        return b''
    except OSError:
        raise Error(503, 'credential_unavailable') from None


def parse_request(path):
    if len(path) > 2048:
        raise Error(400, 'invalid_input')
    target = urlsplit(path)
    routes = {
        '/health': set(), '/v1/session': set(),
        '/v1/search': {'q', 'limit', 'filter'}, '/v1/song': {'videoId'},
        '/v1/stream': {'videoId', 'requireLogin', 'quality', 'format'},
        '/v1/lyrics': {'videoId'}, '/v1/album': {'browseId'}, '/v1/artist': {'browseId'},
        '/v1/suggest': {'q'}, '/v1/playlist': {'playlistId', 'limit'},
        '/v1/library/playlists': {'limit'},
    }
    if target.path not in routes:
        raise Error(404, 'not_found')
    try:
        values = parse_qs(target.query, keep_blank_values=True, max_num_fields=6)
        if set(values) - routes[target.path] or any(len(v) != 1 for v in values.values()):
            raise ValueError
        query = {key: value[0] for key, value in values.items()}
        if 'limit' in routes[target.path]:
            query['limit'] = int(query.get('limit', '20'))
            if not 1 <= query['limit'] <= 100:
                raise ValueError
        if target.path == '/v1/search':
            query['q'] = query.get('q', '').strip()
            query['filter'] = query.get('filter', 'songs')
            if not 1 <= len(query['q']) <= 200 or query['filter'] not in (
                'songs', 'videos', 'albums', 'artists', 'playlists',
            ):
                raise ValueError
        if target.path == '/v1/suggest':
            query['q'] = query.get('q', '').strip()
            if not 1 <= len(query['q']) <= 100:
                raise ValueError
        if 'videoId' in routes[target.path] and not VIDEO_ID.fullmatch(query.get('videoId', '')):
            raise ValueError
        if 'browseId' in routes[target.path] and not BROWSE_ID.fullmatch(query.get('browseId', '')):
            raise ValueError
        if 'playlistId' in routes[target.path] and not PLAYLIST_ID.fullmatch(query.get('playlistId', '')):
            raise ValueError
        if target.path == '/v1/stream':
            query['requireLogin'] = query.get('requireLogin', '0')
            query['quality'] = query.get('quality', 'auto')
            query['format'] = query.get('format', 'auto')
            if (query['requireLogin'] not in ('0', '1')
                    or query['quality'] not in ('auto', 'high', 'standard')
                    or query['format'] not in ('auto', 'opus', 'm4a')):
                raise ValueError
    except (ValueError, TypeError):
        raise Error(400, 'invalid_input') from None
    return target.path, query


def music_client(cookie_path):
    from ytmusicapi import YTMusic
    auth = None
    if cookie_path:
        try:
            jar = load_cookie_jar(cookie_path)
        except ValueError:
            raise Error(401, 'youtube_cookie_invalid_or_expired') from None
        cookies = {c.name: c.value for c in jar
                   if c.domain.lstrip('.') in ('youtube.com', 'music.youtube.com') and not c.is_expired()}
        if not cookies.get('__Secure-3PAPISID'):
            raise Error(401, 'youtube_cookie_invalid_or_expired')
        auth = {
            'cookie': '; '.join(f'{key}={value}' for key, value in cookies.items()),
            'authorization': 'SAPISIDHASH',
            'x-origin': 'https://music.youtube.com', 'x-goog-authuser': '0',
        }
    return YTMusic(auth=auth, language='en', location='US')


class QuietLogger:
    def debug(self, *args):
        pass

    info = warning = error = debug


def _valid_stream_url(url):
    if not isinstance(url, str):
        return False
    parsed = urlsplit(url)
    host = parsed.hostname or ''
    return (parsed.scheme == 'https' and host.endswith('.googlevideo.com')
            and not (parsed.username or parsed.password or parsed.port or parsed.fragment))


def _bitrate(entry):
    try:
        return float(entry.get('abr') or entry.get('tbr') or 0)
    except (TypeError, ValueError):
        return 0.0


def _pick_audio_format(info, quality, preferred_format):
    candidates = [
        entry for entry in (info.get('formats') or [])
        if isinstance(entry, dict) and entry.get('vcodec') in (None, 'none')
        and entry.get('acodec') not in (None, 'none') and _valid_stream_url(entry.get('url', ''))
    ]
    if not candidates and _valid_stream_url(info.get('url', '')):
        candidates = [info]
    if preferred_format == 'm4a':
        candidates = [entry for entry in candidates
                      if entry.get('ext') == 'm4a' or str(entry.get('acodec') or '').startswith('mp4a')]
    elif preferred_format == 'opus':
        candidates = [entry for entry in candidates
                      if entry.get('ext') == 'webm' or 'opus' in str(entry.get('acodec') or '').lower()]
    if not candidates:
        raise Error(422 if preferred_format != 'auto' else 502,
                    'youtube_format_unavailable' if preferred_format != 'auto' else 'invalid_stream_response')
    if quality == 'standard':
        bounded = [entry for entry in candidates if 0 < _bitrate(entry) <= 135]
        if bounded:
            return max(bounded, key=_bitrate)
        return min(candidates, key=_bitrate)
    return max(candidates, key=_bitrate)


def extract_stream(video_id, cookie_path, quality='auto', preferred_format='auto'):
    from yt_dlp import YoutubeDL
    from yt_dlp.utils import DownloadError
    options = {
        'quiet': True, 'no_warnings': True, 'logger': QuietLogger(),
        'noplaylist': True, 'skip_download': True, 'cachedir': False,
        'socket_timeout': 10, 'retries': 0, 'extractor_retries': 0,
        'format': 'bestaudio', 'cookiefile': str(cookie_path) if cookie_path else None,
        'js_runtimes': {'node': {'path': '/usr/local/bin/node'}},
    }
    try:
        with YoutubeDL(options) as downloader:
            info = downloader.extract_info('https://music.youtube.com/watch?v=' + video_id, download=False)
    except DownloadError as error:
        message = str(error).lower()
        if not cookie_path and ('sign in to confirm' in message or 'not a bot' in message):
            raise Error(503, 'youtube_login_required') from None
        raise
    selected = _pick_audio_format(info or {}, quality, preferred_format)
    url = selected.get('url', '')
    if not _valid_stream_url(url):
        raise Error(502, 'invalid_stream_response')
    # Never return upstream cookies or authorization headers to callers.
    expires = parse_qs(urlsplit(url).query).get('expire', [None])[0]
    return {
        'videoId': video_id, 'url': url, 'expiresAt': int(expires) if expires and expires.isdigit() else None,
        'formatId': selected.get('format_id'), 'codec': selected.get('acodec'),
        'extension': selected.get('ext'), 'bitrateKbps': selected.get('abr') or selected.get('tbr'),
        'durationSec': info.get('duration'), 'usedLoginCookies': bool(cookie_path),
    }


def _serialize_lyrics(raw):
    if not isinstance(raw, dict):
        return raw
    lines = raw.get('lyrics')
    if not isinstance(lines, list):
        return raw
    serialized = []
    for line in lines:
        if isinstance(line, dict):
            text = str(line.get('text') or '')
            start = int(line.get('startTime') if line.get('startTime') is not None else (line.get('start_time') or 0))
            end = int(line.get('endTime') if line.get('endTime') is not None else (line.get('end_time') or 0))
        else:
            text = str(getattr(line, 'text', '') or '')
            start = int(getattr(line, 'start_time', 0) or 0)
            end = int(getattr(line, 'end_time', 0) or 0)
        serialized.append({'text': text, 'startTime': start, 'endTime': end})
    return {**raw, 'lyrics': serialized}


def dispatch(path, query, cookie_path):
    if path in ('/v1/session', '/v1/library/playlists') or query.get('requireLogin') == '1':
        if not cookie_path:
            raise Error(409, 'youtube_login_not_configured')
    if path == '/v1/stream':
        return extract_stream(query['videoId'], cookie_path,
                              quality=query.get('quality', 'auto'),
                              preferred_format=query.get('format', 'auto'))
    music = music_client(cookie_path)
    if path == '/v1/search':
        return {'items': music.search(query['q'], filter=query['filter'], limit=query['limit'])[:query['limit']]}
    if path == '/v1/suggest':
        items = music.get_search_suggestions(query['q']) or []
        suggestions = []
        for entry in items:
            text = entry if isinstance(entry, str) else entry.get('text', '') if isinstance(entry, dict) else ''
            if isinstance(text, str) and text.strip():
                suggestions.append(text.strip()[:200])
        return {'items': suggestions[:20]}
    if path == '/v1/session':
        music.get_account_info()
        return {'authenticated': True}
    if path == '/v1/library/playlists':
        return {'items': music.get_library_playlists(limit=query['limit'])[:query['limit']]}
    if path == '/v1/album':
        return music.get_album(query['browseId'])
    if path == '/v1/artist':
        return music.get_artist(query['browseId'])
    if path == '/v1/playlist':
        result = music.get_playlist(query['playlistId'], limit=query['limit'])
        result['tracks'] = result.get('tracks', [])[:query['limit']]
        return result
    if path == '/v1/song':
        result = music.get_song(query['videoId'])
        return {'videoId': query['videoId'], 'details': result.get('videoDetails'),
                'playabilityStatus': (result.get('playabilityStatus') or {}).get('status')}
    if path == '/v1/lyrics':
        playlist = music.get_watch_playlist(videoId=query['videoId'])
        browse_id = playlist.get('lyrics')
        if not browse_id:
            return {'videoId': query['videoId'], 'lyrics': None}
        try:
            raw_lyrics = music.get_lyrics(browse_id, timestamps=True)
        except TypeError:
            raw_lyrics = music.get_lyrics(browse_id)
        return {'videoId': query['videoId'], 'lyrics': _serialize_lyrics(raw_lyrics)}
    raise Error(404, 'not_found')


def worker():
    try:
        path, query = parse_request(json.loads(sys.stdin.read(4096))['path'])
        cookie = credential('youtube-cookies')
        with tempfile.TemporaryDirectory(prefix='cm-ytmusic-') as directory:
            cookie_path = Path(directory) / 'cookies.txt' if cookie.strip() else None
            if cookie_path:
                cookie_path.write_bytes(cookie)
                cookie_path.chmod(0o600)
            result = dispatch(path, query, cookie_path)
        response = {'status': 200, 'data': result}
    except Error as error:
        response = {'status': error.status, 'data': {'code': error.code}}
    except Exception:
        # Upstream exceptions can contain credentials, signed URLs or request headers.
        response = {'status': 502, 'data': {'code': 'youtube_upstream_error'}}
    sys.stdout.write(json.dumps(response, ensure_ascii=False))


def run_worker(path):
    with subprocess.Popen(
        [sys.executable, str(Path(__file__).resolve()), '--worker'],
        stdin=subprocess.PIPE, stdout=subprocess.PIPE, stderr=subprocess.DEVNULL,
        text=True, start_new_session=True,
    ) as process:
        try:
            output, _ = process.communicate(json.dumps({'path': path}), timeout=TIMEOUT)
        except subprocess.TimeoutExpired:
            with suppress(ProcessLookupError):
                os.killpg(process.pid, signal.SIGKILL)
            process.communicate()
            raise Error(504, 'youtube_upstream_timeout') from None
        if process.returncode:
            raise Error(502, 'youtube_worker_failed')
    return json.loads(output)


class Handler(BaseHTTPRequestHandler):
    def do_GET(self):
        acquired = False
        try:
            path, _ = parse_request(self.path)
            if path == '/health':
                return self.reply(200, {
                    'ok': True, 'loginConfigured': bool(credential('youtube-cookies').strip()),
                    'versions': {name: importlib.metadata.version(name) for name in ('ytmusicapi', 'yt-dlp')},
                })
            token = credential('api-token').strip()
            supplied = self.headers.get('Authorization', '').encode('utf-8')
            if len(token) < 32:
                raise Error(503, 'api_token_not_configured')
            if not hmac.compare_digest(supplied, b'Bearer ' + token):
                raise Error(401, 'unauthorized')
            acquired = SLOTS.acquire(blocking=False)
            if not acquired:
                raise Error(503, 'youtube_busy')
            result = run_worker(self.path)
            self.reply(result['status'], result['data'])
        except Error as error:
            self.reply(error.status, {'code': error.code})
        except Exception:
            self.reply(500, {'code': 'internal_error'})
        finally:
            if acquired:
                SLOTS.release()

    def reply(self, status, result):
        body = json.dumps(result, ensure_ascii=False).encode('utf-8')
        self.send_response(status)
        self.send_header('Content-Type', 'application/json; charset=utf-8')
        self.send_header('Cache-Control', 'no-store')
        self.send_header('Content-Length', str(len(body)))
        self.end_headers()
        with suppress(BrokenPipeError, ConnectionResetError):
            self.wfile.write(body)

    def log_message(self, *_):
        pass


def main():
    if '--worker' in sys.argv:
        return worker()
    if len(credential('api-token').strip()) < 32:
        raise SystemExit('Configure a protected api-token credential (at least 32 bytes).')
    with ThreadingHTTPServer(('127.0.0.1', int(os.environ.get('CM_YTMUSIC_PORT', '3203'))), Handler) as server:
        server.serve_forever()


if __name__ == '__main__':
    main()
