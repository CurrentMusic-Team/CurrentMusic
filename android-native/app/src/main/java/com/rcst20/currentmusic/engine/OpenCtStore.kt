package com.rcst20.currentmusic.engine

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject

/** All viewing data belongs to one Current account, including offline edits and deletion markers. */
internal class OpenCtStore(context: Context, owner: Long) {
    private val prefs = context.getSharedPreferences("openct_data_$owner", Context.MODE_PRIVATE)
    private var state = runCatching { JSONObject(prefs.getString("state", "{}").orEmpty()) }.getOrDefault(JSONObject())
    fun snapshot(): JSONObject = JSONObject(state.toString())
    fun map(kind: String): List<JSONObject> = (state.optJSONObject(kind) ?: JSONObject()).let { o ->
        o.keys().asSequence().mapNotNull(o::optJSONObject).sortedByDescending { it.optLong("at") }.toList()
    }
    fun entry(kind: String, key: String): JSONObject? = state.optJSONObject(kind)?.optJSONObject(key)?.let { JSONObject(it.toString()) }
    fun list(kind: String): List<String> = (state.optJSONArray(kind) ?: JSONArray()).let { a -> (0 until a.length()).map(a::optString) }
    // Parse once per preference change, rather than once for every streaming result or player event.
    private var doubanCacheRaw: String? = null
    private var doubanCache = JSONObject()
    private fun doubanSubjects(): JSONObject {
        val raw = prefs.getString("doubanSubjects", "{}").orEmpty()
        if (raw != doubanCacheRaw) {
            doubanCache = runCatching { JSONObject(raw) }.getOrDefault(JSONObject())
            doubanCacheRaw = raw
        }
        return doubanCache
    }
    // Account-local metadata cache; source identities and viewing/sync records keep their existing format.
    @Synchronized
    fun doubanSubject(key: String): CtVideo? = runCatching {
        doubanSubjects().optJSONObject(key)?.let(CtVideo::parse)
    }.getOrNull()
    @Synchronized
    fun rememberDoubanSubject(video: CtVideo): Boolean {
        if (video.source == "__live__" || video.source == CT_BILI_SOURCE) return false
        if (!(video.subjectSite == "douban" && video.subjectId.matches(Regex("[0-9]{1,12}"))) &&
            !(video.ratingSource == "豆瓣" && ctRatingValue(video.rating).isNotBlank())) return false
        val cache = doubanSubjects()
        val previous = cache.optJSONObject(video.key)?.let { JSONObject(it.toString()).apply { remove("at") } }
        val data = video.toJson()
        if (previous?.toString() == data.toString()) return false
        cache.put(video.key, data.put("at", System.currentTimeMillis()))
        cache.keys().asSequence().toList().sortedByDescending { cache.optJSONObject(it)?.optLong("at") ?: 0 }
            .drop(100).forEach(cache::remove)
        val raw = cache.toString()
        prefs.edit().putString("doubanSubjects", raw).apply()
        doubanCacheRaw = raw
        return true
    }
    fun setting(key: String, default: Boolean): Boolean = prefs.getBoolean(key, default)
    fun setSetting(key: String, value: Boolean) { prefs.edit().putBoolean(key, value).apply() }
    fun put(kind: String, key: String, data: JSONObject?) {
        require(kind in MAPS)
        val values = state.optJSONObject(kind) ?: JSONObject()
        val tombs = state.optJSONObject("__meta:$kind") ?: JSONObject()
        if (data == null) { values.remove(key); tombs.put(key, System.currentTimeMillis()) }
        else { values.put(key, JSONObject(data.toString()).put("at", System.currentTimeMillis())); tombs.remove(key) }
        state.put(kind, values).put("__meta:$kind", tombs)
        save()
    }
    fun clear(kind: String) { map(kind).forEach { o ->
        val key = when (kind) {
            "live" -> o.value("id")
            "adMarks" -> o.value("key").ifBlank { o.value("id") }
            else -> "${o.value("sourceKey")}/${o.value("vodId")}"
        }
        put(kind, key, null)
    } }
    fun setList(kind: String, values: List<String>) {
        require(kind in LISTS)
        state.put(kind, JSONArray(values)).put("__meta:$kind", json("at" to System.currentTimeMillis()))
        save()
    }
    fun merge(incoming: JSONObject) { state = mergeCtState(state, incoming); save() }
    fun payload(): JSONObject = snapshot().apply {
        LISTS.forEach { kind ->
            put(kind, json("at" to (state.optJSONObject("__meta:$kind")?.optLong("at") ?: 0),
                "list" to (state.optJSONArray(kind) ?: JSONArray())))
            remove("__meta:$kind")
        }
    }
    fun export(): String = json("app" to "OpenCT", "version" to 1,
        "at" to System.currentTimeMillis(), "favorites" to (state.optJSONObject("favorites") ?: JSONObject()),
        "watch" to (state.optJSONObject("watch") ?: JSONObject()), "live" to (state.optJSONObject("live") ?: JSONObject()),
        "adMarks" to (state.optJSONObject("adMarks") ?: JSONObject()),
        "liveSources" to JSONArray(map("live").map { json("name" to it.value("name"), "url" to it.value("url")) }),
        "searchHistory" to JSONArray(list("searchHistory")), "disabledSources" to JSONArray(list("disabledSources")),
        "settings" to json("filterAdult" to setting("filterAdult", false), "autoplayNext" to setting("autoplayNext", true),
            "skipAds" to setting("skipAds", true), "danmakuOn" to setting("danmakuOn", true))).toString(2)
    fun import(raw: String): Int {
        require(raw.length <= 4_000_000) { "导入文件过大" }
        val data = JSONObject(raw)
        require(MAPS.any(data::has)) { "不是有效的 CurrentTV / OpenCT 备份" }
        var count = 0
        MAPS.forEach { kind ->
            val entries = data.optJSONObject(kind) ?: JSONObject()
            require(entries.length() <= 5000) { "导入条目过多" }
            entries.keys().asSequence().toList().forEach { key ->
                val item = entries.optJSONObject(key) ?: return@forEach
                val valid = when (kind) {
                    "live" -> item.value("url").startsWith("http") && item.value("id").isNotBlank()
                    "adMarks" -> item.value("sourceKey").isNotBlank() && item.value("vodId").isNotBlank() &&
                        item.optLong("endMs") > item.optLong("startMs")
                    else -> item.value("sourceKey").isNotBlank() && item.value("vodId").isNotBlank()
                }
                if (valid) {
                    val target = when (kind) {
                        "live" -> item.value("id")
                        "adMarks" -> item.value("key").ifBlank {
                            "${item.value("sourceKey")}/${item.value("vodId")}#${item.optInt("index")}#${item.value("id")}"
                        }
                        else -> "${item.value("sourceKey")}/${item.value("vodId")}"
                    }
                    put(kind, target, item); count++
                }
            }
        }
        data.optJSONArray("liveSources")?.objects().orEmpty().take(5000).forEach { source ->
            val url = source.value("url")
            if (url.startsWith("http") && map("live").none { it.value("url") == url }) {
                val id = "ls" + java.util.UUID.randomUUID().toString().replace("-", "")
                put("live", id, json("id" to id, "name" to source.value("name"), "url" to url)); count++
            }
        }
        LISTS.forEach { kind -> data.optJSONArray(kind)?.let { a -> setList(kind, (0 until a.length()).map(a::optString).take(100)) } }
        data.optJSONObject("settings")?.let { o ->
            listOf("filterAdult", "autoplayNext", "skipAds", "danmakuOn").forEach { k ->
                if (o.has(k)) prefs.edit().putBoolean(k, o.optBoolean(k)).apply()
            }
        }
        return count
    }
    private fun save() { prefs.edit().putString("state", state.toString()).apply() }
    companion object {
        val MAPS = listOf("favorites", "watch", "live", "adMarks")
        val LISTS = listOf("searchHistory", "disabledSources")
    }
}

/** Same timestamp/tombstone wire contract as CurrentTV; equal timestamps favour deletion. */
internal fun mergeCtState(local: JSONObject, remote: JSONObject): JSONObject = JSONObject(local.toString()).apply {
    OpenCtStore.MAPS.forEach { kind ->
        val out = optJSONObject(kind) ?: JSONObject()
        val tombs = optJSONObject("__meta:$kind") ?: JSONObject()
        val remoteTombs = remote.optJSONObject("__meta:$kind") ?: JSONObject()
        remoteTombs.keys().forEach { k -> tombs.put(k, maxOf(tombs.optLong(k), remoteTombs.optLong(k))) }
        val incoming = remote.optJSONObject(kind) ?: JSONObject()
        incoming.keys().forEach { k ->
            val value = incoming.optJSONObject(k) ?: return@forEach
            if ((!tombs.has(k) || value.optLong("at") > tombs.optLong(k)) &&
                (out.optJSONObject(k) == null || value.optLong("at") > out.optJSONObject(k)!!.optLong("at"))) out.put(k, value)
        }
        out.keys().asSequence().toList().forEach { k ->
            if (tombs.has(k) && out.optJSONObject(k)!!.optLong("at") <= tombs.optLong(k)) out.remove(k)
            else if (tombs.has(k)) tombs.remove(k)
        }
        put(kind, out); put("__meta:$kind", tombs)
    }
    OpenCtStore.LISTS.forEach { kind ->
        val remoteAt = remote.optJSONObject("__meta:$kind")?.optLong("at") ?: 0L
        val localAt = optJSONObject("__meta:$kind")?.optLong("at") ?: 0L
        val incoming = remote.optJSONArray(kind)
        if (incoming != null && (remoteAt > localAt || (remoteAt == 0L && localAt == 0L && !has(kind)))) {
            put(kind, incoming); put("__meta:$kind", json("at" to remoteAt))
        }
    }
}

internal fun ctResume(record: JSONObject?, count: Int): Pair<Int, Long> {
    if (count <= 0 || record == null) return 0 to 0L
    val index = record.optInt("index").coerceIn(0, count - 1)
    val position = record.optLong("position").coerceAtLeast(0)
    val duration = record.optLong("duration")
    return if (duration > 0 && position.toDouble() / duration >= .95) ((index + 1).takeIf { it < count } ?: 0) to 0L
        else index to position * 1000
}
