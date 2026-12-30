import io
import os
import sys
import tempfile
import unittest
from concurrent.futures import ThreadPoolExecutor
from datetime import datetime
from types import SimpleNamespace
from unittest.mock import patch

sys.path.insert(0, os.path.dirname(os.path.dirname(__file__)))
import cm_db
import cm_usage


class UsageTest(unittest.TestCase):
    def setUp(self):
        tmp = self.enterContext(tempfile.TemporaryDirectory())
        self.enterContext(patch.object(cm_db, "DB_PATH", os.path.join(tmp, "usage.db")))
        self.enterContext(patch.object(cm_usage, "_pending", cm_usage._pending.copy()))
        self.enterContext(patch.object(cm_usage, "_pending_platform", cm_usage._pending_platform.copy()))
        self.enterContext(patch.object(cm_usage, "_next_cleanup", 0))
        cm_usage._pending.clear()
        cm_usage._pending_platform.clear()
        cm_db.init()

    def epoch(self, date):
        return int(datetime.fromisoformat(date).replace(tzinfo=cm_usage.TZ).timestamp())

    def test_periods_at_year_boundary_and_flush(self):
        sunday = self.epoch("2023-12-31T23:59:59")
        monday = self.epoch("2024-01-01T00:01:00")
        with patch.object(cm_usage.time, "time", return_value=sunday):
            cm_usage.note_api("/playlist")
            cm_usage.note_api("/health")
            cm_usage.write_audio(SimpleNamespace(wfile=io.BytesIO()), b"audio")
        during_week = cm_usage.snapshot(sunday)["periods"]
        self.assertEqual(during_week["week"]["total"]["servedBytes"], 5)
        cm_usage.flush()
        with patch.object(cm_usage.time, "time", return_value=monday):
            cm_usage.note_api("/ncm/song/url")
            cm_usage.note_api("/usage/audio")
        periods = cm_usage.snapshot(monday)["periods"]
        for period in periods.values():
            self.assertEqual(period["total"], {"apiCalls": 1, "servedBytes": 0, "directEstimatedBytes": 0})
        self.assertEqual(periods["week"]["start"], monday - 60)
        self.assertEqual(periods["day"]["series"][0]["t"], monday - 60)
        cm_usage.flush()
        self.assertEqual(cm_usage.snapshot(monday)["periods"], periods)

    def test_calendar_week_can_start_in_previous_year(self):
        sunday = self.epoch("2023-12-31T15:00:00")
        tuesday = self.epoch("2024-01-02T00:00:00")
        cm_usage.report_audio({"session": "a" * 32, "bytes": 100}, sunday)
        periods = cm_usage.snapshot(tuesday)["periods"]
        self.assertEqual(periods["year"]["total"]["directEstimatedBytes"], 0)
        self.assertEqual(periods["week"]["total"]["directEstimatedBytes"], 0)

        new_year_sunday = self.epoch("2023-01-01T00:00:00")
        saturday = self.epoch("2022-12-31T23:00:00")
        cm_usage.report_audio({"session": "b" * 32, "bytes": 120}, saturday)
        periods = cm_usage.snapshot(new_year_sunday)["periods"]
        self.assertEqual(periods["year"]["total"]["directEstimatedBytes"], 0)
        self.assertEqual(periods["week"]["total"]["directEstimatedBytes"], 120)

    def test_concurrent_cumulative_reports_and_boundary(self):
        end = self.epoch("2026-11-19T23:59:59")
        start = end + 1
        with ThreadPoolExecutor(max_workers=4) as executor:
            list(executor.map(lambda size: cm_usage.report_audio({"session": "1" * 32, "bytes": size}, end),
                              [100, 40, 100, 200, 80]))
        cm_usage.report_audio({"session": "1" * 32, "bytes": 250}, start)
        self.assertEqual(cm_usage.snapshot(end)["periods"]["day"]["total"]["directEstimatedBytes"], 200)
        self.assertEqual(cm_usage.snapshot(start)["periods"]["day"]["total"]["directEstimatedBytes"], 50)
        self.assertEqual(cm_usage.snapshot(start)["periods"]["month"]["total"]["directEstimatedBytes"], 250)

    def test_invalid_reports_and_failed_audio_write(self):
        for body in (None, {"session": "bad", "bytes": 1}, {"session": "a" * 32, "bytes": True},
                     {"session": "a" * 32, "bytes": cm_usage.MAX_AUDIO_BYTES + 1}):
            with self.assertRaises(ValueError):
                cm_usage.report_audio(body)
        stream = io.BytesIO()
        stream.close()
        with self.assertRaises(ValueError):
            cm_usage.write_audio(SimpleNamespace(wfile=stream), b"audio")
        self.assertEqual(cm_usage.snapshot()["periods"]["day"]["total"]["servedBytes"], 0)

    def test_platform_breakdown_and_legacy_fallback(self):
        now = self.epoch("2026-12-31T10:30:00")
        hour = cm_usage._hour(now)
        with cm_db.connect() as conn:
            conn.execute(
                "INSERT INTO usage_hourly(hour, api_calls, served_bytes, direct_bytes) VALUES(?, ?, ?, ?)",
                (hour, 2, 100, 50),
            )
            conn.commit()
        with patch.object(cm_usage.time, "time", return_value=now):
            cm_usage.write_audio(SimpleNamespace(wfile=io.BytesIO()), b"q" * 40, platform="qqmusic")
            cm_usage.write_audio(SimpleNamespace(wfile=io.BytesIO()), b"k" * 20, platform="kugou")
        cm_usage.report_audio({"session": "c" * 32, "bytes": 300, "platform": "netease"}, now)
        cm_usage.report_audio({"session": "d" * 32, "bytes": 70}, now)
        with self.assertRaises(ValueError):
            cm_usage.report_audio({"session": "e" * 32, "bytes": 10, "platform": "unknown"}, now)

        pre = cm_usage.snapshot(now)
        self.assertEqual([item["id"] for item in pre["platforms"]], list(cm_usage.PLATFORM_IDS))
        day = pre["periods"]["day"]
        self.assertEqual(day["platforms"]["qqmusic"], {"servedBytes": 40, "directEstimatedBytes": 0})
        self.assertEqual(day["platforms"]["kugou"], {"servedBytes": 20, "directEstimatedBytes": 0})
        self.assertEqual(day["platforms"]["netease"], {"servedBytes": 0, "directEstimatedBytes": 300})
        self.assertEqual(day["platforms"]["other"], {"servedBytes": 100, "directEstimatedBytes": 120})
        self.assertEqual(
            sum(v["servedBytes"] for v in day["platforms"].values()),
            day["total"]["servedBytes"],
        )
        self.assertEqual(
            sum(v["directEstimatedBytes"] for v in day["platforms"].values()),
            day["total"]["directEstimatedBytes"],
        )
        cm_usage.flush()
        post = cm_usage.snapshot(now)
        self.assertEqual(post["periods"]["day"], day)
        bucket = [point for point in post["periods"]["day"]["series"] if point["t"] == hour][0]
        self.assertEqual(bucket["platforms"]["qqmusic"]["servedBytes"], 40)
        self.assertEqual(bucket["platforms"]["netease"]["directEstimatedBytes"], 300)
        self.assertNotIn("currenttv", bucket["platforms"])

    def test_concurrent_platform_receipts_and_db_migration(self):
        now = self.epoch("2026-12-31T12:00:00")
        with ThreadPoolExecutor(max_workers=4) as executor:
            list(executor.map(
                lambda size: cm_usage.report_audio({"session": "2" * 32, "bytes": size, "platform": "qqmusic"}, now),
                [50, 120, 80, 200],
            ))
        cm_usage.report_audio({"session": "2" * 32, "bytes": 260, "platform": "netease"}, now)
        day = cm_usage.snapshot(now)["periods"]["day"]
        self.assertEqual(day["platforms"]["qqmusic"]["directEstimatedBytes"], 260)
        self.assertEqual(day["platforms"]["netease"]["directEstimatedBytes"], 0)

        with tempfile.TemporaryDirectory() as tmp:
            legacy_db = os.path.join(tmp, "legacy.db")
            with patch.object(cm_db, "DB_PATH", legacy_db):
                with cm_db.connect() as conn:
                    conn.execute(
                        "CREATE TABLE usage_audio_receipts "
                        "(session TEXT PRIMARY KEY, bytes INTEGER NOT NULL, updated_at INTEGER NOT NULL)"
                    )
                    conn.commit()
                cm_db.init()
                with cm_db.connect() as conn:
                    cols = {r[1] for r in conn.execute("PRAGMA table_info(usage_audio_receipts)")}
                self.assertIn("platform", cols)
