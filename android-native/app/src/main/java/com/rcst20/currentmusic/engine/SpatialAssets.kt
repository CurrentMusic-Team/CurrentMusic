package com.rcst20.currentmusic.engine

import android.app.Application
import android.net.Uri
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import okhttp3.HttpUrl
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONObject
import java.io.File
import java.io.IOException
import java.security.MessageDigest
import java.util.UUID
import java.util.concurrent.TimeUnit

/**
 * Runtime assets stay outside the APK. Every byte is verified against the server manifest before the
 * native decoder is initialised, and only compressed packets are cached on disk.
 */
internal object SpatialAssets {
    private const val ASSET_DIRECTORY = "av3a-runtime-v1"
    private const val PACKET_DIRECTORY = "av3a-packets"
    private const val MAX_TRACK_BYTES = 96L * 1024 * 1024
    private const val PACKETS_KEPT = 2
    private const val PACKET_MAX_AGE_MS = 24L * 60 * 60 * 1000

    /** Order matters: the JNI entry point takes hyper, frequency-domain, MCR and HOA tables. */
    private val ASSET_NAMES = listOf(
        "avs3a_hyper_model.bin", "avs3a_fd_tables.bin", "avs3a_mcr_rotations.bin", "avs3a_hoa_spatial_tables.bin"
    )

    private val mutex = Mutex()
    @Volatile private var initialized = false
    private val http = OkHttpClient.Builder()
        .followRedirects(false)
        .followSslRedirects(false)
        .connectTimeout(12, TimeUnit.SECONDS)
        .readTimeout(20, TimeUnit.SECONDS)
        .callTimeout(120, TimeUnit.SECONDS)
        .build()

    private fun digest(bytes: ByteArray): String = MessageDigest.getInstance("SHA-256").digest(bytes)
        .joinToString("") { "%02x".format(it.toInt() and 255) }

    suspend fun prepare(app: Application, base: HttpUrl, stream: Stream): Uri {
        ensure(app, base)
        return withContext(Dispatchers.IO) {
            val directory = File(app.cacheDir, PACKET_DIRECTORY).apply { mkdirs() }
            val now = System.currentTimeMillis()
            directory.listFiles()?.filter { it.lastModified() < now - PACKET_MAX_AGE_MS }?.forEach { it.delete() }
            directory.listFiles()?.filter { it.extension == "av3a" }?.sortedByDescending { it.lastModified() }
                ?.drop(PACKETS_KEPT)?.forEach { it.delete() }
            val id = UUID.randomUUID().toString()
            val source = File(directory, "$id.part")
            val output = File(directory, "$id.av3a")
            try {
                download(stream.url.toString(), source, MAX_TRACK_BYTES, "臻音音轨下载失败", "臻音音轨超过缓存上限")
                NativeSpatial.packAv3a(source.absolutePath, output.absolutePath)
                Uri.fromFile(output)
            } catch (error: Exception) {
                output.delete()
                throw error
            } finally {
                source.delete()
            }
        }
    }

    private suspend fun ensure(app: Application, base: HttpUrl) = mutex.withLock {
        if (initialized) return@withLock
        withContext(Dispatchers.IO) {
            if (!NativeSpatial.AVAILABLE) throw IOException("此安装包未包含空间音频解码器")
            val manifest = manifest(base)
            if (!manifest.optBoolean("enabled")) throw IOException("服务端未开放臻音解码资源")
            val directory = File(app.filesDir, ASSET_DIRECTORY).apply { mkdirs() }
            val buffers = ASSET_NAMES.map { name ->
                val spec = manifest.optJSONArray("assets")?.objects()?.firstOrNull { it.value("name") == name }
                    ?: throw IOException("解码资源清单缺少 $name")
                val size = spec.optInt("size", -1)
                val sha = spec.value("sha256")
                if (size <= 0 || sha.length != 64) throw IOException("解码资源清单无效")
                val target = File(directory, name)
                var bytes = target.takeIf { it.isFile && it.length() == size.toLong() }?.readBytes()
                if (bytes == null || digest(bytes) != sha) {
                    val url = base.newBuilder().addPathSegments("spatial/av3a/assets").addPathSegment(name).build()
                    val temporary = File(directory, "$name.tmp")
                    download(url.toString(), temporary, size.toLong(), "臻音解码资源暂不可用，请稍后重试", "解码资源大小不符")
                    bytes = temporary.readBytes()
                    if (bytes.size != size || digest(bytes) != sha) {
                        temporary.delete()
                        throw IOException("臻音解码资源校验失败")
                    }
                    if (!temporary.renameTo(target)) {
                        temporary.delete()
                        throw IOException("无法保存臻音解码资源")
                    }
                }
                bytes
            }
            NativeSpatial.initializeAssets(buffers[0], buffers[1], buffers[2], buffers[3])
            initialized = true
        }
    }

    private var checkedAt = -60_000L
    private var checkedBase: HttpUrl? = null
    private var manifestCache: JSONObject? = null

    suspend fun available(base: HttpUrl): Boolean {
        if (!NativeSpatial.AVAILABLE) return false
        if (initialized) return true
        return withContext(Dispatchers.IO) {
            try { manifest(base).optBoolean("enabled") }
            catch (_: IOException) { false }
            catch (_: org.json.JSONException) { false }
        }
    }

    @Synchronized
    private fun manifest(base: HttpUrl): JSONObject {
        val now = android.os.SystemClock.elapsedRealtime()
        if (base == checkedBase && now - checkedAt < 60_000) manifestCache?.let { return it }
        val url = base.newBuilder().addPathSegments("spatial/av3a/capabilities").build()
        val call = http.newCall(Request.Builder().url(url).build())
        call.timeout().timeout(3, TimeUnit.SECONDS)
        val body = call.execute().use { response ->
            if (!response.isSuccessful) throw IOException("臻音解码资源暂不可用，请稍后重试")
            response.body?.string() ?: throw IOException("解码资源清单为空")
        }
        val data = JSONObject(body)
        val files = data.optJSONArray("assets")?.objects().orEmpty()
        if (data.optBoolean("enabled") && !ASSET_NAMES.all { name ->
            files.any { it.value("name") == name && it.optInt("size") in 1..(64 * 1024 * 1024) &&
                it.value("sha256").matches(Regex("[0-9a-f]{64}")) }
        }) throw IOException("臻音资源清单不完整")
        checkedAt = now
        checkedBase = base
        manifestCache = data
        return data
    }

    private suspend fun download(url: String, target: File, limit: Long, failure: String, overflow: String) {
        http.newCall(Request.Builder().url(url).build()).execute().use { response ->
            if (!response.isSuccessful) throw IOException(failure)
            val body = response.body ?: throw IOException(failure)
            body.byteStream().use { input ->
                target.outputStream().use { output ->
                    val buffer = ByteArray(65536)
                    var total = 0L
                    while (true) {
                        currentCoroutineContext().ensureActive()
                        val count = input.read(buffer)
                        if (count < 0) break
                        total += count
                        if (total > limit) throw IOException(overflow)
                        output.write(buffer, 0, count)
                    }
                }
            }
        }
    }
}
