"""QQ music catalog adapters for the CurrentMusic engine response shapes."""
from base64 import b64decode
import binascii
from datetime import date
import json
import logging
import re
from urllib.parse import urlsplit, urlunsplit

import cm_db
import cm_lddc
from cm_ncm import _merge_window_aux, _parse_lrc, _synth_words

log = logging.getLogger("cm.qqmusic")

ID = re.compile(r"[A-Za-z0-9]{1,64}")
SEARCH_TYPES = ("song", "artist", "album", "playlist")
_TOPLIST_ID = re.compile(r"toplist_([1-9][0-9]{0,14})")
_VID = re.compile(r"[0-9A-Za-z]{1,32}")
_NUM_ID = re.compile(r"[1-9][0-9]{0,14}")
_SINGER_AREA_MAP = {
    "全部": -100,
    "热门": -100,
    "内地": 200,
    "港台": 2,
    "欧美": 5,
    "日本": 4,
    "韩国": 3,
    "其他": 6,
}
TYPES = {"song": "songs", "artist": "artists", "album": "albums", "playlist": "playlists"}
DEFAULT_LIMITS = {"artist": 6, "album": 6, "playlist": 12}
QUALITIES = {"standard": "128", "exhigh": "320", "lossless": "flac"}
LEVELS = {value: key for key, value in QUALITIES.items()}


def _object(value):
    return value if isinstance(value, dict) else {}


def _rows(value):
    return [item for item in value if isinstance(item, dict)] if isinstance(value, list) else []


def _number(value):
    if type(value) is int:
        return value
    if isinstance(value, str) and len(value) <= 18 and value.isascii() and value.isdigit():
        return int(value)
    return 0


def _text(value):
    return value if isinstance(value, str) else ""


def _ident(value):
    value = str(value) if isinstance(value, int) else _text(value)
    return value if ID.fullmatch(value) else ""


def _art(mid, singer=False):
    if not mid:
        return ""
    prefix = "T001R300x300M000" if singer else "T002R300x300M000"
    return f"https://y.gtimg.cn/music/photo_new/{prefix}{mid}.jpg"


def _date(value):
    try:
        return (date.fromisoformat(value) - date(1970, 1, 1)).days * 86400000
    except (TypeError, ValueError):
        return 0


def _song(row):
    row = _object(row.get("songInfo") or row.get("musicData") or row)
    mid = _ident(row.get("mid") or row.get("songmid"))
    singers = _rows(row.get("singer"))
    album = _object(row.get("album"))
    album_mid = _ident(album.get("mid") or row.get("albummid"))
    mv = row.get("mv")
    if isinstance(mv, dict):
        mv = mv.get("vid") or mv.get("id")
    return {
        "id": mid, "provider": "qqmusic", "qq_mid": mid,
        "qq_id": _ident(row.get("id") or row.get("songid")),
        "name": _text(row.get("name") or row.get("title") or row.get("songname")),
        "artists": " / ".join(_text(s.get("name") or s.get("title")) for s in singers),
        "artist_ids": [mid for s in singers if (mid := _ident(s.get("mid")))],
        "album": _text(album.get("name") or album.get("title") or row.get("albumname")),
        "pic": _art(album_mid), "duration": _number(row.get("interval")) * 1000,
        "fee": int(bool(_number(_object(row.get("pay")).get("pay_play")))),
        "pop": 0, "mv": _ident(mv or row.get("vid")) or 0,
    }


def _songs(rows):
    return [song for row in _rows(rows) if (song := _song(row))["id"]]


def _artist(row):
    mid = _ident(row.get("mid") or row.get("singerMID"))
    return {"id": mid, "name": _text(row.get("name") or row.get("singerName")),
            "pic": _text(row.get("pic") or row.get("singerPic")) or _art(mid, singer=True),
            "alias": _text(row.get("alias") or row.get("subtitle") or row.get("foreignName"))}


def _album(row):
    mid = _ident(row.get("albummid") or row.get("albumMid") or row.get("mid"))
    singers = row.get("singer") or row.get("singers")
    artist = " / ".join(_text(s.get("name") or s.get("title")) for s in _rows(singers))
    return {"id": mid, "name": _text(row.get("name") or row.get("albumName") or row.get("title")),
            "pic": _text(row.get("pic") or row.get("albumPic")) or _art(mid),
            "artist": artist or _text(singers) or _text(row.get("singername"))}


def _playlist(row):
    return {"id": _ident(row.get("disstid") or row.get("dissid")),
            "name": _text(row.get("dissname")), "pic": _text(row.get("logo")),
            "trackCount": _number(row.get("songnum") or row.get("total_song_num")),
            "playCount": _number(row.get("listennum") or row.get("visitnum")),
            "creator": _text(row.get("nickname") or row.get("nick"))}


NORMALIZE = {"song": _song, "artist": _artist, "album": _album, "playlist": _playlist}


def _get_id(query, key, error):
    mid = _ident(query.get(key))
    if not mid:
        raise error(400, f"{key} 必须为 QQ 音乐 ID")
    return mid


def _paging(query, key, default, lo, hi, error):
    try:
        return max(lo, min(hi, int(query.get(key) or default)))
    except (ValueError, TypeError):
        raise error(400, f"{key} 必须为整数") from None


def _checked(call, error, path, query=None, session=None, *, body=None, allow_missing=False):
    status, result, _ = call("POST" if body is not None else "GET", path, query, body, session)
    if status == 404 and allow_missing:
        return {}
    if status in (400, 401, 403, 404, 409, 422, 429):
        raise error(status, "QQ 音乐拒绝该请求")
    if status != 200 or result.get("code", 200) not in (0, 200):
        raise error(502, "QQ 音乐上游响应异常")
    return result


def _legacy(call, error, path, query, session=None):
    result = _checked(call, error, path, query, session).get("response")
    if not isinstance(result, dict):
        raise error(502, "QQ 音乐上游响应格式错误")
    if result.get("code") != 0:
        if path == "/getSongListDetail" and result.get("code") == 10:
            raise error(403 if session else 401, "当前 QQ 会话无法读取该歌单")
        raise error(502, "QQ 音乐上游拒绝该请求")
    return result


def _search(query, session, call, error):
    keyword = (query.get("keywords") or "").strip()
    if not keyword or len(keyword.encode("utf-16-le")) // 2 > 60:
        raise error(400, "keywords 须为 1–60 个字符")
    selected = list(dict.fromkeys(t.strip() for t in (query.get("type") or query.get("types") or "").split(",") if t.strip()))
    if any(t not in TYPES for t in selected):
        raise error(400, "QQ 音乐搜索仅支持 song、artist、album、playlist")
    limit = _paging(query, "limit", 30, 1, 50, error)
    offset = _paging(query, "offset", 0, 0, 1000, error)
    out = {"totals": {}, "hasMore": {}}
    for kind in selected or TYPES:
        count = limit if selected else DEFAULT_LIMITS.get(kind, limit)
        page, skip = divmod(offset, 20)
        rows, total, more = [], 0, False
        for upstream_page in range(page + 1, page + (skip + count + 19) // 20 + 1):
            data = _checked(call, error, "/search", dict(keyword=keyword, type="singer" if kind == "artist" else kind,
                                                        limit=20, page=upstream_page), session)
            items = data.get("items")
            if not isinstance(items, list):
                raise error(502, "QQ 音乐搜索响应格式错误")
            total, more = _number(data.get("total")), bool(data.get("more"))
            rows.extend(items[skip:])
            skip = 0
            if not more or not items:
                break
        out[TYPES[kind]] = [item for row in _rows(rows[:count])
                            if (item := NORMALIZE[kind](row))["id"]]
        out["totals"][kind] = total
        out["hasMore"][kind] = len(rows) > count or (bool(rows) and more)
    return out


def _details(query, call, error):
    mids = [mid.strip() for mid in (query.get("ids") or "").split(",")]
    if len(mids) > 100 or not all(ID.fullmatch(mid) for mid in mids):
        raise error(400, "ids 须为 1–100 个逗号分隔的 QQ song MID")
    songs = []
    for i in range(0, len(mids), 20):
        batch = mids[i:i + 20]
        data = _checked(call, error, "/song/batch", body={"songs": [{"mid": mid} for mid in batch]}, allow_missing=True)
        if not data:
            continue
        results = _rows(data.get("results"))
        indexed = {row["index"]: row for row in results if type(row.get("index")) is int}
        if len(results) != len(batch) or indexed.keys() != set(range(len(batch))):
            raise error(502, "QQ 音乐歌曲详情响应不匹配")
        for index, mid in enumerate(batch):
            row = indexed[index]
            code = row.get("code")
            if code == 200:
                track = _song(_object(row.get("song")))
                if track["id"] != mid:
                    raise error(502, "QQ 音乐歌曲详情响应不匹配")
                songs.append(track)
            elif code != 404:
                raise error(502, "QQ 音乐歌曲详情上游请求失败")
    return {"songs": songs}


def _lyric(query, call, error):
    mid = _get_id(query, "id", error)
    lddc_on = cm_lddc.enabled()
    cache_key = f"qqlyric:v3:{mid}"
    if lddc_on:
        try:
            cached = cm_db.cache_get(cache_key)
            if cached:
                return json.loads(cached)
        except Exception:
            pass

    data = _legacy(call, error, "/getLyric", {"songmid": mid, "trans": 1})
    main = _parse_lrc(_text(data.get("lyric")))
    translation = _text(data.get("trans"))
    if translation and not translation.lstrip().startswith("["):
        try:
            translation = b64decode(translation, validate=True).decode("utf-8")
        except (binascii.Error, UnicodeError):
            translation = ""
    trans = _merge_window_aux(main, _parse_lrc(translation))

    base_lines = [{"t": start, "txt": text, "trans": trans.get(i, ""), "roma": ""}
                  for i, (start, text) in enumerate(main)]
    texts = [(row.get("txt") or "").strip() for row in base_lines if (row.get("txt") or "").strip()]
    instrumental = len(texts) <= 3 and any("纯音乐" in text or "instrumental" in text.lower() for text in texts)

    if lddc_on and base_lines and not instrumental:
        try:
            songs = (_details({"ids": mid}, call, error).get("songs") or [])
        except Exception:
            songs = []
        if songs:
            try:
                external = cm_lddc.fetch(
                    songs[0],
                    allow_line=False,
                    timeout=5,
                    auto_base={"lines": base_lines, "wordLevel": False},
                )
            except Exception as exc:  # noqa: BLE001
                log.warning("QQ 歌词 LDDC 补全失败 id=%s: %s", mid, exc)
                external = None
            if external and external.get("wordLevel"):
                merged = cm_lddc.merge_with_base(
                    {"lines": base_lines, "source": "qqmusic:lrc", "isYrc": False, "wordLevel": False},
                    external,
                )
                if merged:
                    merged["lines"] = cm_lddc.finalize_lines(cm_lddc.merge_bilingual(merged["lines"]))
                    try:
                        cm_db.cache_set(cache_key, json.dumps(merged, ensure_ascii=False), 7 * 86400)
                    except Exception:
                        pass
                    return merged

    lines = []
    for i, (start, text) in enumerate(main):
        end = main[i + 1][0] if i + 1 < len(main) else start + 5000
        row = {"t": start, "txt": text, "trans": trans.get(i, ""), "roma": ""}
        if words := _synth_words(text, start, end):
            row.update(w=words, wSynth=True)
        lines.append(row)
    cm_lddc.ensure_words(lines)
    lines = cm_lddc.finalize_lines(cm_lddc.merge_bilingual(lines))
    result = {"lines": lines, "source": "qqmusic:lrc" if lines else "none", "isYrc": False, "wordLevel": False}
    if lddc_on and lines:
        try:
            cm_db.cache_set(cache_key, json.dumps(result, ensure_ascii=False), max(600, cm_lddc.SYNTH_RETRY_TTL))
        except Exception:
            pass
    return result


def _album_detail(query, call, error):
    mid = _get_id(query, "id", error)
    data = _object(_legacy(call, error, "/getAlbumInfo", {"albummid": mid}).get("data"))
    if not data:
        raise error(404, "QQ 音乐专辑不存在")
    out = _album(data)
    out.update(id=mid, publishTime=_date(data.get("aDate")), company=_text(data.get("company")),
               description=_text(data.get("desc")), size=_number(data.get("total_song_num")),
               artist_ids=[singer] if (singer := _ident(data.get("singermid"))) else [],
               subType=_text(data.get("genre")), songs=_songs(data.get("list")))
    return out


def _artist_albums(mid, limit, offset, call, error):
    response = _legacy(call, error, "/getSingerAlbum", {"singermid": mid, "limit": limit, "page": offset})
    singer = _object(response.get("singer"))
    data = _object(singer.get("data"))
    if singer.get("code") != 0 or not isinstance(data.get("albumList"), list):
        raise error(502, "QQ 音乐歌手专辑响应格式错误")
    albums = []
    for row in _rows(data["albumList"]):
        out = _album(row)
        if not out["id"]:
            continue
        published = _text(row.get("publishDate") or row.get("publishTime") or row.get("publicTime"))
        timestamp = _date(published)
        out.update(size=_number(row.get("songNum") or row.get("totalNum")), type=_text(row.get("albumType")),
                   company=_text(row.get("company")), publishTime=timestamp,
                   year=int(published[:4]) if timestamp else 0)
        albums.append(out)
    total = _number(data.get("total") or data.get("totalNum"))
    return {"albums": albums, "total": total, "more": offset + len(albums) < total if total else len(albums) == limit}


def _artist_detail(query, call, error):
    mid = _get_id(query, "id", error)
    offset = _paging(query, "offset", 0, 0, 10000, error)
    limit = _paging(query, "limit", 100, 1, 200, error)
    info = _checked(call, error, "/singer/detail", {"mid": mid})
    out = _artist(_object(info.get("singer")) or info)
    albums = _artist_albums(mid, 30, 0, call, error)
    songs, total, more = [], 0, False
    for start in range(0, limit, 30):
        page = _checked(call, error, "/singer/songs", {"mid": mid, "offset": offset + start,
                        "limit": min(30, limit - start)}, allow_missing=True)
        if not page:
            more = False
            break
        songs.extend(_songs(page.get("songs")))
        total, more = _number(page.get("total")), bool(page.get("more"))
        if not more:
            break
    out.update(id=mid, total=total or len(songs), more=more, songs=songs,
               albums=albums["albums"], albumTotal=albums["total"], albumsMore=albums["more"])
    return out


def _playlist_detail(query, session, call, error):
    mid = _get_id(query, "id", error)
    rows = _rows(_legacy(call, error, "/getSongListDetail", {"disstid": mid}, session).get("cdlist"))
    if not rows:
        raise error(404, "QQ 音乐歌单不存在")
    row = rows[0]
    out = _playlist(row)
    out.update(id=mid, cover=out.pop("pic"), description=_text(row.get("desc")),
               songs=_songs(row.get("songlist"))[:100])
    out.pop("playCount")
    return out


def _play(query, session, call, error):
    mid = _get_id(query, "id", error)
    level = query.get("level") or "auto"
    quality = "best" if level == "auto" else QUALITIES.get(level)
    if not quality:
        raise error(422, "QQ 音乐不支持该档位", key="qq_quality_unsupported")
    try:
        max_br = int(query.get("maxBr") or query.get("maxbr") or 0)
    except ValueError:
        raise error(400, "maxBr 必须为整数") from None
    if level == "auto" and max_br > 0:
        if max_br < 128000:
            raise error(422, "码率上限低于兼容接口支持的最低档位", key="qq_quality_unsupported")
        quality = "320" if max_br >= 320000 else "128"
    for quality in ("320", "128") if level == "auto" and quality == "320" else (quality,):
        params = {"songmid": mid, "quality": quality}
        if query.get("mediaId"):
            params["mediaId"] = _get_id(query, "mediaId", error)
        response = _checked(call, error, "/getMusicPlay", params, session)
        row = _object(_object(_object(response.get("data")).get("playUrl")).get(mid))
        url = _text(row.get("url"))
        try:
            parsed = urlsplit(url)
        except ValueError:
            raise error(502, "QQ 音乐返回的播放链接无效") from None
        if url and not row.get("preview") and parsed.scheme in ("http", "https") and parsed.hostname and parsed.username is None:
            actual = _text(row.get("quality")) or quality
            if actual not in LEVELS:
                raise error(502, "QQ 音乐未返回实际播放档位")
            return {"url": url, "level": LEVELS[actual], "requestedLevel": level, "source": "qqmusic",
                    "quality": actual, "host": parsed.hostname, "hosts": [], "fromCache": False,
                    "switched": False, "br": 0, "size": 0, "sr": 0, "bits": 0, "ch": 0,
                    "type": "flac" if actual == "flac" else "mp3", "md5": ""}
    raise error(422, "当前 QQ 会话未取得完整播放链接", key="qq_playback_unavailable")


def read(path, query, session, call, error):
    if path == "/search":
        return _search(query, session, call, error)
    if path == "/song/detail":
        return _details(query, call, error)
    if path == "/lyric":
        return _lyric(query, call, error)
    if path == "/album":
        return _album_detail(query, call, error)
    if path == "/artist":
        return _artist_detail(query, call, error)
    if path == "/artist/albums":
        mid = _get_id(query, "id", error)
        return _artist_albums(mid, _paging(query, "limit", 30, 1, 60, error),
                              _paging(query, "offset", 0, 0, 10000, error), call, error)
    if path == "/playlist":
        return _playlist_detail(query, session, call, error)
    if path == "/song/url":
        return _play(query, session, call, error)
    raise error(404, "QQ 音乐接口不存在")


def _https_url(value):
    text = _text(value).strip()
    if not text or any(ord(c) < 32 for c in text):
        return ""
    try:
        parsed = urlsplit(text)
    except ValueError:
        return ""
    if parsed.scheme not in ("http", "https") or not parsed.hostname or parsed.username or parsed.password:
        return ""
    if parsed.scheme == "http":
        return urlunsplit(parsed._replace(scheme="https"))
    return text


def _resource(ident, kind, name, artwork="", *, artists="", album="", duration_ms=0, video_id="",
              description="", track_count=None):
    ident = _text(ident) if isinstance(ident, str) else (str(ident) if type(ident) is int else "")
    if not ident or not name:
        return None
    item = {
        "id": ident,
        "kind": kind,
        "name": str(name)[:300],
        "artists": str(artists or "")[:300],
        "album": str(album or "")[:300],
        "artwork": _https_url(artwork),
        "durationMs": max(0, int(duration_ms)) if type(duration_ms) is int else 0,
        "videoId": str(video_id or ""),
    }
    if description:
        item["description"] = str(description)[:2000]
    if type(track_count) is int and track_count >= 0:
        item["trackCount"] = track_count
    return item


def resource_from_song(row):
    norm = _song(row) if isinstance(row, dict) else {}
    if not norm.get("id"):
        return None
    return _resource(
        norm["id"],
        "song",
        norm["name"],
        norm["pic"],
        artists=norm["artists"],
        album=norm["album"],
        duration_ms=norm["duration"],
        video_id=str(norm["mv"] or ""),
    )


def resource_from_album(row):
    norm = _album(row) if isinstance(row, dict) else {}
    if not norm.get("id"):
        return None
    return _resource(norm["id"], "album", norm["name"], norm["pic"], artists=norm["artist"])


def resource_from_artist(row):
    norm = _artist(row) if isinstance(row, dict) else {}
    if not norm.get("id"):
        return None
    return _resource(norm["id"], "artist", norm["name"], norm["pic"])


def resource_from_playlist(row):
    if not isinstance(row, dict):
        return None
    ident = _ident(row.get("tid") or row.get("disstid") or row.get("dissid"))
    title = _text(row.get("title") or row.get("dissname") or row.get("name"))
    creator = row.get("creator")
    creator_name = _text(creator.get("nick")) if isinstance(creator, dict) else _text(creator)
    count = row.get("songnum", row.get("total_song_num"))
    return _resource(
        ident,
        "playlist",
        title,
        row.get("picurl") or row.get("logo") or row.get("cover"),
        artists=creator_name or _text(row.get("nickname") or row.get("nick")),
        description=_text(row.get("desc")),
        track_count=count if type(count) is int else None,
    )


def _song_resources(rows):
    return [item for row in _rows(rows) if (item := resource_from_song(row))]


def _playlist_resources(rows):
    return [item for row in _rows(rows) if (item := resource_from_playlist(row))]


def _checked_or_empty(call, error, path, query=None):
    try:
        return _checked(call, error, path, query)
    except error as exc:
        if exc.status == 422:
            return None
        raise


def hot(call, error):
    data = _checked_or_empty(call, error, "/search/hot")
    if not data:
        return {"items": []}
    seen = []
    for row in _rows(data.get("hotkeys")):
        kw = _text(row.get("keyword") or row.get("k")).strip()
        if kw and kw not in seen:
            seen.append(kw[:120])
        if len(seen) >= 20:
            break
    return {"items": seen}


def suggest(query, call, error):
    data = _checked_or_empty(call, error, "/search/suggest", {"keyword": query})
    if not data:
        return {"items": []}
    seen = []
    for raw in data.get("suggestions") or []:
        word = _text(raw).strip()
        if word and word not in seen:
            seen.append(word[:120])
        if len(seen) >= 20:
            break
    return {"items": seen}


def charts(call, error):
    data = _checked_or_empty(call, error, "/recommend/toplists")
    if not data:
        return {"items": [], "nextOffset": None}
    items = []
    for group in _rows(data.get("groups")):
        for row in _rows(group.get("toplists")):
            tid = _number(row.get("id"))
            if not tid:
                continue
            total = row.get("total")
            item = _resource(
                f"toplist_{tid}",
                "playlist",
                _text(row.get("title")),
                row.get("cover"),
                artists=_text(group.get("name")),
                description=_text(row.get("intro")),
                track_count=total if type(total) is int else None,
            )
            if item:
                items.append(item)
    return {"items": items, "nextOffset": None}


def toplist_detail(top_id, offset, limit, call, error):
    top_id = str(top_id)
    if not _NUM_ID.fullmatch(top_id):
        raise error(400, "QQ 榜单 ID 格式错误")
    data = _checked_or_empty(call, error, "/recommend/toplist", {"id": top_id, "offset": offset, "limit": limit})
    if not data:
        raise error(404, "QQ 音乐榜单不存在")
    info = _object(data.get("toplist"))
    total = info.get("total", data.get("total"))
    resource = _resource(
        f"toplist_{top_id}",
        "playlist",
        _text(info.get("title")) or f"榜单 {top_id}",
        info.get("cover"),
        description=_text(info.get("intro")),
        track_count=total if type(total) is int else None,
    )
    tracks = _song_resources(data.get("songs"))
    more = bool(data.get("more"))
    return {
        "resource": resource,
        "tracks": tracks,
        "albums": [],
        "nextOffset": offset + len(tracks) if more and tracks else None,
    }


def featured_playlists(limit, call, error):
    size = max(1, min(60, int(limit or 25)))
    data = _checked_or_empty(call, error, "/recommend/playlists", {"limit": size})
    if not data:
        return {"items": [], "nextOffset": None}
    return {"items": _playlist_resources(data.get("playlists"))[:size], "nextOffset": None}


def playlist_categories(call, error):
    try:
        data = _checked(call, error, "/recommend/categories/all")
    except error as exc:
        if exc.status not in (404, 422, 502):
            raise
        data = _checked_or_empty(call, error, "/recommend/categories")
    if not data:
        return {"items": []}
    items = []
    for group in _rows(data.get("groups")):
        group_name = _text(group.get("name"))
        for cat in _rows(group.get("categories")):
            cid = _number(cat.get("id"))
            name = _text(cat.get("name"))
            if cid and name:
                items.append({"id": str(cid), "name": name, "group": group_name})
    return {"items": items}


def playlist_directory(category, offset, limit, call, error):
    category = (category or "").strip()
    if not category:
        all_items = featured_playlists(max(limit, min(60, offset + limit)), call, error)["items"]
        page_items = all_items[offset:offset + limit]
        return {"items": page_items, "nextOffset": None}
    if not _NUM_ID.fullmatch(category):
        raise error(400, "无效的 QQ 歌单分类")
    size = 30
    page_idx, skip = divmod(offset, size)
    items = []
    more = False
    while len(items) < limit:
        data = _checked_or_empty(
            call, error, "/recommend/category-playlists",
            {"id": category, "page": page_idx + 1, "limit": size},
        )
        if not data:
            more = False
            break
        batch = _playlist_resources(data.get("playlists"))
        if not batch:
            more = False
            break
        take = batch[skip:skip + limit - len(items)]
        items.extend(take)
        consumed = skip + len(take)
        more = consumed < len(batch) or bool(data.get("more"))
        if consumed < len(batch) or not data.get("more"):
            break
        page_idx += 1
        skip = 0
    return {"items": items, "nextOffset": offset + len(items) if items and more else None}


def new_songs(limit, area, call, error):
    params = {}
    area_text = str(area or "").strip()
    if area_text:
        if not _NUM_ID.fullmatch(area_text):
            raise error(400, "无效的 QQ 新歌地区")
        params["area"] = area_text
    data = _checked_or_empty(call, error, "/recommend/new-songs", params or None)
    if not data:
        return {"items": [], "nextOffset": None}
    return {"items": _song_resources(data.get("songs"))[:max(1, min(50, limit))], "nextOffset": None}


def artist_directory(group, offset, limit, call, error):
    group_text = (group or "").strip()
    params = {"offset": offset, "limit": max(1, min(50, limit))}
    if group_text:
        if group_text in _SINGER_AREA_MAP:
            params["area"] = _SINGER_AREA_MAP[group_text]
        elif re.fullmatch(r"-?\d{1,4}", group_text):
            params["area"] = int(group_text)
    data = _checked_or_empty(call, error, "/singer/list", params)
    if not data:
        return {"items": [], "groups": [], "nextOffset": None}
    items = [item for row in _rows(data.get("singers")) if (item := resource_from_artist(row))]
    area_tags = _rows(_object(data.get("tags")).get("area"))
    groups = [_text(tag.get("name")) for tag in area_tags if _text(tag.get("name"))]
    more = bool(data.get("more"))
    return {
        "items": items,
        "groups": groups,
        "nextOffset": offset + len(items) if more and items else None,
    }


def radar(limit, offset, excluded, call, error):
    page = max(1, min(100, int(offset or 0) + 1))
    data = _checked_or_empty(call, error, "/recommend/radar", {"page": page})
    if not data:
        return {"items": [], "nextOffset": None}
    seen = set(excluded or ())
    items = []
    for song in _song_resources(data.get("songs")):
        if song["id"] in seen:
            continue
        seen.add(song["id"])
        items.append(song)
        if len(items) >= limit:
            break
    more = bool(data.get("more")) and page < 100
    return {"items": items, "nextOffset": offset + 1 if more and items else None}


def radio_stations(call, error):
    data = _checked_or_empty(call, error, "/radio/categories")
    if not data:
        return {"items": []}
    seen = {}
    for group in _rows(data.get("groups")):
        category = _text(group.get("title"))[:120]
        for row in _rows(group.get("radios")):
            rid = _number(row.get("id"))
            title = _text(row.get("title")).strip()
            if not rid or not title:
                continue
            ident = str(rid)
            seen.setdefault(ident, {"id": ident, "name": title[:120], "category": category})
    return {"items": list(seen.values())}


def video(vid, call, error):
    vid = _text(vid).strip()
    if not _VID.fullmatch(vid):
        raise error(400, "QQ MV ID 格式错误")
    data = _checked_or_empty(call, error, "/mv/detail", {"vid": vid})
    mv = _object(data.get("mv")) if data else {}
    if not mv or not _text(mv.get("vid")):
        raise error(404, "未找到该 QQ 音乐 MV")
    singers = " / ".join(_text(s.get("name")) for s in _rows(mv.get("singers")) if _text(s.get("name")))
    duration = _number(mv.get("duration"))
    item = _resource(
        _text(mv.get("vid")),
        "mv",
        _text(mv.get("title")) or vid,
        mv.get("cover"),
        artists=singers,
        duration_ms=duration * 1000 if duration else 0,
        video_id=_text(mv.get("vid")),
        description=_text(mv.get("desc")),
    )
    return {"resource": item}


def _file_qualities(file_info):
    if not isinstance(file_info, dict):
        return []
    size_new = file_info.get("size_new") if isinstance(file_info.get("size_new"), list) else []
    size_360ra = file_info.get("size_360ra") if isinstance(file_info.get("size_360ra"), list) else []
    specs = [
        ("dolby", "杜比全景声", _number(file_info.get("size_dolby")) or (_number(size_new[10]) if len(size_new) > 10 else 0)),
        ("360ra", "360 Reality Audio", max((_number(x) for x in size_360ra), default=0)),
        ("dtsx", "DTS:X", _number(size_new[9]) if len(size_new) > 9 else 0),
        ("master", "臻品母带 4.0", _number(size_new[0]) if len(size_new) > 0 else 0),
        ("atmos", "臻品全景声 4.0", (_number(size_new[2]) if len(size_new) > 2 else 0) or (_number(size_new[6]) if len(size_new) > 6 else 0)),
        ("atmos2", "臻品音质 2.0", _number(size_new[1]) if len(size_new) > 1 else 0),
        ("hires", "Hi-Res 无损", _number(file_info.get("size_hires"))),
        ("lossless", "SQ 无损 FLAC", _number(file_info.get("size_flac"))),
        ("ogg320", "HQ OGG 320k", _number(file_info.get("size_320ogg")) or (_number(size_new[3]) if len(size_new) > 3 else 0)),
        ("exhigh", "HQ MP3 320k", _number(file_info.get("size_320mp3"))),
        ("ogg192", "OGG 192k", _number(file_info.get("size_192ogg"))),
        ("nac", "NAC 品质", _number(size_new[7]) if len(size_new) > 7 else 0),
        ("standard", "标准 128k", _number(file_info.get("size_128mp3"))),
        ("m4a", "标准 M4A 96k", _number(file_info.get("size_96aac"))),
    ]
    return [{"level": level, "label": label, "br": 0, "size": size} for level, label, size in specs if size > 0]


def track_insights(songmid, call, error):
    mid = _ident(songmid)
    if not mid:
        raise error(400, "id 必须为 QQ 音乐 ID")
    data = _checked(call, error, "/song/batch", body={"songs": [{"mid": mid}]})
    results = _rows(data.get("results"))
    row = next((r for r in results if r.get("index") == 0), {})
    if not row or row.get("code") == 404:
        raise error(404, "未找到该 QQ 音乐歌曲")
    if row.get("code") != 200:
        raise error(502, "QQ 音乐歌曲详情上游请求失败")
    raw = _object(row.get("song"))
    resource = resource_from_song(raw)
    if not resource:
        raise error(404, "未找到该 QQ 音乐歌曲")
    album = _object(raw.get("album"))
    info = _object(row.get("info"))
    lang_obj = _object(info.get("lan"))
    lang_content = lang_obj.get("content") if isinstance(lang_obj.get("content"), list) else []
    language = _text(_object(lang_content[0]).get("value")) if lang_content else ""
    return {
        "resource": resource,
        "qualities": _file_qualities(raw.get("file")),
        "albumId": _ident(album.get("mid") or raw.get("albummid")),
        "language": language,
        "publishDate": _text(raw.get("time_public") or album.get("time_public")),
        "version": _text(raw.get("subtitle")),
    }


def _resolve_numeric_qq_id(songmid, call, error):
    ident = _text(songmid).strip()
    if _NUM_ID.fullmatch(ident):
        return ident
    if not ID.fullmatch(ident):
        raise error(400, "id 必须为 QQ 音乐 ID")
    try:
        import cm_qq_library
        cached = cm_qq_library.cached_qq_id(ident)
        if cached:
            return cached
    except Exception:
        pass
    songs = _details({"ids": ident}, call, error).get("songs") or []
    qq_id = str(songs[0].get("qq_id") or "") if songs else ""
    if not _NUM_ID.fullmatch(qq_id):
        raise error(404, "未找到该 QQ 音乐歌曲的数字 ID")
    return qq_id


def comments(songmid, sort, page, limit, call, error):
    sort = (sort or "hot").strip().lower()
    if sort not in ("hot", "new", "latest", "recommended"):
        raise error(400, "QQ 音乐评论仅支持 hot、new、latest 或 recommended 排序")
    qq_id = _resolve_numeric_qq_id(songmid, call, error)
    path = "/comment/hot" if sort == "hot" else "/comment/new"
    offset = (max(1, int(page)) - 1) * max(1, min(50, int(limit)))
    data = _checked_or_empty(call, error, path, {"id": qq_id, "offset": offset, "limit": limit})
    if not data:
        return {"comments": [], "total": 0, "more": False}
    rows = []
    for raw in _rows(data.get("comments")):
        raw_time = _number(raw.get("time"))
        timestamp = raw_time * 1000 if 0 < raw_time < 10**11 else raw_time
        rows.append({
            "id": _text(raw.get("id")),
            "userId": 0,
            "nickname": _text(raw.get("nick")),
            "avatar": _https_url(raw.get("avatar")),
            "content": _text(raw.get("content")),
            "time": timestamp,
            "liked": _number(raw.get("praiseCount")),
            "replyCount": _number(raw.get("replyCount")),
        })
    return {
        "comments": rows,
        "total": _number(data.get("total")),
        "more": bool(data.get("more") and rows),
    }
