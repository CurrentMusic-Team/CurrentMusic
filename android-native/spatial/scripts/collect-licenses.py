#!/usr/bin/env python3
"""Collect licensed Cargo dependency notices into the APK during production CI."""
import json
from pathlib import Path
import re
import shutil
import subprocess

root = Path(__file__).resolve().parents[1]
metadata = json.loads(subprocess.check_output(
    ["cargo", "metadata", "--locked", "--format-version", "1", "--manifest-path", str(root / "Cargo.toml")]
))
destination = root.parent / "app/src/main/assets/native-licenses"
destination.mkdir(parents=True, exist_ok=True)
allowed = {"MIT", "Apache-2.0", "Zlib", "BSD-3-Clause", "BSD-2-Clause", "0BSD", "ISC", "Unicode-3.0", "CC0-1.0", "Unlicense", "BSL-1.0"}
inventory = []
for package in metadata["packages"]:
    name, version = package["name"], package["version"]
    source = Path(package["manifest_path"]).parent
    expression = package.get("license") or ""
    license_file = package.get("license_file")
    if name == "avs3a":
        expression = "MIT"  # Pinned upstream declares LICENSE.md but distributes LICENSE.
    identifiers = set(re.findall(r"[A-Za-z0-9][A-Za-z0-9.-]*", expression)) - {"OR", "AND", "WITH"}
    if not identifiers or not identifiers <= allowed:
        raise SystemExit(f"Dependency license requires review: {name} {version}")
    target = destination / f"{name}-{version}"
    target.mkdir(exist_ok=True)
    files = []
    candidates = [p for p in source.iterdir() if p.is_file() and p.name.upper().startswith(("LICENSE", "COPYING", "NOTICE"))]
    if license_file and (source / license_file).is_file():
        candidates.append(source / license_file)
    for candidate in set(candidates):
        shutil.copyfile(candidate, target / candidate.name)
        files.append(candidate.name)
    inventory.append({"name": name, "version": version, "license": expression, "notices": sorted(files)})
(destination / "dependencies.json").write_text(json.dumps(inventory, ensure_ascii=False, indent=2) + "\n")
print(f"Collected permissive license inventory for {len(inventory)} Rust packages")
