package com.rcst20.currentmusic.engine

import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.provider.Settings
import androidx.core.content.FileProvider
import java.io.File
import java.io.IOException
import java.security.MessageDigest
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONObject
import kotlin.coroutines.coroutineContext

internal data class UpdateRelease(val name: String, val code: Long, val file: String, val size: Long, val sha256: String, val changelog: String = "")

internal class EngineUpdates(private val context: Context) {
    private val client = OkHttpClient.Builder().followRedirects(false).followSslRedirects(false)
        .connectTimeout(12, TimeUnit.SECONDS).readTimeout(20, TimeUnit.SECONDS)
        .callTimeout(5, TimeUnit.MINUTES).build()
    private val packageName = context.packageName
    private val packages = context.packageManager
    @Suppress("DEPRECATION")
    private val installed = packages.getPackageInfo(packageName, PackageManager.GET_SIGNATURES)
    val versionName: String = installed.versionName.orEmpty()
    @Suppress("DEPRECATION")
    private val versionCode: Long = if (android.os.Build.VERSION.SDK_INT >= 28) installed.longVersionCode
        else installed.versionCode.toLong()

    suspend fun latest(): UpdateRelease? = withContext(Dispatchers.IO) {
        val request = Request.Builder().url("$ORIGIN/app/engine-android.json")
            .header("Cache-Control", "no-cache").header("Accept", "application/json").build()
        client.newCall(request).execute().use { response ->
            if (response.code == 404) return@withContext null
            val source = response.body?.source()
            if (!response.isSuccessful || source == null || source.request(16385)) throw IOException("无法读取在线更新")
            val data = JSONObject(source.readUtf8())
            if (data.value("packageName") != packageName) throw IOException("更新渠道与安装版本不匹配")
            val code = data.optLong("versionCode")
            val name = data.value("versionName")
            val file = data.value("fileName")
            val size = data.optLong("size")
            val hash = data.value("sha256")
            if (code < 1 || !name.matches(Regex("[0-9]+\\.[0-9]+\\.[0-9]+")) ||
                file != "currentmusic-engine-pocket-$code-$name.apk" ||
                size !in 1..134_217_728L || !hash.matches(Regex("[a-f0-9]{64}"))) {
                throw IOException("在线更新信息无效")
            }
            if (code <= versionCode) null else UpdateRelease(name, code, file, size, hash,
                (data.opt("changelog") as? String)?.take(1200).orEmpty())
        }
    }

    suspend fun download(release: UpdateRelease, progress: (Int) -> Unit): File = withContext(Dispatchers.IO) {
        val folder = File(context.cacheDir, "engine-updates").apply { mkdirs() }
        val apk = File(folder, release.file)
        if (apk.isFile && apk.length() == release.size && hash(apk) == release.sha256) {
            verifyPackage(apk, release)
            return@withContext apk
        }
        val part = File.createTempFile("download-", ".apk", folder)
        try {
            val digest = MessageDigest.getInstance("SHA-256")
            val request = Request.Builder().url("$ORIGIN/cm/download/${release.file}").build()
            client.newCall(request).execute().use { response ->
                val body = response.body
                if (!response.isSuccessful || body == null ||
                    (body.contentLength() >= 0 && body.contentLength() != release.size)) throw IOException("下载失败")
                body.byteStream().use { input ->
                    part.outputStream().use { out ->
                        val buffer = ByteArray(64 * 1024)
                        var written = 0L
                        var reported = -1
                        while (true) {
                            coroutineContext.ensureActive()
                            val n = input.read(buffer)
                            if (n < 0) break
                            written += n
                            if (written > release.size) throw IOException("安装包长度不符")
                            out.write(buffer, 0, n)
                            digest.update(buffer, 0, n)
                            val percent = (written * 100 / release.size).toInt()
                            if (percent != reported) {
                                reported = percent
                                withContext(Dispatchers.Main) { progress(percent) }
                            }
                        }
                        if (written != release.size) throw IOException("安装包下载不完整")
                    }
                }
            }
            if (digest.digest().hex() != release.sha256) throw IOException("安装包校验失败")
            verifyPackage(part, release)
            if (!part.renameTo(apk)) throw IOException("无法保存安装包")
            folder.listFiles()?.filter { it.extension == "apk" && it != apk }?.forEach { it.delete() }
            apk
        } finally {
            part.delete()
        }
    }

    @Suppress("DEPRECATION")
    private fun verifyPackage(file: File, release: UpdateRelease) {
        val archive = packages.getPackageArchiveInfo(file.absolutePath, PackageManager.GET_SIGNATURES)
            ?: throw IOException("无法识别安装包")
        val code = if (android.os.Build.VERSION.SDK_INT >= 28) archive.longVersionCode else archive.versionCode.toLong()
        val existing = installed.signatures?.map { it.toCharsString() }.orEmpty().toSet()
        val proposed = archive.signatures?.map { it.toCharsString() }.orEmpty().toSet()
        if (archive.packageName != packageName || code != release.code || existing.isEmpty() || existing != proposed) {
            throw IOException("安装包身份或签名不匹配")
        }
    }

    fun install(file: File): Boolean {
        if (!packages.canRequestPackageInstalls()) {
            context.startActivity(Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, Uri.parse("package:$packageName")))
            return false
        }
        val uri = FileProvider.getUriForFile(context, "$packageName.updates", file)
        context.startActivity(Intent(Intent.ACTION_VIEW).setDataAndType(uri, "application/vnd.android.package-archive")
            .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION))
        return true
    }

    private fun hash(file: File): String {
        val digest = MessageDigest.getInstance("SHA-256")
        file.inputStream().use { input ->
            val buffer = ByteArray(64 * 1024)
            while (true) {
                val n = input.read(buffer)
                if (n < 0) break
                digest.update(buffer, 0, n)
            }
        }
        return digest.digest().hex()
    }

    private fun ByteArray.hex() = joinToString("") { "%02x".format(it.toInt() and 255) }

    private companion object { const val ORIGIN = "https://music.20110208.xyz" }
}
