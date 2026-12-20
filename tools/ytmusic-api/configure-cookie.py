#!/usr/bin/env python3
"""Install a protected YouTube-only Netscape cookie jar without displaying its contents."""
import argparse
from http.cookiejar import MozillaCookieJar
import os
from pathlib import Path
import subprocess
import tempfile

from cookie_store import load_cookie_jar


def install_cookie(source, target):
    with source.open('rb') as file:
        if os.fstat(file.fileno()).st_mode & 0o077:
            raise ValueError('Set source permissions to 600 before importing.')
        if len(file.read(1024 * 1024 + 1)) > 1024 * 1024:
            raise ValueError('Cookie file is too large.')
    jar = load_cookie_jar(source)
    selected = MozillaCookieJar()
    for cookie in jar:
        if cookie.domain.lstrip('.') in ('youtube.com', 'music.youtube.com') and not cookie.is_expired():
            selected.set_cookie(cookie)
    if not any(cookie.name == '__Secure-3PAPISID' and cookie.value for cookie in selected):
        raise ValueError('No unexpired YouTube login cookie found.')
    target.parent.mkdir(parents=True, exist_ok=True, mode=0o700)
    descriptor, name = tempfile.mkstemp(prefix='.youtube-', dir=target.parent)
    os.close(descriptor)
    temporary = Path(name)
    try:
        selected.save(str(temporary), ignore_discard=True)
        temporary.chmod(0o600)
        os.replace(temporary, target)
    finally:
        temporary.unlink(missing_ok=True)


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument('source', type=Path)
    parser.add_argument('--target', type=Path, default=Path('/etc/currentmusic/ytmusic/youtube-cookies'))
    parser.add_argument('--restart', action='store_true', help='restart ytmusic-api.service after installation')
    args = parser.parse_args()
    try:
        install_cookie(args.source, args.target)
    except Exception:
        # Cookie parsers may embed malformed credential lines in their exceptions.
        raise SystemExit('Import failed: check Netscape format, YouTube login, expiry and file permissions (600).') from None
    if args.restart:
        subprocess.run(['systemctl', 'restart', 'ytmusic-api.service'], check=True)
    print('YouTube login cookies installed. Verify /v1/session with the API token.')


if __name__ == '__main__':
    main()
