"""CurrentTV isolation, contract, HLS rewriting and media forwarding regressions."""
import hashlib
import io
import json
import os
import unittest
from unittest.mock import patch
from urllib.error import HTTPError
from urllib.parse import parse_qs, quote, urlsplit

import test_password_reset as harness
import cm_currenttv as tv
import cm_db
import cm_music_service as service
import test_music_service as contract


CONFIG = {'CM_CURRENTTV_BASE': 'http://127.0.0.1:3020', 'CM_CURRENTTV_PLAYBACK': '1'}
SOURCE = {'key': 'env_0', 'name': 'Fixture source', 'url': 'https://catalog.example.test/vod'}
SOURCE_ID = 's' + hashlib.sha256(SOURCE['url'].encode()).hexdigest()[:16]
ID = SOURCE_ID + ':42'
MEDIA = 'https://video.example.test/show/index.m3u8?sign=fixture'
ORIGIN = 'https://provider.example.test'
INFO = {'episodes': [MEDIA, 'https://video.example.test/show/two.m3u8'],
        'videoInfo': {'title': 'Fixture series', 'cover': 'https://image.example.test/cover.jpg', 'desc': 'Summary'}}


class Reply(io.BytesIO):
    def __init__(self, data, status=200, headers=None):
        super().__init__(data)
        self.status = status
        self.headers = headers or {'Content-Type': 'application/json'}


class CurrentTVTests(unittest.TestCase):
    setUp = contract.MusicServiceTests.setUp
    _cleanup = contract.MusicServiceTests._cleanup
    call = contract.MusicServiceTests.call
    account = contract.MusicServiceTests.account
    operation = contract.MusicServiceTests.operation

    def tearDown(self):
        tv._cache.clear()
        tv._tickets.clear()

    def upstream(self, path, params=None, payload=None):
        if path == '/api/status':
            return {'verified': True, 'defaultSources': [SOURCE, {**SOURCE, 'key': 'adult', 'url': 'https://adult.example.test', 'isAdult': True}]}
        if path == '/api/search':
            self.assertEqual(payload['sources'], [SOURCE])
            self.assertIs(payload['filterAdult'], True)
            return {'list': [{'sourceKey': 'env_0', 'sourceName': 'Fixture source', 'vodId': str(i), 'name': 'Fixture series',
                              'sourceUrl': SOURCE['url'], 'pic': 'https://image.example.test/cover.jpg'} for i in range(42, 45)],
                    'failures': []}
        if path == '/api/detail':
            self.assertEqual(params['id'], '42')
            self.assertEqual(json.loads(params['source']), SOURCE)
            return INFO
        raise AssertionError(path)

    def test_disabled_instance_and_loopback_only_configuration(self):
        with patch.dict(os.environ, {'CM_CURRENTTV_BASE': ''}):
            self.assertEqual(tv.capabilities()['operations'], [])
            self.assertNotIn('currenttv', service.descriptor(ORIGIN)['platforms'])
            self.assertEqual(self.call('POST', '/currenttv/v1/catalog.sources', {})[0], 404)
        for address in ['https://public.example.test', 'http://localhost:3020', 'http://127.0.0.1:65536', 'http://127.0.0.1:3020/private']:
            with patch.dict(os.environ, {'CM_CURRENTTV_BASE': address}):
                self.assertEqual(tv.base(), '')

    def test_sources_search_paging_and_detail_preserve_video_semantics(self):
        with patch.dict(os.environ, CONFIG), patch.object(tv, '_call', side_effect=self.upstream) as upstream:
            sources = tv.sources()
            self.assertEqual(sources['items'], [{'id': SOURCE_ID, 'name': 'Fixture source', 'kind': 'source', 'provider': 'currenttv'}])
            status, result = self.operation('catalog.search', {'query': 'Fixture', 'limit': 2}, provider='currenttv')
            self.assertEqual((status, result['total'], result['nextOffset']), (200, 3, 2))
            self.assertEqual(result['items'][0]['id'], ID)
            self.assertEqual(result['items'][0]['kind'], 'video')
            self.assertNotIn('sourceUrl', json.dumps(result))
            self.assertNotIn(SOURCE['url'], json.dumps(result))
            page = tv.search({'query': 'Fixture', 'offset': 2, 'limit': 2})
            self.assertEqual((len(page['items']), page['nextOffset']), (1, None))
            self.assertEqual(sum(c.args[0] == '/api/search' for c in upstream.call_args_list), 1)
            status, details, headers = self.call('POST', '/currenttv/v1/catalog.video', {'id': ID})
            self.assertEqual((status, headers['Cache-Control']), (200, 'no-store'))
            self.assertEqual((details['resource']['name'], len(details['episodes'])), ('Fixture series', 2))
            self.assertEqual(details['episodes'][0], {'id': '1', 'index': 1, 'name': '第 1 集', 'available': True})
            self.assertNotIn(MEDIA, json.dumps(details))

    def test_arbitrary_urls_invalid_ids_and_paging_are_rejected(self):
        with patch.dict(os.environ, CONFIG), patch.object(tv, '_call', side_effect=self.upstream):
            for data in [{'query': 'x', 'sources': ['unknown']}, {'query': 'x', 'sources': [SOURCE]},
                         {'query': 'x', 'limit': True}, {'query': 'x', 'offset': -1}, {'query': 'x', 'kind': 'song'},
                         {'query': ''}, {'query': 'x\nsecret'}, {'query': 'x', 'sourceUrl': 'http://127.0.0.1'}]:
                with self.subTest(data=data):
                    self.assertEqual(self.call('POST', '/currenttv/v1/catalog.search', data)[0], 400)
            self.assertEqual(self.call('POST', '/currenttv/v1/catalog.video', {'id': 'http://localhost'})[0], 400)
            self.assertEqual(self.call('POST', '/currenttv/v1/catalog.video', {'id': 's0000000000000000:42'})[0], 404)

    def test_playback_requires_user_scope_enabled_instance_and_https(self):
        uid, token = self.account('openid music.play')
        with patch.dict(os.environ, CONFIG), patch.object(tv, '_call', side_effect=self.upstream):
            profile = service.descriptor(ORIGIN)
            operations = {row['id']: row for row in profile['platforms']['currenttv']}
            self.assertEqual(operations['catalog.search']['kinds'], ['video'])
            self.assertIn('playback.video', operations)
            self.assertEqual(self.call('POST', '/currenttv/v1/playback.video', {'id': ID})[0], 401)
            self.assertEqual(self.operation('playback.video', {'id': ID}, cm_db.issue_token(uid), provider='currenttv')[0], 401)
            status, result = self.operation('playback.video', {'id': ID, 'episode': 2}, token, provider='currenttv')
            self.assertEqual((status, result['format'], result['episode'], result['expiresIn']), (200, 'hls', 2, 7200))
            self.assertNotIn('example.test/show', result['url'])
            key = result['url'].split('/')[-2]
            self.assertEqual(tv._tickets[key].uid, uid)
            self.assertEqual(tv._tickets[key].targets, [INFO['episodes'][1]])
            with patch.object(tv.cm_kugou, 'authorized_user', return_value=False):
                self.assertEqual(self.call('POST', '/currenttv/v1/playback.video', {'id': ID}, cm_db.issue_token(uid))[0], 403)
                request = harness._Handler('GET', '/currenttv/media/' + key + '/0')
                with self.assertRaises(tv.Error) as restricted:
                    tv.stream(request, key, 0)
                self.assertEqual(restricted.exception.code, 'playback_denied')
            self.assertEqual(self.call('POST', '/currenttv/v1/playback.resolve', {'id': ID}, cm_db.issue_token(uid))[0], 200)
            self.assertEqual(self.call('POST', '/currenttv/v1/playback.video', {'id': ID, 'episode': 3}, cm_db.issue_token(uid))[0], 400)
            with self.assertRaises(tv.Error) as exc:
                tv.resolve({'id': ID}, uid, 'http://unsafe.example.test')
            self.assertEqual(exc.exception.code, 'https_required')
            with patch.dict(os.environ, {'CM_CURRENTTV_PLAYBACK': '0'}):
                self.assertEqual(self.operation('playback.video', {'id': ID}, token, provider='currenttv')[0], 404)
                self.assertNotIn('playback.video', {row['id'] for row in service.descriptor(ORIGIN)['platforms']['currenttv']})

    def test_upstream_failures_are_sanitized_and_not_empty_success(self):
        with patch.dict(os.environ, CONFIG), patch.object(tv._opener, 'open', side_effect=HTTPError('http://secret.invalid', 500, 'private', {}, None)):
            with self.assertRaises(tv.Error) as exc:
                tv._call('/api/search')
            self.assertEqual((exc.exception.status, exc.exception.code), (502, 'currenttv_upstream_error'))
            self.assertNotIn('secret', str(exc.exception))
        def failed(path, params=None, payload=None):
            if path == '/api/search':
                return {'list': [], 'failures': [{'sourceKey': 'env_0', 'error': 'secret URL', 'timedOut': True}]}
            return self.upstream(path, params, payload)
        with patch.dict(os.environ, CONFIG), patch.object(tv, '_call', side_effect=failed):
            self.assertEqual(self.call('POST', '/currenttv/v1/catalog.search', {'query': 'Fixture'})[0], 502)

    def test_hls_variants_keys_maps_and_segments_are_scoped_and_deduplicated(self):
        ticket = tv.Ticket(1, tv.time.monotonic() + 60, [MEDIA], {MEDIA: 0})
        playlist = '#EXTM3U\n#EXT-X-MEDIA:TYPE=AUDIO,URI="audio.m3u8"\n#EXT-X-KEY:METHOD=AES-128,URI="/api/proxy?url=' + quote('https://video.example.test/key') + '"\n#EXT-X-MAP:URI="init.mp4"\n#EXTINF:10,\n/api/proxy?url=' + quote('https://video.example.test/segment.ts') + '\n'
        with patch.dict(os.environ, CONFIG):
            result = tv._rewrite(playlist, ticket, 't' * 32, MEDIA)
            self.assertEqual(result.count(b'/cm/currenttv/media/'), 4)
            self.assertNotIn(b'/api/proxy', result)
            self.assertNotIn(b'example.test', result)
            self.assertEqual(tv._rewrite(playlist, ticket, 't' * 32, MEDIA), result)
            self.assertEqual(len(ticket.targets), 5)
            for uri in ['http://127.0.0.1/private', 'http://[::1]/', 'file:///etc/passwd', 'https://' + 'u' + ':' + 'p@public.example.test/key']:
                with self.assertRaises(tv.Error):
                    tv._rewrite('#EXTM3U\n' + uri, ticket, 't' * 32, MEDIA)
            with patch.object(tv, 'MAX_TARGETS', 1), self.assertRaises(tv.Error):
                tv._rewrite('#EXTM3U\nnew-segment.ts', ticket, 't' * 32, MEDIA)

    def test_media_get_head_range_expiry_and_input_isolation(self):
        uid = cm_db.create_user('tv-fixture', 'fixture-password', 'TV')
        token = 't' * 32
        target = 'https://video.example.test/segment.ts'
        tv._tickets[token] = tv.Ticket(uid, tv.time.monotonic() + 60, [target], {target: 0})
        def handler(method='GET', requested='bytes=2-5'):
            h = harness._Handler(method, '/currenttv/media/' + token + '/0', token='must-not-forward')
            h.headers['Cookie'] = 'must-not-forward'
            if requested:
                h.headers['Range'] = requested
            headers = {}
            h.send_header = headers.__setitem__
            return h, headers
        def media(request, timeout):
            self.assertIsNone(request.get_header('Authorization'))
            self.assertIsNone(request.get_header('Cookie'))
            self.assertEqual(parse_qs(urlsplit(request.full_url).query)['url'], [target])
            self.assertEqual(request.get_header('Range'), 'bytes=2-5')
            return Reply(b'2345', 206, {'Content-Type': 'video/mp2t', 'Content-Length': '4', 'Content-Range': 'bytes 2-5/10'})
        with patch.dict(os.environ, CONFIG), patch.object(tv._opener, 'open', side_effect=media):
            request, headers = handler()
            tv.stream(request, token, 0)
            self.assertEqual((request.status, request.wfile.getvalue()), (206, b'2345'))
            self.assertEqual(headers['Content-Range'], 'bytes 2-5/10')
            request, _ = handler('HEAD')
            tv.stream(request, token, 0)
            self.assertEqual(request.wfile.getvalue(), b'')
            request, _ = handler(requested='bytes=0-1,3-4')
            with self.assertRaises(tv.Error) as exc:
                tv.stream(request, token, 0)
            self.assertEqual(exc.exception.status, 416)
            tv._tickets[token].expires = 0
            with self.assertRaises(tv.Error) as exc:
                tv.stream(request, token, 0)
            self.assertEqual(exc.exception.status, 410)

    def test_media_playlist_is_rewritten_and_bounded(self):
        uid = cm_db.create_user('playlist-fixture', 'fixture-password', 'TV')
        token = 't' * 32
        tv._tickets[token] = tv.Ticket(uid, tv.time.monotonic() + 60, [MEDIA], {MEDIA: 0})
        h = harness._Handler('GET', '/currenttv/media/' + token + '/0')
        headers = {}
        h.send_header = headers.__setitem__
        with patch.dict(os.environ, CONFIG), patch.object(tv._opener, 'open', return_value=Reply(b'#EXTM3U\n/api/proxy?url=https%3A%2F%2Fvideo.example.test%2Fsegment.ts\n', headers={'Content-Type': 'application/vnd.apple.mpegurl'})):
            tv.stream(h, token, 0)
        self.assertIn(('/cm/currenttv/media/' + token + '/1').encode(), h.wfile.getvalue())
        self.assertEqual(int(headers['Content-Length']), len(h.wfile.getvalue()))
        self.assertEqual(headers['Cache-Control'], 'no-store')


if __name__ == '__main__':
    unittest.main()
