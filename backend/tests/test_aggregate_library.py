import unittest
from unittest.mock import patch
import test_music_service as harness

import cm_aggregate
import cm_db
import cm_kugou
import cm_kugou_account
import cm_kugou_library
from test_kugou import ID


class AggregateLibraryTests(unittest.TestCase):
    setUp = harness.MusicServiceTests.setUp
    _cleanup = harness.MusicServiceTests._cleanup
    call = harness.MusicServiceTests.call

    def user(self, name):
        uid = cm_db.create_user(name, 'tester-password', name)
        return uid, cm_db.issue_token(uid)

    def api(self, method, path, token='', body=None):
        return self.call(method, '/library/v2/' + path, body, token)

    def test_mixed_playlist_order_revisions_projections_and_sharing(self):
        uid, owner = self.user('aggregate-owner')
        _, outsider = self.user('aggregate-outsider')
        cm_db.upsert_song({'ncm_id': 42, 'name': 'NetEase recording'})
        cm_db.upsert_song({'ncm_id': 512, 'name': 'Second NetEase recording'})
        ncm, kugou, second = {'provider': 'netease', 'id': '42'}, {'provider': 'kugou', 'id': ID}, {'provider': 'netease', 'id': '512'}
        metadata = cm_kugou._track(ID, 'Fixture KuGou', 'Singer', '', '', 5000)
        self.assertEqual(self.api('GET', 'playlists?platform=kugou')[0], 401)
        with patch.object(cm_kugou, 'tracks', return_value=[metadata]):
            status, body, headers = self.api('POST', 'playlists?platform=kugou', owner,
                                             {'name': 'Mix', 'tracks': [ncm, kugou, second]})
        self.assertEqual((status, headers['Cache-Control']), (200, 'no-store'))
        pl = body['resource']
        pid = pl['id'].split(':')[1]
        path = 'playlists/' + pl['id']
        self.assertEqual(self.api('GET', path, outsider)[0], 404)
        self.assertEqual(self.call('GET', '/playlists/' + pid, bearer=outsider)[0], 404)
        self.assertEqual(self.api('GET', 'shared/' + pid)[0], 404)
        self.assertNotIn(pid, {str(row['id']) for row in cm_db.public_profile(uid)['playlists']})
        tracks = self.api('GET', path + '?limit=2', owner)[1]
        self.assertEqual(([t['provider'] for t in tracks['tracks']], tracks['nextOffset']), (['netease', 'kugou'], 2))
        version = pl['version']
        order = {'version': version, 'tracks': [second, kugou, ncm]}
        status, body, _ = self.api('PUT', path + '/order', owner, order)
        self.assertEqual(status, 200)
        self.assertEqual(cm_db.playlist_track_ids(int(pid)), [512, 42])
        self.assertEqual(self.api('PUT', path + '/order', owner, order)[1]['code'], 'revision_conflict')
        status, _, _ = self.api('PUT', path, owner, {'version': body['resource']['version'], 'shared': True})
        self.assertEqual(status, 200)
        self.assertEqual([t['id'] for t in self.api('GET', 'shared/' + pid)[1]['tracks']], ['512', ID, '42'])
        self.assertEqual(self.api('PUT', path, outsider, {'version': version, 'shared': True})[0], 404)

    def test_migration_is_idempotent_and_legacy_edits_update_versions(self):
        uid, token = self.user('migration-user')
        ncm = cm_db.create_playlist(uid, 'Local')
        cm_db.playlist_add_tracks(ncm, [42])
        snapshot = cm_db.create_playlist(uid, 'App snapshot', source='ncm', ncm_pl_id=777)
        cm_db.playlist_add_tracks(snapshot, [42])
        with patch.object(cm_kugou, 'tracks', return_value=[cm_kugou._track(ID, 'KuGou', '', '', '', 5000)]):
            old = cm_kugou_library.playlist_create(uid, 'KuGou', '', [ID])['resource']['id']
        # Recreate the pre-upgrade state and run the migration on real legacy rows.
        with cm_aggregate.transaction(write=True) as conn:
            pid = conn.execute('SELECT playlist_id FROM aggregate_playlists WHERE kugou_alias IS NOT NULL').fetchone()[0]
            conn.execute('DELETE FROM aggregate_tracks')
            conn.execute('DELETE FROM aggregate_playlists')
            conn.execute('DELETE FROM playlists WHERE id=?', (pid,))
            conn.execute('DELETE FROM library_migrations')
        cm_db.init()
        cm_db.init()
        records = self.api('GET', 'playlists?platform=netease', token)[1]['items']
        self.assertEqual(sorted(row['name'] for row in records if not row.get('isFavorites')), ['KuGou', 'Local'])
        favs = [row for row in records if row.get('isFavorites')]
        self.assertEqual(len(favs), 1)
        self.assertEqual(favs[0]['deletable'], False)
        migrated = self.api('GET', 'aliases/' + old, token)[1]['resource']
        self.assertEqual(self.api('GET', 'playlists/' + migrated['id'], token)[1]['tracks'][0]['id'], ID)
        cm_kugou_library.playlist_edit(uid, old, 'Renamed with old client', None)
        changed = self.api('GET', 'playlists/' + migrated['id'], token)[1]['resource']
        self.assertGreater(changed['version'], migrated['version'])
        self.assertEqual(changed['name'], 'Renamed with old client')
        self.assertEqual(self.api('POST', 'playlists/import', token, {'snapshotId': snapshot})[0], 200)
        self.assertEqual(cm_db.get_playlist(snapshot)['source'], 'ncm')

    def test_favorites_use_source_and_preserve_mixed_legacy_rows(self):
        uid, token = self.user('favorite-owner')
        _, outsider = self.user('favorite-outsider')
        cm_db.upsert_song({'ncm_id': 42, 'name': 'NetEase recording'})
        legacy = self.call('POST', '/likes/42', {'name': 'Fixture'}, token)
        self.assertEqual(legacy[0], 200)
        ncm = {'provider': 'netease', 'id': '42'}
        kg = {'provider': 'kugou', 'id': ID}
        with patch.object(cm_kugou, 'tracks', return_value=[cm_kugou._track(ID, 'KG', '', '', '', 5000)]):
            for _ in range(2):
                st, payload, _ = self.api('PUT', 'favorites?platform=kugou', token, {'track': kg, 'selected': True})
                self.assertEqual((st, payload['selected'], payload['directOnly'], payload['playbackMode']),
                                 (200, True, False, 'engine'))
        for platform in ('netease', 'kugou'):
            path = 'favorites?platform=' + platform
            result = self.api('GET', path, token)[1]
            self.assertEqual({row['id'] for row in result['items']}, {ID, '42'})
            self.assertEqual(self.api('GET', path, outsider)[1]['items'], [])
        self.assertEqual(self.api('POST', 'favorites/status?platform=kugou', token,
                                  {'tracks': [ncm, kg]})[1]['selected'], [ncm, kg])
        self.assertEqual(cm_kugou_library.favorite_status(uid, [ID])['selectedIds'], [ID])

    def test_listening_summary_counts_played_time_and_omits_unknown_dates_from_week(self):
        uid, token = self.user('footprint-owner')
        _, outsider = self.user('footprint-outsider')
        metadata = cm_kugou._track(ID, 'Fixture KuGou', '', '', '', 100_000)
        with patch.object(cm_kugou, 'tracks', return_value=[metadata]):
            old = cm_kugou_library.record(uid, ID, None, 0)
            new = cm_kugou_library.record(uid, ID, None, 0)
            cm_kugou_library.record(uid, ID, None, 0)
        cm_kugou_library.record(uid, ID, int(old['playId']), 50_000)
        cm_kugou_library.record(uid, ID, int(new['playId']), 70_000)
        with cm_aggregate.transaction(write=True) as conn:
            conn.execute('UPDATE kugou_plays SET started_at=0 WHERE id=?', (old['playId'],))
        with patch.object(cm_kugou, 'base', return_value='http://127.0.0.1:3201'):
            status, data, _ = self.call('POST', '/kugou/v1/history.summary', {}, token)
            foreign = self.call('POST', '/kugou/v1/history.summary', {}, outsider)[1]
        self.assertEqual((status, data['totalMs'], data['weekMs'], data['todayTracks'], data['plays']), (200, 120_000, 70_000, 1, 2))
        self.assertEqual(data['rank'][0]['id'], ID)
        self.assertEqual(foreign['totalMs'], 0)

    def test_preferences_and_verified_native_read_use_personal_session(self):
        uid, token = self.user('native-user')
        self.assertEqual(self.api('GET', 'preferences', token)[1]['providers']['kugou']['source'], 'aggregate')
        info = {'listid': 9, 'is_def': 2, 'name': '内置歌单', 'type': 0, 'is_edit': 1}
        with (patch.object(cm_kugou_account, 'status', return_value={'bound': True, 'enabled': True}),
              patch.object(cm_kugou_account, '_load', return_value='fixture-personal-session'),
              patch.object(cm_kugou_account, '_account_request', return_value={'status': 1, 'data': {'info': [info]}}) as upstream,
              patch.object(cm_kugou, 'server_cookie', side_effect=AssertionError('personal library used shared credentials'))):
            self.assertEqual(self.api('GET', 'preferences', token)[1]['providers']['kugou']['source'], 'native')
            status, body, _ = self.api('GET', 'playlists?platform=kugou', token)
            self.assertEqual((status, body['items'][0]['id'], body['items'][0]['liked']), (200, 'kugou:9', True))
            self.assertEqual(upstream.call_args.args[0], 'fixture-personal-session')
            self.assertEqual(self.api('PUT', 'preferences', token, {'providers': {'kugou': 'aggregate'}})[0], 200)
            agg_items = self.api('GET', 'playlists?platform=kugou', token)[1]['items']
            self.assertEqual([row for row in agg_items if not row.get('isFavorites')], [])
            self.assertEqual(len([row for row in agg_items if row.get('isFavorites')]), 1)
        self.assertEqual(self.api('PUT', 'preferences', token, {'providers': {'kugou': 'native'}})[0], 200)
        self.assertEqual(self.api('GET', 'playlists?platform=kugou', token)[1]['code'], 'kugou_account_unavailable')

    def test_v2_favorites_migration_non_deletable_and_five_platforms(self):
        uid, token = self.user('v2-owner')
        cm_db.upsert_song({'ncm_id': 101, 'name': 'NCM One', 'artists': 'A'})
        cm_db.upsert_song({'ncm_id': 102, 'name': 'NCM Fav', 'artists': 'B'})
        with cm_aggregate.transaction(write=True) as conn:
            conn.execute('INSERT OR IGNORE INTO likes(user_id, ncm_id, created_at) VALUES (?,?,?)', (uid, 101, 10))
            conn.execute('INSERT OR IGNORE INTO favs(user_id, ncm_id, created_at) VALUES (?,?,?)', (uid, 102, 20))
            conn.execute('INSERT OR IGNORE INTO kugou_tracks(id, resource) VALUES (?,?)',
                         (ID, '{"provider":"kugou","id":"' + ID + '","name":"KG One"}'))
            conn.execute('INSERT OR IGNORE INTO kugou_favorites(user_id, track_id) VALUES (?,?)', (uid, ID))
            conn.execute('INSERT OR IGNORE INTO qq_library_tracks(id, resource) VALUES (?,?)',
                         ('001QQMidTest', '{"provider":"qqmusic","id":"001QQMidTest","name":"QQ One"}'))
            conn.execute('INSERT OR IGNORE INTO qq_favorites(user_id, track_id) VALUES (?,?)', (uid, '001QQMidTest'))
            # Simulate pre-v2 DB state and run migration twice.
            conn.execute('DELETE FROM aggregate_user_favorites WHERE user_id=?', (uid,))
            conn.execute("DELETE FROM library_migrations WHERE name='aggregate-favorites-v2'")
        cm_db.init()
        cm_db.init()
        status, fav_page, _ = self.api('GET', 'favorites', token)
        self.assertEqual(status, 200)
        res = fav_page['resource']
        self.assertTrue(res['isFavorites'])
        self.assertFalse(res['deletable'])
        self.assertEqual(fav_page['providerCounts'], {'netease': 2, 'kugou': 1, 'qqmusic': 1})
        # System favorites playlist cannot be deleted.
        del_status, del_body, _ = self.api('DELETE', 'playlists/' + res['id'], token, {'version': res['version']})
        self.assertEqual((del_status, del_body['code']), (403, 'not_deletable'))

    def test_auto_sync_hooks_and_direct_only_marking_and_filter(self):
        import cm_qq_playback
        uid, token = self.user('sync-user')
        # 1. Like via legacy /likes/{id} adds to system aggregate favorites; toggle again removes it.
        self.assertEqual(self.call('POST', '/likes/201', {'name': 'Legacy Liked'}, token)[0], 200)
        self.assertEqual(self.api('GET', 'favorites', token)[1]['providerCounts'], {'netease': 1})
        self.assertEqual(self.call('POST', '/likes/201', {'name': 'Legacy Liked'}, token)[0], 200)
        self.assertEqual(self.api('GET', 'favorites', token)[1]['providerCounts'], {})

        # 2. Like/unlike via kugou/qqmusic library helpers sync automatically.
        with patch.object(cm_kugou, 'tracks', return_value=[cm_kugou._track(ID, 'KG Sync', '', '', '', 3000)]):
            cm_kugou_library.favorite_set(uid, ID, True)
        self.assertEqual(self.api('GET', 'favorites', token)[1]['providerCounts'].get('kugou'), 1)
        cm_kugou_library.favorite_set(uid, ID, False)
        self.assertIsNone(self.api('GET', 'favorites', token)[1]['providerCounts'].get('kugou'))

        # 3. Direct-only marking when engine does not support platform.
        qishui_track = {'provider': 'qishui', 'id': '7123456789012345678', 'name': 'Qishui Song',
                        'artists': 'QS Singer', 'album': 'QS Album', 'durationMs': 180000,
                        'meta': {'albumId': '7000001', 'artistIds': ['7000002']}}
        bili_track = {'provider': 'bilibili', 'id': 'BV1xx411c7mD:12345', 'name': 'Bili Song',
                      'artists': 'UP', 'durationMs': 200000}
        qq_track = {'provider': 'qqmusic', 'id': '002QQTestMid', 'name': 'QQ Direct',
                    'artists': 'QQ Artist', 'durationMs': 210000, 'meta': {'qq_id': '999'}}
        with patch.object(cm_qq_playback, 'playback_enabled', return_value=False):
            s1, b1, _ = self.api('PUT', 'favorites?source=aggregate', token,
                                 {'track': qishui_track, 'selected': True, 'origin': 'direct'})
            self.assertEqual((s1, b1['directOnly'], b1['playbackMode']), (200, True, 'direct'))
            s2, b2, _ = self.api('POST', 'favorites/sync', token,
                                 {'provider': 'bilibili', 'origin': 'direct', 'tracks': [bili_track, bili_track]})
            self.assertEqual((s2, b2['added']), (200, 1))
            s3, b3, _ = self.api('PUT', 'favorites?source=aggregate', token,
                                 {'track': qq_track, 'selected': True, 'origin': 'direct'})
            self.assertEqual((s3, b3['directOnly']), (200, True))
            # Check GET /favorites with and without provider filter.
            all_page = self.api('GET', 'favorites', token)[1]
            self.assertEqual(all_page['providerCounts'], {'qishui': 1, 'bilibili': 1, 'qqmusic': 1})
            by_id = {item['provider']: item for item in all_page['items']}
            self.assertTrue(by_id['qishui']['directOnly'])
            self.assertEqual(by_id['qishui']['playbackMode'], 'direct')
            self.assertTrue(by_id['bilibili']['directOnly'])
            self.assertTrue(by_id['qqmusic']['directOnly'])
            qs_only = self.api('GET', 'favorites?provider=qishui', token)[1]
            self.assertEqual(len(qs_only['items']), 1)
            self.assertEqual(qs_only['items'][0]['id'], '7123456789012345678')
            self.assertEqual(qs_only['providerCounts'], {'qishui': 1, 'bilibili': 1, 'qqmusic': 1})
            # Check status across all 5 platforms.
            selected = self.api('POST', 'favorites/status?source=aggregate', token,
                                {'tracks': [{'provider': 'qishui', 'id': '7123456789012345678'},
                                            {'provider': 'bilibili', 'id': 'BV1xx411c7mD:12345'}]})[1]['selected']
            self.assertEqual(len(selected), 2)

        # When QQ engine playback is later enabled, effective directOnly turns False dynamically.
        with patch.object(cm_qq_playback, 'playback_enabled', return_value=True):
            qq_only = self.api('GET', 'favorites?provider=qqmusic', token)[1]
            self.assertFalse(qq_only['items'][0]['directOnly'])
            self.assertEqual(qq_only['items'][0]['playbackMode'], 'engine')

        # Unliking removes track from aggregate playlist.
        self.api('PUT', 'favorites?source=aggregate', token, {'track': qishui_track, 'selected': False})
        self.assertIsNone(self.api('GET', 'favorites', token)[1]['providerCounts'].get('qishui'))

