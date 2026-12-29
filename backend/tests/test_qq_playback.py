"""Unit tests for server-side Cookie-injected QQ Music playback & scoped media proxy."""
from http.server import BaseHTTPRequestHandler, ThreadingHTTPServer
import io
import json
import os
import sys
import threading
import time
import unittest
from pathlib import Path
from unittest import mock

sys.path.insert(0, str(Path(__file__).resolve().parents[1]))
import cm_qq
import cm_qq_playback
import cm_qq_catalog


class _DummyWfile:
    def __init__(self):
        self.buf = io.BytesIO()

    def write(self, data):
        return self.buf.write(data)


class _DummyHandler:
    def __init__(self, headers=None, head_only=False, client_ip="198.51.100.10"):
        self.headers = headers or {}
        self.head_only = head_only
        self.client_address = (client_ip, 12345)
        self.status = None
        self.sent_headers = {}
        self.wfile = _DummyWfile()
        self.close_connection = False

    def send_response(self, code):
        self.status = code

    def send_header(self, k, v):
        self.sent_headers[k] = v

    def end_headers(self):
        pass


class _FakeCdnResponse:
    def __init__(self, status=206, headers=None, body=b"fLaC\x00\x00\x00\x22\x00\x00\x00\x00\x00\x00\x00\x00"):
        self.status = status
        self.headers = headers or {}
        self._buf = io.BytesIO(body)

    def read(self, n=-1):
        return self._buf.read(n)

    def __enter__(self):
        return self

    def __exit__(self, *args):
        return False


class _FakeUpstream(BaseHTTPRequestHandler):
    def log_message(self, *args):
        pass

    def do_GET(self):
        self.server.calls.append((self.path, dict(self.headers)))
        if "type=hires" in self.path or ("id=nodtsx" in self.path and "type=dtsx" in self.path) or ("id=nodolby" in self.path and "type=dolby" in self.path):
            payload = {"result": 400, "errMsg": "unavailable tier"}
        elif "id=unauth" in self.path:
            payload = {"result": 301, "errMsg": "not logged in"}
        elif "id=preview" in self.path:
            payload = {"result": 100, "data": "http://aqqmusic.tc.qq.com/RS0200preview.mp3?vkey=secret&uin=123"}
        elif "id=badhost" in self.path:
            payload = {"result": 100, "data": "http://evil.example.com/F00000bad.flac?vkey=secret"}
        elif "type=dolby" in self.path:
            payload = {"result": 100, "data": "http://aqqmusic.tc.qq.com/D003000hz9HV03wQtM.mp4?vkey=secretvkey&uin=999999"}
        elif "type=360ra" in self.path:
            payload = {"result": 100, "data": "http://aqqmusic.tc.qq.com/RA04000hz9HV03wQtM.mp4?vkey=secretvkey&uin=999999"}
        elif "type=dtsx" in self.path:
            payload = {"result": 100, "data": "http://aqqmusic.tc.qq.com/DT03000hz9HV03wQtM.mp4?vkey=secretvkey&uin=999999"}
        elif "type=nac" in self.path:
            payload = {"result": 100, "data": "http://aqqmusic.tc.qq.com/TL01000hz9HV03wQtM.nac?vkey=secretvkey&uin=999999"}
        else:
            ext = "flac" if any(k in self.path for k in ("master", "atmos2", "atmos", "flac")) else "ogg" if "ogg" in self.path else "m4a" if "m4a" in self.path else "mp3"
            payload = {"result": 100, "data": f"http://aqqmusic.tc.qq.com/F000004UgE7o1Gvsui.{ext}?vkey=secretvkey&uin=999999"}
        raw = json.dumps(payload).encode()
        self.send_response(200)
        self.send_header("Content-Type", "application/json")
        self.send_header("Content-Length", str(len(raw)))
        self.end_headers()
        self.wfile.write(raw)


class QqPlaybackTests(unittest.TestCase):
    @classmethod
    def setUpClass(cls):
        cls.server = ThreadingHTTPServer(("127.0.0.1", 0), _FakeUpstream)
        cls.server.calls = []
        cls.port = cls.server.server_address[1]
        cls.thread = threading.Thread(target=cls.server.serve_forever, daemon=True)
        cls.thread.start()

    @classmethod
    def tearDownClass(cls):
        cls.server.shutdown()
        cls.server.server_close()
        cls.thread.join(3)

    def setUp(self):
        self.server.calls.clear()
        with cm_qq_playback._ticket_lock:
            cm_qq_playback._tickets.clear()
        with cm_qq_playback._direct_rate_lock:
            cm_qq_playback._direct_rate_buckets.clear()

    def test_base_and_flags(self):
        with mock.patch.dict(os.environ, {"CM_QQ_PLAYBACK_BASE": f"http://127.0.0.1:{self.port}", "CM_QQ_PLAYBACK": "1"}):
            self.assertEqual(cm_qq_playback.base(), f"http://127.0.0.1:{self.port}")
            self.assertTrue(cm_qq_playback.playback_enabled())
            caps = cm_qq_playback.capabilities()
            self.assertTrue(caps["playback"])
            self.assertTrue(caps["serverCookie"])
            self.assertIn("dolby", caps["qualities"])
            self.assertIn("360ra", caps["qualities"])
            self.assertIn("dtsx", caps["qualities"])
            self.assertIn("master", caps["qualities"])
            self.assertIn("atmos", caps["qualities"])
            self.assertIn("atmos2", caps["qualities"])
            self.assertIn("nac", caps["qualities"])
            self.assertIn("ogg320", caps["qualities"])

        for bad in ("https://127.0.0.1:3300", "http://example.com:3300", "http://127.0.0.1:3300/path", "http://user:pass@127.0.0.1:3300"):
            with mock.patch.dict(os.environ, {"CM_QQ_PLAYBACK_BASE": bad, "CM_QQ_PLAYBACK": "1"}):
                self.assertEqual(cm_qq_playback.base(), "")
                self.assertFalse(cm_qq_playback.playback_enabled())

    def test_cdn_validation_rejects_preview_and_untrusted_hosts(self):
        self.assertTrue(cm_qq_playback._cdn_url("http://aqqmusic.tc.qq.com/AI00000r2OOT4Egw4t.flac?vkey=abc"))
        self.assertTrue(cm_qq_playback._cdn_url("https://stream.qqmusic.qq.com/F000abc.flac"))
        self.assertFalse(cm_qq_playback._cdn_url("http://aqqmusic.tc.qq.com/RS0200preview.mp3?vkey=abc"))
        self.assertFalse(cm_qq_playback._cdn_url("http://127.0.0.1/F000abc.flac"))
        self.assertFalse(cm_qq_playback._cdn_url("http://evil.example.com/F000abc.flac"))
        self.assertFalse(cm_qq_playback._cdn_url("http://user:pass@aqqmusic.tc.qq.com/F000abc.flac"))

    def test_netease_level_mapping(self):
        self.assertEqual(cm_qq_playback.map_netease_level("dolby"), "dolby")
        self.assertEqual(cm_qq_playback.map_netease_level("360ra"), "360ra")
        self.assertEqual(cm_qq_playback.map_netease_level("qq_360ra"), "360ra")
        self.assertEqual(cm_qq_playback.map_netease_level("dtsx"), "dtsx")
        self.assertEqual(cm_qq_playback.map_netease_level("qq_dts_x"), "dtsx")
        self.assertEqual(cm_qq_playback.map_netease_level("jymaster"), "master")
        self.assertEqual(cm_qq_playback.map_netease_level("jyeffect"), "atmos2")
        self.assertEqual(cm_qq_playback.map_netease_level("sky"), "atmos")
        self.assertEqual(cm_qq_playback.map_netease_level("vivid"), "atmos")
        self.assertEqual(cm_qq_playback.map_netease_level("hires"), "hires")
        self.assertEqual(cm_qq_playback.map_netease_level("lossless"), "lossless")
        self.assertEqual(cm_qq_playback.map_netease_level("exhigh"), "exhigh")
        self.assertEqual(cm_qq_playback.map_netease_level("higher"), "ogg192")
        self.assertEqual(cm_qq_playback.map_netease_level("nac"), "nac")
        self.assertEqual(cm_qq_playback.map_netease_level("qq_nac"), "nac")
        self.assertEqual(cm_qq_playback.map_netease_level("standard"), "standard")
        self.assertEqual(cm_qq_playback.map_netease_level("auto"), "auto")

    def test_resolve_direct_and_never_leaks_cookie_or_vkey(self):
        verified = {"format": "flac", "mime": "audio/flac", "size": 205223732, "durationMs": 269000, "bitrate": 6100000}
        with mock.patch.dict(os.environ, {"CM_QQ_PLAYBACK_BASE": f"http://127.0.0.1:{self.port}", "CM_QQ_PLAYBACK": "1"}), \
                mock.patch.object(cm_qq_playback, "_verify_stream", return_value=verified):
            out = cm_qq_playback.resolve("004UgE7o1Gvsui", "master", 42, "https://music.example.test")
            self.assertEqual(out["quality"], "master")
            self.assertEqual(out["format"], "flac")
            self.assertEqual(out["size"], 205223732)
            self.assertTrue(out["url"].startswith("https://music.example.test/cm/qqmusic/media/"))
            self.assertNotIn("vkey", out["url"])
            self.assertNotIn("uin", out["url"])
            # Upstream call carries no client Cookie or X-QQ-Session.
            self.assertTrue(self.server.calls)
            for _path, hdrs in self.server.calls:
                lower = {k.lower() for k in hdrs}
                self.assertNotIn("cookie", lower)
                self.assertNotIn("x-qq-session", lower)

            # Auto ladder skips spatial tiers by default and starts at master.
            out_auto = cm_qq_playback.resolve("004UgE7o1Gvsui", "auto", 42, "https://music.example.test")
            self.assertEqual(out_auto["quality"], "master")

            # Spatial priority order in auto: dolby > 360ra > dtsx > master > atmos > atmos2 > ...
            out_dolby_auto = cm_qq_playback.resolve(
                "004UgE7o1Gvsui", "auto", 42, "https://music.example.test",
                supports_dolby=True, supports_360ra=True, supports_dtsx=True,
            )
            self.assertEqual(out_dolby_auto["quality"], "dolby")

            out_ra_auto = cm_qq_playback.resolve(
                "nodolby", "auto", 42, "https://music.example.test",
                supports_dolby=True, supports_360ra=True, supports_dtsx=True,
            )
            self.assertEqual(out_ra_auto["quality"], "360ra")

            # When client declares supports_dtsx=True, auto tries dtsx first and falls back to master if absent.
            out_dtsx_auto = cm_qq_playback.resolve(
                "004UgE7o1Gvsui", "auto", 42, "https://music.example.test", supports_dtsx=True
            )
            self.assertEqual(out_dtsx_auto["quality"], "dtsx")

            out_nodtsx = cm_qq_playback.resolve(
                "nodtsx", "auto", 42, "https://music.example.test", supports_dtsx=True
            )
            self.assertEqual(out_nodtsx["quality"], "master")

            # Default strict=False gracefully falls back down the official ladder.
            out_hires_fb = cm_qq_playback.resolve("004UgE7o1Gvsui", "hires", 42, "https://music.example.test")
            self.assertEqual(out_hires_fb["quality"], "lossless")

            # Strict missing tier fails with playback_unavailable.
            with self.assertRaises(cm_qq_playback.Error) as ctx:
                cm_qq_playback.resolve("004UgE7o1Gvsui", "hires", 42, "https://music.example.test", strict=True)
            self.assertEqual((ctx.exception.status, ctx.exception.code), (403, "playback_unavailable"))

            # Upstream unauthenticated 301 maps to 503 qq_session_unavailable.
            with self.assertRaises(cm_qq_playback.Error) as ctx:
                cm_qq_playback.resolve("unauth", "lossless", 42, "https://music.example.test")
            self.assertEqual((ctx.exception.status, ctx.exception.code), (503, "qq_session_unavailable"))

            # Preview / untrusted host are rejected under strict single-tier probe.
            for bad_id in ("preview", "badhost"):
                with self.assertRaises(cm_qq_playback.Error) as ctx:
                    cm_qq_playback.resolve(bad_id, "lossless", 42, "https://music.example.test", strict=True)
                self.assertEqual(ctx.exception.code, "playback_unavailable")

        # Verify magic format for NAC and codec checks for Dolby/360RA/Atmos.
        self.assertEqual(cm_qq_playback._magic_format(b"NAC_\x3f\x80\x00\x00"), ("nac", "application/octet-stream"))
        with mock.patch.object(cm_qq_playback, "_range_peek", return_value=("nac", "application/octet-stream", 2049875)):
            nac = cm_qq_playback._verify_stream("http://aqqmusic.tc.qq.com/TL01abc.nac", level="nac")
            self.assertEqual(nac["format"], "nac")
            self.assertEqual(nac["size"], 2049875)
        with mock.patch.object(cm_qq_playback, "_range_peek", return_value=("m4a", "audio/mp4", 12082417)), \
                mock.patch.object(cm_qq_playback, "_probe", return_value=("eac3", 215000, 448292, 12082417)):
            self.assertEqual(cm_qq_playback._verify_stream("http://aqqmusic.tc.qq.com/D001abc.mp4", level="dolby")["format"], "mp4")
            self.assertIsNone(cm_qq_playback._verify_stream("http://aqqmusic.tc.qq.com/D001abc.mp4", level="360ra"))
            self.assertIsNone(cm_qq_playback._verify_stream("http://aqqmusic.tc.qq.com/D001abc.mp4", level="m4a"))
        with mock.patch.object(cm_qq_playback, "_range_peek", return_value=("m4a", "audio/mp4", 30761192)), \
                mock.patch.object(cm_qq_playback, "_probe", return_value=("mpegh_3d_audio", 153000, 1608866, 30761192)):
            self.assertEqual(cm_qq_playback._verify_stream("http://aqqmusic.tc.qq.com/RA04abc.mp4", level="360ra")["format"], "mp4")
            self.assertIsNone(cm_qq_playback._verify_stream("http://aqqmusic.tc.qq.com/RA04abc.mp4", level="dolby"))
        with mock.patch.object(cm_qq_playback, "_range_peek", return_value=("ogg", "audio/ogg", 29453915)), \
                mock.patch.object(cm_qq_playback, "_probe", return_value=("vorbis", 215000, 1092828, 29453915)):
            self.assertEqual(cm_qq_playback._verify_stream("http://aqqmusic.tc.qq.com/Q003abc.ogg", level="atmos")["format"], "ogg")

    def test_resolve_match_filters_pollution_and_uses_catalog(self):
        verified = {"format": "flac", "mime": "audio/flac", "size": 64719323, "durationMs": 269000, "bitrate": 1920000}
        catalog_result = {
            "songs": [
                {"id": "00badcover", "name": "Reply (Cover)", "artists": "Other", "duration": 269000},
                {"id": "00badshort", "name": "Reply", "artists": "livetune", "duration": 60000},
                {"id": "004UgE7o1Gvsui", "name": "Reply", "artists": "livetune / 夏吉ゆうこ", "duration": 269000},
            ]
        }
        with mock.patch.dict(os.environ, {"CM_QQ_PLAYBACK_BASE": f"http://127.0.0.1:{self.port}", "CM_QQ_PLAYBACK": "1"}), \
                mock.patch.object(cm_qq, "BASE", "http://127.0.0.1:3200"), \
                mock.patch.object(cm_qq_catalog, "read", return_value=catalog_result) as cat_read, \
                mock.patch.object(cm_qq_playback, "_verify_stream", return_value=verified):
            out = cm_qq_playback.resolve_match("Reply", "livetune", 269000, "lossless", uid=7, origin="https://music.example.test")
            self.assertEqual(out["provider"], "qqmusic")
            self.assertEqual(out["id"], "004UgE7o1Gvsui")
            self.assertEqual(out["sourceTitle"], "Reply")
            self.assertEqual(out["expectedDurationMs"], 269000)
            cat_read.assert_called_once()

    def test_stream_head_401_falls_back_to_range_and_enforces_ticket_auth(self):
        token = cm_qq_playback._issue("http://aqqmusic.tc.qq.com/AI00000r2OOT4Egw4t.flac?vkey=secret", 99, "audio/flac", size=205223732)
        with mock.patch.dict(os.environ, {"CM_QQ_PLAYBACK_BASE": f"http://127.0.0.1:{self.port}", "CM_QQ_PLAYBACK": "1"}):
            # HEAD gets 401 -> retries GET Range: bytes=0-0 -> returns 200 with Content-Length.
            seq = [
                _FakeCdnResponse(status=401, headers={}),
                _FakeCdnResponse(status=206, headers={"Content-Range": "bytes 0-0/205223732", "Content-Length": "1"}, body=b"f"),
            ]
            with mock.patch.object(cm_qq_playback._opener, "open", side_effect=seq):
                handler = _DummyHandler(head_only=True)
                cm_qq_playback.stream(handler, token, lambda uid: uid == 99)
                self.assertEqual(handler.status, 200)
                self.assertEqual(handler.sent_headers["Content-Length"], "205223732")
                self.assertEqual(handler.sent_headers["Content-Type"], "audio/flac")
                self.assertEqual(handler.sent_headers["Cache-Control"], "no-store")
                self.assertEqual(handler.sent_headers["Referrer-Policy"], "no-referrer")

            # Unauthorized user -> 403.
            with self.assertRaises(cm_qq_playback.Error) as ctx:
                cm_qq_playback.stream(_DummyHandler(), token, lambda uid: False)
            self.assertEqual((ctx.exception.status, ctx.exception.code), (403, "account_access_restricted"))

            # GET Range -> 206 streams exact bytes.
            body_bytes = b"fLaC0123456789ab"
            with mock.patch.object(
                cm_qq_playback._opener,
                "open",
                return_value=_FakeCdnResponse(
                    status=206,
                    headers={"Content-Range": "bytes 0-15/205223732", "Content-Length": "16"},
                    body=body_bytes,
                ),
            ):
                handler = _DummyHandler(headers={"Range": "bytes=0-15"})
                cm_qq_playback.stream(handler, token, lambda uid: uid == 99)
                self.assertEqual(handler.status, 206)
                self.assertEqual(handler.wfile.buf.getvalue(), body_bytes)

            # Expired ticket -> 410.
            with cm_qq_playback._ticket_lock:
                cm_qq_playback._tickets[token].expires = time.monotonic() - 1
            with self.assertRaises(cm_qq_playback.Error) as ctx:
                cm_qq_playback.stream(_DummyHandler(), token, lambda uid: uid == 99)
            self.assertEqual((ctx.exception.status, ctx.exception.code), (410, "qq_media_expired"))

    def test_dtsx_probe_codec_tag_and_stream_verification(self):
        fake_proc = mock.Mock()
        fake_proc.stdout = json.dumps({
            "streams": [{"codec_tag_string": "dtsx"}],
            "format": {"duration": "107.136000", "bit_rate": "223847", "size": "3019066"},
        }).encode()
        with mock.patch("subprocess.run", return_value=fake_proc):
            codec, duration, bitrate, size = cm_qq_playback._probe("http://aqqmusic.tc.qq.com/DT03abc.mp4")
        self.assertEqual((codec, duration, bitrate, size), ("dtsx", 107136, 223847, 3019066))

        with mock.patch.object(cm_qq_playback, "_range_peek", return_value=("m4a", "audio/mp4", 3019066)), \
                mock.patch.object(cm_qq_playback, "_probe", return_value=("dtsx", 107136, 223847, 3019066)):
            ok = cm_qq_playback._verify_stream("http://aqqmusic.tc.qq.com/DT03abc.mp4", level="dtsx")
            self.assertEqual(ok, {"format": "mp4", "mime": "audio/mp4", "size": 3019066, "durationMs": 107136, "bitrate": 223847})
            # m4a tier must reject DTS:X streams.
            self.assertIsNone(cm_qq_playback._verify_stream("http://aqqmusic.tc.qq.com/DT03abc.mp4", level="m4a"))

        with mock.patch.object(cm_qq_playback, "_range_peek", return_value=("m4a", "audio/mp4", 1278989)), \
                mock.patch.object(cm_qq_playback, "_probe", return_value=("aac", 107207, 93815, 1278989)):
            self.assertIsNone(cm_qq_playback._verify_stream("http://aqqmusic.tc.qq.com/C400abc.m4a", level="dtsx"))

    def test_direct_first_fallback_controls_and_security(self):
        verified = {"format": "flac", "mime": "audio/flac", "size": 64719323, "durationMs": 269000, "bitrate": 1920000}
        env = {
            "CM_QQ_PLAYBACK_BASE": f"http://127.0.0.1:{self.port}",
            "CM_QQ_PLAYBACK": "1",
            "CM_QQ_PLAYBACK_DIRECT": "1",
        }
        with mock.patch.dict(os.environ, env), \
                mock.patch.object(cm_qq_playback, "_verify_stream", return_value=verified):
            self.assertTrue(cm_qq_playback.capabilities()["direct"])

            # allow_direct=False stays strictly proxy even when global toggle is on.
            proxied = cm_qq_playback.resolve("004UgE7o1Gvsui", "lossless", 42, "https://music.example.test")
            self.assertEqual(proxied["delivery"], "proxy")
            self.assertTrue(proxied["url"].startswith("https://music.example.test/cm/qqmusic/media/"))
            self.assertNotIn("proxyUrl", proxied)

            # allow_direct=True with HTTPS probe success returns direct URL + backup proxyUrl.
            with mock.patch.object(cm_qq_playback, "_range_peek", return_value=("flac", "audio/flac", 64719323)) as peek:
                direct = cm_qq_playback.resolve(
                    "004UgE7o1Gvsui", "lossless", 42, "https://music.example.test", allow_direct=True
                )
                self.assertEqual(direct["delivery"], "direct")
                self.assertEqual(direct["host"], "aqqmusic.tc.qq.com")
                self.assertTrue(direct["url"].startswith("https://aqqmusic.tc.qq.com/"))
                self.assertTrue(direct["proxyUrl"].startswith("https://music.example.test/cm/qqmusic/media/"))
                peek.assert_called_once()
                self.assertTrue(peek.call_args.args[0].startswith("https://aqqmusic.tc.qq.com/"))

            # Primary host HTTPS probe fails -> falls over to alternate whitelist host.
            with mock.patch.object(
                cm_qq_playback, "_range_peek",
                side_effect=[("", "", 0), ("flac", "audio/flac", 64719323)],
            ) as peek:
                alt = cm_qq_playback.resolve(
                    "004UgE7o1Gvsui", "lossless", 42, "https://music.example.test", allow_direct=True
                )
                self.assertEqual(alt["delivery"], "direct")
                self.assertEqual(alt["host"], "ws.stream.qqmusic.qq.com")
                self.assertTrue(alt["url"].startswith("https://ws.stream.qqmusic.qq.com/"))
                self.assertEqual(peek.call_count, 2)

            # All HTTPS probes fail -> silently returns proxy.
            with mock.patch.object(cm_qq_playback, "_range_peek", return_value=("", "", 0)):
                fb = cm_qq_playback.resolve(
                    "004UgE7o1Gvsui", "lossless", 42, "https://music.example.test", allow_direct=True
                )
                self.assertEqual(fb["delivery"], "proxy")
                self.assertTrue(fb["url"].startswith("https://music.example.test/cm/qqmusic/media/"))
                self.assertNotIn("proxyUrl", fb)

            # force_proxy=True skips direct probe and returns proxy.
            with mock.patch.object(cm_qq_playback, "_range_peek") as peek:
                forced = cm_qq_playback.resolve(
                    "004UgE7o1Gvsui", "lossless", 42, "https://music.example.test",
                    allow_direct=True, force_proxy=True,
                )
                self.assertEqual(forced["delivery"], "proxy")
                peek.assert_not_called()

            # DTS:X mp4 container matches _range_peek's "m4a" magic result.
            dtsx_verified = {"format": "mp4", "mime": "audio/mp4", "size": 3019066, "durationMs": 107136, "bitrate": 223847}
            with mock.patch.object(cm_qq_playback, "_verify_stream", return_value=dtsx_verified), \
                    mock.patch.object(cm_qq_playback, "_range_peek", return_value=("m4a", "audio/mp4", 3019066)):
                dtsx = cm_qq_playback.resolve(
                    "004UgE7o1Gvsui", "dtsx", 42, "https://music.example.test", allow_direct=True
                )
                self.assertEqual(dtsx["delivery"], "direct")
                self.assertEqual(dtsx["format"], "mp4")

            # CM_QQ_PLAYBACK_DIRECT_TIERS restricts direct grants to allowed tiers.
            with mock.patch.dict(os.environ, {**env, "CM_QQ_PLAYBACK_DIRECT_TIERS": "lossless,exhigh"}), \
                    mock.patch.object(cm_qq_playback, "_range_peek", return_value=("flac", "audio/flac", 64719323)):
                m_out = cm_qq_playback.resolve(
                    "004UgE7o1Gvsui", "master", 42, "https://music.example.test", allow_direct=True
                )
                self.assertEqual(m_out["delivery"], "proxy")
                l_out = cm_qq_playback.resolve(
                    "004UgE7o1Gvsui", "lossless", 42, "https://music.example.test", allow_direct=True
                )
                self.assertEqual(l_out["delivery"], "direct")

            # Per-user direct rate limit degrades gracefully to proxy.
            with mock.patch.dict(os.environ, {**env, "CM_QQ_PLAYBACK_DIRECT_RPM": "2"}), \
                    mock.patch.object(cm_qq_playback, "_range_peek", return_value=("flac", "audio/flac", 64719323)):
                with cm_qq_playback._direct_rate_lock:
                    cm_qq_playback._direct_rate_buckets.clear()
                self.assertEqual(cm_qq_playback.resolve("004UgE7o1Gvsui", "lossless", 77, "https://music.example.test", allow_direct=True)["delivery"], "direct")
                self.assertEqual(cm_qq_playback.resolve("004UgE7o1Gvsui", "lossless", 77, "https://music.example.test", allow_direct=True)["delivery"], "direct")
                self.assertEqual(cm_qq_playback.resolve("004UgE7o1Gvsui", "lossless", 77, "https://music.example.test", allow_direct=True)["delivery"], "proxy")

            # MV stays strictly proxy even when direct playback is enabled.
            with mock.patch.object(cm_qq_playback, "_fetch_mv_url_from_playback", return_value="http://aqqmusic.tc.qq.com/mv.mp4?vkey=secret"):
                mv = cm_qq_playback.resolve_video("v0012345", 42, "https://music.example.test")
                self.assertTrue(mv["url"].startswith("https://music.example.test/cm/qqmusic/media/"))
                self.assertNotIn("vkey", mv["url"])


if __name__ == "__main__":
    unittest.main()
