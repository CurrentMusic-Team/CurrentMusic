"""Tests for external AV3A normative asset capability and delivery endpoints."""
import hashlib
import json
import os
from pathlib import Path
import sys
import tempfile
import unittest
from unittest.mock import patch

sys.path.insert(0, str(Path(__file__).resolve().parents[1]))
import cm_server
import cm_spatial
import test_password_reset as harness


def _reset_cache():
    with cm_spatial._cache_lock:
        cm_spatial._cache.update({"dir": "", "mtime": None, "data": None})


class SpatialAssetTests(unittest.TestCase):
    setUp = harness.TestPasswordReset.setUp
    _cleanup = harness.TestPasswordReset._cleanup

    def raw_call(self, method, path):
        request = harness._Handler(method, path)
        headers = {}
        request.send_header = headers.__setitem__
        cm_server.Handler._dispatch(request, method)
        return request.status, request.wfile.getvalue(), headers

    def make_fixture_dir(self, *, corrupt=None, missing=None):
        temp = tempfile.TemporaryDirectory()
        self.addCleanup(temp.cleanup)
        root = Path(temp.name)
        fake_specs = {}
        payloads = {}
        for idx, spec in enumerate(cm_spatial.ASSETS.values()):
            data = (bytes([65 + idx]) * spec.size)
            digest = hashlib.sha256(data).hexdigest()
            fake_specs[spec.name] = cm_spatial.AssetSpec(spec.name, spec.size, digest)
            payloads[spec.name] = data
            if spec.name == missing:
                continue
            written = (b"\x00" * spec.size) if spec.name == corrupt else data
            (root / spec.name).write_bytes(written)
        return root, fake_specs, payloads

    def test_disabled_when_env_missing(self):
        _reset_cache()
        with patch.dict(os.environ, {"CM_AV3A_ASSETS_DIR": ""}):
            status, raw, headers = self.raw_call("GET", "/spatial/av3a/capabilities")
        self.assertEqual(status, 200)
        self.assertEqual(headers["Cache-Control"], "public, max-age=60")
        self.assertEqual(json.loads(raw), {"enabled": False, "version": cm_spatial.VERSION, "assets": []})
        with patch.dict(os.environ, {"CM_AV3A_ASSETS_DIR": ""}):
            status, raw, _ = self.raw_call("GET", "/spatial/av3a/assets/avs3a_hyper_model.bin")
        self.assertEqual(status, 503)
        self.assertEqual(json.loads(raw)["code"], "av3a_assets_unavailable")

    def test_rejects_corrupt_or_missing_assets(self):
        for kwargs in ({"missing": "avs3a_fd_tables.bin"}, {"corrupt": "avs3a_hyper_model.bin"}):
            _reset_cache()
            root, fake_specs, _ = self.make_fixture_dir(**kwargs)
            with patch.dict(os.environ, {"CM_AV3A_ASSETS_DIR": str(root)}), \
                 patch.object(cm_spatial, "ASSETS", fake_specs):
                status, raw, _ = self.raw_call("GET", "/spatial/av3a/capabilities")
                self.assertEqual(status, 200)
                self.assertFalse(json.loads(raw)["enabled"])
                status2, _, _ = self.raw_call("GET", "/spatial/av3a/assets/avs3a_mcr_rotations.bin")
                self.assertEqual(status2, 503)

    def test_rejects_unknown_or_traversal_paths(self):
        _reset_cache()
        root, fake_specs, _ = self.make_fixture_dir()
        with patch.dict(os.environ, {"CM_AV3A_ASSETS_DIR": str(root)}), \
             patch.object(cm_spatial, "ASSETS", fake_specs):
            for bad in ("/spatial/av3a/assets/../cm_db.py", "/spatial/av3a/assets/unknown.bin"):
                status, _, _ = self.raw_call("GET", bad)
                self.assertEqual(status, 404)

    def test_serves_verified_assets_and_capabilities(self):
        _reset_cache()
        root, fake_specs, payloads = self.make_fixture_dir()
        with patch.dict(os.environ, {"CM_AV3A_ASSETS_DIR": str(root)}), \
             patch.object(cm_spatial, "ASSETS", fake_specs):
            status, raw, _ = self.raw_call("GET", "/spatial/av3a/capabilities")
            self.assertEqual(status, 200)
            caps = json.loads(raw)
            self.assertTrue(caps["enabled"])
            self.assertEqual(len(caps["assets"]), 4)
            for name, expected in payloads.items():
                st, body, hdr = self.raw_call("GET", f"/spatial/av3a/assets/{name}")
                self.assertEqual(st, 200)
                self.assertEqual(body, expected)
                self.assertEqual(hdr["Content-Type"], "application/octet-stream")
                self.assertEqual(hdr["Cache-Control"], "public, max-age=31536000, immutable")
                self.assertEqual(hdr["Access-Control-Allow-Origin"], "*")
                self.assertEqual(hdr["ETag"], f'"{fake_specs[name].sha256}"')


if __name__ == "__main__":
    unittest.main()
