"""Exercise the standalone YT Music API without contacting YouTube or production data."""
from contextlib import contextmanager
import importlib.util
import json
import os
from pathlib import Path
import secrets
import sys
import tempfile
import threading
import unittest
from unittest.mock import patch
from urllib.error import HTTPError
from urllib.request import Request, urlopen


ROOT = Path(__file__).resolve().parents[2]


def load(name, path):
    spec = importlib.util.spec_from_file_location(name, path)
    module = importlib.util.module_from_spec(spec)
    spec.loader.exec_module(module)
    return module


sys.path.insert(0, str(ROOT / 'tools/ytmusic-api'))
try:
    api = load('ytmusic_server', ROOT / 'tools/ytmusic-api/server.py')
    configure = load('ytmusic_configure', ROOT / 'tools/ytmusic-api/configure-cookie.py')
finally:
    sys.path.pop(0)


@contextmanager
def running_api():
    with tempfile.TemporaryDirectory() as directory:
        token = secrets.token_hex(32)
        token_path = Path(directory) / 'api-token'
        token_path.write_text(token)
        token_path.chmod(0o600)
        with patch.dict(os.environ, {'CREDENTIALS_DIRECTORY': directory}), patch.object(
            api.importlib.metadata, 'version', return_value='test-version',
        ):
            server = api.ThreadingHTTPServer(('127.0.0.1', 0), api.Handler)
            thread = threading.Thread(target=server.serve_forever, daemon=True)
            thread.start()
            try:
                yield f'http://127.0.0.1:{server.server_port}', token
            finally:
                server.shutdown()
                server.server_close()
                thread.join()


def request(base, path, token=None):
    headers = {'Authorization': 'Bearer ' + token} if token else {}
    try:
        with urlopen(Request(base + path, headers=headers), timeout=3) as response:
            return response.status, json.load(response), response.headers
    except HTTPError as error:
        return error.code, json.load(error), error.headers


class YouTubeMusicAPITests(unittest.TestCase):
    def test_rejects_urls_and_duplicate_parameters(self):
        for path in (
            '/v1/stream?videoId=https://localhost/',
            '/v1/stream?videoId=dQw4w9WgXcQ&videoId=dQw4w9WgXcQ',
            '/v1/search?q=test&limit=101', '/v1/search?q=test&filter=invalid',
            '/v1/stream?videoId=dQw4w9WgXcQ&cookie=private',
            '/v1/stream?videoId=dQw4w9WgXcQ&requireLogin=maybe',
            '/v1/stream?videoId=dQw4w9WgXcQ&quality=lossless',
            '/v1/stream?videoId=dQw4w9WgXcQ&format=flac',
            '/v1/album?browseId=bad/id',
            '/v1/artist?browseId=x',
            '/v1/suggest?q=',
        ):
            with self.subTest(path=path), self.assertRaises(api.Error) as caught:
                api.parse_request(path)
            self.assertEqual(caught.exception.status, 400)

    def test_missing_login_does_not_fall_back_to_anonymous(self):
        for path, query in (
            ('/v1/session', {}), ('/v1/library/playlists', {'limit': 20}),
            ('/v1/stream', {'videoId': 'dQw4w9WgXcQ', 'requireLogin': '1'}),
        ):
            with self.subTest(path=path), self.assertRaises(api.Error) as caught:
                api.dispatch(path, query, None)
            self.assertEqual(caught.exception.code, 'youtube_login_not_configured')

    def test_unauthorized_requests_never_call_upstream(self):
        with running_api() as (base, _), patch.object(api, 'run_worker') as worker:
            for token in (None, 'invalid'):
                status, body, _ = request(base, '/v1/search?q=test', token)
                self.assertEqual((status, body['code']), (401, 'unauthorized'))
            worker.assert_not_called()

    def test_authorized_response_is_not_cacheable(self):
        with running_api() as (base, token), patch.object(api, 'run_worker', return_value={
            'status': 200, 'data': {'items': [{'videoId': 'dQw4w9WgXcQ'}]},
        }):
            status, body, headers = request(base, '/v1/search?q=test', token)
            self.assertEqual(status, 200)
            self.assertEqual(body['items'][0]['videoId'], 'dQw4w9WgXcQ')
            self.assertEqual(headers['Cache-Control'], 'no-store')

    def test_health_does_not_claim_cookie_is_authenticated(self):
        with running_api() as (base, _):
            status, body, _ = request(base, '/health')
            self.assertEqual(status, 200)
            self.assertFalse(body['loginConfigured'])
            self.assertNotIn('authenticated', body)

    def test_busy_requests_are_bounded(self):
        with running_api() as (base, token), patch.object(api, 'SLOTS') as slots:
            slots.acquire.return_value = False
            status, body, _ = request(base, '/v1/search?q=test', token)
            self.assertEqual((status, body['code']), (503, 'youtube_busy'))
            slots.release.assert_not_called()

    def test_credentials_must_be_private(self):
        with tempfile.TemporaryDirectory() as directory, patch.dict(os.environ, {'CREDENTIALS_DIRECTORY': directory}):
            target = Path(directory) / 'api-token'
            target.write_text(secrets.token_hex(32))
            target.chmod(0o644)
            with self.assertRaises(api.Error) as caught:
                api.credential('api-token')
            self.assertEqual(caught.exception.code, 'insecure_credential_permissions')

    def test_import_keeps_only_youtube_cookies_and_private_permissions(self):
        with tempfile.TemporaryDirectory() as directory:
            source = Path(directory) / 'input.txt'
            source.write_text('# Netscape HTTP Cookie File\n'
                              '.youtube.com\tTRUE\t/\tTRUE\t0\t__Secure-3PAPISID\tfixture\n'
                              '.example.com\tTRUE\t/\tTRUE\t0\tother\tfixture\n')
            source.chmod(0o600)
            target = Path(directory) / 'installed'
            configure.install_cookie(source, target)
            self.assertNotIn('.example.com', target.read_text())
            self.assertEqual(target.stat().st_mode & 0o777, 0o600)

    def test_invalid_import_preserves_existing_credentials(self):
        with tempfile.TemporaryDirectory() as directory:
            source, target = Path(directory) / 'invalid.txt', Path(directory) / 'existing'
            source.write_text('# Netscape HTTP Cookie File\n')
            source.chmod(0o600)
            target.write_text('existing fixture')
            with self.assertRaises(ValueError):
                configure.install_cookie(source, target)
            self.assertEqual(target.read_text(), 'existing fixture')

    def test_malformed_cookies_never_emit_raw_lines(self):
        import warnings
        with tempfile.TemporaryDirectory() as directory, warnings.catch_warnings(record=True) as seen:
            warnings.simplefilter('always')
            source = Path(directory) / 'invalid.txt'
            source.write_text('# Netscape HTTP Cookie File\nmalformed-private-fixture\n')
            source.chmod(0o600)
            with self.assertRaises(ValueError) as caught:
                configure.install_cookie(source, Path(directory) / 'target')
            self.assertNotIn('malformed-private-fixture', str(caught.exception))
            self.assertFalse(seen)

    def test_worker_timeout_is_reported_without_exception_details(self):
        with running_api() as (base, token), patch.object(api, 'run_worker', side_effect=api.Error(
            504, 'youtube_upstream_timeout',
        )):
            status, body, _ = request(base, '/v1/search?q=test', token)
            self.assertEqual((status, body), (504, {'code': 'youtube_upstream_timeout'}))

    def test_album_artist_suggest_and_timed_lyrics_dispatch(self):
        class FakeLine:
            def __init__(self, text, start_time, end_time):
                self.text, self.start_time, self.end_time = text, start_time, end_time

        class FakeMusic:
            def get_album(self, browse_id):
                return {'title': 'Morning Glory', 'browseId': browse_id, 'tracks': []}

            def get_artist(self, browse_id):
                return {'name': 'Oasis', 'channelId': browse_id}

            def get_search_suggestions(self, query):
                return [query + ' one', {'text': query + ' two'}]

            def get_watch_playlist(self, videoId):
                return {'lyrics': 'MPLYt_12345'}

            def get_lyrics(self, browse_id, timestamps=False):
                return {
                    'source': 'Source: LyricFind',
                    'hasTimestamps': bool(timestamps),
                    'lyrics': [FakeLine('Today is gonna be the day', 1200, 3400)],
                }

        with patch.object(api, 'music_client', return_value=FakeMusic()):
            self.assertEqual(api.dispatch('/v1/album', {'browseId': 'MPREb_12345'}, None)['title'], 'Morning Glory')
            self.assertEqual(api.dispatch('/v1/artist', {'browseId': 'UC1234567890'}, None)['name'], 'Oasis')
            self.assertEqual(api.dispatch('/v1/suggest', {'q': 'oasis'}, None), {'items': ['oasis one', 'oasis two']})
            lyr = api.dispatch('/v1/lyrics', {'videoId': 'dQw4w9WgXcQ'}, None)
            self.assertTrue(lyr['lyrics']['hasTimestamps'])
            self.assertEqual(lyr['lyrics']['lyrics'], [{'text': 'Today is gonna be the day', 'startTime': 1200, 'endTime': 3400}])

    def test_pick_audio_format_and_quality_selection(self):
        info = {
            'duration': 200,
            'formats': [
                {'format_id': '249', 'ext': 'webm', 'acodec': 'opus', 'vcodec': 'none', 'abr': 55.0,
                 'url': 'https://rr1.googlevideo.com/videoplayback?expire=2000000000&id=1'},
                {'format_id': '140', 'ext': 'm4a', 'acodec': 'mp4a.40.2', 'vcodec': 'none', 'abr': 129.0,
                 'url': 'https://rr1.googlevideo.com/videoplayback?expire=2000000000&id=2'},
                {'format_id': '251', 'ext': 'webm', 'acodec': 'opus', 'vcodec': 'none', 'abr': 160.0,
                 'url': 'https://rr1.googlevideo.com/videoplayback?expire=2000000000&id=3'},
            ],
        }
        self.assertEqual(api._pick_audio_format(info, 'high', 'auto')['format_id'], '251')
        self.assertEqual(api._pick_audio_format(info, 'standard', 'auto')['format_id'], '140')
        self.assertEqual(api._pick_audio_format(info, 'auto', 'm4a')['format_id'], '140')
        self.assertEqual(api._pick_audio_format(info, 'standard', 'opus')['format_id'], '249')
        with self.assertRaises(api.Error) as caught:
            api._pick_audio_format({'formats': info['formats'][:1]}, 'auto', 'm4a')
        self.assertEqual((caught.exception.status, caught.exception.code), (422, 'youtube_format_unavailable'))


if __name__ == '__main__':
    unittest.main()
