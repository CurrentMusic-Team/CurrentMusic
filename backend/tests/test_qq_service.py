"""Tests for QQ Music unified music-service operations and /cm/qqmusic/v1/* routes."""
from http.server import BaseHTTPRequestHandler, ThreadingHTTPServer
import json
import os
import threading
import time
import unittest
from unittest.mock import patch
from urllib.parse import parse_qs, urlsplit

import test_password_reset as harness
import cm_db
import cm_music_service as service
import cm_passport
import cm_qq
import cm_qq_playback
import cm_server


def _song(mid="001TESTMID", sid=12345, name="晴天", artist="周杰伦", interval=269):
    return {
        "mid": mid,
        "id": sid,
        "name": name,
        "subtitle": "Live",
        "time_public": "2003-07-31",
        "interval": interval,
        "album": {"mid": "001ALBUM", "name": "叶惠美", "time_public": "2003-07-31"},
        "singer": [{"mid": "001SINGER", "name": artist}],
        "mv": {"vid": "v0012345"},
        "file": {
            "size_128mp3": 4300000,
            "size_320mp3": 10700000,
            "size_flac": 32000000,
            "size_hires": 0,
            "size_new": [80000000, 0, 50000000],
        },
    }


class _FakeCatalogUpstream(BaseHTTPRequestHandler):
    def log_message(self, *args):
        pass

    def handle_request(self):
        parsed = urlsplit(self.path)
        path = parsed.path
        q = {k: v[0] for k, v in parse_qs(parsed.query).items()}
        length = int(self.headers.get("Content-Length", "0"))
        body = json.loads(self.rfile.read(length)) if length else {}
        status, result = 200, {"code": 200}

        if path == "/search":
            result.update(total=1, more=False, items=[_song()])
        elif path == "/song/batch":
            songs = body.get("songs") or []
            results = []
            for idx, entry in enumerate(songs):
                mid = entry.get("mid")
                if mid == "MISSING":
                    results.append({"index": idx, "code": 404})
                else:
                    results.append({"index": idx, "code": 200, "song": _song(mid=mid, sid=12345 + idx),
                                    "info": {"lan": {"content": [{"value": "国语"}]}}})
            result["results"] = results
        elif path == "/getLyric":
            result = {"response": {"code": 0, "lyric": "[00:01.00]故事的小黄花", "trans": ""}}
        elif path == "/getAlbumInfo":
            result = {"response": {"code": 0, "data": {
                "mid": "001ALBUM", "name": "叶惠美", "aDate": "2003-07-31",
                "total_song_num": 1, "singermid": "001SINGER", "list": [_song()],
            }}}
        elif path == "/singer/detail":
            result["singer"] = {"mid": "001SINGER", "name": "周杰伦"}
        elif path == "/getSingerAlbum":
            result = {"response": {"code": 0, "singer": {"code": 0, "data": {
                "total": 1, "albumList": [{"albumMid": "001ALBUM", "albumName": "叶惠美", "totalNum": 1}],
            }}}}
        elif path == "/singer/songs":
            result.update(total=1, more=False, songs=[_song()])
        elif path == "/getSongListDetail":
            result = {"response": {"code": 0, "cdlist": [{
                "disstid": "9001", "dissname": "华语精选", "songnum": 1, "songlist": [_song()],
            }]}}
        elif path == "/search/hot":
            result["hotkeys"] = [{"keyword": "晴天"}, {"keyword": "七里香"}]
        elif path == "/search/suggest":
            result["suggestions"] = ["晴天 周杰伦", "晴天 Live"]
        elif path == "/recommend/toplists":
            result["groups"] = [{"id": 0, "name": "巅峰榜", "toplists": [
                {"id": 26, "title": "热歌榜", "intro": "热度排行", "cover": "https://y.gtimg.cn/top.jpg", "total": 100}
            ]}]
        elif path == "/recommend/toplist":
            result.update(
                toplist={"id": 26, "title": "热歌榜", "intro": "热度排行", "cover": "https://y.gtimg.cn/top.jpg", "total": 1},
                songs=[_song()],
                more=False,
            )
        elif path == "/recommend/playlists":
            result.update(playlists=[{
                "tid": 888, "title": "推荐歌单", "desc": "好听",
                "picurl": "https://y.gtimg.cn/pl.jpg", "songnum": 10, "creator": {"nick": "QQ"},
            }], more=False)
        elif path == "/recommend/categories/all":
            result["groups"] = [{"name": "语种", "categories": [{"id": 165, "name": "国语"}]}]
        elif path == "/recommend/category-playlists":
            result.update(playlists=[{
                "tid": 777, "title": "国语经典", "desc": "经典",
                "picurl": "https://y.gtimg.cn/pl2.jpg", "songnum": 20, "creator": {"nick": "小编"},
            }], total=1, more=False)
        elif path == "/recommend/new-songs":
            result.update(area=5, songs=[_song(mid="002NEW", name="新歌")])
        elif path == "/singer/list":
            result.update(
                singers=[{"mid": "001SINGER", "name": "周杰伦", "pic": "https://y.gtimg.cn/s.jpg"}],
                tags={"area": [{"id": -100, "name": "全部"}, {"id": 200, "name": "内地"}]},
                total=1,
                more=False,
            )
        elif path == "/recommend/radar":
            result.update(page=int(q.get("page", "1")), songs=[_song(mid="001TESTMID"), _song(mid="002SKIPME", name="跳过我")], more=False)
        elif path == "/radio/categories":
            result["groups"] = [{"id": 1, "title": "心情", "radios": [{"id": 99, "title": "深夜", "picurl": "https://y.gtimg.cn/r.jpg"}]}]
        elif path == "/mv/detail":
            result["mv"] = {
                "vid": q.get("vid", "v0012345"),
                "title": "晴天 MV",
                "desc": "官方 MV",
                "cover": "https://y.gtimg.cn/mv.jpg",
                "duration": 270,
                "singers": [{"mid": "001SINGER", "name": "周杰伦"}],
            }
        elif path == "/mv/url":
            result.update(vid=q.get("vid", "v0012345"), files=[
                {"quality": 30, "urls": ["https://mv.video.qq.com/fallback.mp4"]}
            ])
        elif path in ("/comment/hot", "/comment/new"):
            result.update(
                comments=[{
                    "id": "c1", "content": "真好听", "nick": "乐迷",
                    "avatar": "http://y.gtimg.cn/a.jpg", "praiseCount": 99, "time": 1700000000, "replyCount": 2,
                }],
                total=1,
                more=False,
            )
        else:
            status, result = 404, {"code": 404}
        raw = json.dumps(result).encode()
        self.send_response(status)
        self.send_header("Content-Type", "application/json")
        self.send_header("Content-Length", str(len(raw)))
        self.end_headers()
        self.wfile.write(raw)

    do_GET = handle_request
    do_POST = handle_request


class _FakePlaybackUpstream(BaseHTTPRequestHandler):
    def log_message(self, *args):
        pass

    def do_GET(self):
        parsed = urlsplit(self.path)
        path = parsed.path
        q = {k: v[0] for k, v in parse_qs(parsed.query).items()}
        if path == "/song/url":
            payload = {"result": 100, "data": f"http://aqqmusic.tc.qq.com/F000{q.get('id')}.flac?vkey=secret&uin=1"}
        elif path == "/mv/url":
            payload = {"result": 100, "data": {q.get("id", ""): ["https://mv.video.qq.com/hd.mp4"]}}
        elif path == "/radio":
            payload = {"result": 100, "data": {"tracks": [_song(mid="003RADIO", name="电台曲目"), _song(mid="002SKIPME", name="跳过我")]}}
        else:
            payload = {"result": 400}
        raw = json.dumps(payload).encode()
        self.send_response(200)
        self.send_header("Content-Type", "application/json")
        self.send_header("Content-Length", str(len(raw)))
        self.end_headers()
        self.wfile.write(raw)


class QqMusicServiceTests(unittest.TestCase):
    @classmethod
    def setUpClass(cls):
        cls.catalog = ThreadingHTTPServer(("127.0.0.1", 0), _FakeCatalogUpstream)
        cls.playback = ThreadingHTTPServer(("127.0.0.1", 0), _FakePlaybackUpstream)
        cls.t1 = threading.Thread(target=cls.catalog.serve_forever, daemon=True)
        cls.t2 = threading.Thread(target=cls.playback.serve_forever, daemon=True)
        cls.t1.start()
        cls.t2.start()

    @classmethod
    def tearDownClass(cls):
        for s, t in ((cls.catalog, cls.t1), (cls.playback, cls.t2)):
            s.shutdown()
            s.server_close()
            t.join(3)

    setUp = harness.TestPasswordReset.setUp
    _cleanup = harness.TestPasswordReset._cleanup

    def call(self, method, path, body=None, bearer="", host="provider.example.test"):
        request = harness._Handler(method, path, body=body, token=bearer)
        request.headers.update({"Host": host, "X-Forwarded-Proto": "https"})
        headers = {}
        request.send_header = headers.__setitem__
        cm_server.Handler._dispatch(request, method)
        return request.status, json.loads(request.wfile.getvalue()), headers

    def passport_account(self, scopes, title="qq-user"):
        uid = cm_db.create_user(title, "tester-password", title)
        app = service.DEFAULT_CLIENT_ID
        if not cm_db.passport_app_get(app):
            cm_db.passport_app_create(app, "播放器样例", "", [service.X_CALLBACK],
                                      "openid offline_access " + " ".join(cm_passport.MUSIC_SCOPES))
        access = cm_passport.new_token("at")
        cm_db.passport_grant_create(cm_passport.new_grant_id(), app, uid, scopes,
                                    cm_passport.hash_token(access), "", int(time.time()) + 3600, 0)
        return uid, access

    def env(self):
        return patch.dict(os.environ, {
            "CM_QQ_PLAYBACK_BASE": f"http://127.0.0.1:{self.playback.server_address[1]}",
            "CM_QQ_PLAYBACK": "1",
        })

    def test_public_catalog_discover_track_and_v1_route(self):
        with patch.object(cm_qq, "BASE", f"http://127.0.0.1:{self.catalog.server_address[1]}"), self.env():
            for path, payload in (
                ("/qqmusic/v1/catalog.search", {"query": "晴天", "kind": "song", "limit": 5}),
                ("/qqmusic/v1/catalog.track", {"id": "001TESTMID"}),
                ("/qqmusic/v1/catalog.album", {"id": "001ALBUM"}),
                ("/qqmusic/v1/catalog.artist", {"id": "001SINGER"}),
                ("/qqmusic/v1/catalog.playlist", {"id": "9001"}),
                ("/qqmusic/v1/catalog.playlist", {"id": "toplist_26"}),
                ("/qqmusic/v1/catalog.video", {"id": "v0012345"}),
                ("/qqmusic/v1/discover.hot", {}),
                ("/qqmusic/v1/discover.suggest", {"query": "晴天"}),
                ("/qqmusic/v1/discover.charts", {}),
                ("/qqmusic/v1/discover.playlists", {"limit": 10}),
                ("/qqmusic/v1/discover.playlist.categories", {}),
                ("/qqmusic/v1/discover.playlist.directory", {"category": "165"}),
                ("/qqmusic/v1/discover.new.songs", {"limit": 10}),
                ("/qqmusic/v1/discover.artists", {"group": "内地"}),
                ("/qqmusic/v1/track.insights", {"id": "001TESTMID"}),
                ("/qqmusic/v1/track.lyrics", {"id": "001TESTMID"}),
                ("/qqmusic/v1/track.comments", {"id": "001TESTMID", "sort": "hot"}),
            ):
                status, data, hdr = self.call("POST", path, payload)
                self.assertEqual(status, 200, f"{path} failed: {data}")
                self.assertEqual(hdr.get("Cache-Control"), "no-store")
                if path.endswith("discover.charts"):
                    self.assertEqual(data["items"][0]["id"], "toplist_26")
                if path.endswith("track.insights"):
                    self.assertIn("lossless", [q["level"] for q in data["qualities"]])
                    self.assertEqual(data["language"], "国语")
                if path.endswith("track.comments"):
                    self.assertEqual(data["comments"][0]["time"], 1700000000000)
                    self.assertTrue(data["comments"][0]["avatar"].startswith("https://"))

            # Verify unified /music-service/v1/ route gives same result
            status, data, hdr = self.call(
                "POST", "/music-service/v1/catalog.playlist",
                {"provider": "qqmusic", "input": {"id": "toplist_26"}},
            )
            self.assertEqual(status, 200)
            self.assertEqual(hdr.get("Cache-Control"), "no-store")
            self.assertEqual(data["resource"]["id"], "toplist_26")

    def test_playback_library_history_roaming_and_isolation(self):
        verified = {"format": "flac", "mime": "audio/flac", "size": 32000000, "durationMs": 269000, "bitrate": 950000}
        scopes = "openid music.play music.library.read music.library.write music.history.read music.history.write"
        uid1, tok1 = self.passport_account(scopes, "qq-alice")
        uid2, tok2 = self.passport_account(scopes, "qq-bob")
        session1 = cm_db.issue_token(uid1)

        with patch.object(cm_qq, "BASE", f"http://127.0.0.1:{self.catalog.server_address[1]}"), \
             self.env(), \
             patch.object(cm_qq_playback, "_verify_stream", return_value=verified):
            # Playback via music-service requires passport token
            self.assertEqual(self.call("POST", "/music-service/v1/playback.resolve",
                                       {"provider": "qqmusic", "input": {"id": "001TESTMID"}})[0], 401)
            status, qdata, _ = self.call("POST", "/music-service/v1/playback.qualities",
                                         {"provider": "qqmusic", "input": {"id": "001TESTMID"}}, tok1)
            self.assertEqual(status, 200)
            self.assertIn("master", qdata["levels"])

            status, pdata, phdr = self.call("POST", "/qqmusic/v1/playback.resolve",
                                            {"id": "001TESTMID", "quality": "lossless"}, session1)
            self.assertEqual(status, 200)
            self.assertEqual(phdr.get("Cache-Control"), "no-store")
            self.assertTrue(pdata["url"].startswith("https://provider.example.test/cm/qqmusic/media/"))
            self.assertNotIn("vkey", pdata["url"])

            # Even with CM_QQ_PLAYBACK_DIRECT=1, external Passport playback stays strictly proxy.
            with patch.dict("os.environ", {"CM_QQ_PLAYBACK_DIRECT": "1"}), \
                 patch.object(cm_qq_playback, "_range_peek", return_value=("flac", "audio/flac", 32000000)):
                status, ext_data, _ = self.call("POST", "/music-service/v1/playback.resolve",
                                                {"provider": "qqmusic", "input": {"id": "001TESTMID", "quality": "lossless"}}, tok1)
                self.assertEqual(status, 200)
                self.assertEqual(ext_data["delivery"], "proxy")
                self.assertTrue(ext_data["url"].startswith("https://provider.example.test/cm/qqmusic/media/"))
                self.assertNotIn("proxyUrl", ext_data)
                self.assertNotIn("vkey", ext_data["url"])

            status, mvdata, _ = self.call("POST", "/music-service/v1/playback.mv",
                                          {"provider": "qqmusic", "input": {"id": "v0012345"}}, tok1)
            self.assertEqual(status, 200)
            self.assertEqual(mvdata["format"], "mp4")
            self.assertTrue(mvdata["url"].startswith("https://provider.example.test/cm/qqmusic/media/"))

            # Write requires confirm: true
            self.assertEqual(self.call("POST", "/qqmusic/v1/library.favorite.set",
                                       {"id": "001TESTMID", "selected": True}, session1)[0], 400)

            # Favorites CRUD
            self.assertEqual(self.call("POST", "/qqmusic/v1/library.favorite.set",
                                       {"id": "001TESTMID", "selected": True, "confirm": True}, session1)[0], 200)
            self.assertEqual(self.call("POST", "/qqmusic/v1/library.favorite.status",
                                       {"ids": ["001TESTMID", "002OTHER"]}, session1)[1]["selectedIds"], ["001TESTMID"])
            self.assertEqual(self.call("POST", "/qqmusic/v1/library.favorites", {}, session1)[1]["total"], 1)

            # Playlists CRUD & cross-user isolation
            status, created, _ = self.call("POST", "/music-service/v1/library.playlist.create", {
                "provider": "qqmusic",
                "input": {"name": "我的 QQ 歌单", "description": "测试", "trackIds": ["001TESTMID"]},
                "confirm": True,
            }, tok1)
            self.assertEqual(status, 200)
            pid = created["resource"]["id"]
            self.assertTrue(pid.startswith("qqp_"))
            self.assertEqual(self.call("POST", "/music-service/v1/library.playlist",
                                       {"provider": "qqmusic", "input": {"id": pid}}, tok2)[0], 404)
            self.assertEqual(self.call("POST", "/music-service/v1/library.playlist.edit", {
                "provider": "qqmusic", "input": {"id": pid, "name": "改名后"}, "confirm": True,
            }, tok1)[1]["resource"]["name"], "改名后")
            self.assertEqual(self.call("POST", "/music-service/v1/library.playlist.tracks", {
                "provider": "qqmusic", "input": {"id": pid, "trackIds": ["001TESTMID"], "selected": False}, "confirm": True,
            }, tok1)[0], 200)
            self.assertEqual(self.call("POST", "/music-service/v1/library.playlist.delete", {
                "provider": "qqmusic", "input": {"id": pid}, "confirm": True,
            }, tok1)[0], 200)

            # History & listening status
            status, rec, _ = self.call("POST", "/qqmusic/v1/history.record",
                                       {"id": "001TESTMID", "confirm": True}, session1)
            self.assertEqual(status, 200)
            self.assertEqual(self.call("POST", "/qqmusic/v1/history.record", {
                "id": "001TESTMID", "playId": rec["playId"], "elapsedMs": 12000, "confirm": True,
            }, session1)[0], 200)
            self.assertEqual(self.call("POST", "/qqmusic/v1/history.recent", {}, session1)[1]["items"][0]["id"], "001TESTMID")
            self.assertEqual(self.call("POST", "/qqmusic/v1/history.summary", {}, session1)[1]["totalMs"], 12000)

            # Roaming stations, skip & recommendations filtering
            self.assertEqual(self.call("POST", "/qqmusic/v1/roaming.stations", {}, session1)[1]["items"][0]["id"], "99")
            self.assertEqual(self.call("POST", "/qqmusic/v1/roaming.skip",
                                       {"id": "002SKIPME", "confirm": True}, session1)[0], 200)
            recs = self.call("POST", "/qqmusic/v1/discover.recommendations", {}, session1)[1]["items"]
            self.assertEqual([r["id"] for r in recs], ["001TESTMID"])
            radio = self.call("POST", "/qqmusic/v1/roaming.songs", {"station": "99"}, session1)[1]["items"]
            self.assertEqual([r["id"] for r in radio], ["003RADIO"])


if __name__ == "__main__":
    unittest.main()
