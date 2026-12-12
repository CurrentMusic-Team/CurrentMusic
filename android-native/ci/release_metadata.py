"""Describe the signed Engine Pocket production APK for the web update channel."""

import hashlib
import json
from pathlib import Path
import re
import sys

package, apk_path, output, *notes_files = sys.argv[1:]
apk = Path(apk_path)
match = re.search(
    r"^package: name='(com\.rcst20\.currentmusic\.engine)' versionCode='([1-9][0-9]*)' "
    r"versionName='([0-9]+\.[0-9]+\.[0-9]+)'",
    package,
    re.MULTILINE,
)
if not match:
    raise SystemExit("Production APK package or version is invalid")
app_id, code, version = match.groups()
with apk.open("rb") as handle:
    digest = hashlib.file_digest(handle, "sha256").hexdigest()
manifest = {
    "packageName": app_id,
    "versionCode": int(code),
    "versionName": version,
    "fileName": f"currentmusic-engine-pocket-{code}-{version}.apk",
    "size": apk.stat().st_size,
    "sha256": digest,
    "githubUrl": (
        f"https://github.com/CurrentMusic-Team/CurrentMusic/releases/download/"
        f"opencm-v{version}/currentmusic-engine-pocket-{code}-{version}.apk"
    ),
}
if notes_files:
    try:
        changelog = Path(notes_files[0]).read_text(encoding="utf-8").strip()[:1200]
        if changelog:
            manifest["changelog"] = changelog
    except (OSError, UnicodeError):
        pass
Path(output).write_text(json.dumps(manifest, ensure_ascii=False, indent=2) + "\n")
