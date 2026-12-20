"""AV3A runtime model and normative table delivery for Web spatial audio."""
from dataclasses import dataclass
import hashlib
import os
from pathlib import Path
import threading


VERSION = "0.1.0"


@dataclass(frozen=True)
class AssetSpec:
    name: str
    size: int
    sha256: str


ASSETS = {
    "avs3a_hyper_model.bin": AssetSpec(
        "avs3a_hyper_model.bin",
        79930,
        "55d56a17dbfa22da21f2fa945ebe13824d246fe8b2669a63e0440316282ae068",
    ),
    "avs3a_fd_tables.bin": AssetSpec(
        "avs3a_fd_tables.bin",
        43968,
        "6b8e25a332edf722c81c494c85ab57d90f145d1524fd808e01333e1c9a6d39d5",
    ),
    "avs3a_mcr_rotations.bin": AssetSpec(
        "avs3a_mcr_rotations.bin",
        18432,
        "9fe0ece1f78509f66847b9b31c60efed6a2185b5ee533e0b17e66cf3b5df61bc",
    ),
    "avs3a_hoa_spatial_tables.bin": AssetSpec(
        "avs3a_hoa_spatial_tables.bin",
        6400,
        "641e93f65c86376815560119d6704064d33528ecddd331bab133f189164aec50",
    ),
}

_cache_lock = threading.Lock()
_cache = {"dir": "", "mtime": None, "data": None}


class Error(Exception):
    """Domain error mapped to HTTP status and machine-readable code."""

    def __init__(self, status, code, message):
        super().__init__(message)
        self.status, self.code = status, code


def assets_dir():
    """Return configured external directory for AV3A normative assets."""
    return os.environ.get("CM_AV3A_ASSETS_DIR", "").strip()


def _dir_mtime_ns(directory: Path):
    try:
        st = directory.stat()
        return st.st_mtime_ns if directory.is_dir() else None
    except OSError:
        return None


def _read_verified(directory: Path, spec: AssetSpec):
    path = directory / spec.name
    try:
        if path.is_symlink() or not path.is_file():
            return None
        size = path.stat().st_size
        if size != spec.size:
            return None
        data = path.read_bytes()
    except OSError:
        return None
    if len(data) != spec.size:
        return None
    digest = hashlib.sha256(data).hexdigest()
    if digest != spec.sha256:
        return None
    return data


def _load_all():
    raw_dir = assets_dir()
    if not raw_dir:
        return None
    directory = Path(raw_dir)
    mtime = _dir_mtime_ns(directory)
    if mtime is None:
        return None
    with _cache_lock:
        if _cache["dir"] == raw_dir and _cache["mtime"] == mtime:
            return _cache["data"]
    loaded = {}
    for name, spec in ASSETS.items():
        data = _read_verified(directory, spec)
        if data is None:
            loaded = None
            break
        loaded[name] = data
    with _cache_lock:
        _cache["dir"] = raw_dir
        _cache["mtime"] = mtime
        _cache["data"] = loaded
    return loaded


def capabilities():
    """Describe AV3A runtime asset availability for the Web decoder."""
    loaded = _load_all()
    if not loaded:
        return {"enabled": False, "version": VERSION, "assets": []}
    return {
        "enabled": True,
        "version": VERSION,
        "assets": [
            {"name": spec.name, "size": spec.size, "sha256": spec.sha256}
            for spec in ASSETS.values()
        ],
    }


def asset_bytes(name):
    """Return verified bytes and SHA-256 for a whitelisted AV3A normative asset."""
    spec = ASSETS.get(name)
    if spec is None:
        raise Error(404, "not_found", "未找到对应的 AV3A 资源")
    loaded = _load_all()
    if not loaded or name not in loaded:
        raise Error(503, "av3a_assets_unavailable", "AV3A 模型资源暂不可用")
    return loaded[name], spec.sha256
