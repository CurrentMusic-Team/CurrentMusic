"""Bound-account collections, uncached upstream operations and expiring write intents."""
from contextlib import closing
import json
import re
import threading
import time

import cm_db
import cm_ncm

# type: (read path, id parameter, state field path, write path, write id parameter)
COLLECTIONS = {
    "album": ("/album/detail/dynamic", "id", ("isSub",), "/album/sub", "id"),
    "artist": ("/artist/detail/dynamic", "id", ("followed",), "/artist/sub", "id"),
    "playlist": ("/playlist/detail/dynamic", "id", ("subscribed",), "/playlist/subscribe", "id"),
    "mv": ("/mv/detail", "mvid", ("subed",), "/mv/sub", "mvid"),
    "dj": ("/dj/detail", "rid", ("djRadio", "subed"), "/dj/sub", "rid"),
}
WRITES = {spec[3]: (kind, spec[4]) for kind, spec in COLLECTIONS.items()}
# Other legacy collection buttons receive the same validation/cache protection.
EXTRA_WRITES = {"/video/sub", "/broadcast/sub", "/dj/difm/channel/subscribe",
                "/dj/difm/channel/unsubscribe", "/resource/like"}
READS = {"/album/sublist", "/artist/sublist", "/mv/sublist", "/dj/sublist", "/likelist",
         "/song/like/check", "/user/playlist", "/user/playlist/collect", "/user/playlist/create",
         "/broadcast/channel/collect/list"}
INTENT_TTL = 120
_LIKELIST_CACHE_TTL = 120
_LIKELIST_STALE_TTL = 86400
_LIKELIST_COOLDOWN_TTL = 15
_lock = threading.RLock()
_likelist_inflight_lock = threading.Lock()
_likelist_inflight = {}


def resource(kind, ident):
    ident = str(ident)
    if not isinstance(kind, str) or kind not in COLLECTIONS or not re.fullmatch(r"[1-9][0-9]{0,19}", ident):
        raise ValueError("收藏类型或资源 ID 无效")
    return ident


def _prefix(uid, binding, kind):
    return f"ncm-collection:v1:{uid}:{binding['ncm_uid']}:{kind}:"


def _key(uid, binding, kind, ident):
    return _prefix(uid, binding, kind) + ident


def _intent(key):
    raw = cm_db.cache_get(key)
    intent = json.loads(raw) if raw else None
    if intent and time.time() - intent["at"] < INTENT_TTL:
        return intent
    return None


def remember(uid, binding, kind, ident, on, meta=None):
    meta = meta or {}
    intent = {"on": on, "at": time.time(), "name": str(meta.get("name") or "")[:120],
              "pic": str(meta.get("pic") or "")[:500]}
    with _lock:
        cm_db.cache_set(_key(uid, binding, kind, ident), json.dumps(intent, ensure_ascii=False), INTENT_TTL)
        if kind == "artist":
            for key in (f"nsub:{uid}", f"nsubpub:{uid}", _prefix(uid, binding, kind) + "list"):
                cm_db.cache_delete(key)


def state(uid, binding, kind, ident):
    ident = resource(kind, ident)
    path, param, fields, _, _ = COLLECTIONS[kind]
    started = time.time()
    key = _key(uid, binding, kind, ident)
    try:
        # post_json always bypasses api-enhanced's URL cache and keeps cookies
        # out of URLs. Read endpoints support POST as well as GET.
        data = cm_ncm.post_json(path, {param: int(ident)}, cookie=binding["cookie"], timeout=12)
        cm_ncm.check_account_result(data, "读取收藏状态")
        value = data
        for field in fields:
            value = value.get(field) if isinstance(value, dict) else None
        if type(value) not in (bool, int) or value not in (False, True, 0, 1):
            raise cm_ncm.NcmError("网易云未能确认收藏状态，请重试")
        collected = bool(value)
    except cm_ncm.NcmError as exc:
        if exc.status_code in (301, 401, 403):
            raise
        with _lock:
            intent = _intent(key)
        if not intent:
            raise
        return {"type": kind, "id": ident, "collected": intent["on"], "pending": True}
    with _lock:
        intent = _intent(key)
        pending = bool(intent and (intent["on"] != collected or intent["at"] > started))
        if pending:
            collected = intent["on"]
        elif intent:
            cm_db.cache_delete(key)
    return {"type": kind, "id": ident, "collected": collected, "pending": pending}


def write(uid, binding, path, params, real_ip=None, meta=None):
    params = dict(params)
    spec = WRITES.get(path)
    if spec:
        kind, param = spec
        ident = resource(kind, params.get(param, ""))
        if str(params.get("t")) not in ("0", "1"):
            raise ValueError("收藏操作 t 必须是 0 或 1")
        on = str(params["t"]) == "1"
        params[param], params["t"] = int(ident), int(on)
    elif path not in EXTRA_WRITES:
        raise ValueError("不支持的收藏操作")
    out = cm_ncm.post_json(path, params, cookie=binding["cookie"], real_ip=real_ip, timeout=15)
    cm_ncm.check_account_result(out, "更新收藏")
    if spec:
        remember(uid, binding, kind, ident, on, meta)
    return out


def followed_artists(uid, binding, refresh=False):
    """Cache only upstream truth, then overlay the current account's live intents."""
    started = time.time()
    prefix = _prefix(uid, binding, "artist")
    ckey = prefix + "list"
    raw = None if refresh else cm_db.cache_get(ckey)
    data = json.loads(raw) if raw else cm_ncm.artist_sublist(binding["cookie"], 100, 0)
    if not raw:
        cm_db.cache_set(ckey, json.dumps(data, ensure_ascii=False), 120)
    with _lock:
        with closing(cm_db.connect()) as conn:
            rows = conn.execute("SELECT k,v FROM cache WHERE k LIKE ? AND expires>?",
                                (prefix + "%", int(time.time()))).fetchall()
        for row in rows:
            ident = row["k"][len(prefix):]
            if not ident.isdecimal():
                continue
            intent = json.loads(row["v"])
            if time.time() - intent["at"] >= INTENT_TTL:
                continue
            present = any(str(a["artist_id"]) == ident for a in data["artists"])
            # A cached/partial page cannot acknowledge a write or prove absence.
            if (not raw and intent["at"] <= started and present == intent["on"]
                    and (present or not data.get("hasMore"))):
                cm_db.cache_delete(row["k"])
                continue
            if intent["on"] and not present:
                data["artists"].insert(0, {"artist_id": int(ident), "name": intent["name"],
                                           "pic": intent["pic"], "alias": ""})
                data["count"] = int(data.get("count") or 0) + 1
            elif not intent["on"] and present:
                data["artists"] = [a for a in data["artists"] if str(a["artist_id"]) != ident]
                data["count"] = max(0, int(data.get("count") or 0) - 1)
    return data


def song_pending_key(uid, binding):
    return f"nlikes-pending:{uid}:{binding['ncm_uid']}"


def _update_cached_song_set(cache_key, ncm_id, liked, ttl):
    raw = cm_db.cache_get(cache_key)
    if not raw:
        return
    try:
        ids = set(json.loads(raw))
    except (ValueError, TypeError):
        return
    nid = int(ncm_id)
    if liked:
        ids.add(nid)
    else:
        ids.discard(nid)
    cm_db.cache_set(cache_key, json.dumps(sorted(ids)), ttl)


def remember_song(uid, binding, ncm_id, liked):
    with _lock:
        key = song_pending_key(uid, binding)
        pending = json.loads(cm_db.cache_get(key) or "{}")
        pending[str(ncm_id)] = {"on": liked, "at": time.time()}
        cm_db.cache_set(key, json.dumps(pending), INTENT_TTL)
        # 原地更新现有缓存（避免写入后删缓存导致下一秒列表/详情刷新立刻穿透打上游 /likelist 触发 405）
        _update_cached_song_set(f"nlikes:{uid}:{binding['ncm_uid']}", ncm_id, liked, _LIKELIST_CACHE_TTL)
        _update_cached_song_set(f"nlikes-stale:{uid}:{binding['ncm_uid']}", ncm_id, liked, _LIKELIST_STALE_TTL)


def _fetch_likelist_singleflight(key, binding):
    leader = False
    with _likelist_inflight_lock:
        entry = _likelist_inflight.get(key)
        if entry is None:
            entry = (threading.Event(), {})
            _likelist_inflight[key] = entry
            leader = True
    ev, box = entry
    if not leader:
        ev.wait(timeout=15.0)
        if "err" in box:
            raise box["err"]
        if "ids" in box:
            return list(box["ids"])
        raise cm_ncm.NcmError("获取红心列表超时")
    try:
        ids = cm_ncm.likelist(binding['cookie'], binding['ncm_uid'])
        box["ids"] = ids
        return list(ids)
    except BaseException as exc:
        box["err"] = exc
        raise
    finally:
        with _likelist_inflight_lock:
            _likelist_inflight.pop(key, None)
        ev.set()


def song_ids(uid, binding, refresh=False):
    """保留刚写入的红心意图，避免网易云最终一致性延迟让 UI 回退；合并并发查询并在 405 限流时回退陈旧缓存。"""
    key = f"nlikes:{uid}:{binding['ncm_uid']}"
    stale_key = f"nlikes-stale:{uid}:{binding['ncm_uid']}"
    started = time.time()
    raw = None if refresh else cm_db.cache_get(key)
    used_stale = False
    if raw is not None:
        ids = set(json.loads(raw))
    else:
        try:
            ids = set(_fetch_likelist_singleflight(key, binding))
        except cm_ncm.NcmError as exc:
            if exc.status_code in (301, 401):
                raise
            stale_raw = cm_db.cache_get(stale_key)
            if stale_raw is None:
                raise
            ids = set(json.loads(stale_raw))
            used_stale = True
    can_ack = raw is None and not used_stale
    with _lock:
        pkey = song_pending_key(uid, binding)
        pending = json.loads(cm_db.cache_get(pkey) or "{}")
        result = set(ids)
        for ident, intent in list(pending.items()):
            nid = int(ident)
            converged = can_ack and intent['at'] <= started and (nid in ids) == intent['on']
            if time.time() - intent['at'] > INTENT_TTL or converged:
                del pending[ident]
            elif intent['on']:
                result.add(nid)
            else:
                result.discard(nid)
        if pending:
            cm_db.cache_set(pkey, json.dumps(pending), INTENT_TTL)
        else:
            cm_db.cache_delete(pkey)
        if raw is None:
            if used_stale:
                # 上游限流/瞬断时短暂冷却，避免连续请求持续触发 405
                cm_db.cache_set(key, json.dumps(sorted(ids)), _LIKELIST_COOLDOWN_TTL)
            else:
                payload = json.dumps(sorted(ids))
                # 尚未收敛时尽快重查，不把旧的上游列表冻结太久
                cm_db.cache_set(key, payload, 10 if pending else _LIKELIST_CACHE_TTL)
                cm_db.cache_set(stale_key, payload, _LIKELIST_STALE_TTL)
        return sorted(result)
