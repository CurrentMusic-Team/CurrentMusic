"""Contracts for the three provider imports with a temporary CurrentMusic database."""

from concurrent.futures import ThreadPoolExecutor
from email.message import Message
import json
from threading import Barrier
from unittest.mock import patch
from uuid import uuid4
import unittest

import test_password_reset as harness

import cm_db
import cm_kugou_account
import cm_kugou_catalog
import cm_ncm
import cm_qq
import cm_server


SESSION = 'a' * 64
KUGOU_ID = 'collection_3_1863870844_4_0'
QQ_URL = 'https://i2.y.qq.com/a/playlist/72'
NCM_URL = 'https://music.163.com/#/playlist?id=71'
KG_URL = 'https://activity.kugou.com/share/v-a00a45b0/index.html?global_specialid=' + KUGOU_ID
IMPORT_PATH = 'playlists/import'


class PlaylistImportTests(unittest.TestCase):
    setUp = harness.TestPasswordReset.setUp
    _cleanup = harness.TestPasswordReset._cleanup

    def user(self, name):
        uid = cm_db.create_user(name, 'tester-password', name)
        return uid, cm_db.issue_token(uid)

    def api(self, method, path, token='', body=None, session=None):
        request = harness._Handler(method, '/library/v2/' + path, body=body, token=token)
        headers = Message()
        for name, value in request.headers.items():
            headers[name] = value
        if session is not None:
            headers['X-QQ-Session'] = session
        request.headers = headers
        request.headers['Host'] = 'provider.example.test'
        response_headers = {}
        request.send_header = response_headers.__setitem__
        cm_server.Handler._dispatch(request, method)
        return request.status, json.loads(request.wfile.getvalue()), response_headers

    @staticmethod
    def netease(owned=False, privacy=0):
        def request(path, query, **kwargs):
            assert bool(kwargs.get('cookie')) == owned
            if not owned:
                assert kwargs.get('with_cookie') is False
            if path == '/user/playlist':
                return {'code': 200, 'playlist': [{'id': 71, 'name': 'Netease source', 'trackCount': 3}], 'more': False}
            if path == '/playlist/detail':
                return {'code': 200, 'playlist': {'id': 71, 'privacy': privacy, 'name': '网易云来源',
                        'description': '简介', 'coverImgUrl': 'https://example.test/cover',
                        'trackCount': 3, 'trackIds': [{'id': 42}, {'id': 21}, {'id': 42}],
                        'tracks': [{'id': 42, 'name': 'Netease 42'}]}}
            assert path == '/song/detail'
            assert query['ids'] == '42,21'
            return {'code': 200, 'songs': [{'id': 21, 'name': 'Netease 21'}]}
        return request

    def test_netease_account_public_and_legacy_snapshot(self):
        uid, token = self.user('netease-import')
        cm_db.save_binding(uid, 'MUSIC_U=fixture-own', ncm_uid=999)
        with patch.object(cm_ncm, 'call', side_effect=self.netease(owned=True, privacy=10)):
            result = self.api('GET', IMPORT_PATH + '/sources?provider=netease', token)
            self.assertEqual(result[1]['items'][0]['sourceId'], 'netease:71')
            res = self.api('POST', IMPORT_PATH, token, {'sourceId': 'netease:71', 'requestId': str(uuid4())})
        self.assertEqual(res[0], 200)
        private = res[1]['resource']
        self.assertEqual((private['name'], private['description'], private['artwork'], private['trackCount'], private['shared']),
                         ('网易云来源', '简介', 'https://example.test/cover', 2, False))
        page = self.api('GET', 'playlists/' + private['id'], cm_db.issue_token(uid))[1]
        self.assertEqual([item['id'] for item in page['tracks']], ['42', '21'])
        self.assertEqual(self.api('GET', 'playlists/' + private['id'], self.user('other-import')[1])[0], 404)

        with patch.object(cm_ncm, 'call', side_effect=self.netease()):
            self.assertEqual(self.api('POST', IMPORT_PATH, token, {'url': NCM_URL, 'requestId': str(uuid4())})[0], 200)
        with patch.object(cm_ncm, 'call', side_effect=self.netease(privacy=10)):
            self.assertEqual(self.api('POST', IMPORT_PATH, token, {'url': NCM_URL, 'requestId': str(uuid4())})[0], 404)
        snapshot = cm_db.create_playlist(uid, 'Legacy snapshot', source='ncm', ncm_pl_id=99)
        cm_db.playlist_add_tracks(snapshot, [42])
        self.assertEqual(self.api('POST', IMPORT_PATH, token, {'snapshotId': snapshot})[0], 200)

    @staticmethod
    def kugou_song(index):
        return {'name': f'曲目 {index}', 'hash': f'{index:032x}', 'mixsongid': index, 'timelen': 1000}

    def test_kugou_personal_and_link_complete_pages(self):
        _, token = self.user('kugou-import')
        count = 630

        def songs(page, size):
            start = (page - 1) * size
            return [self.kugou_song(index) for index in range(start + 1, min(count, start + size) + 1)]

        def account_request(cookie, path, args, payload=None):
            self.assertEqual(cookie, 'kugou-account-fixture')
            self.assertIsNone(payload)
            if path == '/user/playlist':
                return {'status': 1, 'data': {'info': [{'listid': 73, 'name': '酷狗账号', 'count': count}]}}
            self.assertEqual(path, '/playlist/track/all/new')
            return {'status': 1, 'data': {'count': count, 'list_ver': 10,
                                           'info': songs(args['page'], args['pagesize'])}}

        with (patch.object(cm_kugou_account, '_load', return_value='kugou-account-fixture'),
              patch.object(cm_kugou_account, '_account_request', side_effect=account_request)):
            status, listed, _ = self.api('GET', IMPORT_PATH + '/sources?provider=kugou', token)
            self.assertEqual((status, listed['items'][0]['sourceId']), (200, 'kugou:73'))
            status, data, _ = self.api('POST', IMPORT_PATH, token, {'sourceId': 'kugou:73', 'requestId': str(uuid4())})
            self.assertEqual(status, 200)
            self.assertEqual(data['resource']['trackCount'], count)
        tail = self.api('GET', 'playlists/' + data['resource']['id'] + '?offset=600', token)[1]
        self.assertEqual((tail['tracks'][0]['provider'], tail['tracks'][-1]['name']), ('kugou', '曲目 630'))
        self.assertIsNone(tail['nextOffset'])

        def catalog(path, args):
            if path == '/playlist/detail':
                return {'status': 1, 'data': [{'global_collection_id': KUGOU_ID, 'is_pri': 0, 'name': '公开歌单'}]}
            tracks = songs(args['page'], args['pagesize'])
            if args['page'] == 2:
                tracks[0] = {'fileid': 101, 'shield': 1}
            return {'status': 1, 'data': {'count': count, 'songs': tracks}}

        body = {'url': KG_URL, 'requestId': str(uuid4())}
        with patch.object(cm_kugou_catalog, '_read', side_effect=catalog):
            status, data, _ = self.api('POST', IMPORT_PATH, token, body)
        self.assertEqual(status, 200)
        self.assertEqual((data['resource']['trackCount'], data['skippedCount']), (count - 1, 1))
        self.assertEqual(self.api('POST', IMPORT_PATH, token, body)[1], data)

    @staticmethod
    def qq_song(mid):
        return {'mid': mid, 'name': 'QQ ' + mid, 'interval': 100, 'singer': []}

    def test_qq_session_public_visibility_and_mixed_track_edits(self):
        uid, token = self.user('qq-import')
        _, outsider = self.user('qq-import-other')
        cm_db.claim_qq_session(cm_qq._digest(SESSION), uid)
        cm_db.upsert_song({'ncm_id': 42, 'name': '网易云 42'})

        def upstream(method, path, query, session=None):
            if path == '/user/playlist':
                self.assertEqual(session, SESSION)
                if query.get('favoriteOffset'):
                    return 200, {'code': 200, 'playlist': [{'tid': 74, 'name': '收藏歌单', 'songnum': 2}], 'more': False}, {}
                return 200, {'code': 200, 'playlist': [{'tid': 72, 'dirName': '自建歌单', 'dirId': 201, 'songNum': 2}],
                             'more': True, 'nextFavoriteOffset': 1000}, {}
            if path == '/user/playlist-detail':
                self.assertEqual(session, SESSION)
                return 200, {'code': 200, 'songs': [self.qq_song('42'), self.qq_song('MID2')], 'total': 2, 'more': False}, {}
            if query['disstid'] == '74':
                self.assertEqual(session, SESSION)
                return 200, {'response': {'code': 0, 'cdlist': [
                    {'dir_show': 1, 'disstid': 74, 'dissname': '收藏歌单', 'total_song_num': 2,
                     'songlist': [self.qq_song('42'), self.qq_song('MID2')]}
                ]}}, {}
            self.assertIsNone(session)
            return 200, {'response': {'code': 0, 'cdlist': [
                {'dir_show': 1, 'disstid': 72, 'dissname': '公开来源', 'total_song_num': 2,
                 'songlist': [self.qq_song('42')]}
            ]}}, {}

        with patch.object(cm_qq, 'call', side_effect=upstream) as call:
            path = IMPORT_PATH + '/sources?provider=qqmusic&limit=1'
            self.assertEqual(self.api('GET', path, outsider, session=SESSION)[0], 403)
            self.assertFalse(call.called)
            first = self.api('GET', path, token, session=SESSION)
            self.assertEqual((first[1]['items'][0]['sourceId'], first[1]['nextOffset']), ('qqmusic:72', 1))
            second = self.api('GET', path + '&offset=1', token, session=SESSION)
            self.assertEqual((second[1]['items'][0]['sourceId'], second[1]['nextOffset']), ('qqmusic:74', None))
            subscribed = self.api('POST', IMPORT_PATH, token, {
                'sourceId': 'qqmusic:74', 'requestId': str(uuid4()),
            }, session=SESSION)
            self.assertEqual(subscribed[1]['resource']['trackCount'], 2)
            status, data, _ = self.api('POST', IMPORT_PATH, token, {
                'sourceId': 'qqmusic:72', 'requestId': str(uuid4()),
            }, session=SESSION)
            self.assertEqual(status, 200)
            resource = data['resource']
            self.assertEqual(resource['trackCount'], 2)
            link_body = {'url': QQ_URL, 'requestId': str(uuid4())}
            self.assertEqual(self.api('POST', IMPORT_PATH, token, link_body)[1]['code'], 'binding_required')
            self.assertEqual(self.api('POST', IMPORT_PATH, token, link_body, session=SESSION)[0], 200)

        with patch.object(cm_qq, 'call', return_value=(401, {}, {})):
            self.assertEqual(self.api('GET', path, token, session=SESSION)[1]['code'], 'binding_required')
        hidden = {'response': {'code': 0, 'cdlist': [{'dir_show': 2, 'disstid': 72}]}}
        with patch.object(cm_qq, 'call', return_value=(200, hidden, {})):
            self.assertEqual(self.api('POST', IMPORT_PATH, token, {'url': QQ_URL, 'requestId': str(uuid4())})[0], 404)

        path = 'playlists/' + resource['id']
        ncm, qq, qq2 = ({'provider': 'netease', 'id': '42'}, {'provider': 'qqmusic', 'id': '42'},
                        {'provider': 'qqmusic', 'id': 'MID2'})
        _, data, _ = self.api('POST', path + '/tracks', token, {'version': resource['version'], 'tracks': [ncm]})
        _, data, _ = self.api('PUT', path + '/order', token, {'version': data['resource']['version'], 'tracks': [ncm, qq, qq2]})
        page = self.api('GET', path, token)[1]
        self.assertEqual([(row['provider'], row['id']) for row in page['tracks']],
                         [('netease', '42'), ('qqmusic', '42'), ('qqmusic', 'MID2')])
        self.assertEqual(self.api('DELETE', path + '/tracks', token, {
            'version': data['resource']['version'], 'tracks': [qq],
        })[0], 200)
        self.assertEqual([row['provider'] for row in self.api('GET', path, token)[1]['tracks']], ['netease', 'qqmusic'])

    def test_conflicts_failures_and_concurrent_retries_are_atomic(self):
        _, token = self.user('retry-import')
        body = {'url': NCM_URL, 'requestId': str(uuid4())}
        self.assertEqual(self.api('POST', IMPORT_PATH, '', body)[2]['Cache-Control'], 'no-store')
        for url in ('https://music.163.com.evil.test/playlist?id=71', 'https://music.163.com/playlist?id=71&id=72',
                    'https://music.163.com@127.0.0.1/playlist?id=71'):
            self.assertEqual(self.api('POST', IMPORT_PATH, token, {**body, 'url': url})[1]['code'], 'unsupported_playlist_url')

        for count, code in ((1001, 'playlist_too_large'), (3, 'upstream_incomplete')):
            with patch.object(cm_ncm, 'call', return_value={'code': 200, 'playlist': {
                'id': 71, 'privacy': 0, 'trackCount': count, 'trackIds': [],
            }}):
                self.assertEqual(self.api('POST', IMPORT_PATH, token, body)[1]['code'], code)
        non_fav = [row for row in self.api('GET', 'playlists?platform=netease', token)[1]['items'] if not row.get('isFavorites')]
        self.assertEqual(non_fav, [])

        wait = Barrier(2)
        ncm = self.netease()

        def fixture(path, query, **kwargs):
            if path == '/playlist/detail':
                wait.wait(timeout=3)
            return ncm(path, query, **kwargs)

        def submit():
            status, data, _ = self.api('POST', IMPORT_PATH, token, body)
            self.assertEqual(status, 200)
            return data['resource']['id']

        with patch.object(cm_ncm, 'call', side_effect=fixture), ThreadPoolExecutor(2) as pool:
            first, second = pool.submit(submit), pool.submit(submit)
            self.assertEqual(first.result(), second.result())
        self.assertEqual(submit(), first.result())
        self.assertEqual(self.api('POST', IMPORT_PATH, token, {**body, 'url': QQ_URL})[1]['code'], 'import_request_conflict')
        with patch.object(cm_ncm, 'call', side_effect=ncm):
            another = self.api('POST', IMPORT_PATH, token, {**body, 'requestId': str(uuid4())})
        self.assertNotEqual(another[1]['resource']['id'], first.result())
