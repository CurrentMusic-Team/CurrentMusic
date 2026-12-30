"""Server-side Cookie-injected QQ Music playback and scoped media proxy."""

from dataclasses import dataclass
import ipaddress
import json
import os
import re
import secrets
import subprocess
import threading
import time
from urllib.error import HTTPError
from urllib.parse import urlencode, urlsplit, urlunsplit
from urllib.request import HTTPRedirectHandler, ProxyHandler, Request, build_opener

import cm_qq
import cm_qq_catalog
import cm_track_match
import cm_usage


class Error(Exception):
    def __init__(self, status, code, message):
        super().__init__(message)
        self.status, self.code = status, code


class _NoRedirect(HTTPRedirectHandler):
    def redirect_request(self, req, fp, code, msg, headers, newurl):
        return None


_opener = build_opener(ProxyHandler({}), _NoRedirect())
_range = re.compile(r"bytes=(?:[0-9]{1,12}-[0-9]{0,12}|-[0-9]{1,12})")
_content_range = re.compile(r"bytes (?:[0-9]{1,12}-[0-9]{1,12}/[0-9]{1,12}|\*/[0-9]{1,12})")

QUALITIES = (
    "dolby",
    "360ra",
    "dtsx",
    "master",
    "atmos",
    "atmos2",
    "hires",
    "lossless",
    "ogg320",
    "exhigh",
    "ogg192",
    "nac",
    "standard",
    "m4a",
)
_BASE_LADDER = (
    "master",
    "atmos",
    "atmos2",
    "hires",
    "lossless",
    "ogg320",
    "exhigh",
    "ogg192",
    "standard",
    "m4a",
)
UPSTREAM_TYPES = {
    "dolby": "dolby",
    "360ra": "360ra",
    "dtsx": "dtsx",
    "master": "master",
    "atmos": "atmos",
    "atmos2": "atmos2",
    "hires": "hires",
    "lossless": "flac",
    "ogg320": "ogg320",
    "exhigh": "320",
    "ogg192": "ogg192",
    "nac": "nac",
    "standard": "128",
    "m4a": "m4a",
}
_NETEASE_LEVEL_MAP = {
    "dolby": "dolby",
    "360ra": "360ra",
    "qq_360ra": "360ra",
    "dtsx": "dtsx",
    "qq_dts_x": "dtsx",
    "jymaster": "master",
    "qq_master": "master",
    "sky": "atmos",
    "vivid": "atmos",
    "qq_surround": "atmos",
    "jyeffect": "atmos2",
    "qq_studio": "atmos2",
    "hires": "hires",
    "lossless": "lossless",
    "exhigh": "exhigh",
    "higher": "ogg192",
    "nac": "nac",
    "qq_nac": "nac",
    "standard": "standard",
}
_formats = {
    "eac3": ("mp4", "audio/mp4"),
    "ec-3": ("mp4", "audio/mp4"),
    "ac3": ("mp4", "audio/mp4"),
    "ac-3": ("mp4", "audio/mp4"),
    "ac4": ("mp4", "audio/mp4"),
    "ac-4": ("mp4", "audio/mp4"),
    "mpegh_3d_audio": ("mp4", "audio/mp4"),
    "mhm1": ("mp4", "audio/mp4"),
    "mha1": ("mp4", "audio/mp4"),
    "dtsx": ("mp4", "audio/mp4"),
    "dts": ("mp4", "audio/mp4"),
    "dtse": ("mp4", "audio/mp4"),
    "dtsh": ("mp4", "audio/mp4"),
    "dtsl": ("mp4", "audio/mp4"),
    "flac": ("flac", "audio/flac"),
    "mp3": ("mp3", "audio/mpeg"),
    "aac": ("m4a", "audio/mp4"),
    "vorbis": ("ogg", "audio/ogg"),
    "opus": ("ogg", "audio/ogg"),
    "nac": ("nac", "application/octet-stream"),
}
_DOLBY_CODECS = frozenset({"eac3", "ec-3", "ac3", "ac-3", "ac4", "ac-4"})
_RA360_CODECS = frozenset({"mpegh_3d_audio", "mhm1", "mha1"})
_DTS_CODECS = frozenset({"dtsx", "dts", "dtse", "dtsh", "dtsl"})
_MP4_SPATIAL_TIERS = frozenset({"dolby", "360ra", "dtsx"})
_SPATIAL_CODECS = _DOLBY_CODECS | _RA360_CODECS | _DTS_CODECS
_FLAC_TIERS = frozenset({"master", "atmos2", "hires", "lossless"})
_ATMOS_MAGIC = frozenset({"flac", "ogg"})
_ATMOS_CODECS = frozenset({"flac", "vorbis", "opus"})
_OGG_TIERS = frozenset({"ogg320", "ogg192"})
_ticket_ttl = 480
_max_size = 512 * 1024 * 1024
_probe_budget = 512 * 1024
_probe_slots = threading.BoundedSemaphore(3)
_ticket_lock = threading.Lock()
_tickets = {}
_direct_rate_lock = threading.Lock()
_direct_rate_buckets = {}
_default_direct_hosts = (
    "aqqmusic.tc.qq.com",
    "ws.stream.qqmusic.qq.com",
    "isure.stream.qqmusic.qq.com",
)
_direct_host_re = re.compile(r"^[a-z0-9](?:[a-z0-9-]{0,61}[a-z0-9])?(?:\.[a-z0-9](?:[a-z0-9-]{0,61}[a-z0-9])?)+$")
_direct_window_sec = 60.0


@dataclass
class _Ticket:
    url: str
    uid: int
    mime: str
    expires: float
    size: int = 0
    budget: int = _probe_budget
    video: bool = False


def base():
    value = os.environ.get("CM_QQ_PLAYBACK_BASE", "").strip().rstrip("/")
    if not value:
        return ""
    try:
        parsed = urlsplit(value)
        if (
            parsed.scheme == "http"
            and parsed.hostname
            and ipaddress.ip_address(parsed.hostname).is_loopback
            and parsed.port
            and not (parsed.path or parsed.query or parsed.fragment or parsed.username or parsed.password)
        ):
            return value
    except ValueError:
        pass
    return ""


def playback_enabled():
    return bool(base() and os.environ.get("CM_QQ_PLAYBACK") == "1")


def direct_enabled():
    return bool(playback_enabled() and os.environ.get("CM_QQ_PLAYBACK_DIRECT") == "1")


def _direct_cdn_hosts():
    raw = os.environ.get("CM_QQ_PLAYBACK_DIRECT_HOSTS", "").strip()
    if raw:
        items = []
        for part in raw.split(","):
            host = part.strip().lower().rstrip(".")
            if not host or not _direct_host_re.fullmatch(host):
                continue
            try:
                ipaddress.ip_address(host)
                continue
            except ValueError:
                pass
            if host not in items:
                items.append(host)
        if items:
            return tuple(items)
    return _default_direct_hosts


def _direct_allowed_tiers():
    raw = os.environ.get("CM_QQ_PLAYBACK_DIRECT_TIERS", "").strip()
    if raw:
        items = {part.strip().lower() for part in raw.split(",") if part.strip()}
        valid = frozenset(t for t in QUALITIES if t in items)
        return valid
    return frozenset(QUALITIES)


def _direct_rpm_limit():
    raw = os.environ.get("CM_QQ_PLAYBACK_DIRECT_RPM", "").strip()
    if not raw:
        return 40
    try:
        return int(raw)
    except ValueError:
        return 40


def _direct_rate_limited(uid):
    if not uid or uid <= 0:
        return False
    limit = _direct_rpm_limit()
    if limit <= 0:
        return False
    now = time.monotonic()
    cutoff = now - _direct_window_sec
    with _direct_rate_lock:
        if len(_direct_rate_buckets) > 256:
            stale = [k for k, v in _direct_rate_buckets.items() if not v or v[-1] <= cutoff]
            for k in stale:
                _direct_rate_buckets.pop(k, None)
        bucket = _direct_rate_buckets.get(uid)
        if not bucket:
            return False
        bucket = [ts for ts in bucket if ts > cutoff]
        if bucket:
            _direct_rate_buckets[uid] = bucket
        else:
            _direct_rate_buckets.pop(uid, None)
        return len(bucket) >= limit


def _record_direct_grant(uid):
    if not uid or uid <= 0:
        return
    if _direct_rpm_limit() <= 0:
        return
    now = time.monotonic()
    cutoff = now - _direct_window_sec
    with _direct_rate_lock:
        bucket = [ts for ts in _direct_rate_buckets.get(uid, ()) if ts > cutoff]
        bucket.append(now)
        _direct_rate_buckets[uid] = bucket


def authorized_user(user, capability="access.playback"):
    if not user or user.get("disabled"):
        return False
    try:
        import cm_permissions
    except ModuleNotFoundError as exc:
        if exc.name != "cm_permissions":
            raise
        return True
    return not capability or cm_permissions.allowed(user, capability)


def capabilities():
    enabled = playback_enabled()
    return {
        "catalog": bool(cm_qq.BASE),
        "playback": enabled,
        "direct": direct_enabled(),
        "serverCookie": enabled,
        "qualities": ["auto", *QUALITIES],
    }


def map_netease_level(level):
    return _NETEASE_LEVEL_MAP.get(str(level or "").strip().lower(), "auto")


def _allowed_cdn_suffixes():
    raw = os.environ.get("CM_QQ_PLAYBACK_CDN_HOSTS", "").strip()
    if raw:
        items = [part.strip().lower() for part in raw.split(",") if part.strip()]
        if items:
            return tuple(items)
    return (".tc.qq.com", ".qqmusic.qq.com")


def _cdn_url(value):
    if not isinstance(value, str) or not value or any(ord(c) < 32 for c in value):
        return False
    try:
        parsed = urlsplit(value)
        host = (parsed.hostname or "").lower()
        if (
            parsed.scheme not in ("http", "https")
            or not host
            or parsed.username is not None
            or parsed.password is not None
        ):
            return False
        # Reject raw IP literals to ensure only trusted QQ CDN domains are proxied.
        try:
            ipaddress.ip_address(host)
            return False
        except ValueError:
            pass
        if not any(host.endswith(suffix) or host == suffix.lstrip(".") for suffix in _allowed_cdn_suffixes()):
            return False
        # Reject QQ preview clips (RS02...mp3).
        filename = parsed.path.rsplit("/", 1)[-1]
        if filename.startswith("RS02"):
            return False
        return True
    except ValueError:
        return False


def _media_size(content_range):
    if _content_range.fullmatch(content_range):
        return int(content_range.rsplit("/", 1)[1])
    return 0


def _https_origin(origin):
    url = urlsplit(origin)
    if (
        url.scheme != "https"
        or not url.hostname
        or (url.username or url.password or url.path or url.query or url.fragment)
    ):
        raise Error(503, "qq_https_required", "QQ 音乐播放需要 HTTPS 服务地址")


def _prune_tickets(now):
    expired = [key for key, item in _tickets.items() if item.expires <= now]
    for key in expired:
        _tickets.pop(key, None)


def _allowed_mv_cdn_suffixes():
    raw = os.environ.get("CM_QQ_PLAYBACK_MV_CDN_HOSTS", "").strip()
    if raw:
        items = [part.strip().lower() for part in raw.split(",") if part.strip()]
        if items:
            return tuple(items)
    return (".tc.qq.com", ".qqmusic.qq.com", ".video.qq.com", ".v.qq.com")


def _mv_cdn_url(value):
    if not isinstance(value, str) or not value or any(ord(c) < 32 for c in value):
        return False
    try:
        parsed = urlsplit(value)
        host = (parsed.hostname or "").lower()
        if (
            parsed.scheme not in ("http", "https")
            or not host
            or parsed.username is not None
            or parsed.password is not None
        ):
            return False
        try:
            ipaddress.ip_address(host)
            return False
        except ValueError:
            pass
        return any(host.endswith(suffix) or host == suffix.lstrip(".") for suffix in _allowed_mv_cdn_suffixes())
    except ValueError:
        return False


def _issue(url, uid, mime="", ttl=_ticket_ttl, size=0, *, video=False):
    now = time.monotonic()
    token = secrets.token_urlsafe(24)
    with _ticket_lock:
        _prune_tickets(now)
        _tickets[token] = _Ticket(url=url, uid=uid, mime=mime, expires=now + ttl, size=size, video=video)
    return token


def _magic_format(chunk):
    if len(chunk) >= 4 and chunk[:4] == b"fLaC":
        return "flac", "audio/flac"
    if len(chunk) >= 4 and chunk[:4] == b"OggS":
        return "ogg", "audio/ogg"
    if len(chunk) >= 4 and chunk[:4] == b"NAC_":
        return "nac", "application/octet-stream"
    if len(chunk) >= 8 and chunk[4:8] == b"ftyp":
        return "m4a", "audio/mp4"
    if len(chunk) >= 3 and chunk[:3] == b"ID3":
        return "mp3", "audio/mpeg"
    if len(chunk) >= 2 and chunk[0] == 0xFF and (chunk[1] & 0xE0) == 0xE0:
        return "mp3", "audio/mpeg"
    return "", ""


def _range_peek(url, timeout=6):
    req = Request(url, headers={"Range": "bytes=0-15", "User-Agent": "Mozilla/5.0"})
    try:
        try:
            response = _opener.open(req, timeout=timeout)
        except HTTPError as exc:
            response = exc
        with response:
            if response.status != 206:
                return "", "", 0
            total = _media_size(response.headers.get("Content-Range", ""))
            if not 16 <= total <= _max_size:
                return "", "", 0
            chunk = response.read(16)
            file_type, mime = _magic_format(chunk)
            return file_type, mime, total
    except (OSError, ValueError):
        return "", "", 0


def _resolve_direct_https(candidate, expected_format):
    if not _cdn_url(candidate):
        return "", ""
    try:
        parsed = urlsplit(candidate)
    except ValueError:
        return "", ""
    orig_host = (parsed.hostname or "").lower()
    if not orig_host or not parsed.path:
        return "", ""
    allowed_hosts = _direct_cdn_hosts()
    if not allowed_hosts:
        return "", ""
    if orig_host in allowed_hosts:
        ordered = [orig_host, *[h for h in allowed_hosts if h != orig_host][:2]]
    else:
        ordered = list(allowed_hosts[:3])
    expected_types = ("m4a", "mp4") if expected_format == "mp4" else (expected_format,)
    for host in ordered:
        https_url = urlunsplit(("https", host, parsed.path, parsed.query, ""))
        if not _cdn_url(https_url):
            continue
        if https_url == candidate:
            return https_url, host
        peek_type, _peek_mime, _peek_size = _range_peek(https_url, timeout=4)
        if peek_type and peek_type in expected_types:
            return https_url, host
    return "", ""


def _probe(url):
    if not _probe_slots.acquire(blocking=False):
        return None
    token = None
    try:
        token = _issue(url, 0, ttl=12)
        port = int(os.environ.get("CM_PORT", "3010"))
        command = [
            os.environ.get("CM_FFPROBE", "ffprobe"),
            "-v",
            "error",
            "-probesize",
            "131072",
            "-analyzeduration",
            "2000000",
            "-select_streams",
            "a:0",
            "-show_entries",
            "stream=codec_name,codec_tag_string:format=duration,bit_rate,size",
            "-of",
            "json",
            f"http://127.0.0.1:{port}/qqmusic/media/{token}",
        ]
        proc = subprocess.run(command, capture_output=True, check=True, timeout=8)
        result = json.loads(proc.stdout)
        stream_info = result["streams"][0]
        codec = str(stream_info.get("codec_name") or stream_info.get("codec_tag_string") or "").lower()
        fmt = result["format"]
        duration = round(float(fmt["duration"]) * 1000) if fmt.get("duration") else 0
        bitrate = int(fmt.get("bit_rate") or 0)
        size = int(fmt.get("size") or 0)
        if not bitrate and duration and size:
            bitrate = round(size * 8000 / duration)
        return codec, duration, bitrate, size
    except FileNotFoundError:
        # ffprobe unavailable: signal fallback to magic-byte peek.
        return None
    except (OSError, ValueError, KeyError, IndexError, subprocess.SubprocessError):
        return "", 0, 0, 0
    finally:
        if token:
            with _ticket_lock:
                _tickets.pop(token, None)
        _probe_slots.release()


def _verify_stream(url, expected_duration_ms=0, level=""):
    peek_type, peek_mime, peek_size = _range_peek(url)
    if not peek_type:
        return None
    if level == "nac":
        if peek_type != "nac":
            return None
        return {
            "format": "nac",
            "mime": "application/octet-stream",
            "size": peek_size,
            "durationMs": expected_duration_ms or 0,
            "bitrate": 0,
        }
    if level in _FLAC_TIERS and peek_type != "flac":
        return None
    if level == "atmos" and peek_type not in _ATMOS_MAGIC:
        return None
    if level in _OGG_TIERS and peek_type != "ogg":
        return None
    if level == "exhigh" and peek_type != "mp3":
        return None
    if level in _MP4_SPATIAL_TIERS and peek_type != "m4a":
        return None
    if level == "m4a" and peek_type != "m4a":
        return None

    probed = _probe(url)
    if probed is None:
        return {
            "format": "mp4" if level in _MP4_SPATIAL_TIERS else peek_type,
            "mime": peek_mime,
            "size": peek_size,
            "durationMs": 0,
            "bitrate": 0,
        }
    codec, duration, bitrate, size = probed
    if not codec:
        # Could not parse via loopback ffprobe (e.g. unit test / non-standard container):
        # rely on verified Range magic bytes.
        return {
            "format": "mp4" if level in _MP4_SPATIAL_TIERS else peek_type,
            "mime": peek_mime,
            "size": peek_size,
            "durationMs": 0,
            "bitrate": 0,
        }
    if codec not in _formats:
        return None
    if level == "dolby" and codec not in _DOLBY_CODECS:
        return None
    if level == "360ra" and codec not in _RA360_CODECS:
        return None
    if level == "dtsx" and codec not in _DTS_CODECS:
        return None
    if level == "m4a" and codec in _SPATIAL_CODECS:
        return None
    if level in _FLAC_TIERS and codec != "flac":
        return None
    if level == "atmos" and codec not in _ATMOS_CODECS:
        return None
    if level in _OGG_TIERS and codec not in ("vorbis", "opus"):
        return None
    if level == "exhigh" and bitrate and bitrate < 160000:
        return None
    if expected_duration_ms > 0 and duration > 0:
        tolerance = max(2000, min(10000, expected_duration_ms * 0.03))
        if abs(duration - expected_duration_ms) > tolerance:
            return None
    file_type, mime = _formats[codec]
    return {
        "format": file_type,
        "mime": mime,
        "size": size or peek_size,
        "durationMs": duration,
        "bitrate": bitrate,
    }


def _fetch_upstream_url(songmid, upstream_type):
    endpoint = base()
    if not endpoint:
        raise Error(503, "qq_unavailable", "QQ 音乐服务端取流未启用")
    target = f"{endpoint}/song/url?{urlencode({'id': songmid, 'type': upstream_type})}"
    req = Request(target, headers={"Accept": "application/json"})
    try:
        try:
            response = _opener.open(req, timeout=12)
        except HTTPError as exc:
            response = exc
        with response:
            status = response.status
            data = json.loads(response.read(256 * 1024))
    except (OSError, ValueError):
        raise Error(502, "qq_upstream_error", "QQ 音乐取流上游暂不可用") from None
    if not isinstance(data, dict):
        raise Error(502, "qq_upstream_error", "QQ 音乐取流响应异常")
    if status in (401, 403) or data.get("result") == 301:
        raise Error(503, "qq_session_unavailable", "QQ 音乐服务端会话暂不可用")
    if status != 200 or data.get("result") != 100:
        return ""
    url = data.get("data")
    return url if isinstance(url, str) else ""


def _build_ladder(quality, *, supports_dolby=False, supports_360ra=False, supports_dtsx=False, strict=False):
    if quality == "auto":
        spatial = []
        if supports_dolby:
            spatial.append("dolby")
        if supports_360ra:
            spatial.append("360ra")
        if supports_dtsx:
            spatial.append("dtsx")
        return (*spatial, *_BASE_LADDER)
    if strict:
        return (quality,)
    if quality == "nac":
        return ("nac", "standard", "m4a")
    if quality in _MP4_SPATIAL_TIERS:
        ordered = [quality]
        spatial_order = ("dolby", "360ra", "dtsx")
        start = spatial_order.index(quality) + 1
        flags = {"dolby": supports_dolby, "360ra": supports_360ra, "dtsx": supports_dtsx}
        for sp in spatial_order[start:]:
            if flags[sp]:
                ordered.append(sp)
        return (*ordered, *_BASE_LADDER)
    if quality in _BASE_LADDER:
        return _BASE_LADDER[_BASE_LADDER.index(quality):]
    return (quality,)


def resolve(
    songmid,
    quality,
    uid,
    origin,
    *,
    expected_duration_ms=0,
    supports_dolby=False,
    supports_360ra=False,
    supports_dtsx=False,
    strict=False,
    allow_direct=False,
    force_proxy=False,
):
    if not isinstance(songmid, str) or not cm_qq_catalog.ID.fullmatch(songmid):
        raise Error(400, "invalid_input", "QQ 歌曲 ID 格式错误")
    if quality not in ("auto", *QUALITIES):
        raise Error(400, "invalid_input", "不支持的 QQ 音乐音质")
    _https_origin(origin)
    if not playback_enabled():
        raise Error(503, "qq_unavailable", "QQ 音乐服务端取流未启用")

    ladder = _build_ladder(
        quality,
        supports_dolby=supports_dolby,
        supports_360ra=supports_360ra,
        supports_dtsx=supports_dtsx,
        strict=strict,
    )

    for tier in ladder:
        candidate = _fetch_upstream_url(songmid, UPSTREAM_TYPES[tier])
        if not candidate or not _cdn_url(candidate):
            continue
        verified = _verify_stream(candidate, expected_duration_ms=expected_duration_ms, level=tier)
        if not verified:
            continue
        ticket = _issue(candidate, uid, verified["mime"], size=verified["size"])
        proxy_url = f"{origin}/cm/qqmusic/media/{ticket}"
        can_direct = bool(
            allow_direct
            and not force_proxy
            and direct_enabled()
            and tier in _direct_allowed_tiers()
            and not _direct_rate_limited(uid)
        )
        if can_direct:
            direct_url, direct_host = _resolve_direct_https(candidate, verified["format"])
            if direct_url:
                _record_direct_grant(uid)
                return {
                    "url": direct_url,
                    "proxyUrl": proxy_url,
                    "delivery": "direct",
                    "host": direct_host,
                    "id": songmid,
                    "quality": tier,
                    "format": verified["format"],
                    "bitrate": verified["bitrate"],
                    "size": verified["size"],
                    "durationMs": verified["durationMs"],
                    "expiresIn": _ticket_ttl,
                }
        return {
            "url": proxy_url,
            "delivery": "proxy",
            "host": "",
            "id": songmid,
            "quality": tier,
            "format": verified["format"],
            "bitrate": verified["bitrate"],
            "size": verified["size"],
            "durationMs": verified["durationMs"],
            "expiresIn": _ticket_ttl,
        }
    raise Error(403, "playback_unavailable", "QQ 音乐未返回可验证的完整音频")


def resolve_match(
    title,
    artist="",
    duration_ms=0,
    quality="auto",
    *,
    uid=0,
    origin="",
    max_attempts=2,
    supports_dolby=False,
    supports_360ra=False,
    supports_dtsx=False,
    strict=False,
    allow_direct=False,
    force_proxy=False,
):
    if not isinstance(title, str) or not 1 <= len(title.strip()) <= 200 or any(ord(c) < 32 for c in title):
        raise Error(400, "invalid_input", "需要有效的歌曲标题")
    if artist is not None and (not isinstance(artist, str) or len(artist) > 200 or any(ord(c) < 32 for c in artist)):
        raise Error(400, "invalid_input", "歌手参数格式错误")
    if type(duration_ms) is not int or duration_ms < 0 or duration_ms > 24 * 60 * 60 * 1000:
        raise Error(400, "invalid_input", "durationMs 超出允许范围")
    if quality not in ("auto", *QUALITIES):
        raise Error(400, "invalid_input", "不支持的 QQ 音乐音质")
    _https_origin(origin)
    if not cm_qq.BASE:
        raise Error(503, "qq_catalog_unavailable", "QQ 音乐曲库搜索暂未启用")

    query = cm_track_match.build_match_query(title, artist or "")
    if not query:
        raise Error(400, "invalid_input", "需要有效的歌曲标题")
    try:
        found = cm_qq_catalog.read(
            "/search",
            {"keywords": query, "type": "song", "limit": 10},
            None,
            cm_qq.call,
            cm_qq.Error,
        )
    except cm_qq.Error:
        raise Error(502, "qq_upstream_error", "QQ 音乐搜索上游暂不可用") from None

    items = [
        {
            "id": str(song.get("id") or ""),
            "name": str(song.get("name") or ""),
            "artists": str(song.get("artists") or ""),
            "durationMs": int(song.get("duration") or 0),
        }
        for song in (found.get("songs") or [])
        if isinstance(song, dict)
    ]
    candidates = cm_track_match.rank_matches(
        items,
        title,
        artist or "",
        duration_ms,
        id_pattern=cm_qq_catalog.ID,
        max_candidates=max(1, int(max_attempts)),
    )
    if not candidates:
        raise Error(502, "playback_match_failed", "QQ 音乐未匹配到可播放曲目")

    for cand in candidates:
        try:
            resolved = resolve(
                cand["id"],
                quality,
                uid,
                origin,
                expected_duration_ms=duration_ms or cand["durationMs"],
                supports_dolby=supports_dolby,
                supports_360ra=supports_360ra,
                supports_dtsx=supports_dtsx,
                strict=strict,
                allow_direct=allow_direct,
                force_proxy=force_proxy,
            )
        except Error as exc:
            if exc.code in ("playback_unavailable", "not_found"):
                continue
            raise
        return {
            **resolved,
            "provider": "qqmusic",
            "id": cand["id"],
            "durationMs": resolved.get("durationMs") or cand["durationMs"],
            "sourceTitle": cand["name"],
            "expectedDurationMs": duration_ms,
        }
    raise Error(502, "playback_match_failed", "QQ 音乐未匹配到可播放曲目")


def _send_common_headers(handler, mime, length, *, content_range=""):
    handler.send_header("Content-Type", mime or "application/octet-stream")
    handler.send_header("Content-Length", str(length))
    handler.send_header("Accept-Ranges", "bytes")
    if content_range and _content_range.fullmatch(content_range):
        handler.send_header("Content-Range", content_range)
    handler.send_header("Access-Control-Allow-Origin", "*")
    handler.send_header("Access-Control-Expose-Headers", "Accept-Ranges, Content-Length, Content-Range")
    handler.send_header("Referrer-Policy", "no-referrer")
    handler.send_header("Cache-Control", "no-store")


def _head_via_range(url, mime):
    req = Request(url, headers={"Range": "bytes=0-0", "User-Agent": "Mozilla/5.0"})
    try:
        try:
            response = _opener.open(req, timeout=10)
        except HTTPError as exc:
            response = exc
        with response:
            if response.status != 206:
                return 0
            total = _media_size(response.headers.get("Content-Range", ""))
            return total if 0 < total <= _max_size else 0
    except (OSError, ValueError):
        return 0


def stream(handler, token, authorized):
    with _ticket_lock:
        ticket = _tickets.get(token)
    if not ticket or ticket.expires <= time.monotonic():
        raise Error(410, "qq_media_expired", "播放地址已过期，请重新取址")
    if ticket.uid:
        if not playback_enabled() or not authorized(ticket.uid):
            raise Error(403, "account_access_restricted", "当前账号没有播放权限")
    elif (
        handler.client_address[0] != "127.0.0.1"
        or handler.headers.get("Host") != f"127.0.0.1:{os.environ.get('CM_PORT', '3010')}"
    ):
        raise Error(404, "not_found", "播放地址不可用")
    if not (_mv_cdn_url(ticket.url) if ticket.video else _cdn_url(ticket.url)):
        raise Error(502, "qq_upstream_error", "QQ 音乐媒体地址不可用")

    byte_range = handler.headers.get("Range", "")
    if byte_range and not _range.fullmatch(byte_range):
        raise Error(416, "invalid_range", "仅支持单段字节范围")

    head = getattr(handler, "head_only", False)
    headers = {"User-Agent": "Mozilla/5.0"}
    if byte_range:
        headers["Range"] = byte_range
    req = Request(ticket.url, headers=headers, method="HEAD" if head else "GET")
    try:
        try:
            response = _opener.open(req, timeout=10)
        except HTTPError as exc:
            response = exc
        with response:
            status = response.status
            # Some QQ CDN high-tier nodes reject HEAD with 401/403 while allowing GET Range.
            if head and status in (401, 403):
                total = _head_via_range(ticket.url, ticket.mime)
                if not total:
                    raise Error(502, "qq_upstream_error", "QQ 音乐媒体暂不可用")
                handler.send_response(200)
                _send_common_headers(handler, ticket.mime, total)
                handler.end_headers()
                return
            length = response.headers.get("Content-Length", "")
            content_range = response.headers.get("Content-Range", "")
            if (
                status not in (200, 206, 416)
                or not re.fullmatch(r"[0-9]{1,12}", length)
                or int(length) > _max_size
                or (status in (206, 416) and not 0 < _media_size(content_range) <= _max_size)
            ):
                raise Error(502, "qq_upstream_error", "QQ 音乐媒体暂不可用")
            handler.send_response(status)
            _send_common_headers(
                handler,
                ticket.mime,
                length if status != 416 else "0",
                content_range=content_range,
            )
            handler.end_headers()
            if head or status == 416:
                return
            try:
                remaining = int(length)
                while remaining:
                    size = min(65536, remaining)
                    if not ticket.uid:
                        with _ticket_lock:
                            size = min(size, ticket.budget)
                            ticket.budget -= size
                    chunk = response.read(size) if size else b""
                    if not chunk:
                        break
                    cm_usage.write_audio(handler, chunk, platform="qqmusic")
                    remaining -= len(chunk)
            except OSError:
                handler.close_connection = True
    except OSError:
        raise Error(502, "qq_upstream_error", "QQ 音乐音频暂不可用") from None


def qualities(songmid):
    if not isinstance(songmid, str) or not cm_qq_catalog.ID.fullmatch(songmid):
        raise Error(400, "invalid_input", "QQ 歌曲 ID 格式错误")
    if not playback_enabled():
        raise Error(503, "qq_unavailable", "QQ 音乐服务端取流未启用")
    if cm_qq.BASE:
        try:
            insights = cm_qq_catalog.track_insights(songmid, cm_qq.call, cm_qq.Error)
            found = [item["level"] for item in (insights.get("qualities") or []) if item.get("level") in QUALITIES]
            if found:
                return {"levels": found}
        except cm_qq.Error:
            pass
    return {"levels": list(QUALITIES)}


def _fetch_mv_url_from_playback(vid):
    endpoint = base()
    if not endpoint:
        return ""
    target = f"{endpoint}/mv/url?{urlencode({'id': vid})}"
    req = Request(target, headers={"Accept": "application/json"})
    try:
        try:
            response = _opener.open(req, timeout=12)
        except HTTPError as exc:
            response = exc
        with response:
            if response.status != 200:
                return ""
            data = json.loads(response.read(256 * 1024))
    except (OSError, ValueError):
        return ""
    if not isinstance(data, dict) or data.get("result") != 100:
        return ""
    urls = (data.get("data") or {}).get(vid) if isinstance(data.get("data"), dict) else None
    if not isinstance(urls, list):
        return ""
    for candidate in reversed(urls):
        if _mv_cdn_url(candidate):
            return candidate
    return ""


def _fetch_mv_url_from_catalog(vid):
    if not cm_qq.BASE:
        return ""
    try:
        status, data, _ = cm_qq.call("GET", "/mv/url", {"vid": vid})
    except cm_qq.Error:
        return ""
    if status != 200 or not isinstance(data, dict):
        return ""
    files = data.get("files") if isinstance(data.get("files"), list) else []
    ranked = sorted(
        (f for f in files if isinstance(f, dict)),
        key=lambda f: f.get("quality") if type(f.get("quality")) is int else 0,
        reverse=True,
    )
    for item in ranked:
        urls = item.get("urls") if isinstance(item.get("urls"), list) else []
        for candidate in urls:
            if _mv_cdn_url(candidate):
                return candidate
    return ""


def resolve_video(vid, uid, origin):
    if not isinstance(vid, str) or not cm_qq_catalog._VID.fullmatch(vid):
        raise Error(400, "invalid_input", "QQ MV ID 格式错误")
    _https_origin(origin)
    if not playback_enabled() and not cm_qq.BASE:
        raise Error(503, "qq_unavailable", "QQ 音乐 MV 播放暂未启用")
    candidate = _fetch_mv_url_from_playback(vid) if playback_enabled() else ""
    if not candidate:
        candidate = _fetch_mv_url_from_catalog(vid)
    if not candidate:
        raise Error(403, "playback_unavailable", "当前 QQ MV 不可播放")
    ticket = _issue(candidate, uid, "video/mp4", video=True)
    return {
        "url": f"{origin}/cm/qqmusic/media/{ticket}",
        "format": "mp4",
        "expiresIn": _ticket_ttl,
    }


def radio_tracks(station_id, limit=20):
    station = str(station_id or "").strip()
    if not re.fullmatch(r"[1-9][0-9]{0,14}", station):
        raise Error(400, "invalid_input", "电台 ID 格式错误")
    endpoint = base()
    if not endpoint:
        raise Error(503, "qq_unavailable", "QQ 音乐服务端电台暂未启用")
    target = f"{endpoint}/radio?{urlencode({'id': station})}"
    req = Request(target, headers={"Accept": "application/json"})
    try:
        try:
            response = _opener.open(req, timeout=12)
        except HTTPError as exc:
            response = exc
        with response:
            status = response.status
            data = json.loads(response.read(512 * 1024))
    except (OSError, ValueError):
        raise Error(502, "qq_upstream_error", "QQ 音乐电台上游暂不可用") from None
    if status != 200 or not isinstance(data, dict) or data.get("result") != 100:
        raise Error(502, "qq_upstream_error", "QQ 音乐电台响应异常")
    payload = data.get("data")
    rows = []
    if isinstance(payload, dict):
        rows = payload.get("tracks") or payload.get("list") or []
    elif isinstance(payload, list):
        rows = payload
    items = [item for row in rows if isinstance(row, dict) and (item := cm_qq_catalog.resource_from_song(row))]
    return items[:max(1, min(30, int(limit or 20)))]
