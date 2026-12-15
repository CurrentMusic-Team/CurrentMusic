"""Provider scheduling tests with no installed LDDC or network access."""
import importlib.util
import logging
import sys
import threading
import time
import unittest
from pathlib import Path
from unittest import mock


def load_bridge():
    path = Path(__file__).resolve().parents[2] / 'tools' / 'lddc_bridge.py'
    spec = importlib.util.spec_from_file_location('lddc_bridge', path)
    bridge = importlib.util.module_from_spec(spec)
    with mock.patch.object(sys, 'path', sys.path.copy()), mock.patch.dict(sys.modules, {'LDDC': None}), \
            mock.patch.object(logging.Logger, 'exception'):
        spec.loader.exec_module(bridge)
    return bridge


class AutoLookupTests(unittest.TestCase):
    @classmethod
    def setUpClass(cls):
        cls.bridge = load_bridge()
        cls.addClassCleanup(cls.bridge._workers.shutdown)

    def lookup(self, fetch, budget=2, **kwargs):
        b = self.bridge
        with (mock.patch.object(b, 'API', {'mock': True}),
              mock.patch.object(b, 'DEADLINE', budget),
              mock.patch.object(b, 'SOURCE_PRIORITY', ('KG', 'QM', 'NE')),
              mock.patch.object(b, '_source', side_effect=lambda name: name),
              mock.patch.object(b, '_try_source', side_effect=fetch),
              mock.patch.object(b, '_cache', {})):
            return b.lookup(dict(title='song', strategy='auto', allowLine=True, **kwargs))

    def test_slow_qq_does_not_consume_other_providers_budget(self):
        release = threading.Event()
        def fetch(name, *_):
            if name == 'QM':
                release.wait(3)
                return None
            return {'source': 'lddc:' + name.lower(), 'wordLevel': name == 'KG'}
        try:
            result = self.lookup(fetch, budget=.25)
            self.assertEqual(result['source'], 'lddc:kg')
            self.assertTrue(result['wordLevel'])
        finally:
            release.set()

    def test_priority_is_not_completion_order(self):
        kg_ready = threading.Event()
        def fetch(name, *_):
            if name == 'QM' and not kg_ready.wait(1):
                return None
            if name == 'KG':
                kg_ready.set()
            return {'source': 'lddc:' + name.lower(), 'wordLevel': True}
        self.assertEqual(self.lookup(fetch)['source'], 'lddc:qm')

    def test_line_or_failed_provider_cannot_hide_verbatim(self):
        def fetch(name, *_):
            if name == 'KG':
                raise TimeoutError
            return {'source': 'lddc:' + name.lower(), 'wordLevel': name == 'NE'}
        self.assertEqual(self.lookup(fetch)['source'], 'lddc:ne')

    def test_official_yrc_limits_lookup_to_qq(self):
        fetch = mock.Mock(return_value=None)
        self.assertFalse(self.lookup(fetch, qqOnly=True)['found'])
        fetch.assert_called_once()
        self.assertEqual(fetch.call_args.args[0], 'QM')
