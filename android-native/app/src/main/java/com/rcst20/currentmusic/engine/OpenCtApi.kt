package com.rcst20.currentmusic.engine

import java.io.IOException
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException
import okhttp3.*
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject

internal data class CtVideo(
    val source: String, val id: String, val title: String, val cover: String = "",
    val sourceName: String = "", val meta: String = "", val total: Int = 0,
    val videoQuality: String = "未知", val audioQuality: String = "未知",
    val rating: String = "", val ratingSource: String = "评分"
) {
    val key get() = "$source/$id"
    fun toJson(): JSONObject = json("sourceKey" to source, "vodId" to id, "title" to title,
        "cover" to cover, "sourceName" to sourceName, "meta" to meta, "total" to total,
        "videoQuality" to videoQuality, "audioQuality" to audioQuality, "rating" to rating, "ratingSource" to ratingSource)
    companion object {
        fun parse(o: JSONObject) = CtVideo(o.value("sourceKey"), o.value("vodId"),
            o.value("title").ifBlank { o.value("name") }.ifBlank { "未命名" },
            o.value("cover").ifBlank { o.value("pic") }, ctSourceLabel(o.value("sourceName")),
            o.value("meta").ifBlank { listOf("year", "typeName", "area", "remarks").map(o::value).filter(String::isNotBlank).joinToString(" · ") },
            o.optInt("total"),
            ctQuality(o, false), ctQuality(o, true), ctRating(o).first, ctRating(o).second)
    }
}

// These are source labels, never a claim about the stream actually decoded by the player.
private fun ctQuality(o: JSONObject, audio: Boolean): String {
    val fields = if (audio) listOf("audioQuality", "audio", "audioCodec") else listOf("videoQuality", "quality", "resolution")
    fields.map(o::value).firstOrNull { it.isNotBlank() }?.let { return it.take(60) }
    val label = listOf("name", "title", "remarks").joinToString(" ") { o.value(it) }.uppercase()
    return (if (audio) listOf("TRUEHD", "DTS-HD", "ATMOS", "DTS", "FLAC", "AAC", "AC3")
        else listOf("4320P", "8K", "2160P", "4K", "1440P", "2K", "1080P", "720P", "576P", "480P", "蓝光", "超清", "高清", "标清")).firstOrNull(label::contains) ?: "未知"
}

internal data class CtDetail(val video: CtVideo, val episodes: List<String>, val description: String)
internal data class CtChannel(val name: String, val url: String, val group: String, val logo: String)
internal data class CtSearch(val videos: List<CtVideo>, val failures: List<JSONObject>)

internal class OpenCtApi(private val root: HttpUrl = ROOT, transport: OkHttpClient = OkHttpClient()) {
    init { require(root.isHttps && root.username.isEmpty() && root.password.isEmpty() && root.query == null && root.fragment == null) }
    private val http = transport.newBuilder().followRedirects(false).followSslRedirects(false)
        .callTimeout(95, TimeUnit.SECONDS).readTimeout(90, TimeUnit.SECONDS).build()

    private fun request(path: String, query: Map<String, String>, body: JSONObject?, token: String?): Request {
        require(path.startsWith('/') && !path.startsWith("//") && !path.contains(".."))
        require(token == null || path in setOf("/sync", "/users/me", "/users/me/privacy", "/passport/logout"))
        val url = root.newBuilder().encodedPath("/ct$path").apply {
            query.forEach { (k, v) -> addQueryParameter(k, v) }
        }.build()
        return Request.Builder().url(url).header("Accept", "application/json")
            .header("User-Agent", "OpenCT/1 Android").apply {
                if (body != null) post(body.toString().toRequestBody("application/json; charset=utf-8".toMediaType()))
                token?.let { header("Authorization", "Bearer $it") }
            }.build()
    }

    suspend fun call(path: String, query: Map<String, String> = emptyMap(), body: JSONObject? = null, token: String? = null): JSONObject {
        val raw = execute(request(path, query, body, token))
        return try { JSONObject(raw) } catch (_: Exception) { throw IOException("影视服务返回了无效数据，请稍后重试") }
    }

    private suspend fun execute(request: Request): String = suspendCancellableCoroutine { next ->
        val call = http.newCall(request)
        next.invokeOnCancellation { call.cancel() }
        call.enqueue(object : Callback {
            override fun onFailure(call: Call, e: IOException) { if (next.isActive) next.resumeWithException(IOException("影视服务连接失败，请重试")) }
            override fun onResponse(call: Call, response: Response) {
                response.use { r ->
                    if (!next.isActive) return
                    try {
                        val raw = r.body?.string().orEmpty()
                        if (!r.isSuccessful) throw ApiError(r.code, "openct", null, when (r.code) {
                            401 -> "影视登录已失效，请重新连接云同步"
                            403 -> "影视服务拒绝访问（403），请稍后重试"
                            else -> "影视服务暂时不可用（${r.code}）"
                        })
                        next.resume(raw)
                    } catch (e: Exception) { if (next.isActive) next.resumeWithException(e) }
                }
            }
        })
    }

    suspend fun search(word: String, sources: List<JSONObject>, filter: Boolean, progress: (List<CtVideo>) -> Unit): CtSearch = suspendCancellableCoroutine { next ->
        val req = request("/api/search", mapOf("stream" to "1"), json("wd" to word,
            "sources" to JSONArray(sources), "filterAdult" to filter), null).newBuilder()
            .header("Accept", "application/x-ndjson").header("Accept-Encoding", "identity").build()
        val call = http.newCall(req)
        next.invokeOnCancellation { call.cancel() }
        call.enqueue(object : Callback {
            override fun onFailure(call: Call, e: IOException) { if (next.isActive) next.resumeWithException(IOException("搜索连接失败，请重试")) }
            override fun onResponse(call: Call, response: Response) {
                response.use { r ->
                    try {
                        if (!r.isSuccessful) throw IOException("搜索请求失败（${r.code}）")
                        val results = linkedMapOf<String, CtVideo>()
                        var failures = emptyList<JSONObject>()
                        var recognized = false
                        r.body?.charStream()?.buffered()?.use { reader ->
                            while (next.isActive) {
                                val line = reader.readLine() ?: break
                                val msg = runCatching { JSONObject(line) }.getOrNull() ?: continue
                                if (msg.value("type") in listOf("source", "done") || msg.has("list")) {
                                    recognized = true
                                    msg.optJSONArray("list")?.objects().orEmpty().map(CtVideo::parse)
                                        .filter { it.source.isNotBlank() && it.id.isNotBlank() }.forEach { results[it.key] = it }
                                    if (msg.value("type") == "source" && !msg.optBoolean("ok", true)) failures = failures + msg
                                    if (msg.has("failures")) failures = msg.optJSONArray("failures")?.objects().orEmpty()
                                    if (next.isActive) progress(results.values.toList())
                                }
                            }
                        }
                        if (!recognized) throw IOException("搜索没有返回有效结果，请重试")
                        if (next.isActive) next.resume(CtSearch(results.values.toList(), failures))
                    } catch (e: Exception) { if (next.isActive) next.resumeWithException(e) }
                }
            }
        })
    }

    suspend fun detail(video: CtVideo, source: JSONObject): CtDetail {
        val d = call("/api/detail", mapOf("id" to video.id, "source" to source.toString()))
        val info = d.optJSONObject("videoInfo") ?: throw IOException("片源没有返回影片详情，请尝试换源")
        val array = d.optJSONArray("episodes") ?: JSONArray()
        val episodes = (0 until array.length()).map { array.optString(it) }.filter { it.toHttpUrlOrNull()?.let { u -> u.username.isEmpty() && u.password.isEmpty() } == true }
        val parsed = CtVideo.parse(info.put("sourceKey", video.source).put("vodId", video.id)
            .put("sourceName", source.value("name")).put("total", episodes.size))
        val film = parsed.copy(
            videoQuality = ctKnownLabel(parsed.videoQuality).ifBlank { video.videoQuality },
            audioQuality = ctKnownLabel(parsed.audioQuality).ifBlank { video.audioQuality },
            rating = parsed.rating.ifBlank { video.rating },
            ratingSource = if (parsed.rating.isNotBlank()) parsed.ratingSource else video.ratingSource)
        return CtDetail(film, episodes,
            android.text.Html.fromHtml(info.value("desc"), android.text.Html.FROM_HTML_MODE_LEGACY).toString().trim())
    }

    suspend fun playlist(url: String): List<CtChannel> {
        require(url.toHttpUrlOrNull()?.let { it.username.isEmpty() && it.password.isEmpty() } == true) { "请输入 HTTP 或 HTTPS 播放列表地址" }
        return parseM3u(execute(request("/api/live/playlist", mapOf("url" to url, "format" to "m3u"), null, null)), url)
            .ifEmpty { throw IOException("没有解析到频道，请检查 M3U 地址") }
    }

    companion object {
        val ROOT = "https://tv.20110208.xyz".toHttpUrl()
        fun proxy(raw: String): String = ROOT.newBuilder().encodedPath("/ct/api/proxy").addQueryParameter("url", raw).build().toString()
        fun image(raw: String): String = if (raw.toHttpUrlOrNull() == null) "" else proxy(raw)
        fun parseM3u(text: String, base: String): List<CtChannel> {
            var name = ""; var group = "未分组"; var logo = ""
            val channels = mutableListOf<CtChannel>()
            for (row in text.lineSequence()) {
                val line = row.trim().removePrefix("\uFEFF")
                if (line.startsWith("#EXTINF:")) {
                    val attributes = Regex("([\\w-]+)=\"([^\"]*)\"").findAll(line.substringBefore(',')).associate { it.groupValues[1] to it.groupValues[2] }
                    name = line.substringAfter(',', "").ifBlank { attributes["tvg-name"].orEmpty() }
                    group = attributes["group-title"] ?: "未分组"; logo = attributes["tvg-logo"].orEmpty()
                } else if (line.isNotBlank() && !line.startsWith('#')) {
                    val url = base.toHttpUrlOrNull()?.resolve(line)
                    if (url != null && url.username.isEmpty() && url.password.isEmpty()) channels += CtChannel(name.ifBlank { "未命名频道" }, url.toString(), group, logo)
                    name = ""; group = "未分组"; logo = ""
                }
            }
            return channels.distinctBy { it.group to it.name }.take(5000)
        }
    }
}
