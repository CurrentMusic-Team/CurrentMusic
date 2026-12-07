"""Generate bounded plain-text update notes from the APK's actual versionName.

Usage: release_notes.py VERSION_OR_AAPT_BADGING OUTPUT [REPOSITORY_ROOT]
Missing documentation never prevents a production APK build.
"""
import html
from pathlib import Path
import re
import sys

LIMIT = 1200


def plain(text):
    text = re.sub(r"!?\[([^\]]*)\]\([^)]+\)", r"\1", text)
    text = re.sub(r"<[^>]+>", "", text)
    return re.sub(r"\s+", " ", html.unescape(text).replace("`", "").replace("**", "")).strip()


def notes(root, version):
    readme = root / "android-native/README.md"
    if readme.is_file():
        text = readme.read_text(encoding="utf-8")
        sections = re.split(r"(?m)^## ", text)
        for section in sections[1:]:
            heading, _, body = section.partition("\n")
            if re.search(r"[（(]" + re.escape(version) + r"[）)]", heading):
                points = [plain(line[2:]) for line in body.splitlines() if line.startswith("- ")]
                if points:
                    return "\n".join("• " + point for point in points if point)[:LIMIT]
    for path in sorted((root / "docs").glob(f"android-native-*-{version}.md")):
        text = path.read_text(encoding="utf-8")
        # Delivery records contain hashes and operational details, not user-facing notes.
        text = re.split(r"(?m)^## .*生产交付", text)[0]
        section = re.search(r"(?ms)^## 改动[^\n]*\n(.*?)(?=^## |\Z)", text)
        body = section.group(1) if section else text
        points = [plain(line[2:]) for line in body.splitlines() if line.startswith("- ")]
        if points:
            return "\n".join("• " + point for point in points if point)[:LIMIT]
    return ""


if __name__ == "__main__":
    raw, output, *roots = sys.argv[1:]
    version = re.search(r"versionName='([0-9]+\.[0-9]+\.[0-9]+)'", raw)
    version = version.group(1) if version else raw
    try:
        result = notes(Path(roots[0]) if roots else Path(__file__).resolve().parents[2], version)
    except Exception:
        result = ""
    Path(output).write_text(result + ("\n" if result else ""), encoding="utf-8")
