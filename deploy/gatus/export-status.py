#!/usr/bin/env python3
"""Publish a small public status snapshot from Gatus v5's SQLite store."""
import argparse
from contextlib import closing
from datetime import datetime, timedelta, timezone
from email.utils import formatdate
from html import escape
import json
import os
from pathlib import Path
import sqlite3
import sys
import tempfile
import xml.etree.ElementTree as ET

TZ = timezone(timedelta(hours=8))
DAYS = 30

sys.path.insert(0, str(Path(__file__).resolve().parents[2] / "backend"))


def timestamp(value):
    return int(datetime.fromisoformat(value.split(" +0000 UTC")[0]).replace(tzinfo=timezone.utc).timestamp())


def snapshot(db, now):
    today = datetime.fromtimestamp(now, TZ).date()
    first = today - timedelta(days=DAYS - 1)
    start = int(datetime.combine(first, datetime.min.time(), TZ).timestamp())
    endpoints = {}
    for key, name, group, success, checked_at, previous in db.execute("""
        SELECT endpoints.endpoint_id, endpoint_name, endpoint_group, r.success, r.timestamp,
               (SELECT success FROM endpoint_results
                WHERE endpoint_id=endpoints.endpoint_id ORDER BY endpoint_result_id DESC LIMIT 1 OFFSET 1)
        FROM endpoints
        LEFT JOIN endpoint_results r ON r.endpoint_result_id = (
            SELECT endpoint_result_id FROM endpoint_results
            WHERE endpoint_id = endpoints.endpoint_id ORDER BY endpoint_result_id DESC LIMIT 1
        )
        ORDER BY endpoint_group, endpoint_name
    """):
        endpoints[key] = {
            "key": key, "name": name.rsplit("（127.0.0.1:", 1)[0].rsplit("（:", 1)[0],
            "group": group, "up": bool(success) if checked_at else None,
            "checkedAt": timestamp(checked_at) if checked_at else None,
            "confirmedFailure": success == 0 and previous == 0, "days": {},
        }
    for key, day, count, successful in db.execute("""
        SELECT endpoint_id, date(hour_unix_timestamp,'unixepoch','+8 hours'),
               sum(total_executions), sum(successful_executions)
        FROM endpoint_uptimes JOIN endpoints USING(endpoint_id)
        WHERE hour_unix_timestamp >= ?
        GROUP BY endpoint_id, 2 ORDER BY 2
    """, (start,)):
        endpoints[key]["days"][day] = [count, successful]

    open_incidents = {}
    incidents = []
    for key, state, at in db.execute("""
        SELECT endpoint_id, event_type, event_timestamp FROM endpoint_events
        JOIN endpoints USING(endpoint_id)
        WHERE event_type IN ('HEALTHY','UNHEALTHY') ORDER BY event_timestamp, endpoint_event_id
    """):
        when = timestamp(at)
        if state == "UNHEALTHY":
            open_incidents.setdefault(key, when)
        elif key in open_incidents:
            began = open_incidents.pop(key)
            if when >= start:
                incidents.append({"key": key, "startedAt": began, "endedAt": when})
    incidents.extend({"key": key, "startedAt": began, "endedAt": None}
                     for key, began in open_incidents.items() if endpoints[key]["up"] is False)
    incidents.sort(key=lambda row: row["startedAt"], reverse=True)
    return {"updatedAt": now, "from": first.isoformat(), "to": today.isoformat(),
            "services": list(endpoints.values()), "incidents": incidents}



def editorial_events(path, since):
    from cm_status_events import public_events

    if not path.is_file():
        return []
    with closing(sqlite3.connect(path.resolve().as_uri() + "?mode=ro", uri=True)) as db:
        db.execute("BEGIN")
        if not db.execute("SELECT 1 FROM sqlite_master WHERE name='status_events' AND type='table'").fetchone():
            return []
        return public_events(db, since)


def editorial_snapshot(path, now, since):
    content = json.loads(path.read_text(encoding="utf-8"))
    if not isinstance(content, dict) or not isinstance(content.get("manualEvents"), list):
        raise ValueError("Invalid status editorial snapshot")
    updated = content.get("updatedAt")
    if type(updated) is not int or not 0 <= now - updated <= 180:
        raise ValueError("Stale status editorial snapshot")
    return [item for item in content["manualEvents"] if item["closedAt"] is None or item["closedAt"] >= since]


def feed(data, page_url):
    rss = ET.Element("rss", version="2.0")
    channel = ET.SubElement(rss, "channel")
    for tag, text in (("title", "CurrentMusic 服务状态"), ("link", page_url),
                      ("description", "CurrentMusic 服务异常与恢复通知"), ("language", "zh-CN")):
        ET.SubElement(channel, tag).text = text
    names = {entry["key"]: entry["name"] for entry in data["services"]}
    changes = []
    for incident in data["incidents"]:
        changes.append((incident["startedAt"], incident["key"], "异常", "started"))
        if incident["endedAt"]:
            changes.append((incident["endedAt"], incident["key"], "恢复", "resolved"))
    entries = [(at, f"{key}-{at}-{state}", f"{names[key]} · {label}", "", page_url)
               for at, key, label, state in changes]
    for event in data.get("manualEvents", []):
        for update in event["updates"]:
            title = event["title"] if update["note"] == "" else event["title"] + " · 进展"
            entries.append((update["at"], f"notice-{event['id']}-{update['id']}", title,
                            update["note"] or event["description"], f"{page_url}#event-{event['id']}"))
    for at, key, title, note, link in sorted(entries, reverse=True)[:80]:
        item = ET.SubElement(channel, "item")
        ET.SubElement(item, "title").text = title
        ET.SubElement(item, "link").text = link
        if note:
            ET.SubElement(item, "description").text = escape(note)
        ET.SubElement(item, "pubDate").text = formatdate(at, usegmt=True)
        ET.SubElement(item, "guid", isPermaLink="false").text = f"{page_url}#{key}"
    return ET.tostring(rss, encoding="unicode", xml_declaration=True)


def publish(output, content):
    output.parent.mkdir(parents=True, exist_ok=True)
    with tempfile.NamedTemporaryFile(mode="w", encoding="utf-8", dir=output.parent, delete=False) as fp:
        tmp = Path(fp.name)
        try:
            fp.write(content)
            fp.close()
            tmp.chmod(0o644)
            os.replace(tmp, output)
        finally:
            tmp.unlink(missing_ok=True)

def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--db", type=Path, default=Path("/opt/gatus/data/gatus.db"))
    parser.add_argument("--output", type=Path, required=True)
    parser.add_argument("--editorial", type=Path, help="Public editorial snapshot (default: status-editorial.json in the data directory)")
    parser.add_argument("--events-db", type=Path, help="Legacy direct SQLite source for installations without the status worker")
    parser.add_argument("--url", default="https://music.20110208.xyz/status/")
    args = parser.parse_args()
    with closing(sqlite3.connect(args.db.resolve().as_uri() + "?mode=ro", uri=True)) as db:
        db.execute("BEGIN")
        data = snapshot(db, int(datetime.now(timezone.utc).timestamp()))
    start = int(datetime.fromisoformat(data["from"]).replace(tzinfo=TZ).timestamp())
    try:
        if args.events_db:
            data["manualEvents"] = editorial_events(args.events_db, start)
        else:
            editorial = args.editorial or args.output.parent.parent / "status-editorial.json"
            data["manualEvents"] = editorial_snapshot(editorial, data["updatedAt"], start)
    except (OSError, ValueError, sqlite3.Error) as exc:
        print(f"CurrentMusic editorial snapshot unavailable ({type(exc).__name__})", file=sys.stderr)
        try:
            data["manualEvents"] = json.loads(args.output.read_text(encoding="utf-8")).get("manualEvents", [])
        except (OSError, ValueError):
            data["manualEvents"] = []
        data["manualEventsStale"] = True
    publish(args.output, json.dumps(data, ensure_ascii=False, separators=(",", ":")))
    publish(args.output.with_name("events.xml"), feed(data, args.url))


if __name__ == "__main__":
    main()
