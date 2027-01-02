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
    val query: String = "", val searchMessage: String? = null, val failures: List<JSONObject> = emptyList(),
    val busy: Boolean = false, val message: String? = null,
    val sync: String = "尚未连接云同步", val connected: Boolean = false,
    val consent: JSONObject? = null, val bangumiPlayback: Boolean = false, val biliNotice: String? = null, val sourceHealth: Map<String, String> = emptyMap(),
    val syncKeys: List<String> = emptyList(), val timings: Map<String, CtSourceTiming> = emptyMap(),
    val biliLocalConnected: Boolean = false, val biliLocalName: String = "",
    val biliLocalVip: Boolean = false, val biliLocalVipLabel: String = "",
    val biliDirectPreferred: Boolean = true
)

internal class OpenCtViewModel(app: Application) : AndroidViewModel(app) {
    val api = OpenCtApi()
    val bili = OpenCtBiliApi.shared
    val metadata = OpenCtMetadata()
    private val stylePrefs by lazy {
        getApplication<Application>().getSharedPreferences("engine_style", android.content.Context.MODE_PRIVATE)
    }
    private val _biliPlayback = MutableStateFlow<Map<Long, CtBiliPlayInfo>>(emptyMap())
    val biliPlayback = _biliPlayback.asStateFlow()
    @Volatile var biliQuality = "auto"; private set
    private val biliFailed = java.util.concurrent.ConcurrentHashMap<Long, Set<Int>>()
    private val directTracks = java.util.concurrent.ConcurrentHashMap<String, CtBiliDirectTrack>()
    private var biliAccountStore: OpenCtBiliAccountStore? = null
    @Volatile private var biliAccount: CtBiliLocalAccount? = null
    var videoQuality: ((String) -> Unit)? = null
    fun resetBiliQuality() { biliQuality = "auto"; biliFailed.clear() }
    fun selectBiliQuality(value: String) {
        if (value != "auto" && value.toIntOrNull()?.takeIf { it > 0 } == null) return
        biliQuality = value; biliFailed.clear(); videoQuality?.invoke(value)
    }
    fun registerDirectTrack(token: String, track: CtBiliDirectTrack) {
        val now = android.os.SystemClock.elapsedRealtime()
        directTracks.entries.removeIf { it.value.expiresAtMs <= now }
        if (directTracks.size > 48) directTracks.clear()
        directTracks[token] = track
    }
    fun directTrack(token: String): CtBiliDirectTrack? = directTracks[token]
    fun shouldUseLocalBiliDirect(): Boolean = biliAccount != null && _state.value.biliDirectPreferred
    fun canPlayBiliInApp(): Boolean = _state.value.bangumiPlayback || shouldUseLocalBiliDirect()
    fun saveLocalBiliAccount(account: CtBiliLocalAccount) {
        biliAccountStore?.save(account)
        biliAccount = account
        _biliPlayback.value = emptyMap()
        _state.update {
            it.copy(
                biliLocalConnected = true,
                biliLocalName = account.nickname,
                biliLocalVip = account.isVip,
                biliLocalVipLabel = account.vipLabel
            )
        }
    }
    fun reloadLocalBiliAccountFromVault() {
        val loaded = biliAccountStore?.read()
        biliAccount = loaded
        _biliPlayback.value = emptyMap()
        _state.update {
            it.copy(
                biliLocalConnected = loaded != null,
                biliLocalName = loaded?.nickname.orEmpty(),
                biliLocalVip = loaded?.isVip == true,
                biliLocalVipLabel = loaded?.vipLabel.orEmpty()
            )
        }
    }
    suspend fun refreshLocalBiliAccount(): CtBiliLocalAccount {
        val current = biliAccount ?: throw IOException("尚未绑定本机 B 站账号")
        val refreshed = OpenCtBiliPassportClient.shared.refreshAccount(current)
        saveLocalBiliAccount(refreshed)
        return refreshed
    }
    fun clearLocalBiliAccount() {
        biliAccountStore?.clear()
        biliAccount = null
        directTracks.clear()
        _biliPlayback.value = emptyMap()
        _state.update {
            it.copy(biliLocalConnected = false, biliLocalName = "", biliLocalVip = false, biliLocalVipLabel = "")
        }
    }
    fun setBiliDirectPreferred(enabled: Boolean) {
        if (owner > 0) stylePrefs.edit().putBoolean("openct_bili_direct_preferred_$owner", enabled).apply()
        _biliPlayback.value = emptyMap()
        _state.update { it.copy(biliDirectPreferred = enabled) }
    }
    fun failBiliQuality(epId: Long): Boolean {
        if (biliQuality != "auto") return false
        val current = _biliPlayback.value[epId] ?: return false
        val failed = biliFailed[epId].orEmpty() + current.actual
        biliFailed[epId] = failed
        return current.levels.any { it.quality !in failed }
    }
    suspend fun resolveBili(epId: Long, requested: String, expectedOwner: Long): CtBiliResolved {
        if (expectedOwner <= 0 || owner != expectedOwner) throw IOException("账号已变化，请重新打开影片")
        val gen = generation
        val local = biliAccount
        if (local != null && _state.value.biliDirectPreferred) {
            try {
                val out = OpenCtBiliDirectResolver.shared.resolve(
                    context = getApplication(),
                    account = local,
                    epId = epId,
                    requested = requested,
                    failedQualities = biliFailed[epId].orEmpty(),
                    registerTrack = ::registerDirectTrack
                )
                ensureCurrent(gen)
                _biliPlayback.update {
                    it + (epId to CtBiliPlayInfo(out.levels, out.actualQuality, out.qualityLabel, transport = "direct"))
                }
                return CtBiliResolved.DirectManifest(out.xmlBytes)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                val errCode = (e as? CtBiliDirectException)?.code.orEmpty()
                if (gen == generation) {
                    _biliPlayback.update { rows ->
                        rows + (epId to (rows[epId] ?: CtBiliPlayInfo()).copy(
                            error = e.message ?: "本机直连 B 站播放暂不可用",
                            transport = "direct",
                            errorCode = errCode
                        ))
                    }
                }
                throw e
            }
        }
        val account = client ?: throw IOException("请先登录流声账号")
        try {
            val caps = ctBiliCapabilities(getApplication()).put("epId", epId)
            val result = withContext(Dispatchers.Main.immediate) { account.biliBangumi("qualities", caps) }
            ensureCurrent(gen)
            val levels = result.optJSONArray("levels")?.objects().orEmpty().map {
                CtBiliQuality(it.optInt("quality"), it.value("label"))
            }.filter { it.quality > 0 }
            val chosen = if (requested == "auto") levels.firstOrNull { it.quality !in biliFailed[epId].orEmpty() }?.quality
                else requested.toIntOrNull()?.takeIf { q -> levels.any { it.quality == q } }
            if (chosen == null) throw IOException("当前剧集没有可用的所选清晰度，请重新选择或在官方页面打开")
            val media = withContext(Dispatchers.Main.immediate) {
                account.biliBangumi("resolve", JSONObject(caps.toString()).put("quality", chosen))
            }
            ensureCurrent(gen)
            val url = media.value("url").toHttpUrlOrNull()
            if (url == null || !url.isHttps || url.host != "music.20110208.xyz" || url.port != 443 ||
                url.username.isNotBlank() || url.password.isNotBlank() || url.query != null || url.fragment != null ||
                !Regex("/cm/bilibili/media/[A-Za-z0-9_-]{32}").matches(url.encodedPath)) throw IOException("番剧播放地址无效")
            _biliPlayback.update {
                it + (epId to CtBiliPlayInfo(levels, media.optInt("quality"), media.value("qualityLabel"), transport = "engine"))
            }
            return CtBiliResolved.RemoteUrl(url.toString())
        } catch (e: CancellationException) { throw e }
        catch (e: Exception) {
            val msg = e.message ?: "B 站播放暂不可用"
            val errCode = if (msg.contains("地区")) "bilibili_region_restricted" else ""
            if (gen == generation) _biliPlayback.update { rows ->
                rows + (epId to (rows[epId] ?: CtBiliPlayInfo()).copy(error = msg, transport = "engine", errorCode = errCode))
            }
            throw e
        }
    }
    private val _state = MutableStateFlow(CtState())
    val state = _state.asStateFlow()
    var store: OpenCtStore? = null; private set
    private var client: AccountClient? = null
    private var activeUser: User? = null
    private var owner = 0L
    private var accountRevision = -1L
    @Volatile private var generation = 0L
    private var vault: SessionVault? = null
    private var session: String? = null
    @Volatile private var searchSequence = 0L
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
    var switchSubject: CtVideo? = null; private set
    fun beginSourceSwitch(video: CtVideo, index: Int) {
        val film = restoreSubject(video)
        rememberSubject(film)
        switchSubject = film; switchIndex = index; switchQuery = film.title
    }
    fun clearSourceSwitch() { switchSubject = null; switchIndex = -1; switchQuery = "" }
    fun restoreSubject(video: CtVideo, selected: CtVideo? = null): CtVideo =
        ctWithDoubanSubject(ctWithDoubanSubject(video, store?.doubanSubject(video.key)), selected)
    fun rememberSubject(video: CtVideo) {
        val s = store ?: return
        val film = video
        if (!(film.subjectSite == "douban" && film.subjectId.matches(Regex("[0-9]{1,12}"))) &&
            !(film.ratingSource == "豆瓣" && ctRatingValue(film.rating).isNotBlank())) return
        val cached = s.rememberDoubanSubject(film)
        var updated = false
        for (kind in listOf("favorites", "watch")) {
            val row = s.entry(kind, film.key) ?: continue
            val enriched = ctWithDoubanSubject(CtVideo.parse(row), film).toJson()
            if (enriched.keys().asSequence().any { row.opt(it) != enriched.opt(it) }) {
                enriched.keys().forEach { key -> row.put(key, enriched.opt(key)) }
                s.put(kind, film.key, row); updated = true
            }
        }
        if (updated) changed() else if (cached) _state.update { it.copy(revision = it.revision + 1) }
    }
    fun pauseVideo() { videoPause?.invoke() }
    private var mutation = 0L

    fun bind(user: User?, revision: Long, client: AccountClient?) {
        if (owner == (user?.id ?: 0) && accountRevision == revision) return
        videoStop?.invoke()
        searchSequence++; searchJob?.cancel(); syncJob?.cancel(); connectionJob?.cancel(); healthJob?.cancel()
        generation++; owner = user?.id ?: 0; accountRevision = revision; this.client = client; activeUser = user
        store = if (owner > 0) OpenCtStore(getApplication(), owner) else null
        vault = if (owner > 0) SessionVault(getApplication(), "openct_session_$owner") else null
        session = vault?.read()
        biliAccountStore = if (owner > 0) OpenCtBiliAccountStore(getApplication(), owner) else null
        biliAccount = biliAccountStore?.read()
        val directPref = if (owner > 0) stylePrefs.getBoolean("openct_bili_direct_preferred_$owner", true) else true
        pending = null; verifier = ""; mutation = 0
        misses.clear(); quarantine.clear(); directTracks.clear(); clearSourceSwitch(); resetBiliQuality(); _biliPlayback.value = emptyMap()
        _state.value = CtState(
            owner = owner,
            connected = session != null,
            sync = if (session != null) "等待同步" else "尚未连接云同步",
            biliLocalConnected = biliAccount != null,
            biliLocalName = biliAccount?.nickname.orEmpty(),
            biliLocalVip = biliAccount?.isVip == true,
            biliLocalVipLabel = biliAccount?.vipLabel.orEmpty(),
            biliDirectPreferred = directPref
        )
    }
    fun changed() { mutation++; _state.update { it.copy(revision = it.revision + 1) }; scheduleSync() }
    fun syncToken(): String = session ?: throw IOException("请先连接 CurrentTV 云同步")
    fun message(value: String?) { _state.update { it.copy(message = value) } }
    fun setting(name: String, default: Boolean) = store?.setting(name, default) ?: default
    fun setSetting(name: String, value: Boolean) { store?.setSetting(name, value); if (name == "autoplayNext") videoAutoplay?.invoke(value); changed() }
    fun toggleFavorite(video: CtVideo) {
        val s = store ?: return
        s.put("favorites", video.key, if (s.entry("favorites", video.key) == null) restoreSubject(video).toJson().put("watchStatus", "want") else null)
        changed()
    }
    fun favoriteStatus(video: CtVideo): String =
        store?.entry("favorites", video.key)?.value("watchStatus")?.takeIf { it in setOf("want", "watching", "watched") } ?: "want"
    fun setFavoriteStatus(video: CtVideo, status: String) {
        val s = store ?: return
        val normalized = status.takeIf { it in setOf("want", "watching", "watched") } ?: "want"
        val base = s.entry("favorites", video.key) ?: restoreSubject(video).toJson()
        base.put("watchStatus", normalized)
        s.put("favorites", video.key, base)
        changed()
    }
    fun remove(kind: String, key: String) { store?.put(kind, key, null); changed() }
    fun clear(kind: String) { store?.clear(kind); changed() }
    fun adMarks(video: CtVideo, index: Int): List<JSONObject> = store?.map("adMarks").orEmpty()
        .filter { it.value("kind") != "series_skip" && it.value("sourceKey") == video.source && it.value("vodId") == video.id && it.optInt("index") == index }
        .sortedBy { it.optLong("startMs") }
    fun seriesSkip(video: CtVideo): Pair<Long, Long> {
        val row = store?.entry("adMarks", "series_skip:${video.source}:${video.id}") ?: return 0L to 0L
        return row.optLong("introMs", 0L).coerceAtLeast(0L) to row.optLong("outroMs", 0L).coerceAtLeast(0L)
    }
    fun setSeriesSkip(video: CtVideo, introMs: Long, outroMs: Long) {
        val s = store ?: return
        if (video.source == "__live__") return
        val key = "series_skip:${video.source}:${video.id}"
        val safeIntro = introMs.coerceAtLeast(0L)
        val safeOutro = outroMs.coerceAtLeast(0L)
        if (safeIntro == 0L && safeOutro == 0L) {
            s.put("adMarks", key, null)
        } else {
            s.put(
                "adMarks", key, json(
                    "key" to key, "kind" to "series_skip",
                    "sourceKey" to video.source, "vodId" to video.id,
                    "introMs" to safeIntro, "outroMs" to safeOutro
                )
            )
        }
        changed()
    }
    fun addAdMark(video: CtVideo, index: Int, startMs: Long, endMs: Long, total: Int = 0) {
        val s = store ?: return
        if (video.source == "__live__" || endMs <= startMs + 1000) return
        val id = "ad" + java.util.UUID.randomUUID().toString().replace("-", "")
        val key = "${video.key}#$index#$id"
        s.put("adMarks", key, json("key" to key, "id" to id, "sourceKey" to video.source,
            "vodId" to video.id, "index" to index, "startMs" to startMs.coerceAtLeast(0),
            "endMs" to endMs, "total" to total))
        changed()
    }
    fun removeAdMark(key: String) { if (key.isNotBlank()) remove("adMarks", key) }
    fun record(video: CtVideo, index: Int, position: Long, duration: Long) {
        if (video.source == "__live__" || position < 0) return
        store?.put("watch", video.key, restoreSubject(video).toJson().put("index", index)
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
        var biliNotice: String? = null
        var bangumiPlayback = false
        val sources = coroutineScope {
            val catalog = async {
                try { withTimeout(15_000) {
                    val caps = bili.capabilities()
                    bangumiPlayback = caps.optBoolean("bangumiPlayback", false)
                    caps.optBoolean("catalog", false)
                } }
                catch (e: TimeoutCancellationException) { biliNotice = "B 站目录连接超时，请稍后重试"; false }
                catch (e: CancellationException) { throw e }
                catch (_: Exception) { biliNotice = "B 站目录暂时不可用"; false }
            }
            val remote = try { api.call("/api/status").optJSONArray("defaultSources")?.objects().orEmpty() }
                catch (e: CancellationException) { throw e }
                catch (_: Exception) { emptyList() }
            val available = catalog.await()
            if (!available && biliNotice == null) biliNotice = "B 站目录尚未启用"
            (remote + if (available) listOf(json("key" to CT_BILI_SOURCE, "name" to "哔哩哔哩",
                "sourceName" to "哔哩哔哩", "description" to "番剧目录 · 流声引擎播放", "url" to "")) else emptyList())
                .distinctBy { it.value("key") }
        }
        if (gen != generation) throw CancellationException()
        _state.update { it.copy(sources = sources, biliNotice = biliNotice, bangumiPlayback = bangumiPlayback) }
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
    private fun searchSources(all: List<JSONObject>, only: String? = null): List<JSONObject> {
        val enabled = all.filter { enabled(it) && (only == null || it.value("key") == only) }
        // A temporary quarantine must never turn every future search into a permanent empty page.
        val mac = enabled.filter { it.value("key") != CT_BILI_SOURCE }
        val available = mac.filter { !quarantined(it.value("key")) }.ifEmpty { mac }
        return available + enabled.filter { it.value("key") == CT_BILI_SOURCE }
    }
    fun cancelSearch() {
        searchSequence++; searchJob?.cancel(); searchJob = null
        _state.update { it.copy(searching = false, searchMessage = if (it.videos.isEmpty()) "搜索已暂停" else "搜索已暂停，已返回的结果保留") }
    }
    fun restoreSearchSources() { misses.clear(); quarantine.clear(); search(_state.value.query) }
    suspend fun catalogSources(video: CtVideo, progress: (List<CtVideo>) -> Unit): CtSearch {
        val gen = generation
        val selected = searchSources(sources()).filter { it.value("key") != CT_BILI_SOURCE }
        if (selected.isEmpty()) throw IOException("请先在源管理启用播放来源")
        val result = api.search(video.title, selected, setting("filterAdult", false)) { found ->
            if (gen == generation) progress(found.filter { ctSameWork(video, it) })
        }
        ensureCurrent(gen)
        return result.copy(videos = result.videos.filter { ctSameWork(video, it) })
    }
    fun search(word: String, only: String? = null) {
        val query = word.trim().take(200)
        if (query.isEmpty()) { resetSearch(); return }
        val s = store ?: return
        if (_state.value.searching && _state.value.query == query && only == null) return
        val requestId = ++searchSequence
        searchJob?.cancel()
        val gen = generation
        s.setList("searchHistory", (listOf(query) + s.list("searchHistory")).distinct().take(20)); changed()
        _state.update { it.copy(query = query, searching = true, searched = true, videos = emptyList(),
            failures = emptyList(), searchMessage = null, timings = emptyMap()) }
        searchJob = viewModelScope.launch {
            try {
                val selected = searchSources(sources(), only)
                if (selected.isEmpty()) throw IOException("暂无已启用来源，请在源管理中开启")
                val remote = selected.filter { it.value("key") != CT_BILI_SOURCE }
                val biliSelected = selected.any { it.value("key") == CT_BILI_SOURCE }
                val filterAdult = setting("filterAdult", false)
                if (remote.isEmpty() && (!biliSelected || filterAdult)) {
                    throw IOException(if (filterAdult) "B 站目录不参与成人内容过滤，请启用其他来源或关闭过滤" else "暂无已启用来源，请在源管理中开启")
                }
                val timings = java.util.concurrent.ConcurrentHashMap<String, CtSourceTiming>()
                var remoteRows = emptyList<CtVideo>()
                var biliRows = emptyList<CtVideo>()
                var biliFailure: JSONObject? = null
                val publish = {
                    _state.update { current ->
                        if (gen == generation && requestId == searchSequence)
                            current.copy(videos = (remoteRows + biliRows).distinctBy { it.key }, timings = timings.toMap())
                        else current
                    }
                }
                val biliJob = if (biliSelected && !filterAdult) launch {
                    val started = android.os.SystemClock.elapsedRealtime()
                    try {
                        biliRows = withTimeout(35_000) { bili.searchBangumi(query) }
                            .distinctBy { it.seasonId }
                            .map { row ->
                                CtVideo(source = CT_BILI_SOURCE, id = "ss:${row.seasonId}", title = row.title,
                                    cover = row.artwork, sourceName = "哔哩哔哩",
                                    meta = listOf(row.typeName, if (row.epSize > 0) "${row.epSize} 集" else "")
                                        .filter(String::isNotBlank).joinToString(" · "),
                                    total = row.epSize, typeName = row.typeName)
                            }
                        timings[CT_BILI_SOURCE] = CtSourceTiming(
                            firstMs = android.os.SystemClock.elapsedRealtime() - started,
                            doneMs = android.os.SystemClock.elapsedRealtime() - started,
                            ok = true, rows = biliRows.size)
                        publish()
                    } catch (e: Exception) {
                        if (e is CancellationException && e !is TimeoutCancellationException) throw e
                        val elapsed = android.os.SystemClock.elapsedRealtime() - started
                        biliFailure = json("sourceKey" to CT_BILI_SOURCE, "error" to
                            (if (e is TimeoutCancellationException) "B 站目录搜索超时" else e.message ?: "B 站目录搜索失败"))
                        timings[CT_BILI_SOURCE] = CtSourceTiming(elapsed, elapsed, false, 0)
                        publish()
                    }
                } else null
                var result: CtSearch? = null
                var remoteError: Exception? = null
                if (remote.isNotEmpty()) {
                    for (attempt in 0..1) {
                        try {
                            result = api.search(query, remote, filterAdult, progress = { found ->
                                viewModelScope.launch {
                                    if (gen == generation && requestId == searchSequence) { remoteRows = found; publish() }
                                }
                            }, timingProgress = { found ->
                                viewModelScope.launch {
                                    if (gen == generation && requestId == searchSequence) { timings.putAll(found); publish() }
                                }
                            })
                            break
                        } catch (e: CancellationException) { throw e }
                        catch (e: IOException) {
                            if (attempt == 1) remoteError = e else delay(600)
                        }
                    }
                }
                biliJob?.join()
                ensureCurrent(gen)
                if (requestId != searchSequence) return@launch
                val completed = result
                if (completed != null) {
                    completed.timings.forEach { (key, value) -> timings[key] = value }
                    if (!completed.incomplete) {
                        val remoteKeys = remote.map { it.value("key") }.toSet()
                        completed.failures.distinctBy { it.value("sourceKey") }
                            .filter { it.value("sourceKey") in remoteKeys }
                            .forEach { failure ->
                                val key = failure.value("sourceKey")
                                misses[key] = (misses[key] ?: 0) + 1
                                if ((misses[key] ?: 0) >= 3) quarantine[key] = System.currentTimeMillis() + 600_000
                            }
                        remote.filter { src -> completed.failures.none { it.value("sourceKey") == src.value("key") } }
                            .forEach { misses.remove(it.value("key")); quarantine.remove(it.value("key")) }
                    }
                }
                if (completed != null) remoteRows = completed.videos
                val transportFailures = if (remoteError != null) remote.map { src ->
                    val key = src.value("key")
                    timings[key] = (timings[key] ?: CtSourceTiming()).copy(ok = false)
                    json("sourceKey" to key, "error" to "来源连接失败")
                } else emptyList()
                val failures = (completed?.failures.orEmpty() + transportFailures + listOfNotNull(biliFailure))
                    .distinctBy { it.value("sourceKey") }
                val message = when {
                    completed?.incomplete == true -> "部分来源连接中断，已保留返回结果，可重试补全"
                    remoteError != null -> "部分来源连接失败，已保留返回结果，可重试补全"
                    biliSelected && filterAdult -> "已跳过 B 站目录：成人内容过滤不覆盖 B 站目录"
                    remote.isEmpty() && biliRows.isEmpty() && biliFailure != null -> biliFailure?.value("error") ?: "B 站目录搜索失败"
                    else -> null
                }
                _state.update { current -> if (gen == generation && requestId == searchSequence) current.copy(
                    videos = (remoteRows + biliRows).distinctBy { it.key }, failures = failures,
                    timings = timings.toMap(), searchMessage = message) else current }
            } catch (e: CancellationException) { throw e }
            catch (e: Exception) {
                _state.update { current -> if (gen == generation && requestId == searchSequence) current.copy(searchMessage = e.message ?: "搜索失败，请重试") else current }
            } finally {
                _state.update { current -> if (gen == generation && requestId == searchSequence) current.copy(searching = false) else current }
            }
        }
    }

    fun resetSearch() {
        searchSequence++; searchJob?.cancel(); searchJob = null
        _state.update { it.copy(query = "", searching = false, searched = false, videos = emptyList(),
            failures = emptyList(), searchMessage = null, timings = emptyMap()) }
    }

    fun removeSearchHistory(query: String) {
        val s = store ?: return
        s.setList("searchHistory", s.list("searchHistory").filter { it != query }); changed()
    }

    fun clearSearchHistory() { store?.setList("searchHistory", emptyList()); changed() }
    suspend fun detail(video: CtVideo): CtDetail {
        val gen = generation
        if (video.source == CT_BILI_SOURCE) {
            val seasonId = video.id.removePrefix("ss:").toIntOrNull()?.takeIf { it > 0 }
                ?: throw IOException("番剧标识无效")
            val episodes = bili.detailEpisodes(seasonId)
            ensureCurrent(gen)
            return CtDetail(restoreSubject(video).copy(total = episodes.size), episodes, video.summary)
        }
        val src = sources().firstOrNull { it.value("key") == video.source } ?: throw IOException("这个点播源已不可用，可按片名搜索其它来源")
        val detail = api.detail(restoreSubject(video), src)
        ensureCurrent(gen)
        rememberSubject(detail.video)
        return detail
    }
    suspend fun biliEpisodes(seasonId: Int): List<CtBiliPart> = bili.episodes(seasonId)
    fun testSources(sources: List<JSONObject>) {
        if (healthJob?.isActive == true) return
        val gen = generation
        healthJob = viewModelScope.launch {
            sources.filter { it.value("key") != CT_BILI_SOURCE }.chunked(4).forEach { group ->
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
    private fun liveFavoriteKey(channel: CtChannel): String {
        val digest = java.security.MessageDigest.getInstance("SHA-256")
            .digest("${channel.group}|${channel.name}|${channel.url}".toByteArray())
            .joinToString("") { "%02x".format(it) }.take(20)
        return "chan_fav:$digest"
    }
    fun liveFavoriteChannels(): List<CtChannel> = store?.map("live").orEmpty()
        .filter { it.value("kind") == "channel_fav" }
        .map { row ->
            CtChannel(
                name = row.value("name"),
                url = row.value("url"),
                group = row.value("group").ifBlank { "收藏" },
                logo = row.value("logo"),
                tvgId = row.value("tvgId"),
                epgUrl = row.value("epgUrl")
            )
        }
    fun isLiveFavorite(channel: CtChannel): Boolean =
        store?.entry("live", liveFavoriteKey(channel)) != null
    fun toggleLiveFavorite(channel: CtChannel) {
        val s = store ?: return
        val key = liveFavoriteKey(channel)
        if (s.entry("live", key) != null) {
            s.put("live", key, null)
        } else {
            s.put(
                "live", key, json(
                    "id" to key, "kind" to "channel_fav",
                    "name" to channel.name, "url" to channel.url,
                    "group" to channel.group, "logo" to channel.logo,
                    "tvgId" to channel.tvgId, "epgUrl" to channel.epgUrl
                )
            )
        }
        changed()
    }
    fun addLive(name: String, url: String) {
        val parsed = url.trim().toHttpUrlOrNull()
        require(parsed != null && parsed.username.isEmpty() && parsed.password.isEmpty()) { "请输入有效的 HTTP 或 HTTPS 地址" }
        val s = store ?: return
        require(s.map("live").none { it.value("kind") != "channel_fav" && it.value("url") == url.trim() }) { "该直播源已存在" }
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
            val keys = result.optJSONArray("keys")?.let { a -> (0 until a.length()).map(a::optString) }
            _state.update { it.copy(sync = "已同步", revision = it.revision + 1,
                syncKeys = keys ?: it.syncKeys) }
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
