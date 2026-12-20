#!/usr/bin/env python3
"""多平台「正在听歌」状态上报、广场筛选与旧版 X 侧兼容测试。"""
from __future__ import annotations

import json
import os
import sys
import tempfile
import time
import unittest
from unittest import mock

_TMP = tempfile.mkdtemp(prefix="cm-listening-")
os.environ["CM_DB"] = os.path.join(_TMP, "cm.db")

sys.path.insert(0, os.path.dirname(os.path.dirname(os.path.abspath(__file__))))

import cm_db  # noqa: E402
import cm_kugou_library  # noqa: E402
import cm_server  # noqa: E402
from backend.tests.test_password_reset import _Handler  # noqa: E402


def _require_test_db():
    path = os.path.realpath(cm_db.DB_PATH)
    if "cm-listening-" not in path and "cm-tests-" not in path:
        raise unittest.SkipTest(f"refusing to run destructive test on non-test DB: {path}")


class TestListeningStatus(unittest.TestCase):
    def setUp(self):
        _require_test_db()
        cm_db.init()
        conn = cm_db.connect()
        try:
            conn.executescript(
                "DELETE FROM user_listening; DELETE FROM plays; DELETE FROM songs;"
                "DELETE FROM kugou_plays; DELETE FROM kugou_tracks; DELETE FROM users;"
            )
            conn.commit()
        finally:
            conn.close()
        cm_server._auth_buckets.clear()
        cm_server._rl_buckets.clear()
        self.uid1 = cm_db.create_user("listener_one", "password123", "一号听众")
        self.uid2 = cm_db.create_user("listener_two", "password123", "二号听众")
        self.uid3 = cm_db.create_user("listener_private", "password123", "隐私听众")
        cm_db.set_public_square(self.uid3, False)
        self.tok1 = cm_db.issue_token(self.uid1)
        self.tok2 = cm_db.issue_token(self.uid2)
        self.tok3 = cm_db.issue_token(self.uid3)

    def _call(self, method, path, body=None, token="", ua="okhttp/5.0"):
        handler = _Handler(method, path, body=body, token=token)
        handler.headers["User-Agent"] = ua
        try:
            cm_server.route(handler, method)
        except cm_server.ApiError as err:
            return err.code, {"error": err.msg}
        payload = handler.wfile.getvalue()
        return handler.status, json.loads(payload) if payload else {}

    def test_get_listening_requires_auth_and_lists_platforms(self):
        status, _ = self._call("GET", "/plays/listening")
        self.assertEqual(status, 401)

        status, data = self._call("GET", "/plays/listening", token=self.tok1)
        self.assertEqual(status, 200)
        self.assertIsNone(data["listening"])
        self.assertEqual(data["windowSeconds"], cm_db.LISTENING_WINDOW)
        ids = {p["id"] for p in data["platforms"]}
        self.assertTrue({"netease", "qqmusic", "kugou", "qishui", "bilibili", "ytmusic", "local", "navidrome", "emby"} <= ids)

    def test_put_normalizes_all_platforms_and_rejects_invalid_inputs(self):
        cases = [
            ("QQ_MUSIC", "qqmusic", "QQ 音乐"),
            ("qq", "qqmusic", "QQ 音乐"),
            ("QISHUI", "qishui", "汽水音乐"),
            ("kugou", "kugou", "酷狗音乐"),
            ("bilibili", "bilibili", "哔哩哔哩"),
            ("YouTube-Music", "ytmusic", "YouTube Music"),
            ("APPLE_MUSIC", "apple_music", "Apple Music"),
            ("spotify", "spotify", "Spotify"),
            ("navidrome", "navidrome", "Navidrome"),
            ("emby", "emby", "Emby"),
            ("local", "local", "本地音乐"),
            ("kuwo", "kuwo", "酷我音乐"),
            ("migu", "migu", "咪咕音乐"),
            ("other", "other", "其他平台"),
        ]
        for raw, canonical, label in cases:
            with self.subTest(raw=raw):
                status, data = self._call("PUT", "/plays/listening", {
                    "platform": raw,
                    "trackId": "track-1",
                    "name": "测试曲目",
                    "artists": "测试歌手",
                    "duration": 180_000,
                }, token=self.tok1)
                self.assertEqual(status, 200)
                self.assertEqual(data["listening"]["platform"], canonical)
                self.assertEqual(data["listening"]["platformLabel"], label)
                self.assertEqual(data["listening"]["client"], "x")

        for bad_body in (
            {"platform": "unknown_source"},
            {"platform": "qqmusic", "playing": "yes"},
            {"platform": "qqmusic", "duration": -10},
            {"platform": "qqmusic", "duration": True},
            {"platform": "qqmusic", "name": 123},
        ):
            status, _ = self._call("PUT", "/plays/listening", bad_body, token=self.tok1)
            self.assertEqual(status, 400)

    def test_privacy_and_pic_sanitization(self):
        # 私有曲库允许只报平台且剥离封面
        status, data = self._call("PUT", "/plays/listening", {
            "platform": "local",
            "pic": "https://private.lan/cover.jpg",
        }, token=self.tok1)
        self.assertEqual(status, 200)
        self.assertEqual(data["listening"]["platform"], "local")
        self.assertEqual(data["listening"]["name"], "")
        self.assertEqual(data["listening"]["pic"], "")

        # 含凭据或非 http(s) 的封面被清洗
        cred_pic = "https://" + "example-user" + ":" + "placeholder" + "@cdn.example/a.jpg"
        for bad_pic in ("file:///sdcard/a.jpg", cred_pic, "javascript:alert(1)"):
            status, data = self._call("PUT", "/plays/listening", {
                "platform": "qqmusic",
                "name": "歌",
                "pic": bad_pic,
            }, token=self.tok1)
            self.assertEqual(status, 200)
            self.assertEqual(data["listening"]["pic"], "")

        status, data = self._call("PUT", "/plays/listening", {
            "platform": "qqmusic",
            "name": "歌",
            "pic": "https://y.gtimg.cn/music/photo_new/test.jpg",
        }, token=self.tok1)
        self.assertEqual(status, 200)
        self.assertEqual(data["listening"]["pic"], "https://y.gtimg.cn/music/photo_new/test.jpg")

    def test_clear_immediately_overrides_recent_netease_play(self):
        # 先产生一条 5 分钟内的网易云播放记录
        status, _ = self._call("POST", "/plays/1001", {"name": "网易云歌曲", "artists": "歌手", "duration": 240000}, token=self.tok1)
        self.assertEqual(status, 200)
        _, sq = self._call("GET", "/users/square?listening=1")
        self.assertEqual(sq["stats"]["listening"], 1)
        self.assertEqual(sq["stats"]["platforms"], {"netease": 1})

        # 暂停清除（DELETE）后必须立刻从在听列表与主页消失
        status, _ = self._call("DELETE", "/plays/listening", token=self.tok1)
        self.assertEqual(status, 200)
        _, sq = self._call("GET", "/users/square?listening=1")
        self.assertEqual(sq["total"], 0)
        self.assertEqual(sq["stats"]["listening"], 0)
        self.assertEqual(sq["stats"]["platforms"], {})

        _, prof = self._call("GET", f"/users/{self.uid1}/profile")
        self.assertIsNone(prof["listening"])
        self.assertIsNone(prof["current"])

        # PUT playing=false 同样立即清除
        self._call("PUT", "/plays/listening", {"platform": "qishui", "name": "汽水歌"}, token=self.tok1)
        status, data = self._call("PUT", "/plays/listening", {"playing": False}, token=self.tok1)
        self.assertEqual(status, 200)
        self.assertIsNone(data["listening"])
        _, me_listen = self._call("GET", "/plays/listening", token=self.tok1)
        self.assertIsNone(me_listen["listening"])

    def test_ttl_expiration(self):
        old_ts = int(time.time()) - cm_db.LISTENING_WINDOW - 5
        cm_db.upsert_listening(self.uid1, "bilibili", track_id="BV1xx", name="过期视频", now=old_ts)
        self.assertIsNone(cm_db.get_user_listening(self.uid1))
        sq = cm_db.square_users(listening_only=True)
        self.assertEqual(sq["total"], 0)
        self.assertEqual(sq["stats"]["listening"], 0)
        prof = cm_db.public_profile(self.uid1)
        self.assertIsNone(prof["listening"])
        self.assertIsNone(prof["current"])

    def test_bridges_netease_kugou_and_legacy_plays(self):
        # 1. POST /plays/{ncmId} 进度上报刷新在听，finished=true 不续期
        status, started = self._call("POST", "/plays/2002", {
            "name": "长曲", "artists": "艺术家", "duration": 600_000, "platform": "web",
        }, token=self.tok1, ua="Mozilla/5.0")
        self.assertEqual(status, 200)
        play_id = started["playId"]
        old_ts = int(time.time()) - 250
        conn = cm_db.connect()
        try:
            conn.execute("UPDATE user_listening SET updated_at=? WHERE user_id=?", (old_ts, self.uid1))
            conn.commit()
        finally:
            conn.close()
        status, _ = self._call("POST", "/plays/2002", {"playId": play_id, "totalMs": 65_000, "finished": False}, token=self.tok1)
        self.assertEqual(status, 200)
        cur_listen = cm_db.get_user_listening(self.uid1)
        self.assertGreater(cur_listen["updatedAt"], old_ts)

        # finished=True 不刷新 updatedAt
        conn = cm_db.connect()
        try:
            conn.execute("UPDATE plays SET played_at=? WHERE rowid=?", (old_ts, play_id))
            conn.execute("UPDATE user_listening SET updated_at=? WHERE user_id=?", (old_ts, self.uid1))
            conn.commit()
        finally:
            conn.close()
        status, _ = self._call("POST", "/plays/2002", {"playId": play_id, "totalMs": 120_000, "finished": True}, token=self.tok1)
        self.assertEqual(status, 200)
        self.assertEqual(cm_db.get_user_listening(self.uid1)["updatedAt"], old_ts)

        # 2. 酷狗曲库记录同步到 user_listening
        conn = cm_db.connect()
        try:
            conn.execute(
                "INSERT INTO kugou_tracks(id, resource) VALUES(?, ?)",
                ("kg_abc", json.dumps({
                    "id": "kg_abc", "name": "酷狗测试歌", "artists": "酷狗歌手",
                    "album": "酷狗专辑", "artwork": "https://img.kugou.com/a.jpg", "durationMs": 210000,
                }, ensure_ascii=False)),
            )
            conn.commit()
        finally:
            conn.close()
        cm_kugou_library.record(self.uid2, "kg_abc", None, 0)
        kg_listen = cm_db.get_user_listening(self.uid2)
        self.assertEqual(kg_listen["platform"], "kugou")
        self.assertEqual(kg_listen["name"], "酷狗测试歌")

        # 3. 兼容兜底：直接插 plays 表且无 user_listening 时仍显示为 netease
        uid_legacy = cm_db.create_user("legacy_user", "password123", "旧库用户")
        conn = cm_db.connect()
        try:
            conn.execute("INSERT INTO songs(ncm_id, name, artists, created_at) VALUES(3003, '兜底歌', '兜底歌手', ?)", (int(time.time()),))
            conn.execute("INSERT INTO plays(user_id, ncm_id, played_at, ms) VALUES(?, 3003, ?, 0)", (uid_legacy, int(time.time())))
            conn.commit()
        finally:
            conn.close()
        leg = cm_db.get_user_listening(uid_legacy)
        self.assertEqual(leg["platform"], "netease")
        self.assertEqual(leg["name"], "兜底歌")

    def test_backward_compat_profile_current_and_square_platform_filter(self):
        # 用户1听 QQ 音乐；用户2直接通过 /plays/listening 报网易云；用户3关闭广场公开
        self._call("PUT", "/plays/listening", {
            "platform": "qqmusic", "trackId": "001QQ", "name": "晴天", "artists": "周杰伦",
        }, token=self.tok1)
        self._call("PUT", "/plays/listening", {
            "platform": "netease", "trackId": "186016", "name": "七里香", "artists": "周杰伦",
        }, token=self.tok2)
        self._call("PUT", "/plays/listening", {
            "platform": "qishui", "trackId": "qs_999", "name": "隐藏听歌",
        }, token=self.tok3)

        # 旧版 X 侧兼容：QQ 音乐用户 profile.current 必须为 None，但 listening 有值
        status, p1 = self._call("GET", f"/users/{self.uid1}/profile")
        self.assertEqual(status, 200)
        self.assertIsNone(p1["current"])
        self.assertEqual(p1["listening"]["platform"], "qqmusic")
        self.assertEqual(p1["listening"]["platformLabel"], "QQ 音乐")

        # 网易云用户 profile.current 必须返回合法 SongDto（含整数 ncm_id 与非空 name）
        status, p2 = self._call("GET", f"/users/{self.uid2}/profile")
        self.assertEqual(status, 200)
        self.assertEqual(p2["current"]["ncm_id"], 186016)
        self.assertEqual(p2["current"]["name"], "七里香")
        self.assertEqual(p2["listening"]["platform"], "netease")

        # 广场统计与列表一致性（uid3 public_square=0 不计入）
        status, sq_all = self._call("GET", "/users/square?listening=1")
        self.assertEqual(status, 200)
        self.assertEqual(sq_all["total"], 2)
        self.assertEqual(sq_all["stats"]["listening"], 2)
        self.assertEqual(sq_all["stats"]["platforms"], {"netease": 1, "qqmusic": 1})
        for u in sq_all["users"]:
            self.assertNotIn("current", u)
            self.assertIn("listening", u)

        # 按平台筛选（大小写/别名均可）
        status, sq_qq = self._call("GET", "/users/square?platform=QQ_MUSIC")
        self.assertEqual(status, 200)
        self.assertEqual([u["id"] for u in sq_qq["users"]], [self.uid1])
        self.assertEqual(sq_qq["users"][0]["listening"]["platform"], "qqmusic")

        # 无效平台返回 400
        status, _ = self._call("GET", "/users/square?platform=bogus_plat")
        self.assertEqual(status, 400)


if __name__ == "__main__":
    unittest.main(verbosity=2)
