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
import androidx.media3.common.PlaybackParameters
import androidx.media3.common.Tracks
import androidx.media3.datasource.DefaultDataSource
import androidx.media3.datasource.DefaultHttpDataSource
import androidx.media3.exoplayer.DefaultRenderersFactory
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.audio.AudioCapabilities
import androidx.media3.exoplayer.audio.AudioSink
import androidx.media3.exoplayer.audio.DefaultAudioSink
import androidx.media3.exoplayer.audio.ForwardingAudioSink
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import androidx.media3.session.MediaSession
import androidx.media3.session.MediaSessionService
import java.nio.ByteBuffer

internal data class DolbyCapabilities(val joc: Boolean = false, val ac4: Boolean = false) {
    // OpenJOC can render E-AC-3 JOC only. Bilibili's Dolby stream is JOC.
    fun canRequest(provider: Provider): Boolean =
        joc || NativeSpatial.AVAILABLE || (ac4 && provider != Provider.BILIBILI)
}

internal fun dolbyCapabilities(context: Context): DolbyCapabilities {
    val decoders = runCatching {
        MediaCodecList(MediaCodecList.REGULAR_CODECS).codecInfos
            .filterNot { it.isEncoder }.flatMap { it.supportedTypes.asList() }
    }.getOrDefault(emptyList())
    val route = runCatching {
        AudioCapabilities.getCapabilities(context, AudioAttributes.DEFAULT, null)
    }.getOrNull()
    fun supports(mime: String, encoding: Int, channels: Int): Boolean {
        if (decoders.any { it.equals(mime, ignoreCase = true) }) return true
        return runCatching {
            val format = Format.Builder().setSampleMimeType(mime)
                .setChannelCount(channels).setSampleRate(48_000).build()
            route?.getEncodingAndChannelConfigForPassthrough(format, AudioAttributes.DEFAULT)?.first == encoding
        }.getOrDefault(false)
    }
    return DolbyCapabilities(
        joc = supports(MimeTypes.AUDIO_E_AC3_JOC, C.ENCODING_E_AC3_JOC, 6),
        ac4 = supports(MimeTypes.AUDIO_AC4, C.ENCODING_AC4, 2)
    )
}

// Only used for a stream for which the provider actually returned the Dolby tier.
// A generic AC-4 track alone does not establish Atmos playback.
internal fun Format.matchesDolbyTier(): Boolean =
    sampleMimeType == MimeTypes.AUDIO_E_AC3_JOC || sampleMimeType == MimeTypes.AUDIO_AC4

internal fun Tracks.hasAc4(): Boolean = groups.any { group ->
    group.type == C.TRACK_TYPE_AUDIO && (0 until group.length).any {
        group.getTrackFormat(it).sampleMimeType == MimeTypes.AUDIO_AC4
    }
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

private class ClockTapAudioSink(
    delegate: AudioSink,
    private val analyzer: SpectrumAudioProcessor
) : ForwardingAudioSink(delegate) {
    override fun handleBuffer(
        buffer: ByteBuffer,
        presentationTimeUs: Long,
        encodedAccessUnitCount: Int
    ): Boolean {
        analyzer.onIncomingPresentationTimeUs(presentationTimeUs)
        return super.handleBuffer(buffer, presentationTimeUs, encodedAccessUnitCount)
    }

    override fun getCurrentPositionUs(sourceEnded: Boolean): Long {
        val posUs = super.getCurrentPositionUs(sourceEnded)
        if (posUs != AudioSink.CURRENT_POSITION_NOT_SET && posUs >= 0L) {
            analyzer.onPlaybackPositionUs(posUs)
        }
        return posUs
    }

    override fun play() {
        analyzer.onPlayStateChanged(true)
        super.play()
    }

    override fun pause() {
        analyzer.onPlayStateChanged(false)
        super.pause()
    }

    override fun flush() {
        analyzer.onSinkFlush()
        super.flush()
    }

    override fun reset() {
        analyzer.onSinkReset()
        super.reset()
    }

    override fun setPlaybackParameters(playbackParameters: PlaybackParameters) {
        analyzer.onPlaybackSpeedChanged(playbackParameters.speed)
        super.setPlaybackParameters(playbackParameters)
    }
}

class PlaybackService : MediaSessionService() {
    private var session: MediaSession? = null

    override fun onCreate() {
        super.onCreate()
        val runtime = (application as EngineApplication).runtime
        val renderersFactory = object : DefaultRenderersFactory(this) {
            override fun buildAudioRenderers(
                context: Context,
                extensionRendererMode: Int,
                mediaCodecSelector: androidx.media3.exoplayer.mediacodec.MediaCodecSelector,
                enableDecoderFallback: Boolean,
                audioSink: AudioSink,
                eventHandler: android.os.Handler,
                eventListener: androidx.media3.exoplayer.audio.AudioRendererEventListener,
                out: java.util.ArrayList<androidx.media3.exoplayer.Renderer>
            ) {
                // Claim AV3A and software JOC before a platform E-AC3 compatibility decoder can downmix them.
                if (NativeSpatial.AVAILABLE) out.add(SpatialAudioRenderer(context, eventHandler, eventListener, audioSink))
                super.buildAudioRenderers(context, extensionRendererMode, mediaCodecSelector, enableDecoderFallback,
                    audioSink, eventHandler, eventListener, out)
            }
            override fun buildAudioSink(
                context: Context,
                enableFloatOutput: Boolean,
                enableAudioTrackPlaybackParams: Boolean
            ): AudioSink = ClockTapAudioSink(
                delegate = DefaultAudioSink.Builder(context)
                    .setEnableFloatOutput(enableFloatOutput)
                    .setEnableAudioTrackPlaybackParams(enableAudioTrackPlaybackParams)
                    .setAudioProcessors(arrayOf(runtime.spectrumProcessor))
                    .build(),
                analyzer = runtime.spectrumProcessor
            )
        }
        renderersFactory.setEnableDecoderFallback(true)
        val http = DefaultHttpDataSource.Factory()
            .setUserAgent("CurrentMusicEngineAndroid/1")
            .setConnectTimeoutMs(12_000)
            .setReadTimeoutMs(15_000)
            .setAllowCrossProtocolRedirects(false)
        val extractors = androidx.media3.extractor.ExtractorsFactory {
            arrayOf(Av3aExtractor(), *androidx.media3.extractor.DefaultExtractorsFactory().createExtractors())
        }
        val sources = DefaultMediaSourceFactory(DefaultDataSource.Factory(this, http), extractors)
        val player = ExoPlayer.Builder(this, renderersFactory)
            .setMediaSourceFactory(sources)
            .setAudioAttributes(AudioAttributes.DEFAULT, true)
            .setHandleAudioBecomingNoisy(true)
            .setWakeMode(C.WAKE_MODE_LOCAL)
            .build()
        player.addAnalyticsListener(object : androidx.media3.exoplayer.analytics.AnalyticsListener {
            override fun onAudioDecoderInitialized(
                eventTime: androidx.media3.exoplayer.analytics.AnalyticsListener.EventTime,
                decoderName: String, initializedTimestampMs: Long, initializationDurationMs: Long
            ) {
                val timeline = eventTime.timeline
                if (eventTime.windowIndex !in 0 until timeline.windowCount) return
                val item = timeline.getWindow(eventTime.windowIndex, androidx.media3.common.Timeline.Window()).mediaItem
                runtime.audioDecoder(item.mediaId, decoderName)
            }
        })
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
