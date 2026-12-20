"""YouTube Music adapter isolation, contract, lyrics normalization and media relay tests."""
import io
import json
import os
from pathlib import Path
import socket
import tempfile
import time
import unittest
from unittest.mock import patch
from urllib.error import HTTPError

import test_password_reset as harness
import cm_db
import cm_music_service as service
import cm_ytmusic as yt
import test_music_service as contract


ORIGIN = 'https://provider.example.test'
VIDEO_ID = 'hpSrLjc5SMs'
ALBUM_ID = 'MPREb_IInSY5QXXrW'
ARTIST_ID = 'UCmMUZbaYdNH0bEd1PAlAqsA'
PLAYLIST_ID = 'VLPLxA687tYuMWha7JMZFuRuWaPGNcyy7785'
STREAM_URL = 'https://rr3---sn-a5msenle.googlevideo.com/videoplayback?expire=2999999999&id=fixture'
THUMB_URL = 'https://yt3.googleusercontent.com/cover=w544-h544-l90-rj'


class Reply(io.BytesIO):
    def __init__(self, data, status=200, headers=None):
        super().__init__(data)
        self.status = status
        self.headers = headers or {'Content-Type': 'audio/webm', 'Content-Length': str(len(data))}


class YouTubeMusicTests(unittest.TestCase):
    _cleanup = contract.MusicServiceTests._cleanup
    call = contract.MusicServiceTests.call
    account = contract.MusicServiceTests.account
    operation = contract.MusicServiceTests.operation

    def setUp(self):
        contract.MusicServiceTests.setUp(self)
        self._tmp = tempfile.TemporaryDirectory()
        self._token_file = Path(self._tmp.name) / 'api-token'
        self._token_file.write_text('a' * 64)
        self._token_file.chmod(0o600)
        self._config = {
            'CM_YTMUSIC_BASE': 'http://127.0.0.1:3203',
            'CM_YTMUSIC_TOKEN_FILE': str(self._token_file),
            'CM_YTMUSIC_PLAYBACK': '1',
            'CM_YTMUSIC_REQUIRE_LOGIN': '0',
        }

    def tearDown(self):
        yt._cache.clear()
        yt._tickets.clear()
        self._tmp.cleanup()
        self._cleanup()

    def upstream(self, path, params=None, timeout=48):
        if path == '/v1/search':
            filt = (params or {}).get('filter')
            if filt == 'songs':
                return {'items': [
                    {'videoId': VIDEO_ID, 'title': 'Wonderwall', 'artists': [{'name': 'Oasis', 'id': ARTIST_ID}],
                     'album': {'name': 'Morning Glory', 'id': ALBUM_ID}, 'duration_seconds': 259,
                     'thumbnails': [{'url': THUMB_URL, 'width': 544}]},
                    {'videoId': '6hzrDeceEKc', 'title': 'Wonderwall (Live)', 'artists': [{'name': 'Oasis'}],
                     'duration': '4:40', 'thumbnails': [{'url': 'https://i.ytimg.com/vi/6hzrDeceEKc/hqdefault.jpg', 'width': 400}]},
                ]}
            if filt == 'videos':
                return {'items': [{'videoId': '6hzrDeceEKc', 'title': 'Wonderwall', 'artists': [{'name': 'Oasis'}], 'duration_seconds': 280}]}
            if filt == 'albums':
                return {'items': [{'browseId': ALBUM_ID, 'title': 'Morning Glory', 'artists': [{'name': 'Oasis', 'id': ARTIST_ID}], 'year': '2014', 'thumbnails': [{'url': THUMB_URL, 'width': 544}]}]}
            if filt == 'artists':
                return {'items': [{'browseId': ARTIST_ID, 'artist': 'Oasis', 'thumbnails': [{'url': THUMB_URL, 'width': 544}]}]}
            if filt == 'playlists':
                return {'items': [{'browseId': PLAYLIST_ID, 'title': 'Best of Oasis', 'author': 'Curator', 'itemCount': 65, 'thumbnails': [{'url': THUMB_URL, 'width': 544}]}]}
        if path == '/v1/song':
            return {'videoId': VIDEO_ID, 'playabilityStatus': 'OK',
                    'details': {'videoId': VIDEO_ID, 'title': 'Wonderwall', 'lengthSeconds': '259',
                                'author': 'Oasis', 'channelId': ARTIST_ID,
                                'thumbnail': {'thumbnails': [{'url': THUMB_URL, 'width': 544}]}}}
        if path == '/v1/album':
            return {'title': 'Morning Glory', 'year': '2014', 'trackCount': 1, 'description': 'Classic album',
                    'artists': [{'name': 'Oasis', 'id': ARTIST_ID}], 'thumbnails': [{'url': THUMB_URL, 'width': 544}],
                    'tracks': [{'videoId': VIDEO_ID, 'title': 'Wonderwall', 'artists': [{'name': 'Oasis', 'id': ARTIST_ID}], 'duration_seconds': 259, 'thumbnails': None}]}
        if path == '/v1/artist':
            return {'name': 'Oasis', 'channelId': ARTIST_ID, 'description': 'Manchester band', 'subscribers': '5M',
                    'thumbnails': [{'url': THUMB_URL, 'width': 544}],
                    'songs': {'results': [{'videoId': VIDEO_ID, 'title': 'Wonderwall', 'duration': '4:19'}]},
                    'albums': {'results': [{'browseId': ALBUM_ID, 'title': 'Morning Glory', 'year': '2014'}]},
                    'singles': {'results': []}}
        if path == '/v1/playlist':
            return {'title': 'Best of Oasis', 'description': 'Mix', 'trackCount': 1,
                    'thumbnails': [{'url': THUMB_URL, 'width': 544}],
                    'tracks': [{'videoId': VIDEO_ID, 'title': 'Wonderwall', 'artists': [{'name': 'Oasis'}], 'duration_seconds': 259}]}
        if path == '/v1/suggest':
            return {'items': ['oasis wonderwall', 'oasis live']}
        if path == '/v1/lyrics':
            return {'videoId': VIDEO_ID, 'lyrics': {
                'source': 'Source: LyricFind', 'hasTimestamps': True,
                'lyrics': [{'text': 'Today is gonna be the day', 'startTime': 1000, 'endTime': 3000},
                           {'text': 'That they are gonna throw it back to you', 'startTime': 1000, 'endTime': 5000}],
            }}
        if path == '/v1/stream':
            return {'videoId': VIDEO_ID, 'url': STREAM_URL, 'expiresAt': int(time.time()) + 3600,
                    'formatId': '251', 'codec': 'opus', 'extension': 'webm', 'bitrateKbps': 139.4,
                    'durationSec': 259, 'usedLoginCookies': False}
        raise AssertionError((path, params))

    def test_disabled_non_loopback_and_insecure_token_file_are_rejected(self):
        with patch.dict(os.environ, {'CM_YTMUSIC_BASE': ''}):
            self.assertEqual(yt.capabilities()['operations'], [])
            self.assertNotIn('ytmusic', service.descriptor(ORIGIN)['platforms'])
            self.assertEqual(self.call('GET', '/ytmusic/capabilities')[1]['catalog'], False)
            self.assertEqual(self.call('POST', '/ytmusic/v1/catalog.search', {'query': 'oasis'})[0], 404)
        for address in ('https://public.example.test', 'http://localhost:3203', 'http://127.0.0.1:65536', 'http://127.0.0.1:3203/sub'):
            with patch.dict(os.environ, {'CM_YTMUSIC_BASE': address}):
                self.assertEqual(yt.base(), '')
        self._token_file.chmod(0o644)
        with patch.dict(os.environ, self._config), self.assertRaises(yt.Error) as caught:
            yt._token()
        self.assertEqual((caught.exception.status, caught.exception.code), (503, 'ytmusic_unavailable'))

    def test_search_all_kinds_url_extract_caching_and_details(self):
        with patch.dict(os.environ, self._config), patch.object(yt, '_call', side_effect=self.upstream) as upstream:
            for kind in yt.SEARCH_TYPES:
                status, data, headers = self.call('POST', '/ytmusic/v1/catalog.search', {'query': 'Oasis', 'kind': kind, 'limit': 1})
                self.assertEqual((status, headers['Cache-Control']), (200, 'no-store'))
                self.assertEqual(data['items'][0]['provider'], 'ytmusic')
                self.assertEqual(data['items'][0]['kind'], kind)
            # Second page for songs hits cache without another /v1/search call.
            page = yt.search({'query': 'Oasis', 'kind': 'song', 'offset': 1, 'limit': 1})
            self.assertEqual((page['items'][0]['id'], page['nextOffset']), ('6hzrDeceEKc', None))
            self.assertEqual(sum(c.args[0] == '/v1/search' and c.args[1]['filter'] == 'songs' for c in upstream.call_args_list), 1)
            # URL search extracts 11-char ID without contacting arbitrary URL.
            status, by_url = self.operation('catalog.search', {'query': f'https://music.youtube.com/watch?v={VIDEO_ID}'}, provider='ytmusic')
            self.assertEqual((status, by_url['items'][0]['id']), (200, VIDEO_ID))
            # Track, video, album (inherits artwork), artist, playlist, suggest.
            self.assertEqual(self.call('POST', '/ytmusic/v1/catalog.track', {'id': VIDEO_ID})[1]['resource']['name'], 'Wonderwall')
            self.assertEqual(self.call('POST', '/ytmusic/v1/catalog.video', {'id': VIDEO_ID})[1]['resource']['kind'], 'video')
            album_res = self.call('POST', '/ytmusic/v1/catalog.album', {'id': ALBUM_ID})[1]
            self.assertEqual((album_res['resource']['name'], album_res['tracks'][0]['artwork']), ('Morning Glory', THUMB_URL))
            artist_res = self.call('POST', '/ytmusic/v1/catalog.artist', {'id': ARTIST_ID})[1]
            self.assertEqual((artist_res['resource']['name'], artist_res['albums'][0]['id']), ('Oasis', ALBUM_ID))
            pl_res = self.call('POST', '/ytmusic/v1/catalog.playlist', {'id': PLAYLIST_ID})[1]
            self.assertEqual((pl_res['resource']['name'], pl_res['tracks'][0]['id']), ('Best of Oasis', VIDEO_ID))
            sugg = self.call('POST', '/ytmusic/v1/discover.suggest', {'query': 'oasis'})[1]
            self.assertEqual(sugg['items'], ['oasis wonderwall', 'oasis live'])

    def test_lyrics_normalization_timed_plain_and_none(self):
        with patch.dict(os.environ, self._config):
            with patch.object(yt, '_call', side_effect=self.upstream):
                status, res = self.operation('track.lyrics', {'id': VIDEO_ID}, provider='ytmusic')
                self.assertEqual((status, res['source'], res['hasTimestamps']), (200, 'ytmusic:timed', True))
                self.assertEqual([line['t'] for line in res['lines']], [1000, 1001])
            yt._cache.clear()
            with patch.object(yt, '_call', return_value={'videoId': VIDEO_ID, 'lyrics': {'lyrics': 'Line A\n\nLine B', 'hasTimestamps': False, 'source': 'LyricFind'}}):
                res = yt.lyrics(VIDEO_ID)
                self.assertEqual((res['source'], res['hasTimestamps'], len(res['lines'])), ('ytmusic:plain', False, 2))
            yt._cache.clear()
            with patch.object(yt, '_call', return_value={'videoId': VIDEO_ID, 'lyrics': None}):
                res = yt.lyrics(VIDEO_ID)
                self.assertEqual((res['source'], res['lines']), ('none', []))

    def test_invalid_inputs_and_upstream_errors_are_sanitized(self):
        with patch.dict(os.environ, self._config):
            for payload in ({'query': ''}, {'query': 'x\nsecret'}, {'query': 'x', 'kind': 'podcast'}, {'query': 'x', 'limit': 99}):
                self.assertEqual(self.call('POST', '/ytmusic/v1/catalog.search', payload)[0], 400)
            self.assertEqual(self.call('POST', '/ytmusic/v1/catalog.track', {'id': 'https://localhost/'})[0], 400)
            self.assertEqual(self.call('POST', '/ytmusic/v1/catalog.album', {'id': 'bad/id'})[0], 400)
            self.assertEqual(self.call('POST', '/ytmusic/v1/playback.resolve', {'id': VIDEO_ID, 'quality': 'lossless'}, cm_db.issue_token(cm_db.create_user('u1', 'p', 'U1')))[0], 400)
            with patch.object(yt._opener, 'open', side_effect=HTTPError('http://secret.invalid', 500, 'private', {}, None)):
                with self.assertRaises(yt.Error) as caught:
                    yt._call('/v1/song', {'videoId': VIDEO_ID})
                self.assertEqual((caught.exception.status, caught.exception.code), (502, 'ytmusic_upstream_error'))
                self.assertNotIn('secret', str(caught.exception))

    def test_playback_auth_scope_descriptor_and_ticket_issuance(self):
        uid, token = self.account('openid music.play')
        _, no_play = self.account('openid music.library.read', uid)
        with patch.dict(os.environ, self._config), patch.object(yt, '_call', side_effect=self.upstream), \
             patch.object(socket, 'getaddrinfo', return_value=[(socket.AF_INET, socket.SOCK_STREAM, 6, '', ('142.250.72.10', 443))]):
            profile = service.descriptor(ORIGIN)
            ops = {row['id']: row for row in profile['platforms']['ytmusic']}
            self.assertEqual(ops['catalog.search']['kinds'], list(yt.SEARCH_TYPES))
            self.assertIn('playback.resolve', ops)
            self.assertEqual(self.call('POST', '/ytmusic/v1/playback.resolve', {'id': VIDEO_ID})[0], 401)
            self.assertEqual(self.operation('playback.resolve', {'id': VIDEO_ID}, cm_db.issue_token(uid), provider='ytmusic')[0], 401)
            self.assertEqual(self.operation('playback.resolve', {'id': VIDEO_ID}, no_play, provider='ytmusic')[0], 403)
            self.assertEqual(self.call('POST', '/ytmusic/v1/playback.qualities', {'id': VIDEO_ID}, cm_db.issue_token(uid))[1]['levels'], ['high', 'standard'])
            status, body = self.operation('playback.resolve', {'id': VIDEO_ID, 'quality': 'high', 'format': 'opus'}, token, provider='ytmusic')
            self.assertEqual((status, body['provider'], body['format'], body['codec']), (200, 'ytmusic', 'webm', 'opus'))
            self.assertNotIn('googlevideo.com', json.dumps(body))
            self.assertNotIn('a' * 16, json.dumps(body))
            self.assertTrue(body['url'].startswith(ORIGIN + '/cm/ytmusic/media/'))
            ticket_id = body['url'].rsplit('/', 1)[1]
            self.assertEqual(yt._tickets[ticket_id].uid, uid)
            with patch.object(yt.cm_kugou, 'authorized_user', return_value=False):
                self.assertEqual(self.call('POST', '/ytmusic/v1/playback.resolve', {'id': VIDEO_ID}, cm_db.issue_token(uid))[0], 403)
            with self.assertRaises(yt.Error) as https_err:
                yt.resolve({'id': VIDEO_ID}, uid, 'http://unsafe.example.test')
            self.assertEqual(https_err.exception.code, 'https_required')
            with patch.dict(os.environ, {'CM_YTMUSIC_PLAYBACK': '0'}):
                self.assertEqual(self.operation('playback.resolve', {'id': VIDEO_ID}, token, provider='ytmusic')[0], 404)
                self.assertNotIn('playback.resolve', {row['id'] for row in service.descriptor(ORIGIN)['platforms']['ytmusic']})

    def test_media_relay_get_head_range_expiry_and_ssrf_guard(self):
        uid = cm_db.create_user('yt-media', 'fixture-pass', 'YTM')
        token = 't' * 32
        yt._tickets[token] = yt.Ticket(uid, yt.time.monotonic() + 60, 'audio/webm', url=STREAM_URL)

        def make_handler(method='GET', requested=''):
            h = harness._Handler(method, '/ytmusic/media/' + token, token='must-not-forward')
            h.headers['Cookie'] = 'must-not-forward'
            if requested:
                h.headers['Range'] = requested
            headers = {}
            h.send_header = headers.__setitem__
            return h, headers

        def open_upstream(req, timeout):
            self.assertIsNone(req.get_header('Authorization'))
            self.assertIsNone(req.get_header('Cookie'))
            if req.get_header('Range') == 'bytes=1-4':
                return Reply(b'1234', 206, {'Content-Type': 'audio/webm', 'Content-Length': '4', 'Content-Range': 'bytes 1-4/10'})
            return Reply(b'0123456789', 200, {'Content-Type': 'audio/webm', 'Content-Length': '10'})

        with patch.dict(os.environ, self._config), \
             patch.object(socket, 'getaddrinfo', return_value=[(socket.AF_INET, socket.SOCK_STREAM, 6, '', ('142.250.72.10', 443))]), \
             patch.object(yt._opener, 'open', side_effect=open_upstream):
            req, hdr = make_handler('GET')
            yt.stream(req, token)
            self.assertEqual((req.status, req.wfile.getvalue(), hdr['Cache-Control']), (200, b'0123456789', 'no-store'))
            req, hdr = make_handler('GET', 'bytes=1-4')
            yt.stream(req, token)
            self.assertEqual((req.status, req.wfile.getvalue(), hdr['Content-Range']), (206, b'1234', 'bytes 1-4/10'))
            req, _ = make_handler('HEAD')
            yt.stream(req, token)
            self.assertEqual(req.wfile.getvalue(), b'')
            req, _ = make_handler('GET', 'bytes=0-1,3-4')
            with self.assertRaises(yt.Error) as bad_range:
                yt.stream(req, token)
            self.assertEqual(bad_range.exception.status, 416)
            yt._tickets[token].expires = 0
            req, _ = make_handler('GET')
            with self.assertRaises(yt.Error) as expired:
                yt.stream(req, token)
            self.assertEqual((expired.exception.status, expired.exception.code), (410, 'ytmusic_media_expired'))

        # SSRF guard blocks private IPs and non-googlevideo hosts.
        with patch.object(socket, 'getaddrinfo', return_value=[(socket.AF_INET, socket.SOCK_STREAM, 6, '', ('127.0.0.1', 443))]):
            self.assertFalse(yt._address_ok(STREAM_URL))
        self.assertFalse(yt._address_ok('https://evil.example.com/audio'))


if __name__ == '__main__':
    unittest.main()
