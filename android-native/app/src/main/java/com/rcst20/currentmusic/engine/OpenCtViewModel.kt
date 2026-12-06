package com.rcst20.currentmusic.engine

import android.app.Application
import android.net.ConnectivityManager
import android.net.Network
import android.net.Uri
import android.util.Base64
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import java.io.IOException
import java.security.MessageDigest
import java.security.SecureRandom
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import org.json.JSONArray
import org.json.JSONObject

internal data class CtState(
    val owner: Long = 0, val revision: Long = 0, val sources: List<JSONObject> = emptyList(),
    val videos: List<CtVideo> = emptyList(), val searching: Boolean = false, val searched: Boolean = false,
    val query: String = "", val failures: List<JSONObject> = emptyList(),
    val busy: Boolean = false, val message: String? = null,
    val sync: String = "尚未连接云同步", val connected: Boolean = false,
    val consent: JSONObject? = null, val sourceHealth: Map<String, String> = emptyMap()
)

internal class OpenCtViewModel(app: Application) : AndroidViewModel(app) {
    val api = OpenCtApi()
    private val _state = MutableStateFlow(CtState())
    val state = _state.asStateFlow()
    var store: OpenCtStore? = null; private set
    private var client: AccountClient? = null
    private var activeUser: User? = null
    private var owner = 0L
    private var accountRevision = -1L
    private var generation = 0L
    private var vault: SessionVault? = null
    private var session: String? = null
    private var searchSequence = 0L
    private var searchJob: Job? = null
    private var syncJob: Job? = null
    private var connectionJob: Job? = null
    private var healthJob: Job? = null
    private val syncLock = Mutex()
    private var pending: AuthorizationRequest? = null
    private var verifier = ""
    private val misses = mutableMapOf<String, Int>()
    private val quarantine = mutableMapOf<String, Long>()
    var videoPause: (() -> Unit)? = null
    var videoStop: (() -> Unit)? = null
    var videoAutoplay: ((Boolean) -> Unit)? = null
    var switchQuery by androidx.compose.runtime.mutableStateOf("")
    var switchIndex = -1
    fun pauseVideo() { videoPause?.invoke() }
    private var mutation = 0L

    fun bind(user: User?, revision: Long, client: AccountClient?) {
        if (owner == (user?.id ?: 0) && accountRevision == revision) return
        videoStop?.invoke()
        searchJob?.cancel(); syncJob?.cancel(); connectionJob?.cancel(); healthJob?.cancel()
        generation++; owner = user?.id ?: 0; accountRevision = revision; this.client = client; activeUser = user
        store = if (owner > 0) OpenCtStore(getApplication(), owner) else null
        vault = if (owner > 0) SessionVault(getApplication(), "openct_session_$owner") else null
        session = vault?.read()
        pending = null; verifier = ""; mutation = 0
        misses.clear(); quarantine.clear()
        _state.value = CtState(owner = owner, connected = session != null,
            sync = if (session != null) "等待同步" else "尚未连接云同步")
    }
    fun changed() { mutation++; _state.update { it.copy(revision = it.revision + 1) }; scheduleSync() }
    fun syncToken(): String = session ?: throw IOException("请先连接 CurrentTV 云同步")
    fun message(value: String?) { _state.update { it.copy(message = value) } }
    fun setting(name: String, default: Boolean) = store?.setting(name, default) ?: default
    fun setSetting(name: String, value: Boolean) { store?.setSetting(name, value); if (name == "autoplayNext") videoAutoplay?.invoke(value); changed() }
    fun toggleFavorite(video: CtVideo) {
        val s = store ?: return
        s.put("favorites", video.key, if (s.entry("favorites", video.key) == null) video.toJson() else null)
        changed()
    }
    fun remove(kind: String, key: String) { store?.put(kind, key, null); changed() }
    fun clear(kind: String) { store?.clear(kind); changed() }
    fun record(video: CtVideo, index: Int, position: Long, duration: Long) {
        if (video.source == "__live__" || position < 0) return
        store?.put("watch", video.key, video.toJson().put("index", index)
            .put("position", position / 1000).put("duration", duration.coerceAtLeast(0) / 1000))
        changed()
    }
    private fun scheduleSync() {
        if (session == null || syncJob?.isActive == true) return
        val gen = generation
        syncJob = viewModelScope.launch {
            // Throttle, rather than debounce: playback checkpoints must not postpone sync forever.
            delay(20_000)
            val before = mutation
            try { if (gen == generation) syncNow() } finally {
                if (gen == generation) { syncJob = null; if (mutation != before) scheduleSync() }
            }
        }
    }
    suspend fun sources(): List<JSONObject> {
        if (_state.value.sources.isNotEmpty()) return _state.value.sources
        val gen = generation
        val sources = api.call("/api/status").optJSONArray("defaultSources")?.objects().orEmpty()
        if (gen != generation) throw CancellationException()
        _state.update { it.copy(sources = sources) }
        return sources
    }
    fun enabled(source: JSONObject): Boolean = source.value("key") !in store?.list("disabledSources").orEmpty()
    fun quarantined(key: String) = (quarantine[key] ?: 0L) > System.currentTimeMillis()
    fun toggleSource(key: String) {
        val s = store ?: return
        val off = s.list("disabledSources").toMutableSet()
        if (!off.add(key)) off.remove(key)
        s.setList("disabledSources", off.toList()); changed()
    }
    fun search(word: String, only: String? = null) {
        val query = word.trim().take(200)
        if (query.isEmpty() || store == null) return
        searchJob?.cancel()
        val gen = generation
        val requestId = ++searchSequence
        val s = store!!
        s.setList("searchHistory", (listOf(query) + s.list("searchHistory")).distinct().take(20)); changed()
        _state.update { it.copy(query = query, searching = true, searched = true, videos = emptyList(), failures = emptyList(), message = null) }
        searchJob = viewModelScope.launch {
            try {
                val selected = sources().filter { enabled(it) && (only == null || it.value("key") == only) && !quarantined(it.value("key")) }
                if (selected.isEmpty()) throw IOException("暂无可用点播源，请在源管理中启用或测速恢复")
                val result = api.search(query, selected, setting("filterAdult", false)) { found ->
                    if (gen == generation && requestId == searchSequence) _state.update { it.copy(videos = found) }
                }
                ensureCurrent(gen)
                result.failures.forEach { failure ->
                    val key = failure.value("sourceKey")
                    misses[key] = (misses[key] ?: 0) + 1
                    if ((misses[key] ?: 0) >= 3) quarantine[key] = System.currentTimeMillis() + 600_000
                }
                selected.filter { src -> result.failures.none { it.value("sourceKey") == src.value("key") } }.forEach { misses.remove(it.value("key")) }
                _state.update { it.copy(videos = result.videos, failures = result.failures) }
            } catch (e: CancellationException) { throw e }
            catch (e: Exception) { if (gen == generation && requestId == searchSequence) message(e.message ?: "搜索失败，请重试") }
            finally { if (gen == generation && requestId == searchSequence) _state.update { it.copy(searching = false) } }
        }
    }
    fun clearSearchHistory() { store?.setList("searchHistory", emptyList()); changed() }
    suspend fun detail(video: CtVideo): CtDetail {
        val gen = generation
        val src = sources().firstOrNull { it.value("key") == video.source } ?: throw IOException("这个点播源已不可用，可按片名搜索其它来源")
        return api.detail(video, src).also { ensureCurrent(gen) }
    }
    fun testSources(sources: List<JSONObject>) {
        if (healthJob?.isActive == true) return
        val gen = generation
        healthJob = viewModelScope.launch {
            sources.chunked(4).forEach { group ->
                group.map { source -> async {
                    val key = source.value("key")
                    val text = try {
                        val result = api.call("/api/source/test", body = json("url" to source.value("url")))
                        if (result.optBoolean("ok")) { quarantine.remove(key); misses.remove(key); "可用 · ${result.optLong("ms")} ms" }
                        else "暂不可用"
                    } catch (e: CancellationException) { throw e } catch (_: Exception) { "检测失败" }
                    if (gen == generation) _state.update { it.copy(sourceHealth = it.sourceHealth + (key to text)) }
                } }.awaitAll()
            }
        }
    }
    fun addLive(name: String, url: String) {
        val parsed = url.trim().toHttpUrlOrNull()
        require(parsed != null && parsed.username.isEmpty() && parsed.password.isEmpty()) { "请输入有效的 HTTP 或 HTTPS 地址" }
        val s = store ?: return
        require(s.map("live").none { it.value("url") == url.trim() }) { "该直播源已存在" }
        val id = "ls${System.currentTimeMillis().toString(36)}"
        s.put("live", id, json("id" to id, "name" to name.trim().ifBlank { parsed.host }, "url" to url.trim())); changed()
    }
    fun connect(approve: Boolean = false) {
        val account = client ?: return
        if (connectionJob?.isActive == true) return
        val gen = generation
        connectionJob = viewModelScope.launch {
            _state.update { it.copy(busy = true, message = null) }
            try {
                if (!approve || pending == null) {
                    verifier = random(48)
                    val request = AuthorizationRequest(mapOf("response_type" to "code", "client_id" to CLIENT,
                        "redirect_uri" to REDIRECT, "scope" to "openid profile", "state" to random(24),
                        "code_challenge" to encode(MessageDigest.getInstance("SHA-256").digest(verifier.toByteArray(Charsets.US_ASCII))), "code_challenge_method" to "S256"))
                    val info = account.authorize(request)
                    ensureCurrent(gen)
                    require(info.value("state").isBlank() || info.value("state") == request.params["state"]) { "授权状态不匹配，请重试" }
                    pending = request
                    _state.update { it.copy(consent = info) }
                    return@launch
                }
                val request = pending!!
                val consent = _state.value.consent ?: throw IOException("请重新发起授权")
                val approved = account.approve(request.copy(params = request.params + ("scope" to consent.value("scope"))), true)
                ensureCurrent(gen)
                val target = request.verifiedReturn(REDIRECT, approved.value("redirect"))
                val callback = Uri.parse(target)
                require(callback.getQueryParameter("state") == request.params["state"]) { "授权状态不匹配" }
                val code = callback.getQueryParameter("code") ?: throw IOException("授权未完成，请重试")
                val result = EngineApi().request("/passport/token", body = json("grant_type" to "authorization_code", "client_id" to CLIENT,
                    "redirect_uri" to REDIRECT, "code" to code, "code_verifier" to verifier))
                ensureCurrent(gen)
                val access = result.value("access_token").ifBlank { throw IOException("通行证没有返回有效授权") }
                val user = activeUser ?: throw CancellationException()
                val data = api.call("/passport/login", body = json("access_token" to access,
                    "nickname" to user.name, "avatar" to user.avatar, "cm_uid" to user.id,
                    "username" to user.username, "bio" to user.bio, "avatar_decoration" to user.avatarDecoration,
                    "title" to user.title, "ip_region" to user.ipRegion))
                ensureCurrent(gen)
                val token = data.value("token").ifBlank { throw IOException("云同步服务没有返回有效会话") }
                if (vault?.save(token) != true) throw IOException("无法安全保存影视登录，请重试")
                session = token; pending = null; verifier = ""
                _state.update { it.copy(connected = true, consent = null, sync = "已连接，正在同步") }
                syncNow()
            } catch (e: CancellationException) { throw e }
            catch (e: Exception) { if (gen == generation) message(e.message ?: "连接失败，请重试") }
            finally { if (gen == generation) _state.update { it.copy(busy = false) } }
        }
    }
    fun dismissConsent() { if (!_state.value.busy) { pending = null; verifier = ""; _state.update { it.copy(consent = null) } } }
    suspend fun syncNow() = syncLock.withLock {
        val token = session ?: return@withLock
        val gen = generation
        val data = store ?: return@withLock
        val before = mutation
        _state.update { it.copy(sync = "正在同步…") }
        try {
            val pulled = api.call("/sync", token = token)
            ensureCurrent(gen)
            if (session != token) throw CancellationException()
            data.merge(pulled.optJSONObject("state") ?: JSONObject())
            val result = api.call("/sync", body = data.payload(), token = token)
            ensureCurrent(gen)
            if (session != token) throw CancellationException()
            data.merge(result.optJSONObject("state") ?: JSONObject())
            _state.update { it.copy(sync = "已同步", revision = it.revision + 1) }
        } catch (e: CancellationException) { throw e }
        catch (e: Exception) {
            if (gen == generation) {
                if (e is ApiError && e.status == 401) { session = null; vault?.clear() }
                _state.update { it.copy(connected = session != null, sync = e.message ?: "同步失败，本机数据已保留") }
            }
        }
        if (gen == generation && mutation != before) scheduleSync()
    }
    fun disconnect() {
        val token = session
        session = null; vault?.clear(); syncJob?.cancel(); connectionJob?.cancel(); pending = null; verifier = ""
        _state.update { it.copy(connected = false, consent = null, busy = false, sync = "已断开云同步，本机数据已保留") }
        if (token != null) viewModelScope.launch { runCatching { api.call("/passport/logout", body = json(), token = token) } }
    }
    private fun ensureCurrent(gen: Long) { if (gen != generation) throw CancellationException() }
    private val networks = app.getSystemService(ConnectivityManager::class.java)
    private val networkCallback = object : ConnectivityManager.NetworkCallback() {
        override fun onAvailable(network: Network) { viewModelScope.launch { delay(2000); if (session != null) syncNow() } }
    }
    init { networks.registerDefaultNetworkCallback(networkCallback) }
    override fun onCleared() { networks.unregisterNetworkCallback(networkCallback); super.onCleared() }
    companion object {
        const val CLIENT = "cs_app_d63d0a32fd5d"
        const val REDIRECT = "https://tv.20110208.xyz/app/auth/callback"
        private fun encode(bytes: ByteArray) = Base64.encodeToString(bytes, Base64.URL_SAFE or Base64.NO_WRAP or Base64.NO_PADDING)
        private fun random(bytes: Int) = encode(ByteArray(bytes).apply { SecureRandom().nextBytes(this) })
    }
}
