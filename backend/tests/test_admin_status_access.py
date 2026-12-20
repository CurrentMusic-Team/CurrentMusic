import importlib.util
import json
from pathlib import Path
import sys
import tempfile
import threading
import time
import unittest
from http.client import HTTPConnection
from http.server import ThreadingHTTPServer
from unittest.mock import patch
from urllib.parse import urlsplit

ROOT = Path(__file__).resolve().parents[2]
sys.path.insert(0, str(ROOT / "backend"))
import cm_db
import cm_server

exporter_spec = importlib.util.spec_from_file_location("status_exporter", ROOT / "deploy/gatus/export-status.py")
exporter = importlib.util.module_from_spec(exporter_spec)
exporter_spec.loader.exec_module(exporter)


class ManagementAccessTest(unittest.TestCase):
    def setUp(self):
        self.directory = self.enterContext(tempfile.TemporaryDirectory())
        self.db_path = Path(self.directory) / "fixture.db"
        self.enterContext(patch.object(cm_db, "DB_PATH", str(self.db_path)))
        self.enterContext(patch.object(cm_server.cm_region, "note"))
        self.enterContext(patch.object(cm_server, "rate_limited", return_value=False))
        cm_db.init()
        self.owner, self.owner_token = self.account("owner", cm_db.set_owner)
        self.super, self.super_token = self.account("super", cm_db.set_super)
        self.admin, self.admin_token = self.account("admin", cm_db.set_admin)
        self.user, self.user_token = self.account("user")
        self.server = ThreadingHTTPServer(("127.0.0.1", 0), cm_server.Handler)
        self.addCleanup(self.server.server_close)
        threading.Thread(target=self.server.serve_forever, daemon=True).start()
        self.addCleanup(self.server.shutdown)

    def account(self, name, grant=None):
        uid = cm_db.create_user(name, "test-password", name)
        if grant:
            grant(uid)
        return uid, cm_db.issue_token(uid)

    def call(self, method, path, token=None, body=None):
        conn = HTTPConnection("127.0.0.1", self.server.server_port, timeout=5)
        headers = {"Content-Type": "application/json"}
        if token:
            headers["Authorization"] = "Bearer " + token
        try:
            conn.request(method, path, json.dumps(body) if body is not None else None, headers)
            response = conn.getresponse()
            data = response.read()
            return response.status, json.loads(data) if data else None
        finally:
            conn.close()

    def policy(self, uid, **overrides):
        path = f"/admin/access/users/{uid}"
        status, current = self.call("GET", path, self.super_token)
        self.assertEqual(status, 200)
        return self.call("PUT", path, self.super_token, {"revision": current["revision"], "overrides": overrides})

    def test_permissions_are_immediate_independent_and_hierarchy_protected(self):
        path = f"/admin/access/users/{self.admin}"
        self.assertEqual(self.call("GET", "/admin/access/me", self.user_token)[0], 403)
        self.assertEqual(self.call("GET", "/admin/access/me", self.admin_token)[0], 200)
        self.assertEqual(self.call("GET", path, self.admin_token)[0], 403)
        self.assertEqual(self.call("GET", f"/admin/access/users/{self.owner}", self.super_token)[0], 403)
        self.assertEqual(self.call("GET", f"/admin/access/users/{self.super}", self.owner_token)[0], 403)

        old_revision = self.call("GET", path, self.super_token)[1]["revision"]
        status, edited = self.policy(self.admin, **{"overview.read": False, "users.security": False})
        self.assertEqual(status, 200)
        self.assertEqual(edited["history"][0]["actorId"], self.super)
        self.assertEqual(self.call("GET", "/admin/overview", self.admin_token)[0], 403)
        self.assertEqual(self.call("GET", "/admin/users", self.admin_token)[0], 200)
        self.assertEqual(self.call("POST", f"/admin/users/{self.user}/disable", self.admin_token, {"on": True})[0], 403)
        self.assertEqual(self.call("POST", f"/admin/users/{self.user}/admin", self.admin_token, {"on": True})[0], 403)
        second, _ = self.account("peer", cm_db.set_admin)
        self.assertEqual(self.call("POST", f"/admin/users/{second}/password", self.admin_token,
                                   {"password": "fixture-password"})[0], 403)
        self.assertEqual(self.call("PUT", path, self.owner_token, {
            "revision": old_revision, "overrides": {"overview.read": True},
        })[0], 409)
        self.assertEqual(self.policy(self.admin, **{"overview.read": None})[0], 200)
        self.assertEqual(self.call("GET", "/admin/overview", self.admin_token)[0], 200)

    def test_user_capabilities_cover_direct_and_alias_routes(self):
        names = ("access.community", "access.rooms", "access.playback", "access.library", "access.chat", "access.developer")
        self.assertEqual(self.policy(self.user, **dict.fromkeys(names, False))[0], 200)
        paths = [("POST", "/posts"), ("GET", "/rooms"), ("GET", "/audio-sources"), ("GET", "/ncm/song/url?id=1"),
                 ("GET", "/ncm/comment?t=1&confirm=1"), ("GET", "/playlists"), ("GET", "/ncm/likelist"),
                 ("GET", "/passport/apps"), ("POST", "/chat/messages")]
        for method, path in paths:
            with self.subTest(path=path):
                self.assertEqual(self.call(method, path, self.user_token, {})[0], 403)
        self.assertEqual(self.call("GET", "/posts")[0], 200)
        self.assertEqual(self.call("GET", "/auth/me", self.user_token)[0], 200)
        self.assertEqual(self.policy(self.user, **{"overview.read": True})[0], 400)
        self.assertEqual(self.policy(self.user, **{"access.community": True})[0], 200)
        self.assertEqual(self.call("POST", "/posts", self.user_token, {"content": "恢复发帖"})[0], 200)

    def test_new_cast_grant_stops_after_playback_revocation(self):
        cached = Path(self.directory) / "cast.mp3"
        cached.write_bytes(b"test track")
        with patch.object(cm_server, "cast_resolve", return_value=("https://example.test/cast.mp3", "mp3", "lossless")), \
                patch.object(cm_server.cm_cast, "find_cached", return_value=str(cached)):
            status, response = self.call("GET", "/cast/1?warm=1", self.user_token)
            self.assertEqual(status, 200)
            url = urlsplit(response["url"])
            signed_path = url.path.removeprefix("/cm") + "?" + url.query
            self.assertEqual(self.call("HEAD", signed_path)[0], 200)
            self.assertEqual(self.policy(self.user, **{"access.playback": False})[0], 200)
            self.assertEqual(self.call("HEAD", signed_path)[0], 403)

    def test_admin_role_changes_guard_existing_sessions(self):
        path = f"/admin/users/{self.user}/admin"
        status, before = self.call("GET", f"/admin/access/users/{self.user}", self.owner_token)
        self.assertEqual(status, 200)
        self.assertEqual(self.call("POST", path, self.super_token, {"on": True})[0], 200)
        status, current = self.call("GET", "/admin/access/me", self.user_token)
        self.assertEqual(status, 200)
        self.assertEqual(current["role"], "admin")
        self.assertEqual(self.call("PUT", f"/admin/access/users/{self.user}", self.owner_token, {
            "revision": before["revision"], "overrides": {"status.read": True},
        })[0], 409)
        self.assertEqual(self.call("POST", f"/admin/users/{self.super}/admin", self.owner_token, {"on": False})[0], 403)

    def test_status_lifecycle_and_public_export(self):
        path = "/admin/status/events"
        self.assertEqual(self.call("GET", path, self.admin_token)[0], 403)
        self.assertEqual(self.policy(self.admin, **{"status.read": True, "status.draft": True})[0], 200)
        now = int(time.time())
        payload = {"kind": "incident", "title": "Web 播放异常", "description": "正在排查", "affected": "Web",
                   "impact": "degraded", "startsAt": now - 60}
        status, event = self.call("POST", path, self.admin_token, payload)
        self.assertEqual(status, 201)
        self.assertEqual(exporter.editorial_events(self.db_path, 0), [])
        event_path = f"{path}/{event['id']}"
        self.assertEqual(self.call("POST", event_path + "/publish", self.admin_token,
                                   {"revision": event["revision"]})[0], 403)
        status, event = self.call("PUT", event_path, self.admin_token, {**payload, "revision": event["revision"],
                                                                      "description": "排查中 <script>"})
        self.assertEqual(status, 200)
        status, event = self.call("POST", event_path + "/publish", self.owner_token, {"revision": event["revision"]})
        self.assertEqual(status, 200)
        self.assertEqual(self.call("PUT", event_path, self.admin_token, {**payload, "revision": event["revision"]})[0], 403)
        self.assertEqual(self.call("POST", event_path + "/updates", self.owner_token, {
            "revision": event["revision"] - 1, "state": "monitoring", "note": "验证恢复",
        })[0], 409)
        status, event = self.call("POST", event_path + "/updates", self.owner_token, {
            "revision": event["revision"], "state": "resolved", "note": "恢复正常",
        })
        self.assertEqual(status, 200)
        public = exporter.editorial_events(self.db_path, 0)
        self.assertEqual(public[0]["state"], "resolved")
        self.assertEqual(public[0]["updates"][0]["note"], "恢复正常")
        self.assertNotIn("actorId", json.dumps(public))
        stats = {"incidents": [], "services": [], "manualEvents": public}
        rss = exporter.feed(stats, "https://example.test/status/")
        self.assertIn("恢复正常", rss)
        self.assertIn("&amp;lt;script&amp;gt;", rss)
        status, event = self.call("DELETE", event_path, self.owner_token, {"revision": event["revision"]})
        self.assertEqual(status, 200)
        self.assertEqual(exporter.editorial_events(self.db_path, 0), [])
        self.assertEqual(self.call("GET", path + "?visibility=deleted", self.admin_token)[1]["items"][0]["id"], event["id"])
        self.assertEqual(self.call("POST", event_path + "/restore", self.owner_token, {"revision": event["revision"]})[0], 200)
        self.assertEqual(len(exporter.editorial_events(self.db_path, 0)), 1)

    def test_maintenance_validation_and_draft_recycle_bin(self):
        path = "/admin/status/events"
        starts = int(time.time()) + 3600
        payload = {"kind": "maintenance", "title": "数据库维护", "description": "维护窗口", "affected": "",
                   "impact": "notice", "startsAt": starts, "plannedEnd": starts}
        self.assertEqual(self.call("POST", path, self.owner_token, payload)[0], 400)
        payload["plannedEnd"] = starts + 1800
        self.assertEqual(self.policy(self.admin, **{"status.draft": True})[0], 200)
        status, event = self.call("POST", path, self.admin_token, payload)
        self.assertEqual(status, 201)
        item_path = f"{path}/{event['id']}"
        _, event = self.call("DELETE", item_path, self.admin_token, {"revision": event["revision"]})
        status, event = self.call("POST", item_path + "/restore", self.admin_token, {"revision": event["revision"]})
        self.assertEqual(status, 200)
        self.assertIsNone(event["publishedAt"])
        self.assertIsNone(event["deletedAt"])
        self.assertEqual(self.call("POST", item_path + "/publish", self.owner_token, {"revision": event["revision"]})[0], 200)
        self.assertEqual(exporter.editorial_events(self.db_path, 0)[0]["state"], "scheduled")
