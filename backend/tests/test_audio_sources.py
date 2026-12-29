"""Native source catalog and playback contract, exercised against a temporary DB."""
import json
import unittest
from unittest import mock

import test_password_reset as harness
from cm_server import Handler, PlaybackMatchError
import cm_db
import cm_kugou
import cm_qq_playback
import cm_server
import cm_ytmusic


CATALOG = "/audio-sources"
RESOLVE = CATALOG + "/currentmusic-engine/resolve"


class AudioSourceTests(unittest.TestCase):
    setUp = harness.TestPasswordReset.setUp
    _cleanup = harness.TestPasswordReset._cleanup

    def get(self, path, token=""):
        handler = harness._Handler("GET", path, token=token)
        headers = {}
        handler.send_header = headers.__setitem__
        Handler._dispatch(handler, "GET")
        self.assertEqual(headers["Cache-Control"], "no-store")
        return handler.status, json.loads(handler.wfile.getvalue())

    def account(self):
        uid = cm_db.create_user("source-fixture", "fixture-password", "Fixture")
        return cm_db.issue_token(uid), cm_db.lx_token_issue(uid)

    def test_catalog_and_resolver_require_a_session_header(self):
        token, lx_token = self.account()
        for path in (CATALOG, RESOLVE + "?id=123"):
            self.assertEqual(self.get(path)[0], 401)
            self.assertEqual(self.get(path, lx_token)[0], 401)
            self.assertEqual(self.get(path + ("&" if "?" in path else "?") + "token=" + token)[0], 401)

        with mock.patch.object(cm_qq_playback, "playback_enabled", return_value=False), \
                mock.patch.object(cm_kugou, "playback_enabled", return_value=False), \
                mock.patch.object(cm_ytmusic, "playback_enabled", return_value=False):
            self.assertEqual(self.get(CATALOG, token), (200, {
                "version": 1,
                "sources": [{"id": "currentmusic-engine", "name": "流声引擎", "platforms": ["netease"]}],
            }))
        with mock.patch.object(cm_qq_playback, "playback_enabled", return_value=True), \
                mock.patch.object(cm_kugou, "playback_enabled", return_value=True), \
                mock.patch.object(cm_ytmusic, "playback_enabled", return_value=True):
            self.assertEqual(self.get(CATALOG, token), (200, {
                "version": 1,
                "sources": [{"id": "currentmusic-engine", "name": "流声引擎",
                             "platforms": ["netease", "qqmusic", "kugou", "ytmusic"]}],
            }))
        self.assertEqual(self.get(CATALOG + "/unknown/resolve?id=123", token)[0], 404)
        self.assertEqual(self.get(RESOLVE + "?platform=spotify&id=123", token)[0], 400)

    def test_resolver_uses_existing_playback_policy(self):
        token, _ = self.account()
        audio = {"url": "https://audio.example.test/song.flac", "level": "lossless", "type": "flac"}
        with mock.patch.object(cm_server, "resolve_play_url", return_value=audio) as resolve:
            self.assertEqual(self.get(RESOLVE + "?id=bad", token)[0], 400)
            self.assertEqual(self.get(RESOLVE + "?id=123&refresh=1&supportsDolby=1&cn=1", token), (200, audio))
            self.assertEqual(resolve.call_args.args, (123, "auto"))
            self.assertTrue(resolve.call_args.kwargs["refresh"])
            self.assertTrue(resolve.call_args.kwargs["supports_dolby"])
            self.assertFalse(resolve.call_args.kwargs["cn_ip"])
        with mock.patch.object(cm_server, "resolve_play_url", side_effect=PlaybackMatchError("fixture")):
            self.assertEqual(self.get(RESOLVE + "?id=123&level=lossless", token),
                             (502, {"error": "fixture", "code": "playback_match_failed"}))

    def test_kugou_platform_resolver(self):
        token, _ = self.account()
        track_id = "a" * 32 + "-123456"
        resolved = {
            "url": "https://music.example.test/cm/kugou/media/" + "b" * 32,
            "quality": "lossless",
            "format": "flac",
            "bitrate": 980000,
            "expiresIn": 480,
        }
        with mock.patch.object(cm_kugou, "playback_enabled", return_value=False):
            status, body = self.get(f"{RESOLVE}?platform=kugou&id={track_id}", token)
            self.assertEqual(status, 404)
            self.assertEqual(body["code"], "unsupported_operation")

        with mock.patch.object(cm_kugou, "playback_enabled", return_value=True), \
                mock.patch.object(cm_kugou, "authorized_user", return_value=False):
            status, body = self.get(f"{RESOLVE}?platform=kugou&id={track_id}", token)
            self.assertEqual(status, 403)
            self.assertEqual(body["code"], "account_access_restricted")

        with mock.patch.object(cm_kugou, "playback_enabled", return_value=True), \
                mock.patch.object(cm_kugou, "resolve", return_value=resolved) as kg_resolve:
            status, body = self.get(f"{RESOLVE}?platform=kugou&id={track_id.upper()}&level=lossless", token)
            self.assertEqual(status, 200)
            self.assertEqual(body["url"], resolved["url"])
            self.assertEqual(body["level"], "lossless")
            self.assertEqual(body["type"], "flac")
            self.assertEqual(body["br"], 980000)
            self.assertEqual(body["expi"], 480)
            self.assertEqual(body["provider"], "kugou")
            self.assertEqual(body["source"], "currentmusic-engine:kugou")
            self.assertEqual(kg_resolve.call_args.args[:2], (track_id, "lossless"))
            self.assertTrue(kg_resolve.call_args.kwargs["allow_hash_lookup"])

        with mock.patch.object(cm_kugou, "playback_enabled", return_value=True), \
                mock.patch.object(cm_kugou, "resolve",
                                  side_effect=cm_kugou.Error(403, "playback_unavailable", "酷狗未返回可验证的完整音频")):
            status, body = self.get(f"{RESOLVE}?platform=kugou&id={track_id}&level=lossless", token)
            self.assertEqual(status, 403)
            self.assertEqual(body["code"], "playback_unavailable")

        # Numeric albumAudioId-only lookup works via _lx_track -> _details.
        dummy_resource = {"id": track_id, "durationMs": 240000}
        with mock.patch.object(cm_kugou, "_details", return_value={track_id: (dummy_resource, {}, {})}) as details:
            matched = cm_kugou._lx_track("123456", "cookie")
            self.assertEqual(matched[0]["id"], track_id)
            details.assert_called_once_with(["123456"])
        with mock.patch.object(cm_kugou, "playback_enabled", return_value=True), \
                mock.patch.object(cm_kugou, "resolve", return_value=resolved) as kg_resolve:
            status, body = self.get(f"{RESOLVE}?platform=kugou&id=123456&level=auto", token)
            self.assertEqual(status, 200)
            self.assertEqual(kg_resolve.call_args.args[:2], ("123456", "auto"))
            self.assertTrue(kg_resolve.call_args.kwargs["allow_hash_lookup"])

        # Missing both id and title returns 400.
        with mock.patch.object(cm_kugou, "playback_enabled", return_value=True):
            status, body = self.get(f"{RESOLVE}?platform=kugou", token)
            self.assertEqual(status, 400)
            self.assertEqual(body["code"], "invalid_input")

        # Metadata match returns matched payload mirroring ytmusic.
        kg_matched = {
            **resolved,
            "provider": "kugou",
            "id": track_id,
            "durationMs": 258000,
            "sourceTitle": "Wonderwall",
            "expectedDurationMs": 259000,
        }
        with mock.patch.object(cm_kugou, "playback_enabled", return_value=True), \
                mock.patch.object(cm_kugou, "resolve_match", return_value=kg_matched) as kg_match:
            status, body = self.get(
                f"{RESOLVE}?platform=kugou&title=Wonderwall&artist=Oasis&durationMs=259000&level=auto", token)
            self.assertEqual(status, 200)
            self.assertEqual(body["level"], "matched")
            self.assertEqual(body["quality"], "lossless")
            self.assertEqual(body["matchSource"], "kugou")
            self.assertEqual(body["provider"], "kugou")
            self.assertEqual(body["source"], "currentmusic-engine:kugou")
            self.assertEqual(body["sourceId"], track_id)
            self.assertEqual(body["sourceTitle"], "Wonderwall")
            self.assertEqual(body["expectedDurationMs"], 259000)
            kg_match.assert_called_once()

        with mock.patch.object(cm_kugou, "playback_enabled", return_value=True), \
                mock.patch.object(cm_kugou, "resolve_match",
                                  side_effect=cm_kugou.Error(502, "playback_match_failed", "酷狗概念版未匹配到可播放曲目")):
            status, body = self.get(
                f"{RESOLVE}?platform=kugou&title=Wonderwall&artist=Oasis&durationMs=259000", token)
            self.assertEqual(status, 502)
            self.assertEqual(body["code"], "playback_match_failed")

    def test_ytmusic_platform_direct_and_metadata_match(self):
        token, _ = self.account()
        resolved = {
            "url": "https://music.example.test/cm/ytmusic/media/" + "c" * 32,
            "provider": "ytmusic",
            "id": "hpSrLjc5SMs",
            "quality": "high",
            "format": "webm",
            "codec": "opus",
            "bitrate": 135000,
            "durationMs": 258000,
            "expiresIn": 300,
            "usedLoginCookies": True,
        }
        with mock.patch.object(cm_ytmusic, "playback_enabled", return_value=False):
            status, body = self.get(f"{RESOLVE}?platform=ytmusic&id=hpSrLjc5SMs", token)
            self.assertEqual(status, 404)
            self.assertEqual(body["code"], "unsupported_operation")

        with mock.patch.object(cm_ytmusic, "playback_enabled", return_value=True):
            status, body = self.get(f"{RESOLVE}?platform=ytmusic", token)
            self.assertEqual(status, 400)
            self.assertEqual(body["code"], "invalid_input")

        with mock.patch.object(cm_ytmusic, "playback_enabled", return_value=True), \
                mock.patch.object(cm_ytmusic, "resolve", return_value=resolved) as yt_resolve:
            status, body = self.get(f"{RESOLVE}?platform=ytmusic&id=hpSrLjc5SMs&level=exhigh&format=opus", token)
            self.assertEqual(status, 200)
            self.assertEqual(body["url"], resolved["url"])
            self.assertEqual(body["level"], "high")
            self.assertEqual(body["quality"], "high")
            self.assertEqual(body["type"], "webm")
            self.assertEqual(body["codec"], "opus")
            self.assertEqual(body["br"], 135000)
            self.assertEqual(body["expi"], 300)
            self.assertEqual(body["provider"], "ytmusic")
            self.assertEqual(body["source"], "currentmusic-engine:ytmusic")
            self.assertEqual(body["sourceId"], "hpSrLjc5SMs")
            self.assertNotIn("matchSource", body)
            self.assertEqual(yt_resolve.call_args.args[0],
                             {"id": "hpSrLjc5SMs", "quality": "high", "format": "opus"})

        # Metadata match filters out cover/live pollution and picks the studio track.
        candidates = {
            "items": [
                {"id": "BadCover123", "name": "Wonderwall (Live Cover)", "artists": "Oasis", "durationMs": 258000},
                {"id": "ShortClip12", "name": "Wonderwall", "artists": "Oasis", "durationMs": 60000},
                {"id": "hpSrLjc5SMs", "name": "Wonderwall", "artists": "Oasis", "durationMs": 258000},
            ]
        }
        with mock.patch.object(cm_ytmusic, "playback_enabled", return_value=True), \
                mock.patch.object(cm_ytmusic, "search", return_value=candidates), \
                mock.patch.object(cm_ytmusic, "resolve", return_value=resolved):
            status, body = self.get(
                f"{RESOLVE}?platform=ytmusic&title=Wonderwall&artist=Oasis&durationMs=259000&level=auto", token)
            self.assertEqual(status, 200)
            self.assertEqual(body["level"], "matched")
            self.assertEqual(body["matchSource"], "ytmusic")
            self.assertEqual(body["source"], "currentmusic-engine:ytmusic")
            self.assertEqual(body["sourceTitle"], "Wonderwall")
            self.assertEqual(body["expectedDurationMs"], 259000)

        with mock.patch.object(cm_ytmusic, "playback_enabled", return_value=True), \
                mock.patch.object(cm_ytmusic, "search", return_value={"items": [candidates["items"][0]]}):
            status, body = self.get(
                f"{RESOLVE}?platform=ytmusic&title=Wonderwall&artist=Oasis&durationMs=259000", token)
            self.assertEqual(status, 502)
            self.assertEqual(body["code"], "playback_match_failed")

    def test_qqmusic_platform_resolver(self):
        token, _ = self.account()
        resolved = {
            "url": "https://music.example.test/cm/qqmusic/media/" + "q" * 32,
            "id": "004UgE7o1Gvsui",
            "quality": "master",
            "format": "flac",
            "bitrate": 6100000,
            "size": 205223732,
            "durationMs": 269000,
            "expiresIn": 480,
        }
        with mock.patch.object(cm_qq_playback, "playback_enabled", return_value=False):
            status, body = self.get(f"{RESOLVE}?platform=qqmusic&id=004UgE7o1Gvsui", token)
            self.assertEqual(status, 404)
            self.assertEqual(body["code"], "unsupported_operation")

        with mock.patch.object(cm_qq_playback, "playback_enabled", return_value=True), \
                mock.patch.object(cm_qq_playback, "authorized_user", return_value=False):
            status, body = self.get(f"{RESOLVE}?platform=qqmusic&id=004UgE7o1Gvsui", token)
            self.assertEqual(status, 403)
            self.assertEqual(body["code"], "account_access_restricted")

        with mock.patch.object(cm_qq_playback, "playback_enabled", return_value=True):
            status, body = self.get(f"{RESOLVE}?platform=qqmusic", token)
            self.assertEqual(status, 400)
            self.assertEqual(body["code"], "invalid_input")

        with mock.patch.object(cm_qq_playback, "playback_enabled", return_value=True), \
                mock.patch.object(cm_qq_playback, "resolve", return_value=resolved) as qq_resolve:
            status, body = self.get(f"{RESOLVE}?platform=qqmusic&id=004UgE7o1Gvsui&level=master", token)
            self.assertEqual(status, 200)
            self.assertEqual(body["url"], resolved["url"])
            self.assertEqual(body["level"], "master")
            self.assertEqual(body["quality"], "master")
            self.assertEqual(body["type"], "flac")
            self.assertEqual(body["provider"], "qqmusic")
            self.assertEqual(body["source"], "currentmusic-engine:qqmusic")
            self.assertEqual(body["sourceId"], "004UgE7o1Gvsui")
            self.assertNotIn("matchSource", body)
            self.assertEqual(qq_resolve.call_args.args[:2], ("004UgE7o1Gvsui", "master"))
            self.assertFalse(qq_resolve.call_args.kwargs["supports_dtsx"])
            self.assertTrue(qq_resolve.call_args.kwargs["allow_direct"])
            self.assertFalse(qq_resolve.call_args.kwargs["force_proxy"])

            status, _ = self.get(f"{RESOLVE}?platform=qqmusic&id=004UgE7o1Gvsui&level=auto&supportsDtsX=1", token)
            self.assertEqual(status, 200)
            self.assertTrue(qq_resolve.call_args.kwargs["supports_dtsx"])
            self.assertFalse(qq_resolve.call_args.kwargs["supports_dolby"])

            status, _ = self.get(f"{RESOLVE}?platform=qqmusic&id=004UgE7o1Gvsui&level=auto&supportsDolby=1&supports360ra=1&strict=1", token)
            self.assertEqual(status, 200)
            self.assertTrue(qq_resolve.call_args.kwargs["supports_dolby"])
            self.assertTrue(qq_resolve.call_args.kwargs["supports_360ra"])
            self.assertTrue(qq_resolve.call_args.kwargs["strict"])

            status, _ = self.get(f"{RESOLVE}?platform=qqmusic&id=004UgE7o1Gvsui&level=lossless&refresh=1", token)
            self.assertEqual(status, 200)
            self.assertTrue(qq_resolve.call_args.kwargs["force_proxy"])

            status, _ = self.get(f"{RESOLVE}?platform=qqmusic&id=004UgE7o1Gvsui&level=lossless&proxy=1", token)
            self.assertEqual(status, 200)
            self.assertTrue(qq_resolve.call_args.kwargs["force_proxy"])

        direct_resolved = {
            **resolved,
            "url": "https://aqqmusic.tc.qq.com/F000004UgE7o1Gvsui.flac?vkey=abc&uin=123",
            "proxyUrl": resolved["url"],
            "delivery": "direct",
            "host": "aqqmusic.tc.qq.com",
        }
        with mock.patch.object(cm_qq_playback, "playback_enabled", return_value=True), \
                mock.patch.object(cm_qq_playback, "resolve", return_value=direct_resolved):
            status, body = self.get(f"{RESOLVE}?platform=qqmusic&id=004UgE7o1Gvsui&level=lossless", token)
            self.assertEqual(status, 200)
            self.assertEqual(body["delivery"], "direct")
            self.assertEqual(body["host"], "aqqmusic.tc.qq.com")
            self.assertEqual(body["proxyUrl"], resolved["url"])

        qq_matched = {
            **resolved,
            "provider": "qqmusic",
            "sourceTitle": "Reply",
            "expectedDurationMs": 269000,
        }
        with mock.patch.object(cm_qq_playback, "playback_enabled", return_value=True), \
                mock.patch.object(cm_qq_playback, "resolve_match", return_value=qq_matched) as qq_match:
            status, body = self.get(
                f"{RESOLVE}?platform=qqmusic&title=Reply&artist=livetune&durationMs=269000&level=auto", token)
            self.assertEqual(status, 200)
            self.assertEqual(body["level"], "matched")
            self.assertEqual(body["quality"], "master")
            self.assertEqual(body["matchSource"], "qqmusic")
            self.assertEqual(body["sourceTitle"], "Reply")
            self.assertEqual(body["expectedDurationMs"], 269000)
            qq_match.assert_called_once()
            self.assertFalse(qq_match.call_args.kwargs["supports_dtsx"])
            self.assertTrue(qq_match.call_args.kwargs["allow_direct"])
            self.assertFalse(qq_match.call_args.kwargs["force_proxy"])
