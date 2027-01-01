import base64
import hashlib
import json
import os
import secrets
import sys
import tempfile
import threading
import time
import unittest
import urllib.error
import urllib.parse
import urllib.request

sys.path.insert(0, os.path.dirname(os.path.dirname(os.path.abspath(__file__))))
import cm_db  # noqa: E402
import cm_passport  # noqa: E402
import cm_permissions  # noqa: E402
import cm_rooms  # noqa: E402
import cm_server  # noqa: E402
import cm_social  # noqa: E402


def _pkce_pair():
    verifier = secrets.token_urlsafe(48)
    challenge = base64.urlsafe_b64encode(hashlib.sha256(verifier.encode()).digest()).rstrip(b"=").decode()
    return verifier, challenge


class _NoRedirect(urllib.request.HTTPRedirectHandler):
    def redirect_request(self, req, fp, code, msg, headers, newurl):
        return None


class TestAdminMcpServer(unittest.TestCase):
    def setUp(self):
        self._tmp = tempfile.TemporaryDirectory()
        self._old_db = cm_db.DB_PATH
        self._old_releases = cm_server.RELEASES_DIR
        self._old_x_releases = cm_server.X_RELEASES_DIR
        cm_db.DB_PATH = os.path.join(self._tmp.name, "test.db")
        cm_server.RELEASES_DIR = os.path.join(self._tmp.name, "releases")
        cm_server.X_RELEASES_DIR = os.path.join(self._tmp.name, "x_releases")
        os.makedirs(cm_server.RELEASES_DIR, exist_ok=True)
        os.makedirs(cm_server.X_RELEASES_DIR, exist_ok=True)
        with open(os.path.join(cm_server.RELEASES_DIR, "latest.json"), "w", encoding="utf-8") as f:
            json.dump({"version": "1.2.3", "versionCode": 123, "publishedAt": 1700000000, "size": 1000}, f)
        cm_db.init()
        with cm_db.connect() as conn:
            cm_rooms.init_room_tables(conn)
            cm_social.init_tables(conn)
        cm_passport._RL_BUCKETS.clear()
        cm_passport._DCR_RL_BUCKETS.clear()

        self.super_id = cm_db.create_user("boss", "password123", "站长测试")
        cm_db.set_admin(self.super_id, True)
        cm_db.set_super(self.super_id, True)
        cm_db.set_owner(self.super_id, True)
        self.super_tok = cm_db.issue_token(self.super_id, "web", "web")

        self.admin_id = cm_db.create_user("moduser", "password123", "管理员测试")
        cm_db.set_admin(self.admin_id, True)
        self.admin_tok = cm_db.issue_token(self.admin_id, "web", "web")

        self.user_id = cm_db.create_user("normaluser", "password123", "普通用户")
        self.user_tok = cm_db.issue_token(self.user_id, "web", "web")

        self.srv = cm_server.Server(("127.0.0.1", 0), cm_server.Handler)
        self.port = self.srv.server_address[1]
        self.base = f"http://127.0.0.1:{self.port}"
        self.thread = threading.Thread(target=self.srv.serve_forever, daemon=True)
        self.thread.start()
        self.opener = urllib.request.build_opener(_NoRedirect())

    def tearDown(self):
        self.srv.shutdown()
        self.srv.server_close()
        cm_db.DB_PATH = self._old_db
        cm_server.RELEASES_DIR = self._old_releases
        cm_server.X_RELEASES_DIR = self._old_x_releases
        self._tmp.cleanup()

    def _req(self, method, path, body=None, headers=None, form=None):
        data = None
        hdrs = dict(headers or {})
        if form is not None:
            data = urllib.parse.urlencode(form).encode("utf-8")
            hdrs["Content-Type"] = "application/x-www-form-urlencoded"
        elif body is not None:
            data = json.dumps(body).encode("utf-8")
            hdrs.setdefault("Content-Type", "application/json")
        req = urllib.request.Request(self.base + path, data=data, headers=hdrs, method=method)
        try:
            with self.opener.open(req, timeout=10) as resp:
                raw = resp.read()
                return resp.status, resp.headers, raw
        except urllib.error.HTTPError as err:
            raw = err.read()
            return err.code, err.headers, raw

    def _json_req(self, method, path, body=None, headers=None, form=None):
        status, hdrs, raw = self._req(method, path, body=body, headers=headers, form=form)
        return status, hdrs, (json.loads(raw.decode("utf-8")) if raw else None)

    def _register_client(self, redirects=None, scope=None):
        payload = {
            "client_name": "Magpie Test",
            "redirect_uris": redirects or ["http://127.0.0.1/callback"],
            "token_endpoint_auth_method": "none",
        }
        if scope is not None:
            payload["scope"] = scope
        status, hdrs, data = self._json_req("POST", "/mcp/oauth/register", body=payload)
        self.assertEqual(status, 201, data)
        self.assertEqual(hdrs.get("Cache-Control"), "no-store")
        return data

    def _authorize_and_exchange(self, user_tok, client_id, redirect_uri="http://127.0.0.1:43123/callback",
                                approved_scopes=None, resource=None):
        verifier, challenge = _pkce_pair()
        auth_q = {
            "response_type": "code",
            "client_id": client_id,
            "redirect_uri": redirect_uri,
            "code_challenge": challenge,
            "code_challenge_method": "S256",
            "state": "st123",
        }
        if resource:
            auth_q["resource"] = resource
        status, hdrs, _ = self._req("GET", "/mcp/oauth/authorize?" + urllib.parse.urlencode(auth_q))
        self.assertEqual(status, 302)
        loc = hdrs.get("Location")
        self.assertTrue(loc.startswith(f"{self.base}/app/#/passport/authorize?"))
        frag_query = urllib.parse.urlsplit(loc).fragment.split("?", 1)[1]
        raw_scope_pair = next((kv for kv in frag_query.split("&") if kv.startswith("scope=")), "")
        self.assertNotIn("+", raw_scope_pair, f"scope should use %20 encoding, got: {raw_scope_pair}")
        parsed_q = dict(urllib.parse.parse_qsl(frag_query))
        self.assertIn("mcp.admin.read", parsed_q["scope"])

        approve_body = {
            "client_id": client_id,
            "redirect_uri": redirect_uri,
            "scope": parsed_q["scope"],
            "state": "st123",
            "code_challenge": challenge,
            "code_challenge_method": "S256",
            "approve": True,
        }
        if resource:
            approve_body["resource"] = resource
        if approved_scopes is not None:
            approve_body["approvedScopes"] = approved_scopes
        status, _, data = self._json_req(
            "POST", "/passport/authorize",
            body=approve_body,
            headers={"Authorization": f"Bearer {user_tok}"},
        )
        self.assertEqual(status, 200, data)
        cb_q = dict(urllib.parse.parse_qsl(urllib.parse.urlsplit(data["redirect"]).query))
        code = cb_q["code"]

        form = {
            "grant_type": "authorization_code",
            "code": code,
            "client_id": client_id,
            "redirect_uri": redirect_uri,
            "code_verifier": verifier,
        }
        if resource:
            form["resource"] = resource
        status, hdrs, tok = self._json_req("POST", "/mcp/oauth/token", form=form)
        self.assertEqual(status, 200, tok)
        self.assertEqual(hdrs.get("Cache-Control"), "no-store")
        return tok, verifier, challenge

    def _mcp_call(self, access_token, method, params=None, msg_id=1, session_id=None, accept=None, origin=None):
        hdrs = {"Authorization": f"Bearer {access_token}"}
        if session_id:
            hdrs["MCP-Session-Id"] = session_id
        if accept:
            hdrs["Accept"] = accept
        if origin:
            hdrs["Origin"] = origin
        payload = {"jsonrpc": "2.0", "method": method}
        if msg_id is not None:
            payload["id"] = msg_id
        if params is not None:
            payload["params"] = params
        return self._req("POST", "/mcp", body=payload, headers=hdrs)

    def test_discovery_and_401_challenge(self):
        for method in ("POST", "GET"):
            status, hdrs, _ = self._req(method, "/mcp", body={"jsonrpc": "2.0", "id": 1, "method": "ping"} if method == "POST" else None)
            self.assertEqual(status, 401)
            www = hdrs.get("WWW-Authenticate", "")
            self.assertIn("resource_metadata=", www)
            self.assertIn("/.well-known/oauth-protected-resource/mcp", www)

        for path, expected_res in (
            ("/.well-known/oauth-protected-resource", f"{self.base}/mcp"),
            ("/.well-known/oauth-protected-resource/mcp", f"{self.base}/mcp"),
            ("/.well-known/oauth-protected-resource/cm/mcp", f"{self.base}/cm/mcp"),
        ):
            status, hdrs, data = self._json_req("GET", path)
            self.assertEqual(status, 200)
            self.assertEqual(hdrs.get("Cache-Control"), "no-store")
            self.assertEqual(data["resource"], expected_res)
            self.assertEqual(data["authorization_servers"], [self.base])

        for path in (
            "/.well-known/oauth-authorization-server",
            "/.well-known/oauth-authorization-server/cm/mcp",
            "/.well-known/openid-configuration",
        ):
            status, hdrs, data = self._json_req("GET", path)
            self.assertEqual(status, 200)
            self.assertEqual(hdrs.get("Cache-Control"), "no-store")
            self.assertEqual(data["registration_endpoint"], f"{self.base}/cm/mcp/oauth/register")
            self.assertEqual(data["token_endpoint"], f"{self.base}/cm/mcp/oauth/token")
            self.assertIn("S256", data["code_challenge_methods_supported"])

    def test_dcr_validation(self):
        client = self._register_client(redirects=["http://127.0.0.1/callback", "magpie://oauth/cb"])
        self.assertTrue(client["client_id"].startswith("cs_mcp_"))

        for bad_uri in (
            "http://example.com/callback",
            "javascript:alert(1)",
            "https://example.com/cb#frag",
            "https://example.com/*/cb",
        ):
            status, _, _ = self._json_req("POST", "/mcp/oauth/register", body={"redirect_uris": [bad_uri]})
            self.assertEqual(status, 400, f"expected 400 for {bad_uri}")

        status, _, _ = self._json_req("POST", "/mcp/oauth/register", body={
            "redirect_uris": ["http://127.0.0.1/cb"],
            "scope": "openid music.play",
        })
        self.assertEqual(status, 400)

    def test_auth_boundaries_pkce_and_refresh_revocation(self):
        client = self._register_client()
        cid = client["client_id"]
        _, challenge = _pkce_pair()

        # Missing PKCE rejected
        status, _, _ = self._req("GET", "/mcp/oauth/authorize?" + urllib.parse.urlencode({
            "response_type": "code",
            "client_id": cid,
            "redirect_uri": "http://127.0.0.1:41234/callback",
        }))
        self.assertEqual(status, 400)

        # Invalid resource rejected
        status, _, _ = self._req("GET", "/mcp/oauth/authorize?" + urllib.parse.urlencode({
            "response_type": "code",
            "client_id": cid,
            "redirect_uri": "http://127.0.0.1:41234/callback",
            "code_challenge": challenge,
            "code_challenge_method": "S256",
            "resource": "https://evil.example/mcp",
        }))
        self.assertEqual(status, 400)

        # Regular user forbidden on /passport/authorize for mcp.admin.*
        status, _, _ = self._json_req(
            "GET",
            "/passport/authorize?" + urllib.parse.urlencode({
                "client_id": cid,
                "redirect_uri": "http://127.0.0.1:41234/callback",
                "code_challenge": challenge,
                "code_challenge_method": "S256",
            }),
            headers={"Authorization": f"Bearer {self.user_tok}"},
        )
        self.assertEqual(status, 403)

        # Non-MCP Passport token rejected by /mcp
        other_app = "cs_app_music_test"
        cm_db.passport_app_create(other_app, "Music App", "", ["https://app.example/cb"], "openid profile music.play")
        music_at = cm_passport.new_token("at")
        now_t = cm_passport.now()
        cm_db.passport_grant_create(
            cm_passport.new_grant_id(), other_app, self.super_id, "openid profile music.play",
            cm_passport.hash_token(music_at), "", now_t + 3600, 0,
        )
        status, hdrs, _ = self._mcp_call(music_at, "tools/list")
        self.assertEqual(status, 401)
        self.assertIn("insufficient_scope", hdrs.get("WWW-Authenticate", ""))

        # Wrong code_verifier rejected
        verifier, ch = _pkce_pair()
        status, _, data = self._json_req(
            "POST", "/passport/authorize",
            body={
                "client_id": cid,
                "redirect_uri": "http://127.0.0.1:43001/callback",
                "code_challenge": ch,
                "code_challenge_method": "S256",
                "approve": True,
            },
            headers={"Authorization": f"Bearer {self.admin_tok}"},
        )
        self.assertEqual(status, 200)
        code = dict(urllib.parse.parse_qsl(urllib.parse.urlsplit(data["redirect"]).query))["code"]
        status, _, err_data = self._json_req("POST", "/mcp/oauth/token", form={
            "grant_type": "authorization_code",
            "code": code,
            "client_id": cid,
            "redirect_uri": "http://127.0.0.1:43001/callback",
            "code_verifier": "wrong_" + verifier,
        })
        self.assertEqual(status, 400)
        self.assertEqual(err_data["error"], "invalid_grant")

        # Refresh token rotation + demotion revocation
        tok, _, _ = self._authorize_and_exchange(self.admin_tok, cid, resource=f"{self.base}/mcp")
        status, _, rotated = self._json_req("POST", "/mcp/oauth/token", form={
            "grant_type": "refresh_token",
            "client_id": cid,
            "refresh_token": tok["refresh_token"],
        })
        self.assertEqual(status, 200, rotated)
        # Old refresh token fails on reuse
        status, _, _ = self._json_req("POST", "/mcp/oauth/token", form={
            "grant_type": "refresh_token",
            "client_id": cid,
            "refresh_token": tok["refresh_token"],
        })
        self.assertEqual(status, 400)

        # Demote admin -> both access token on /mcp and refresh token fail immediately
        cm_db.set_admin(self.admin_id, False)
        status, _, _ = self._mcp_call(rotated["access_token"], "tools/list")
        self.assertEqual(status, 401)
        status, _, _ = self._json_req("POST", "/mcp/oauth/token", form={
            "grant_type": "refresh_token",
            "client_id": cid,
            "refresh_token": rotated["refresh_token"],
        })
        self.assertEqual(status, 400)

    def test_mcp_lifecycle_scoping_and_tools_end_to_end(self):
        client = self._register_client()
        cid = client["client_id"]
        # Regular admin with narrowed scopes (no mcp.admin.users / mcp.admin.ops)
        mod_tok, _, _ = self._authorize_and_exchange(
            self.admin_tok,
            cid,
            approved_scopes=["openid", "offline_access", "mcp.admin.read", "mcp.admin.announcements", "mcp.admin.polls"],
            resource=f"{self.base}/mcp",
        )
        at = mod_tok["access_token"]

        # Cross-origin rejected
        status, _, _ = self._mcp_call(at, "ping", origin="https://evil.example")
        self.assertEqual(status, 403)

        # Initialize returns MCP-Session-Id & negotiated version
        status, hdrs, raw = self._mcp_call(at, "initialize", params={
            "protocolVersion": "2025-06-18",
            "capabilities": {},
            "clientInfo": {"name": "magpie", "version": "1.0"},
        })
        self.assertEqual(status, 200)
        sid = hdrs.get("MCP-Session-Id")
        self.assertTrue(sid)
        init_res = json.loads(raw.decode("utf-8"))
        self.assertEqual(init_res["result"]["protocolVersion"], "2025-06-18")

        # Notification returns 202
        status, _, _ = self._mcp_call(at, "notifications/initialized", msg_id=None, session_id=sid)
        self.assertEqual(status, 202)

        # Authenticated GET /mcp -> 405
        status, hdrs, _ = self._req("GET", "/mcp", headers={"Authorization": f"Bearer {at}"})
        self.assertEqual(status, 405)
        self.assertIn("POST", hdrs.get("Allow", ""))

        # Accept: text/event-stream returns SSE frame
        status, hdrs, raw = self._mcp_call(at, "ping", session_id=sid, accept="text/event-stream")
        self.assertEqual(status, 200)
        self.assertTrue(hdrs.get("Content-Type", "").startswith("text/event-stream"))
        self.assertIn("data: ", raw.decode("utf-8"))

        # tools/list respects OAuth Scope
        status, _, raw = self._mcp_call(at, "tools/list", session_id=sid)
        names = {t["name"] for t in json.loads(raw.decode("utf-8"))["result"]["tools"]}
        self.assertIn("admin_get_me", names)
        self.assertIn("announcement_create", names)
        self.assertIn("poll_create", names)
        self.assertNotIn("user_set_title", names)
        self.assertNotIn("system_cache_clear", names)

        # Live cm_permissions override hides & blocks announcement_create immediately
        cm_permissions.update_account(self.super_id, self.admin_id, {
            "revision": 0,
            "overrides": {"announcements.write": False},
        })
        status, _, raw = self._mcp_call(at, "tools/list", session_id=sid)
        names2 = {t["name"] for t in json.loads(raw.decode("utf-8"))["result"]["tools"]}
        self.assertNotIn("announcement_create", names2)
        status, _, raw = self._mcp_call(at, "tools/call", params={"name": "announcement_create", "arguments": {"title": "Blocked"}}, session_id=sid)
        self.assertTrue(json.loads(raw.decode("utf-8"))["result"]["isError"])

        # Super-admin full access token
        boss_tok, _, _ = self._authorize_and_exchange(self.super_tok, cid, resource=f"{self.base}/mcp")
        bat = boss_tok["access_token"]

        def call_tool(token, tool_name, arguments=None):
            st, _, rw = self._mcp_call(token, "tools/call", params={"name": tool_name, "arguments": arguments or {}})
            self.assertEqual(st, 200)
            res = json.loads(rw.decode("utf-8"))["result"]
            return res["isError"], res.get("structuredContent"), res["content"][0]["text"]

        # Overview / identity / resources
        is_err, me, _ = call_tool(bat, "admin_get_me")
        self.assertFalse(is_err)
        self.assertEqual(me["user"]["role"], "owner")
        is_err, ov, _ = call_tool(bat, "admin_get_overview")
        self.assertFalse(is_err)
        self.assertEqual(ov["release"]["version"], "1.2.3")
        is_err, _, _ = call_tool(bat, "admin_get_usage")
        self.assertFalse(is_err)
        is_err, _, _ = call_tool(bat, "users_list", {"query": "mod"})
        self.assertFalse(is_err)
        is_err, _, _ = call_tool(bat, "sessions_list")
        self.assertFalse(is_err)
        is_err, _, _ = call_tool(bat, "donations_list")
        self.assertFalse(is_err)

        status, _, raw = self._mcp_call(bat, "resources/list")
        self.assertEqual(status, 200)
        uris = {r["uri"] for r in json.loads(raw.decode("utf-8"))["result"]["resources"]}
        self.assertIn("cm://admin/me", uris)
        self.assertIn("cm://admin/overview", uris)
        status, _, raw = self._mcp_call(bat, "resources/read", params={"uri": "cm://admin/me"})
        self.assertEqual(status, 200)
        self.assertIn("owner", json.loads(raw.decode("utf-8"))["result"]["contents"][0]["text"])

        # Announcements full CRUD + regular admin cannot edit super's announcement
        is_err, created, _ = call_tool(bat, "announcement_create", {
            "title": "新年测试公告",
            "body": "正文 **Markdown**",
            "link": "https://music.20110208.xyz",
            "pinned": False,
        })
        self.assertFalse(is_err)
        aid = created["id"]
        is_err, _, _ = call_tool(bat, "announcement_update", {"id": aid, "title": "更新后的公告"})
        self.assertFalse(is_err)
        is_err, _, _ = call_tool(bat, "announcement_set_pinned", {"id": aid, "pinned": True})
        self.assertFalse(is_err)
        is_err, _, _ = call_tool(bat, "announcement_remove", {"id": aid})
        self.assertFalse(is_err)
        is_err, _, _ = call_tool(bat, "announcement_restore", {"id": aid})
        self.assertFalse(is_err)

        # Re-enable announcements.write for regular admin -> still cannot edit super's announcement
        cm_permissions.update_account(self.super_id, self.admin_id, {
            "revision": 1,
            "overrides": {"announcements.write": True},
        })
        is_err, _, txt = call_tool(at, "announcement_update", {"id": aid, "title": "越权修改"})
        self.assertTrue(is_err)
        self.assertIn("只能管理自己发布", txt)

        # Polls full lifecycle + stale revision conflict
        is_err, poll, _ = call_tool(bat, "poll_create", {
            "title": "测试新功能投票",
            "summary": "用于 MCP 联调",
            "channel": "ci",
            "status": "active",
        })
        self.assertFalse(is_err)
        pid, rev = poll["id"], poll["revision"]
        is_err, _, _ = call_tool(bat, "polls_list")
        self.assertFalse(is_err)
        is_err, poll_upd, _ = call_tool(bat, "poll_update", {
            "pollId": pid,
            "revision": rev,
            "title": "测试新功能投票（改）",
        })
        self.assertFalse(is_err)
        # Stale revision fails cleanly with isError=True
        is_err, _, _ = call_tool(bat, "poll_set_status", {"pollId": pid, "revision": rev, "status": "closed"})
        self.assertTrue(is_err)
        is_err, poll_dec, _ = call_tool(bat, "poll_set_decision", {
            "pollId": pid,
            "revision": poll_upd["revision"],
            "decision": "adopted",
            "decisionNote": "采纳上线",
            "closePoll": True,
        })
        self.assertFalse(is_err)
        self.assertEqual(poll_dec["status"], "closed")
        self.assertEqual(poll_dec["decision"], "adopted")
        is_err, _, _ = call_tool(bat, "poll_list_votes", {"pollId": pid})
        self.assertFalse(is_err)
        is_err, _, _ = call_tool(bat, "poll_list_records", {"pollId": pid})
        self.assertFalse(is_err)

        # Status events draft & publish
        is_err, ev, _ = call_tool(bat, "status_event_create_draft", {
            "kind": "maintenance",
            "title": "计划维护测试",
            "description": "维护说明",
            "impact": "notice",
            "startsAt": int(time.time()) + 300,
            "plannedEnd": int(time.time()) + 900,
        })
        self.assertFalse(is_err)
        is_err, _, _ = call_tool(bat, "status_event_manage", {
            "eventId": ev["id"],
            "action": "publish",
            "revision": ev["revision"],
        })
        self.assertFalse(is_err)

        # Hierarchy guardrail: cannot disable self
        is_err, _, _ = call_tool(bat, "user_set_disabled", {"userId": self.super_id, "disabled": True})
        self.assertTrue(is_err)

        # Audit events recorded
        is_err, audit, _ = call_tool(bat, "passport_audit_events", {"limit": 50})
        self.assertFalse(is_err)
        kinds = {e["kind"] for e in audit["events"]}
        self.assertIn("mcp.dcr", kinds)
        self.assertIn("mcp.tool", kinds)

        # Delete session returns 204
        status, _, _ = self._req("DELETE", "/mcp", headers={"Authorization": f"Bearer {at}", "MCP-Session-Id": sid})
        self.assertEqual(status, 204)


if __name__ == "__main__":
    unittest.main()
