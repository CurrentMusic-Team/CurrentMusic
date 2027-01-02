@file:androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)

package com.rcst20.currentmusic.engine

import android.app.Application
import android.content.ComponentName
import android.content.Context
import android.media.AudioDeviceCallback
import android.media.AudioDeviceInfo
import android.media.AudioManager
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.MimeTypes
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.Tracks
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import org.json.JSONObject

internal data class AccountState(
    val user: User? = null, val revision: Long = 0, val checking: Boolean = true, val busy: Boolean = false,
    val challenge: Challenge? = null, val message: String? = null, val retryAt: Long = 0, val sms: Boolean = false
)

internal data class CatalogState(
    val provider: Provider = Provider.NETEASE, val query: String = "", val tracks: List<Track> = emptyList(),
    val busy: Boolean = false, val searched: Boolean = false, val nextOffset: Int? = null, val error: String? = null
)

internal enum class SpatialPreference(val label: String) {
    AUTO("自动"), HEADPHONES("耳机双耳"), SPEAKERS("外放立体声")
}

internal data class NowPlaying(
    val track: Track? = null, val stream: Stream? = null, val requested: String = "auto",
    val playing: Boolean = false, val loading: Boolean = false, val ready: Boolean = false, val wantsPlay: Boolean = false,
    val connected: Boolean = false, val position: Long = 0, val duration: Long = 0,
    val notice: String? = null, val codec: String? = null, val dolby: DolbyCapabilities = DolbyCapabilities(),
    val decoder: String? = null, val buffered: Long = 0, val generation: Long = 0, val noticeError: Boolean = false
)

internal data class QqState(
    val open: Boolean = false, val channels: List<String> = emptyList(), val qr: String? = null,
    val status: String = "", val busy: Boolean = false, val authorized: Boolean = false
)

internal class EngineRuntime(
    private val app: Application, private val api: EngineApi = EngineApi(),
    private val vault: SessionVault = SessionVault(app)
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val _account = MutableStateFlow(AccountState())
    val account = _account.asStateFlow()
    private val stylePreferences = app.getSharedPreferences("engine_style", Context.MODE_PRIVATE)
    private val _spatialPreference = MutableStateFlow(SpatialPreference.entries.firstOrNull {
        it.name == stylePreferences.getString("music_spatial_output", null)
    } ?: SpatialPreference.AUTO)
    val spatialPreference = _spatialPreference.asStateFlow()
    private val _catalog = MutableStateFlow(CatalogState(provider = Provider.entries.firstOrNull {
        it.name == stylePreferences.getString("music_platform", null)
    } ?: Provider.NETEASE))
    val catalog = _catalog.asStateFlow()
    private val _now = MutableStateFlow(NowPlaying())
    val now = _now.asStateFlow()
    internal val spectrumProcessor = SpectrumAudioProcessor()
    private val _currentLyrics = MutableStateFlow<LyricDocument?>(null)
    val currentLyrics = _currentLyrics.asStateFlow()
    private var currentLyricsTrackKey: String? = null
    private var lyricRequestKey: String? = null
    private var desktopLyricsFetchJob: Job? = null
    private val _desktopLyricsEnabled = MutableStateFlow(
        stylePreferences.getBoolean("desktop_lyrics_enabled", false) && hasOverlayPermission(app)
    )
    val desktopLyricsEnabled = _desktopLyricsEnabled.asStateFlow()
    private val _desktopLyricsLocked = MutableStateFlow(
        stylePreferences.getBoolean("desktop_lyrics_locked", false)
    )
    val desktopLyricsLocked = _desktopLyricsLocked.asStateFlow()
    private val _desktopLyricsTranslation = MutableStateFlow(
        stylePreferences.getBoolean("desktop_lyrics_translation", true)
    )
    val desktopLyricsTranslation = _desktopLyricsTranslation.asStateFlow()
    private val desktopOverlay by lazy { DesktopLyricsOverlay(app, this) }
    private val _chorus = MutableStateFlow<List<ChorusSegment>>(emptyList())
    val chorus = _chorus.asStateFlow()
    private var chorusKey = ""
    private var chorusJob: Job? = null
    private val chorusCache = linkedMapOf<String, Pair<Long, List<ChorusSegment>>>()
    private val lyricCache = linkedMapOf<String, Pair<Long, LyricDocument>>()
    private val _qq = MutableStateFlow(QqState())
    val qq = _qq.asStateFlow()
    private val browse = BrowseApi(api)
    private var token: String? = null
    private var qqToken: String? = null
    private var challengeUntil = 0L
    private var searchJob: Job? = null
    private var playJob: Job? = null
    private var startupWatch: Job? = null
    private var qqJob: Job? = null
    private var pendingQqCancel: Job? = null
    private var active: PlayRequest? = null
    private var pendingPlayback: PlayRequest? = null
    private var player: Player? = null
    private var sequence = 0L
    private val _queueState = MutableStateFlow(QueueState())
    val queueState = _queueState.asStateFlow()
    private var queue: List<Track>
        get() = _queueState.value.tracks
        set(value) { _queueState.update { it.copy(tracks = value) } }
    // Keep the MediaSession timeline and the on-disk checkpoint bounded to one page.
    private var preceding = emptyList<Track>()
    private var following = emptyList<Track>()
    private fun installWindow(all: List<Track>, selected: Int) {
        val start = selected.coerceAtLeast(0) / QueueStore.MAX_TRACKS * QueueStore.MAX_TRACKS
        val end = minOf(all.size, start + QueueStore.MAX_TRACKS)
        preceding = all.take(start)
        following = all.drop(end)
        _queueState.update { it.copy(tracks = all.subList(start, end).toList(),
            beforeCount = preceding.size, afterCount = following.size, index = selected - start) }
    }
    private val queueStore = QueueStore(app)
    private val searchHistoryStore = MusicSearchHistoryStore(app, api)
    val searchHistory = searchHistoryStore.items
    private val historyStore = MusicHistoryStore(app, api)
    val localPlayHistory = historyStore.history
    private var activeRemotePlayId: Long? = null
    private var activeRemoteTrackKey: String? = null
    private var activeRemoteNcmId: String? = null
    private var activeRemoteAccumMs: Long = 0L
    private var activeRemoteLastTickMs: Long = 0L
    private var activeRemoteReportedMs: Long = 0L
    private var activeRemoteTrack: Track? = null
    private var ownerId = 0L
    private var serviceAttached = false
    private var sessionRefresh: () -> Unit = {}
    var requestConnection: () -> Unit = {}
    private var nextOverride: String? = null
    private var lastCheckpoint = 0L
    private var lastNonShuffleMode = PlayMode.LIST
    private var queueNoticeJob: Job? = null
    private var sessionSignature: Any? = null
    private var heartJob: Job? = null
    private var heartGeneration = 0L
    private var heartMisses = 0
    private var heartLastAttempt = 0L
    private var heartSeed = ""
    private var heartAdvance: String? = null
    private var sleepEnd = 0L
    private var shuffleTrail = mutableListOf<String>()
    private var shuffleCursor = -1
    private var shuffleBag = mutableListOf<String>()
    private val audioManager = app.getSystemService(Context.AUDIO_SERVICE) as AudioManager
    private val handler = Handler(Looper.getMainLooper())
    private val audioDevices = object : AudioDeviceCallback() {
        override fun onAudioDevicesAdded(added: Array<out AudioDeviceInfo>) = updateRoute()
        override fun onAudioDevicesRemoved(removed: Array<out AudioDeviceInfo>) = updateRoute()
    }

    fun attachPlayer(newPlayer: Player, refresh: () -> Unit) {
        player = newPlayer
        sessionRefresh = refresh
        serviceAttached = true
        newPlayer.addListener(object : Player.Listener {
                override fun onEvents(player: Player, events: Player.Events) {
                    if (player.currentMediaItem?.mediaId != active?.mediaId || active == null) return
                    if (events.contains(Player.EVENT_POSITION_DISCONTINUITY) ||
                        events.contains(Player.EVENT_IS_PLAYING_CHANGED) ||
                        events.contains(Player.EVENT_PLAYBACK_PARAMETERS_CHANGED)) displayClock.reset()
                    updatePlayer()
                    if (!events.contains(Player.EVENT_PLAYBACK_STATE_CHANGED)) return
                    if (player.playbackState == Player.STATE_READY) startupWatch?.cancel()
                    if (player.playbackState == Player.STATE_ENDED) {
                        onTrackEnded()
                    }

                }

                override fun onTracksChanged(tracks: Tracks) {
                    val current = active ?: return
                    if (player?.currentMediaItem?.mediaId != current.mediaId) return
                    val audio = tracks.selectedAudio()
                    if (_now.value.stream?.tier == "dolby") {
                        if (audio == null && tracks.hasAc4()) {
                            recoverSpatial(current, "当前设备或输出不支持杜比 AC-4", tryDash = false)
                            return
                        }
                        if (audio != null && !audio.matchesDolbyTier()) {
                            recoverSpatial(current, "返回的音轨与杜比档位不符")
                            return
                        }
                    }
                    if (audio != null) _now.update { it.copy(codec = audio.sampleMimeType) }
                }

                override fun onPlayWhenReadyChanged(playWhenReady: Boolean, reason: Int) {
                    val current = active ?: return
                    if (player?.currentMediaItem?.mediaId == current.mediaId && reason == Player.PLAY_WHEN_READY_CHANGE_REASON_USER_REQUEST) {
                        active = current.copy(autoplay = playWhenReady)
                    }
                }

                override fun onPlayerError(error: PlaybackException) {
                    val current = active ?: return
                    if (player?.currentMediaItem?.mediaId != current.mediaId) return
                    handlePlaybackError(current, error)
                }
            })
        _now.update { it.copy(connected = true) }
        val pending = pendingPlayback
        pendingPlayback = null
        if (pending != null) play(pending, pending.autoplay)
        notifySession()
    }

    fun connectionFailed() { if (player == null) failPlayback("播放器连接失败，请重新点击播放重试") }

    fun detachPlayer() {
        heartGeneration++; heartJob?.cancel(); heartAdvance = null
        _queueState.update { it.copy(heartBusy = false) }
        checkpoint()
        startupWatch?.cancel()
        playJob?.cancel()
        cancelSleep()
        player = null
        serviceAttached = false
        sessionRefresh = {}
        active = null
        spectrumProcessor.clearLevels()
        _now.update { it.copy(connected = false, playing = false, loading = false, stream = null, ready = false,
            notice = "播放服务已断开，点击播放重连", noticeError = true) }
        syncDesktopLyrics()
    }

    init {
        audioManager.registerAudioDeviceCallback(audioDevices, handler)
        updateRoute()
        scope.launch {
            val saved = withContext(Dispatchers.IO) { vault.read() }
            if (saved != null) {
                try {
                    val user = api.user(saved)
                    token = saved
                    _account.update { it.copy(user = user) }
                    activateOwner(user)
                    val pending = pendingPlayback
                    pendingPlayback = null
                    if (pending != null) play(pending, pending.autoplay)
                } catch (error: ApiError) {
                    if (error.status == 401 || error.status == 403) vault.clear()
                    _account.update { it.copy(message = if (error.status == 401) "登录已失效，请重新登录" else issue(error)) }
                }
            }
            _account.update { it.copy(checking = false) }
            if (token == null && pendingPlayback != null) {
                pendingPlayback = null
                failPlayback("登录流声账号后可以播放")
            }
        }
        scope.launch {
            val modes = runCatching { api.request("/auth/sms").value("mode") }.getOrDefault("")
            _account.update { it.copy(sms = modes in setOf("webhook", "ncm")) }
        }
        scope.launch {
            while (true) {
                if (active != null) updatePlayer()
                tickSleep()
                if (SystemClock.elapsedRealtime() - lastCheckpoint >= 5000) checkpoint()
                delay(500)
            }
        }
    }

    fun sendCode(path: String, key: String, target: String) = accountAction {
        api.request("/auth/$path", body = json(key to target.trim()))
        _account.update { it.copy(message = "验证码已发送", retryAt = SystemClock.elapsedRealtime() + 60_000) }
    }

    fun login(path: String, body: JSONObject) = accountAction { applyLogin(api.login(path, body)) }

    fun verify(answer: String) = accountAction {
        val pending = _account.value.challenge ?: return@accountAction
        if (SystemClock.elapsedRealtime() >= challengeUntil) {
            _account.update { it.copy(challenge = null, message = "验证已过期，请重新登录") }
        } else {
            applyLogin(api.verify(pending, answer))
        }
    }

    fun reset(email: String, code: String, password: String, completed: () -> Unit) = accountAction {
        api.request("/auth/password/reset", body = json("email" to email.trim(), "code" to code.trim(), "newPassword" to password))
        _account.update { it.copy(message = "密码已重置，请重新登录") }
        completed()
    }

    fun clearChallenge() {
        if (!_account.value.busy) _account.update { it.copy(challenge = null, message = null) }
    }

    fun logout() = accountAction {
        val previous = token
        endSession()
        if (previous != null) {
            try {
                api.request("/auth/logout", body = json(), token = previous)
            } catch (error: ApiError) {
                if (error.status != 401) throw error
            }
        }
        _account.update { it.copy(message = "已退出登录") }
    }

    private fun accountAction(action: suspend () -> Unit) {
        if (_account.value.busy || _account.value.checking) return
        _account.update { it.copy(busy = true, message = null) }
        scope.launch {
            try {
                action()
            } catch (error: ApiError) {
                _account.update {
                    it.copy(message = issue(error), retryAt = maxOf(it.retryAt,
                        error.retryAfter?.let { seconds -> SystemClock.elapsedRealtime() + seconds.coerceIn(0, 86400) * 1000 } ?: 0))
                }
            } finally {
                _account.update { it.copy(busy = false) }
            }
        }
    }

    private suspend fun applyLogin(outcome: LoginOutcome) {
        when (outcome) {
            is LoginOutcome.Verify -> {
                challengeUntil = SystemClock.elapsedRealtime() + outcome.challenge.expiresInSeconds * 1000L
                _account.update { it.copy(challenge = outcome.challenge) }
            }
            is LoginOutcome.Authorized -> {
                val session = outcome.session
                resetPlayback(clearSaved = false)
                val restored = withContext(Dispatchers.IO) { vault.save(session.token) }
                token = session.token
                ownerId = 0L
                activateOwner(session.user)
                qqToken = null
                _qq.value = QqState()
                _account.update {
                    it.copy(user = session.user, revision = it.revision + 1, challenge = null,
                        message = if (restored) null else "本机无法保存会话，重启后需重新登录")
                }
            }
        }
    }

    private fun endSession() {
        closeQq()
        if (_catalog.value.provider == Provider.QQ && qqToken != null) {
            searchJob?.cancel()
            _catalog.update { CatalogState(provider = it.provider, query = it.query) }
        }
        token = null
        qqToken = null
        _qq.value = QqState()
        vault.clear()
        resetPlayback(clearSaved = true)
        ownerId = 0L
        activeRemotePlayId = null
        activeRemoteTrackKey = null
        activeRemoteNcmId = null
        activeRemoteTrack = null
        activeRemoteAccumMs = 0L
        activeRemoteLastTickMs = 0L
        activeRemoteReportedMs = 0L
        searchHistoryStore.activateOwner(0L)
        historyStore.activateOwner(0L)
        _account.update { it.copy(user = null, revision = it.revision + 1, challenge = null) }
    }

    fun provider(provider: Provider) {
        val current = _catalog.value
        if (provider == current.provider) return
        stylePreferences.edit().putString("music_platform", provider.name).apply()
        searchJob?.cancel()
        _catalog.value = CatalogState(provider = provider, query = current.query)
        if (current.searched && current.query.isNotBlank()) search(current.query)
    }

    fun search(text: String, more: Boolean = false) {
        val state = _catalog.value
        val query = text.trim().take(state.provider.searchLimit)
        if (query.isBlank() || (more && (state.busy || query != state.query || state.nextOffset == null))) return
        searchJob?.cancel()
        val offset = if (more) state.nextOffset ?: 0 else 0
        val previous = if (more) state.tracks else emptyList()
        _catalog.value = CatalogState(state.provider, query, previous, busy = true, searched = true)
        searchJob = scope.launch {
            val session = token
            val qqSession = qqToken
            try {
                val result = api.search(state.provider, query, offset, session, qqSession)
                _catalog.update {
                    it.copy(tracks = (previous + result.tracks).distinctBy { track -> track.id },
                        nextOffset = result.nextOffset, busy = false)
                }
            } catch (error: ApiError) {
                if (state.provider == Provider.QQ && error.status == 401 && qqSession != null) {
                    invalidateQq()
                }
                _catalog.update { it.copy(error = issue(error), nextOffset = state.nextOffset.takeIf { more }, busy = false) }
            }
        }
    }

    suspend fun home(provider: Provider) = browse.home(provider, token)
    suspend fun discoverSection(provider: Provider, key: String) = browse.discoverSection(provider, key)
    suspend fun discoverChartTabs() = browse.chartTabs()
    suspend fun discover(provider: Provider) = browse.discover(provider)
    suspend fun suggestions(provider: Provider, query: String) = browse.suggestions(provider, query)
    suspend fun find(provider: Provider, kind: Category, query: String, offset: Int) =
        browse.search(provider, kind, query.trim().take(provider.searchLimit), offset)

    suspend fun community(offset: Int): Page<CommunityPost> {
        val session = token
        val result = browse.community(offset, session)
        if (session != token) throw ApiError(401, "stale_session", null, "账号已切换，请刷新")
        return result
    }

    suspend fun lyrics(
        track: Track,
        title: String = "",
        artist: String = "",
        priority: LyricPriorityMode = LyricPriorityMode.AUTO_VERBATIM
    ): LyricDocument {
        val key = "${track.key}|${priority.name}|${title.take(200)}|${artist.take(100)}"
        if (_now.value.track?.key == track.key) lyricRequestKey = key
        val clock = SystemClock.elapsedRealtime()
        val document = lyricCache[key]?.takeIf { clock - it.first < 600_000 }?.second
            ?: browse.lyrics(track, title, artist, priority)
        val cacheable = !document.retryable &&
            document.status != "unconfirmed" &&
            (document.lines.isNotEmpty() || document.instrumental)
        if (cacheable) {
            lyricCache[key] = clock to document
            while (lyricCache.size > 8) lyricCache.remove(lyricCache.keys.first())
        } else {
            lyricCache.remove(key)
        }
        if (track.key == _now.value.track?.key && lyricRequestKey == key) {
            currentLyricsTrackKey = track.key
            _currentLyrics.value = document
            syncDesktopLyrics()
        }
        return document
    }

    suspend fun detail(entry: CatalogEntry, offset: Int) = browse.detail(entry, offset)

    suspend fun playlists(platform: Provider, source: String, offset: Int) =
        authorized { browse.playlists(platform, source, offset, it) }

    suspend fun playlistDetail(id: String, offset: Int) = authorized { browse.playlistDetail(id, offset, it) }

    suspend fun favorites(platform: Provider, source: String, offset: Int) =
        authorized { browse.favorites(platform, source, offset, it) }

    suspend fun createPlaylist(platform: Provider, source: String, name: String) =
        authorized { browse.createPlaylist(platform, source, name, it) }.also { libraryChanged() }

    private val _favoriteRevision = MutableStateFlow(0)
    val favoriteRevision = _favoriteRevision.asStateFlow()
    private val _libraryRevision = MutableStateFlow(0)
    val libraryRevision = _libraryRevision.asStateFlow()
    internal fun libraryChanged() {
        _libraryRevision.update { it + 1 }
        _favoriteRevision.update { it + 1 }
    }
    fun libraryClient() = LibraryClient(this, _account.value.revision)
    suspend fun sharedPlaylistDetail(id: String, offset: Int): CloudPlaylistDetail {
        require(Regex("[1-9][0-9]{0,18}").matches(id))
        return parseLibraryDetail(api.request("/library/v2/shared/$id", libraryPage(offset)), shared = true, offset = offset)
    }
    suspend fun libraryPreference(platform: Provider) = authorized { browse.libraryPreference(platform, it) }
    suspend fun setFavorite(track: Track, selected: Boolean, source: String) {
        authorized { browse.setFavorite(track, selected, source, it) }
        libraryChanged()
    }

    suspend fun addTrack(track: Track, playlist: CloudPlaylist) = authorized { browse.addTrack(track, playlist, it) }.also { libraryChanged() }

    suspend fun importPlaylist(url: String, requestId: String) =
        authorized { browse.importPlaylist(url, requestId, it, qqToken) }.also { libraryChanged() }

    suspend fun importSources(provider: Provider, offset: Int) =
        authorized { browse.importSources(provider, offset, it, qqToken) }

    suspend fun importPlaylistBySource(sourceId: String, requestId: String) =
        authorized { browse.importPlaylistBySource(sourceId, requestId, it, qqToken) }.also { libraryChanged() }

    fun recordSearchHistory(keyword: String) {
        searchHistoryStore.record(keyword)
        syncSearchHistory()
    }

    fun removeSearchHistory(keyword: String) {
        searchHistoryStore.remove(keyword)
        syncSearchHistory()
    }

    fun clearSearchHistory() {
        searchHistoryStore.clear()
        syncSearchHistory()
    }

    fun syncSearchHistory() {
        val currentOwner = ownerId
        val session = token
        if (currentOwner > 0L && !session.isNullOrBlank()) {
            scope.launch { searchHistoryStore.sync(currentOwner, session) }
        }
    }

    suspend fun devices() = authorized { browse.devices(it) }
    suspend fun revokeDevice(id: String) = authorized { browse.revokeDevice(id, it) }

    suspend fun connection(provider: Provider) = authorized { browse.connection(provider, it) }
    suspend fun ncmQrStart() = authorized { browse.ncmQrStart(it) }
    suspend fun ncmQrCheck(key: String) = authorized { browse.ncmQrCheck(key, it) }.also {
        if (it.code == 803) libraryChanged()
    }
    suspend fun ncmLive() = authorized { browse.ncmLive(it) }
    suspend fun ncmRefresh() = authorized { browse.ncmRefresh(it) }.also { libraryChanged() }
    suspend fun ncmSync() = authorized { browse.ncmSync(it) }.also { libraryChanged() }
    suspend fun sendBindingCode(provider: Provider, phone: String) =
        authorized { browse.sendBindingCode(provider, phone, it) }
    suspend fun bindPhone(provider: Provider, phone: String, code: String) =
        authorized { browse.bindPhone(provider, phone, code, it) }.also { libraryChanged() }
    suspend fun unbind(provider: Provider) = authorized { browse.unbind(provider, it) }.also { libraryChanged() }
    suspend fun kugouPodcasts() = browse.kugouPodcasts()

    private suspend fun <T> authorized(request: suspend (String) -> T): T {
        val session = token ?: throw ApiError(401, "missing_session", null, "请先登录流声账号")
        val result = try { request(session) } catch (error: ApiError) {
            if (error.status == 401 && token == session && isSessionExpired(session) && token == session) {
                endSession()
                _account.update { it.copy(message = "登录已失效，请重新登录") }
            }
            throw error
        }
        if (token != session) throw ApiError(401, "stale_session", null, "账号已切换，请刷新")
        return result
    }

    fun accountClient() = AccountClient(this, _account.value.revision)
    fun commentsClient() = MusicCommentsApi(this, _account.value.revision)
    fun musicAssets() = MusicAssetsClient(this, _account.value.revision)
    fun clearLocalPlayHistory() = historyStore.clearLocal()

    private fun beginHistoryTracking(track: Track) {
        if (activeRemoteTrackKey != null && activeRemoteTrackKey != track.key) {
            flushRemotePlay(finished = false)
        }
        if (activeRemoteTrackKey == track.key) return
        historyStore.recordLocal(track, 0L)
        activeRemoteTrackKey = track.key
        activeRemoteTrack = track
        activeRemoteNcmId = track.id.takeIf { track.provider == Provider.NETEASE && Provider.NETEASE.idPattern.matches(it) }
        activeRemotePlayId = null
        activeRemoteAccumMs = 0L
        activeRemoteLastTickMs = 0L
        activeRemoteReportedMs = 0L
        val session = token ?: return
        val currentOwner = ownerId
        val trackKey = track.key
        if (currentOwner <= 0L || activeRemoteNcmId == null) return
        scope.launch {
            historyStore.drainPendingFinishes(currentOwner, session)
            val playId = historyStore.startRemotePlay(track, track.durationMs, currentOwner, session)
            if (playId != null && activeRemoteTrackKey == trackKey && ownerId == currentOwner) {
                activeRemotePlayId = playId
            }
        }
    }

    private fun flushRemotePlay(finished: Boolean) {
        val ncmId = activeRemoteNcmId
        val playId = activeRemotePlayId
        val totalMs = activeRemoteAccumMs.toInt().coerceAtLeast(0)
        val track = activeRemoteTrack
        val session = token
        val currentOwner = ownerId
        if (track != null && totalMs > 0) {
            historyStore.recordLocal(track, totalMs.toLong())
        }
        if (finished) {
            activeRemotePlayId = null
            activeRemoteLastTickMs = 0L
            activeRemoteReportedMs = totalMs.toLong()
        }
        if (session != null && currentOwner > 0L && ncmId != null && playId != null && (finished || totalMs > activeRemoteReportedMs)) {
            activeRemoteReportedMs = totalMs.toLong()
            scope.launch {
                historyStore.reportRemoteProgress(ncmId, playId, totalMs, finished, currentOwner, session)
            }
        }
    }
    internal suspend fun accountRequest(revision: Long, path: String, body: JSONObject?, method: String,
        query: Map<String, String>, origin: String?): JSONObject {
        requireAccountRevision(revision)
        val result = authorized { api.request(path, query, body, token = it, method = method, origin = origin) }
        requireAccountRevision(revision)
        return result
    }
    /** Public endpoints that reveal more when a session is present: anonymous reads stay anonymous. */
    internal suspend fun optionalAccountRequest(revision: Long, path: String, query: Map<String, String>): JSONObject {
        if (revision != _account.value.revision) throw ApiError(401, "stale_session", null, "账号已变化，请刷新")
        val session = token
        val result = api.request(path, query, token = session)
        if (revision != _account.value.revision || token != session) throw ApiError(401, "stale_session", null, "账号已变化，请刷新")
        return result
    }
    internal fun requireAccountRevision(revision: Long) {
        if (revision != _account.value.revision || token == null) throw ApiError(401, "stale_session", null, "账号已变化，请重新操作")
    }
    internal fun updateAccount(data: JSONObject, revision: Long) {
        requireAccountRevision(revision)
        val user = EngineApi.parseUser(data)
        if (user.id != _account.value.user?.id) throw ApiError(502, "identity_mismatch", null, "账号资料不匹配，请重新登录")
        _account.update { it.copy(user = user.copy(permissions = if (user.isAdmin || user.isSuper || user.isOwner) it.user?.permissions.orEmpty() else emptySet())) }
    }
    suspend fun refreshStaffPermissions() {
        val revision = _account.value.revision
        if (_account.value.user?.let { it.isAdmin || it.isSuper || it.isOwner } != true) return
        val permissions = try { accountRequest(revision, "/admin/access/me", null, "GET", emptyMap(), null) }
            catch (error: ApiError) { if (error.status == 403) return else throw error }
        val list = permissions.optJSONArray("permissions")
        _account.update { it.copy(user = it.user?.copy(permissions = (0 until (list?.length() ?: 0)).mapNotNull { i -> list?.optString(i) }.toSet())) }
    }
    suspend fun loginPasskey(context: android.content.Context) {
        if (_account.value.busy || _account.value.checking || token != null) return
        val revision = _account.value.revision
        _account.update { it.copy(busy = true, message = null) }
        try {
            val bridge = PasskeyBridge(context)
            val start = api.request("/auth/passkeys/login/options", body = json("platform" to "app"), origin = bridge.origin)
            val credential = bridge.signIn(start.getJSONObject("publicKey"))
            if (revision != _account.value.revision || token != null) throw ApiError(401, "stale_session", null, "账号已变化，请重新操作")
            val result = api.request("/auth/passkeys/login/verify", body = json("challengeToken" to start.getString("challengeToken"),
                "credential" to credential, "device" to app.getString(R.string.app_name), "platform" to "app"), origin = bridge.origin)
            if (revision != _account.value.revision || token != null) throw ApiError(401, "stale_session", null, "账号已变化，请重新操作")
            applyLogin(EngineApi.parseLogin(result))
        } catch (error: ApiError) { _account.update { it.copy(message = issue(error)) } }
        catch (error: kotlinx.coroutines.CancellationException) { throw error }
        catch (_: Exception) { _account.update { it.copy(message = "通行密钥登录未完成，请重试") } }
        finally { _account.update { it.copy(busy = false) } }
    }

    fun chooseFrom(track: Track, tracks: List<Track>) {
        if (token == null) { failPlayback("登录流声账号后可以播放"); return }
        heartGeneration++; heartJob?.cancel(); heartAdvance = null; heartMisses = 0; heartLastAttempt = 0
        _queueState.update { it.copy(heart = false, heartBusy = false) }
        val same = _now.value.track?.key == track.key
        val incoming = (tracks + track).distinctBy { it.key }
        installWindow(incoming, incoming.indexOfFirst { it.key == track.key })
        setQueueNotice(if (incoming.size > QueueStore.MAX_TRACKS) "共 ${incoming.size} 首，按播放进度自动接入" else null)
        shuffleTrail = mutableListOf(track.key)
        shuffleCursor = 0
        shuffleBag.clear()
        nextOverride = null
        updateQueueIndex(track)
        if (same) {
            checkpoint()
            notifySession()
            if (!_now.value.loading && !_now.value.playing) setPlaying(true)
        } else play(PlayRequest(track, requested = qualityFor(track)))
    }

    fun playbackQueue(): List<Track> = queue.toList()

    fun choose(track: Track) {
        val found = _catalog.value.tracks
        chooseFrom(track, if (track in found) found else listOf(track))
    }

    fun quality(tier: String) {
        val now = _now.value
        val track = now.track ?: return
        if (tier != "auto" && tier !in track.provider.tiers) return
        if (tier == now.requested && now.ready && (tier == "auto" || now.stream?.tier == tier)) return
        val previous = active?.restore ?: now.stream?.takeIf { now.ready }?.let {
            PreviousAudio(it, now.requested, _queueState.value.defaultQuality)
        }
        val position = currentPlaybackPositionMs()
        _queueState.update { it.copy(defaultQuality = tier) }
        play(PlayRequest(track, requested = tier, position = position, restore = previous), active?.autoplay ?: now.playing)
    }

    suspend fun dolbyListed(track: Track) = api.dolbyListed(track)
    suspend fun dolbyVersions(track: Track) = api.dolbyVersions(track)

    fun playDolbyVersion(original: Track, version: Track) {
        if (token == null || _now.value.track?.key != original.key || original.key == version.key ||
            original.provider != Provider.NETEASE || version.provider != Provider.NETEASE) return
        val all = (preceding + queue + following).toMutableList()
        val index = all.indexOfFirst { it.key == original.key }
        if (index < 0) return
        val existing = all.indexOfFirst { it.key == version.key }
        val selected = if (existing >= 0) existing else {
            all.add(index + 1, version)
            index + 1
        }
        installWindow(all, selected)
        // Request Dolby for this edition only, keeping the user's default and the original song.
        selectQueue(_queueState.value.index, tierOverride = "dolby")
    }

    suspend fun vividAvailable() = SpatialAssets.available(api.base)

    fun spatialOutput(value: SpatialPreference) {
        if (_spatialPreference.value == value) return
        _spatialPreference.value = value
        stylePreferences.edit().putString("music_spatial_output", value.name).apply()
        updateRoute()
    }

    fun audioDecoder(mediaId: String, name: String) {
        if (active?.mediaId != mediaId) return
        _now.update { it.copy(decoder = name) }
    }

    private fun restoreAudio(request: PlayRequest, reason: String): Boolean {
        val previous = request.restore ?: return false
        if (active?.mediaId != request.mediaId) return false
        val position = if (player?.currentMediaItem?.mediaId == request.mediaId)
            currentPlaybackPositionMs().coerceAtLeast(request.position) else request.position
        _queueState.update { it.copy(defaultQuality = previous.preference) }
        setQueueNotice("$reason，正在恢复原音质")
        val valid = previous.stream.takeIf { (it.expiresAt ?: Long.MAX_VALUE) > System.currentTimeMillis() + 5000 }
        enqueue(PlayRequest(request.track, previous.requested, position, resolvedStream = valid,
            fallback = "正在恢复原音质"), active?.autoplay == true)
        return true
    }

    fun toggle() = setPlaying(!(_now.value.playing || (active?.autoplay == true && _now.value.loading)))

    fun setPlaying(start: Boolean) {
        if (!start) heartAdvance = null
        val current = _now.value
        val track = current.track ?: return
        active = active?.copy(autoplay = start)
        _now.update { it.copy(wantsPlay = start) }
        notifySession()
        pendingPlayback = pendingPlayback?.copy(autoplay = start)
        if (!start) {
            startupWatch?.cancel()
            player?.pause()
            spectrumProcessor.clearLevels()
            checkpoint()
            syncDesktopLyrics()
            return
        }
        if (current.stream != null && active?.mediaId == player?.currentMediaItem?.mediaId &&
            player?.playbackState in setOf(Player.STATE_READY, Player.STATE_BUFFERING)) player?.play()
        else if (!current.loading) {
            val position = if (player?.playbackState == Player.STATE_ENDED ||
                (current.duration > 0 && current.position >= current.duration)) 0L else current.position
            play(PlayRequest(track, current.requested, position))
        }
    }

    fun selectQueue(index: Int, position: Long = 0, start: Boolean = true) =
        selectQueue(index, position, start, null)

    private fun selectQueue(index: Int, position: Long = 0, start: Boolean = true, tierOverride: String?) {
        heartAdvance = null
        nextOverride = null
        val track = queue.getOrNull(index) ?: return
        if (_queueState.value.mode == PlayMode.SHUFFLE && track.key != _now.value.track?.key) {
            shuffleTrail = shuffleTrail.take(shuffleCursor + 1).toMutableList().apply { add(track.key) }
            shuffleCursor = shuffleTrail.lastIndex
        }
        play(PlayRequest(track, requested = tierOverride ?: qualityFor(track), position = position.coerceAtLeast(0)), start)
    }

    fun move(direction: Int, start: Boolean = true): Boolean {
        heartAdvance = null
        if (queue.isEmpty()) return false
        val current = _now.value
        val currentTrack = current.track
        if (direction < 0 && currentTrack != null && current.position > 4_000) {
            if (seek(0)) {
                if (start && !current.playing) setPlaying(true)
            } else play(PlayRequest(currentTrack, requested = current.requested, position = 0), start)
            return true
        }
        val state = _queueState.value
        val index = queue.indexOfFirst { it.key == _now.value.track?.key }
        val forced = nextOverride?.takeIf { key -> direction > 0 && queue.any { it.key == key } }
        if (forced != null) {
            nextOverride = null
            if (state.mode == PlayMode.SHUFFLE) {
                shuffleTrail = shuffleTrail.take(shuffleCursor + 1).toMutableList().apply { add(forced) }
                shuffleCursor = shuffleTrail.lastIndex
            }
            val track = queue.first { it.key == forced }
            play(PlayRequest(track, requested = qualityFor(track)), start)
            return true
        }
        val acrossPage = if (state.mode == PlayMode.SHUFFLE)
            direction > 0 && shuffleBag.isEmpty() && shuffleTrail.distinct().size >= queue.size
        else index + direction !in queue.indices
        if (acrossPage && (preceding.isNotEmpty() || following.isNotEmpty())) {
            val all = preceding + queue + following
            val next = if (direction > 0) preceding.size + queue.size else preceding.size - 1
            if (next !in all.indices && state.mode == PlayMode.ORDER) return false
            val selected = (next + all.size) % all.size
            installWindow(all, selected)
            val track = all[selected]
            shuffleTrail = mutableListOf(track.key)
            shuffleCursor = 0
            shuffleBag.clear()
            play(PlayRequest(track, requested = qualityFor(track)), start)
            return true
        }
        val target = if (state.mode == PlayMode.SHUFFLE) {
            if (direction < 0) {
                if (shuffleCursor <= 0) return false
                shuffleCursor--
                queue.indexOfFirst { it.key == shuffleTrail[shuffleCursor] }
            } else if (shuffleCursor < shuffleTrail.lastIndex) {
                shuffleCursor++
                queue.indexOfFirst { it.key == shuffleTrail[shuffleCursor] }
            } else {
                shuffleBag.removeAll { key -> queue.none { it.key == key } || key == _now.value.track?.key }
                if (shuffleBag.isEmpty()) shuffleBag = queue.map { it.key }.filter { it != _now.value.track?.key }.shuffled().toMutableList()
                val key = shuffleBag.removeFirstOrNull() ?: _now.value.track?.key ?: queue.first().key
                shuffleTrail.add(key)
                shuffleCursor = shuffleTrail.lastIndex
                queue.indexOfFirst { it.key == key }
            }
        } else {
            val candidate = index + direction
            if (candidate !in queue.indices && state.mode == PlayMode.ORDER) return false
            (candidate % queue.size + queue.size) % queue.size
        }
        val track = queue.getOrNull(target) ?: return false
        play(PlayRequest(track, requested = qualityFor(track)), start)
        return true
    }

    fun seek(position: Long): Boolean {
        heartAdvance = null
        val current = _now.value
        val media = player ?: return false
        val request = active ?: return false
        if (!current.connected || current.stream == null || media.currentMediaItem?.mediaId != request.mediaId) return false
        val duration = current.knownDuration()
        if (duration <= 0) return false
        val target = position.coerceIn(0, duration)
        displayClock.reset()
        media.seekTo(target)
        _now.update { it.copy(position = target) }
        checkpoint()
        return true
    }

    private fun notifySession() { sessionRefresh() }

    private fun updateQueueIndex(track: Track?) {
        _queueState.update { it.copy(index = queue.indexOfFirst { t -> t.key == track?.key },
            shufflePrevious = shuffleCursor > 0) }
    }

    private fun qualityFor(track: Track): String = _queueState.value.defaultQuality.let {
        if (it == "auto" || it in track.provider.tiers) it else "auto"
    }

    private fun activateOwner(user: User) {
        if (ownerId == user.id && ownerId > 0) return
        preceding = emptyList(); following = emptyList()
        ownerId = user.id
        searchHistoryStore.activateOwner(ownerId)
        syncSearchHistory()
        historyStore.activateOwner(ownerId)
        val activeSession = token
        if (ownerId > 0L && activeSession != null) {
            val activeOwner = ownerId
            scope.launch { historyStore.drainPendingFinishes(activeOwner, activeSession) }
        }
        _queueState.value = queueStore.preferences(ownerId).let {
            if (ownerId > 0) it else it.copy(restoreEnabled = false,
                notice = "账号未返回稳定 ID，队列恢复暂不可用", noticeError = true)
        }
        val saved = queueStore.read(ownerId)
        if (saved != null) {
            _queueState.update { it.copy(tracks = saved.tracks, index = saved.index, notice = null, noticeError = false) }
            val track = saved.tracks[saved.index]
            val duration = track.durationMs.coerceAtLeast(0)
            shuffleTrail = mutableListOf(track.key)
            shuffleCursor = 0
            _now.update { it.copy(track = track, requested = saved.quality,
                position = if (duration > 0) saved.position.coerceAtMost(duration) else saved.position,
                duration = duration, notice = "已恢复队列，点击播放继续", noticeError = false,
                playing = false, loading = false) }
        }
        notifySession()
    }

    private fun checkpoint() {
        lastCheckpoint = SystemClock.elapsedRealtime()
        queueStore.write(ownerId, _queueState.value, _now.value)
    }

    private fun setQueueNotice(text: String?, error: Boolean = false, transient: Boolean = true) {
        queueNoticeJob?.cancel()
        _queueState.update { it.copy(notice = text, noticeError = error) }
        if (text != null && transient && !error) {
            queueNoticeJob = scope.launch {
                delay(6_000)
                _queueState.update { if (it.notice == text) it.copy(notice = null, noticeError = false) else it }
            }
        }
    }

    fun setRestoreEnabled(enabled: Boolean) {
        if (ownerId <= 0) return
        _queueState.update { it.copy(restoreEnabled = enabled) }
        checkpoint()
    }

    fun setMode(mode: PlayMode) {
        if (_queueState.value.mode == mode) return
        if (mode != PlayMode.SHUFFLE) lastNonShuffleMode = mode
        _queueState.update { it.copy(mode = mode) }
        shuffleTrail = mutableListOf<String>().apply { _now.value.track?.let { add(it.key) } }
        shuffleCursor = shuffleTrail.lastIndex
        shuffleBag.clear()
        updateQueueIndex(_now.value.track)
        notifySession()
        checkpoint()
    }

    fun disableShuffle() = setMode(lastNonShuffleMode)

    /** An explicit order choice ends heart continuation; session-driven repeat changes keep using setMode. */
    fun chooseMode(mode: PlayMode) {
        if (_queueState.value.heart) setHeart(false)
        setMode(mode)
    }

    /** One button cycles the four orders and then enters heart continuation when the source supports it. */
    fun cycleMode() {
        val state = _queueState.value
        if (state.heart) {
            setHeart(false)
            setMode(PlayMode.ORDER)
            return
        }
        when (state.mode) {
            PlayMode.ORDER -> setMode(PlayMode.LIST)
            PlayMode.LIST -> setMode(PlayMode.ONE)
            PlayMode.ONE -> setMode(PlayMode.SHUFFLE)
            PlayMode.SHUFFLE -> {
                setMode(PlayMode.ORDER)
                if (_now.value.track?.provider in listOf(Provider.NETEASE, Provider.KUGOU)) setHeart(true)
            }
        }
        if (state.mode != PlayMode.SHUFFLE || _now.value.track?.provider !in listOf(Provider.NETEASE, Provider.KUGOU))
            setQueueNotice(_queueState.value.mode.label)
    }

    fun setHeart(enabled: Boolean) {
        val track = _now.value.track
        if (enabled && (token == null || track?.provider !in listOf(Provider.NETEASE, Provider.KUGOU))) {
            setQueueNotice("心动模式需要登录，且当前歌曲来自网易云或酷狗", error = true, transient = false); return
        }
        heartGeneration++; heartJob?.cancel(); heartMisses = 0; heartLastAttempt = 0; heartSeed = ""; heartAdvance = null
        _queueState.update { it.copy(heart = enabled, heartBusy = false) }
        setQueueNotice(if (enabled) "心动模式已开启" else "心动模式已关闭")
        if (enabled) { setMode(PlayMode.ORDER); extendHeart(force = true) }
        notifySession()
        checkpoint()
    }

    private fun extendHeart(force: Boolean = false) {
        val state = _queueState.value
        val track = _now.value.track ?: return
        if (!state.heart || state.heartBusy || state.sleepWaiting || token == null || heartMisses >= 3 ||
            track.provider !in listOf(Provider.NETEASE, Provider.KUGOU)) return
        if (!force && (state.mode == PlayMode.ONE || following.isNotEmpty() || queue.lastIndex - state.index > 3)) return
        val clock = SystemClock.elapsedRealtime()
        if (!force && heartSeed == track.key && clock - heartLastAttempt < 30_000) return
        heartSeed = track.key; heartLastAttempt = clock
        val revision = _account.value.revision
        val owner = ownerId
        val generation = heartGeneration
        _queueState.update { it.copy(heartBusy = true) }
        heartJob = scope.launch {
            try {
                val found = authorized { browse.heart(track, queue, it) }
                if (revision != _account.value.revision || generation != heartGeneration || owner != ownerId ||
                    !_queueState.value.heart || _now.value.track?.key != track.key) return@launch
                val existing = (preceding + queue + following).mapTo(hashSetOf()) { it.key }
                val fresh = found.filter { it.key !in existing }.distinctBy { it.key }
                if (fresh.isEmpty()) {
                    heartMisses++
                    if (force || heartMisses >= 3) setHeart(false)
                    setQueueNotice("暂无新的心动推荐，可稍后长按重试",
                        error = true, transient = false)
                } else {
                    heartMisses = 0
                    val selected = preceding.size + _queueState.value.index.coerceAtLeast(0)
                    val all = (preceding + queue + following).toMutableList()
                    all.addAll(if (force) (selected + 1).coerceAtMost(all.size) else all.size, fresh)
                    installWindow(all, selected)
                    setQueueNotice("心动模式已续上 ${fresh.size} 首")
                    notifySession(); checkpoint()
                    if (heartAdvance == _now.value.track?.key && active?.autoplay == true) { heartAdvance = null; move(1) }
                }
            } catch (error: kotlinx.coroutines.CancellationException) { throw error }
            catch (error: ApiError) {
                if (revision == _account.value.revision && generation == heartGeneration && _now.value.track?.key == track.key) {
                    heartMisses++
                    if (force || error.status in setOf(401, 403) || heartMisses >= 3) setHeart(false)
                    setQueueNotice(error.message ?: "心动续播失败，请检查绑定", error = true, transient = false)
                }
            } finally {
                if (revision == _account.value.revision && generation == heartGeneration) _queueState.update { it.copy(heartBusy = false) }
            }
        }
    }

    fun enqueueTrack(track: Track, next: Boolean = false) {
        if (token == null) { _account.update { it.copy(message = "请先登录后编辑队列") }; return }
        val old = queue.indexOfFirst { it.key == track.key }
        val current = _now.value.track
        if (current?.key == track.key) return
        if (old < 0 && queue.size >= QueueStore.MAX_TRACKS) {
            setQueueNotice("队列最多保存 ${QueueStore.MAX_TRACKS} 首，请先移除一些曲目", error = true, transient = false); return
        }
        preceding = preceding.filterNot { it.key == track.key }
        following = following.filterNot { it.key == track.key }
        _queueState.update { it.copy(beforeCount = preceding.size, afterCount = following.size) }
        val list = queue.toMutableList().apply { if (old >= 0) removeAt(old) }
        val currentIndex = list.indexOfFirst { it.key == current?.key }
        if (next && currentIndex >= 0) { list.add(currentIndex + 1, track); nextOverride = track.key } else list.add(track)
        queue = list
        if (current == null) _now.update { it.copy(track = track, requested = qualityFor(track), notice = "已加入队列，点击播放", noticeError = false) }
        updateQueueIndex(_now.value.track)
        setQueueNotice(if (next) "已设为下一首播放" else "已加入播放队列")
        notifySession()
        checkpoint()
    }

    fun reorderQueue(from: Int, to: Int) {
        if (from !in queue.indices || to !in queue.indices || from == to) return
        val list = queue.toMutableList()
        list.add(to, list.removeAt(from))
        queue = list
        updateQueueIndex(_now.value.track)
        setQueueNotice("已调整队列顺序")
        notifySession()
        checkpoint()
    }

    fun removeQueue(index: Int) {
        val removed = queue.getOrNull(index) ?: return
        if (nextOverride == removed.key) nextOverride = null
        val current = _now.value.track
        val start = active?.autoplay ?: _now.value.playing
        val removingCurrent = current?.key == removed.key
        queue = queue.toMutableList().apply { removeAt(index) }
        val trailIndex = shuffleTrail.indexOf(removed.key)
        if (trailIndex >= 0) {
            shuffleTrail.removeAt(trailIndex)
            if (trailIndex < shuffleCursor) shuffleCursor--
        }
        shuffleBag.removeAll { it == removed.key }
        if (queue.isEmpty() && (preceding.isNotEmpty() || following.isNotEmpty())) {
            val all = preceding + following
            installWindow(all, preceding.size.coerceAtMost(all.lastIndex))
            selectQueue(_queueState.value.index, start = start)
            return
        }
        if (queue.isEmpty()) { clearQueue(); return }
        if (removingCurrent) {
            val nextIndex = index.coerceAtMost(queue.lastIndex)
            shuffleTrail.clear()
            shuffleCursor = -1
            setQueueNotice("已移出队列")
            selectQueue(nextIndex, start = start)
        } else {
            if (shuffleTrail.isEmpty()) current?.let { shuffleTrail.add(it.key) }
            val cursor = shuffleTrail.indexOfFirst { it == current?.key }
            shuffleCursor = if (cursor >= 0) cursor else shuffleTrail.lastIndex.coerceAtLeast(0)
            setQueueNotice("已移出队列")
            updateQueueIndex(current); notifySession(); checkpoint()
        }
    }

    fun clearQueue() {
        resetPlayback(clearSaved = true)
        checkpoint()
    }

    private fun resetPlayback(clearSaved: Boolean) {
        heartGeneration++; heartJob?.cancel(); heartAdvance = null; heartMisses = 0; heartLastAttempt = 0; heartSeed = ""
        chorusJob?.cancel(); chorusKey = ""; _chorus.value = emptyList()
        queueNoticeJob?.cancel(); queueNoticeJob = null
        if (clearSaved) queueStore.clear(ownerId) else checkpoint()
        playJob?.cancel()
        startupWatch?.cancel()
        pendingPlayback = null
        active = null
        cancelSleep()
        installWindow(emptyList(), 0)
        shuffleTrail.clear(); shuffleCursor = -1; shuffleBag.clear(); nextOverride = null
        _queueState.update { it.copy(index = -1, shufflePrevious = false, notice = null, noticeError = false, heartBusy = false) }
        player?.stop()
        player?.clearMediaItems()
        spectrumProcessor.clearLevels()
        desktopLyricsFetchJob?.cancel()
        currentLyricsTrackKey = null
        _currentLyrics.value = null
        _now.update { NowPlaying(connected = it.connected, dolby = it.dolby) }
        syncDesktopLyrics()
        notifySession()
    }

    fun stopPlayback() {
        updatePlayer()
        active = active?.copy(autoplay = false)
        player?.pause()
        player?.stop()
        spectrumProcessor.clearLevels()
        _now.update { it.copy(playing = false, loading = false, ready = false) }
        checkpoint()
        syncDesktopLyrics()
        notifySession()
    }

    fun setSleep(minutes: Int, finishCurrent: Boolean) {
        if (minutes !in 1..1440 || _now.value.track == null) return
        sleepEnd = SystemClock.elapsedRealtime() + minutes * 60_000L
        _queueState.update { it.copy(sleepRemainingMs = minutes * 60_000L,
            sleepFinishCurrent = finishCurrent, sleepWaiting = false) }
    }

    fun cancelSleep() {
        sleepEnd = 0L
        _queueState.update { it.copy(sleepRemainingMs = 0, sleepWaiting = false, sleepFinishCurrent = false) }
    }

    private fun tickSleep() {
        if (sleepEnd == 0L) return
        val left = (sleepEnd - SystemClock.elapsedRealtime()).coerceAtLeast(0)
        if (left > 0) {
            val rounded = ((left + 999) / 1000) * 1000
            if (rounded != _queueState.value.sleepRemainingMs) _queueState.update { it.copy(sleepRemainingMs = rounded) }
        } else {
            sleepEnd = 0L
            val current = _now.value
            if (_queueState.value.sleepFinishCurrent && current.track != null && (current.playing || current.loading)) {
                _queueState.update { it.copy(sleepRemainingMs = 0, sleepWaiting = true) }
            } else { setPlaying(false); cancelSleep() }
        }
    }

    private fun onTrackEnded() {
        if (_queueState.value.sleepWaiting) { setPlaying(false); cancelSleep(); return }
        if (_queueState.value.heart && following.isEmpty() && _queueState.value.mode != PlayMode.ONE && _queueState.value.index == queue.lastIndex && heartMisses < 3 &&
            _now.value.track?.provider in listOf(Provider.NETEASE, Provider.KUGOU)) {
            heartAdvance = _now.value.track?.key
            extendHeart(force = true)
            if (_queueState.value.heartBusy) return
        }
        if (_queueState.value.mode == PlayMode.ONE && nextOverride == null) {
            _now.value.track?.let { play(PlayRequest(it, requested = qualityFor(it))) }
        } else if (!move(1)) {
            active = active?.copy(autoplay = false)
            player?.pause()
            _now.update { it.copy(playing = false, wantsPlay = false, loading = false) }
            checkpoint()
        }
    }

    private data class PreviousAudio(val stream: Stream, val requested: String, val preference: String)

    private data class PlayRequest(
        val track: Track, val requested: String = "auto", val position: Long = 0,
        val skipDolby: Boolean = false, val skipVivid: Boolean = false, val refreshed: Boolean = false,
        val dash: Boolean = false, val fallback: String? = null, val mediaId: String = "",
        val autoplay: Boolean = true,
        val compatible: Boolean = false,
        val resolvedStream: Stream? = null, val restore: PreviousAudio? = null, val softwareRetry: Boolean = false
    )

    private fun play(request: PlayRequest, start: Boolean = true) {
        if (_now.value.track?.key != request.track.key) {
            heartGeneration++; heartJob?.cancel(); heartAdvance = null
            _queueState.update { it.copy(heartBusy = false, heart = it.heart &&
                request.track.provider in listOf(Provider.NETEASE, Provider.KUGOU)) }
        }
        loadChorus(request.track)
        val sleepStopped = _queueState.value.sleepWaiting && _now.value.track?.key != request.track.key
        if (sleepStopped) cancelSleep()
        val requestedStart = start && !sleepStopped
        playJob?.cancel()
        startupWatch?.cancel()
        if (currentLyricsTrackKey != request.track.key) {
            desktopLyricsFetchJob?.cancel()
            currentLyricsTrackKey = request.track.key
            _currentLyrics.value = null
            lyricRequestKey = null
        }
        val current = request.copy(mediaId = (++sequence).toString(), autoplay = requestedStart)
        active = current
        beginHistoryTracking(request.track)
        updateQueueIndex(request.track)
        player?.stop()
        player?.clearMediaItems()
        _now.update {
            NowPlaying(track = request.track, requested = request.requested, position = request.position,
                duration = request.track.durationMs, connected = it.connected, loading = true, wantsPlay = requestedStart,
                notice = request.fallback, noticeError = false, dolby = it.dolby, generation = sequence)
        }
        if (_desktopLyricsEnabled.value && _currentLyrics.value == null) ensureDesktopLyricsLoaded(request.track)
        syncDesktopLyrics()
        notifySession()
        checkpoint()
        val session = token
        if ((session == null && _account.value.checking) || (player == null && !serviceAttached)) {
            pendingPlayback = current
            if (player == null) requestConnection()
            _now.update { it.copy(notice = "正在连接播放服务") }
            return
        }
        pendingPlayback = null
        if (session == null || (request.track.provider == Provider.QQ && qqToken == null) || player == null) {
            val text = when {
                session == null -> "登录流声账号后可以播放"
                request.track.provider == Provider.QQ && qqToken == null -> "请先扫码登录 QQ 音乐"
                else -> "播放器正在连接，请稍后重试"
            }
            failPlayback(text)
            return
        }
        if (request.requested == "dolby" && !_now.value.dolby.canRequest(request.track.provider)) {
            play(request.copy(requested = "auto", fallback = "当前音频设备不支持杜比全景声，已切换自动音质"), start)
            return
        }
        val supportsDolby = _now.value.dolby.canRequest(request.track.provider) && !request.skipDolby
        val qqSession = qqToken
        playJob = scope.launch {
            try {
                val supportsVivid = current.track.provider == Provider.NETEASE && !current.skipVivid &&
                    !current.compatible && current.requested in setOf("auto", "vivid") && vividAvailable()
                if (current.requested == "vivid" && !supportsVivid) {
                    if (!restoreAudio(current, "臻音解码资源不可用"))
                        enqueue(current.copy(requested = "auto", skipVivid = true, resolvedStream = null,
                            fallback = "臻音资源不可用，已切换自动音质"), active?.autoplay == true)
                    return@launch
                }
                val tier = if (current.compatible) "standard" else current.requested
                var fallbackNotice: String? = null
                val stream = current.resolvedStream ?: try {
                    api.resolve(
                        current.track, tier, session, qqSession,
                        supportsDolby && !current.compatible, supportsVivid && !current.compatible,
                        current.refreshed, current.dash
                    )
                } catch (error: ApiError) {
                    val canTryYtmusic = current.restore == null && current.requested == "auto" && current.track.provider == Provider.NETEASE &&
                        error.status !in setOf(0, 401, 403) &&
                        error.code !in setOf("network", "authorization_required", "invalid_token")
                    if (canTryYtmusic) {
                        api.resolveYtmusicFallback(current.track, session)?.also {
                            fallbackNotice = "网易云暂不可播，已通过 YouTube Music 兜底播放"
                        } ?: throw error
                    } else {
                        throw error
                    }
                }
                if (active?.mediaId != current.mediaId || token != session) return@launch
                val vivid = stream.tier == "vivid" || stream.codec.contains("av3a", ignoreCase = true)
                if (vivid && !NativeSpatial.AVAILABLE) {
                    if (current.requested == "auto" && !current.compatible) {
                        enqueue(current.copy(compatible = true, resolvedStream = null,
                            fallback = "当前设备不支持臻音编码，正在切换兼容音质"), active?.autoplay == true)
                    } else failPlayback("当前设备不支持这条臻音音轨")
                    return@launch
                }
                if (vivid && current.compatible) {
                    failPlayback("兼容音质仍返回了不可用的臻音音轨，请选择其他歌曲")
                    return@launch
                }
                if ((stream.source == current.track.provider || current.restore != null) && current.requested != "auto" && stream.tier != current.requested) {
                    val actual = qualityName(stream.tier, stream.source)
                    val reason = "所选档位不可用，服务返回$actual"
                    if (restoreAudio(current, reason)) return@launch
                    if (current.requested == "dolby") {
                        setQueueNotice("$reason，已切换自动音质")
                        enqueue(current.copy(requested = "auto", skipDolby = true, resolvedStream = null,
                            fallback = reason), current.autoplay)
                    } else failPlayback("$reason，可选择自动或其他音质")
                    return@launch
                }
                if (stream.tier == "dolby" && !_now.value.dolby.canRequest(stream.source)) {
                    _now.update { it.copy(stream = stream) }
                    recoverSpatial(current, "当前音频设备无法播放杜比全景声")
                    return@launch
                }
                val mediaUri = if (vivid) {
                    _now.update { it.copy(notice = "正在准备臻音音轨，首次加载可能较久", noticeError = false) }
                    try {
                        SpatialAssets.prepare(app, api.base, stream)
                    } catch (error: kotlinx.coroutines.CancellationException) {
                        throw error
                    } catch (_: Exception) {
                        if (active?.mediaId == current.mediaId && token == session) {
                            if (!restoreAudio(current, "臻音解码准备失败")) {
                                if (current.skipVivid) failPlayback("未能取得兼容音轨")
                                else enqueue(current.copy(skipVivid = true, skipDolby = true, requested = "auto",
                                    resolvedStream = null, fallback = "臻音准备失败，已切换普通音质"), active?.autoplay == true)
                            }
                        }
                        return@launch
                    }
                } else android.net.Uri.parse(stream.url.toString())
                if (active?.mediaId != current.mediaId || token != session) return@launch
                NativeSpatial.softwareJoc = current.softwareRetry || !_now.value.dolby.joc ||
                    spatialPreference.value != SpatialPreference.AUTO
                val media = MediaItem.Builder().setMediaId(current.mediaId).setUri(mediaUri)
                    .setMediaMetadata(current.track.metadata())
                    .apply { if (!vivid && stream.dash) setMimeType(MimeTypes.APPLICATION_MPD) }.build()
                _now.update {
                    it.copy(
                        stream = stream,
                        notice = fallbackNotice ?: it.notice.takeIf { _ -> it.noticeError },
                        noticeError = if (fallbackNotice != null) false else it.noticeError
                    )
                }
                val shouldPlay = active?.autoplay == true
                player?.apply {
                    setMediaItem(media, current.position)
                    prepare()
                    playWhenReady = shouldPlay
                }
                notifySession()
                checkpoint()
                if (shouldPlay) startupWatch = scope.launch startup@{
                    delay(18_000)
                    val media = player ?: return@startup
                    if (active?.mediaId == current.mediaId && !media.isPlaying &&
                        media.playbackState in setOf(Player.STATE_IDLE, Player.STATE_BUFFERING)) {
                        val attempt = active ?: return@startup
                        recoverNetwork(attempt, stream, attempt.autoplay, media.currentPosition)
                    }
                }
            } catch (error: ApiError) {
                if (active?.mediaId != current.mediaId || token != session) return@launch
                when {
                    error.status == 401 && current.track.provider == Provider.QQ -> {
                        invalidateQq()
                        if (withTimeoutOrNull(2500) { isSessionExpired(session) } == true) endSession()
                        else failPlayback("QQ 会话已失效，请重新扫码")
                    }
                    error.status == 401 -> {
                        endSession()
                        _account.update { it.copy(message = "登录已失效，请重新登录") }
                    }
                    restoreAudio(current, "音质切换失败") -> return@launch
                    current.requested == "dolby" && error.status in setOf(422, 502, 503, 504) -> {
                        setQueueNotice("未取得杜比音轨，已切换自动音质")
                        enqueue(current.copy(requested = "auto", skipDolby = true, resolvedStream = null,
                            dash = false, fallback = "正在重新获取音轨"), current.autoplay)
                    }
                    current.track.provider == Provider.YTMUSIC &&
                        error.code == "playback_format_unavailable" && !current.dash ->
                        enqueue(current.copy(dash = true, resolvedStream = null, fallback = "正在切换 M4A 兼容格式"),
                            active?.autoplay == true)
                    current.requested == "auto" && !current.compatible && error.status in setOf(0, 422, 502, 503, 504) ->
                        enqueue(current.copy(compatible = true, dash = false, fallback = "正在尝试兼容音质"), active?.autoplay == true)
                    else -> failPlayback(issue(error))
                }
            }
        }
    }

    private suspend fun isSessionExpired(session: String): Boolean = try {
        api.user(session)
        false
    } catch (error: ApiError) {
        error.status == 401
    }

    private fun updateRoute() {
        val hadAc4 = _now.value.dolby.ac4
        val available = dolbyCapabilities(app)
        val preference = spatialPreference.value
        val headphones = audioManager.getDevices(AudioManager.GET_DEVICES_OUTPUTS).any {
            it.type in setOf(AudioDeviceInfo.TYPE_WIRED_HEADSET, AudioDeviceInfo.TYPE_WIRED_HEADPHONES,
                AudioDeviceInfo.TYPE_USB_HEADSET, AudioDeviceInfo.TYPE_BLUETOOTH_A2DP,
                AudioDeviceInfo.TYPE_BLE_HEADSET, AudioDeviceInfo.TYPE_HEARING_AID)
        }
        val stereo = preference == SpatialPreference.SPEAKERS || (preference == SpatialPreference.AUTO && !headphones)
        val software = !available.joc || preference != SpatialPreference.AUTO
        val changed = stereo != NativeSpatial.stereo || software != NativeSpatial.softwareJoc
        NativeSpatial.stereo = stereo
        NativeSpatial.softwareJoc = software
        _now.update { it.copy(dolby = available) }
        val current = active ?: return
        val stream = _now.value.stream ?: return
        if (stream.tier == "dolby" && _now.value.codec == MimeTypes.AUDIO_AC4) {
            // Output preferences only affect software renderers. Keep native AC-4 playing.
            if (hadAc4 && !available.ac4) recoverSpatial(current, "当前输出不再支持杜比 AC-4", tryDash = false)
            return
        }
        if (!available.canRequest(stream.source) && stream.tier == "dolby") {
            recoverSpatial(current, "音频输出已切换，杜比全景声不可用", tryDash = false)
        } else if (changed && stream.tier in setOf("vivid", "dolby")) {
            enqueue(current.copy(resolvedStream = stream, position = currentPlaybackPositionMs(),
                softwareRetry = false, fallback = "正在切换空间音频输出"), current.autoplay)
        }
    }

    private fun loadChorus(track: Track) {
        if (chorusKey == track.key) return
        chorusJob?.cancel(); chorusKey = track.key; _chorus.value = emptyList()
        if (track.provider != Provider.NETEASE) return
        chorusCache[track.key]?.takeIf { SystemClock.elapsedRealtime() - it.first < 600_000 }?.let { _chorus.value = it.second; return }
        chorusJob = scope.launch {
            try {
                val data = withTimeoutOrNull(5000) { api.request("/song/chorus", mapOf("id" to track.id)) } ?: return@launch
                if (data.value("id") != track.id || !data.has("segments")) return@launch
                val segments = data.optJSONArray("segments")?.objects().orEmpty().mapNotNull { row ->
                    val start = row.optLong("startMs", -1); val end = row.optLong("endMs", -1)
                    if (start >= 0 && end > start && end <= 9_007_199_254_740_991L) ChorusSegment(start, end) else null
                }.distinct().sortedBy { it.start }
                if (chorusKey == track.key) {
                    _chorus.value = segments
                    if (chorusCache.size >= 24) chorusCache.remove(chorusCache.keys.first())
                    chorusCache[track.key] = SystemClock.elapsedRealtime() to segments
                }
            } catch (error: kotlinx.coroutines.CancellationException) { throw error }
            catch (_: ApiError) { /* Supplemental metadata never blocks audio or seeking. */ }
        }
    }

    private fun updatePlayer() {
        val media = player ?: return
        if (media.currentMediaItem?.mediaId != active?.mediaId || _now.value.stream == null) return
        val audio = media.currentTracks.selectedAudio()
        _now.update {
            it.copy(playing = media.isPlaying, wantsPlay = media.playWhenReady, loading = media.playbackState == Player.STATE_BUFFERING,
                ready = media.playbackState == Player.STATE_READY && audio != null &&
                    (it.stream?.tier != "dolby" || audio.matchesDolbyTier()),
                position = media.currentPosition.coerceAtLeast(0),
                buffered = media.bufferedPosition.coerceAtLeast(0),
                duration = media.duration.takeUnless { value -> value == C.TIME_UNSET }?.coerceAtLeast(0) ?: 0)
        }
        if (_now.value.ready && active?.restore != null) active = active?.copy(restore = null)
        if (media.isPlaying) extendHeart()
        val trackedKey = activeRemoteTrackKey
        if (trackedKey != null && trackedKey == _now.value.track?.key) {
            val nowElapsed = SystemClock.elapsedRealtime()
            if (media.isPlaying) {
                if (activeRemoteLastTickMs > 0L) {
                    val delta = (nowElapsed - activeRemoteLastTickMs).coerceIn(0L, 5_000L)
                    activeRemoteAccumMs += delta
                }
                activeRemoteLastTickMs = nowElapsed
                if (activeRemoteAccumMs - activeRemoteReportedMs >= 30_000L) {
                    flushRemotePlay(finished = false)
                }
            } else {
                activeRemoteLastTickMs = 0L
                if (media.playbackState == Player.STATE_ENDED) {
                    flushRemotePlay(finished = true)
                }
            }
        }
        val current = _now.value
        if (current.ready && current.stream != null && current.notice != null && !current.noticeError) {
            _now.update { it.copy(notice = null) }
        }
        val signature = listOf(
            _now.value.track?.key, _now.value.stream != null, _now.value.loading, _now.value.playing,
            _now.value.ready, _now.value.duration,
            _queueState.value.tracks.size, _queueState.value.index, _queueState.value.mode, _queueState.value.heart
        )
        if (signature != sessionSignature) { sessionSignature = signature; notifySession() }
        spectrumProcessor.onPlayStateChanged(media.isPlaying)
        if (!media.isPlaying) spectrumProcessor.clearLevels()
        syncDesktopLyrics()
    }

    private val displayClock = LyricsPlaybackClock(
        position = ::currentPlaybackPositionMs,
        speed = { player?.playbackParameters?.speed ?: 1f }
    )

    fun displayPosition(frame: Long): Long = displayClock.read(frame, _now.value)

    fun currentPlaybackPositionMs(): Long {
        val media = player
        return if (media != null && media.currentMediaItem?.mediaId == active?.mediaId && _now.value.stream != null) {
            media.currentPosition.coerceAtLeast(0L)
        } else {
            _now.value.position.coerceAtLeast(0L)
        }
    }

    fun setDesktopLyricsEnabled(enabled: Boolean) {
        if (enabled && !hasOverlayPermission(app)) {
            _desktopLyricsEnabled.value = false
            stylePreferences.edit().putBoolean("desktop_lyrics_enabled", false).apply()
            desktopOverlay.detach()
            return
        }
        _desktopLyricsEnabled.value = enabled
        stylePreferences.edit().putBoolean("desktop_lyrics_enabled", enabled).apply()
        if (enabled) {
            _now.value.track?.let { track ->
                if (_currentLyrics.value == null || currentLyricsTrackKey != track.key) {
                    ensureDesktopLyricsLoaded(track)
                }
            }
        }
        syncDesktopLyrics()
    }

    fun setDesktopLyricsLocked(locked: Boolean) {
        _desktopLyricsLocked.value = locked
        stylePreferences.edit().putBoolean("desktop_lyrics_locked", locked).apply()
        syncDesktopLyrics()
    }

    fun setDesktopLyricsTranslation(show: Boolean) {
        _desktopLyricsTranslation.value = show
        stylePreferences.edit().putBoolean("desktop_lyrics_translation", show).apply()
        syncDesktopLyrics()
    }

    fun onOverlayPermissionRevoked() {
        _desktopLyricsEnabled.value = false
        stylePreferences.edit().putBoolean("desktop_lyrics_enabled", false).apply()
        desktopOverlay.detach()
    }

    fun refreshDesktopOverlayPermission() {
        if (_desktopLyricsEnabled.value && !hasOverlayPermission(app)) {
            onOverlayPermissionRevoked()
        } else {
            syncDesktopLyrics()
        }
    }

    fun setAppForeground(foreground: Boolean) {
        desktopOverlay.setAppForeground(foreground)
    }

    fun notifyDesktopLyricsConfigChanged() {
        syncDesktopLyrics()
    }

    private fun ensureDesktopLyricsLoaded(track: Track) {
        desktopLyricsFetchJob?.cancel()
        val key = track.key
        val stylePrefs = app.getSharedPreferences("engine_lyrics", Context.MODE_PRIVATE)
        val matchQuery = stylePrefs.getString("match.$key", "").orEmpty()
        val parts = matchQuery.split('\n', limit = 2)
        val priority = LyricPriorityMode.entries.firstOrNull {
            it.name == stylePrefs.getString("pref.priority_mode", null)
        } ?: LyricPriorityMode.AUTO_VERBATIM
        desktopLyricsFetchJob = scope.launch {
            runCatching { lyrics(track, parts.first(), parts.getOrElse(1) { "" }, priority) }
        }
    }

    private fun syncDesktopLyrics() {
        desktopOverlay.sync(
            enabled = _desktopLyricsEnabled.value,
            locked = _desktopLyricsLocked.value,
            showTranslation = _desktopLyricsTranslation.value,
            now = _now.value,
            lyrics = _currentLyrics.value
        )
    }

    private fun handlePlaybackError(current: PlayRequest, error: PlaybackException) {
        val stream = _now.value.stream ?: return
        val position = player?.currentPosition?.coerceAtLeast(0) ?: current.position
        if (error.errorCode in 2000..2999) {
            recoverNetwork(current, stream, current.autoplay, position)
        } else if (stream.tier != "dolby" && restoreAudio(current, "所选音轨无法解码")) {
            return
        } else if (stream.tier == "vivid" && !current.compatible) {
            enqueue(current.copy(position = position, compatible = true, requested = "auto", resolvedStream = null,
                dash = false, fallback = "臻音解码中断，已切换兼容音质"), current.autoplay)
        } else if (stream.tier == "dolby") {
            val ac4 = _now.value.codec == MimeTypes.AUDIO_AC4 || player?.currentTracks?.hasAc4() == true
            recoverSpatial(current, if (ac4) "当前设备未能解码杜比 AC-4" else "当前设备未能播放杜比全景声")
        } else if (current.requested == "auto" && !current.compatible && stream.tier != "standard") {
            enqueue(current.copy(position = position, compatible = true, resolvedStream = null, dash = false,
                fallback = "当前音轨无法解码，正在切换兼容音质"), current.autoplay)
        } else {
            failPlayback("音轨无法播放，请尝试其他音质（${error.errorCode}）")
        }
    }

    private fun recoverNetwork(current: PlayRequest, stream: Stream, start: Boolean, position: Long) {
        val alternate = stream.alternateHosts.firstOrNull()
        val next = when {
            alternate != null && (stream.expiresAt == null || stream.expiresAt > System.currentTimeMillis()) ->
                current.copy(resolvedStream = stream.copy(url = stream.url.newBuilder().host(alternate).build(),
                    alternateHosts = stream.alternateHosts.drop(1)), fallback = "正在切换音源线路")
            !current.refreshed ->
                current.copy(refreshed = true, resolvedStream = null, fallback = "正在刷新播放地址")
            stream.tier == "dolby" -> {
                recoverSpatial(current, "杜比音源暂时无法连接")
                return
            }
            restoreAudio(current, "所选音轨连接失败") -> return
            current.requested == "auto" && !current.compatible && stream.tier != "standard" ->
                current.copy(compatible = true, resolvedStream = null, dash = false, fallback = "正在尝试兼容音质")
            else -> null
        }
        if (next != null) enqueue(next.copy(position = position.coerceAtLeast(0)), start)
        else failPlayback("音源暂时无法连接，请稍后重试")
    }

    private fun recoverSpatial(current: PlayRequest, reason: String, tryDash: Boolean = true) {
        val stream = _now.value.stream ?: return
        val position = currentPlaybackPositionMs()
        val wasPlaying = current.autoplay
        val next = when {
            tryDash && _now.value.dolby.joc && stream.tier == "dolby" &&
                current.track.provider == Provider.BILIBILI && !stream.dash && !current.dash ->
                current.copy(dash = true, resolvedStream = null, fallback = "正在尝试 DASH 音轨")
            _now.value.dolby.joc && NativeSpatial.AVAILABLE && !current.softwareRetry &&
                !NativeSpatial.softwareJoc && _now.value.codec == MimeTypes.AUDIO_E_AC3_JOC ->
                current.copy(softwareRetry = true, resolvedStream = stream, fallback = "正在尝试软件空间解码")
            restoreAudio(current, reason) -> return
            current.requested != "auto" -> current.copy(requested = "auto", skipDolby = true,
                resolvedStream = null, dash = false, fallback = "$reason，已切换自动音质")
            current.skipDolby -> null
            else -> current.copy(skipDolby = true, resolvedStream = null, dash = false,
                refreshed = false, fallback = reason)
        }
        if (next != null) {
            if (next.skipDolby) setQueueNotice("$reason，已切换自动音质")
            enqueue(next.copy(position = position), wasPlaying)
        } else {
            player?.stop()
            player?.clearMediaItems()
            failPlayback("$reason，可选择自动或其他音质")
        }
    }

    private fun enqueue(request: PlayRequest, start: Boolean) {
        val current = active
        handler.post { if (current != null && active?.mediaId == current.mediaId) play(request, active?.autoplay ?: start) }
    }

    private fun failPlayback(message: String) {
        active = null
        pendingPlayback = null
        startupWatch?.cancel()
        player?.stop()
        player?.clearMediaItems()
        _now.update { it.copy(stream = null, playing = false, wantsPlay = false, loading = false, ready = false,
            notice = message, noticeError = true, codec = null) }
        notifySession()
        checkpoint()
    }

    fun openQq() {
        if (token == null || _qq.value.open) return
        _qq.update { it.copy(open = true, busy = true, status = "正在获取扫码通道") }
        qqJob = scope.launch {
            try {
                val result = api.request("/qqmusic/login/channels").optJSONObject("data")?.optJSONArray("channels")
                val channels = if (result == null) emptyList() else (0 until result.length()).map(result::optString)
                    .filter { it in QQ_CHANNELS }
                _qq.update {
                    it.copy(channels = channels, busy = false,
                        status = if (channels.isEmpty()) "服务未开放 QQ 扫码通道" else "")
                }
            } catch (error: ApiError) {
                _qq.update { it.copy(busy = false, status = issue(error)) }
            }
        }
    }

    fun startQq(channel: String) {
        val session = token ?: return
        if (_qq.value.busy || channel !in _qq.value.channels) return
        _qq.update { it.copy(busy = true, qr = null, status = "正在生成二维码") }
        qqJob = scope.launch {
            var key: String? = null
            try {
                pendingQqCancel?.join()
                val response = api.request("/qqmusic/login/qr/key", body = json("channel" to channel), token = session)
                key = response.optJSONObject("data")?.value("unikey")?.takeIf { QR_KEY.matches(it) }
                    ?: throw ApiError(502, "qq_qr", null, "QQ 音乐未返回有效的二维码标识")
                val data = json("key" to key)
                val result = api.request("/qqmusic/login/qr/create", body = data, token = session)
                val qr = result.optJSONObject("data")?.value("qrimg")?.takeIf { it.length <= 262144 && QR_IMAGE.matches(it) }
                    ?: throw ApiError(502, "qq_qr", null, "QQ 音乐未返回有效的二维码图片")
                _qq.update { it.copy(qr = qr, status = "请用所选应用扫码") }
                val authorized = withTimeoutOrNull(180_000) { pollQq(data, session) }
                if (authorized == null) {
                    _qq.update { it.copy(status = "二维码已过期，请重新生成", qr = null, busy = false) }
                } else {
                    key = null
                    qqToken = authorized
                libraryChanged()
                    _qq.value = QqState(authorized = true)
                }
            } catch (error: ApiError) {
                _qq.update { it.copy(status = issue(error), qr = null, busy = false) }
            } finally {
                key?.let { qrKey ->
                    withContext(NonCancellable) {
                        withTimeoutOrNull(3000) {
                            try {
                                api.request("/qqmusic/login/qr/cancel", body = json("key" to qrKey), token = session)
                            } catch (_: ApiError) { /* The server also expires unused QR keys. */ }
                        }
                    }
                }
            }
        }
    }

    private suspend fun pollQq(data: JSONObject, session: String): String {
        while (true) {
            delay(1800)
            val result = api.request("/qqmusic/login/qr/check", body = data, token = session)
            when (result.optInt("code")) {
                803 -> return result.optJSONObject("data")?.value("session")?.takeIf { QQ_SESSION.matches(it) }
                    ?: throw ApiError(502, "qq_session", null, "QQ 音乐未返回个人会话")
                800 -> throw ApiError(400, "qq_expired", null, "二维码已过期，请重新生成")
                802 -> _qq.update { it.copy(status = "已扫码，请在手机确认") }
                801 -> Unit
                else -> throw ApiError(502, "qq_qr", null, "QQ 扫码暂不可用，请重新生成")
            }
        }
    }

    fun closeQq() {
        qqJob?.takeIf { it.isActive }?.let {
            it.cancel()
            pendingQqCancel = it
        }
        _qq.value = QqState(authorized = qqToken != null)
    }

    fun disconnectQq() {
        val session = token ?: return
        val qqSession = qqToken ?: return
        invalidateQq()
        scope.launch {
            try {
                api.request("/qqmusic/logout", body = json("confirm" to 1), token = session, qqSession = qqSession)
            } catch (error: ApiError) {
                if (error.status != 401 && token == session) {
                    _account.update { it.copy(message = "本机已断开 QQ，服务器撤销请求失败") }
                }
            }
        }
    }

    private fun invalidateQq() {
        qqToken = null
        _qq.update { it.copy(authorized = false) }
        libraryChanged()
    }


    private fun issue(error: ApiError): String = when {
        error.status == 429 -> error.retryAfter?.let { "操作过于频繁，请在 $it 秒后重试" } ?: "操作过于频繁，请稍后重试"
        error.code == "ytmusic_media_expired" -> "YouTube Music 播放票据已过期，请点击重试"
        error.code == "playback_format_unavailable" -> "当前音轨暂无可用封装格式，可尝试其他音质"
        error.code == "ytmusic_login_required" || error.code == "ytmusic_login_expired" -> "服务端 YouTube Music 凭据暂不可用"
        error.code == "ytmusic_unavailable" -> "服务端尚未启用 YouTube Music 适配器"
        error.code == "ytmusic_busy" -> "YouTube Music 请求繁忙，请稍后重试"
        error.code == "ytmusic_upstream_timeout" -> "YouTube Music 上游响应超时，请稍后重试"
        else -> error.message ?: "请求失败"
    }

    private companion object {
        val QQ_CHANNELS = setOf("qqmusic", "qq", "wechat", "mobile")
        val QR_KEY = Regex("[a-f0-9]{48}")
        val QR_IMAGE = Regex("data:image/(png|jpeg|gif|webp);base64,[A-Za-z0-9+/=]+")
        val QQ_SESSION = Regex("[a-f0-9]{64}")
    }
}
