@file:androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)
package com.rcst20.currentmusic.engine

import androidx.media3.common.C
import androidx.media3.common.ForwardingSimpleBasePlayer
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.media3.common.Tracks
import androidx.media3.common.SimpleBasePlayer.State
import androidx.media3.common.SimpleBasePlayer.MediaItemData
import com.google.common.util.concurrent.Futures
import com.google.common.util.concurrent.ListenableFuture

/** Public media session timeline, backed by the same queue used by the app and service runtime.
 * Only the selected track is resolved. Expiring URLs and DASH recovery remain private to ExoPlayer.
 */
internal class QueueSessionPlayer(private val backend: Player, private val runtime: EngineRuntime) : ForwardingSimpleBasePlayer(backend) {
    fun refresh() = invalidateState()

    override fun getState(): State {
        val state = runtime.queueState.value
        val now = runtime.now.value
        val commands = backend.availableCommands.buildUpon()
            .remove(Player.COMMAND_SET_MEDIA_ITEM).remove(Player.COMMAND_CHANGE_MEDIA_ITEMS)
            .add(Player.COMMAND_GET_TIMELINE).add(Player.COMMAND_GET_CURRENT_MEDIA_ITEM)
            .add(Player.COMMAND_SET_REPEAT_MODE).add(Player.COMMAND_SET_SHUFFLE_MODE)
        listOf(Player.COMMAND_SEEK_TO_NEXT, Player.COMMAND_SEEK_TO_NEXT_MEDIA_ITEM).forEach {
            if (state.canNext) commands.add(it) else commands.remove(it)
        }
        listOf(Player.COMMAND_SEEK_TO_PREVIOUS, Player.COMMAND_SEEK_TO_PREVIOUS_MEDIA_ITEM).forEach {
            if (state.canPrevious || (now.track != null && now.position > 4_000)) commands.add(it) else commands.remove(it)
        }
        if (state.tracks.isNotEmpty()) commands.add(Player.COMMAND_SEEK_TO_MEDIA_ITEM)
        else commands.remove(Player.COMMAND_SEEK_TO_MEDIA_ITEM)
        val items = state.tracks.mapIndexed { index, track ->
            val selected = index == state.index
            MediaItemData.Builder(track.key)
                .setMediaItem(MediaItem.Builder().setMediaId(track.key).setMediaMetadata(track.metadata()).build())
                .setTracks(if (selected) backend.currentTracks else Tracks.EMPTY)
                .setIsSeekable(true)
                .setDurationUs(if (selected && now.knownDuration() > 0) now.knownDuration() * 1000 else C.TIME_UNSET)
                .build()
        }
        return super.getState().buildUpon().setAvailableCommands(commands.build()).setPlaylist(items)
            .setCurrentMediaItemIndex(if (items.isEmpty()) C.INDEX_UNSET else state.index.coerceIn(items.indices))
            .setRepeatMode(state.mode.repeat).setShuffleModeEnabled(state.mode == PlayMode.SHUFFLE)
            .apply {
                if (now.stream == null) {
                    setContentPositionMs(now.position)
                    setPlayWhenReady(now.wantsPlay, Player.PLAY_WHEN_READY_CHANGE_REASON_USER_REQUEST)
                    if (now.loading) {
                        setPlaybackState(Player.STATE_BUFFERING)
                        setIsLoading(true)
                    }
                }
            }
            .build()
    }

    override fun handleSetPlayWhenReady(playWhenReady: Boolean): ListenableFuture<*> {
        runtime.setPlaying(playWhenReady)
        return Futures.immediateVoidFuture()
    }
    override fun handlePrepare(): ListenableFuture<*> {
        val state = runtime.queueState.value
        if (state.index in state.tracks.indices && runtime.now.value.stream == null)
            runtime.selectQueue(state.index, runtime.now.value.position, start = false)
        return Futures.immediateVoidFuture()
    }
    override fun handleStop(): ListenableFuture<*> {
        runtime.stopPlayback()
        return Futures.immediateVoidFuture()
    }
    override fun handleSetRepeatMode(repeatMode: Int): ListenableFuture<*> {
        when {
            repeatMode == Player.REPEAT_MODE_ONE -> runtime.chooseMode(PlayMode.ONE)
            runtime.queueState.value.mode == PlayMode.SHUFFLE -> Unit
            repeatMode == Player.REPEAT_MODE_ALL -> runtime.chooseMode(PlayMode.LIST)
            else -> runtime.chooseMode(PlayMode.ORDER)
        }
        return Futures.immediateVoidFuture()
    }
    override fun handleSetShuffleModeEnabled(shuffleModeEnabled: Boolean): ListenableFuture<*> {
        if (shuffleModeEnabled) runtime.chooseMode(PlayMode.SHUFFLE) else runtime.disableShuffle()
        return Futures.immediateVoidFuture()
    }
    override fun handleSeek(mediaItemIndex: Int, positionMs: Long, seekCommand: Int): ListenableFuture<*> {
        val start = runtime.now.value.playing || runtime.now.value.loading
        when (seekCommand) {
            Player.COMMAND_SEEK_TO_NEXT, Player.COMMAND_SEEK_TO_NEXT_MEDIA_ITEM -> runtime.move(1, start)
            Player.COMMAND_SEEK_TO_PREVIOUS, Player.COMMAND_SEEK_TO_PREVIOUS_MEDIA_ITEM -> runtime.move(-1, start)
            Player.COMMAND_SEEK_BACK -> runtime.seek((runtime.now.value.position - backend.seekBackIncrement).coerceAtLeast(0))
            Player.COMMAND_SEEK_FORWARD -> runtime.seek(runtime.now.value.position + backend.seekForwardIncrement)
            else -> {
                val target = mediaItemIndex.takeIf { it != C.INDEX_UNSET } ?: runtime.queueState.value.index
                if (target != runtime.queueState.value.index) runtime.selectQueue(target, positionMs.takeIf { it != C.TIME_UNSET } ?: 0,
                    start)
                else runtime.seek(positionMs.takeIf { it != C.TIME_UNSET } ?: 0)
            }
        }
        return Futures.immediateVoidFuture()
    }
}
