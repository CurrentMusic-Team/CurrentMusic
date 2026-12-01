"""Regression coverage for Beijing geolocation false positives and old caches."""
import io
import json
import os
import sqlite3
import sys
import tempfile
import time
import unittest
from unittest import mock

sys.path.insert(0, os.path.dirname(os.path.dirname(os.path.abspath(__file__))))
import cm_region as R


class TestLookupVerification(unittest.TestCase):
    ip = "240e:1234:5678::1"

    def primary(self, **extra):
        return {"status": "success", "query": self.ip, "country": "中国",
                "regionName": "北京市", "isp": "China Telecom", **extra}

    def secondary(self, **extra):
        return {"success": True, "ip": self.ip, "country_code": "CN",
                "region": "广东省", "connection": {"isp": "China Telecom"}, **extra}

    def lookup(self, primary, secondary=None):
        responses = [io.BytesIO(json.dumps(primary).encode())]
        if secondary is not None:
            responses.append(io.BytesIO(json.dumps(secondary).encode()))
        with mock.patch.object(R.urllib.request, "urlopen", side_effect=responses) as request:
            result = R._lookup_raw(self.ip)
        return result, request

    def test_ipv6_false_beijing_is_replaced_with_verified_province(self):
        result, request = self.lookup(self.primary(), self.secondary())
        self.assertEqual(result, ("广东", False))
        self.assertEqual(request.call_count, 2)
        self.assertTrue(request.call_args.args[0].full_url.startswith("https://ipwho.is/"))

    def test_actual_beijing_and_ipv4_are_supported(self):
        for ip in (self.ip, "36.59.138.2"):
            with self.subTest(ip=ip), mock.patch.object(self, "ip", ip):
                self.assertEqual(self.lookup(self.primary(), self.secondary(region="北京市"))[0],
                                 ("北京", False))

    def test_other_provinces_and_foreign_countries_use_one_request(self):
        for country, region, expected in (("中国", "安徽省", "安徽"), ("美国", "Virginia", "美国")):
            result, request = self.lookup(self.primary(country=country, regionName=region))
            self.assertEqual(result, (expected, False))
            self.assertEqual(request.call_count, 1)

    def test_primary_hosting_is_never_overridden_by_secondary(self):
        result, request = self.lookup(self.primary(hosting=True))
        self.assertEqual(result, ("", True))
        self.assertEqual(request.call_count, 1)

    def test_wrong_query_address_is_rejected(self):
        for value in (None, "8.8.8.8", "invalid"):
            result, request = self.lookup(self.primary(query=value))
            self.assertEqual(result, ("", False))
            self.assertEqual(request.call_count, 1)

    def test_secondary_failure_or_unusable_result_never_falls_back_to_beijing(self):
        for data in (None, [], {"success": False}, self.secondary(ip="8.8.8.8"),
                     self.secondary(country_code="US"), self.secondary(region=""),
                     self.secondary(region="Guangdong"), self.secondary(success="true")):
            with self.subTest(data=data):
                # An exhausted mock simulates an unavailable secondary endpoint.
                self.assertEqual(self.lookup(self.primary(), data)[0], ("", False))

    def test_secondary_hosting_is_rejected(self):
        result, _ = self.lookup(self.primary(), self.secondary(connection={"org": "Example Hosting"}))
        self.assertEqual(result, ("", True))

    def test_verification_network_error_does_not_return_primary_beijing(self):
        response = io.BytesIO(json.dumps(self.primary()).encode())
        with mock.patch.object(R.urllib.request, "urlopen", side_effect=[response, OSError("offline")]):
            self.assertEqual(R._lookup_raw(self.ip), ("", False))

    def test_equivalent_ipv6_spellings_match(self):
        result, _ = self.lookup(self.primary(query="240e:1234:5678:0:0:0:0:1"), self.secondary())
        self.assertEqual(result, ("广东", False))


class TestCacheMigration(unittest.TestCase):
    def setUp(self):
        self.directory = tempfile.TemporaryDirectory()
        self.addCleanup(self.directory.cleanup)
        self.path = os.path.join(self.directory.name, "region.db")
        self.patch = mock.patch.object(R.cm_db, "connect", side_effect=self.connect)
        self.patch.start()
        self.addCleanup(self.patch.stop)
        with self.connect() as conn:
            conn.execute("CREATE TABLE ip_regions(prefix TEXT PRIMARY KEY, region TEXT NOT NULL, ts INTEGER NOT NULL)")
            conn.executemany("INSERT INTO ip_regions VALUES(?,?,?)", [
                ("36.59.138.0/24", "北京", int(time.time())),
                ("240e:1234:5678::/48", "北京", int(time.time())),
                ("36.59.139.0/24", "安徽", int(time.time())),
            ])
        with self.connect() as conn:
            R.init_region_tables(conn)

    def connect(self):
        conn = sqlite3.connect(self.path)
        conn.row_factory = sqlite3.Row
        self.addCleanup(conn.close)
        return conn

    def test_old_beijing_cache_is_invalidated_without_losing_other_regions(self):
        for prefix in ("36.59.138.0/24", "240e:1234:5678::/48"):
            self.assertEqual(R._cached(prefix), "")
        self.assertEqual(R._cached("36.59.139.0/24"), "安徽")

    def test_verified_beijing_is_cached_and_initialization_is_repeatable(self):
        R._remember("240e:1234:5678::/48", "北京")
        with self.connect() as conn:
            R.init_region_tables(conn)
        self.assertEqual(R._cached("240e:1234:5678::/48"), "北京")

    def test_corrected_result_replaces_stale_cache(self):
        R._remember("240e:1234:5678::/48", "广东")
        self.assertEqual(R._cached("240e:1234:5678::/48"), "广东")
        with self.connect() as conn:
            row = conn.execute("SELECT verified FROM ip_regions WHERE prefix=?", ("240e:1234:5678::/48",)).fetchone()
        self.assertEqual(row["verified"], 1)


if __name__ == "__main__":
    unittest.main()
