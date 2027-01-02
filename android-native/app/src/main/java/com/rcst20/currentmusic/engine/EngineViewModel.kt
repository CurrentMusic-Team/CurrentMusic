@file:androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)
package com.rcst20.currentmusic.engine

import android.app.Application
import android.content.ComponentName
import androidx.lifecycle.AndroidViewModel
import androidx.media3.session.MediaController
import androidx.media3.session.SessionToken
import org.json.JSONObject

/** UI facade only. Playback, queue, restoration and timer are driven by the service runtime. */
internal class EngineViewModel(app: Application) : AndroidViewModel(app) {
    private val runtime = (app as EngineApplication).runtime
    private val token = SessionToken(app, ComponentName(app, PlaybackService::class.java))
    private var controller = MediaController.Builder(app, token).buildAsync()
    private val mainExecutor = androidx.core.content.ContextCompat.getMainExecutor(app)
    init { runtime.requestConnection = {
        if (controller.isDone && runCatching { controller.get().isConnected }.getOrDefault(false).not()) {
            MediaController.releaseFuture(controller)
            controller = MediaController.Builder(app, token).buildAsync()
            observeConnection()
        }
    }; observeConnection() }
    private fun observeConnection() {
        val pending = controller
        pending.addListener({
            if (pending === controller) runCatching { pending.get() }.onFailure { runtime.connectionFailed() }
        }, mainExecutor)
    }
    val account = runtime.account
    val catalog = runtime.catalog
    val now = runtime.now
    fun playbackPosition() = runtime.currentPlaybackPositionMs()
    fun displayPosition(frame: Long) = runtime.displayPosition(frame)
    val audioAnalyzer = runtime.spectrumProcessor
    val chorus = runtime.chorus
    val qq = runtime.qq
    val queueState = runtime.queueState
    val desktopLyricsEnabled = runtime.desktopLyricsEnabled
    val desktopLyricsLocked = runtime.desktopLyricsLocked
    val desktopLyricsTranslation = runtime.desktopLyricsTranslation
    fun setDesktopLyricsEnabled(enabled: Boolean) = runtime.setDesktopLyricsEnabled(enabled)
    fun setDesktopLyricsLocked(locked: Boolean) = runtime.setDesktopLyricsLocked(locked)
    fun setDesktopLyricsTranslation(show: Boolean) = runtime.setDesktopLyricsTranslation(show)
    fun refreshDesktopOverlayPermission() = runtime.refreshDesktopOverlayPermission()
    fun notifyDesktopLyricsConfigChanged() = runtime.notifyDesktopLyricsConfigChanged()
    fun accountClient() = runtime.accountClient()
    fun commentsClient() = runtime.commentsClient()
    fun musicCatalog() = MusicCatalog(runtime, account.value.revision)
    fun musicAssets() = runtime.musicAssets()
    val localPlayHistory = runtime.localPlayHistory
    fun clearLocalPlayHistory() = runtime.clearLocalPlayHistory()
    suspend fun refreshStaffPermissions() = runtime.refreshStaffPermissions()
    suspend fun loginPasskey(context: android.content.Context) = runtime.loginPasskey(context)
    fun sendCode(path: String, key: String, target: String) = runtime.sendCode(path, key, target)
    fun login(path: String, body: JSONObject) = runtime.login(path, body)
    fun verify(answer: String) = runtime.verify(answer)
    fun reset(email: String, code: String, password: String, completed: () -> Unit) = runtime.reset(email, code, password, completed)
    fun clearChallenge() = runtime.clearChallenge()
    fun logout() = runtime.logout()
    fun provider(provider: Provider) = runtime.provider(provider)
    fun search(text: String, more: Boolean = false) = runtime.search(text, more)
    suspend fun home(provider: Provider) = runtime.home(provider)
    suspend fun discoverSection(provider: Provider, key: String) = runtime.discoverSection(provider, key)
    suspend fun discoverChartTabs() = runtime.discoverChartTabs()
    suspend fun discover(provider: Provider) = runtime.discover(provider)
    suspend fun suggestions(provider: Provider, query: String) = runtime.suggestions(provider, query)
    suspend fun find(provider: Provider, kind: Category, query: String, offset: Int) = runtime.find(provider, kind, query, offset)
    suspend fun community(offset: Int) = runtime.community(offset)
    suspend fun lyrics(
        track: Track,
        title: String = "",
        artist: String = "",
        priority: LyricPriorityMode = LyricPriorityMode.AUTO_VERBATIM
    ) = runtime.lyrics(track, title, artist, priority)
    suspend fun detail(entry: CatalogEntry, offset: Int) = runtime.detail(entry, offset)
    suspend fun playlists(platform: Provider, source: String, offset: Int) = runtime.playlists(platform, source, offset)
    suspend fun playlistDetail(id: String) = runtime.playlistDetail(id, 0)
    suspend fun playlistDetail(id: String, offset: Int) = runtime.playlistDetail(id, offset)
    suspend fun favorites(platform: Provider, source: String, offset: Int) = runtime.favorites(platform, source, offset)
    suspend fun createPlaylist(platform: Provider, source: String, name: String) = runtime.createPlaylist(platform, source, name)
    val favoriteRevision = runtime.favoriteRevision
    val libraryRevision = runtime.libraryRevision
    fun libraryClient() = runtime.libraryClient()
    suspend fun sharedPlaylistDetail(id: String, offset: Int) = runtime.sharedPlaylistDetail(id, offset)
    suspend fun libraryPreference(platform: Provider) = runtime.libraryPreference(platform)
    suspend fun setFavorite(track: Track, selected: Boolean, source: String = "auto") =
        runtime.setFavorite(track, selected, source)
    suspend fun addTrack(track: Track, playlist: CloudPlaylist) = runtime.addTrack(track, playlist)
    suspend fun importPlaylist(url: String, requestId: String) = runtime.importPlaylist(url, requestId)
    val searchHistory = runtime.searchHistory
    fun recordSearchHistory(keyword: String) = runtime.recordSearchHistory(keyword)
    fun removeSearchHistory(keyword: String) = runtime.removeSearchHistory(keyword)
    fun clearSearchHistory() = runtime.clearSearchHistory()
    fun syncSearchHistory() = runtime.syncSearchHistory()
    suspend fun devices() = runtime.devices()
    suspend fun revokeDevice(id: String) = runtime.revokeDevice(id)
    suspend fun connection(provider: Provider) = runtime.connection(provider)
    suspend fun ncmQrStart() = runtime.ncmQrStart()
    suspend fun ncmQrCheck(key: String) = runtime.ncmQrCheck(key)
    suspend fun ncmLive() = runtime.ncmLive()
    suspend fun ncmRefresh() = runtime.ncmRefresh()
    suspend fun ncmSync() = runtime.ncmSync()
    suspend fun kugouPodcasts() = runtime.kugouPodcasts()
    suspend fun sendBindingCode(provider: Provider, phone: String) = runtime.sendBindingCode(provider, phone)
    suspend fun bindPhone(provider: Provider, phone: String, code: String) = runtime.bindPhone(provider, phone, code)
    suspend fun unbind(provider: Provider) = runtime.unbind(provider)
    fun chooseFrom(track: Track, tracks: List<Track>) = runtime.chooseFrom(track, tracks)
    fun choose(track: Track) = runtime.choose(track)
    fun playbackQueue() = runtime.playbackQueue()
    val spatialPreference = runtime.spatialPreference
    fun spatialOutput(value: SpatialPreference) = runtime.spatialOutput(value)
    suspend fun dolbyListed(track: Track) = runtime.dolbyListed(track)
    suspend fun dolbyVersions(track: Track) = runtime.dolbyVersions(track)
    fun playDolbyVersion(original: Track, version: Track) = runtime.playDolbyVersion(original, version)
    suspend fun vividAvailable() = runtime.vividAvailable()
    fun quality(tier: String) = runtime.quality(tier)
    fun pause() = runtime.setPlaying(false)
    fun toggle() = runtime.toggle()
    fun move(direction: Int, start: Boolean = true) = runtime.move(direction, start)
    fun seek(position: Long) = runtime.seek(position)
    fun openQq() = runtime.openQq()
    fun startQq(channel: String) = runtime.startQq(channel)
    fun closeQq() = runtime.closeQq()
    fun disconnectQq() = runtime.disconnectQq()
    fun selectQueue(index: Int) = runtime.selectQueue(index)
    fun enqueueTrack(track: Track, next: Boolean = false) = runtime.enqueueTrack(track, next)
    fun removeQueue(index: Int) = runtime.removeQueue(index)
    fun reorderQueue(from: Int, to: Int) = runtime.reorderQueue(from, to)
    fun clearQueue() = runtime.clearQueue()
    fun cycleMode() = runtime.cycleMode()
    fun setHeart(enabled: Boolean) = runtime.setHeart(enabled)
    fun setMode(mode: PlayMode) = runtime.setMode(mode)
    fun chooseMode(mode: PlayMode) = runtime.chooseMode(mode)
    fun setRestoreEnabled(enabled: Boolean) = runtime.setRestoreEnabled(enabled)
    fun setSleep(minutes: Int, finishCurrent: Boolean) = runtime.setSleep(minutes, finishCurrent)
    fun cancelSleep() = runtime.cancelSleep()
    override fun onCleared() { MediaController.releaseFuture(controller); super.onCleared() }
}
