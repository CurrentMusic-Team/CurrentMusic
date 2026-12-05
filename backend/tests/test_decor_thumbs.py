#!/usr/bin/env python3
"""挂件缩略图：档位、生成、缓存与回退。"""
from __future__ import annotations

import json
import io
import os
import sys
import tempfile
import unittest
from unittest import mock

sys.path.insert(0, os.path.dirname(os.path.dirname(os.path.abspath(__file__))))

import cm_decor  # noqa: E402


class TestThumbSize(unittest.TestCase):
    def test_buckets(self):
        self.assertEqual(cm_decor.thumb_size("1"), 32)
        self.assertEqual(cm_decor.thumb_size("33"), 48)
        self.assertEqual(cm_decor.thumb_size("100"), 128)
        self.assertEqual(cm_decor.thumb_size("999"), 256)

    def test_invalid(self):
        for value in (None, "", "abc", "0", "-4"):
            self.assertIsNone(cm_decor.thumb_size(value))


class TestThumbGeneration(unittest.TestCase):
    def setUp(self):
        try:
            from PIL import Image
        except Exception:  # noqa: BLE001  —— PIL 可选
            self.skipTest("Pillow unavailable")
        self.tmp = tempfile.TemporaryDirectory()
        self.addCleanup(self.tmp.cleanup)
        src_dir = os.path.join(self.tmp.name, "decor")
        thumb_dir = os.path.join(self.tmp.name, "thumbs")
        os.makedirs(src_dir)
        gif = os.path.join(src_dir, "testdecor.gif")
        # 随机噪声让 512px 源图有足够体积，缩到 256px 才能明显变小。
        frame = Image.frombytes("RGBA", (512, 512), os.urandom(512 * 512 * 4))
        frame.save(gif, save_all=True, append_images=[frame], duration=100, loop=0)
        manifest = os.path.join(self.tmp.name, "manifest.json")
        with open(manifest, "w", encoding="utf-8") as f:
            json.dump([{
                "id": "testdecor", "name": "test", "file": "testdecor.gif",
                "format": "gif", "width": 512, "height": 512, "scale": 1.0,
                "bytes": os.path.getsize(gif),
            }], f)

        self._old = (cm_decor.MANIFEST, cm_decor.IMAGE_DIRS, cm_decor.THUMB_DIR)
        cm_decor.MANIFEST = manifest
        cm_decor.IMAGE_DIRS = [src_dir]
        cm_decor.THUMB_DIR = thumb_dir
        cm_decor._catalog, cm_decor._by_id, cm_decor._manifest_stamp = [], {}, (0, 0)

        def restore():
            cm_decor.MANIFEST, cm_decor.IMAGE_DIRS, cm_decor.THUMB_DIR = self._old
            cm_decor._catalog, cm_decor._by_id, cm_decor._manifest_stamp = [], {}, (0, 0)
        self.addCleanup(restore)
        self.thumb_dir = thumb_dir

    def test_default_returns_resized_original_format(self):
        data, ctype = cm_decor.open_image("testdecor")
        self.assertGreater(len(data), 0)
        self.assertEqual(ctype, "image/gif")
        self.assertTrue(os.path.isfile(os.path.join(self.thumb_dir, f"testdecor-256-v{cm_decor.THUMB_VERSION}.gif")))
        self.assertLess(len(data), os.path.getsize(
            os.path.join(cm_decor.IMAGE_DIRS[0], "testdecor.gif")))

    def test_size_request_prefers_webp(self):
        data, ctype = cm_decor.open_image("testdecor", max_px=32, want_webp=True)
        self.assertGreater(len(data), 0)
        self.assertIn(ctype, ("image/webp", "image/gif"))
        ext = "webp" if ctype == "image/webp" else "gif"
        self.assertTrue(os.path.isfile(os.path.join(self.thumb_dir, f"testdecor-32-v{cm_decor.THUMB_VERSION}.{ext}")))

    def test_legacy_opaque_cache_is_ignored(self):
        os.makedirs(self.thumb_dir)
        with open(os.path.join(self.thumb_dir, "testdecor-256.gif"), "wb") as f:
            f.write(b"old opaque thumbnail")
        data, ctype = cm_decor.open_image("testdecor")
        self.assertEqual(ctype, "image/gif")
        self.assertTrue(data.startswith(b"GIF8"))

    def test_transparency_and_disposal_in_all_frames_and_webp_fallback(self):
        from PIL import Image, ImageDraw
        frames = []
        for x in (16, 160):
            frame = Image.new("RGBA", (256, 256), (0, 0, 0, 0))
            # 黑色实体不能被当作透明色；移动后原位置必须恢复透明。
            ImageDraw.Draw(frame).rectangle((x, 16, x + 48, 64), fill=(0, 0, 0, 255))
            frames.append(frame)
        source = io.BytesIO()
        frames[0].save(source, "GIF", save_all=True, append_images=frames[1:],
                       duration=[100, 200], disposal=2, loop=0)
        original_resize = cm_decor._resize_image
        for want_webp in (False, True):
            with self.subTest(want_webp=want_webp):
                def resize(data, item, px, webp):
                    return None if webp else original_resize(data, item, px, False)

                # 模拟 WebP 编码器不可用，前端请求也必须安全回退到 GIF。
                with mock.patch.object(cm_decor, "_read_source", return_value=source.getvalue()), \
                     mock.patch.object(cm_decor, "_resize_image", side_effect=resize):
                    data, ctype = cm_decor.open_image("testdecor", max_px=128, want_webp=want_webp)
                self.assertEqual(ctype, "image/gif")
                # 小素材可能原样返回；另行检查编码结果，确保真的覆盖透明色修复。
                encoded, _, _ = original_resize(source.getvalue(), {"format": "gif"}, 128, False)
                for blob in (data, encoded):
                    self.assert_transparent_animation(blob)

    def assert_transparent_animation(self, data):
        from PIL import Image, ImageSequence

        image = Image.open(io.BytesIO(data))
        decoded = [f.convert("RGBA") for f in ImageSequence.Iterator(image)]
        self.assertEqual(len(decoded), 2)
        scale = image.width / 128
        pixel = lambda frame, x, y: frame.getpixel((int(x * scale), int(y * scale)))
        for frame in decoded:
            self.assertEqual(pixel(frame, 64, 64)[3], 0)
        self.assertEqual(pixel(decoded[0], 16, 16), (0, 0, 0, 255))
        self.assertEqual(pixel(decoded[1], 16, 16)[3], 0)
        self.assertEqual(pixel(decoded[1], 88, 16), (0, 0, 0, 255))

    def test_missing_decoration(self):
        self.assertEqual(cm_decor.open_image("nosuchid"), (None, None))


if __name__ == "__main__":
    unittest.main()
