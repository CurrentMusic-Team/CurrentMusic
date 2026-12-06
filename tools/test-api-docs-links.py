#!/usr/bin/env python3
"""Rendered links must be checked after Docusaurus applies its base URL."""
import importlib.util
from pathlib import Path
import tempfile
import unittest

spec = importlib.util.spec_from_file_location('links', Path(__file__).with_name('check-api-docs-links.py'))
links = importlib.util.module_from_spec(spec)
spec.loader.exec_module(links)


class LinkTests(unittest.TestCase):
    def check_page(self, html):
        with tempfile.TemporaryDirectory(prefix='cm-docs-links-') as directory:
            root = Path(directory)
            (root / 'index.html').write_text(html)
            (root / 'guide').mkdir()
            (root / 'guide/index.html').write_text('<h1 id="中文">Guide</h1>')
            (root / 'manifest.json').write_text('[]')
            return links.check(root)[0]

    def test_root_apps_and_encoded_document_anchors(self):
        self.assertEqual(self.check_page('''
            <a href="/app/">Web</a><a href="/app/auto">Speed</a>
            <a href="/cm/health">API</a><a href="/station">Station</a>
            <a href="/api-docs/guide/#%E4%B8%AD%E6%96%87">Guide</a>
            <a href="/api-docs/manifest.json">Manifest</a>
        '''), [])

    def test_accidental_base_prefix_and_missing_assets_are_rejected(self):
        failures = self.check_page('''
            <a href="/api-docs/app/">Web</a><a href="/api-docs/app/auto">Speed</a>
            <a href="/api-docs/cm/health">API</a><a href="/api-docs/station">Station</a>
            <script src="/api-docs/missing.js"></script>
        ''')
        self.assertEqual(len(failures), 5)
        self.assertTrue(all(reason == 'missing document or asset' for _, _, reason in failures))

    def test_anchor_local_demo_and_unresolved_protocol_are_rejected(self):
        failures = self.check_page('''
            <a href="/api-docs/guide/#absent">Broken anchor</a>
            <a href="http://localhost:3000/cloud.html">Local demo</a>
            <a href="pathname:///app/auto">Unprocessed</a>
        ''')
        self.assertEqual(len(failures), 3)


if __name__ == '__main__':
    unittest.main()
