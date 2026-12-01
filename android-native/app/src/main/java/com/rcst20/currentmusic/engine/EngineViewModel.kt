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
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.MimeTypes
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.Tracks
import androidx.media3.session.MediaController
import androidx.media3.session.SessionToken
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
    val user: User? = null, val checking: Boolean = true, val busy: Boolean = false,
    val challenge: Challenge? = null, val message: String? = null, val retryAt: Long = 0, val sms: Boolean = false
)

internal data class CatalogState(
    val provider: Provider = Provider.NETEASE, val query: String = "", val tracks: List<Track> = emptyList(),
    val busy: Boolean = false, val searched: Boolean = false, val nextOffset: Int? = null, val error: String? = null
)

internal data class NowPlaying(
    val track: Track? = null, val stream: Stream? = null, val requested: String = "auto",
    val playing: Boolean = false, val loading: Boolean = false, val ready: Boolean = false,
    val connected: Boolean = false, val position: Long = 0, val duration: Long = 0,
    val notice: String? = null, val codec: String? = null, val dolby: Boolean = false
)

internal data class QqState(
    val open: Boolean = false, val channels: List<String> = emptyList(), val qr: String? = null,
    val status: String = "", val busy: Boolean = false, val authorized: Boolean = false
)

internal class EngineViewModel @JvmOverloads constructor(
    private val app: Application, private val api: EngineApi = EngineApi(),
    private val vault: SessionVault = SessionVault(app)
) : AndroidViewModel(app) {
    private val _account = MutableStateFlow(AccountState())
    val account = _account.asStateFlow()
    private val _catalog = MutableStateFlow(CatalogState())
    val catalog = _catalog.asStateFlow()
    private val _now = MutableStateFlow(NowPlaying())
    val now = _now.asStateFlow()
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
    private var player: MediaController? = null
    private var sequence = 0L
    private var queue: List<Track> = emptyList()
    private val audioManager = app.getSystemService(Context.AUDIO_SERVICE) as AudioManager
    private val handler = Handler(Looper.getMainLooper())
    private val audioDevices = object : AudioDeviceCallback() {
        override fun onAudioDevicesAdded(added: Array<out AudioDeviceInfo>) = updateRoute()
        override fun onAudioDevicesRemoved(removed: Array<out AudioDeviceInfo>) = updateRoute()
    }

    private val connection = MediaController.Builder(app, SessionToken(app, ComponentName(app, PlaybackService::class.java)))
        .buildAsync()

    init {
        audioManager.registerAudioDeviceCallback(audioDevices, handler)
        updateRoute()
        connection.addListener({
            player = runCatching { connection.get() }.getOrNull()
            player?.addListener(object : Player.Listener {
                override fun onEvents(player: Player, events: Player.Events) {
                    if (player.currentMediaItem?.mediaId != active?.mediaId || active == null) return
                    updatePlayer()
                    if (!events.contains(Player.EVENT_PLAYBACK_STATE_CHANGED)) return
                    if (player.playbackState == Player.STATE_READY) startupWatch?.cancel()
                    if (player.playbackState == Player.STATE_ENDED) {
                        if (!move(1)) _now.update { it.copy(playing = false, loading = false) }
                    }

                }

                override fun onTracksChanged(tracks: Tracks) {
                    val current = active ?: return
                    if (player?.currentMediaItem?.mediaId != current.mediaId) return
                    val audio = tracks.selectedAudio() ?: return
                    if (_now.value.stream?.tier == "dolby" && audio.sampleMimeType != MimeTypes.AUDIO_E_AC3_JOC) {
                        recoverSpatial(current, "当前音轨不含杜比全景声")
                    } else {
                        _now.update { it.copy(codec = audio.sampleMimeType) }
                    }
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
            _now.update { it.copy(connected = player != null) }
            val pending = pendingPlayback
            pendingPlayback = null
            if (pending != null) {
                if (player != null) play(pending, pending.autoplay)
                else failPlayback("播放器连接失败，请重开应用后重试")
            }
        }, { command -> handler.post(command) })
        viewModelScope.launch {
            val saved = withContext(Dispatchers.IO) { vault.read() }
            if (saved != null) {
                try {
                    val user = api.user(saved)
                    token = saved
                    _account.update { it.copy(user = user) }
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
        viewModelScope.launch {
            val modes = runCatching { api.request("/auth/sms").value("mode") }.getOrDefault("")
            _account.update { it.copy(sms = modes in setOf("webhook", "ncm")) }
        }
        viewModelScope.launch {
            while (true) {
                if (active != null) updatePlayer()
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
        viewModelScope.launch {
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
                val restored = withContext(Dispatchers.IO) { vault.save(session.token) }
                token = session.token
                qqToken = null
                _qq.value = QqState()
                _account.update {
                    it.copy(user = session.user, challenge = null,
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
        playJob?.cancel()
        startupWatch?.cancel()
        pendingPlayback = null
        active = null
        queue = emptyList()
        player?.stop()
        player?.clearMediaItems()
        _now.update { NowPlaying(connected = it.connected, dolby = it.dolby) }
        _account.update { it.copy(user = null, challenge = null) }
    }

    fun provider(provider: Provider) {
        val current = _catalog.value
        if (provider == current.provider) return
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
        searchJob = viewModelScope.launch {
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

    suspend fun lyrics(track: Track) = browse.lyrics(track)

    suspend fun detail(entry: CatalogEntry, offset: Int) = browse.detail(entry, offset)

    suspend fun playlists(platform: Provider, source: String, offset: Int) =
        authorized { browse.playlists(platform, source, offset, it) }

    suspend fun playlistDetail(id: String, offset: Int) = authorized { browse.playlistDetail(id, offset, it) }

    suspend fun favorites(platform: Provider, source: String, offset: Int) =
        authorized { browse.favorites(platform, source, offset, it) }

    suspend fun createPlaylist(platform: Provider, source: String, name: String) =
        authorized { browse.createPlaylist(platform, source, name, it) }

    suspend fun setFavorite(track: Track, selected: Boolean) = authorized { browse.setFavorite(track, selected, it) }

    suspend fun addTrack(track: Track, playlist: CloudPlaylist) = authorized { browse.addTrack(track, playlist, it) }

    suspend fun importPlaylist(url: String, requestId: String) =
        authorized { browse.importPlaylist(url, requestId, it, qqToken) }

    suspend fun devices() = authorized { browse.devices(it) }
    suspend fun revokeDevice(id: String) = authorized { browse.revokeDevice(id, it) }

    suspend fun connection(provider: Provider) = authorized { browse.connection(provider, it) }
    suspend fun sendBindingCode(provider: Provider, phone: String) =
        authorized { browse.sendBindingCode(provider, phone, it) }
    suspend fun bindPhone(provider: Provider, phone: String, code: String) =
        authorized { browse.bindPhone(provider, phone, code, it) }
    suspend fun unbind(provider: Provider) = authorized { browse.unbind(provider, it) }

    private suspend fun <T> authorized(request: suspend (String) -> T): T {
        val session = token ?: throw ApiError(401, "missing_session", null, "请先登录流声账号")
        val result = request(session)
        if (token != session) throw ApiError(401, "stale_session", null, "账号已切换，请刷新")
        return result
    }

    fun chooseFrom(track: Track, tracks: List<Track>) {
        if (_now.value.track?.let { it.provider == track.provider && it.id == track.id } == true) {
            if (!_now.value.loading && !_now.value.playing) toggle()
            return
        }
        queue = tracks
        play(PlayRequest(track))
    }

    fun playbackQueue(): List<Track> = queue.toList()

    fun choose(track: Track) {
        val found = _catalog.value.tracks
        chooseFrom(track, if (track in found) found else listOf(track))
    }

    fun quality(tier: String) {
        val track = _now.value.track ?: return
        if (tier == "vivid" || (tier != "auto" && tier !in track.provider.tiers)) return
        val now = _now.value
        val start = now.stream == null || player?.playWhenReady == true
        play(PlayRequest(track, requested = tier, position = now.position), start)
    }

    fun toggle() {
        val current = _now.value
        val track = current.track ?: return
        if (current.stream != null && active?.mediaId == player?.currentMediaItem?.mediaId && active != null) {
            if (current.playing) player?.pause() else if (player?.playbackState == Player.STATE_ENDED) {
                player?.seekTo(0)
                player?.play()
            } else player?.play()
        } else if (!current.loading) {
            play(PlayRequest(track, current.requested, current.position))
        }
    }

    fun move(direction: Int): Boolean {
        val track = _now.value.track ?: return false
        val index = queue.indexOf(track).takeIf { it >= 0 } ?: return false
        val next = queue.getOrNull(index + direction) ?: return false
        play(PlayRequest(next))
        return true
    }

    fun seek(position: Long) {
        if (_now.value.duration > 0) player?.seekTo(position.coerceIn(0, _now.value.duration))
    }

    private data class PlayRequest(
        val track: Track, val requested: String = "auto", val position: Long = 0,
        val skipDolby: Boolean = false, val refreshed: Boolean = false,
        val dash: Boolean = false, val fallback: String? = null, val mediaId: String = "",
        val autoplay: Boolean = true,
        val compatible: Boolean = false,
        val resolvedStream: Stream? = null
    )

    private fun play(request: PlayRequest, start: Boolean = true) {
        playJob?.cancel()
        startupWatch?.cancel()
        val current = request.copy(mediaId = (++sequence).toString(), autoplay = start)
        active = current
        player?.stop()
        player?.clearMediaItems()
        _now.update {
            NowPlaying(track = request.track, requested = request.requested, position = request.position,
                connected = it.connected, loading = true, notice = request.fallback, dolby = it.dolby)
        }
        val session = token
        if ((session == null && _account.value.checking) || (player == null && !connection.isDone)) {
            pendingPlayback = current
            _now.update { it.copy(notice = "正在连接播放服务") }
            return
        }
        pendingPlayback = null
        if (session == null || (request.track.provider == Provider.QQ && qqToken == null) || player == null ||
            (request.requested == "dolby" && !_now.value.dolby)) {
            val text = when {
                session == null -> "登录流声账号后可以播放"
                request.track.provider == Provider.QQ && qqToken == null -> "请先扫码登录 QQ 音乐"
                player == null -> "播放器正在连接，请稍后重试"
                else -> "当前音频设备无法播放杜比全景声，可选择自动或其他音质"
            }
            failPlayback(text)
            return
        }
        val supportsDolby = _now.value.dolby && !request.skipDolby
        val qqSession = qqToken
        playJob = viewModelScope.launch {
            try {
                val tier = if (current.compatible) "standard" else current.requested
                val stream = current.resolvedStream ?: api.resolve(current.track, tier, session, qqSession,
                    supportsDolby && !current.compatible, false, current.refreshed, current.dash)
                if (stream.source == Provider.NETEASE && (stream.tier == "vivid" ||
                        stream.codec.contains("av3a", ignoreCase = true))) {
                    if (current.requested == "auto" && !current.compatible) {
                        enqueue(current.copy(compatible = true, resolvedStream = null,
                            fallback = "当前设备不支持臻音编码，正在切换兼容音质"), start)
                    } else failPlayback("当前设备不支持这条臻音音轨")
                    return@launch
                }
                if (current.requested != "auto" && stream.tier != current.requested) {
                    failPlayback("所选档位不可用。服务返回${qualityName(stream.tier, stream.source)}，可选择自动或其他音质")
                    return@launch
                }
                if (stream.tier == "dolby" && !_now.value.dolby) {
                    _now.update { it.copy(stream = stream) }
                    recoverSpatial(current, "当前音频设备无法播放杜比全景声")
                    return@launch
                }
                val media = MediaItem.Builder().setMediaId(current.mediaId).setUri(stream.url.toString())
                    .setMediaMetadata(MediaMetadata.Builder().setTitle(current.track.title).setArtist(current.track.artist).build())
                    .apply { if (stream.dash) setMimeType(MimeTypes.APPLICATION_MPD) }.build()
                _now.update { it.copy(stream = stream) }
                player?.apply {
                    setMediaItem(media, current.position)
                    prepare()
                    playWhenReady = start
                }
                if (start) startupWatch = viewModelScope.launch startup@{
                    delay(18_000)
                    val media = player ?: return@startup
                    if (active?.mediaId == current.mediaId && !media.isPlaying &&
                        media.playbackState in setOf(Player.STATE_IDLE, Player.STATE_BUFFERING)) {
                        val attempt = active ?: return@startup
                        recoverNetwork(attempt, stream, attempt.autoplay, media.currentPosition)
                    }
                }
            } catch (error: ApiError) {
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
                    current.requested == "auto" && !current.compatible && error.status in setOf(0, 422, 502, 503, 504) ->
                        enqueue(current.copy(compatible = true, dash = false, fallback = "正在尝试兼容音质"), start)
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
        val available = supportsJoc(app)
        _now.update { it.copy(dolby = available) }
        val current = active ?: return
        if (!available && _now.value.stream?.tier == "dolby") {
            recoverSpatial(current, "音频输出已切换，杜比全景声不可用", tryDash = false)
        }
    }

    private fun updatePlayer() {
        val media = player ?: return
        if (media.currentMediaItem?.mediaId != active?.mediaId || _now.value.stream == null) return
        val audio = media.currentTracks.selectedAudio()
        _now.update {
            it.copy(playing = media.isPlaying, loading = media.playbackState == Player.STATE_BUFFERING,
                ready = media.playbackState == Player.STATE_READY && audio != null &&
                    (it.stream?.tier != "dolby" || audio.sampleMimeType == MimeTypes.AUDIO_E_AC3_JOC),
                position = media.currentPosition.coerceAtLeast(0),
                duration = media.duration.takeUnless { value -> value == C.TIME_UNSET }?.coerceAtLeast(0) ?: 0)
        }
    }

    private fun handlePlaybackError(current: PlayRequest, error: PlaybackException) {
        val stream = _now.value.stream ?: return
        val position = player?.currentPosition?.coerceAtLeast(0) ?: current.position
        if (error.errorCode in 2000..2999) {
            recoverNetwork(current, stream, current.autoplay, position)
        } else if (stream.tier == "dolby") {
            recoverSpatial(current, "当前设备未能播放杜比全景声")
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
            current.requested == "auto" && !current.compatible && stream.tier != "standard" ->
                current.copy(compatible = true, resolvedStream = null, dash = false, fallback = "正在尝试兼容音质")
            else -> null
        }
        if (next != null) enqueue(next.copy(position = position.coerceAtLeast(0)), start)
        else failPlayback("音源暂时无法连接，请稍后重试")
    }

    private fun recoverSpatial(current: PlayRequest, reason: String, tryDash: Boolean = true) {
        val stream = _now.value.stream ?: return
        val position = player?.currentPosition?.coerceAtLeast(0) ?: current.position
        val wasPlaying = current.autoplay
        val next = when {
            tryDash && _now.value.dolby && stream.tier == "dolby" &&
                current.track.provider == Provider.BILIBILI && !stream.dash && !current.dash ->
                current.copy(dash = true, resolvedStream = null, fallback = "正在尝试 DASH 音轨")
            current.requested != "auto" || current.skipDolby -> null
            else -> current.copy(skipDolby = true, resolvedStream = null, dash = false, refreshed = false, fallback = reason)
        }
        if (next != null) enqueue(next.copy(position = position), wasPlaying)
        else {
            player?.stop()
            player?.clearMediaItems()
            failPlayback("$reason，可选择自动或其他音质")
        }
    }

    private fun enqueue(request: PlayRequest, start: Boolean) {
        val current = active
        handler.post { if (active == current) play(request, start) }
    }

    private fun failPlayback(message: String) {
        active = null
        pendingPlayback = null
        startupWatch?.cancel()
        player?.stop()
        player?.clearMediaItems()
        _now.update { it.copy(stream = null, playing = false, loading = false, ready = false, notice = message, codec = null) }
    }

    fun openQq() {
        if (token == null || _qq.value.open) return
        _qq.update { it.copy(open = true, busy = true, status = "正在获取扫码通道") }
        qqJob = viewModelScope.launch {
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
        qqJob = viewModelScope.launch {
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
        viewModelScope.launch {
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
    }

    override fun onCleared() {
        audioManager.unregisterAudioDeviceCallback(audioDevices)
        handler.removeCallbacksAndMessages(null)
        MediaController.releaseFuture(connection)
        super.onCleared()
    }

    private fun issue(error: ApiError): String = if (error.status == 429) {
        error.retryAfter?.let { "操作过于频繁，请在 $it 秒后重试" } ?: "操作过于频繁，请稍后重试"
    } else error.message ?: "请求失败"

    private companion object {
        val QQ_CHANNELS = setOf("qqmusic", "qq", "wechat", "mobile")
        val QR_KEY = Regex("[a-f0-9]{48}")
        val QR_IMAGE = Regex("data:image/(png|jpeg|gif|webp);base64,[A-Za-z0-9+/=]+")
        val QQ_SESSION = Regex("[a-f0-9]{64}")
    }
}
