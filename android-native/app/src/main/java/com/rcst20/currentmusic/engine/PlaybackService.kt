@file:androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)

package com.rcst20.currentmusic.engine

import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.media.MediaCodecList
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.Format
import androidx.media3.common.MimeTypes
import androidx.media3.common.Tracks
import androidx.media3.datasource.DefaultDataSource
import androidx.media3.datasource.DefaultHttpDataSource
import androidx.media3.exoplayer.DefaultRenderersFactory
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.audio.AudioCapabilities
import androidx.media3.exoplayer.audio.AudioSink
import androidx.media3.exoplayer.audio.DefaultAudioSink
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import androidx.media3.session.MediaSession
import androidx.media3.session.MediaSessionService

internal fun supportsJoc(context: Context): Boolean {
    val decoder = runCatching {
        MediaCodecList(MediaCodecList.REGULAR_CODECS).codecInfos.any { codec ->
            !codec.isEncoder && codec.supportedTypes.any { it.equals(MimeTypes.AUDIO_E_AC3_JOC, ignoreCase = true) }
        }
    }.getOrDefault(false)
    if (decoder) return true
    return runCatching {
        val candidate = Format.Builder().setSampleMimeType(MimeTypes.AUDIO_E_AC3_JOC)
            .setChannelCount(6).setSampleRate(48_000).build()
        val route = AudioCapabilities.getCapabilities(context, AudioAttributes.DEFAULT, null)
            .getEncodingAndChannelConfigForPassthrough(candidate, AudioAttributes.DEFAULT)
        route?.first == C.ENCODING_E_AC3_JOC
    }.getOrDefault(false)
}

internal fun Tracks.selectedAudio(): Format? {
    for (group in groups) {
        if (group.type != C.TRACK_TYPE_AUDIO) continue
        for (index in 0 until group.length) {
            if (group.isTrackSelected(index)) return group.getTrackFormat(index)
        }
    }
    return null
}

class PlaybackService : MediaSessionService() {
    private var session: MediaSession? = null

    override fun onCreate() {
        super.onCreate()
        val runtime = (application as EngineApplication).runtime
        val renderersFactory = object : DefaultRenderersFactory(this) {
            override fun buildAudioSink(
                context: Context,
                enableFloatOutput: Boolean,
                enableAudioTrackPlaybackParams: Boolean
            ): AudioSink = DefaultAudioSink.Builder(context)
                .setEnableFloatOutput(enableFloatOutput)
                .setEnableAudioTrackPlaybackParams(enableAudioTrackPlaybackParams)
                .setAudioProcessors(arrayOf(runtime.spectrumProcessor))
                .build()
        }
        val http = DefaultHttpDataSource.Factory()
            .setUserAgent("CurrentMusicEngineAndroid/1")
            .setConnectTimeoutMs(12_000)
            .setReadTimeoutMs(15_000)
            .setAllowCrossProtocolRedirects(false)
        val sources = DefaultMediaSourceFactory(DefaultDataSource.Factory(this, http))
        val player = ExoPlayer.Builder(this, renderersFactory)
            .setMediaSourceFactory(sources)
            .setAudioAttributes(AudioAttributes.DEFAULT, true)
            .setHandleAudioBecomingNoisy(true)
            .setWakeMode(C.WAKE_MODE_LOCAL)
            .build()
        val intent = PendingIntent.getActivity(this, 0, Intent(this, MainActivity::class.java),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
        val controls = QueueSessionPlayer(player, runtime)
        runtime.attachPlayer(player, controls::refresh)
        session = MediaSession.Builder(this, controls).setId("opencm.music").setSessionActivity(intent).build()
    }

    override fun onGetSession(controllerInfo: MediaSession.ControllerInfo): MediaSession? = session

    override fun onDestroy() {
        (application as EngineApplication).runtime.detachPlayer()
        session?.let {
            it.player.release()
            it.release()
        }
        session = null
        super.onDestroy()
    }
}
