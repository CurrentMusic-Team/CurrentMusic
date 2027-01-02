package com.rcst20.currentmusic.engine

import org.json.JSONObject

internal data class PlaylistSnapshot(
    val entry: CatalogEntry, val creator: String, val ids: List<String>, val total: Int,
    val saves: Int
)

internal data class MusicVideo(val title: String, val artist: String, val description: String, val cover: String)

internal data class ArtistProfile(
    val id: String,
    val name: String,
    val avatar: String,
    val briefDesc: String,
    val sections: List<Pair<String, String>>,
    val fansCount: Int,
    val followed: Boolean
)

internal data class AlbumProfile(
    val id: String,
    val name: String,
    val cover: String,
    val artistId: String,
    val artistName: String,
    val company: String,
    val publishTime: Long,
    val description: String,
    val tracks: List<Track>,
    val collected: Boolean
)

internal data class SongWikiInfo(
    val track: Track,
    val albumId: String,
    val artistId: String,
    val facts: List<Pair<String, String>>,
    val similarSongs: List<Track>,
    val similarPlaylists: List<CatalogEntry>
)

internal data class RadioShow(
    val id: String,
    val name: String,
    val cover: String,
    val creator: String,
    val category: String,
    val desc: String,
    val programCount: Int,
    val subCount: Int,
    val subscribed: Boolean
)

internal data class RadioCategory(val id: String, val name: String)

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

    private suspend fun optionalRead(path: String, vararg args: Pair<String, String>): JSONObject? =
        try { read(path, *args) }
        catch (e: kotlinx.coroutines.CancellationException) { throw e }
        catch (_: Exception) { null }

    suspend fun artistProfile(id: String): ArtistProfile {
        val base = read("artist", "id" to id, "offset" to "0", "limit" to "1")
        val artist = base.optJSONObject("artist") ?: JSONObject()
        val descData = optionalRead("artist/desc", "id" to id)
        val fansData = optionalRead("artist/follow/count", "id" to id)
        val followedIds = try {
            followedArtists().map { it.id }.toSet()
        } catch (e: kotlinx.coroutines.CancellationException) { throw e }
        catch (_: Exception) { emptySet() }
        val sections = descData?.rows("introduction").orEmpty().mapNotNull { row ->
            val t = row.value("ti").trim()
            val c = row.value("txt").trim()
            if (t.isBlank() && c.isBlank()) null else t to c
        }
        val fans = fansData?.optJSONObject("data")?.optInt("fansCnt", 0) ?: 0
        return ArtistProfile(
            id = id,
            name = artist.value("name"),
            avatar = artist.value("img1v1Url").ifBlank { artist.value("picUrl") }.secure(),
            briefDesc = descData?.value("briefDesc").orEmpty().ifBlank { artist.value("briefDesc") },
            sections = sections,
            fansCount = fans.coerceAtLeast(0),
            followed = id in followedIds
        )
    }

    suspend fun artistAlbums(id: String, offset: Int): Page<CatalogEntry> {
        val data = read("artist/albums", "id" to id, "offset" to offset.coerceAtLeast(0).toString(), "limit" to "30")
        val items = data.rows("hotAlbums").mapNotNull { row ->
            val aid = row.value("id")
            val name = row.value("name")
            if (aid.isBlank() || name.isBlank()) null
            else CatalogEntry(
                Provider.NETEASE,
                Category.ALBUM,
                aid,
                name,
                row.value("picUrl").secure(),
                listOfNotNull(
                    row.optInt("size").takeIf { it > 0 }?.let { "$it 首" },
                    row.value("company").takeIf(String::isNotBlank)
                ).joinToString(" · ")
            )
        }
        val next = (offset + items.size).takeIf { data.optBoolean("more") && items.isNotEmpty() }
        return Page(items, next)
    }

    suspend fun artistMvs(id: String, offset: Int): Page<CatalogEntry> {
        val data = read("artist/mv", "id" to id, "offset" to offset.coerceAtLeast(0).toString(), "limit" to "18")
        val items = data.rows("mvs").mapNotNull { row ->
            val mid = row.value("id")
            val name = row.value("name")
            if (mid.isBlank() || name.isBlank()) null
            else CatalogEntry(
                Provider.NETEASE,
                Category.PLAYLIST,
                "mv:$mid",
                name,
                row.value("imgurl16v9").ifBlank { row.value("imgurl") }.secure(),
                row.value("artistName")
            )
        }
        val next = (offset + items.size).takeIf { data.optBoolean("hasMore") && items.isNotEmpty() }
        return Page(items, next)
    }

    suspend fun setArtistFollow(id: String, on: Boolean, name: String, pic: String) {
        runtime.accountRequest(
            revision,
            "/artists/$id/follow",
            json("on" to on, "name" to name, "pic" to pic),
            "POST",
            emptyMap(),
            null
        )
    }

    suspend fun followedArtists(): List<CatalogEntry> {
        val data = runtime.accountRequest(revision, "/artists/followed", null, "GET", emptyMap(), null)
        return data.rows("artists").mapNotNull { row ->
            val aid = row.value("id")
            val name = row.value("name")
            if (aid.isBlank() || name.isBlank()) null
            else CatalogEntry(
                Provider.NETEASE,
                Category.ARTIST,
                aid,
                name,
                row.value("picUrl").ifBlank { row.value("pic") }.secure(),
                row.value("alias")
            )
        }
    }

    suspend fun artistDirectory(type: String, area: String, initial: String, offset: Int): Page<CatalogEntry> {
        val data = read(
            "artist/list",
            "type" to type,
            "area" to area,
            "initial" to initial,
            "limit" to "30",
            "offset" to offset.coerceAtLeast(0).toString()
        )
        val items = data.rows("artists").mapNotNull { row ->
            val aid = row.value("id")
            val name = row.value("name")
            if (aid.isBlank() || name.isBlank()) null
            else CatalogEntry(
                Provider.NETEASE,
                Category.ARTIST,
                aid,
                name,
                row.value("img1v1Url").ifBlank { row.value("picUrl") }.secure(),
                row.optInt("albumSize").takeIf { it > 0 }?.let { "$it 张专辑" }.orEmpty()
            )
        }
        val next = (offset + items.size).takeIf { data.optBoolean("more") && items.isNotEmpty() }
        return Page(items, next)
    }

    suspend fun albumDetail(id: String): AlbumProfile {
        val data = read("album", "id" to id)
        val album = data.optJSONObject("album") ?: JSONObject()
        val artist = album.optJSONObject("artist") ?: album.optJSONArray("artists")?.optJSONObject(0) ?: JSONObject()
        val collected = try {
            val res = runtime.accountRequest(
                revision, "/ncmbind/collection", null, "GET",
                mapOf("type" to "album", "id" to id), null
            )
            res.optBoolean("collected")
        } catch (e: kotlinx.coroutines.CancellationException) { throw e }
        catch (_: Exception) { false }
        val songs = data.rows("songs").mapNotNull { EngineApi.parseTrack(Provider.NETEASE, it) }
        return AlbumProfile(
            id = id,
            name = album.value("name"),
            cover = album.value("picUrl").secure(),
            artistId = artist.value("id"),
            artistName = artist.value("name"),
            company = album.value("company"),
            publishTime = album.optLong("publishTime"),
            description = album.value("description"),
            tracks = songs,
            collected = collected
        )
    }

    suspend fun setAlbumCollected(id: String, collected: Boolean, name: String, pic: String): Boolean {
        val data = runtime.accountRequest(
            revision,
            "/ncmbind/collection",
            json("type" to "album", "id" to id, "collected" to collected, "name" to name, "pic" to pic, "confirm" to 1),
            "POST",
            emptyMap(),
            null
        )
        return data.opt("collected") as? Boolean ?: collected
    }

    suspend fun newAlbums(mode: String, area: String, offset: Int): Page<CatalogEntry> {
        val data = when (mode) {
            "NEWEST" -> read("album/newest")
            "SUB" -> runtime.accountRequest(
                revision, "/ncm/album/sublist", null, "GET",
                mapOf("offset" to offset.coerceAtLeast(0).toString(), "limit" to "24"), null
            )
            else -> read("album/new", "area" to area, "offset" to offset.coerceAtLeast(0).toString(), "limit" to "24")
        }
        val rows = data.rows("albums").ifEmpty { data.rows("data") }
        val items = rows.mapNotNull { row ->
            val aid = row.value("id")
            val name = row.value("name")
            if (aid.isBlank() || name.isBlank()) null
            else CatalogEntry(
                Provider.NETEASE,
                Category.ALBUM,
                aid,
                name,
                row.value("picUrl").secure(),
                row.optJSONObject("artist")?.value("name")
                    ?: row.optJSONArray("artists")?.optJSONObject(0)?.value("name").orEmpty()
            )
        }
        val next = when (mode) {
            "NEWEST" -> null
            "SUB" -> (offset + items.size).takeIf { data.optBoolean("hasMore") && items.isNotEmpty() }
            else -> (offset + items.size).takeIf { items.size >= 24 && (offset + items.size) < data.optInt("total", Int.MAX_VALUE) }
        }
        return Page(items, next)
    }

    suspend fun styleEntries(tagId: String, kind: String, cursor: Int): Page<CatalogEntry> {
        val data = read("style/$kind", "tagId" to tagId, "size" to "24", "cursor" to cursor.coerceAtLeast(0).toString())
        val body = data.optJSONObject("data") ?: data
        val rows = when (kind) {
            "playlist" -> body.rows("playlist").ifEmpty { body.rows("playlists") }
            "artist" -> body.rows("artists")
            else -> body.rows("albums")
        }
        val category = when (kind) {
            "artist" -> Category.ARTIST
            "album" -> Category.ALBUM
            else -> Category.PLAYLIST
        }
        val items = rows.mapNotNull { row ->
            val eid = row.value("id")
            val name = row.value("name")
            if (eid.isBlank() || name.isBlank()) null
            else CatalogEntry(
                Provider.NETEASE,
                category,
                eid,
                name,
                row.value("cover").ifBlank { row.value("picUrl") }.ifBlank { row.value("img1v1Url") }.secure(),
                row.value("userName").ifBlank { row.optJSONObject("artist")?.value("name").orEmpty() }
            )
        }
        val more = body.optJSONObject("page")?.optBoolean("more") == true || data.optBoolean("more")
        val next = (cursor + items.size).takeIf { more && items.isNotEmpty() }
        return Page(items, next)
    }

    suspend fun songWiki(track: Track): SongWikiInfo {
        val detailObj = optionalRead("song/detail", "ids" to track.id)?.rows("songs")?.firstOrNull()
        val albumId = detailObj?.optJSONObject("al")?.value("id").orEmpty()
        val artistId = detailObj?.optJSONArray("ar")?.optJSONObject(0)?.value("id").orEmpty()
        val facts = mutableListOf<Pair<String, String>>()
        val wikiData = try {
            runtime.optionalAccountRequest(revision, "/song/wiki", mapOf("id" to track.id))
        } catch (e: kotlinx.coroutines.CancellationException) { throw e }
        catch (_: Exception) { null }
        val blocks = wikiData?.optJSONObject("data")?.rows("blocks").orEmpty()
        blocks.forEach { block ->
            block.rows("creatives").forEach { creative ->
                val title = creative.optJSONObject("uiElement")?.optJSONObject("mainTitle")?.value("title").orEmpty()
                val text = creative.rows("resources").mapNotNull { res ->
                    res.optJSONObject("uiElement")?.optJSONObject("mainTitle")?.value("title")?.takeIf(String::isNotBlank)
                }.joinToString(" / ")
                if (title.isNotBlank() && text.isNotBlank()) facts.add(title to text)
            }
        }
        if (facts.isEmpty()) {
            detailObj?.optJSONObject("al")?.value("name")?.takeIf(String::isNotBlank)?.let { facts.add("专辑" to it) }
            val arNames = detailObj?.rows("ar")?.mapNotNull { it.value("name").takeIf(String::isNotBlank) }?.joinToString(" / ").orEmpty()
            if (arNames.isNotBlank()) facts.add("歌手" to arNames)
        }
        val simiSongs = optionalRead("simi/song", "id" to track.id)?.rows("songs").orEmpty()
            .mapNotNull { EngineApi.parseTrack(Provider.NETEASE, it) }.take(12)
        val simiPlaylists = optionalRead("simi/playlist", "id" to track.id)?.rows("playlists").orEmpty()
            .mapNotNull { row ->
                val pid = row.value("id")
                val name = row.value("name")
                if (pid.isBlank() || name.isBlank()) null
                else CatalogEntry(Provider.NETEASE, Category.PLAYLIST, pid, name, row.value("coverImgUrl").secure(), row.optJSONObject("creator")?.value("nickname").orEmpty())
            }.take(10)
        return SongWikiInfo(track, albumId, artistId, facts.take(12), simiSongs, simiPlaylists)
    }

    suspend fun personalFm(): List<Track> =
        runtime.accountRequest(revision, "/ncm/personal_fm", null, "GET", emptyMap(), null)
            .rows("data").mapNotNull { EngineApi.parseTrack(Provider.NETEASE, it) }

    private fun parseRadio(row: JSONObject): RadioShow? {
        val rid = row.value("id")
        val name = row.value("name")
        if (rid.isBlank() || name.isBlank()) return null
        return RadioShow(
            id = rid,
            name = name,
            cover = row.value("picUrl").secure(),
            creator = row.optJSONObject("dj")?.value("nickname").orEmpty(),
            category = row.value("category"),
            desc = row.value("desc").ifBlank { row.value("rcmdtext") },
            programCount = row.optInt("programCount").coerceAtLeast(0),
            subCount = row.optInt("subCount").coerceAtLeast(0),
            subscribed = row.optBoolean("subed")
        )
    }

    suspend fun radioRecommend(): List<RadioShow> {
        val data = optionalRead("dj/recommend") ?: read("dj/hot", "limit" to "24", "offset" to "0")
        return data.rows("djRadios").mapNotNull(::parseRadio)
    }

    suspend fun radioCategories(): List<RadioCategory> =
        read("dj/catelist").rows("categories").mapNotNull { row ->
            val id = row.value("id")
            val name = row.value("name")
            if (id.isBlank() || name.isBlank()) null else RadioCategory(id, name)
        }

    suspend fun radioByCategory(cateId: String, offset: Int): Page<RadioShow> {
        val data = read("dj/radio/hot", "cateId" to cateId, "limit" to "24", "offset" to offset.coerceAtLeast(0).toString())
        val items = data.rows("djRadios").mapNotNull(::parseRadio)
        val next = (offset + items.size).takeIf { data.optBoolean("hasMore") && items.isNotEmpty() }
        return Page(items, next)
    }

    suspend fun subscribedRadios(offset: Int): Page<RadioShow> {
        val data = runtime.accountRequest(
            revision, "/ncm/dj/sublist", null, "GET",
            mapOf("limit" to "30", "offset" to offset.coerceAtLeast(0).toString()), null
        )
        val items = data.rows("djRadios").mapNotNull(::parseRadio)
        val next = (offset + items.size).takeIf { data.optBoolean("hasMore") && items.isNotEmpty() }
        return Page(items, next)
    }

    suspend fun radioDetail(rid: String): RadioShow {
        val data = read("dj/detail", "rid" to rid).optJSONObject("data")
            ?: throw ApiError(404, "dj_detail", null, "未找到电台信息")
        return parseRadio(data) ?: throw ApiError(404, "dj_detail", null, "电台数据无效")
    }

    suspend fun radioPrograms(rid: String, offset: Int): Page<Track> {
        val data = read("dj/program", "rid" to rid, "limit" to "30", "offset" to offset.coerceAtLeast(0).toString(), "asc" to "false")
        val items = data.rows("programs").mapNotNull { prog ->
            val main = prog.optJSONObject("mainSong") ?: return@mapNotNull null
            val base = EngineApi.parseTrack(Provider.NETEASE, main) ?: return@mapNotNull null
            base.copy(
                title = prog.value("name").ifBlank { base.title },
                artwork = prog.value("coverUrl").secure().ifBlank { base.artwork }
            )
        }
        val next = (offset + items.size).takeIf { data.optBoolean("more") && items.isNotEmpty() }
        return Page(items, next)
    }

    suspend fun setRadioSubscribed(rid: String, subscribe: Boolean) {
        runtime.accountRequest(
            revision, "/ncm/dj/sub",
            json("rid" to rid, "t" to (if (subscribe) 1 else 0), "confirm" to 1),
            "POST", emptyMap(), null
        )
    }
}
