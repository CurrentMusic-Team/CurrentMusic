import json
from concurrent.futures import ThreadPoolExecutor
from http.client import HTTPConnection
from http.server import ThreadingHTTPServer
from pathlib import Path
import sys
import tempfile
import threading
import time
import unittest
from unittest.mock import patch

ROOT = Path(__file__).resolve().parents[2]
sys.path.insert(0, str(ROOT / "backend"))
import cm_db
import cm_server


class XFeaturePollsTest(unittest.TestCase):
    def setUp(self):
        self.directory = self.enterContext(tempfile.TemporaryDirectory())
        self.db_path = Path(self.directory) / "polls.db"
        self.enterContext(patch.object(cm_db, "DB_PATH", str(self.db_path)))
        self.enterContext(patch.object(cm_server.cm_region, "note"))
        self.enterContext(patch.object(cm_server, "rate_limited", return_value=False))
        cm_db.init()
        self.owner, self.owner_token = self.account("owner", cm_db.set_owner)
        self.super, self.super_token = self.account("super", cm_db.set_super)
        self.admin, self.admin_token = self.account("admin", cm_db.set_admin)
        self.user1, self.user1_token = self.account("user1")
        self.user2, self.user2_token = self.account("user2")
        self.server = ThreadingHTTPServer(("127.0.0.1", 0), cm_server.Handler)
        self.addCleanup(self.server.server_close)
        threading.Thread(target=self.server.serve_forever, daemon=True).start()
        self.addCleanup(self.server.shutdown)

    def account(self, name, grant=None):
        uid = cm_db.create_user(name, "test-password", f"昵称-{name}")
        if grant:
            grant(uid)
        return uid, cm_db.issue_token(uid)

    def call(self, method, path, token=None, body=None):
        conn = HTTPConnection("127.0.0.1", self.server.server_port, timeout=5)
        headers = {}
        if body is not None:
            headers["Content-Type"] = "application/json"
        if token:
            headers["Authorization"] = "Bearer " + token
        try:
            conn.request(method, path, json.dumps(body) if body is not None else None, headers)
            resp = conn.getresponse()
            raw = resp.read()
            return resp.status, json.loads(raw) if raw else None, dict(resp.getheaders())
        finally:
            conn.close()

    def set_policy(self, uid, **overrides):
        path = f"/admin/access/users/{uid}"
        status, current, _ = self.call("GET", path, self.super_token)
        self.assertEqual(status, 200)
        return self.call("PUT", path, self.super_token, {"revision": current["revision"], "overrides": overrides})

    def create_poll(self, token=None, **kwargs):
        payload = {
            "title": "新版歌词悬浮窗",
            "featureKey": "ci.lyric_island",
            "summary": "切歌时显示轻量歌词条",
            "detail": "可在设置中关闭",
            "channel": "ci",
            "minVersion": "1.3.6-ci.323",
            "status": "active",
            "pinned": True,
        }
        payload.update(kwargs)
        return self.call("POST", "/admin/x/polls", token or self.admin_token, payload)

    def test_rbac_permissions_and_protection(self):
        self.assertEqual(self.call("GET", "/admin/x/polls")[0], 401)
        self.assertEqual(self.call("GET", "/admin/x/polls", self.user1_token)[0], 403)
        self.assertEqual(self.call("POST", "/admin/x/polls", self.user1_token, {"title": "x"})[0], 403)

        status, created, _ = self.create_poll(self.admin_token)
        self.assertEqual(status, 201)
        pid = created["id"]

        # Revoke write only -> GET still allowed, mutations return 403
        self.assertEqual(self.set_policy(self.admin, **{"x_polls.write": False})[0], 200)
        self.assertEqual(self.call("GET", "/admin/x/polls", self.admin_token)[0], 200)
        self.assertEqual(self.call("GET", f"/admin/x/polls/{pid}", self.admin_token)[0], 200)
        self.assertEqual(self.create_poll(self.admin_token)[0], 403)
        self.assertEqual(self.call("POST", f"/admin/x/polls/{pid}/status", self.admin_token, {
            "revision": created["revision"], "status": "closed",
        })[0], 403)

        # Revoke read -> GET blocked
        self.assertEqual(self.set_policy(self.admin, **{"x_polls.read": False})[0], 200)
        self.assertEqual(self.call("GET", "/admin/x/polls", self.admin_token)[0], 403)
        self.assertEqual(self.call("GET", "/admin/x/polls/records", self.admin_token)[0], 403)

        # Super & owner remain unrestricted
        self.assertEqual(self.call("GET", "/admin/x/polls", self.super_token)[0], 200)
        self.assertEqual(self.call("GET", "/admin/x/polls", self.owner_token)[0], 200)

    def test_lifecycle_optimistic_lock_and_decision(self):
        status, draft, _ = self.create_poll(status="draft", title="草稿功能", featureKey="ci.draft_feat")
        self.assertEqual(status, 201)
        pid = draft["id"]
        self.assertEqual(draft["revision"], 1)
        # Draft hidden from public endpoint
        self.assertEqual(self.call("GET", f"/x/polls/{pid}")[0], 404)

        # Edit poll
        status, edited, _ = self.call("PUT", f"/admin/x/polls/{pid}", self.admin_token, {
            "revision": 1,
            "title": "草稿功能-已更新",
            "featureKey": "ci.draft_feat",
            "summary": "更新简介",
            "detail": "更新详情",
            "channel": "ci",
            "minVersion": "",
            "pinned": False,
            "startsAt": 0,
            "endsAt": None,
        })
        self.assertEqual(status, 200)
        self.assertEqual(edited["revision"], 2)
        self.assertEqual(edited["title"], "草稿功能-已更新")

        # Stale revision -> 409
        self.assertEqual(self.call("POST", f"/admin/x/polls/{pid}/status", self.admin_token, {
            "revision": 1, "status": "active",
        })[0], 409)

        # Activate -> visible publicly
        status, active, _ = self.call("POST", f"/admin/x/polls/{pid}/status", self.admin_token, {
            "revision": 2, "status": "active", "note": "上线 CI 灰度",
        })
        self.assertEqual(status, 200)
        self.assertEqual(active["status"], "active")
        self.assertEqual(self.call("GET", f"/x/polls/{pid}")[0], 200)

        # Record adoption decision and close poll simultaneously
        status, decided, _ = self.call("POST", f"/admin/x/polls/{pid}/decision", self.admin_token, {
            "revision": active["revision"],
            "decision": "adopted",
            "decisionNote": "好评率高，下个版本转正",
            "closePoll": True,
        })
        self.assertEqual(status, 200)
        self.assertEqual(decided["decision"], "adopted")
        self.assertEqual(decided["status"], "closed")
        self.assertIsNotNone(decided["closedAt"])
        self.assertIsNotNone(decided["decidedAt"])
        self.assertEqual(len(decided["adminLogs"]), 4)

        # Expired endsAt cannot reopen as active
        past = int(time.time()) - 60
        status, updated_end, _ = self.call("PUT", f"/admin/x/polls/{pid}", self.admin_token, {
            "revision": decided["revision"],
            "title": "草稿功能-已更新",
            "channel": "ci",
            "minVersion": "",
            "endsAt": past,
        })
        self.assertEqual(status, 200)
        self.assertEqual(self.call("POST", f"/admin/x/polls/{pid}/status", self.admin_token, {
            "revision": updated_end["revision"], "status": "active",
        })[0], 400)

        # Archive hides from public list but keeps detail readable
        status, archived, _ = self.call("POST", f"/admin/x/polls/{pid}/status", self.admin_token, {
            "revision": updated_end["revision"], "status": "archived",
        })
        self.assertEqual(status, 200)
        _, pub_list, _ = self.call("GET", "/x/polls?channel=ci&status=all")
        self.assertEqual(pub_list["items"], [])

    def test_public_filtering_channel_version_and_unvoted(self):
        _, p_ci, headers = self.create_poll(title="CI-323+", channel="ci", minVersion="1.3.6-ci.323")
        self.assertEqual(headers.get("Cache-Control"), "no-store")
        _, p_all, _ = self.create_poll(title="全渠道无限制", channel="all", minVersion="")
        _, p_stable, _ = self.create_poll(title="正式版专属", channel="stable", minVersion="1.3.6")

        # Version matching: 1.3.6 < 1.3.6-ci.323 < 1.3.6-ci.324
        _, res_low, _ = self.call("GET", "/x/polls?channel=ci&appVersion=1.3.6")
        self.assertEqual([i["id"] for i in res_low["items"]], [p_all["id"]])
        self.assertFalse(res_low["authenticated"])
        self.assertIsNone(res_low["items"][0]["myVote"])

        _, res_exact, _ = self.call("GET", "/x/polls?channel=ci&appVersion=1.3.6-ci.323")
        self.assertEqual({i["id"] for i in res_exact["items"]}, {p_ci["id"], p_all["id"]})

        _, res_high, _ = self.call("GET", "/x/polls?channel=ci&appVersion=v1.3.6-ci.324%2Bbuild1")
        self.assertEqual({i["id"] for i in res_high["items"]}, {p_ci["id"], p_all["id"]})

        # Stable channel does not see CI-only poll
        _, res_stable, _ = self.call("GET", "/x/polls?channel=stable&appVersion=1.3.6")
        self.assertEqual({i["id"] for i in res_stable["items"]}, {p_all["id"], p_stable["id"]})

        # Vote on p_ci then check unvotedOnly=1
        status, _, _ = self.call("PUT", f"/x/polls/{p_ci['id']}/vote", self.user1_token, {
            "vote": "like", "appVersion": "1.3.6-ci.323", "channel": "ci",
        })
        self.assertEqual(status, 200)
        _, unvoted, _ = self.call("GET", "/x/polls?channel=ci&appVersion=1.3.6-ci.323&unvotedOnly=1", self.user1_token)
        self.assertEqual([i["id"] for i in unvoted["items"]], [p_all["id"]])

        _, with_vote, _ = self.call("GET", "/x/polls?channel=ci&appVersion=1.3.6-ci.323", self.user1_token)
        self.assertTrue(with_vote["authenticated"])
        voted_item = next(i for i in with_vote["items"] if i["id"] == p_ci["id"])
        self.assertEqual(voted_item["myVote"]["vote"], "like")

    def test_voting_idempotency_history_records_and_closed_lock(self):
        _, poll, _ = self.create_poll(title="音质徽章", minVersion="")
        pid = poll["id"]

        # Unauthenticated blocked
        self.assertEqual(self.call("PUT", f"/x/polls/{pid}/vote", body={"vote": "like"})[0], 401)
        self.assertEqual(self.call("DELETE", f"/x/polls/{pid}/vote")[0], 401)

        # 1. First vote (like)
        status, v1, _ = self.call("PUT", f"/x/polls/{pid}/vote", self.user1_token, {
            "vote": "like", "comment": "很好看", "appVersion": "1.3.6-ci.323", "channel": "ci",
        })
        self.assertEqual(status, 200)
        self.assertTrue(v1["changed"])
        self.assertEqual(v1["action"], "vote")
        self.assertEqual(v1["counts"], {"like": 1, "dislike": 0, "total": 1, "approvalRate": 1.0})

        # 2. Identical resubmit -> idempotent, no extra record
        status, v2, _ = self.call("PUT", f"/x/polls/{pid}/vote", self.user1_token, {
            "vote": "like", "comment": "很好看", "appVersion": "1.3.6-ci.323", "channel": "ci",
        })
        self.assertEqual(status, 200)
        self.assertFalse(v2["changed"])
        self.assertEqual(v2["action"], "unchanged")

        # 3. Switch like -> dislike
        status, v3, _ = self.call("PUT", f"/x/polls/{pid}/vote", self.user1_token, {
            "vote": "dislike", "comment": "有点遮挡", "appVersion": "1.3.6-ci.324", "channel": "ci",
        })
        self.assertEqual(status, 200)
        self.assertTrue(v3["changed"])
        self.assertEqual(v3["action"], "change")
        self.assertEqual(v3["counts"], {"like": 0, "dislike": 1, "total": 1, "approvalRate": 0.0})

        # 4. Withdraw vote
        status, v4, _ = self.call("DELETE", f"/x/polls/{pid}/vote", self.user1_token, {
            "appVersion": "1.3.6-ci.324", "channel": "ci",
        })
        self.assertEqual(status, 200)
        self.assertTrue(v4["withdrawn"])
        self.assertIsNone(v4["myVote"])
        self.assertEqual(v4["counts"], {"like": 0, "dislike": 0, "total": 0, "approvalRate": None})

        # Second withdraw -> idempotent
        status, v4b, _ = self.call("DELETE", f"/x/polls/{pid}/vote", self.user1_token)
        self.assertEqual(status, 200)
        self.assertFalse(v4b["withdrawn"])

        # 5. Re-vote after withdraw
        status, v5, _ = self.call("PUT", f"/x/polls/{pid}/vote", self.user1_token, {
            "vote": "like", "comment": "新版修好了", "appVersion": "1.3.6-ci.325", "channel": "ci",
        })
        self.assertEqual(status, 200)
        self.assertEqual(v5["action"], "vote")
        self.assertEqual(v5["counts"]["like"], 1)

        # User2 votes dislike on another version
        self.assertEqual(self.call("PUT", f"/x/polls/{pid}/vote", self.user2_token, {
            "vote": "dislike", "appVersion": "1.3.6-ci.323", "channel": "ci",
        })[0], 200)

        # Verify version breakdown & votes filter
        _, detail, _ = self.call("GET", f"/admin/x/polls/{pid}", self.admin_token)
        self.assertEqual(detail["recordCount"], 5)
        breakdown = {b["appVersion"]: (b["like"], b["dislike"]) for b in detail["versionBreakdown"]}
        self.assertEqual(breakdown["1.3.6-ci.325"], (1, 0))
        self.assertEqual(breakdown["1.3.6-ci.323"], (0, 1))

        _, likes_only, _ = self.call("GET", f"/admin/x/polls/{pid}/votes?vote=like", self.admin_token)
        self.assertEqual(likes_only["total"], 1)
        self.assertEqual(likes_only["items"][0]["userId"], self.user1)

        # Verify cursor pagination on per-poll records & global records
        _, page1, _ = self.call("GET", f"/admin/x/polls/{pid}/records?limit=2", self.admin_token)
        self.assertEqual(len(page1["items"]), 2)
        self.assertIsNotNone(page1["nextBefore"])
        _, page2, _ = self.call("GET", f"/admin/x/polls/{pid}/records?limit=10&before={page1['nextBefore']}", self.admin_token)
        self.assertEqual(len(page2["items"]), 3)
        self.assertIsNone(page2["nextBefore"])
        actions_desc = [r["action"] for r in page1["items"] + page2["items"]]
        self.assertEqual(actions_desc, ["vote", "vote", "withdraw", "change", "vote"])
        self.assertEqual(page2["items"][1]["previousVote"], "like")
        self.assertEqual(page2["items"][1]["vote"], "dislike")

        _, global_recs, _ = self.call("GET", f"/admin/x/polls/records?action=change&userId={self.user1}", self.admin_token)
        self.assertEqual(len(global_recs["items"]), 1)
        self.assertEqual(global_recs["items"][0]["comment"], "有点遮挡")

        # Close poll -> voting and withdraw return 409
        status, _, _ = self.call("POST", f"/admin/x/polls/{pid}/status", self.admin_token, {
            "revision": detail["revision"], "status": "closed",
        })
        self.assertEqual(status, 200)
        self.assertEqual(self.call("PUT", f"/x/polls/{pid}/vote", self.user1_token, {"vote": "dislike"})[0], 409)
        self.assertEqual(self.call("DELETE", f"/x/polls/{pid}/vote", self.user1_token)[0], 409)

    def test_concurrent_votes_and_expired_window(self):
        _, poll, _ = self.create_poll(title="并发投票测试", minVersion="")
        pid = poll["id"]
        users = [self.account(f"voter{i}") for i in range(10)]

        def cast(pair):
            idx, (_, tok) = pair
            vote = "like" if idx % 2 == 0 else "dislike"
            st, res, _ = self.call("PUT", f"/x/polls/{pid}/vote", tok, {
                "vote": vote, "appVersion": "1.3.6-ci.330", "channel": "ci",
            })
            return st, res

        with ThreadPoolExecutor(max_workers=6) as ex:
            results = list(ex.map(cast, enumerate(users)))
        self.assertTrue(all(st == 200 for st, _ in results))

        _, detail, _ = self.call("GET", f"/admin/x/polls/{pid}", self.admin_token)
        self.assertEqual(detail["counts"], {"like": 5, "dislike": 5, "total": 10, "approvalRate": 0.5})
        self.assertEqual(detail["recordCount"], 10)

        # Already expired poll cannot accept votes
        _, expired, _ = self.create_poll(title="已过期投票", minVersion="", endsAt=int(time.time()) - 5)
        self.assertFalse(expired["acceptingVotes"])
        self.assertEqual(self.call("PUT", f"/x/polls/{expired['id']}/vote", self.user1_token, {"vote": "like"})[0], 409)


if __name__ == "__main__":
    unittest.main()
