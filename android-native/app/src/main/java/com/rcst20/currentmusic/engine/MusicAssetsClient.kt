package com.rcst20.currentmusic.engine

import kotlinx.coroutines.CancellationException
import org.json.JSONArray
import org.json.JSONObject

internal data class FootprintOverview(
    val stats: List<Pair<String, String>>,
    val weeklyRank: List<Pair<Track, Int>>,
    val allTimeRank: List<Pair<Track, Int>>
)

internal data class RecentEntry(
    val id: String,
    val title: String,
    val subtitle: String,
    val artwork: String,
    val playTime: Long,
    val track: Track? = null,
    val catalogEntry: CatalogEntry? = null
)

internal data class PlaylistWallGroup(
    val title: String,
    val items: List<CatalogEntry>
)

internal data class CloudSongItem(
    val songId: String,
    val name: String,
    val artist: String,
    val album: String,
    val fileSizeBytes: Long,
    val matched: Boolean,
    val track: Track
)

internal data class CloudCreatorAudio(
    val radios: List<Pair<String, String>>,
    val audioStats: List<Pair<String, String>>
)

internal data class KeyValueSection(
    val title: String,
    val subtitle: String = "",
    val rows: List<Pair<String, String>>
)

internal data class SatiResource(
    val id: String,
    val title: String,
    val subtitle: String,
    val artwork: String,
    val subscribed: Boolean
)

internal data class RepActivity(
    val id: String,
    val title: String,
    val status: String
)

internal data class UgcRecord(
    val id: String,
    val title: String,
    val subtitle: String,
    val status: String
)

/**
 * Verified client for footprint/history (HIST-01/02), music assets (ASSET-01),
 * cloud disk (ASSET-02) and member/services/rep/ugc (ASSET-03).
 */
internal class MusicAssetsClient(private val runtime: EngineRuntime, private val revision: Long) {
    private fun JSONObject.rows(key: String) = optJSONArray(key)?.objects().orEmpty()
    private fun String.secure() = if (startsWith("http://")) "https://" + removePrefix("http://") else this

    private suspend fun get(path: String, query: Map<String, String> = emptyMap()): JSONObject =
        runtime.accountRequest(revision, path, null, "GET", query, null)

    private suspend fun post(path: String, body: JSONObject): JSONObject =
        runtime.accountRequest(revision, path, body, "POST", emptyMap(), null)

    private suspend fun optionalGet(path: String, query: Map<String, String> = emptyMap()): JSONObject? =
        try { get(path, query) }
        catch (e: CancellationException) { throw e }
        catch (_: Exception) { null }

    private fun extractKv(obj: JSONObject?, max: Int = 10): List<Pair<String, String>> {
        if (obj == null) return emptyList()
        val out = mutableListOf<Pair<String, String>>()
        val keys = obj.keys()
        while (keys.hasNext() && out.size < max) {
            val k = keys.next()
            val v = obj.opt(k)
            if (v == null || v == JSONObject.NULL || v is JSONObject || v is JSONArray) continue
            val s = v.toString().trim()
            if (s.isNotBlank() && s.length <= 80 && !k.contains("cookie", true) && !k.contains("token", true)) {
                out.add(k to s)
            }
        }
        return out
    }

    // ---- Binding UID helper ----
    suspend fun boundNcmUid(): String =
        optionalGet("/ncmbind")?.let { res ->
            res.optString("ncmUid").ifBlank {
                res.optJSONObject("binding")?.optString("ncmUid").orEmpty()
            }.ifBlank {
                res.optJSONObject("account")?.optString("id").orEmpty()
            }
        }.orEmpty()

    // ---- HIST-01: Footprint & Records ----
    suspend fun serverRecentPlays(limit: Int = 50): List<PlayHistoryEntry> {
        val data = get("/plays/recent", mapOf("limit" to limit.coerceIn(1, 100).toString()))
        val rows = data.rows("items").ifEmpty { data.rows("plays") }.ifEmpty { data.rows("recent") }
        return rows.mapNotNull { row ->
            val song = row.optJSONObject("song") ?: row
            val id = song.value("ncm_id").ifBlank { song.value("id") }
            val title = song.value("name").ifBlank { song.value("title") }
            if (id.isBlank() || title.isBlank()) return@mapNotNull null
            val artist = when (val ar = song.opt("artists")) {
                is String -> ar
                is JSONArray -> (0 until ar.length()).mapNotNull { i ->
                    when (val item = ar.opt(i)) {
                        is JSONObject -> item.value("name")
                        else -> item?.toString()?.takeIf(String::isNotBlank)
                    }
                }.joinToString(" / ")
                else -> song.value("artist")
            }
            val track = Track(
                provider = Provider.NETEASE,
                id = id,
                title = title,
                artist = artist,
                artwork = song.value("pic").ifBlank { song.value("artwork") }.secure(),
                durationMs = song.optLong("duration", 0L).coerceAtLeast(0L),
                album = song.value("album")
            )
            PlayHistoryEntry(
                track = track,
                playedAt = row.optLong("playedAt", row.optLong("ts", row.optLong("at", 0L))),
                playedMs = row.optLong("totalMs", row.optLong("ms", 0L)).coerceAtLeast(0L)
            )
        }
    }

    /** Hardcoded 6 recent paths matching web footprint.js (never interpolate path). */
    suspend fun recentNcm(kind: String): List<RecentEntry> {
        val path = when (kind) {
            "song" -> "/ncm/record/recent/song"
            "playlist" -> "/ncm/record/recent/playlist"
            "album" -> "/ncm/record/recent/album"
            "dj" -> "/ncm/record/recent/dj"
            "video" -> "/ncm/record/recent/video"
            "voice" -> "/ncm/record/recent/voice"
            else -> "/ncm/record/recent/song"
        }
        val data = get(path, mapOf("limit" to "50"))
        val rows = data.optJSONObject("data")?.rows("list").orEmpty().ifEmpty { data.rows("list") }
        return rows.mapNotNull { row ->
            val payload = row.optJSONObject("data") ?: row
            val playTime = row.optLong("playTime", 0L)
            val id = payload.value("id").ifBlank { payload.value("vid") }
            val title = payload.value("name").ifBlank { payload.value("title") }
            if (id.isBlank() || title.isBlank()) return@mapNotNull null
            val pic = payload.value("coverUrl").ifBlank { payload.value("coverImgUrl") }
                .ifBlank { payload.value("picUrl") }
                .ifBlank { payload.optJSONObject("al")?.value("picUrl").orEmpty() }
                .ifBlank { payload.optJSONObject("coverSong")?.optJSONObject("al")?.value("picUrl").orEmpty() }
                .secure()
            val track = when (kind) {
                "song" -> EngineApi.parseTrack(Provider.NETEASE, payload)
                "voice" -> payload.optJSONObject("mainSong")?.let { EngineApi.parseTrack(Provider.NETEASE, it) }
                    ?.copy(title = title, artwork = pic.ifBlank { payload.value("coverUrl").secure() })
                else -> null
            }
            val catalog = when (kind) {
                "playlist" -> CatalogEntry(Provider.NETEASE, Category.PLAYLIST, id, title, pic, payload.optJSONObject("creator")?.value("nickname").orEmpty())
                "album" -> CatalogEntry(Provider.NETEASE, Category.ALBUM, id, title, pic, payload.optJSONObject("artist")?.value("name").orEmpty())
                else -> null
            }
            val sub = track?.artist?.ifBlank { track.album }
                ?: payload.optJSONObject("creator")?.value("nickname")
                ?: payload.optJSONObject("dj")?.value("nickname")
                ?: payload.value("artistName")
            RecentEntry(id, title, sub, pic, playTime, track, catalog)
        }
    }

    suspend fun listenOverview(uid: String): FootprintOverview {
        val total = optionalGet("/ncm/listen/data/total")
        val week = optionalGet("/ncm/listen/data/report", mapOf("type" to "week"))
        val rank = optionalGet("/ncm/listen/data/song/play/rank", mapOf("type" to "week"))
        val record = if (uid.isNotBlank()) optionalGet("/ncm/user/record", mapOf("uid" to uid, "type" to "0")) else null

        val stats = mutableListOf<Pair<String, String>>()
        total?.optJSONObject("data")?.let { d ->
            if (d.has("totalDuration")) stats.add("累计听歌" to "${d.optLong("totalDuration") / 60} 分钟")
            if (d.has("totalCount")) stats.add("累计曲目" to "${d.optLong("totalCount")} 首")
        }
        week?.optJSONObject("data")?.let { d ->
            if (d.has("totalDuration")) stats.add("本周时长" to "${d.optLong("totalDuration") / 60} 分钟")
            if (d.has("totalCount")) stats.add("本周曲目" to "${d.optLong("totalCount")} 首")
        }
        val weeklyRows = rank?.optJSONObject("data")?.rows("list").orEmpty()
            .ifEmpty { rank?.rows("list").orEmpty() }
            .mapNotNull { row ->
                val song = row.optJSONObject("song") ?: row.optJSONObject("simpleSong") ?: row
                val tr = EngineApi.parseTrack(Provider.NETEASE, song) ?: return@mapNotNull null
                tr to row.optInt("playCount", row.optInt("score", 0))
            }.take(30)
        val allTimeRows = record?.rows("allData").orEmpty().ifEmpty { record?.rows("weekData").orEmpty() }
            .mapNotNull { row ->
                val song = row.optJSONObject("song") ?: return@mapNotNull null
                val tr = EngineApi.parseTrack(Provider.NETEASE, song) ?: return@mapNotNull null
                tr to row.optInt("playCount", row.optInt("score", 0))
            }.take(50)
        return FootprintOverview(stats, weeklyRows, allTimeRows)
    }

    suspend fun historyRecommendDates(): List<String> {
        val data = get("/ncm/history/recommend/songs")
        val arr = data.optJSONObject("data")?.optJSONArray("dates") ?: return emptyList()
        return (0 until arr.length()).mapNotNull { arr.optString(it).takeIf(String::isNotBlank) }
    }

    suspend fun historyRecommendDetail(date: String): List<Track> =
        get("/ncm/history/recommend/songs/detail", mapOf("date" to date))
            .optJSONObject("data")?.rows("songs").orEmpty()
            .mapNotNull { EngineApi.parseTrack(Provider.NETEASE, it) }

    suspend fun userPlaylistWall(uid: String): List<PlaylistWallGroup> {
        if (uid.isBlank()) return emptyList()
        fun parse(data: JSONObject?): List<CatalogEntry> =
            data?.rows("playlist").orEmpty().ifEmpty { data?.rows("playlists").orEmpty() }.mapNotNull { row ->
                val pid = row.value("id")
                val name = row.value("name")
                if (!Provider.NETEASE.idPattern.matches(pid) || name.isBlank()) null
                else CatalogEntry(
                    Provider.NETEASE, Category.PLAYLIST, pid, name,
                    playlistArtwork(row),
                    "${row.optInt("trackCount")} 首 · ${row.optLong("playCount")} 播放"
                )
            }
        val own = parse(optionalGet("/ncm/user/playlist", mapOf("uid" to uid, "limit" to "100", "offset" to "0")))
        val collect = parse(optionalGet("/ncm/user/playlist/collect", mapOf("uid" to uid, "limit" to "50", "offset" to "0")))
        val create = parse(optionalGet("/ncm/user/playlist/create", mapOf("uid" to uid, "limit" to "50", "offset" to "0")))
        return listOf(
            PlaylistWallGroup("我创建的歌单", create),
            PlaylistWallGroup("我收藏的歌单", collect),
            PlaylistWallGroup("全部歌单墙", own)
        ).filter { it.items.isNotEmpty() }
    }

    // ---- ASSET-01: Music Assets ----
    suspend fun assetSongs(tab: String): List<Track> {
        val path = when (tab) {
            "purchased" -> "/ncm/song/purchased"
            "single" -> "/ncm/song/singledownlist"
            "down" -> "/ncm/song/downlist"
            "month" -> "/ncm/song/monthdownlist"
            else -> "/ncm/song/purchased"
        }
        val data = get(path, mapOf("limit" to "100", "offset" to "0"))
        val rows = data.optJSONObject("data")?.rows("list").orEmpty()
            .ifEmpty { data.rows("list") }
            .ifEmpty { data.rows("songs") }
        return rows.mapNotNull { row ->
            val song = row.optJSONObject("simpleSong") ?: row.optJSONObject("song") ?: row
            EngineApi.parseTrack(Provider.NETEASE, song)
        }
    }

    // ---- ASSET-02: Cloud Disk ----
    suspend fun cloudSongs(offset: Int): Page<CloudSongItem> {
        val data = get("/ncm/user/cloud", mapOf("limit" to "50", "offset" to offset.coerceAtLeast(0).toString()))
        val rows = data.rows("data")
        val items = rows.mapNotNull { row ->
            val songId = row.value("songId").ifBlank { row.value("id") }
            val name = row.value("songName").ifBlank { row.value("fileName") }
            if (songId.isBlank() || name.isBlank()) return@mapNotNull null
            val simple = row.optJSONObject("simpleSong")
            val artist = row.value("artist").ifBlank {
                simple?.rows("ar")?.joinToString(" / ") { it.value("name") }.orEmpty()
            }
            val album = row.value("album").ifBlank { simple?.optJSONObject("al")?.value("name").orEmpty() }
            val artwork = simple?.optJSONObject("al")?.value("picUrl")?.secure().orEmpty()
            val track = Track(
                provider = Provider.NETEASE,
                id = songId,
                title = name,
                artist = artist,
                artwork = artwork,
                durationMs = simple?.optLong("dt", 0L) ?: 0L,
                album = album
            )
            val matched = simple?.optInt("id", 0) != 0 && row.optInt("addTime", 0) >= 0 && row.optString("songId") != row.optString("fileName")
            CloudSongItem(
                songId = songId,
                name = name,
                artist = artist,
                album = album,
                fileSizeBytes = row.optLong("fileSize", 0L).coerceAtLeast(0L),
                matched = matched,
                track = track
            )
        }
        val next = (offset + items.size).takeIf { data.optBoolean("hasMore") && items.isNotEmpty() }
        return Page(items, next)
    }

    suspend fun cloudDetail(id: String): List<Pair<String, String>> {
        val data = get("/ncm/user/cloud/detail", mapOf("id" to id))
        val first = data.rows("data").firstOrNull() ?: data.optJSONObject("data") ?: data
        return extractKv(first, max = 14)
    }

    suspend fun cloudMatch(sid: String, asid: String, uid: String) {
        post("/ncm/cloud/match", json("sid" to sid, "asid" to asid, "uid" to uid, "confirm" to 1))
    }

    suspend fun cloudDelete(id: String) {
        post("/ncm/user/cloud/del", json("id" to id, "confirm" to 1))
    }

    suspend fun creatorAudio(uid: String): CloudCreatorAudio {
        if (uid.isBlank()) return CloudCreatorAudio(emptyList(), emptyList())
        val djRows = optionalGet("/ncm/user/dj", mapOf("uid" to uid, "limit" to "50", "offset" to "0"))
            ?.rows("programs").orEmpty().mapNotNull { row ->
                val n = row.value("name")
                if (n.isBlank()) null else n to "${row.optLong("listenerCount")} 次收听"
            }
        val audioObj = optionalGet("/ncm/user/audio", mapOf("uid" to uid))?.optJSONObject("data")
        return CloudCreatorAudio(djRows, extractKv(audioObj, max = 8))
    }

    // ---- ASSET-03: Member / Yunbei ----
    suspend fun memberSections(uid: String): List<KeyValueSection> {
        val vip = if (uid.isNotBlank()) optionalGet("/ncm/vip/info", mapOf("uid" to uid)) else null
        val growth = optionalGet("/ncm/vip/growthpoint")
        val signInfo = optionalGet("/ncm/vip/sign/info")
        val yunbei = optionalGet("/ncm/yunbei/info")
        val tasks = optionalGet("/ncm/yunbei/tasks")
        return listOf(
            KeyValueSection(
                "黑胶会员",
                "/vip/info · /vip/growthpoint",
                buildList {
                    vip?.optJSONObject("data")?.let { d ->
                        d.optJSONObject("associator")?.let { add("会员等级" to "Lv.${it.optInt("vipCode")}") }
                        d.optJSONObject("musicPackage")?.let { add("音乐包" to if (it.optLong("expireTime") > System.currentTimeMillis()) "生效中" else "未生效") }
                    }
                    growth?.optJSONObject("data")?.optJSONObject("userLevel")?.let { lvl ->
                        add("成长值" to lvl.optInt("growthPoint").toString())
                        add("等级" to "CVIP ${lvl.optInt("level")}")
                    }
                    addAll(extractKv(signInfo?.optJSONObject("data"), max = 6))
                }
            ),
            KeyValueSection(
                "云贝与任务",
                "/yunbei/info · /yunbei/tasks",
                buildList {
                    addAll(extractKv(yunbei?.optJSONObject("data") ?: yunbei, max = 6))
                    tasks?.rows("data")?.take(8)?.forEach { t ->
                        val name = t.value("taskName")
                        if (name.isNotBlank()) add(name to t.value("statusName").ifBlank { "${t.optInt("yunbeiNum")} 云贝" })
                    }
                }
            )
        )
    }

    suspend fun vipSign(): JSONObject = post("/ncm/vip/sign", json("confirm" to 1))
    suspend fun vipCollectAllGrowth(): JSONObject = post("/ncm/vip/growthpoint/getall", json("confirm" to 1))
    suspend fun yunbeiSign(): JSONObject = post("/ncm/yunbei/sign", json("confirm" to 1))

    // ---- ASSET-03: Upstream Services & Sati ----
    suspend fun servicesSections(): List<KeyValueSection> {
        val topics = optionalGet("/ncm/hot/topic", mapOf("limit" to "15", "offset" to "0"))
        val inner = optionalGet("/ncm/inner/version")
        val creator = optionalGet("/ncm/creator/authinfo/get")
        return listOf(
            KeyValueSection("服务信息", "/inner/version · /creator/authinfo/get",
                extractKv(inner?.optJSONObject("data") ?: inner, 6) + extractKv(creator?.optJSONObject("data"), 6)),
            KeyValueSection("热门话题", "/hot/topic",
                topics?.rows("hot").orEmpty().take(12).mapNotNull { row ->
                    val t = row.value("title")
                    if (t.isBlank()) null else t to "${row.optLong("participateCount")} 参与"
                })
        )
    }

    suspend fun satiTags(): List<String> =
        optionalGet("/ncm/sati/tag/list")?.optJSONObject("data")?.rows("tags").orEmpty()
            .mapNotNull { it.value("name").ifBlank { it.value("tag") }.takeIf(String::isNotBlank) }

    suspend fun satiResources(tag: String): List<SatiResource> {
        val data = optionalGet("/ncm/sati/resource/list", mapOf("tag" to tag)) ?: return emptyList()
        val rows = data.optJSONObject("data")?.rows("resources").orEmpty()
            .ifEmpty { data.optJSONObject("data")?.rows("list").orEmpty() }
        return rows.mapNotNull { r ->
            val id = r.value("id")
            val title = r.value("name").ifBlank { r.value("title") }
            if (id.isBlank() || title.isBlank()) null
            else SatiResource(id, title, r.value("desc").ifBlank { r.value("subTitle") }, r.value("cover").ifBlank { r.value("picUrl") }.secure(), r.optBoolean("subscribed"))
        }
    }

    suspend fun satiSubscribed(): List<SatiResource> {
        val data = optionalGet("/ncm/sati/resource/sub/list") ?: return emptyList()
        val rows = data.optJSONObject("data")?.rows("resources").orEmpty()
            .ifEmpty { data.optJSONObject("data")?.rows("list").orEmpty() }
        return rows.mapNotNull { r ->
            val id = r.value("id")
            val title = r.value("name").ifBlank { r.value("title") }
            if (id.isBlank() || title.isBlank()) null
            else SatiResource(id, title, r.value("desc").ifBlank { r.value("subTitle") }, r.value("cover").ifBlank { r.value("picUrl") }.secure(), true)
        }
    }

    suspend fun satiToggleSub(id: String, cancel: Boolean) {
        post("/ncm/sati/resource/sub", json("id" to id, "cancel" to cancel, "confirm" to 1))
    }

    // ---- ASSET-03: Rep (云小编) ----
    suspend fun repSummary(): Pair<List<KeyValueSection>, List<RepActivity>> {
        val u = optionalGet("/ncm/rep/ugc/user/get")
        val vip = optionalGet("/ncm/rep/ugc/user/vip")
        val act = optionalGet("/ncm/rep/ugc/activity/get")
        val exam = optionalGet("/ncm/rep/ugc/exam/info/get")
        val sections = listOf(
            KeyValueSection("云小编资料", "/rep/ugc/user/get", extractKv(u?.optJSONObject("data") ?: u, 10)),
            KeyValueSection("云小编会员", "/rep/ugc/user/vip", extractKv(vip?.optJSONObject("data") ?: vip, 8)),
            KeyValueSection("考核状态", "/rep/ugc/exam/info/get", extractKv(exam?.optJSONObject("data") ?: exam, 8))
        )
        val actRows = act?.optJSONObject("data")?.rows("activities").orEmpty()
            .ifEmpty { act?.rows("data").orEmpty() }
            .mapNotNull { r ->
                val id = r.value("activityId").ifBlank { r.value("id") }
                val title = r.value("title").ifBlank { r.value("name") }
                if (id.isBlank() || title.isBlank()) null
                else RepActivity(id, title, r.value("statusDesc").ifBlank { r.value("status") })
            }
        return sections to actRows
    }

    suspend fun repSign(): JSONObject = post("/ncm/rep/ugc/user/sign", json("confirm" to 1))
    suspend fun repCollectVip(): JSONObject = post("/ncm/rep/ugc/user/collect-vip", json("confirm" to 1))
    suspend fun repCollectActivity(activityId: String): JSONObject =
        post("/ncm/rep/ugc/activity/collect", json("activityId" to activityId, "confirm" to 1))

    // ---- ASSET-03: UGC (百科贡献) ----
    suspend fun ugcDevote(): List<Pair<String, String>> =
        extractKv(optionalGet("/ncm/ugc/user/devote")?.optJSONObject("data"), 10)

    suspend fun ugcList(type: Int = 1, auditStatus: Int = 0, offset: Int = 0): Page<UgcRecord> {
        val data = get(
            "/ncm/ugc/detail",
            mapOf(
                "type" to type.toString(),
                "auditStatus" to auditStatus.toString(),
                "limit" to "20",
                "offset" to offset.coerceAtLeast(0).toString(),
                "order" to "desc",
                "sortBy" to "createTime"
            )
        )
        val rows = data.optJSONObject("data")?.rows("list").orEmpty()
        val items = rows.mapNotNull { r ->
            val id = r.value("id").ifBlank { r.value("resourceId") }
            val title = r.value("resourceName").ifBlank { r.value("title") }.ifBlank { "条目 $id" }
            if (id.isBlank()) null
            else UgcRecord(
                id = id,
                title = title,
                subtitle = r.value("tagName").ifBlank { r.value("desc") },
                status = r.value("auditStatusName").ifBlank { r.value("statusName") }
            )
        }
        val next = (offset + items.size).takeIf { data.optJSONObject("data")?.optBoolean("more") == true && items.isNotEmpty() }
        return Page(items, next)
    }

    suspend fun ugcSearchArtist(keyword: String): List<Pair<String, String>> =
        optionalGet("/ncm/ugc/artist/search", mapOf("keyword" to keyword, "limit" to "20"))
            ?.optJSONObject("data")?.rows("artists").orEmpty()
            .mapNotNull { r ->
                val name = r.value("name")
                if (name.isBlank()) null else name to "ID ${r.value("id")}"
            }

    suspend fun ugcSong(id: String): List<Pair<String, String>> =
        extractKv(optionalGet("/ncm/ugc/song/get", mapOf("id" to id))?.optJSONObject("data"), 12)
}
