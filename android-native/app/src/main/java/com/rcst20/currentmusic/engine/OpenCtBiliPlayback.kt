@file:androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)
package com.rcst20.currentmusic.engine

import android.content.Context
import android.content.Intent
import android.media.MediaCodecList
import android.net.Uri
import android.view.Display
import android.view.WindowManager
import androidx.media3.datasource.DataSource
import androidx.media3.datasource.DataSpec
import androidx.media3.datasource.TransferListener
import java.io.IOException
import kotlinx.coroutines.*
import org.json.JSONArray
import org.json.JSONObject

internal data class CtBiliQuality(val quality: Int, val label: String)
internal data class CtBiliPlayInfo(val levels: List<CtBiliQuality> = emptyList(), val actual: Int = 0,
    val label: String = "", val error: String? = null)

@Suppress("DEPRECATION")
internal fun ctBiliCapabilities(context: Context): JSONObject {
    val types = mapOf("video/avc" to "avc", "video/hevc" to "hevc", "video/av01" to "av1")
    val codecs = mutableSetOf<String>()
    var maxWidth = 0; var maxHeight = 0
    var dolbyVisionDecoder = false
    runCatching {
        MediaCodecList(MediaCodecList.REGULAR_CODECS).codecInfos.filter { !it.isEncoder }.forEach { info ->
            if (info.supportedTypes.any { it.equals("video/dolby-vision", true) }) dolbyVisionDecoder = true
            info.supportedTypes.forEach { type -> types[type]?.let { family ->
                runCatching {
                    val video = info.getCapabilitiesForType(type).videoCapabilities ?: return@runCatching
                    codecs.add(family)
                    maxWidth = maxOf(maxWidth, video.supportedWidths.upper)
                    maxHeight = maxOf(maxHeight, video.supportedHeights.upper)
                }
            } }
        }
    }
    if (codecs.isEmpty()) codecs.add("avc")
    val hdr = runCatching {
        (context.getSystemService(Context.WINDOW_SERVICE) as WindowManager).defaultDisplay.hdrCapabilities?.supportedHdrTypes?.toList().orEmpty()
    }.getOrDefault(emptyList())
    return json("codecs" to JSONArray(codecs.toList()), "maxWidth" to maxWidth.coerceIn(1920, 16384),
        "maxHeight" to maxHeight.coerceIn(1080, 16384),
        "supportsHdr" to ("hevc" in codecs && hdr.any { it == Display.HdrCapabilities.HDR_TYPE_HDR10 || it == Display.HdrCapabilities.HDR_TYPE_HLG }),
        "supportsDolbyVision" to (dolbyVisionDecoder && "hevc" in codecs && Display.HdrCapabilities.HDR_TYPE_DOLBY_VISION in hdr))
}

internal fun ctOpenBili(context: Context, seasonId: Long? = null, epId: Long? = null) {
    val ref = epId?.takeIf { it > 0 }?.let { "ep$it" } ?: seasonId?.takeIf { it > 0 }?.let { "ss$it" } ?: return
    runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse("https://www.bilibili.com/bangumi/play/$ref"))) }
        .onFailure { android.widget.Toast.makeText(context, "没有可打开 B 站链接的应用", android.widget.Toast.LENGTH_SHORT).show() }
}

/** Only the opaque engine ticket reaches Media3; account credentials stay in AccountClient. */
internal class CtBiliDataSource(private val upstream: DataSource, private val tv: OpenCtViewModel) : DataSource {
    @Volatile private var resolving: Job? = null
    override fun addTransferListener(listener: TransferListener) = upstream.addTransferListener(listener)
    override fun open(dataSpec: DataSpec): Long {
        val uri = dataSpec.uri
        val selected = if (uri.scheme == "openct-bili") {
            val ep = uri.path?.removePrefix("/")?.toLongOrNull()
            val owner = uri.getQueryParameter("owner")?.toLongOrNull()
            val quality = uri.getQueryParameter("quality") ?: "auto"
            if (uri.host != "episode" || ep == null || ep <= 0 || owner == null) throw IOException("番剧播放引用无效")
            try {
                val url = runBlocking(Dispatchers.IO) {
                    resolving = coroutineContext[Job]
                    withTimeout(35_000) { tv.resolveBili(ep, quality, owner) }
                }
                dataSpec.withUri(Uri.parse(url))
            } catch (e: Exception) { throw IOException("番剧播放未完成，请查看播放提示", e) }
            finally { resolving = null }
        } else dataSpec
        return upstream.open(selected)
    }
    override fun read(buffer: ByteArray, offset: Int, length: Int) = upstream.read(buffer, offset, length)
    override fun getUri(): Uri? = upstream.uri
    override fun getResponseHeaders(): Map<String, List<String>> = upstream.responseHeaders
    override fun close() { resolving?.cancel(); upstream.close() }
    class Factory(private val upstream: DataSource.Factory, private val tv: OpenCtViewModel) : DataSource.Factory {
        override fun createDataSource(): DataSource = CtBiliDataSource(upstream.createDataSource(), tv)
    }
}
