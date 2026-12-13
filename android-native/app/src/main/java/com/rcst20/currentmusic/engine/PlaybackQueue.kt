@file:androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)
package com.rcst20.currentmusic.engine

import android.content.Context
import android.net.Uri
import androidx.media3.common.MediaMetadata
import androidx.media3.common.Player
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import org.json.JSONArray
import org.json.JSONObject

internal val Track.key: String get() = "${provider.wire}:$id"
internal fun Track.metadata(): MediaMetadata = MediaMetadata.Builder().setTitle(title).setArtist(artist)
    .apply {
        artwork.toHttpUrlOrNull()?.takeIf { it.isHttps && it.username.isBlank() && it.password.isBlank() }
            ?.let { setArtworkUri(Uri.parse(it.toString())) }
    }.build()

internal enum class PlayMode(val label: String, val icon: Int, val repeat: Int) {
    LIST("列表循环", R.drawable.ic_repeat, Player.REPEAT_MODE_ALL),
    ONE("单曲循环", R.drawable.ic_repeat_one, Player.REPEAT_MODE_ONE),
    ORDER("顺序播放", R.drawable.ic_arrow_right, Player.REPEAT_MODE_OFF),
    SHUFFLE("随机播放", R.drawable.ic_shuffle, Player.REPEAT_MODE_ALL)
}

internal data class QueueState(
    val tracks: List<Track> = emptyList(), val index: Int = -1, val mode: PlayMode = PlayMode.LIST,
    val restoreEnabled: Boolean = true, val defaultQuality: String = "auto",
    val shufflePrevious: Boolean = false, val sleepRemainingMs: Long = 0,
    val sleepFinishCurrent: Boolean = false, val sleepWaiting: Boolean = false,
    val notice: String? = null, val heart: Boolean = false, val heartBusy: Boolean = false,
    val noticeError: Boolean = false, val beforeCount: Int = 0, val afterCount: Int = 0
) {
    val canPrevious get() = tracks.isNotEmpty() && if (mode == PlayMode.SHUFFLE) shufflePrevious
        else index > 0 || beforeCount > 0 || mode != PlayMode.ORDER
    val canNext get() = tracks.isNotEmpty() && (index < tracks.lastIndex || afterCount > 0 || mode != PlayMode.ORDER)
    val sleepLabel get() = when {
        sleepWaiting -> "本曲结束后停止"
        sleepRemainingMs > 0 -> {
            val total = (sleepRemainingMs + 999) / 1000
            val hours = total / 3600
            val minutes = (total % 3600) / 60
            val seconds = total % 60
            if (hours > 0) "$hours:${minutes.toString().padStart(2, '0')}:${seconds.toString().padStart(2, '0')}"
            else "$minutes:${seconds.toString().padStart(2, '0')}"
        }
        else -> "定时关闭"
    }
}

/** Prefer the player-reported duration, then the catalog duration while a stream is still resolving. */
internal fun NowPlaying.knownDuration(): Long =
    duration.takeIf { it > 0 } ?: track?.durationMs?.coerceAtLeast(0) ?: 0

internal data class SavedPlayback(val tracks: List<Track>, val index: Int, val position: Long, val quality: String)

/** Private, account-scoped metadata only. No bearer token, signed media URL or QQ session is stored. */
internal class QueueStore(context: Context) {
    private val prefs = context.getSharedPreferences("engine_playback_v1", Context.MODE_PRIVATE)
    fun preferences(owner: Long) = QueueState(
        mode = PlayMode.entries.firstOrNull { it.name == prefs.getString("mode.$owner", null) } ?: PlayMode.LIST,
        restoreEnabled = prefs.getBoolean("restore.$owner", true),
        heart = prefs.getBoolean("heart.$owner", false),
        defaultQuality = prefs.getString("quality.$owner", "auto").orEmpty().takeIf {
            it == "auto" || Provider.entries.any { p -> it in p.tiers }
        } ?: "auto")
    fun read(owner: Long): SavedPlayback? = runCatching {
        if (owner <= 0 || !prefs.getBoolean("restore.$owner", true)) return null
        val raw = prefs.getString("queue.$owner", null) ?: return null
        if (raw.length > MAX_BYTES) return null
        val data = JSONObject(raw)
        if (data.optInt("schema") != 1 || data.optLong("owner") != owner) return null
        val array = data.getJSONArray("tracks")
        if (array.length() !in 1..MAX_TRACKS) return null
        val tracks = array.objects().map { row ->
            val provider = Provider.fromWire(row.getString("provider")) ?: error("provider")
            val id = row.getString("id")
            require(provider.idPattern.matches(id))
            Track(provider, id, row.getString("title").take(300), row.optString("artist").take(300), row.optString("artwork").take(2048),
                row.optLong("durationMs").coerceAtLeast(0), row.optString("album").take(300))
        }
        require(tracks.size == array.length() && tracks.distinctBy { it.key }.size == tracks.size)
        val index = data.getInt("index")
        require(index in tracks.indices)
        val quality = data.optString("quality", "auto").takeIf {
            it == "auto" || (it in tracks[index].provider.tiers)
        } ?: "auto"
        SavedPlayback(tracks, index, data.optLong("position").coerceAtLeast(0), quality)
    }.getOrNull()
    fun write(owner: Long, state: QueueState, now: NowPlaying) {
        if (owner <= 0) return
        val edit = prefs.edit().putString("mode.$owner", state.mode.name)
            .putBoolean("restore.$owner", state.restoreEnabled).putString("quality.$owner", state.defaultQuality).putBoolean("heart.$owner", state.heart)
        if (!state.restoreEnabled || state.tracks.isEmpty() || state.index !in state.tracks.indices) edit.remove("queue.$owner")
        else {
            val array = JSONArray()
            state.tracks.forEach { t -> array.put(json("provider" to t.provider.wire, "id" to t.id,
                "title" to t.title.take(300), "artist" to t.artist.take(300), "artwork" to t.artwork.take(2048),
                "durationMs" to t.durationMs, "album" to t.album.take(300))) }
            val raw = json("schema" to 1, "owner" to owner, "tracks" to array, "index" to state.index,
                "position" to (if (now.duration > 0 && now.position >= now.duration && !now.playing) 0L else now.position), "quality" to now.requested).toString()
            if (raw.length <= MAX_BYTES) edit.putString("queue.$owner", raw) else edit.remove("queue.$owner")
        }
        edit.apply()
    }
    fun clear(owner: Long) { if (owner > 0) prefs.edit().remove("queue.$owner").apply() }
    companion object { const val MAX_TRACKS = 500; private const val MAX_BYTES = 1024 * 1024 }
}
