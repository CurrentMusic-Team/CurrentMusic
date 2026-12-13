package com.rcst20.currentmusic.engine

import org.json.JSONObject

internal data class PlaylistSnapshot(
    val entry: CatalogEntry, val creator: String, val ids: List<String>, val total: Int,
    val saves: Int
)

internal data class MusicVideo(val title: String, val artist: String, val description: String, val cover: String)

/** A single account revision owns each catalogue screen, including its pending pages. */
internal class MusicCatalog(private val runtime: EngineRuntime, private val revision: Long) {
    private suspend fun read(path: String, vararg args: Pair<String, String>): JSONObject {
        val data = runtime.optionalAccountRequest(revision, "/ncm/$path", mapOf(*args))
        if (runtime.account.value.revision != revision) throw ApiError(401, "stale_session", null, "账号已切换")
        if (data.optInt("code", 200) !in listOf(0, 200))
            throw ApiError(502, "catalog", null, "网易云暂未返回内容，请重试")
        return data
    }

    private fun JSONObject.rows(key: String) = optJSONArray(key)?.objects().orEmpty()
    private fun String.secure() = if (startsWith("http://")) "https://" + removePrefix("http://") else this

    suspend fun tags(tab: String): List<String> {
        val names = when (tab) {
            "分类" -> read("playlist/catlist").rows("sub")
            "热门" -> read("playlist/hot").rows("tags")
            "精品" -> read("playlist/highquality/tags").rows("tags")
            else -> emptyList()
        }
        return (listOf("全部") + names.map { it.value("name") }.filter { it.isNotBlank() }).distinct()
    }

    suspend fun directory(tab: String, tag: String, offset: Int): Page<CatalogEntry> {
        val result = when (tab) {
            "收藏" -> read("playlist/mylike", "limit" to "50", "time" to "0")
            "精品" -> read("top/playlist/highquality", "cat" to tag, "limit" to "50")
            else -> read("playlist/category/list", "cat" to tag, "limit" to "30", "offset" to "$offset")
        }
        val rows = result.rows("playlists").ifEmpty { result.rows("data") }
            .ifEmpty { result.optJSONObject("data")?.rows("playlists").orEmpty() }
            .map { it.optJSONObject("playlist") ?: it }
        val entries = rows.mapNotNull { row ->
            val id = row.value("id")
            if (!Provider.NETEASE.idPattern.matches(id) || row.value("name").isBlank()) null
            else CatalogEntry(Provider.NETEASE, Category.PLAYLIST, id, row.value("name"),
                playlistArtwork(row),
                "${row.optInt("trackCount")} 首 · ${row.optLong("playCount")} 次播放")
        }
        val more = tab !in setOf("精品", "收藏") && rows.isNotEmpty() && result.optBoolean("more", rows.size == 30)
        return Page(entries, if (more) offset + rows.size else null)
    }

    suspend fun snapshot(entry: CatalogEntry): PlaylistSnapshot {
        val source = read("playlist/detail", "id" to entry.id).optJSONObject("playlist")
            ?: throw ApiError(502, "playlist", null, "歌单暂不可用")
        val ids = source.rows("trackIds").ifEmpty { source.rows("tracks") }
            .map { it.value("id") }.filter(Provider.NETEASE.idPattern::matches).distinct()
        val creator = source.optJSONObject("creator")?.value("nickname").orEmpty()
        return PlaylistSnapshot(entry.copy(
            name = source.value("name").ifBlank { entry.name },
            description = source.value("description").ifBlank { entry.description },
            artwork = playlistArtwork(source).ifBlank { artworkUrl(entry.artwork) }
        ), creator, ids, source.optInt("trackCount", ids.size), source.optInt("subscribedCount"))
    }

    suspend fun songs(snapshot: PlaylistSnapshot, offset: Int): Page<Track> {
        // Resolve a stable ID snapshot in the playlist order, even if song/detail reorders its response.
        val ids = snapshot.ids.subList(offset, minOf(offset + 100, snapshot.ids.size))
        if (ids.isEmpty()) return Page(emptyList(), null)
        val songs = read("song/detail", "ids" to ids.joinToString(",")).rows("songs")
            .mapNotNull { EngineApi.parseTrack(Provider.NETEASE, it) }.associateBy { it.id }
        return Page(ids.mapNotNull { songs[it] }, (offset + ids.size).takeIf { it < snapshot.ids.size })
    }

    suspend fun collected(entry: CatalogEntry, enabled: Boolean? = null): Boolean {
        require(Provider.NETEASE.idPattern.matches(entry.id))
        val query = mapOf("type" to "playlist", "id" to entry.id)
        val body = enabled?.let { json("type" to "playlist", "id" to entry.id, "collected" to it,
            "name" to entry.name, "pic" to entry.artwork, "confirm" to 1) }
        val data = runtime.accountRequest(revision, "/ncmbind/collection", body,
            if (body == null) "GET" else "POST", if (body == null) query else emptyMap(), null)
        return data.opt("collected") as? Boolean
            ?: throw ApiError(502, "subscribe", null, "未确认收藏状态，请刷新后重试")
    }

    suspend fun video(id: String): MusicVideo {
        val item = read("mv/detail", "mvid" to id).optJSONObject("data")
            ?: throw ApiError(404, "mv", null, "暂无 MV 详情")
        return MusicVideo(item.value("name"), item.value("artistName"), item.value("desc"), item.value("cover").secure())
    }

    suspend fun videoUrl(id: String): String {
        val url = read("mv/url", "id" to id, "r" to "1080").optJSONObject("data")?.value("url").orEmpty().secure()
        val uri = android.net.Uri.parse(url)
        if (uri.scheme != "https" || uri.host.isNullOrBlank() || uri.userInfo != null)
            throw ApiError(404, "mv_url", null, "MV 暂无可播放地址")
        return url
    }
}
