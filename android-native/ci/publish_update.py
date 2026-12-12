"""Publish an extracted Engine Pocket Actions artifact to the existing HTTPS service."""

import argparse
import fcntl
import hashlib
import json
import os
from pathlib import Path
import re
import shutil
import tempfile


def sha256(path):
    with path.open("rb") as handle:
        return hashlib.file_digest(handle, "sha256").hexdigest()


def publish(artifact, releases, web):
    apk = artifact / "currentmusic-engine-pocket.apk"
    update = artifact / "engine-android.json"
    if update.stat().st_size > 16384:
        raise ValueError("Update metadata exceeds the 16 KB client limit")
    info = json.loads(update.read_text())
    if "changelog" in info and (not isinstance(info["changelog"], str) or len(info["changelog"]) > 1200):
        raise ValueError("Update changelog must be plain text with at most 1200 characters")
    name = info["fileName"]
    code = info["versionCode"]
    version = info["versionName"]
    github_url = info.get("githubUrl")
    if github_url is not None and (
        not isinstance(github_url, str)
        or not github_url.startswith(
            f"https://github.com/CurrentMusic-Team/CurrentMusic/releases/download/opencm-v{version}/"
        )
    ):
        raise ValueError("Update githubUrl is invalid for this release")
    if (
        info["packageName"] != "com.rcst20.currentmusic.engine"
        or type(code) is not int
        or code < 1
        or not re.fullmatch(r"[0-9]+\.[0-9]+\.[0-9]+", version)
        or name != f"currentmusic-engine-pocket-{code}-{version}.apk"
        or info["size"] != apk.stat().st_size
        or info["sha256"] != sha256(apk)
    ):
        raise ValueError("Update metadata does not match the signed artifact")
    current = web / update.name
    target = releases / name
    with (releases / ".engine-pocket-publish.lock").open("ab") as lock:
        fcntl.flock(lock, fcntl.LOCK_EX)
        if current.exists() and json.loads(current.read_text())["versionCode"] > code:
            raise ValueError("Refusing to downgrade the update channel")
        if target.exists() and sha256(target) != info["sha256"]:
            raise ValueError("A different APK already uses this version")
        if not target.exists():
            atomic_copy(apk, target)
        mirror = web / "engine-download" / name
        mirror.parent.mkdir(parents=True, exist_ok=True)
        if mirror.exists() and sha256(mirror) != info["sha256"]:
            raise ValueError("A different APK already exists on the download mirror")
        if not mirror.exists():
            atomic_copy(apk, mirror)
        atomic_copy(apk, web / "engine-download" / "OpenCT-latest.apk")
        atomic_copy(update, current)
    print(f"Published v{version} ({code}) to the Engine Pocket channel")


def atomic_copy(source, target):
    fd, temporary = tempfile.mkstemp(prefix=".engine-pocket-", dir=target.parent)
    try:
        with os.fdopen(fd, "wb") as output, source.open("rb") as input_file:
            shutil.copyfileobj(input_file, output)
            os.fchmod(output.fileno(), 0o644)
            output.flush()
            os.fsync(output.fileno())
        os.replace(temporary, target)
    finally:
        Path(temporary).unlink(missing_ok=True)


if __name__ == "__main__":
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("artifact", type=Path)
    parser.add_argument("--releases", type=Path, required=True)
    parser.add_argument("--web", type=Path, required=True)
    args = parser.parse_args()
    publish(args.artifact, args.releases, args.web)
