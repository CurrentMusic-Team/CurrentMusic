"""Durable service status notices, probe alerts and per-recipient mail delivery."""
from contextlib import closing
from datetime import datetime, timedelta, timezone
import json
import logging
import os
from pathlib import Path
import re
import smtplib
import sqlite3
import tempfile
import threading
import time

import cm_db
import cm_mail
import cm_status_mail

log = logging.getLogger("cm.status")
STATUS_URL = "https://music.20110208.xyz/status/"
PROBE_MAX_AGE = 120
EDITORIAL_MAIL_DELAY = 60
TZ = timezone(timedelta(hours=8))
EMAIL = re.compile(r"[^@\s<>,;]+@[A-Za-z0-9.-]+\.[A-Za-z0-9-]+")
MAX_ATTEMPTS = 16

SCHEMA = """
CREATE TABLE IF NOT EXISTS status_mail_jobs (
    id INTEGER PRIMARY KEY AUTOINCREMENT,
    source TEXT NOT NULL UNIQUE,
    subject TEXT NOT NULL,
    title TEXT NOT NULL,
    detail TEXT NOT NULL,
    link TEXT NOT NULL,
    created_at INTEGER NOT NULL,
    expanded INTEGER NOT NULL DEFAULT 0
);
CREATE TABLE IF NOT EXISTS status_mail_deliveries (
    job_id INTEGER NOT NULL REFERENCES status_mail_jobs(id),
    user_id INTEGER NOT NULL,
    attempts INTEGER NOT NULL DEFAULT 0,
    next_attempt INTEGER NOT NULL DEFAULT 0,
    finished_at INTEGER,
    result TEXT,
    PRIMARY KEY(job_id, user_id)
) WITHOUT ROWID;
CREATE INDEX IF NOT EXISTS idx_status_mail_due ON status_mail_deliveries(next_attempt, job_id, user_id)
    WHERE finished_at IS NULL;
CREATE TABLE IF NOT EXISTS status_mail_probes (
    probe_key TEXT PRIMARY KEY,
    checked_at INTEGER NOT NULL,
    failed INTEGER NOT NULL
) WITHOUT ROWID;
"""
STATE_LABELS = {
    "investigating": "调查中", "identified": "已定位", "monitoring": "恢复观察", "resolved": "已解决",
    "scheduled": "计划维护", "in_progress": "维护中", "completed": "已完成", "cancelled": "已取消",
}


def enqueue(db, key, subject, title, detail, link, now):
    return db.execute("""
        INSERT OR IGNORE INTO status_mail_jobs(source,subject,title,detail,link,created_at) VALUES (?,?,?,?,?,?)
    """, (key, subject, title, detail, link, now)).rowcount


def editorial_changed(db, event, action, note, now):
    if not event["publishedAt"] or event["deletedAt"] or action not in ("publish", "update", "edit"):
        return
    subject = {"publish": "服务通告发布", "update": "服务事件进展", "edit": "服务通告更新"}[action]
    when = datetime.fromtimestamp(event["startsAt"], TZ).strftime("%Y-%m-%d %H:%M")
    lines = [f"当前状态：{STATE_LABELS[event['state']]}", f"开始时间：{when}（北京时间）"]
    if event["affected"]:
        lines.append(f"影响范围：{event['affected']}")
    if event["plannedEnd"]:
        end = datetime.fromtimestamp(event["plannedEnd"], TZ).strftime("%Y-%m-%d %H:%M")
        lines.append(f"预计结束：{end}（北京时间）")
    lines.extend(("", note or event["description"]))
    enqueue(db, f"event:{event['id']}:{event['revision']}", subject, " ".join(event["title"].split()),
            "\n".join(lines), f"{STATUS_URL}#event-{event['id']}", now)


def collect_probes(db, snapshot, now):
    """Queue newly confirmed failures in one message per snapshot."""
    if not isinstance(snapshot, dict):
        return 0
    updated = snapshot.get("updatedAt")
    if type(updated) is not int or not 0 <= now - updated <= PROBE_MAX_AGE:
        return 0
    services = snapshot.get("services")
    if not isinstance(services, list):
        return 0
    rows = {str(row[0]): (row[1], bool(row[2])) for row in db.execute(
        "SELECT probe_key,checked_at,failed FROM status_mail_probes")}
    baseline = not rows
    newly_failed = []
    for item in services:
        if not isinstance(item, dict) or not isinstance(item.get("name"), str):
            continue
        key, checked, up = item.get("key"), item.get("checkedAt"), item.get("up")
        if type(key) is not int or type(checked) is not int or type(up) is not bool:
            continue
        key = str(key)
        previous_at, failed = rows.get(key, (0, False))
        if checked <= previous_at:
            continue
        if baseline:
            failed = not up
        elif up:
            failed = False
        elif item.get("confirmedFailure") is True and not failed:
            newly_failed.append((key, checked, item["name"]))
            failed = True
        db.execute("""INSERT INTO status_mail_probes VALUES (?,?,?) ON CONFLICT(probe_key)
                     DO UPDATE SET checked_at=excluded.checked_at,failed=excluded.failed""", (key, checked, failed))
    if newly_failed:
        key = "probe:" + ",".join(f"{service}@{at}" for service, at, _ in sorted(newly_failed))
        names = "\n".join("• " + name for _, _, name in newly_failed)
        return enqueue(db, key, "服务异常提醒", "监控发现服务异常",
                       f"以下服务已连续两次探测失败：\n{names}\n\n恢复情况请查看状态页。", STATUS_URL, now)
    return 0


def publish_editorial(path, now):
    from cm_status_events import public_events

    today = datetime.fromtimestamp(now, TZ).replace(hour=0, minute=0, second=0, microsecond=0)
    start = int((today - timedelta(days=30)).timestamp())
    with closing(cm_db.connect()) as db:
        db.execute("BEGIN")
        data = {"updatedAt": now, "manualEvents": public_events(db, start)}
    with tempfile.NamedTemporaryFile(mode="w", encoding="utf-8", dir=path.parent, delete=False) as output:
        staged = Path(output.name)
        try:
            json.dump(data, output, ensure_ascii=False, separators=(",", ":"))
            output.close()
            staged.chmod(0o644)
            staged.replace(path)
        finally:
            staged.unlink(missing_ok=True)


def _expand(db, limit=8):
    """Select one representative account per address registered when the notice was created."""
    for job_id, source, created in db.execute(
            "SELECT id,source,created_at FROM status_mail_jobs WHERE expanded=0 ORDER BY id LIMIT ?", (limit,)).fetchall():
        # Give the 15 s projection and 30 s public exporter time to publish the linked notice.
        available = created + EDITORIAL_MAIL_DELAY if source.startswith("event:") else created
        db.execute("""
            INSERT INTO status_mail_deliveries(job_id,user_id,next_attempt)
            SELECT ?, MIN(u.id), ? FROM users u
            WHERE u.created_at<=? AND COALESCE(u.is_bot,0)=0 AND u.username<>'__internal__' AND TRIM(u.email)<>''
              AND NOT EXISTS (
                  SELECT 1 FROM status_mail_preferences p
                  WHERE p.email=LOWER(TRIM(u.email)) AND p.unsubscribed_at IS NOT NULL
              )
            GROUP BY LOWER(TRIM(u.email))
        """, (job_id, available, created))
        db.execute("UPDATE status_mail_jobs SET expanded=1 WHERE id=?", (job_id,))


def due(now, limit=8):
    with closing(cm_db.connect()) as db, db:
        if db.execute("SELECT 1 FROM status_mail_jobs WHERE expanded=0 LIMIT 1").fetchone():
            db.execute("BEGIN IMMEDIATE")
            _expand(db)
        return [dict(row) for row in db.execute("""
            SELECT d.job_id,d.user_id,d.attempts,j.subject,j.title,j.detail,j.link,TRIM(u.email) AS email
            FROM status_mail_deliveries d JOIN status_mail_jobs j ON j.id=d.job_id
            LEFT JOIN users u ON u.id=d.user_id
            WHERE d.finished_at IS NULL AND d.next_attempt<=?
            ORDER BY d.job_id,d.attempts,d.user_id LIMIT ?
        """, (now, limit))]


def record_delivery(item, result, now):
    retry = result == "retry" and item["attempts"] + 1 < MAX_ATTEMPTS
    with closing(cm_db.connect()) as db, db:
        db.execute("""UPDATE status_mail_deliveries SET attempts=attempts+1,next_attempt=?,finished_at=?,result=?
                      WHERE job_id=? AND user_id=?""",
                   (now + min(3600 * 4, 60 * (2 ** (item["attempts"] + 1))) if retry else 0,
                    None if retry else now, result if retry or result != "retry" else "exhausted",
                    item["job_id"], item["user_id"]))


def deliver_batch(batch, smtp, sender, pause):
    for item in batch:
        now = int(time.time())
        email = item["email"]
        if not email or not EMAIL.fullmatch(email):
            record_delivery(item, "unavailable", now)
            continue
        message_id = f"<status-{item['job_id']}-{item['user_id']}@music.20110208.xyz>"
        try:
            result = cm_status_mail.send_notice(smtp, sender, email, item, message_id)
        except smtplib.SMTPRecipientsRefused as exc:
            codes = [code for code, _ in exc.recipients.values()]
            record_delivery(item, "rejected" if codes and all(500 <= code < 600 for code in codes) else "retry", now)
        except (smtplib.SMTPException, OSError):
            record_delivery(item, "retry", now)
            raise
        else:
            record_delivery(item, result, now)
            if result == "unsubscribed":
                continue
        pause()


def _delivery_loop(rate):
    interval = 60 / rate
    while True:
        try:
            if not cm_mail.smtp_ready():
                log.warning("状态邮件等待 SMTP 配置")
                time.sleep(300)
                continue
            batch = due(int(time.time()))
            if not batch:
                time.sleep(6)
                continue
            with cm_mail.smtp_connection() as (smtp, sender):
                deliver_batch(batch, smtp, sender, lambda: time.sleep(interval))
        except (sqlite3.Error, smtplib.SMTPException, OSError) as exc:
            log.warning("状态邮件投递稍后重试 (%s)", type(exc).__name__)
            time.sleep(300 if isinstance(exc, smtplib.SMTPResponseException) else 45)


def main():
    import fcntl

    logging.basicConfig(level=logging.INFO, format="%(levelname)s %(message)s")
    directory = Path(cm_db.DATA_DIR)
    directory.mkdir(parents=True, exist_ok=True)
    with (directory / ".status-notifications.lock").open("w") as lock:
        fcntl.flock(lock, fcntl.LOCK_EX | fcntl.LOCK_NB)
        rate = min(60, max(1, int(os.environ.get("CM_STATUS_MAIL_PER_MINUTE", "24"))))
        threading.Thread(target=_delivery_loop, args=(rate,), daemon=True).start()
        while True:
            now = int(time.time())
            try:
                publish_editorial(directory / "status-editorial.json", now)
            except (sqlite3.Error, OSError) as exc:
                log.warning("状态通告快照稍后重试 (%s)", type(exc).__name__)
            try:
                snapshot = json.loads((directory / "status/status.json").read_text(encoding="utf-8"))
                with closing(cm_db.connect()) as db, db:
                    db.execute("BEGIN IMMEDIATE")
                    count = collect_probes(db, snapshot, now)
                if count:
                    log.info("已排队一批服务异常邮件")
            except FileNotFoundError:
                pass
            except (sqlite3.Error, OSError, ValueError) as exc:
                log.warning("探测告警稍后重试 (%s)", type(exc).__name__)
            time.sleep(15)


if __name__ == "__main__":
    main()
