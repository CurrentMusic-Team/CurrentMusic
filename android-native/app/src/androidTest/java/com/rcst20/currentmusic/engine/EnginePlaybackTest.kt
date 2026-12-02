@file:androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)

package com.rcst20.currentmusic.engine

import android.content.ComponentName
import android.net.Uri
import androidx.lifecycle.Lifecycle
import androidx.media3.common.MediaItem
import androidx.media3.common.MimeTypes
import androidx.media3.common.Player
import androidx.media3.session.MediaController
import androidx.media3.session.SessionToken
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import kotlin.math.PI
import kotlin.math.sin
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class EnginePlaybackTest {
    @Test
    fun nativeSessionPlaysSeeksAndPausesSyntheticAudio() {
        ActivityScenario.launch(MainActivity::class.java).use { playSyntheticAudio(it) }
    }

    private fun playSyntheticAudio(activity: ActivityScenario<MainActivity>) {
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        val context = instrumentation.targetContext
        val file = File.createTempFile("engine-ci-tone", ".wav", context.cacheDir)
        file.writeBytes(testWave())
        val future = MediaController.Builder(context, SessionToken(context, ComponentName(context, PlaybackService::class.java)))
            .buildAsync()
        try {
            val player = future.get(12, TimeUnit.SECONDS)
            val playing = CountDownLatch(1)
            val sought = CountDownLatch(1)
            val paused = CountDownLatch(1)
            instrumentation.runOnMainSync {
                player.addListener(object : Player.Listener {
                    override fun onIsPlayingChanged(isPlaying: Boolean) {
                        if (isPlaying) playing.countDown()
                        else if (playing.count == 0L) paused.countDown()
                    }

                    override fun onPositionDiscontinuity(
                        oldPosition: Player.PositionInfo, newPosition: Player.PositionInfo, reason: Int
                    ) {
                        if (reason == Player.DISCONTINUITY_REASON_SEEK && newPosition.positionMs >= 1200) sought.countDown()
                    }
                })
                player.setMediaItem(MediaItem.fromUri(Uri.fromFile(file)))
                player.prepare()
                player.play()
            }
            assertTrue("MediaSessionService should start playback", playing.await(15, TimeUnit.SECONDS))
            activity.moveToState(Lifecycle.State.CREATED)
            instrumentation.runOnMainSync {
                assertTrue("Playback should remain active when its activity stops", player.isPlaying)
                assertEquals(MimeTypes.AUDIO_RAW, player.currentTracks.selectedAudio()?.sampleMimeType)
                player.seekTo(1500)
            }
            assertTrue("The media session should accept a seek", sought.await(5, TimeUnit.SECONDS))
            instrumentation.runOnMainSync { player.pause() }
            assertTrue("The media session should pause", paused.await(5, TimeUnit.SECONDS))
            instrumentation.runOnMainSync { player.clearMediaItems() }
        } finally {
            instrumentation.runOnMainSync { MediaController.releaseFuture(future) }
            file.delete()
        }
    }
}

internal fun testWave(): ByteArray {
    val sampleRate = 16_000
    val sampleCount = sampleRate * 8
    val size = sampleCount * 2
    return ByteBuffer.allocate(44 + size).order(ByteOrder.LITTLE_ENDIAN).apply {
        put("RIFF".toByteArray())
        putInt(36 + size)
        put("WAVE".toByteArray())
        put("fmt ".toByteArray())
        putInt(16)
        putShort(1)
        putShort(1)
        putInt(sampleRate)
        putInt(sampleRate * 2)
        putShort(2)
        putShort(16)
        put("data".toByteArray())
        putInt(size)
        repeat(sampleCount) { index -> putShort((sin(2 * PI * 440 * index / sampleRate) * 12).toInt().toShort()) }
    }.array()
}
