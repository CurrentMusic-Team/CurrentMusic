package com.rcst20.currentmusic.engine

import android.content.Context
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import org.json.JSONArray
import org.json.JSONObject

internal data class PlayHistoryEntry(
    val track: Track,
    val playedAt: Long,
    val playedMs: Long
)

/**
 * Account-isolated local playback history ring buffer (max 200) and offline finish-sync queue (max 40).
 * Matches backend POST /plays/{ncmId} contract (playId + totalMs + finished) for NetEase tracks.
 */
internal class MusicHistoryStore(
    context: Context,
    private val api: EngineApi
) {
    private val appContext = context.applicationContext
    private val syncMutex = Mutex()
    private var activeOwnerId: Long = -1L
    private var entries: MutableList<PlayHistoryEntry> = mutableListOf()
    private var pendingFinishes: MutableList<PendingPlayFinish> = mutableListOf()

    private val _history = MutableStateFlow<List<PlayHistoryEntry>>(emptyList())
    val history = _history.asStateFlow()

    init {
        activateOwner(0L)
    }

    internal data class PendingPlayFinish(
        val ncmId: String,
        val playId: Long,
        val totalMs: Int,
        val finished: Boolean
    ) {
        fun toJson(): JSONObject = JSONObject()
            .put("ncmId", ncmId)
            .put("playId", playId)
            .put("totalMs", totalMs)
            .put("finished", finished)

        companion object {
            fun fromJson(obj: JSONObject): PendingPlayFinish? {
                val ncmId = obj.optString("ncmId")
                val playId = obj.optLong("playId", 0L)
                val totalMs = obj.optInt("totalMs", -1)
                if (!Provider.NETEASE.idPattern.matches(ncmId) || playId <= 0L || totalMs < 0) return null
                return PendingPlayFinish(ncmId, playId, totalMs, obj.optBoolean("finished", false))
            }
        }
    }

    private fun prefsFor(ownerId: Long) =
        appContext.getSharedPreferences("openct_play_history_${ownerId.coerceAtLeast(0L)}", Context.MODE_PRIVATE)

    @Synchronized
    fun activateOwner(ownerId: Long) {
        val safeOwner = ownerId.coerceAtLeast(0L)
        if (safeOwner == activeOwnerId) return
        activeOwnerId = safeOwner
        val prefs = prefsFor(safeOwner)
        val rawEntries = runCatching { JSONArray(prefs.getString("entries", "[]").orEmpty()) }.getOrDefault(JSONArray())
        entries = rawEntries.objects().mapNotNull(::parseEntry).take(MAX_ENTRIES).toMutableList()
        val rawPending = if (safeOwner > 0L) {
            runCatching { JSONArray(prefs.getString("pending", "[]").orEmpty()) }.getOrDefault(JSONArray())
        } else JSONArray()
        pendingFinishes = rawPending.objects().mapNotNull(PendingPlayFinish::fromJson).takeLast(MAX_PENDING).toMutableList()
        _history.value = entries.toList()
    }

    @Synchronized
    fun listLocal(): List<PlayHistoryEntry> = entries.toList()

    @Synchronized
    fun recordLocal(track: Track, playedMs: Long = 0L, playedAt: Long = System.currentTimeMillis()) {
        if (track.id.isBlank() || track.title.isBlank()) return
        val existingIdx = entries.indexOfFirst { it.track.key == track.key }
        val mergedMs = if (existingIdx >= 0 && System.currentTimeMillis() - entries[existingIdx].playedAt < 30 * 60_000L) {
            maxOf(entries[existingIdx].playedMs, playedMs.coerceAtLeast(0L))
        } else {
            playedMs.coerceAtLeast(0L)
        }
        if (existingIdx >= 0) entries.removeAt(existingIdx)
        entries.add(0, PlayHistoryEntry(track, playedAt, mergedMs))
        if (entries.size > MAX_ENTRIES) entries = entries.take(MAX_ENTRIES).toMutableList()
        _history.value = entries.toList()
        persist()
    }

    @Synchronized
    fun clearLocal() {
        entries.clear()
        _history.value = emptyList()
        persist()
    }

    @Synchronized
    fun enqueuePendingFinish(ncmId: String, playId: Long, totalMs: Int, finished: Boolean) {
        if (activeOwnerId <= 0L || playId <= 0L || !Provider.NETEASE.idPattern.matches(ncmId)) return
        pendingFinishes.removeAll { it.playId == playId && it.ncmId == ncmId }
        pendingFinishes.add(PendingPlayFinish(ncmId, playId, totalMs.coerceAtLeast(0), finished))
        if (pendingFinishes.size > MAX_PENDING) {
            pendingFinishes = pendingFinishes.takeLast(MAX_PENDING).toMutableList()
        }
        persist()
    }

    suspend fun startRemotePlay(track: Track, durationMs: Long, ownerId: Long, token: String): Long? {
        if (ownerId <= 0L || track.provider != Provider.NETEASE || !Provider.NETEASE.idPattern.matches(track.id)) return null
        return try {
            val body = json(
                "name" to track.title,
                "artists" to track.artist,
                "album" to track.album,
                "pic" to track.artwork,
                "duration" to durationMs.coerceAtLeast(0L),
                "platform" to "app"
            )
            val res = api.request("/plays/${track.id}", body = body, token = token, method = "POST")
            res.optLong("playId", 0L).takeIf { it > 0L }
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            null
        }
    }

    suspend fun reportRemoteProgress(
        ncmId: String,
        playId: Long,
        totalMs: Int,
        finished: Boolean,
        ownerId: Long,
        token: String
    ): Boolean {
        if (ownerId <= 0L || playId <= 0L || !Provider.NETEASE.idPattern.matches(ncmId)) return false
        return try {
            val body = json(
                "playId" to playId,
                "totalMs" to totalMs.coerceAtLeast(0),
                "finished" to finished,
                "platform" to "app"
            )
            api.request("/plays/$ncmId", body = body, token = token, method = "POST")
            true
        } catch (e: CancellationException) {
            throw e
        } catch (e: ApiError) {
            if (e.status in listOf(400, 404)) true
            else {
                enqueuePendingFinish(ncmId, playId, totalMs, finished)
                false
            }
        } catch (_: Exception) {
            enqueuePendingFinish(ncmId, playId, totalMs, finished)
            false
        }
    }

    suspend fun drainPendingFinishes(ownerId: Long, token: String) {
        if (ownerId <= 0L) return
        syncMutex.withLock {
            val snapshot = synchronized(this) {
                if (activeOwnerId != ownerId || pendingFinishes.isEmpty()) return
                pendingFinishes.toList()
            }
            val remaining = mutableListOf<PendingPlayFinish>()
            var stop = false
            for (op in snapshot) {
                if (stop) {
                    remaining.add(op)
                    continue
                }
                try {
                    api.request(
                        "/plays/${op.ncmId}",
                        body = json(
                            "playId" to op.playId,
                            "totalMs" to op.totalMs,
                            "finished" to op.finished,
                            "platform" to "app"
                        ),
                        token = token,
                        method = "POST"
                    )
                } catch (e: CancellationException) {
                    throw e
                } catch (e: ApiError) {
                    if (e.status !in listOf(400, 404)) {
                        remaining.add(op)
                        if (e.status == 401) stop = true
                    }
                } catch (_: Exception) {
                    remaining.add(op)
                    stop = true
                }
            }
            synchronized(this) {
                if (activeOwnerId == ownerId) {
                    val existingKeys = snapshot.map { it.ncmId to it.playId }.toSet()
                    val addedDuringSync = pendingFinishes.filter { (it.ncmId to it.playId) !in existingKeys }
                    pendingFinishes = (remaining + addedDuringSync).takeLast(MAX_PENDING).toMutableList()
                    persist()
                }
            }
        }
    }

    @Synchronized
    private fun persist() {
        val owner = activeOwnerId
        if (owner < 0L) return
        val entriesJson = JSONArray().apply {
            entries.forEach { entry ->
                put(
                    JSONObject()
                        .put("provider", entry.track.provider.name)
                        .put("id", entry.track.id)
                        .put("title", entry.track.title)
                        .put("artist", entry.track.artist)
                        .put("artwork", entry.track.artwork)
                        .put("durationMs", entry.track.durationMs)
                        .put("album", entry.track.album)
                        .put("playedAt", entry.playedAt)
                        .put("playedMs", entry.playedMs)
                )
            }
        }
        val editor = prefsFor(owner).edit().putString("entries", entriesJson.toString())
        if (owner > 0L) {
            val pendingJson = JSONArray().apply { pendingFinishes.forEach { put(it.toJson()) } }
            editor.putString("pending", pendingJson.toString())
        }
        editor.apply()
    }

    private fun parseEntry(obj: JSONObject): PlayHistoryEntry? {
        val providerName = obj.optString("provider")
        val provider = Provider.entries.firstOrNull { it.name == providerName } ?: return null
        val id = obj.optString("id")
        val title = obj.optString("title")
        if (id.isBlank() || title.isBlank()) return null
        val track = Track(
            provider = provider,
            id = id,
            title = title,
            artist = obj.optString("artist"),
            artwork = obj.optString("artwork"),
            durationMs = obj.optLong("durationMs", 0L).coerceAtLeast(0L),
            album = obj.optString("album")
        )
        return PlayHistoryEntry(
            track = track,
            playedAt = obj.optLong("playedAt", 0L),
            playedMs = obj.optLong("playedMs", 0L).coerceAtLeast(0L)
        )
    }

    companion object {
        private const val MAX_ENTRIES = 200
        private const val MAX_PENDING = 40
    }
}
