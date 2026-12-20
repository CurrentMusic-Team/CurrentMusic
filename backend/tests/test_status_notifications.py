from contextlib import closing, contextmanager
from email.utils import parseaddr
import importlib.util
import json
from pathlib import Path
import smtplib
import sys
import tempfile
import time
import unittest
from unittest.mock import patch

ROOT = Path(__file__).resolve().parents[2]
sys.path.insert(0, str(ROOT / "backend"))
import cm_db
import cm_mail
import cm_status_mail
import cm_status_events as events
import cm_status_notifications as notifications

spec = importlib.util.spec_from_file_location("status_exporter", ROOT / "deploy/gatus/export-status.py")
exporter = importlib.util.module_from_spec(spec)
spec.loader.exec_module(exporter)


class Mailbox:
    sender = "currentmusic@example.test"

    def __init__(self):
        self.received = []

    def send_message(self, message, *, from_addr, to_addrs):
        assert from_addr == self.sender
        assert len(to_addrs) == 1 and message["To"] == to_addrs[0]
        self.received.append(message)

    @contextmanager
    def connection(self):
        yield self, self.sender


class StatusNotificationTest(unittest.TestCase):
    def setUp(self):
        self.directory = Path(self.enterContext(tempfile.TemporaryDirectory()))
        self.enterContext(patch.object(cm_db, "DB_PATH", str(self.directory / "cm.db")))
        cm_db.init()
        self.owner = self.account("owner", "owner@example.test")
        cm_db.set_owner(self.owner)

    def account(self, name, email=""):
        return cm_db.create_user(name, "test-password", name, email)

    def read(self, sql):
        with closing(cm_db.connect()) as db:
            return [tuple(row) for row in db.execute(sql)]

    def test_editorial_lifecycle_and_one_recipient_per_registered_address(self):
        self.account("member", "member@example.test")
        self.account("alias", "MEMBER@example.test")
        self.account("phone-only")
        self.account("__internal__", "internal@example.test")
        enabled_even_if_disabled = self.account("blocked", "other@example.test")
        cm_db.set_disabled(enabled_even_if_disabled)
        with closing(cm_db.connect()) as db, db:
            db.execute("UPDATE users SET is_bot=1 WHERE id=?", (self.account("bot", "bot@example.test"),))
        body = {"kind": "incident", "title": "状态", "description": "故障 <script>", "impact": "degraded",
                "startsAt": int(time.time()) - 60}
        event = events.create_draft(self.owner, body)
        self.assertEqual(self.read("SELECT count(*) FROM status_mail_jobs"), [(0,)])
        file = self.directory / "status-editorial.json"
        now = int(time.time())
        notifications.publish_editorial(file, now)
        self.assertEqual(exporter.editorial_snapshot(file, now, 0), [])
        event = events.change_event(self.owner, event["id"], "publish", {"revision": event["revision"]})
        same = events.change_event(self.owner, event["id"], "edit", dict(body, revision=event["revision"]))
        self.assertEqual(self.read("SELECT count(*) FROM status_mail_jobs"), [(1,)])
        event = events.change_event(self.owner, event["id"], "edit",
                                    dict(body, revision=same["revision"], description="故障仍持续"))
        event = events.change_event(self.owner, event["id"], "update",
                                    {"revision": event["revision"], "state": "resolved", "note": "已经恢复"})
        notifications.publish_editorial(file, now)
        snapshot = exporter.editorial_snapshot(file, now, 0)
        self.assertEqual(snapshot[0]["state"], "resolved")
        self.assertNotIn("actorId", json.dumps(snapshot))
        self.assertNotIn("email", json.dumps(snapshot))
        with self.assertRaises(ValueError):
            exporter.editorial_snapshot(file, now + 181, 0)

        box = Mailbox()
        self.assertEqual(notifications.due(int(time.time())), [])
        ready = int(time.time()) + notifications.EDITORIAL_MAIL_DELAY
        batch = notifications.due(ready, limit=20)
        notifications.deliver_batch(batch, box, box.sender, lambda: None)
        self.assertEqual(len(box.received), 9)
        self.assertEqual({parseaddr(m["To"])[1] for m in box.received},
                         {"owner@example.test", "member@example.test", "other@example.test"})
        self.assertEqual(len({mail["Message-ID"] for mail in box.received}), 9)
        self.assertEqual(notifications.due(ready), [])
        first = box.received[0]
        part = next(part for part in first.walk() if part.get_content_type() == "text/html")
        html = part.get_payload(decode=True).decode()
        self.assertIn("&lt;script&gt;", html)
        self.assertIn("流声引擎", html)
        self.assertIn("/status/#event-", html)
        self.assertNotIn("验证码", html)
        with patch.object(cm_mail, "smtp_connection", box.connection):
            cm_mail.send_code_email("registrant@example.test", "123456")
        otp_mail = box.received[-1]
        self.assertIn("注册验证码", otp_mail["Subject"])
        self.assertIn("123456", otp_mail.get_payload()[1].get_payload(decode=True).decode())

    def test_probe_baseline_confirmation_deduplication_and_recovery(self):
        def sample(now, first, second):
            services = [{"key": i, "name": f"probe-{i}", "checkedAt": now, "up": up,
                         "confirmedFailure": confirmed} for i, (up, confirmed) in enumerate((first, second), 1)]
            with closing(cm_db.connect()) as db, db:
                return notifications.collect_probes(db, {"updatedAt": now, "services": services}, now)
        self.assertEqual(sample(100, (False, True), (True, False)), 0)
        self.assertEqual(sample(130, (False, True), (False, False)), 0)
        self.assertEqual(sample(160, (False, True), (False, True)), 1)
        self.assertEqual(sample(160, (False, True), (False, True)), 0)
        self.assertEqual(sample(190, (True, False), (True, False)), 0)
        self.assertEqual(sample(220, (False, True), (False, True)), 1)
        jobs = self.read("SELECT detail FROM status_mail_jobs ORDER BY id")
        self.assertNotIn("probe-1", jobs[0][0])
        self.assertIn("probe-1", jobs[1][0])
        self.assertIn("probe-2", jobs[1][0])

    def test_smtp_failure_retains_job_and_reuses_message_id(self):
        now = int(time.time())
        with closing(cm_db.connect()) as db, db:
            notifications.enqueue(db, "fixture:retry", "提醒", "重试", "详情", notifications.STATUS_URL, now)
        batch = notifications.due(now)
        bad = Mailbox()

        def unavailable(*args, **kwargs):
            raise smtplib.SMTPDataError(451, b"temporarily unavailable")

        with patch.object(bad, "send_message", side_effect=unavailable) as failed:
            with self.assertRaises(smtplib.SMTPDataError):
                notifications.deliver_batch(batch, bad, bad.sender, lambda: None)
        self.assertEqual(notifications.due(now), [])
        replay = notifications.due(now + 130)
        self.assertEqual(replay[0]["attempts"], 1)
        good = Mailbox()
        notifications.deliver_batch(replay, good, good.sender, lambda: None)
        self.assertEqual(failed.call_args.args[0]["Message-ID"], good.received[0]["Message-ID"])
        self.assertEqual(self.read("SELECT result FROM status_mail_deliveries"), [("sent",)])

    def test_retired_address_is_filtered_from_pending_and_future_jobs(self):
        now = int(time.time())
        with closing(cm_db.connect()) as db, db:
            notifications.enqueue(db, "fixture:queued", "提醒", "状态", "详情", notifications.STATUS_URL, now)
        pending = notifications.due(now)
        token = cm_status_mail.preference("owner@example.test")["token"]
        self.assertEqual(cm_status_mail.confirmation("POST", token)[0], 200)

        box = Mailbox()
        notifications.deliver_batch(pending, box, box.sender, lambda: None)
        self.assertEqual(box.received, [])
        self.assertEqual(self.read("SELECT result FROM status_mail_deliveries"), [("unsubscribed",)])
        with closing(cm_db.connect()) as db, db:
            notifications.enqueue(db, "fixture:future", "提醒", "状态", "详情", notifications.STATUS_URL, now)
        self.assertEqual(notifications.due(now), [])
        self.assertEqual(self.read("SELECT count(*) FROM status_mail_deliveries"), [(1,)])
