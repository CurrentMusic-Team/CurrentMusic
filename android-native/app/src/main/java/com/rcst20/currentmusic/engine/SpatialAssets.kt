package com.rcst20.currentmusic.engine

import android.app.Application
import android.net.Uri
import java.io.File
import java.io.IOException
import java.security.MessageDigest
import java.util.UUID
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import okhttp3.HttpUrl
import okhttp3.OkHttpClient
import okhttp3.Request

/** Runtime assets remain external to the APK. Each byte is verified before JNI initialization. */
internal object SpatialAssets {
    private data class Asset(val name: String, val size: Int, val sha: String)
    private val assets = listOf(
        Asset("avs3a_hyper_model.bin", 79930, "55d56a17dbfa22da21f2fa945ebe13824d246fe8b2669a63e0440316282ae068"),
        Asset("avs3a_fd_tables.bin", 43968, "6b8e25a332edf722c81c494c85ab57d90f145d1524fd808e01333e1c9a6d39d5"),
        Asset("avs3a_mcr_rotations.bin", 18432, "9fe0ece1f78509f66847b9b31c60efed6a2185b5ee533e0b17e66cf3b5df61bc"),
        Asset("avs3a_hoa_spatial_tables.bin", 6400, "641e93f65c86376815560119d6704064d33528ecddd331bab133f189164aec50")
    )
    private val mutex = Mutex()
    @Volatile private var initialized = false
    private val http = OkHttpClient.Builder().followSslRedirects(false)
        .connectTimeout(12, TimeUnit.SECONDS).readTimeout(20, TimeUnit.SECONDS)
        .callTimeout(120, TimeUnit.SECONDS).build()
    private fun digest(bytes: ByteArray) = MessageDigest.getInstance("SHA-256").digest(bytes)
        .joinToString("") { "%02x".format(it.toInt() and 255) }

    suspend fun ensure(app: Application, base: HttpUrl) = mutex.withLock {
        if (initialized) return@withLock
        withContext(Dispatchers.IO) {
            if (!NativeSpatial.AVAILABLE) throw IOException("此安装包未包含空间音频解码器")
            val directory = File(app.filesDir, "av3a-runtime-v1").apply { mkdirs() }
            val buffers = assets.map { asset ->
                val target = File(directory, asset.name)
                var bytes = target.takeIf { it.isFile && it.length() == asset.size.toLong() }?.readBytes()
                if (bytes == null || digest(bytes) != asset.sha) {
                    val url = base.newBuilder().addPathSegments("spatial/av3a/assets").addPathSegment(asset.name).build()
                    bytes = http.newCall(Request.Builder().url(url).build()).execute().use { response ->
                        if (!response.isSuccessful) throw IOException("臻音解码资源暂不可用，请稍后重试")
                        val body = response.body ?: throw IOException("解码资源为空")
                        body.byteStream().use { it.readNBytesBounded(asset.size) }
                    }
                    currentCoroutineContext().ensureActive()
                    if (bytes.size != asset.size || digest(bytes) != asset.sha) throw IOException("臻音解码资源校验失败")
                    val temporary = File(directory, asset.name + ".tmp")
                    temporary.writeBytes(bytes)
                    if (!temporary.renameTo(target)) throw IOException("无法保存臻音解码资源")
                }
                bytes ?: throw IOException("解码资源为空")
            }
            NativeSpatial.initializeAssets(buffers[0], buffers[1], buffers[2], buffers[3])
            initialized = true
        }
    }

    suspend fun prepare(app: Application, base: HttpUrl, stream: Stream): Uri {
        ensure(app, base)
        return withContext(Dispatchers.IO) {
            val directory = File(app.cacheDir, "av3a-packets").apply { mkdirs() }
            // Only compressed packets are cached, never a complete decoded PCM programme.
            directory.listFiles()?.filter { it.lastModified() < System.currentTimeMillis() - 86400000L }?.forEach { it.delete() }
            directory.listFiles()?.filter { it.extension == "av3a" }?.sortedByDescending { it.lastModified() }
                ?.drop(2)?.forEach { it.delete() }
            val id = UUID.randomUUID().toString()
            val source = File(directory, "$id.part")
            val output = File(directory, "$id.av3a")
            try {
                http.newCall(Request.Builder().url(stream.url).build()).execute().use { response ->
                    if (!response.isSuccessful) throw IOException("臻音音轨下载失败")
                    val body = response.body ?: throw IOException("臻音音轨为空")
                    if (body.contentLength() > MAX_TRACK_BYTES) throw IOException("臻音音轨超过 96 MB 缓存上限")
                    body.byteStream().use { input -> source.outputStream().use { destination ->
                        val buffer = ByteArray(65536); var total = 0L
                        while (true) {
                            currentCoroutineContext().ensureActive()
                            val count = input.read(buffer); if (count < 0) break
                            total += count
                            if (total > MAX_TRACK_BYTES) throw IOException("臻音音轨超过 96 MB 缓存上限")
                            destination.write(buffer, 0, count)
                        }
                    } }
                }
                currentCoroutineContext().ensureActive()
                NativeSpatial.packAv3a(source.absolutePath, output.absolutePath)
                currentCoroutineContext().ensureActive()
                Uri.fromFile(output)
            } catch (e: Exception) { output.delete(); throw e }
            finally { source.delete() }
        }
    }
    private fun java.io.InputStream.readNBytesBounded(size: Int): ByteArray {
        val output = java.io.ByteArrayOutputStream(size)
        val buffer = ByteArray(8192)
        while (true) {
            val count = read(buffer); if (count < 0) break
            if (output.size() + count > size) throw IOException("解码资源大小不符")
            output.write(buffer, 0, count)
        }
        return output.toByteArray()
    }
    private const val MAX_TRACK_BYTES = 96L * 1024 * 1024
}
