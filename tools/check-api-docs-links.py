#!/usr/bin/env python3
"""Check rendered documentation links and anchors, without making API requests."""
from __future__ import annotations

import argparse
from collections import Counter
from html.parser import HTMLParser
import json
from pathlib import Path
from urllib.parse import unquote, urljoin, urlsplit


class Page(HTMLParser):
    def __init__(self, text):
        super().__init__(convert_charrefs=True)
        self.ids = set()
        self.references = []
        self.feed(text)

    def handle_starttag(self, tag, attributes):
        attrs = dict(attributes)
        if attrs.get('id'):
            self.ids.add(attrs['id'])
        if tag == 'a' and attrs.get('name'):
            self.ids.add(attrs['name'])
        for attribute in ('href', 'src', 'poster'):
            if attrs.get(attribute):
                self.references.append((tag, attribute, attrs[attribute]))


def check(root, origin='https://music.20110208.xyz', base='/api-docs/'):
    root = Path(root).resolve()
    pages = {path: Page(path.read_text()) for path in root.rglob('*.html')}
    findings = set()
    counts = Counter(pages=len(pages))
    hostname = urlsplit(origin).hostname
    for path, page in pages.items():
        relative = path.relative_to(root).as_posix()
        page_url = origin + base + relative.removesuffix('index.html')
        for tag, attribute, target in page.references:
            counts['references'] += 1
            parsed = urlsplit(target)
            if parsed.scheme == 'pathname':
                findings.add((relative, target, 'unresolved pathname link'))
                continue
            if parsed.scheme not in ('', 'http', 'https'):
                continue
            resolved = urlsplit(urljoin(page_url, target))
            if resolved.hostname in ('localhost', '127.0.0.1', '::1'):
                findings.add((relative, target, 'upstream local demo must be code or a source link'))
                continue
            if resolved.hostname != hostname:
                counts['external'] += 1
                continue
            destination = unquote(resolved.path)
            if not destination.startswith(base):
                counts['site_links'] += 1
                continue
            # Resolve strictly inside this build; never follow paths out of it.
            file = (root / destination[len(base):]).resolve()
            if not file.is_relative_to(root):
                findings.add((relative, target, 'path escapes documentation build'))
                continue
            if file.is_dir():
                file /= 'index.html'
            if not file.is_file():
                findings.add((relative, target, 'missing document or asset'))
                continue
            if resolved.fragment and file in pages:
                anchor = unquote(resolved.fragment)
                if anchor not in pages[file].ids:
                    findings.add((relative, target, 'missing anchor'))
    if not pages or not (root / 'index.html').is_file():
        findings.add(('index.html', '', 'missing documentation build'))
    manifest = root / 'manifest.json'
    if manifest.is_file():
        items = json.loads(manifest.read_text())
        keys = [(item['method'], item['path'], item['group']) for item in items]
        if len(keys) != len(set(keys)):
            findings.add(('manifest.json', '', 'duplicate operations'))
        counts['operations'] = len(items)
    return sorted(findings), counts


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument('--root', type=Path, default=Path(__file__).resolve().parents[1] / 'api-docs/build')
    args = parser.parse_args()
    findings, counts = check(args.root)
    for page, target, reason in findings:
        print(f'{page}: {reason}: {target}')
    print(f'Documentation links: {counts["pages"]} pages, '
          f'{counts["references"]} references, {len(findings)} finding(s)')
    return bool(findings)


if __name__ == '__main__':
    raise SystemExit(main())
