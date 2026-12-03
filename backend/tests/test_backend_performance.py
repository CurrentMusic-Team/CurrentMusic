"""Regression coverage for burst connections and cold recommendation requests."""
import http.client
import json
import os
import sys
import threading
import unittest
from unittest.mock import patch

sys.path.insert(0, os.path.dirname(os.path.dirname(os.path.abspath(__file__))))
import cm_server


class BackendPerformanceTests(unittest.TestCase):
    def test_burst_connections_queue_without_tcp_retransmission(self):
        server = cm_server.Server(("127.0.0.1", 0), cm_server.Handler)
        connections = []
        worker = None
        try:
            # Hold off accept() to reproduce a busy server. A backlog of five
            # stalls the seventh connection before a request can be dispatched.
            for _ in range(16):
                conn = http.client.HTTPConnection(*server.server_address, timeout=1)
                connections.append(conn)
                conn.request("GET", "/health")
            worker = threading.Thread(target=server.serve_forever, daemon=True)
            worker.start()
            for conn in connections:
                response = conn.getresponse()
                self.assertEqual(response.status, 200)
                self.assertTrue(json.loads(response.read())["ok"])
        finally:
            for conn in connections:
                conn.close()
            if worker is not None:
                server.shutdown()
                worker.join(timeout=3)
            server.server_close()

    def daily(self, artists, cache_get, search):
        # The test runner provides a temporary DB; these mocks also keep
        # recommendation tests independent of account data and upstreams.
        with patch.object(cm_server.cm_db, "cache_get", side_effect=cache_get), \
                patch.object(cm_server.cm_db, "cache_set") as cache_set, \
                patch.object(cm_server.cm_db, "top_liked_artists", return_value=artists), \
                patch.object(cm_server.cm_db, "like_ids", side_effect=[[99], [98]]), \
                patch.object(cm_server.cm_ncm, "search", side_effect=search) as upstream:
            result = cm_server._payload_daily({"id": 1})
            return result, cache_set.call_args_list, upstream.call_args_list

    def test_all_five_cold_artist_queries_can_run_together(self):
        artists = ["1", "2", "3", "4", "5"]
        barrier = threading.Barrier(len(artists), timeout=3)

        def search(artist, limit):
            barrier.wait()
            return [{"ncm_id": int(artist)}]

        result, writes, calls = self.daily(
            artists, lambda key: '[{"ncm_id":90}]' if key == "daily:v1" else None, search)
        self.assertEqual(result["artists"], artists)
        self.assertEqual({song["ncm_id"] for song in result["forYou"]}, {1, 2, 3, 4, 5})
        self.assertEqual(len(calls), 5)
        self.assertEqual(len(writes), 5)

    def test_cache_hits_skip_upstreams_and_thread_pool(self):
        def cache_get(key):
            return '[{"ncm_id":90}]' if key == "daily:v1" else '[{"ncm_id":1}]'

        with patch.object(cm_server, "ThreadPoolExecutor") as pool:
            result, writes, calls = self.daily(["cached"], cache_get, None)
        pool.assert_not_called()
        self.assertEqual(result["forYou"], [{"ncm_id": 1}])
        self.assertEqual(writes, [])
        self.assertEqual(calls, [])

    def test_partial_failure_keeps_cache_filtering_and_deterministic_order(self):
        slow_started, fast_done = threading.Event(), threading.Event()
        artists = ["cached", "slow", "fast", "failed"]

        def cache_get(key):
            if key == "daily:v1":
                return '[{"ncm_id":90}]'
            if key.startswith("foryou:cached:"):
                return '[{"ncm_id":1,"name":"cached"},{"ncm_id":99}]'
            return None

        def search(artist, limit):
            if artist == "slow":
                slow_started.set()
                if not fast_done.wait(3):
                    raise RuntimeError("independent searches were serialized")
                return [{"ncm_id": 1, "name": "duplicate"}, {"ncm_id": 2}, {"ncm_id": 98}]
            if artist == "fast":
                if not slow_started.wait(3):
                    raise RuntimeError("slow search never started")
                fast_done.set()
                return [{"ncm_id": 3}]
            raise cm_server.cm_ncm.NcmError("fixture upstream failure")

        result, writes, calls = self.daily(artists, cache_get, search)
        self.assertEqual(result["daily"], [{"ncm_id": 90}])
        self.assertEqual(result["artists"], artists)
        self.assertEqual({song["ncm_id"] for song in result["forYou"]}, {1, 2, 3})
        self.assertIn({"ncm_id": 1, "name": "cached"}, result["forYou"])
        self.assertEqual(len(calls), 3)
        self.assertEqual(len(writes), 2)
        # Complete in a different order on a later request: the seeded shuffle
        # still receives the same artist order and produces the same response.
        def immediate(artist, limit):
            if artist == "slow":
                return [{"ncm_id": 1, "name": "duplicate"}, {"ncm_id": 2}, {"ncm_id": 98}]
            if artist == "fast":
                return [{"ncm_id": 3}]
            raise cm_server.cm_ncm.NcmError("fixture upstream failure")

        repeated, _, _ = self.daily(artists, cache_get, immediate)
        self.assertEqual(result, repeated)


if __name__ == "__main__":
    unittest.main()
