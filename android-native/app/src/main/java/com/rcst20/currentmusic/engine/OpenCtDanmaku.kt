package com.rcst20.currentmusic.engine

import android.content.Context
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.media3.common.Player
import java.io.IOException
import java.util.concurrent.TimeUnit
import kotlin.math.max
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import okhttp3.*
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

internal data class CtBiliVideo(
    val id: String, val title: String, val uploader: String, val durationMs: Long,
    val artwork: String = "", val url: String = "", val kind: String = "video",
    val seasonId: Int = 0, val typeName: String = "", val epSize: Int = 0
)

internal data class CtBiliPart(val id: String, val title: String, val page: Int, val durationMs: Long)

internal data class CtDanmakuItem(
    val timeMs: Long, val mode: Int, val fontSize: Int, val color: String, val text: String
)

internal data class CtDanmakuMatch(
    val id: String, val title: String, val part: String, val page: Int, val offsetMs: Long = 0
) {
    fun toJson(): JSONObject = json("id" to id, "title" to title, "part" to part, "page" to page, "offsetMs" to offsetMs)
    companion object {
        private val PART = Regex("(?:BV[0-9A-Za-z]{10}:[1-9][0-9]{0,17}|ep:[1-9][0-9]{0,17})")
        fun parse(raw: String): CtDanmakuMatch? = runCatching {
            val o = JSONObject(raw)
            val id = o.value("id")
            if (!PART.matches(id)) null
            else CtDanmakuMatch(id, o.value("title"), o.value("part"), o.optInt("page", 1),
                o.optLong("offsetMs").coerceIn(-60_000L, 60_000L))
        }.getOrNull()
    }
}

/** Per-account local match between an OpenCT episode and a Bilibili BV/part. Not uploaded. */
internal class OpenCtDanmakuStore(context: Context, owner: Long) {
    private val prefs = context.getSharedPreferences("openct_danmaku_$owner", Context.MODE_PRIVATE)
    private fun key(videoKey: String, index: Int) = "$videoKey#$index"
    fun get(videoKey: String, index: Int): CtDanmakuMatch? =
        prefs.getString(key(videoKey, index), null)?.let(CtDanmakuMatch::parse)
    fun put(videoKey: String, index: Int, match: CtDanmakuMatch) =
        prefs.edit().putString(key(videoKey, index), match.toJson().toString()).apply()
    fun remove(videoKey: String, index: Int) = prefs.edit().remove(key(videoKey, index)).apply()
}

internal class OpenCtDanmakuClient {
    private val http = OkHttpClient.Builder().followRedirects(false).followSslRedirects(false)
        .connectTimeout(12, TimeUnit.SECONDS).readTimeout(60, TimeUnit.SECONDS)
        .callTimeout(70, TimeUnit.SECONDS).build()
    private val cache = object : LinkedHashMap<String, List<CtDanmakuItem>>(8, .75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, List<CtDanmakuItem>>?) = size > 12
    }

    private suspend fun post(path: String, body: JSONObject): JSONObject = suspendCancellableCoroutine { next ->
        val request = Request.Builder().url("$BASE/$path")
            .header("Accept", "application/json")
            .header("User-Agent", "OpenCT/1 Android")
            .post(body.toString().toRequestBody("application/json; charset=utf-8".toMediaType()))
            .build()
        val call = http.newCall(request)
        next.invokeOnCancellation { call.cancel() }
        call.enqueue(object : Callback {
            override fun onFailure(call: Call, e: IOException) {
                if (next.isActive) next.resumeWithException(IOException("B 站弹幕服务连接失败"))
            }
            override fun onResponse(call: Call, response: Response) {
                response.use { r ->
                    if (!next.isActive) return
                    try {
                        val source = r.body?.source()
                        if (source != null && source.request(6_000_001)) throw IOException("弹幕数据过大")
                        val raw = source?.readUtf8().orEmpty()
                        val data = runCatching { JSONObject(raw) }.getOrNull()
                            ?: throw IOException("B 站弹幕服务返回了无效数据")
                        if (!r.isSuccessful) throw IOException(data.value("error").ifBlank { "B 站弹幕暂时不可用" })
                        next.resume(data)
                    } catch (e: Exception) {
                        if (next.isActive) next.resumeWithException(e)
                    }
                }
            }
        })
    }

    private suspend fun <T> attempt(block: suspend () -> T): T? = try {
        block()
    } catch (e: CancellationException) {
        throw e
    } catch (_: Exception) {
        null
    }

    suspend fun search(title: String): List<CtBiliVideo> = coroutineScope {
        val videos = async { attempt { searchVideos(title) } }
        val bangumi = async { attempt { searchBangumi(title) } }
        val v = videos.await()
        val b = bangumi.await()
        if (v == null && b == null) throw IOException("B 站搜索失败，请稍后重试")
        b.orEmpty() + v.orEmpty()
    }

    private suspend fun searchVideos(title: String): List<CtBiliVideo> {
        val data = post("catalog.search", json("query" to title.take(100), "kind" to "mv", "limit" to 10))
        return data.optJSONArray("items")?.objects().orEmpty().mapNotNull { row ->
            val id = row.value("id")
            if (!id.matches(Regex("BV[0-9A-Za-z]{10}:[1-9][0-9]{0,17}"))) null
            else CtBiliVideo(id, row.value("name").ifBlank { row.value("title") }, row.value("uploader"),
                row.optLong("durationMs"), row.value("artwork"), row.value("originalUrl"))
        }
    }

    private suspend fun searchBangumi(title: String): List<CtBiliVideo> {
        val data = post("catalog.bangumi.search", json("query" to title.take(100), "page" to 1))
        return data.optJSONArray("items")?.objects().orEmpty().mapNotNull { row ->
            val seasonId = row.optInt("seasonId")
            if (seasonId <= 0) null
            else CtBiliVideo("ss:$seasonId", row.value("title"), "", 0, row.value("cover"),
                row.value("url"), "bangumi", seasonId, row.value("typeName"), row.optInt("epSize"))
        }
    }

    suspend fun parts(video: CtBiliVideo): List<CtBiliPart> =
        if (video.kind == "bangumi") episodes(video.seasonId) else parts(video.id)

    private suspend fun parts(id: String): List<CtBiliPart> {
        val data = post("catalog.video", json("id" to id))
        return data.optJSONArray("parts")?.objects().orEmpty().mapNotNull { row ->
            val partId = row.value("id")
            if (!partId.matches(Regex("BV[0-9A-Za-z]{10}:[1-9][0-9]{0,17}"))) null
            else CtBiliPart(partId, row.value("partTitle").ifBlank { row.value("name") },
                row.optInt("page", 1), row.optLong("durationMs"))
        }
    }

    private suspend fun episodes(seasonId: Int): List<CtBiliPart> {
        val data = post("catalog.bangumi.episodes", json("seasonId" to seasonId))
        return data.optJSONArray("items")?.objects().orEmpty().mapNotNull { row ->
            val epId = row.optInt("epId")
            if (epId <= 0) null
            else CtBiliPart("ep:$epId", row.value("title"), row.optInt("page", 1), 0)
        }
    }

    suspend fun comments(id: String): List<CtDanmakuItem> {
        synchronized(cache) { cache[id] }?.let { return it }
        val data = if (id.startsWith("ep:")) {
            val epId = id.removePrefix("ep:").toLongOrNull() ?: throw IOException("番剧剧集标识无效")
            post("catalog.bangumi.danmaku", json("epId" to epId))
        } else {
            post("catalog.danmaku", json("id" to id))
        }
        if (data.optBoolean("closed")) return emptyList()
        val items = data.optJSONArray("items")?.objects().orEmpty().mapNotNull { row ->
            val time = row.optLong("timeMs").coerceAtLeast(0)
            val mode = row.optInt("mode", 1)
            val text = row.value("text").replace('\n', ' ').replace('\r', ' ').trim().take(80)
            val color = row.value("color").lowercase()
            if (text.isBlank() || mode !in listOf(1, 4, 5, 6) || !color.matches(Regex("[0-9a-f]{6}"))) null
            else CtDanmakuItem(time, mode, row.optInt("fontSize", 25).coerceIn(12, 64), color, text)
        }
        synchronized(cache) { cache[id] = items }
        return items
    }

    private companion object { const val BASE = "https://music.20110208.xyz/cm/bilibili/v1" }
}

/** Renders only the visible comments; caller supplies a padded area away from the control bars. */
@Composable
internal fun CtDanmakuOverlay(
    comments: List<CtDanmakuItem>, player: Player?, enabled: Boolean, offsetMs: Long,
    modifier: Modifier = Modifier
) {
    if (!enabled || player == null) return
    var position by remember(player) { mutableLongStateOf(player.currentPosition) }
    LaunchedEffect(player, enabled) {
        while (true) {
            position = player.currentPosition
            delay(50)
        }
    }
    val density = LocalDensity.current
    val paint = remember {
        android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply {
            typeface = android.graphics.Typeface.DEFAULT_BOLD
            setShadowLayer(3f, 0f, 1f, android.graphics.Color.BLACK)
        }
    }
    val colors = remember { mutableMapOf<String, Int>() }
    Canvas(modifier.fillMaxSize().clearAndSetSemantics {}) {
        val now = position + offsetMs
        val laneHeight = with(density) { 24.sp.toPx() }
        val top = with(density) { 6.dp.toPx() }
        val bottom = size.height - with(density) { 6.dp.toPx() }
        val lanes = max(1, ((bottom - top) / laneHeight).toInt())
        val laneUntil = LongArray(lanes)
        var drawn = 0
        for (comment in comments) {
            if (drawn >= 100) break
            val delta = now - comment.timeMs
            if (delta < -300) continue
            if (comment.mode in listOf(4, 5)) {
                if (delta < 0 || delta > 4_000) continue
            } else if (delta < 0 || delta > 9_000) continue
            paint.textSize = with(density) { comment.fontSize.sp.toPx() }
            paint.color = colors.getOrPut(comment.color) {
                runCatching { android.graphics.Color.parseColor("#${comment.color}") }
                    .getOrDefault(android.graphics.Color.WHITE)
            }
            val width = paint.measureText(comment.text)
            val lane = (comment.text.hashCode() and Int.MAX_VALUE) % lanes
            val y = top + lane * laneHeight + paint.textSize
            if (comment.mode == 5) {
                if (now < laneUntil[lane]) continue
                laneUntil[lane] = now + 1_500
                drawContext.canvas.nativeCanvas.drawText(comment.text, (size.width - width) / 2, y, paint)
            } else if (comment.mode == 4) {
                if (now < laneUntil[lane]) continue
                laneUntil[lane] = now + 1_500
                drawContext.canvas.nativeCanvas.drawText(comment.text, (size.width - width) / 2,
                    bottom - (lanes - 1 - lane) * laneHeight, paint)
            } else {
                if (now < laneUntil[lane]) continue
                laneUntil[lane] = now + 1_100
                val x = size.width - (delta / 9_000f) * (size.width + width)
                drawContext.canvas.nativeCanvas.drawText(comment.text, x, y, paint)
            }
            drawn++
        }
    }
}

@Composable
internal fun CtDanmakuSheet(
    title: String, current: CtDanmakuMatch?, enabled: Boolean, client: OpenCtDanmakuClient,
    onEnabled: (Boolean) -> Unit, onSave: (CtDanmakuMatch) -> Unit, onDismiss: () -> Unit
) {
    val scope = rememberCoroutineScope()
    var matching by remember { mutableStateOf(current == null) }
    var query by remember { mutableStateOf(title) }
    var results by remember { mutableStateOf(emptyList<CtBiliVideo>()) }
    var selected by remember { mutableStateOf<CtBiliVideo?>(null) }
    var parts by remember { mutableStateOf(emptyList<CtBiliPart>()) }
    var loading by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    var offset by remember(current?.id) { mutableFloatStateOf((current?.offsetMs ?: 0L) / 1000f) }

    fun search() {
        loading = true; error = null; selected = null; parts = emptyList()
        scope.launch {
            try { results = client.search(query) }
            catch (e: CancellationException) { throw e }
            catch (e: Exception) { error = e.message ?: "搜索失败" }
            finally { loading = false }
        }
    }

    LaunchedEffect(Unit) { if (current == null) search() }

    GlassSheet(onDismissRequest = onDismiss) {
        LazyColumn(Modifier.fillMaxWidth().heightIn(max = 580.dp), contentPadding = PaddingValues(20.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)) {
            item {
                Text("B 站弹幕", style = MaterialTheme.typography.titleLarge)
                Text("按标题搜索视频与番剧；番剧也可粘贴 ss/ep 链接或 ID。只在本机保存匹配。",
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            if (current != null && !matching) {
                item {
                    Surface(shape = RoundedCornerShape(16.dp), color = MaterialTheme.colorScheme.surfaceContainer) {
                        Column(Modifier.fillMaxWidth().padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            Text(current.title, style = MaterialTheme.typography.titleSmall, maxLines = 2, overflow = TextOverflow.Ellipsis)
                            Text("${current.part.ifBlank { "分 P ${current.page}" }} · ${current.id}",
                                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                }
                item {
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        Text("显示弹幕", Modifier.weight(1f))
                        Switch(enabled, onEnabled)
                    }
                }
                item {
                    Text("时间偏移 · ${"%.0f".format(offset)} 秒", style = MaterialTheme.typography.bodySmall)
                    Slider(offset, { offset = it }, valueRange = -60f..60f, steps = 119,
                        modifier = Modifier.fillMaxWidth())
                }
                item {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Button(onClick = { onSave(current.copy(offsetMs = (offset * 1000).toLong())) }) { Text("保存偏移") }
                        OutlinedButton(onClick = { matching = true; results = emptyList() }) { Text("重新匹配") }
                    }
                }
            } else {
            item {
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(query, { if (it.length <= 100) query = it }, label = { Text("搜索 B 站视频 / 番剧") },
                        singleLine = true, modifier = Modifier.weight(1f))
                    Button(onClick = { search() }, enabled = !loading && query.isNotBlank()) { Text("搜索") }
                }
            }
            if (loading) item { LinearProgressIndicator(Modifier.fillMaxWidth()) }
            error?.let { message -> item { CtMessage(message, error = true) { search() } } }
            if (selected == null) {
                items(results, key = { it.kind + ":" + it.id }) { row ->
                    Surface(onClick = {
                        selected = row; loading = true; error = null
                        scope.launch {
                            try { parts = client.parts(row) }
                            catch (e: CancellationException) { throw e }
                            catch (e: Exception) { error = e.message ?: "读取分 P 失败" }
                            finally { loading = false }
                        }
                    }, shape = RoundedCornerShape(14.dp), color = MaterialTheme.colorScheme.surfaceContainer) {
                        Column(Modifier.fillMaxWidth().padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Text(row.title, style = MaterialTheme.typography.titleSmall, maxLines = 2, overflow = TextOverflow.Ellipsis)
                            val info = if (row.kind == "bangumi") listOf(row.typeName.ifBlank { "番剧" },
                                if (row.epSize > 0) "${row.epSize} 集" else "番剧").distinct()
                            else listOf(row.uploader, ctTime(row.durationMs / 1000))
                            Text(info.filter(String::isNotBlank).joinToString(" · "),
                                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                }
            } else {
                item {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        IconButton(onClick = { selected = null; parts = emptyList() }) {
                            Icon(painterResource(R.drawable.ic_back), "返回搜索结果")
                        }
                        Text(selected?.title.orEmpty(), style = MaterialTheme.typography.titleSmall, maxLines = 2,
                            overflow = TextOverflow.Ellipsis)
                    }
                }
                items(parts, key = { it.id }) { part ->
                    Surface(onClick = {
                        val row = selected
                        if (row != null) onSave(CtDanmakuMatch(part.id, row.title, part.title, part.page, (offset * 1000).toLong()))
                    }, shape = RoundedCornerShape(14.dp), color = MaterialTheme.colorScheme.surfaceContainer) {
                        Row(Modifier.fillMaxWidth().padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
                            Column(Modifier.weight(1f)) {
                                Text("P${part.page} · ${part.title}", style = MaterialTheme.typography.titleSmall)
                                Text(ctTime(part.durationMs / 1000), style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                            Icon(painterResource(R.drawable.ic_chevron), null, Modifier.size(18.dp))
                        }
                    }
                }
            }
            }
        }
    }
}
