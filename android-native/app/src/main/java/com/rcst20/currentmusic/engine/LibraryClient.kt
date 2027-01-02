package com.rcst20.currentmusic.engine

import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import org.json.JSONArray
import org.json.JSONObject

/** All private reads and writes remain bound to the session that opened the page. */
internal class LibraryClient(private val runtime: EngineRuntime, val revision: Long) {
    private suspend fun call(path: String, body: JSONObject? = null, method: String = if (body == null) "GET" else "POST",
        query: Map<String, String> = emptyMap()): JSONObject {
        val result = runtime.accountRequest(revision, "/library/v2/$path", body, method, query, null)
        if (method != "GET" && path != "favorites/status") runtime.libraryChanged()
        return result
    }
    suspend fun preferences(): Map<Provider, LibraryPreference> = parsePreferences(call("preferences"))
    suspend fun savePreferences(modes: Map<Provider, String>): Map<Provider, LibraryPreference> {
        require(modes.isNotEmpty() && modes.keys.all { it in listOf(Provider.NETEASE, Provider.KUGOU) } &&
            modes.values.all { it in listOf("auto", "native", "aggregate") })
        return parsePreferences(call("preferences", json("providers" to JSONObject(modes.mapKeys { it.key.wire })), "PUT"))
    }
    suspend fun playlists(platform: Provider, source: String, offset: Int): Page<CloudPlaylist> {
        val result = call("playlists", query = libraryTarget(platform, source) + libraryPage(offset))
        return Page(result.optJSONArray("items")?.objects().orEmpty().mapNotNull(::parseLibraryPlaylist), libraryNext(result, offset))
    }
    // Only visible items without a usable cover request a short preview. Keep both
    // positive and empty results in this account-bound client, never in global state.
    private val previews = android.util.LruCache<String, String>(128)
    private val previewSlots = Semaphore(2)
    suspend fun previewArtwork(playlist: CloudPlaylist, revisionKey: Int): String {
        if (playlist.sharedView || playlist.trackCount == 0) return ""
        val key = "${playlist.id}:${playlist.version}:${playlist.trackCount}:$revisionKey"
        return previewSlots.withPermit {
            previews.get(key)?.let { return@withPermit it }
            val response = call("playlists/${playlist.id}", query = mapOf("offset" to "0", "limit" to "6"))
            val resource = response.optJSONObject("resource")?.let(::playlistArtwork).orEmpty()
            val url = resource.takeIf { it.isNotEmpty() && it != playlist.cover }
                ?: response.optJSONArray("tracks")?.objects().orEmpty().firstNotNullOfOrNull { row ->
                    playlistArtwork(row).takeIf { it.isNotBlank() && it != playlist.cover }
                }.orEmpty()
            previews.put(key, url)
            url
        }
    }

    suspend fun favorites(platform: Provider, source: String, offset: Int): Page<Track> {
        val result = call("favorites", query = libraryTarget(platform, source) + libraryPage(offset))
        val tracks = result.optJSONArray("items")?.objects().orEmpty().mapNotNull { row ->
            Provider.fromWire(row.value("provider"))?.let { EngineApi.parseTrack(it, row) }
        }
        return Page(tracks, libraryNext(result, offset))
    }
    suspend fun detail(playlist: CloudPlaylist, offset: Int = 0): CloudPlaylistDetail {
        require(Regex("(aggregate|netease|kugou):[1-9][0-9]{0,18}").matches(playlist.id))
        return if (playlist.sharedView) runtime.sharedPlaylistDetail(playlist.id.substringAfter(':'), offset)
        else parseLibraryDetail(call("playlists/${playlist.id}", query = libraryPage(offset)), offset = offset)
    }
    suspend fun allTracks(playlist: CloudPlaylist): CloudPlaylistDetail {
        var offset = 0
        var resource: CloudPlaylist? = null
        val tracks = mutableListOf<Track>()
        do {
            val page = detail(playlist, offset)
            if (page.unrecognizedTracks) throw ApiError(400, "unsupported_track", null, "歌单包含当前客户端无法识别的曲目，不能提交不完整曲序")
            if (resource != null && resource.version != page.playlist.version)
                throw ApiError(409, "revision_conflict", null, "歌单已在其他设备更新，请重新读取")
            resource = page.playlist
            tracks += page.tracks.items
            if (tracks.size > 10_000) throw ApiError(400, "playlist_limit", null, "歌单超过完整操作的 10000 首上限")
            val next = page.tracks.next
            if (next != null && (next <= offset || next > 10_000))
                throw ApiError(502, "playlist_page", null, "服务返回的分页不完整，请刷新后重试")
            offset = next ?: -1
        } while (offset >= 0)
        val result = requireNotNull(resource)
        if (tracks.distinctBy { it.key }.size != tracks.size || (result.trackCount != null && result.trackCount != tracks.size))
            throw ApiError(409, "revision_conflict", null, "歌单曲目数量或版本已变化，请重新读取完整歌单")
        return CloudPlaylistDetail(result, Page(tracks, null))
    }
    suspend fun create(platform: Provider, source: String, name: String): CloudPlaylist =
        libraryResource(call("playlists", json("name" to name), query = libraryTarget(platform, source)))

    suspend fun edit(playlist: CloudPlaylist, name: String, description: String) =
        requireNotNull(write(playlist, "", "PUT", json("name" to name.trim(), "description" to description.trim())))
    suspend fun share(playlist: CloudPlaylist, enabled: Boolean): CloudPlaylist {
        require(playlist.aggregate)
        return requireNotNull(write(playlist, "", "PUT", json("shared" to enabled)))
    }
    suspend fun delete(playlist: CloudPlaylist) { write(playlist, "", "DELETE", json()) }
    suspend fun remove(playlist: CloudPlaylist, tracks: List<Track>): CloudPlaylist {
        require(tracks.size in 1..50)
        return requireNotNull(write(playlist, "/tracks", "DELETE", json("tracks" to libraryReferences(tracks))))
    }
    suspend fun order(playlist: CloudPlaylist, tracks: List<Track>): CloudPlaylist {
        require(tracks.size <= 10_000 && tracks.distinctBy { it.key }.size == tracks.size)
        return requireNotNull(write(playlist, "/order", "PUT", json("tracks" to libraryReferences(tracks))))
    }
    suspend fun add(playlist: CloudPlaylist, track: Track): CloudPlaylist {
        val latest = detail(playlist).playlist
        if (!latest.aggregate && track.provider.wire != latest.id.substringBefore(':'))
            throw ApiError(400, "wrong_platform", null, "平台歌单只接收本平台歌曲，请改用流声聚合歌单")
        return requireNotNull(write(latest, "/tracks", "POST", json("tracks" to libraryReferences(listOf(track)))))
    }
    private suspend fun write(playlist: CloudPlaylist, suffix: String, method: String, body: JSONObject): CloudPlaylist? {
        if (!playlist.canEdit) throw ApiError(403, "not_editable", null, "此歌单只读，不能修改")
        if (playlist.aggregate) body.put("version", playlist.version)
        val result = call("playlists/${playlist.id}$suffix", body, method)
        return if (method == "DELETE" && suffix.isEmpty()) null else libraryResource(result)
    }
    suspend fun favorite(track: Track, source: String): FavoriteSelection {
        require(track.provider in listOf(Provider.NETEASE, Provider.KUGOU))
        val preference = preferences()[track.provider] ?: throw ApiError(502, "preferences", null, "服务未返回来源偏好")
        val actual = if (source in listOf("native", "aggregate")) source else preference.source
        val result = call("favorites/status", json("tracks" to libraryReferences(listOf(track))),
            query = libraryTarget(track.provider, actual))
        val rows = result.optJSONArray("selected") ?: throw ApiError(502, "favorite_status", null, "服务未确认红心状态")
        val selected = rows.objects().any {
            it.value("provider") == track.provider.wire && it.value("id") == track.id
        }
        val writable = actual == "aggregate" || (preference.source == actual && preference.writable) ||
            (track.provider == Provider.NETEASE && preference.binding == "bound")
        return FavoriteSelection(selected, actual, writable)
    }
    suspend fun setFavorite(track: Track, state: FavoriteSelection) {
        if (!state.writable) throw ApiError(403, "not_editable", null, "当前收藏来源只读，可在来源设置中改用流声聚合")
        call("favorites", json("selected" to !state.selected, "track" to libraryReference(track)), "PUT",
            libraryTarget(track.provider, state.source))
    }
    suspend fun importPlaylist(url: String, requestId: String): ImportedPlaylist {
        runtime.requireAccountRevision(revision)
        val result = runtime.importPlaylist(url, requestId)
        runtime.requireAccountRevision(revision)
        return result
    }
    suspend fun importSources(provider: Provider, offset: Int): Page<ImportSourcePlaylist> {
        runtime.requireAccountRevision(revision)
        val result = runtime.importSources(provider, offset)
        runtime.requireAccountRevision(revision)
        return result
    }
    suspend fun importPlaylistBySource(sourceId: String, requestId: String): ImportedPlaylist {
        runtime.requireAccountRevision(revision)
        val result = runtime.importPlaylistBySource(sourceId, requestId)
        runtime.requireAccountRevision(revision)
        return result
    }
}

internal data class FavoriteSelection(val selected: Boolean, val source: String, val writable: Boolean)
private fun parsePreferences(data: JSONObject): Map<Provider, LibraryPreference> =
    listOf(Provider.NETEASE, Provider.KUGOU).associateWith { provider ->
        val row = data.optJSONObject("providers")?.optJSONObject(provider.wire)
            ?: throw ApiError(502, "preferences", null, "服务未返回完整来源偏好")
        if (row.value("mode") !in listOf("auto", "native", "aggregate") || row.value("source") !in listOf("native", "aggregate"))
            throw ApiError(502, "preferences", null, "服务返回了未知的来源偏好")
        LibraryPreference(row.value("source"), row.value("binding"), row.optBoolean("writable"), row.value("mode"))
    }
internal fun parseLibraryPlaylist(row: JSONObject): CloudPlaylist? {
    val id = row.value("id")
    if (!Regex("(aggregate|netease|kugou):[1-9][0-9]{0,18}").matches(id)) return null
    return CloudPlaylist(id, row.value("name").ifBlank { "未命名歌单" }, playlistArtwork(row),
        row.optInt("version", -1).takeIf { it > 0 }, row.value("description"), row.optInt("trackCount", -1).takeIf { it >= 0 },
        row.optBoolean("editable"), row.optBoolean("shared"), row.optBoolean("liked"))
}
private fun libraryResource(data: JSONObject): CloudPlaylist = data.optJSONObject("resource")?.let(::parseLibraryPlaylist)
    ?: throw ApiError(502, "playlist", null, "服务未确认歌单资料，请刷新列表检查操作结果")
internal fun parseLibraryDetail(data: JSONObject, shared: Boolean = false, offset: Int = 0): CloudPlaylistDetail {
    val resource = libraryResource(data).let { if (shared) it.copy(editable = false, sharedView = true) else it }
    val array = data.optJSONArray("tracks")
        ?: throw ApiError(502, "playlist", null, "服务未返回完整的歌单曲目数据")
    val raw = array.objects()
    val tracks = raw.mapNotNull { row -> Provider.fromWire(row.value("provider"))?.let { EngineApi.parseTrack(it, row) } }
    return CloudPlaylistDetail(resource, Page(tracks, libraryNext(data, offset)), tracks.size != array.length())
}
private fun libraryNext(data: JSONObject, offset: Int): Int? {
    if (!data.has("nextOffset")) throw ApiError(502, "playlist_page", null, "服务未确认歌单分页状态")
    if (data.isNull("nextOffset")) return null
    val next = data.optInt("nextOffset", -1)
    if (next <= offset || next !in 0..10_000) throw ApiError(502, "playlist_page", null, "歌单分页返回异常，请重新读取")
    return next
}
internal fun libraryPage(offset: Int) = mapOf("offset" to "$offset", "limit" to "50")
private fun libraryTarget(platform: Provider, source: String): Map<String, String> = buildMap {
    put("platform", platform.wire)
    if (source in listOf("native", "aggregate")) put("source", source)
}
private fun libraryReference(track: Track) = json("provider" to track.provider.wire, "id" to track.id)
private fun libraryReferences(tracks: List<Track>) = JSONArray().apply { tracks.forEach { put(libraryReference(it)) } }
internal fun sharedPlaylistUrl(playlist: CloudPlaylist): String = "https://music.20110208.xyz/app/#/library/shared/${playlist.id.substringAfter(':')}"
internal fun sharedPlaylistId(input: String): String? {
    val raw = input.trim()
    val id = if (raw.all(Char::isDigit)) raw else {
        val url = raw.toHttpUrlOrNull() ?: return null
        if (!url.isHttps || url.host != "music.20110208.xyz" || url.port != 443 || url.username.isNotBlank() || url.password.isNotBlank() ||
            url.encodedPath !in listOf("/app", "/app/")) return null
        Regex("/library/shared/([1-9][0-9]{0,18})").matchEntire(url.fragment.orEmpty())?.groupValues?.get(1) ?: return null
    }
    return id.takeIf { Regex("[1-9][0-9]{0,18}").matches(it) && (it.toLongOrNull() ?: 0) > 0 }
}
