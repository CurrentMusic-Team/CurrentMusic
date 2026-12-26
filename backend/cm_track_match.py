"""Shared cross-platform track metadata normalization, filtering, and ranking."""

import re
import unicodedata


ASCII_POLLUTION = re.compile(
    r'\b(?:live|cover|remix|dj|karaoke|ktv|instrumental|acoustic|sped\s*up|slowed|nightcore|8d|piano\s*version)\b',
    re.IGNORECASE,
)
CJK_POLLUTION = re.compile(r'(?:翻唱|伴奏|纯音乐|純音樂|吉他版|钢琴版|鋼琴版|现场版|現場版)')
BRACKET_SEGMENT = re.compile(r'\([^)]*\)|\[[^\]]*\]|【[^】]*】|（[^）]*）')
ARTIST_SPLIT = re.compile(r'[/、,，&]')


def normalize_title(text):
    value = unicodedata.normalize('NFKC', str(text or '')).lower()
    value = BRACKET_SEGMENT.sub(' ', value)
    parts = []
    for ch in value:
        parts.append(ch if ch.isalnum() else ' ')
    return ' '.join(''.join(parts).split())


def compact_text(text):
    value = unicodedata.normalize('NFKC', str(text or '')).lower()
    return ''.join(ch for ch in value if ch.isalnum())


def pollution_tags(text):
    value = unicodedata.normalize('NFKC', str(text or ''))
    tags = {re.sub(r'\s+', ' ', hit.lower()) for hit in ASCII_POLLUTION.findall(value)}
    tags.update(CJK_POLLUTION.findall(value))
    return tags


def text_overlap_score(left, right):
    a = compact_text(left)
    b = compact_text(right)
    if not a or not b:
        return 0.0
    if a == b:
        return 1.0
    if a in b or b in a:
        return 0.85
    chars_a, chars_b = set(a), set(b)
    return len(chars_a & chars_b) / max(len(chars_a), len(chars_b))


def primary_artist_name(artists):
    return ARTIST_SPLIT.split(str(artists or ''), 1)[0].strip()


def build_match_query(title, artist=''):
    clean_title = normalize_title(title) or str(title or '').strip()
    primary_artist = primary_artist_name(artist)
    return ' '.join(part for part in (clean_title, primary_artist) if part)[:120].strip()


def rank_matches(items, title, artist='', duration_ms=0, *, id_pattern, max_candidates=3):
    """Filter polluted/mismatched candidates and return the highest-scoring tracks."""
    if not isinstance(items, list) or not items or not str(title or '').strip():
        return []
    orig_tags = pollution_tags(title)
    orig_title = normalize_title(title) or str(title).strip()
    orig_artist = primary_artist_name(artist)
    expected_ms = duration_ms if type(duration_ms) is int and duration_ms > 0 else 0
    max_diff = max(5000, min(12000, expected_ms * 0.04)) if expected_ms > 0 else float('inf')

    scored = []
    for rank, cand in enumerate(items[:10]):
        if not isinstance(cand, dict):
            continue
        ident = str(cand.get('id') or '')
        if not id_pattern.fullmatch(ident):
            continue
        cand_name = str(cand.get('name') or '')
        cand_tags = pollution_tags(cand_name)
        if any(tag not in orig_tags for tag in cand_tags):
            continue
        cand_ms = cand.get('durationMs') if type(cand.get('durationMs')) is int and cand.get('durationMs') > 0 else 0
        diff = abs(cand_ms - expected_ms) if (expected_ms > 0 and cand_ms > 0) else 0
        if expected_ms > 0 and cand_ms > 0 and diff > max_diff:
            continue

        title_overlap = text_overlap_score(orig_title, normalize_title(cand_name) or cand_name)
        artist_overlap = text_overlap_score(orig_artist, cand.get('artists') or '') if orig_artist else 0.0
        strict_top = rank < 2 and expected_ms > 0 and cand_ms > 0 and diff <= 5000
        if title_overlap < 0.2 and not strict_top:
            continue

        score = title_overlap * 55.0 + artist_overlap * 25.0 + max(0, 3 - rank) * 4.0
        if expected_ms > 0 and cand_ms > 0:
            score += max(0.0, 1.0 - diff / max_diff) * 20.0
        scored.append((score, rank, cand))

    scored.sort(key=lambda item: (-item[0], item[1]))
    limit = max(1, int(max_candidates))
    return [cand for _score, _rank, cand in scored[:limit]]


def pick_match(items, title, artist='', duration_ms=0, *, id_pattern):
    matches = rank_matches(items, title, artist, duration_ms, id_pattern=id_pattern, max_candidates=1)
    return matches[0] if matches else None
