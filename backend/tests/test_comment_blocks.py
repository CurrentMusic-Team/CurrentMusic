"""Account-scoped comment blocking, using the throwaway route harness."""
import unittest
import sys
from pathlib import Path
sys.path.insert(0, str(Path(__file__).resolve().parents[1]))
import cm_db
import test_password_reset as harness


class TestCommentBlocks(unittest.TestCase):
    setUp = harness.TestPasswordReset.setUp
    _cleanup = harness.TestPasswordReset._cleanup
    call = harness.TestPasswordReset.call

    def user(self, name):
        uid = cm_db.create_user(name, "fixture-password", name)
        return uid, cm_db.issue_token(uid, "fixture-device")

    def test_blocks_are_private_idempotent_and_survive_new_tokens(self):
        reader, token = self.user("reader")
        author, other = self.user("author")
        path = f"/profile/comment-blocks/{author}"
        self.assertEqual(self.call("GET", "/profile/comment-blocks")[0], 401)
        self.assertEqual(self.call("PUT", path)[0], 401)
        self.assertEqual(self.call("PUT", f"/profile/comment-blocks/{reader}", token=token)[0], 400)
        for _ in range(2):
            self.assertEqual(self.call("PUT", path, token=token)[0], 200)
        self.assertEqual(self.call("GET", "/profile/comment-blocks", token=other)[1]["users"], [])
        token2 = cm_db.issue_token(reader, "second-device")
        users = self.call("GET", "/profile/comment-blocks", token=token2)[1]["users"]
        self.assertEqual([user["id"] for user in users], [author])
        self.assertEqual(set(users[0]), {"id", "nickname", "avatar"})
        for _ in range(2):
            self.assertEqual(self.call("DELETE", path, token=token2)[0], 200)
        self.assertEqual(self.call("GET", "/profile/comment-blocks", token=token2)[1]["users"], [])

    def test_filtering_precedes_pagination_and_hides_reply_target(self):
        reader, token = self.user("reader")
        author, other = self.user("author")
        pid = self.call("POST", "/posts", {"content": "post"}, token=other)[1]["id"]
        root = self.call("POST", f"/posts/{pid}/comments", {"content": "blocked"}, token=other)[1]["id"]
        reply = self.call("POST", f"/posts/{pid}/comments", {"content": "reply", "replyTo": root}, token=token)[1]["id"]
        self.call("PUT", f"/profile/comment-blocks/{author}", token=token)
        status, page = self.call("GET", f"/posts/{pid}/comments?limit=1", token=token)
        self.assertEqual(status, 200)
        self.assertEqual([row["id"] for row in page["comments"]], [reply])
        self.assertIsNone(page["nextAfter"])
        self.assertIsNone(page["comments"][0]["replyTo"])
        self.assertEqual(len(self.call("GET", f"/posts/{pid}/comments")[1]["comments"]), 2)
        self.assertEqual(self.call("POST", f"/posts/{pid}/comments", {"content": "still allowed"}, token=other)[0], 200)
        self.call("DELETE", f"/profile/comment-blocks/{author}", token=token)
        self.assertEqual(len(self.call("GET", f"/posts/{pid}/comments", token=token)[1]["comments"]), 3)
