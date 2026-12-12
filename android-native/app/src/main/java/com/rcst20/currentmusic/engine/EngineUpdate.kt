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
import kotlin.coroutines.coroutineContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import org.json.JSONArray
import org.json.JSONObject

internal enum class UpdateSource(
    val id: String,
    val label: String,
    val subtitle: String,
    val origin: String?
) {
    SERVER("server", "服务器源", "music.20110208.xyz · 主站公网直连", "https://music.20110208.xyz"),
    SERVER_ESA("server_esa", "国内加速源", "currentmusic.geekertao.com · 阿里云 ESA", "https://currentmusic.geekertao.com"),
    SERVER_CF("server_cf", "备用服务器源", "cm.bileizhen.top · 备用公网线路", "https://cm.bileizhen.top"),
    GITHUB("github", "GitHub Releases", "github.com · 官方发布附件", null);

    companion object {
        val default: UpdateSource = SERVER

        fun fromId(raw: String?): UpdateSource = entries.firstOrNull { it.id == raw } ?: default
    }
}

internal data class UpdateRelease(
    val name: String,
    val code: Long,
    val file: String,
    val size: Long,
    val sha256: String,
    val changelog: String = "",
    val githubUrl: String = ""
)

internal class EngineUpdates(private val context: Context) {
    private val client = OkHttpClient.Builder().followRedirects(false).followSslRedirects(false)
        .connectTimeout(12, TimeUnit.SECONDS).readTimeout(20, TimeUnit.SECONDS)
        .callTimeout(5, TimeUnit.MINUTES).build()
    private val prefs = context.getSharedPreferences("engine_updates", Context.MODE_PRIVATE)
    private val packageName = context.packageName
    private val packages = context.packageManager
    @Suppress("DEPRECATION")
    private val installed = packages.getPackageInfo(packageName, PackageManager.GET_SIGNATURES)
    val versionName: String = installed.versionName.orEmpty()
    @Suppress("DEPRECATION")
    private val versionCode: Long = if (android.os.Build.VERSION.SDK_INT >= 28) installed.longVersionCode
        else installed.versionCode.toLong()

    fun preferredSource(): UpdateSource = UpdateSource.fromId(prefs.getString("update_source", null))

    fun setPreferredSource(source: UpdateSource) {
        prefs.edit().putString("update_source", source.id).apply()
    }

    suspend fun latest(source: UpdateSource = preferredSource()): UpdateRelease? = withContext(Dispatchers.IO) {
        val origin = source.origin
        if (origin != null) fetchServerRelease(origin) else fetchGitHubRelease()
    }

    private fun fetchServerRelease(origin: String): UpdateRelease? {
        val request = Request.Builder().url("$origin/app/engine-android.json")
            .header("Cache-Control", "no-cache").header("Accept", "application/json").build()
        client.newCall(request).execute().use { response ->
            if (response.code == 404) return null
            val source = response.body?.source()
            if (!response.isSuccessful || source == null || source.request(16385)) {
                throw IOException("无法读取在线更新")
            }
            val data = JSONObject(source.readUtf8())
            if (data.value("packageName") != packageName) throw IOException("更新渠道与安装版本不匹配")
            val code = data.optLong("versionCode")
            val name = data.value("versionName")
            val file = data.value("fileName")
            val size = data.optLong("size")
            val hash = data.value("sha256")
            if (code < 1 || !name.matches(VERSION_REGEX) ||
                file != "currentmusic-engine-pocket-$code-$name.apk" ||
                size !in 1..MAX_APK_BYTES || !hash.matches(SHA256_REGEX)
            ) {
                throw IOException("在线更新信息无效")
            }
            val rawGithubUrl = data.opt("githubUrl") as? String
            val githubUrl = rawGithubUrl?.takeIf {
                it.startsWith(GITHUB_DOWNLOAD_PREFIX) && it.endsWith(".apk")
            }.orEmpty()
            return if (code <= versionCode) null else UpdateRelease(
                name = name,
                code = code,
                file = file,
                size = size,
                sha256 = hash,
                changelog = (data.opt("changelog") as? String)?.take(1200).orEmpty(),
                githubUrl = githubUrl
            )
        }
    }

    private fun fetchGitHubRelease(): UpdateRelease? {
        val request = Request.Builder().url(GITHUB_RELEASES_API)
            .header("Cache-Control", "no-cache")
            .header("Accept", "application/vnd.github+json")
            .header("User-Agent", "OpenCT-Updater")
            .build()
        client.newCall(request).execute().use { response ->
            if (response.code == 403 || response.code == 429) {
                throw IOException("GitHub 访问受限，建议切换到服务器源")
            }
            val source = response.body?.source()
            if (!response.isSuccessful || source == null || source.request(524_289)) {
                throw IOException("无法读取 GitHub 更新")
            }
            val releases = JSONArray(source.readUtf8())
            var best: UpdateRelease? = null
            for (i in 0 until releases.length()) {
                val rel = releases.optJSONObject(i) ?: continue
                if (rel.optBoolean("draft") || rel.optBoolean("prerelease")) continue
                val tag = rel.optString("tag_name")
                val tagMatch = TAG_REGEX.matchEntire(tag) ?: continue
                val tagVersion = tagMatch.groupValues[1]
                val assets = rel.optJSONArray("assets") ?: continue
                for (j in 0 until assets.length()) {
                    val asset = assets.optJSONObject(j) ?: continue
                    val fileName = asset.optString("name")
                    val assetMatch = ASSET_REGEX.matchEntire(fileName) ?: continue
                    val code = assetMatch.groupValues[1].toLongOrNull() ?: continue
                    val assetVersion = assetMatch.groupValues[2]
                    if (assetVersion != tagVersion) continue
                    val size = asset.optLong("size")
                    if (size !in 1..MAX_APK_BYTES) continue
                    val digestMatch = DIGEST_REGEX.matchEntire(asset.optString("digest")) ?: continue
                    val sha256 = digestMatch.groupValues[1]
                    val downloadUrl = asset.optString("browser_download_url")
                    if (!downloadUrl.startsWith(GITHUB_DOWNLOAD_PREFIX)) continue
                    if (best == null || code > best.code) {
                        val changelog = (rel.opt("body") as? String)?.trim()?.take(1200).orEmpty()
                        best = UpdateRelease(
                            name = assetVersion,
                            code = code,
                            file = fileName,
                            size = size,
                            sha256 = sha256,
                            changelog = changelog,
                            githubUrl = downloadUrl
                        )
                    }
                }
            }
            return best?.takeIf { it.code > versionCode }
        }
    }

    suspend fun download(
        release: UpdateRelease,
        source: UpdateSource = preferredSource(),
        progress: (Int) -> Unit
    ): File = withContext(Dispatchers.IO) {
        val folder = File(context.cacheDir, "engine-updates").apply { mkdirs() }
        val apk = File(folder, release.file)
        if (apk.isFile && apk.length() == release.size && hash(apk) == release.sha256) {
            verifyPackage(apk, release)
            return@withContext apk
        }
        val origin = source.origin
        val candidates = if (origin != null) {
            listOf(
                "$origin/cm/download/${release.file}" to false,
                "$origin/app/engine-download/${release.file}" to false
            )
        } else {
            val ghUrl = release.githubUrl.ifBlank {
                "${GITHUB_DOWNLOAD_PREFIX}opencm-v${release.name}/${release.file}"
            }
            listOf(ghUrl to true)
        }

        var lastError: IOException? = null
        for ((candidateUrl, allowRedirect) in candidates) {
            coroutineContext.ensureActive()
            try {
                return@withContext downloadCandidate(
                    folder = folder,
                    apk = apk,
                    release = release,
                    url = candidateUrl,
                    allowGitHubRedirect = allowRedirect,
                    progress = progress
                )
            } catch (e: IOException) {
                lastError = e
            }
        }
        throw lastError ?: IOException("下载失败")
    }

    private suspend fun downloadCandidate(
        folder: File,
        apk: File,
        release: UpdateRelease,
        url: String,
        allowGitHubRedirect: Boolean,
        progress: (Int) -> Unit
    ): File {
        val part = File.createTempFile("download-", ".apk", folder)
        try {
            val digest = MessageDigest.getInstance("SHA-256")
            openDownload(url, allowGitHubRedirect).use { response ->
                val body = response.body
                if (!response.isSuccessful || body == null ||
                    (body.contentLength() >= 0 && body.contentLength() != release.size)
                ) {
                    throw IOException("下载失败（HTTP ${response.code}）")
                }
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
            return apk
        } finally {
            part.delete()
        }
    }

    private fun openDownload(url: String, allowGitHubRedirect: Boolean): Response {
        var currentUrl = url.toHttpUrlOrNull()
            ?.takeIf { it.isHttps && it.username.isEmpty() && it.password.isEmpty() }
            ?: throw IOException("下载地址无效")
        if (!allowGitHubRedirect) {
            return client.newCall(Request.Builder().url(currentUrl).build()).execute()
        }
        var redirects = 0
        while (true) {
            val response = client.newCall(Request.Builder().url(currentUrl).build()).execute()
            if (response.code !in REDIRECT_CODES) {
                return response
            }
            val location = response.header("Location")
            response.close()
            if (location.isNullOrBlank() || redirects >= MAX_REDIRECTS) {
                throw IOException("下载重定向失败")
            }
            val nextUrl = currentUrl.resolve(location)
                ?.takeIf {
                    it.isHttps &&
                        it.username.isEmpty() &&
                        it.password.isEmpty() &&
                        isAllowedGitHubHost(it.host)
                }
                ?: throw IOException("下载重定向地址受限")
            currentUrl = nextUrl
            redirects++
        }
    }

    private fun isAllowedGitHubHost(host: String): Boolean =
        host == "github.com" ||
            host.endsWith(".githubusercontent.com") ||
            host.endsWith(".githubassets.com")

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

    private companion object {
        const val ORIGIN = "https://music.20110208.xyz"
        const val GITHUB_RELEASES_API = "https://api.github.com/repos/CurrentMusic-Team/CurrentMusic/releases?per_page=15"
        const val GITHUB_DOWNLOAD_PREFIX = "https://github.com/CurrentMusic-Team/CurrentMusic/releases/download/"
        const val MAX_APK_BYTES = 134_217_728L
        const val MAX_REDIRECTS = 5
        val REDIRECT_CODES = setOf(301, 302, 303, 307, 308)
        val VERSION_REGEX = Regex("[0-9]+\\.[0-9]+\\.[0-9]+")
        val SHA256_REGEX = Regex("[a-f0-9]{64}")
        val TAG_REGEX = Regex("^opencm-v([0-9]+\\.[0-9]+\\.[0-9]+)$")
        val ASSET_REGEX = Regex("^currentmusic-engine-pocket-([1-9][0-9]*)-([0-9]+\\.[0-9]+\\.[0-9]+)\\.apk$")
        val DIGEST_REGEX = Regex("^sha256:([a-f0-9]{64})$")
    }
}
