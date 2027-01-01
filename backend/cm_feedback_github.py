"""GitHub App authentication for CurrentMusic feedback publishing.

Supports least-privilege GitHub App installation tokens (recommended) and
preserves legacy ``CM_FEEDBACK_GITHUB_TOKEN`` fallback when no App environment
variable is configured. App configuration is fail-closed: if any App variable
is set but the configuration is incomplete or invalid, authentication is
treated as unconfigured and never falls back to the legacy token.
"""
from __future__ import annotations

import argparse
import base64
from contextlib import closing
from datetime import datetime, timezone
import http.client
import json
import logging
import os
from pathlib import Path
import re
import stat
import sys
import threading
import time

try:
    from cryptography.hazmat.primitives import hashes, serialization
    from cryptography.hazmat.primitives.asymmetric import padding, rsa
except ImportError:
    hashes = serialization = padding = rsa = None

log = logging.getLogger("cm")

APP_ID_ENV = "CM_FEEDBACK_GITHUB_APP_ID"
PRIVATE_KEY_FILE_ENV = "CM_FEEDBACK_GITHUB_PRIVATE_KEY_FILE"
INSTALLATION_ID_ENV = "CM_FEEDBACK_GITHUB_INSTALLATION_ID"
LEGACY_TOKEN_ENV = "CM_FEEDBACK_GITHUB_TOKEN"

_API_HOST = "api.github.com"
_API_VERSION = "2022-11-28"
_USER_AGENT = "CurrentMusic-Feedback"
_MAX_KEY_BYTES = 65536
_MAX_RESPONSE_BYTES = 256 * 1024
_TOKEN_SKEW_SECONDS = 120
_DEFAULT_TOKEN_TTL_SECONDS = 3000

_APP_ID_RE = re.compile(r"[A-Za-z0-9._-]{1,64}")
_INSTALLATION_ID_RE = re.compile(r"[1-9][0-9]{0,19}")
_REPO_RE = re.compile(r"[A-Za-z0-9_.-]+/[A-Za-z0-9_.-]+")

_LOCK = threading.Lock()
_KEY_CACHE: dict[tuple[str, int, int, int], object] = {}
_INSTALLATION_CACHE: dict[tuple[str, str, str], str] = {}
_TOKEN_CACHE: dict[tuple[str, str, str, str], tuple[str, float]] = {}
_LAST_WARNING: dict[str, float] = {}
_WARN_INTERVAL_SECONDS = 60.0


class GitHubAuthError(Exception):
    """Raised when GitHub authentication cannot provide a usable token."""

    def __init__(self, message: str, status: int | None = None):
        super().__init__(message)
        self.status = status


def _warn_once(key: str, message: str, *args) -> None:
    now = time.monotonic()
    with _LOCK:
        last = _LAST_WARNING.get(key, 0.0)
        if now - last < _WARN_INTERVAL_SECONDS:
            return
        _LAST_WARNING[key] = now
    log.warning(message, *args)


def _app_env() -> tuple[str, str, str]:
    return (
        os.environ.get(APP_ID_ENV, "").strip(),
        os.environ.get(PRIVATE_KEY_FILE_ENV, "").strip(),
        os.environ.get(INSTALLATION_ID_ENV, "").strip(),
    )


def _b64url(data: bytes) -> str:
    return base64.urlsafe_b64encode(data).rstrip(b"=").decode("ascii")


def _parse_expiry(raw: object, now: float) -> float:
    if isinstance(raw, str) and raw.strip():
        text = raw.strip()
        if text.endswith("Z"):
            text = text[:-1] + "+00:00"
        try:
            parsed = datetime.fromisoformat(text)
            if parsed.tzinfo is None:
                parsed = parsed.replace(tzinfo=timezone.utc)
            return parsed.timestamp()
        except ValueError:
            pass
    return now + _DEFAULT_TOKEN_TTL_SECONDS


def _validate_repository(repository: str) -> tuple[str, str]:
    if not isinstance(repository, str) or not _REPO_RE.fullmatch(repository):
        raise GitHubAuthError("Invalid GitHub repository identifier")
    owner, name = repository.split("/", 1)
    if owner in (".", "..") or name in (".", ".."):
        raise GitHubAuthError("Invalid GitHub repository identifier")
    return owner, name


def _load_private_key(key_file: str):
    if hashes is None or serialization is None or padding is None or rsa is None:
        raise GitHubAuthError("cryptography library is required for GitHub App auth")
    path = Path(key_file)
    if not path.is_absolute():
        raise GitHubAuthError("GitHub App private key path must be absolute")
    try:
        st = path.lstat()
    except OSError as exc:
        raise GitHubAuthError(f"GitHub App private key file is unreadable ({type(exc).__name__})") from exc
    if not stat.S_ISREG(st.st_mode):
        raise GitHubAuthError("GitHub App private key must be a regular file")
    if st.st_mode & 0o077:
        raise GitHubAuthError("GitHub App private key permissions must not grant group or other access")
    if not 0 < st.st_size <= _MAX_KEY_BYTES:
        raise GitHubAuthError("GitHub App private key size is out of bounds")
    if not os.access(path, os.R_OK):
        raise GitHubAuthError("GitHub App private key file is not readable")

    cache_key = (str(path), st.st_ino, st.st_mtime_ns, st.st_size)
    with _LOCK:
        cached = _KEY_CACHE.get(cache_key)
    if cached is not None:
        return cached

    flags = os.O_RDONLY | getattr(os, "O_NOFOLLOW", 0)
    try:
        fd = os.open(path, flags)
        try:
            opened = os.fstat(fd)
            if not stat.S_ISREG(opened.st_mode) or opened.st_ino != st.st_ino or opened.st_mode & 0o077:
                raise GitHubAuthError("GitHub App private key changed or has unsafe permissions")
            if not 0 < opened.st_size <= _MAX_KEY_BYTES:
                raise GitHubAuthError("GitHub App private key size is out of bounds")
            with os.fdopen(fd, "rb") as handle:
                fd = -1
                pem = handle.read(_MAX_KEY_BYTES + 1)
        finally:
            if fd >= 0:
                os.close(fd)
    except GitHubAuthError:
        raise
    except OSError as exc:
        raise GitHubAuthError(f"GitHub App private key read failed ({type(exc).__name__})") from exc

    if not 0 < len(pem) <= _MAX_KEY_BYTES:
        raise GitHubAuthError("GitHub App private key size is out of bounds")
    try:
        key = serialization.load_pem_private_key(pem, password=None)
    except Exception as exc:
        raise GitHubAuthError("GitHub App private key is not valid PEM") from exc
    if not isinstance(key, rsa.RSAPrivateKey):
        raise GitHubAuthError("GitHub App private key must be an RSA key")

    with _LOCK:
        _KEY_CACHE.clear()
        _KEY_CACHE[cache_key] = key
    return key


def _resolve_app_config(*, load_key: bool = True) -> tuple[str, str, str, object | None]:
    app_id, key_file, installation_id = _app_env()
    if not app_id or not key_file:
        raise GitHubAuthError("GitHub App configuration is incomplete")
    if not _APP_ID_RE.fullmatch(app_id):
        raise GitHubAuthError("GitHub App ID format is invalid")
    if installation_id and not _INSTALLATION_ID_RE.fullmatch(installation_id):
        raise GitHubAuthError("GitHub App installation ID format is invalid")
    key = _load_private_key(key_file) if load_key else None
    return app_id, key_file, installation_id, key


def _build_jwt(app_id: str, private_key, *, now: int | None = None) -> str:
    issued_at = int(time.time()) if now is None else int(now)
    header = _b64url(json.dumps({"alg": "RS256", "typ": "JWT"}, separators=(",", ":")).encode("ascii"))
    payload = _b64url(json.dumps({
        "iat": issued_at - 60,
        "exp": issued_at + 540,
        "iss": app_id,
    }, separators=(",", ":")).encode("ascii"))
    signing_input = f"{header}.{payload}".encode("ascii")
    signature = private_key.sign(signing_input, padding.PKCS1v15(), hashes.SHA256())
    return f"{header}.{payload}.{_b64url(signature)}"


def _github_request(method: str, path: str, bearer: str, body: dict | None = None) -> tuple[int, dict]:
    headers = {
        "Authorization": "Bearer " + bearer,
        "Accept": "application/vnd.github+json",
        "User-Agent": _USER_AGENT,
        "X-GitHub-Api-Version": _API_VERSION,
    }
    encoded = None
    if body is not None:
        headers["Content-Type"] = "application/json"
        encoded = json.dumps(body, ensure_ascii=False).encode("utf-8")
    try:
        with closing(http.client.HTTPSConnection(_API_HOST, timeout=15)) as conn:
            conn.request(method, path, body=encoded, headers=headers)
            response = conn.getresponse()
            raw = response.read(_MAX_RESPONSE_BYTES + 1)
            status = response.status
    except (OSError, http.client.HTTPException) as exc:
        raise GitHubAuthError(f"GitHub App request failed ({type(exc).__name__})") from exc
    if len(raw) > _MAX_RESPONSE_BYTES:
        raise GitHubAuthError("GitHub App response exceeded size limit", status=status)
    if not raw:
        return status, {}
    try:
        data = json.loads(raw.decode("utf-8"))
    except (ValueError, UnicodeError):
        data = {}
    return status, data if isinstance(data, dict) else {}


def _discover_installation_id(app_id: str, key_file: str, repository: str, private_key) -> str:
    cache_key = (app_id, key_file, repository)
    with _LOCK:
        cached = _INSTALLATION_CACHE.get(cache_key)
    if cached:
        return cached
    jwt_token = _build_jwt(app_id, private_key)
    status, data = _github_request("GET", f"/repos/{repository}/installation", jwt_token)
    if status != 200:
        raise GitHubAuthError(f"GitHub App installation lookup returned HTTP {status}", status=status)
    raw_id = data.get("id")
    if isinstance(raw_id, bool) or not isinstance(raw_id, int) or raw_id <= 0:
        raise GitHubAuthError("GitHub App installation lookup returned invalid installation id")
    resolved = str(raw_id)
    with _LOCK:
        _INSTALLATION_CACHE[cache_key] = resolved
    return resolved


def _exchange_installation_token(
    app_id: str,
    key_file: str,
    configured_installation_id: str,
    repository: str,
    private_key,
) -> tuple[str, float, str]:
    _, repo_name = _validate_repository(repository)
    auto_discovered = not configured_installation_id
    installation_id = (
        configured_installation_id
        or _discover_installation_id(app_id, key_file, repository, private_key)
    )
    payload = {"repositories": [repo_name], "permissions": {"issues": "write"}}
    for attempt in range(2):
        jwt_token = _build_jwt(app_id, private_key)
        status, data = _github_request(
            "POST",
            f"/app/installations/{installation_id}/access_tokens",
            jwt_token,
            payload,
        )
        if status == 404 and auto_discovered and attempt == 0:
            with _LOCK:
                _INSTALLATION_CACHE.pop((app_id, key_file, repository), None)
            installation_id = _discover_installation_id(app_id, key_file, repository, private_key)
            continue
        if status != 201:
            raise GitHubAuthError(f"GitHub App token exchange returned HTTP {status}", status=status)
        token = data.get("token")
        if not isinstance(token, str) or not token.strip():
            raise GitHubAuthError("GitHub App token exchange returned empty token")
        expires_at = _parse_expiry(data.get("expires_at"), time.time())
        return token.strip(), expires_at, installation_id
    raise GitHubAuthError("GitHub App token exchange failed")


def mode() -> str:
    """Return active feedback GitHub authentication mode."""
    app_id, key_file, installation_id = _app_env()
    if app_id or key_file or installation_id:
        try:
            _resolve_app_config(load_key=True)
        except GitHubAuthError as exc:
            _warn_once("app-config", "反馈 GitHub App 配置无效：%s", exc)
            return "unconfigured"
        return "github-app"
    if os.environ.get(LEGACY_TOKEN_ENV, "").strip():
        return "legacy-token"
    return "unconfigured"


def configured() -> bool:
    """Return True when feedback GitHub publishing is properly configured."""
    return mode() != "unconfigured"


def get_token(repository: str, *, force_refresh: bool = False) -> tuple[str, bool]:
    """Return ``(token, is_app)`` for authenticating GitHub Issues requests."""
    app_id, key_file, installation_id = _app_env()
    if app_id or key_file or installation_id:
        resolved_app_id, resolved_key_file, resolved_install_id, private_key = _resolve_app_config(load_key=True)
        _validate_repository(repository)
        cache_key = (resolved_app_id, resolved_key_file, resolved_install_id, repository)
        now = time.time()
        if not force_refresh:
            with _LOCK:
                cached = _TOKEN_CACHE.get(cache_key)
            if cached and now < cached[1] - _TOKEN_SKEW_SECONDS:
                return cached[0], True
        token, expires_at, _ = _exchange_installation_token(
            resolved_app_id,
            resolved_key_file,
            resolved_install_id,
            repository,
            private_key,
        )
        with _LOCK:
            _TOKEN_CACHE[cache_key] = (token, expires_at)
        return token, True
    legacy = os.environ.get(LEGACY_TOKEN_ENV, "").strip()
    if legacy:
        return legacy, False
    raise GitHubAuthError("GitHub feedback credentials are not configured")


def invalidate_token() -> None:
    """Clear cached installation access tokens so the next call refreshes."""
    with _LOCK:
        _TOKEN_CACHE.clear()


def clear_caches() -> None:
    """Clear key, installation, token, and warning caches."""
    with _LOCK:
        _KEY_CACHE.clear()
        _INSTALLATION_CACHE.clear()
        _TOKEN_CACHE.clear()
        _LAST_WARNING.clear()


def _main(argv: list[str] | None = None) -> int:
    parser = argparse.ArgumentParser(description="Check CurrentMusic feedback GitHub authentication.")
    parser.add_argument("--verify", action="store_true",
                        help="Exchange a scoped installation access token in github-app mode without creating an issue.")
    parser.add_argument("--repo", default="bileizhen/CurrentMusicX",
                        help="Target repository in owner/name format (default: bileizhen/CurrentMusicX).")
    args = parser.parse_args(argv)

    active = mode()
    print(f"mode={active}")
    if active == "unconfigured":
        app_id, key_file, installation_id = _app_env()
        if app_id or key_file or installation_id:
            try:
                _resolve_app_config(load_key=True)
            except GitHubAuthError as exc:
                print(f"ERROR: {exc}", file=sys.stderr)
        else:
            print("ERROR: neither GitHub App variables nor legacy token are configured", file=sys.stderr)
        return 1

    if active == "legacy-token":
        print("OK (legacy token configured)")
        return 0

    try:
        resolved_app_id, resolved_key_file, resolved_install_id, private_key = _resolve_app_config(load_key=True)
        _validate_repository(args.repo)
        if not args.verify:
            print("OK (github-app config valid)")
            return 0
        _, expires_at, installation_id = _exchange_installation_token(
            resolved_app_id,
            resolved_key_file,
            resolved_install_id,
            args.repo,
            private_key,
        )
        expires_iso = datetime.fromtimestamp(expires_at, timezone.utc).isoformat().replace("+00:00", "Z")
        print(f"OK installation_id={installation_id} expires_at={expires_iso}")
        return 0
    except GitHubAuthError as exc:
        print(f"ERROR: {exc}", file=sys.stderr)
        return 1


if __name__ == "__main__":
    sys.exit(_main())
