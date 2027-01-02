package com.rcst20.currentmusic.engine

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.withTimeoutOrNull
import org.json.JSONArray
import org.json.JSONObject

internal enum class Category(val label: String, val wire: String) {
    SONG("单曲", "song"), ARTIST("歌手", "artist"), ALBUM("专辑", "album"), PLAYLIST("歌单", "playlist");
    val collection: String get() = wire + "s"
}

internal data class CatalogEntry(
    val provider: Provider,
    val category: Category,
    val id: String,
    val name: String,
    val artwork: String,
    val description: String
)

internal data class Page<T>(val items: List<T>, val next: Int?)
internal data class HomeContent(
    val daily: List<Track> = emptyList(),
    val forYou: List<Track> = emptyList(),
    val recent: List<Track> = emptyList(),
    val playlists: List<CatalogEntry> = emptyList()
)
internal data class DiscoverContent(val keywords: List<String>, val charts: List<CatalogEntry>)
internal data class DiscoverySection(val tracks: List<Track> = emptyList(), val entries: List<CatalogEntry> = emptyList())
internal data class CloudPlaylist(
    val id: String, val name: String, val cover: String, val version: Int?, val description: String,
    val trackCount: Int? = null, val editable: Boolean = false, val shared: Boolean = false,
    val liked: Boolean = false, val sharedView: Boolean = false
) {
    val aggregate: Boolean get() = id.startsWith("aggregate:")
    val canEdit: Boolean get() = editable && !sharedView && !liked && (!aggregate || (version ?: 0) > 0)
    val sourceLabel: String get() = when (id.substringBefore(':')) {
        "netease" -> Provider.NETEASE.label
        "kugou" -> Provider.KUGOU.label
        else -> "流声聚合"
    }
}
internal data class LibraryPreference(val source: String, val binding: String, val writable: Boolean, val mode: String = "auto")
internal data class ImportedPlaylist(val playlist: CloudPlaylist, val skippedCount: Int)
internal data class CloudPlaylistDetail(val playlist: CloudPlaylist, val tracks: Page<Track>, val unrecognizedTracks: Boolean = false)
internal data class CommunityPost(
    val id: Long, val title: String, val body: String, val author: String, val likes: Int, val comments: Int
)
internal data class LyricWord(val start: Long, val end: Long, val text: String)
internal data class LyricLine(val start: Long, val text: String, val translation: String,
    val romanization: String = "", val words: List<LyricWord> = emptyList(), val estimated: Boolean = false)
internal data class LyricDocument(
    val lines: List<LyricLine> = emptyList(),
    val source: String = "none",
    val wordLevel: Boolean = false,
    val instrumental: Boolean = false,
    val notice: String = "",
    val hasTimestamps: Boolean = true,
    val attribution: String = "",
    val status: String = "",
    val retryable: Boolean = false,
    val crossMatched: Boolean = false,
    val queryTitle: String = "",
    val queryArtist: String = ""
)
internal data class DeviceSession(val id: String, val name: String, val current: Boolean)
internal data class PlatformConnection(
    val enabled: Boolean,
    val bound: Boolean,
    val name: String,
    val avatar: String = "",
    val uid: String = ""
)
internal data class NcmQrCode(val key: String, val imageBase64: String)
internal data class NcmQrStatus(val code: Int, val nickname: String, val message: String)
internal data class NcmSyncReport(val imported: Int, val tracks: Int, val pending: Int, val failed: Int)
internal data class NcmLiveStatus(val live: Boolean, val message: String)
internal data class ImportSourcePlaylist(val sourceId: String, val name: String, val artwork: String, val trackCount: Int?)

internal class BrowseApi(private val api: EngineApi) {
    suspend fun home(provider: Provider, token: String?): HomeContent = when (provider) {
        Provider.NETEASE -> {
            val boot = optional { api.request("/bootstrap", token = token) }
            val daily = boot?.optJSONObject("daily") ?: optional { api.request("/daily", token = token) }
            val list = optional { api.request("/ncm/personalized", mapOf("limit" to "12")) }
            if (daily == null && list == null) throw ApiError(502, "home", null, "首页内容暂不可用")
            HomeContent(
                tracks(provider, daily?.rows("daily")), tracks(provider, daily?.rows("forYou")),
                tracks(provider, boot?.optJSONObject("recent")?.rows("songs")),
                entries(provider, Category.PLAYLIST, list?.rows("result"))
            )
        }
        Provider.KUGOU -> {
            val daily = if (token != null) optional { kugou("discover.recommendations", token = token) } else null
            val recent = if (token != null) optional { kugou("history.recent", json("limit" to 12), token) } else null
            val new = optional { kugou("discover.new.songs", json("limit" to 12)) }
            val playlists = optional { kugou("discover.playlists") }
            if (daily == null && new == null && playlists == null) throw ApiError(502, "home", null, "首页内容暂不可用")
            HomeContent(tracks(provider, daily?.rows("items")), tracks(provider, new?.rows("items")),
                tracks(provider, recent?.rows("items")), entries(provider, Category.PLAYLIST, playlists?.rows("items")))
        }
        Provider.QQ -> {
            val newSongs = optional { api.request("/qqmusic/native/recommend/new-songs") }
            val playlists = optional { api.request("/qqmusic/native/recommend/playlists", mapOf("limit" to "12")) }
            val qqPlaylists = playlists?.rows("playlists").orEmpty().mapNotNull { row ->
                val id = row.value("tid").ifBlank { row.value("dissid") }.ifBlank { row.value("disstid") }.ifBlank { row.value("id") }
                val name = row.value("title").ifBlank { row.value("dissname") }.ifBlank { row.value("name") }
                if (!id.matches(Regex("[A-Za-z0-9]{1,64}")) || name.isBlank()) null
                else CatalogEntry(
                    Provider.QQ, Category.PLAYLIST, id, name,
                    httpsArtwork(row.value("picurl").ifBlank { row.value("logo") }.ifBlank { artwork(row) }),
                    cleanQqHtml(row.value("desc"))
                )
            }.distinctBy { it.id }
            HomeContent(
                forYou = tracks(Provider.QQ, newSongs?.rows("songs")),
                playlists = qqPlaylists
            )
        }
        Provider.BILIBILI, Provider.YTMUSIC -> HomeContent()
    }

    suspend fun discover(provider: Provider): DiscoverContent = when (provider) {
        Provider.NETEASE -> {
            val hot = optional { api.request("/ncm/search/hot/detail") }
            val chars = optional { api.request("/ncm/toplist") }
            if (hot == null && chars == null) throw ApiError(502, "discover", null, "发现内容暂不可用")
            DiscoverContent(hot?.rows("data").orEmpty().map { it.value("searchWord") }.filter(String::isNotBlank),
                entries(provider, Category.PLAYLIST, chars?.rows("list")))
        }
        Provider.KUGOU -> {
            val hot = optional { kugou("discover.hot") }
            val chars = optional { kugou("discover.charts") }
            if (hot == null && chars == null) throw ApiError(502, "discover", null, "发现内容暂不可用")
            DiscoverContent(hot?.words().orEmpty(), entries(provider, Category.PLAYLIST, chars?.rows("items")))
        }
        Provider.QQ -> {
            val hot = optional { api.request("/qqmusic/native/search/hot") }
            val charts = optional { api.request("/qqmusic/native/recommend/toplists") }
            val keywords = hot?.rows("hotkeys").orEmpty()
                .map { it.value("keyword").ifBlank { it.value("title") }.trim() }
                .filter(String::isNotBlank).distinct()
            val toplists = charts?.rows("groups").orEmpty().flatMap { group ->
                group.rows("toplists").mapNotNull { row ->
                    val id = row.value("id").trim()
                    val name = row.value("title").ifBlank { row.value("name") }.trim()
                    if (!id.matches(Regex("[0-9]{1,16}")) || name.isBlank()) null
                    else CatalogEntry(
                        Provider.QQ, Category.PLAYLIST, "toplist:$id", name,
                        httpsArtwork(artwork(row)),
                        cleanQqHtml(row.value("intro"))
                    )
                }
            }.distinctBy { it.id }
            DiscoverContent(keywords, toplists)
        }
        Provider.BILIBILI, Provider.YTMUSIC -> DiscoverContent(emptyList(), emptyList())
    }

    /** One discover shelf. Keys mirror the web client sections; unknown keys or platforms return an empty shelf. */
    suspend fun discoverSection(provider: Provider, key: String): DiscoverySection {
        if (key == "charts") return DiscoverySection(entries = discover(provider).charts)
        if (provider == Provider.KUGOU) {
            val category = if (key == "artists") Category.ARTIST else Category.PLAYLIST
            val operation = when (key) {
                "new" -> "discover.new.songs"
                "artists" -> "discover.artists"
                else -> "discover.playlists"
            }
            val result = kugou(operation, json("limit" to 12))
            return if (key == "new") DiscoverySection(tracks = tracks(provider, result.rows("items")))
            else DiscoverySection(entries = entries(provider, category, result.rows("items")))
        }
        if (provider == Provider.QQ) {
            val content = home(provider, null)
            return if (key == "new") DiscoverySection(tracks = content.forYou) else DiscoverySection(entries = content.playlists)
        }
        if (provider != Provider.NETEASE) return DiscoverySection()
        val path = when (key) {
            "banner" -> "/banner"
            "new" -> "/personalized/newsong"
            "playlists" -> "/personalized"
            "private" -> "/personalized/privatecontent"
            "styles" -> "/style/list"
            "premium" -> "/top/playlist/highquality"
            "albums" -> "/top/album"
            "mv" -> "/top/mv"
            "artists" -> "/toplist/artist"
            else -> return DiscoverySection()
        }
        val result = api.request("/ncm$path", mapOf("limit" to "12"))
        return when (key) {
            "new" -> DiscoverySection(tracks = tracks(provider, result.rows("result").map { it.optJSONObject("song") ?: it }))
            "playlists" -> DiscoverySection(entries = entries(provider, Category.PLAYLIST, result.rows("result")))
            "premium" -> DiscoverySection(entries = entries(provider, Category.PLAYLIST, result.rows("playlists")))
            "albums" -> DiscoverySection(entries = entries(provider, Category.ALBUM,
                result.rows("weekData").ifEmpty { result.rows("monthData") }.take(12)))
            "artists" -> DiscoverySection(entries = entries(provider, Category.ARTIST,
                result.optJSONObject("list")?.rows("artists")?.take(12)))
            "styles" -> DiscoverySection(entries = result.rows("data").filter { it.optInt("level", 1) == 1 }.take(18)
                .mapNotNull { row ->
                    val id = row.value("tagId")
                    val name = row.value("tagName")
                    if (!id.matches(Regex("[1-9][0-9]{0,18}")) || name.isBlank()) null
                    else CatalogEntry(provider, Category.PLAYLIST, "style:$id", name, "", "曲风精选")
                })
            "banner" -> DiscoverySection(entries = result.rows("banners").mapNotNull { row ->
                val kind = when (row.optInt("targetType")) {
                    1 -> Category.SONG
                    10 -> Category.ALBUM
                    1000 -> Category.PLAYLIST
                    else -> null
                }
                val id = row.value("targetId")
                if (kind == null || !Provider.NETEASE.idPattern.matches(id)) null
                else CatalogEntry(provider, kind, id, row.value("typeTitle").ifBlank { "精选推荐" },
                    httpsArtwork(row.value("imageUrl")), "网易云音乐")
            }.distinctBy { it.category to it.id })
            // Only the private-content shelf lacks a stable detail route.
            "private", "mv" -> DiscoverySection(entries = result.rows(if (key == "mv") "data" else "result")
                .mapNotNull { row ->
                    val id = row.value("id")
                    val name = row.value("name").ifBlank { row.value("title") }
                    if (!id.matches(Regex("[1-9][0-9]{0,18}")) || name.isBlank()) null
                    else CatalogEntry(provider, Category.PLAYLIST, if (key == "mv") "mv:$id" else "display:$key:$id", name,
                        httpsArtwork(row.value("sPicUrl").ifBlank { row.value("picUrl") }.ifBlank { row.value("cover") }),
                        row.value("copywriter").ifBlank { row.value("artistName") })
                }.distinctBy { it.id })
            else -> DiscoverySection()
        }
    }

    /** NetEase chart groups for the discover shelf tabs: all charts first, then the server's grouped lists. */
    suspend fun chartTabs(): List<Pair<String, List<CatalogEntry>>> {
        val all = optional { api.request("/ncm/toplist") }?.rows("list").orEmpty()
        val groups = optional { api.request("/ncm/toplist/detail/v2") }?.rows("data").orEmpty()
        val tabs = mutableListOf<Pair<String, List<CatalogEntry>>>()
        val allEntries = entries(Provider.NETEASE, Category.PLAYLIST, all)
        if (allEntries.isNotEmpty()) tabs += "全部榜单" to allEntries
        groups.forEach { group ->
            val name = group.value("name")
            val list = entries(Provider.NETEASE, Category.PLAYLIST, group.rows("list"))
            if (name.isNotBlank() && list.isNotEmpty()) tabs += name to list
        }
        if (tabs.isEmpty()) throw ApiError(502, "charts", null, "榜单暂不可用")
        return tabs
    }

    suspend fun suggestions(provider: Provider, input: String): List<String> = when (provider) {
        Provider.NETEASE -> api.request("/ncm/search/suggest", mapOf("keywords" to input, "type" to "mobile"))
            .optJSONObject("result")?.rows("allMatch").orEmpty().map { it.value("keyword") }.filter(String::isNotBlank)
        Provider.KUGOU -> kugou("discover.suggest", json("query" to input)).words()
        Provider.QQ -> api.request("/qqmusic/native/search/suggest", mapOf("keyword" to input)).words("suggestions")
        Provider.YTMUSIC -> ytmusic("discover.suggest", json("query" to input)).words()
        Provider.BILIBILI -> emptyList()
    }

    suspend fun search(provider: Provider, kind: Category, query: String, offset: Int): Page<CatalogEntry> {
        val args = mapOf("keywords" to query, "type" to kind.wire, "offset" to "$offset", "limit" to "24")
        val result = when (provider) {
            Provider.NETEASE -> api.request("/ncm/search", args)
            Provider.QQ -> api.request("/qqmusic/search", args)
            Provider.KUGOU -> kugou("catalog.search", json("query" to query, "kind" to kind.wire, "offset" to offset, "limit" to 24))
            Provider.YTMUSIC -> ytmusic("catalog.search", json("query" to query, "kind" to kind.wire, "offset" to offset, "limit" to 24))
            Provider.BILIBILI -> return Page(emptyList(), null)
        }
        val rows = result.rows(kind.collection).ifEmpty { result.rows("items") }
        val next = result.next(offset) ?: (offset + rows.size).takeIf {
            rows.isNotEmpty() && it <= 1000 && result.optJSONObject("hasMore")?.optBoolean(kind.wire) == true
        }
        return Page(entries(provider, kind, rows), next)
    }

    suspend fun detail(entry: CatalogEntry, offset: Int): Page<Track> {
        if (entry.provider == Provider.KUGOU && entry.id.startsWith("podcast:")) {
            return kugouPodcastEpisodes(entry.id.removePrefix("podcast:"), offset)
        }
        if (entry.provider == Provider.NETEASE && entry.category == Category.SONG) {
            val result = api.request("/ncm/song/detail", mapOf("ids" to entry.id))
            return Page(tracks(entry.provider, result.rows("songs")), null)
        }
        if (entry.provider == Provider.NETEASE && entry.id.startsWith("style:")) {
            val tag = entry.id.removePrefix("style:")
            // The gateway echoes the requested cursor, so paging advances by the returned page size.
            val data = api.request("/ncm/style/song", mapOf("tagId" to tag, "size" to "50", "cursor" to "$offset"))
                .optJSONObject("data") ?: return Page(emptyList(), null)
            val found = tracks(entry.provider, data.rows("songs"))
            val more = data.optJSONObject("page")?.optBoolean("more") == true
            return Page(found, if (more && found.isNotEmpty() && offset < 5000) offset + found.size else null)
        }
        if (entry.provider == Provider.QQ && entry.id.startsWith("toplist:")) {
            val toplistId = entry.id.removePrefix("toplist:")
            val result = api.request("/qqmusic/native/recommend/toplist",
                mapOf("id" to toplistId, "offset" to "$offset", "limit" to "50"))
            val found = tracks(Provider.QQ, result.rows("songs"))
            val next = if (result.optBoolean("more") && found.isNotEmpty()) offset + found.size else null
            return Page(found, next)
        }
        val route = entry.category.wire
        val args = mapOf("id" to entry.id, "offset" to "$offset", "limit" to "50")
        val result = when (entry.provider) {
            Provider.NETEASE -> api.request("/ncm/$route", args)
            Provider.QQ -> api.request("/qqmusic/$route", args)
            Provider.KUGOU -> kugou("catalog.$route", json("id" to entry.id, "offset" to offset, "limit" to 50))
            Provider.YTMUSIC -> ytmusic("catalog.$route", json("id" to entry.id, "offset" to offset, "limit" to 50))
            Provider.BILIBILI -> return Page(emptyList(), null)
        }
        return Page(tracks(entry.provider, result.rows("tracks").ifEmpty { result.rows("songs") }), result.next(offset))
    }

    suspend fun community(offset: Int, token: String?): Page<CommunityPost> {
        val data = api.request("/posts", mapOf("offset" to "$offset", "limit" to "20"), token = token)
        val rows = data.rows("posts")
        val posts = rows.mapNotNull { row ->
            val id = row.optLong("id")
            if (id <= 0) null else CommunityPost(id, row.value("title"), row.value("content"),
                row.optJSONObject("author")?.value("nickname").orEmpty().ifBlank { "流声用户" },
                row.optInt("likeCount").coerceAtLeast(0), row.optInt("commentCount").coerceAtLeast(0))
        }
        return Page(posts, (offset + rows.size).takeIf { rows.isNotEmpty() && it < data.optInt("total") })
    }

    suspend fun lyrics(
        track: Track,
        title: String = "",
        artist: String = "",
        priority: LyricPriorityMode = LyricPriorityMode.AUTO_VERBATIM
    ): LyricDocument {
        val id = mapOf("id" to track.id)
        return when (track.provider) {
            Provider.NETEASE -> {
                val primary = if (priority == LyricPriorityMode.AUTO_VERBATIM) {
                    try {
                        parseLyrics(api.request("/ncm/lyric", id + ("strategy" to "auto")))
                    } catch (error: ApiError) {
                        if (error.status == 0 || error.status >= 500) {
                            parseLyrics(api.request("/ncm/lyric", id + ("strategy" to "official-first")))
                        } else throw error
                    }
                } else {
                    val off = parseLyrics(api.request("/ncm/lyric", id + ("strategy" to "official-first")))
                    if (off.wordLevel || off.instrumental) off
                    else {
                        val autoDoc = withTimeoutOrNull(5000L) {
                            optional { parseLyrics(api.request("/ncm/lyric", id + ("strategy" to "auto"))) }
                        }
                        if (autoDoc != null && autoDoc.wordLevel) {
                            mergeCrossLyricsWithBase(autoDoc, off).copy(crossMatched = false)
                        } else off
                    }
                }
                if (primary.wordLevel || primary.instrumental) primary
                else findKugouVerbatim(track.title, track.artist, track.durationMs, primary) ?: primary
            }
            Provider.QQ -> {
                val base = parseLyrics(api.request("/qqmusic/lyric", id))
                if (base.wordLevel || base.instrumental) base
                else findNeteaseVerbatim(track.title, track.artist, track.durationMs, base)
                    ?: findKugouVerbatim(track.title, track.artist, track.durationMs, base)
                    ?: base
            }
            Provider.KUGOU -> {
                val base = parseLyrics(kugou("track.lyrics", json("id" to track.id)))
                if (base.wordLevel || base.instrumental) base
                else findNeteaseVerbatim(track.title, track.artist, track.durationMs, base) ?: base
            }
            Provider.YTMUSIC -> {
                val base = parseLyrics(ytmusic("track.lyrics", json("id" to track.id)))
                if (base.instrumental) base
                else {
                    val ref = base.takeIf { it.lines.isNotEmpty() }
                    findNeteaseVerbatim(track.title, track.artist, track.durationMs, ref)
                        ?: findKugouVerbatim(track.title, track.artist, track.durationMs, ref)
                        ?: base
                }
            }
            Provider.BILIBILI -> {
                val base = parseLyrics(api.request("/bilibili/lyrics", buildMap {
                    put("id", track.id)
                    if (title.isNotBlank()) put("title", title.take(200))
                    if (artist.isNotBlank()) put("artist", artist.take(100))
                }))
                if (base.wordLevel || base.instrumental) base
                else {
                    val qTitle = title.ifBlank { base.queryTitle }.trim()
                    val qArtist = artist.ifBlank { base.queryArtist }.trim()
                    val ref = base.takeIf { it.lines.isNotEmpty() }
                    if (qTitle.isBlank()) base
                    else findKugouVerbatim(qTitle, qArtist, track.durationMs, ref)
                        ?: findNeteaseVerbatim(qTitle, qArtist, track.durationMs, ref)
                        ?: base
                }
            }
        }
    }

    private suspend fun findKugouVerbatim(
        queryTitle: String,
        queryArtist: String,
        durationMs: Long,
        base: LyricDocument?
    ): LyricDocument? {
        val cleanTitle = queryTitle.trim()
        if (cleanTitle.isBlank()) return null
        val primaryArtist = queryArtist.split(Regex("\\s*(?:/|,|、|&)\\s*")).firstOrNull { it.isNotBlank() }.orEmpty()
        val query = listOf(cleanTitle, primaryArtist).filter { it.isNotBlank() }.joinToString(" ").take(60)
        return withTimeoutOrNull(4500L) {
            val found = optional {
                kugou("catalog.search", json("query" to query, "kind" to "song", "offset" to 0, "limit" to 6))
            } ?: return@withTimeoutOrNull null
            val candidates = tracks(Provider.KUGOU, found.rows("items"))
                .mapNotNull { cand ->
                    val s = scoreCrossMatchTrack(cleanTitle, queryArtist, durationMs, cand)
                    if (s > 0.0) s to cand else null
                }
                .sortedByDescending { it.first }
                .take(2)
            for ((_, cand) in candidates) {
                val raw = optional { kugou("track.lyrics", json("id" to cand.id)) } ?: continue
                val doc = parseLyrics(raw, crossMatched = true)
                if (doc.wordLevel && verifyCrossLyricBody(base, doc)) {
                    return@withTimeoutOrNull mergeCrossLyricsWithBase(doc, base)
                }
            }
            null
        }
    }

    private suspend fun findNeteaseVerbatim(
        queryTitle: String,
        queryArtist: String,
        durationMs: Long,
        base: LyricDocument?
    ): LyricDocument? {
        val cleanTitle = queryTitle.trim()
        if (cleanTitle.isBlank()) return null
        val primaryArtist = queryArtist.split(Regex("\\s*(?:/|,|、|&)\\s*")).firstOrNull { it.isNotBlank() }.orEmpty()
        val query = listOf(cleanTitle, primaryArtist).filter { it.isNotBlank() }.joinToString(" ").take(60)
        return withTimeoutOrNull(4500L) {
            val found = optional {
                api.request("/ncm/search", mapOf("keywords" to query, "type" to "song", "offset" to "0", "limit" to "6"))
            } ?: return@withTimeoutOrNull null
            val candidates = tracks(Provider.NETEASE, found.rows("songs"))
                .mapNotNull { cand ->
                    val s = scoreCrossMatchTrack(cleanTitle, queryArtist, durationMs, cand)
                    if (s > 0.0) s to cand else null
                }
                .sortedByDescending { it.first }
                .take(2)
            for ((_, cand) in candidates) {
                val raw = optional { api.request("/ncm/lyric", mapOf("id" to cand.id, "strategy" to "auto")) } ?: continue
                val doc = parseLyrics(raw, crossMatched = true)
                if (doc.wordLevel && verifyCrossLyricBody(base, doc)) {
                    return@withTimeoutOrNull mergeCrossLyricsWithBase(doc, base)
                }
            }
            null
        }
    }

    suspend fun heart(seed: Track, excluded: List<Track>, token: String): List<Track> {
        if (seed.provider == Provider.KUGOU) {
            val result = kugou("roaming.songs", json("seedId" to seed.id, "excludeIds" to JSONArray().apply {
                excluded.filter { it.provider == Provider.KUGOU }.takeLast(100).forEach { put(it.id) }
            }, "limit" to 20), token)
            return tracks(Provider.KUGOU, result.rows("items"))
        }
        if (seed.provider != Provider.NETEASE) throw ApiError(400, "heart_unavailable", null, "当前平台未提供心动推荐")
        val binding = api.request("/ncmbind", token = token)
        val uid = binding.optJSONObject("profile")?.value("uid")?.takeIf { it.toLongOrNull()?.let { id -> id > 0 } == true }
            ?: throw ApiError(403, "binding_required", null, "心动模式需要先绑定网易云账号")
        var offset = 0
        var liked: String? = null
        while (offset <= 10000 && liked == null) {
            val page = api.request("/ncm/user/playlist", mapOf("uid" to uid, "offset" to "$offset", "limit" to "200"), token = token)
            if (page.optInt("code", 200) != 200) throw ApiError(403, "binding_required", null, "网易云未返回本人歌单，请检查绑定")
            val rows = page.rows("playlist")
            liked = rows.firstOrNull { row ->
                val owner = row.value("userId").ifBlank { row.optJSONObject("creator")?.value("userId").orEmpty() }
                row.optInt("specialType") == 5 && !row.optBoolean("subscribed") && (owner.isBlank() || owner == uid)
            }?.value("id")
            if (rows.isEmpty() || !page.optBoolean("more")) break
            offset += rows.size
        }
        if (liked.isNullOrBlank()) throw ApiError(404, "liked_playlist", null, "未找到本人「我喜欢的音乐」歌单")
        val result = api.request("/ncm/playmode/intelligence/list", mapOf("id" to seed.id, "sid" to seed.id, "pid" to liked, "count" to "20"), token = token)
        if (result.optInt("code", 200) != 200) throw ApiError(502, "heart_upstream", null, "网易云未确认心动推荐，请检查绑定后重试")
        return tracks(Provider.NETEASE, result.rows("data").map { it.optJSONObject("songInfo") ?: it })
    }

    suspend fun playlists(platform: Provider, source: String, offset: Int, token: String): Page<CloudPlaylist> {
        val data = library("playlists", token, platform, source, offset)
        return Page(data.rows("items").mapNotNull(::playlist), data.next(offset))
    }

    suspend fun playlistDetail(id: String, offset: Int, token: String): CloudPlaylistDetail {
        val data = api.request("/library/v2/playlists/$id", page(offset), token = token)
        val entry = data.optJSONObject("resource")?.let(::playlist)
            ?: throw ApiError(502, "playlist", null, "服务未返回歌单资料")
        return CloudPlaylistDetail(entry, Page(libraryTracks(data.rows("tracks")), data.next(offset)))
    }

    suspend fun favorites(platform: Provider, source: String, offset: Int, token: String): Page<Track> {
        val data = library("favorites", token, platform, source, offset)
        return Page(libraryTracks(data.rows("items")), data.next(offset))
    }

    suspend fun libraryPreference(platform: Provider, token: String): LibraryPreference? =
        api.request("/library/v2/preferences", token = token).optJSONObject("providers")?.optJSONObject(platform.wire)?.let {
            LibraryPreference(it.value("source"), it.value("binding"), it.optBoolean("writable"), it.value("mode"))
        }

    suspend fun createPlaylist(platform: Provider, source: String, name: String, token: String): CloudPlaylist {
        val data = api.request("/library/v2/playlists", libraryTarget(platform, source),
            body = json("name" to name), token = token)
        return playlistResource(data)
    }

    suspend fun setFavorite(track: Track, selected: Boolean, source: String, token: String) {
        api.request("/library/v2/favorites", libraryTarget(track.provider, source),
            body = json("selected" to selected, "track" to reference(track)), token = token, method = "PUT")
    }

    suspend fun addTrack(track: Track, playlist: CloudPlaylist, token: String) {
        api.request("/library/v2/playlists/${playlist.id}/tracks", body = json(
            "tracks" to JSONArray().put(reference(track)), "version" to playlist.version
        ), token = token)
    }

    suspend fun importPlaylist(url: String, requestId: String, token: String, qq: String?): ImportedPlaylist {
        val data = api.request("/library/v2/playlists/import", body = json("url" to url, "requestId" to requestId),
            token = token, qqSession = qq)
        return ImportedPlaylist(playlistResource(data), data.optInt("skippedCount").coerceAtLeast(0))
    }

    suspend fun importSources(provider: Provider, offset: Int, token: String, qq: String?): Page<ImportSourcePlaylist> {
        val data = api.request(
            "/library/v2/playlists/import/sources",
            mapOf("provider" to provider.wire, "offset" to offset.coerceAtLeast(0).toString()),
            token = token,
            qqSession = qq.takeIf { provider == Provider.QQ }
        )
        val items = data.rows("items").mapNotNull { row ->
            val sourceId = row.value("sourceId")
            val name = row.value("name")
            if (sourceId.isBlank() || name.isBlank()) null
            else ImportSourcePlaylist(
                sourceId = sourceId,
                name = name,
                artwork = httpsArtwork(row.value("artwork")),
                trackCount = if (row.has("trackCount") && !row.isNull("trackCount")) row.optInt("trackCount").coerceAtLeast(0) else null
            )
        }
        val next = if (data.has("nextOffset") && !data.isNull("nextOffset")) data.optInt("nextOffset").takeIf { it >= 0 } else null
        return Page(items, next)
    }

    suspend fun importPlaylistBySource(sourceId: String, requestId: String, token: String, qq: String?): ImportedPlaylist {
        val data = api.request(
            "/library/v2/playlists/import",
            body = json("sourceId" to sourceId, "requestId" to requestId),
            token = token,
            qqSession = qq.takeIf { sourceId.startsWith("qqmusic:") }
        )
        return ImportedPlaylist(playlistResource(data), data.optInt("skippedCount").coerceAtLeast(0))
    }

    private fun playlistResource(data: JSONObject): CloudPlaylist =
        data.optJSONObject("resource")?.let(::playlist)
            ?: throw ApiError(502, "playlist", null, "服务未返回歌单资料，请刷新歌单列表确认结果")

    suspend fun devices(token: String): List<DeviceSession> =
        api.request("/auth/sessions", token = token).rows("sessions").mapNotNull {
            val id = it.value("id")
            if (!id.matches(Regex("[0-9a-f]{8,64}"))) null
            else DeviceSession(id, it.value("device").ifBlank { "设备" }, it.optBoolean("current"))
        }

    suspend fun revokeDevice(id: String, token: String) {
        api.request("/auth/sessions/$id", token = token, method = "DELETE")
    }

    suspend fun connection(provider: Provider, token: String): PlatformConnection {
        val path = if (provider == Provider.KUGOU) "/kugou/account" else "/ncmbind"
        val data = api.request(path, token = token)
        val profile = data.optJSONObject("profile")
        val nick = profile?.value("nickname").orEmpty().ifBlank { data.value("nickname") }
        val avatar = httpsArtwork(profile?.value("avatarUrl").orEmpty().ifBlank { data.value("avatarUrl") })
        val uid = profile?.value("uid").orEmpty().ifBlank { data.value("uid") }
        return PlatformConnection(data.optBoolean("enabled", true), data.optBoolean("bound"), nick, avatar, uid)
    }

    suspend fun ncmQrStart(token: String): NcmQrCode {
        val keyData = api.request("/ncmbind/qr/key", body = json(), token = token)
        val key = keyData.value("key")
        if (key.isBlank()) throw ApiError(502, "qr_key", null, "服务端未返回二维码密钥")
        val imgData = api.request("/ncmbind/qr/img", mapOf("key" to key), token = token)
        val raw = imgData.value("qrimg")
        val base64 = raw.substringAfter("base64,", raw)
        if (base64.isBlank()) throw ApiError(502, "qr_img", null, "服务端未返回二维码图片")
        return NcmQrCode(key, base64)
    }

    suspend fun ncmQrCheck(key: String, token: String): NcmQrStatus {
        val data = api.request("/ncmbind/qr/check", mapOf("key" to key), token = token)
        val profile = data.optJSONObject("profile")
        return NcmQrStatus(
            code = data.optInt("code"),
            nickname = profile?.value("nickname").orEmpty(),
            message = data.value("message")
        )
    }

    suspend fun ncmLive(token: String): NcmLiveStatus {
        val data = api.request("/ncmbind/live", token = token)
        val live = if (data.has("live")) data.optBoolean("live")
        else if (data.has("valid")) data.optBoolean("valid")
        else data.optBoolean("bound", true)
        return NcmLiveStatus(live, data.value("message"))
    }

    suspend fun ncmRefresh(token: String) {
        api.request("/ncmbind/refresh", body = json(), token = token)
    }

    suspend fun ncmSync(token: String): NcmSyncReport {
        val data = api.request("/ncmbind/sync", body = json(), token = token)
        return NcmSyncReport(
            imported = data.optInt("imported").coerceAtLeast(0),
            tracks = data.optInt("tracks").coerceAtLeast(0),
            pending = data.optInt("pending").coerceAtLeast(0),
            failed = data.optInt("failed").coerceAtLeast(0)
        )
    }

    suspend fun sendBindingCode(provider: Provider, phone: String, token: String) {
        if (provider == Provider.KUGOU) {
            api.request("/kugou/account/code", body = json("mobile" to phone), token = token)
        } else {
            api.request("/ncmbind/phone/code", body = json("phone" to phone, "ctcode" to "86"), token = token)
        }
    }

    suspend fun bindPhone(provider: Provider, phone: String, code: String, token: String) {
        if (provider == Provider.KUGOU) {
            api.request("/kugou/account/verify", body = json("code" to code), token = token)
        } else {
            api.request("/ncmbind/phone/login",
                body = json("phone" to phone, "captcha" to code, "ctcode" to "86"), token = token)
        }
    }

    suspend fun unbind(provider: Provider, token: String) {
        val path = if (provider == Provider.KUGOU) "/kugou/account" else "/ncmbind"
        api.request(path, token = token, method = "DELETE")
    }

    private suspend fun library(path: String, token: String, platform: Provider, source: String, offset: Int) =
        api.request("/library/v2/$path", page(offset) + libraryTarget(platform, source), token = token)

    private fun libraryTarget(platform: Provider, source: String): Map<String, String> =
        buildMap {
            put("platform", platform.wire)
            // Omitting source uses the server's account preference. "auto" is a preference mode only.
            if (source == "aggregate" || source == "native") put("source", source)
        }

    private suspend fun kugou(name: String, input: JSONObject = json(), token: String? = null) =
        api.request("/kugou/v1/$name", body = input, token = token)

    suspend fun kugouPodcasts(): List<CatalogEntry> =
        kugou("discover.podcasts", json()).rows("items").mapNotNull { row ->
            val id = row.value("id")
            val name = row.value("name")
            if (id.isBlank() || name.isBlank()) null
            else CatalogEntry(
                Provider.KUGOU,
                Category.PLAYLIST,
                "podcast:$id",
                name,
                httpsArtwork(row.value("artwork")),
                row.value("subtitle").ifBlank { row.value("desc") }
            )
        }

    suspend fun kugouPodcastEpisodes(id: String, offset: Int): Page<Track> {
        val data = kugou("catalog.podcast", json("id" to id, "offset" to offset.coerceAtLeast(0)))
        val tracks = tracks(Provider.KUGOU, data.rows("tracks"))
        val next = if (data.has("nextOffset") && !data.isNull("nextOffset")) data.optInt("nextOffset").takeIf { it > offset } else null
        return Page(tracks, next)
    }

    private suspend fun ytmusic(name: String, input: JSONObject = json(), token: String? = null) =
        api.request("/ytmusic/v1/$name", body = input, token = token)

    private fun httpsArtwork(url: String): String =
        if (url.startsWith("http://")) "https://" + url.removePrefix("http://") else url

    private fun cleanQqHtml(raw: String): String =
        raw.replace("<br>", "\n", ignoreCase = true)
            .replace("<br/>", "\n", ignoreCase = true)
            .replace("<br />", "\n", ignoreCase = true)
            .trim()

    private fun playlist(row: JSONObject): CloudPlaylist? {
        val id = row.value("id")
        if (!id.matches(Regex("(aggregate|netease|kugou):[1-9][0-9]*"))) return null
        return CloudPlaylist(id, row.value("name").ifBlank { "未命名歌单" }, playlistArtwork(row),
            row.optInt("version", -1).takeIf { it >= 0 }, row.value("description"),
            row.optInt("trackCount", -1).takeIf { it >= 0 }, row.optBoolean("editable"), row.optBoolean("shared"), row.optBoolean("liked"))
    }

    private fun entries(provider: Provider, kind: Category, rows: List<JSONObject>?): List<CatalogEntry> =
        rows.orEmpty().mapNotNull { row ->
            val id = row.value("id").ifBlank { row.value("mid") }
            val name = row.value("name").ifBlank { row.value("title") }
            if (!id.matches(Regex("[a-zA-Z0-9_:-]{1,160}")) || name.isBlank()) null
            else CatalogEntry(provider, kind, id, name, if (kind == Category.PLAYLIST) playlistArtwork(row) else httpsArtwork(artwork(row)), when {
                kind == Category.PLAYLIST && row.has("trackCount") ->
                    "${row.optInt("trackCount")} 首 · ${row.optLong("playCount")} 次播放"
                kind == Category.ALBUM -> row.optJSONObject("artist")?.value("name").orEmpty()
                else -> row.value("description")
            })
        }.distinctBy { it.id }

    private fun artwork(row: JSONObject): String = listOf("artwork", "pic", "picUrl", "cover", "coverImgUrl", "img1v1Url", "picurl", "logo")
        .firstNotNullOfOrNull { row.value(it).takeIf(String::isNotBlank) }.orEmpty()

    private fun tracks(provider: Provider, rows: List<JSONObject>?): List<Track> =
        rows.orEmpty().mapNotNull { EngineApi.parseTrack(provider, it) }.distinctBy { it.id }

    private fun libraryTracks(rows: List<JSONObject>): List<Track> =
        rows.mapNotNull { row -> Provider.fromWire(row.value("provider"))?.let { EngineApi.parseTrack(it, row) } }
            .distinctBy { it.provider to it.id }

    private fun reference(track: Track) = json("provider" to track.provider.wire, "id" to track.id)
    private fun page(offset: Int) = mapOf("offset" to "$offset", "limit" to "50")
    private fun JSONObject.rows(key: String) = optJSONArray(key)?.objects().orEmpty()
    private fun JSONObject.next(offset: Int) = optInt("nextOffset", -1).takeIf { it > offset }
    private fun JSONObject.words(key: String = "items"): List<String> {
        val values = optJSONArray(key) ?: return emptyList()
        return (0 until values.length()).map { values.optString(it) }.filter(String::isNotBlank)
    }

    private suspend fun <T> optional(load: suspend () -> T): T? = try {
        load()
    } catch (error: CancellationException) {
        throw error
    } catch (_: ApiError) {
        null
    }
}
