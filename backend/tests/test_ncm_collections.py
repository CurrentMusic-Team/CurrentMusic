"""NetEase collection operations against temporary accounts and mocked upstreams."""
import io
import json
import time
import unittest
import sys
from pathlib import Path
from unittest import mock
from urllib.parse import urlencode

sys.path.insert(0, str(Path(__file__).resolve().parents[1]))

import cm_db
import cm_ncm
import cm_ncm_collections as collections
import cm_ncm_gateway
import cm_server
import test_password_reset as harness


class NcmCollectionsTests(unittest.TestCase):
    setUp = harness.TestPasswordReset.setUp
    _cleanup = harness.TestPasswordReset._cleanup
    call = harness.TestPasswordReset.call

    def user(self, name='collection-fixture', upstream_uid=42):
        uid = cm_db.create_user(name, 'fixture-password', 'Fixture')
        cm_db.save_binding(uid, 'personal-fixture-cookie', upstream_uid)
        return uid, cm_db.issue_token(uid)

    def mutate(self, token, kind='album', on=True, ident='7', **extra):
        return self.call('POST', '/ncmbind/collection', {
            'type': kind, 'id': ident, 'collected': on, 'confirm': 1, **extra,
        }, token=token)

    def state(self, token, kind='album', ident='7'):
        return self.call('GET', '/ncmbind/collection?' + urlencode({'type': kind, 'id': ident}), token=token)

    @staticmethod
    def response(kind, on):
        fields = collections.COLLECTIONS[kind][2]
        result = on
        for key in reversed(fields):
            result = {key: result}
        return {'code': 200, **result}

    def test_every_supported_collection_reads_and_writes_personal_uncached_post(self):
        _, token = self.user()
        requests = []
        def upstream(request, timeout):
            self.assertEqual(request.get_method(), 'POST')
            self.assertEqual(request.get_header('X-apicache-bypass'), '1')
            self.assertNotIn('cookie', request.full_url)
            body = json.loads(request.data)
            self.assertEqual(body.pop('cookie'), 'personal-fixture-cookie; os=pc')
            path = request.full_url.removeprefix(cm_ncm.BASE)
            requests.append((path, body))
            for kind, spec in collections.COLLECTIONS.items():
                if path == spec[0]:
                    return io.BytesIO(json.dumps(self.response(kind, False)).encode())
            return io.BytesIO(b'{"code":200}')
        with mock.patch.object(cm_ncm.urllib.request, 'urlopen', side_effect=upstream):
            for kind, spec in collections.COLLECTIONS.items():
                with self.subTest(kind=kind):
                    self.assertFalse(self.state(token, kind)[1]['collected'])
                    self.assertTrue(self.mutate(token, kind)[1]['collected'])
                    self.assertEqual(requests[-1], (spec[3], {spec[4]: 7, 't': 1, 'realIP': '10.0.0.1'}))
                    self.assertTrue(self.state(token, kind)[1]['collected'])
                    self.assertEqual(self.mutate(token, kind, False)[0], 200)

    def test_authentication_confirmation_and_boolean_validation(self):
        uid, token = self.user()
        unbound = cm_db.issue_token(cm_db.create_user('unbound-fixture', 'fixture-password', 'Fixture'))
        with mock.patch.object(cm_ncm, 'post_json') as upstream:
            self.assertEqual(self.state('')[0], 401)
            self.assertEqual(self.state(unbound)[0], 401)
            for values in ({'confirm': 0}, {'collected': 'false'}, {'type': []}, {'id': 0}, {'type': 'unknown'}):
                self.assertEqual(self.mutate(token, **values)[0] if 'type' not in values and 'id' not in values else
                                 self.call('POST', '/ncmbind/collection', {'type': 'album', 'id': 7,
                                           'collected': True, 'confirm': 1, **values}, token=token)[0], 400)
            upstream.assert_not_called()

    def test_business_failures_never_create_successful_intents(self):
        uid, token = self.user()
        for code, status in [(301, 401), (401, 401), (403, 403), (429, 429), (500, 502), (503, 503)]:
            with self.subTest(code=code), mock.patch.object(cm_ncm, 'post_json', return_value={'code': code}):
                actual, data = self.mutate(token)
                self.assertEqual(actual, status)
                if code in (301, 401):
                    self.assertIn('绑定', data['error'])
                self.assertIsNone(cm_db.cache_get(collections._key(uid, cm_db.get_binding(uid), 'album', '7')))
        with mock.patch.object(cm_ncm, 'post_json', return_value={'code': 200, 'body': {'code': 500}}):
            self.assertEqual(self.mutate(token)[0], 502)

    def test_intent_survives_repeated_stale_reads_and_then_converges(self):
        uid, token = self.user()
        with mock.patch.object(cm_ncm, 'post_json', return_value={'code': 200}):
            self.assertEqual(self.mutate(token)[0], 200)
        key = collections._key(uid, cm_db.get_binding(uid), 'album', '7')
        with mock.patch.object(cm_ncm, 'post_json', return_value=self.response('album', False)):
            for _ in range(3):
                data = self.state(token)[1]
                self.assertTrue(data['collected'])
                self.assertTrue(data['pending'])
                self.assertIsNotNone(cm_db.cache_get(key))
        with mock.patch.object(cm_ncm, 'post_json', return_value=self.response('album', True)):
            self.assertFalse(self.state(token)[1]['pending'])
            self.assertIsNone(cm_db.cache_get(key))

    def test_expired_intents_and_rebound_accounts_cannot_leak_state(self):
        uid, token = self.user()
        with mock.patch.object(cm_ncm, 'post_json', return_value={'code': 200}):
            self.mutate(token)
        old_binding = cm_db.get_binding(uid)
        key = collections._key(uid, old_binding, 'album', '7')
        intent = json.loads(cm_db.cache_get(key)); intent['at'] = time.time() - 121
        cm_db.cache_set(key, json.dumps(intent), 120)
        with mock.patch.object(cm_ncm, 'post_json', return_value=self.response('album', False)):
            self.assertFalse(self.state(token)[1]['collected'])
            collections.remember(uid, old_binding, 'album', '7', True)
            cm_db.save_binding(uid, 'other-personal-fixture', 43)
            self.assertFalse(self.state(token)[1]['collected'])

    def test_state_errors_do_not_become_false_or_hide_expired_login(self):
        _, token = self.user()
        with mock.patch.object(cm_ncm, 'post_json', return_value={'code': 200}):
            self.assertEqual(self.state(token)[0], 502)
            self.mutate(token)
        with mock.patch.object(cm_ncm, 'post_json', return_value={'code': 301}):
            self.assertEqual(self.state(token)[0], 401)

    def test_followed_artist_overlay_is_not_written_into_truth_cache(self):
        uid, token = self.user()
        with mock.patch.object(cm_ncm, 'post_json', return_value={'code': 200}):
            self.assertEqual(self.call('POST', '/artists/7/follow', {'on': True, 'name': 'Fixture'}, token=token)[0], 200)
        empty = {'artists': [], 'count': 0, 'hasMore': False}
        with mock.patch.object(cm_ncm, 'artist_sublist', return_value=empty):
            first = self.call('GET', '/artists/followed', token=token)[1]
        for _ in range(3):
            self.assertEqual(self.call('GET', '/artists/followed', token=token)[1], first)
        self.assertEqual(first['artists'][0]['artist_id'], 7)
        key = collections._prefix(uid, cm_db.get_binding(uid), 'artist') + 'list'
        self.assertEqual(json.loads(cm_db.cache_get(key))['artists'], [])
        cm_db.save_binding(uid, 'other-personal-fixture', 43)
        with mock.patch.object(cm_ncm, 'artist_sublist', return_value={'artists': [], 'count': 0, 'hasMore': False}):
            self.assertEqual(self.call('GET', '/artists/followed', token=token)[1]['artists'], [])

    def test_legacy_get_and_new_post_collection_writes_bypass_cache(self):
        _, token = self.user()
        with mock.patch.object(cm_ncm, 'post_json', return_value={'code': 200}) as upstream:
            self.assertEqual(self.call('GET', '/ncm/playlist/subscribe?id=7&t=1&confirm=1', token=token)[0], 200)
            self.assertEqual(upstream.call_args.args[1]['t'], 1)
            self.assertEqual(upstream.call_args.kwargs['real_ip'], '10.0.0.1')
            self.assertEqual(self.call('POST', '/ncm/album/sub', {'id': 7, 't': 0, 'confirm': 1,
                                                               'cookie': 'attacker', 'realIP': '8.8.8.8'}, token=token)[0], 200)
            self.assertNotIn('cookie', upstream.call_args.args[1])
            self.assertNotEqual(upstream.call_args.kwargs['cookie'], 'attacker')
            self.assertEqual(upstream.call_args.kwargs['real_ip'], '10.0.0.1')
            self.assertEqual(self.call('POST', '/ncm/album/sub', {'id': 7, 't': 1}, token=token)[0], 400)

    def test_public_dynamic_fields_are_stripped_even_from_old_cached_payloads(self):
        key = cm_ncm_gateway.cache_key('/album/detail/dynamic', {'id': '7'})
        cm_db.cache_set(key, json.dumps({'code': 200, 'isSub': True, 'subTime': 10, 'subCount': 99}), 600)
        status, data = self.call('GET', '/ncm/album/detail/dynamic?id=7')
        self.assertEqual((status, data), (200, {'code': 200, 'subCount': 99}))

    def test_expired_account_collection_lists_return_errors_instead_of_empty_lists(self):
        _, token = self.user()
        with mock.patch.object(cm_ncm, 'call', return_value={'code': 301}):
            for path in collections.READS:
                with self.subTest(path=path):
                    status, data = self.call('GET', '/ncm' + path, token=token)
                    self.assertEqual(status, 401)
                    self.assertIn('绑定', data['error'])

    def test_native_player_and_legacy_hearts_share_pending_state(self):
        _, token = self.user()
        track = {'provider': 'netease', 'id': '7'}
        status_url = '/library/v2/favorites/status?platform=netease&source=native'
        write_url = '/library/v2/favorites?platform=netease&source=native'
        with mock.patch.object(cm_ncm, 'call', return_value={'code': 200, 'ids': []}), \
                mock.patch.object(cm_ncm, 'post_json', return_value={'code': 200}) as upstream:
            for on in (True, False, True):
                self.assertEqual(self.call('PUT', write_url, {'track': track, 'selected': on}, token=token),
                                 (200, {'selected': on}))
                self.assertEqual(self.call('POST', status_url, {'tracks': [track]}, token=token)[1]['selected'],
                                 [track] if on else [])
                self.assertEqual(self.call('GET', '/ncmbind/likelist?refresh=1', token=token)[1]['ids'],
                                 [7] if on else [])
            self.assertEqual(upstream.call_count, 3)
            self.assertEqual(upstream.call_args.kwargs["real_ip"], "10.0.0.1")

    def test_favorites_status_caches_likelist_and_falls_back_on_405(self):
        import urllib.error
        _, token = self.user()
        track = {'provider': 'netease', 'id': '7'}
        status_url = '/library/v2/favorites/status?platform=netease&source=native'
        write_url = '/library/v2/favorites?platform=netease&source=native'
        with mock.patch.object(cm_ncm, 'call', return_value={'code': 200, 'ids': [7]}) as likelist_call:
            self.assertEqual(self.call('POST', status_url, {'tracks': [track]}, token=token)[1]['selected'], [track])
            self.assertEqual(self.call('POST', status_url, {'tracks': [track]}, token=token)[1]['selected'], [track])
            self.assertEqual(likelist_call.call_count, 1)

        with mock.patch.object(cm_ncm, 'post_json', return_value={'code': 200}):
            self.assertEqual(self.call('PUT', write_url, {'track': track, 'selected': False}, token=token),
                             (200, {'selected': False}))
        # Simulated 405 rate limit on refresh=1 falls back to stale cache + pending intent (not 502)
        rate_err = cm_ncm.NcmError('网易云请求失败：操作频繁，请稍候再试', status_code=405)
        with mock.patch.object(cm_ncm, 'likelist', side_effect=rate_err):
            status, data = self.call('GET', '/ncmbind/likelist?refresh=1', token=token)
            self.assertEqual((status, data['ids']), (200, []))

        # cm_ncm.call does not retry HTTP 405 and propagates status_code=405
        req_url = cm_ncm.BASE + '/likelist?uid=42'
        err_405 = urllib.error.HTTPError(
            req_url, 405, 'Method Not Allowed', {},
            io.BytesIO('{"code":405,"msg":"操作频繁，请稍候再试"}'.encode('utf-8')),
        )
        with mock.patch.object(cm_ncm.urllib.request, 'urlopen', side_effect=err_405) as urlopen_mock:
            with self.assertRaises(cm_ncm.NcmError) as ctx:
                cm_ncm.call('/likelist', {'uid': 42}, cookie='c', retries=2)
            self.assertEqual(urlopen_mock.call_count, 1)
            self.assertEqual(ctx.exception.status_code, 405)

        # set_favorite maps upstream 405/429 to HTTP 429 rather than 502, and does not block on precheck errors
        with mock.patch.object(cm_ncm, 'likelist', side_effect=rate_err), \
             mock.patch.object(cm_ncm, 'post_json', return_value={'code': 200}):
            self.assertEqual(self.call('PUT', write_url, {'track': track, 'selected': True}, token=token),
                             (200, {'selected': True}))
        with mock.patch.object(cm_ncm, 'set_song_like', side_effect=rate_err):
            status, data = self.call('PUT', write_url, {'track': track, 'selected': False}, token=token)
            self.assertEqual((status, data['code']), (429, 'rate_limited'))


if __name__ == '__main__':
    unittest.main()
