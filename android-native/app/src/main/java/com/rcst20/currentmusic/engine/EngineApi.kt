package com.rcst20.currentmusic.engine

import java.io.IOException
import java.util.concurrent.TimeUnit
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException
import kotlinx.coroutines.suspendCancellableCoroutine
import okhttp3.Call
import okhttp3.Callback
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.Response
import org.json.JSONArray
import org.json.JSONException
import org.json.JSONObject

internal fun json(vararg entries: Pair<String, Any?>) =
    JSONObject().apply { entries.forEach { (key, value) -> put(key, value) } }

internal fun JSONObject.value(key: String): String = if (isNull(key)) "" else optString(key)
internal fun JSONArray.objects(): List<JSONObject> = (0 until length()).mapNotNull(::optJSONObject)

internal enum class Provider(val label: String, val idPattern: Regex, val tiers: List<String>) {
    NETEASE("网易云音乐", Regex("[1-9][0-9]{0,18}"),
        listOf("dolby", "vivid", "jymaster", "sky", "jyeffect", "hires", "lossless", "exhigh", "higher", "standard")),
    KUGOU("酷狗概念版", Regex("[a-f0-9]{32}-[1-9][0-9]{0,14}"), listOf("lossless", "exhigh", "standard")),
    QQ("QQ 音乐", Regex("[a-zA-Z0-9]{1,64}"), listOf("lossless", "exhigh", "standard")),
    BILIBILI("哔哩哔哩", Regex("BV[a-zA-Z0-9]{10}:[1-9][0-9]{0,17}"), listOf("dolby", "standard"));

    val searchLimit: Int get() = if (this == NETEASE || this == BILIBILI) 100 else 60
    val wire: String get() = if (this == QQ) "qqmusic" else name.lowercase(java.util.Locale.ROOT)

    companion object {
        fun fromWire(wire: String): Provider? = entries.firstOrNull { it.wire == wire }
    }
}

internal fun qualityName(level: String, provider: Provider): String = when (level) {
    "auto" -> "自动 · 最高"
    "dolby" -> "杜比全景声"
    "vivid" -> "臻音全景声"
    "jymaster" -> "超清母带"
    "sky" -> "沉浸环绕声"
    "jyeffect" -> "高清臻音"
    "hires" -> "Hi-Res"
    "lossless" -> "无损"
    "exhigh" -> "极高 320 kbps"
    "higher" -> "较高 192 kbps"
    "standard" -> if (provider == Provider.BILIBILI) "标准 AAC" else "标准"
    "legacy" -> "旧版音源"
    "matched" -> "匹配音源"
    else -> "音质未报告"
}

internal data class Track(
    val provider: Provider, val id: String, val title: String, val artist: String,
    val artwork: String = "", val durationMs: Long = 0, val album: String = ""
)
internal data class SearchPage(val tracks: List<Track>, val nextOffset: Int?)
internal data class User(
    val name: String, val id: Long = 0, val username: String = "", val nickname: String = "",
    val avatar: String = "", val bio: String = "", val hasEmail: Boolean = false, val phone: String = "",
    val isAdmin: Boolean = false, val isSuper: Boolean = false, val isOwner: Boolean = false,
    val title: String = "", val level: Int = 0, val publicSquare: Boolean = true,
    val permissions: Set<String> = emptySet(), val createdAt: Long = 0, val ipRegion: String = "",
    val avatarDecoration: String = "", val isBot: Boolean = false, val passportUid: String = ""
)
internal data class Session(val token: String, val user: User)
internal data class Challenge(val token: String, val question: String?, val expiresInSeconds: Int)
internal sealed interface LoginOutcome {
    data class Authorized(val session: Session) : LoginOutcome
    data class Verify(val challenge: Challenge) : LoginOutcome
}

internal data class Stream(
    val url: HttpUrl,
    val tier: String,
    val source: Provider,
    val sourceTitle: String,
    val dash: Boolean,
    val codec: String,
    val expiresAt: Long?,
    val alternateHosts: List<String>
)

internal class ApiError(val status: Int, val code: String, val retryAfter: Long?, message: String) : IOException(message)

internal class EngineApi(
    val base: HttpUrl = ROOT,
    transport: OkHttpClient = OkHttpClient()
) {
    private val http = transport.newBuilder()
        .followRedirects(false)
        .followSslRedirects(false)
        .callTimeout(32, TimeUnit.SECONDS)
        .build()
    private val bangumiHttp = http.newBuilder()
        .readTimeout(30, TimeUnit.SECONDS)
        .build()
    private val importHttp = http.newBuilder()
        .readTimeout(65, TimeUnit.SECONDS)
        .callTimeout(75, TimeUnit.SECONDS)
        .build()

    init {
        require(base.isHttps && base.username.isEmpty() && base.password.isEmpty() &&
            base.query == null && base.fragment == null && !base.encodedPath.endsWith('/'))
    }

    suspend fun request(
        path: String,
        query: Map<String, String> = emptyMap(),
        body: JSONObject? = null,
        token: String? = null,
        qqSession: String? = null,
        method: String = if (body == null) "GET" else "POST",
        origin: String? = null
    ): JSONObject {
        require(path.startsWith('/') && !path.startsWith("//"))
        require(qqSession == null || token != null)
        require(origin == null || (path.startsWith("/auth/passkeys") && Regex("android:apk-key-hash:[A-Za-z0-9_-]{43}").matches(origin)))
        val url = base.newBuilder().apply {
            path.drop(1).split('/').forEach { addPathSegment(it) }
            query.forEach { (key, value) -> addQueryParameter(key, value) }
        }.build()
        val request = Request.Builder().url(url).header("Accept", "application/json")
            .header("User-Agent", "CurrentMusicEngineAndroid/1").apply {
            origin?.let { header("Origin", it) }
            token?.let { header("Authorization", "Bearer " + it) }
            qqSession?.let { header("X-QQ-Session", it) }
            method(method, body?.toString()?.toRequestBody(JSON))
        }.build()

        return suspendCancellableCoroutine { continuation ->
            val client = when (path) {
                "/library/v2/playlists/import" -> importHttp
                "/bilibili/v1/playback.bangumi.qualities", "/bilibili/v1/playback.bangumi.resolve" -> bangumiHttp
                else -> http
            }
            val call = client.newCall(request)
            continuation.invokeOnCancellation { call.cancel() }
            call.enqueue(object : Callback {
                override fun onFailure(call: Call, e: IOException) {
                    continuation.resumeWithException(ApiError(0, "network", null, "网络连接失败，请重试"))
                }

                override fun onResponse(call: Call, response: Response) {
                    val result = runCatching {
                        response.use {
                            val source = it.body?.source()
                            if (source?.request(MAX_RESPONSE_BYTES + 1) == true) {
                                throw ApiError(it.code, "response_size", null, "服务响应过大")
                            }
                            val payload = try { JSONObject(source?.readUtf8().orEmpty()) } catch (_: JSONException) { null }
                            if (!it.isSuccessful || payload == null) {
                                val message = payload?.value("error").orEmpty().take(180)
                                throw ApiError(
                                    it.code, payload?.value("code").orEmpty(),
                                    it.header("Retry-After")?.toLongOrNull(),
                                    message.ifBlank { "服务请求失败（HTTP ${it.code}）" }
                                )
                            }
                            payload
                        }
                    }
                    continuation.resumeWith(result)
                }
            })
        }
    }

    suspend fun login(path: String, fields: JSONObject): LoginOutcome {
        fields.put("device", "OpenCT")
        fields.put("platform", "android")
        return parseLogin(request("/auth/$path", body = fields))
    }

    suspend fun verify(challenge: Challenge, answer: String): LoginOutcome {
        val secret = if (challenge.question == null) "code" else "answer"
        val path = if (challenge.question == null) "2fa/login" else "security-question/login"
        return parseLogin(request("/auth/$path", body = json("challengeToken" to challenge.token, secret to answer)))
    }

    suspend fun user(token: String): User {
        val result = request("/auth/me", token = token)
        return parseUser(result.optJSONObject("user") ?: result)
    }

    suspend fun search(
        provider: Provider, input: String, offset: Int, token: String?, qq: String?
    ): SearchPage {
        val limit = 24
        val webQuery = mapOf("keywords" to input, "offset" to "$offset", "limit" to "$limit", "type" to "song")
        val operation = json("query" to input, "kind" to "song", "offset" to offset, "limit" to limit)
        val result = when (provider) {
            Provider.NETEASE -> request("/ncm/search", webQuery)
            Provider.QQ -> request("/qqmusic/search", webQuery, token = token.takeIf { qq != null }, qqSession = qq)
            Provider.KUGOU -> request("/kugou/v1/catalog.search", body = operation)
            Provider.BILIBILI -> request("/bilibili/v1/catalog.search", body = operation)
        }
        val rows = result.optJSONArray("songs") ?: result.optJSONArray("items") ?: JSONArray()
        val found = rows.objects().mapNotNull { parseTrack(provider, it) }
        val catalog = if (provider == Provider.NETEASE && offset == 0)
            result.optJSONArray("catalogSongs")?.objects().orEmpty().mapNotNull { parseTrack(provider, it) }
        else emptyList()
        val next = result.optInt("nextOffset", -1).takeIf { it > offset }
            ?: (offset + rows.length()).takeIf {
                it <= 1000 && rows.length() > 0 && result.optJSONObject("hasMore")?.optBoolean("song") == true
            }
        return SearchPage((catalog + found).distinctBy { it.id }, next)
    }

    suspend fun resolve(
        track: Track, tier: String, token: String, qq: String?, dolby: Boolean, vivid: Boolean,
        refresh: Boolean = false, preferDash: Boolean = false
    ): Stream {
        val data = when (track.provider) {
            Provider.NETEASE -> request("/ncm/song/url", buildMap {
                put("id", track.id)
                put("level", tier)
                if (dolby) {
                    put("supportsDolby", "1")
                    put("allowBilibili", "1")
                }
                put("alts", "1")
                if (!vivid) put("supportsVivid", "0")
                if (refresh) put("refresh", "1")
            }, token = token)
            Provider.QQ -> request("/qqmusic/song/url", mapOf("id" to track.id, "level" to tier),
                token = token, qqSession = qq)
            Provider.KUGOU -> request("/kugou/v1/playback.resolve",
                body = json("id" to track.id, "quality" to tier, "supportsDolby" to dolby), token = token)
            Provider.BILIBILI -> request("/bilibili/v1/playback.resolve", body = json(
                "id" to track.id, "quality" to tier, "supportsDolby" to dolby,
                "transport" to if (preferDash) "dash" else "m4a"
            ), token = token)
        }
        return parseStream(base, track.provider, data)
    }

    companion object {
        val ROOT = "https://music.20110208.xyz/cm".toHttpUrl()
        private val JSON = "application/json; charset=utf-8".toMediaType()
        private val neteaseEdge = Regex("m[0-9]{1,3}\\.music\\.126\\.net")
        private const val MAX_RESPONSE_BYTES = 4L * 1024 * 1024

        internal fun parseUser(data: JSONObject): User {
            val name = data.value("nickname").ifBlank { data.value("username") }
            if (name.isBlank()) throw ApiError(200, "invalid_user", null, "服务未返回用户资料")
            return User(name, data.optLong("id").coerceAtLeast(0), data.value("username"), data.value("nickname"),
                data.value("avatar"), data.value("bio"), data.optBoolean("hasEmail"), data.value("phone"),
                data.optBoolean("isAdmin"), data.optBoolean("isSuper"), data.optBoolean("isOwner"),
                data.value("title"), data.optInt("level"), data.optBoolean("publicSquare", true),
                createdAt = data.optLong("createdAt"), ipRegion = data.value("ipRegion"),
                avatarDecoration = data.value("avatarDecoration"), isBot = data.optBoolean("isBot"), passportUid = data.value("passportUid"))
        }

        internal fun parseLogin(data: JSONObject): LoginOutcome {
            val requiresQuestion = data.optBoolean("requiresSecurityQuestion")
            if (requiresQuestion || data.optBoolean("requires2FA")) {
                val key = data.value("challengeToken")
                val question = data.value("securityQuestion").takeIf { requiresQuestion }
                if (key.isBlank() || (requiresQuestion && question.isNullOrBlank())) {
                    throw ApiError(200, "invalid_challenge", null, "登录验证请求无效")
                }
                return LoginOutcome.Verify(Challenge(key, question, data.optInt("expiresIn", 300).coerceIn(1, 600)))
            }
            val token = data.value("token")
            val user = data.optJSONObject("user")
            if (token.isBlank() || user == null) {
                throw ApiError(200, "invalid_session", null, "服务未签发有效会话")
            }
            return LoginOutcome.Authorized(Session(token, parseUser(user)))
        }

        internal fun parseTrack(provider: Provider, data: JSONObject): Track? {
            val id = if (provider == Provider.QQ) data.value("qq_mid").ifBlank { data.value("id") }
                else data.value("id").ifBlank { data.value("ncm_id") }
            if (!provider.idPattern.matches(id)) return null
            val title = data.value("name").ifBlank { data.value("title") }
            val artist = (data.optJSONArray("artists") ?: data.optJSONArray("ar"))?.let { artists ->
                (0 until artists.length()).map { index ->
                    artists.optJSONObject(index)?.value("name") ?: artists.optString(index)
                }.filter(String::isNotBlank).joinToString(" / ")
            } ?: data.value("artists").ifBlank { data.value("uploader") }
            val artwork = data.value("artwork").ifBlank { data.value("pic") }.ifBlank { data.value("picUrl") }
                .ifBlank { (data.optJSONObject("al") ?: data.optJSONObject("album"))?.value("picUrl").orEmpty() }
            return Track(provider, id, title.ifBlank { "未命名曲目" }, artist, artwork,
                data.optLong("durationMs", data.optLong("duration", data.optLong("dt"))).coerceAtLeast(0),
                (data.optJSONObject("album") ?: data.optJSONObject("al"))?.value("name") ?: data.value("album"))
        }

        internal fun parseStream(base: HttpUrl, provider: Provider, data: JSONObject): Stream {
            val source = if (data.value("provider") == "bilibili") Provider.BILIBILI else provider
            val rawUrl = data.value("url")
            val original = rawUrl.toHttpUrlOrNull()
            val url = if (original != null && !original.isHttps && original.port == 80 &&
                source in setOf(Provider.QQ, Provider.NETEASE)) original.newBuilder().scheme("https").build() else original
            val ticket = source == Provider.BILIBILI || source == Provider.KUGOU
            val path = base.encodedPath + (if (source == Provider.BILIBILI) "/bilibili/media/" else "/kugou/media/")
            val trustedTicket = !ticket || (url != null && url.host == base.host && url.port == base.port &&
                url.query == null && url.encodedPath.startsWith(path) &&
                url.encodedPath.removePrefix(path).matches(Regex("[a-zA-Z0-9_-]{32}")))
            if (url == null || !url.isHttps || url.username.isNotEmpty() || url.password.isNotEmpty() ||
                url.fragment != null || !trustedTicket) {
                throw ApiError(200, "invalid_media", null, "服务未返回安全的媒体地址")
            }
            if (data.optBoolean("preview") || !data.isNull("freeTrialInfo")) {
                throw ApiError(422, "preview", null, "此曲目仅有试听资源")
            }
            val expiry = data.optLong("expireAt").takeIf { it > 0 }
                ?: data.optLong("expiresIn").takeIf { it in 1..86400 }?.let { System.currentTimeMillis() + it * 1000 }
            val hosts = data.optJSONArray("hosts")
            val edges = if (source == Provider.NETEASE && neteaseEdge.matches(url.host) && hosts != null) {
                (0 until minOf(hosts.length(), 8)).map { hosts.optString(it) }
                    .filter { it != url.host && neteaseEdge.matches(it) }.distinct().take(2)
            } else emptyList()
            return Stream(
                url, data.value("level").ifBlank { data.value("quality") }, source,
                data.value("sourceTitle"), data.value("format").equals("dash", ignoreCase = true),
                data.value("codecs").ifBlank { data.value("type") }, expiry, edges
            )
        }
    }
}
