package com.rcst20.currentmusic.engine

import android.content.Context
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import org.json.JSONArray
import org.json.JSONObject

/**
 * Account-isolated music search history with incremental cloud sync matching Web search-history.js.
 * Guest history stays strictly local and never crosses into authenticated accounts.
 */
internal class MusicSearchHistoryStore(
    context: Context,
    private val api: EngineApi
) {
    private val prefs = context.applicationContext.getSharedPreferences("music_search_history_v1", Context.MODE_PRIVATE)
    private val syncMutex = Mutex()

    private var activeOwnerId: Long = 0L
    private var history: List<String> = emptyList()
    private var pending: MutableList<PendingOp> = mutableListOf()

    private val _items = MutableStateFlow<List<String>>(emptyList())
    val items = _items.asStateFlow()

    init {
        loadFor(0L)
    }

    private data class PendingOp(val kind: String, val keyword: String = "") {
        fun toJson(): JSONObject = JSONObject().put("kind", kind).apply {
            if (keyword.isNotBlank()) put("keyword", keyword)
        }
        companion object {
            fun fromJson(obj: JSONObject): PendingOp? {
                val kind = obj.optString("kind")
                val keyword = cleanKeyword(obj.optString("keyword"))
                return when (kind) {
                    "clear" -> PendingOp("clear")
                    "add", "remove" -> keyword?.let { PendingOp(kind, it) }
                    else -> null
                }
            }
        }
    }

    private fun storageKey(ownerId: Long): String = if (ownerId > 0L) "user_$ownerId" else "guest"

    fun activateOwner(ownerId: Long) {
        if (ownerId == activeOwnerId) return
        activeOwnerId = ownerId
        loadFor(ownerId)
    }

    private fun loadFor(ownerId: Long) {
        val raw = prefs.getString(storageKey(ownerId), null)
        if (raw.isNullOrBlank()) {
            history = emptyList()
            pending = mutableListOf()
            _items.value = emptyList()
            return
        }
        val obj = runCatching { JSONObject(raw) }.getOrNull() ?: JSONObject()
        history = cleanList(obj.optJSONArray("history"))
        pending = if (ownerId > 0L) {
            obj.optJSONArray("pending")?.objects()?.mapNotNull(PendingOp::fromJson)?.takeLast(MAX_PENDING)?.toMutableList()
                ?: mutableListOf()
        } else {
            mutableListOf()
        }
        emit()
    }

    private fun persist() {
        val owner = activeOwnerId
        val data = JSONObject()
            .put("history", JSONArray(history))
            .apply {
                if (owner > 0L) {
                    put("pending", JSONArray().apply { pending.forEach { put(it.toJson()) } })
                }
            }
        prefs.edit().putString(storageKey(owner), data.toString()).apply()
    }

    private fun applyOp(base: List<String>, op: PendingOp): List<String> = when (op.kind) {
        "clear" -> emptyList()
        "add" -> (listOf(op.keyword) + base.filterNot { it == op.keyword }).take(MAX_ITEMS)
        "remove" -> base.filterNot { it == op.keyword }
        else -> base
    }

    private fun emit() {
        _items.value = pending.fold(history, ::applyOp)
    }

    fun record(raw: String) {
        val keyword = cleanKeyword(raw) ?: return
        edit(PendingOp("add", keyword))
    }

    fun remove(raw: String) {
        val keyword = cleanKeyword(raw) ?: return
        edit(PendingOp("remove", keyword))
    }

    fun clear() {
        edit(PendingOp("clear"))
    }

    private fun edit(op: PendingOp) {
        if (activeOwnerId <= 0L) {
            history = applyOp(history, op)
        } else {
            if (op.kind == "clear") pending.clear()
            else pending.removeAll { it.keyword == op.keyword }
            pending.add(op)
            while (pending.size > MAX_PENDING) pending.removeAt(0)
        }
        persist()
        emit()
    }

    suspend fun sync(ownerId: Long, token: String?) {
        if (ownerId <= 0L || token.isNullOrBlank() || ownerId != activeOwnerId) return
        syncMutex.withLock {
            if (ownerId != activeOwnerId) return
            try {
                while (pending.isNotEmpty() && ownerId == activeOwnerId) {
                    val op = pending.first()
                    val response = when (op.kind) {
                        "add" -> api.request(
                            "/search/history",
                            body = json("keyword" to op.keyword),
                            token = token
                        )
                        "remove" -> api.request(
                            "/search/history",
                            body = json("keyword" to op.keyword),
                            token = token,
                            method = "DELETE"
                        )
                        "clear" -> api.request(
                            "/search/history",
                            body = json(),
                            token = token,
                            method = "DELETE"
                        )
                        else -> break
                    }
                    if (ownerId != activeOwnerId) return
                    val serverList = response.optJSONArray("history") ?: break
                    history = cleanList(serverList)
                    if (pending.firstOrNull() === op) pending.removeAt(0)
                    persist()
                    emit()
                }
                if (ownerId != activeOwnerId) return
                val latest = api.request("/search/history", token = token)
                if (ownerId != activeOwnerId) return
                latest.optJSONArray("history")?.let {
                    history = cleanList(it)
                    persist()
                    emit()
                }
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                // Keep queued pending operations for the next retry; local history stays usable offline.
            }
        }
    }

    private companion object {
        const val MAX_ITEMS = 10
        const val MAX_PENDING = 100

        fun cleanKeyword(raw: String?): String? {
            val trimmed = raw?.trim().orEmpty()
            return trimmed.takeIf { it.isNotEmpty() && it.length <= 200 }
        }

        fun cleanList(array: JSONArray?): List<String> {
            if (array == null) return emptyList()
            val out = LinkedHashSet<String>()
            for (i in 0 until array.length()) {
                val word = cleanKeyword(array.optString(i)) ?: continue
                out.add(word)
                if (out.size >= MAX_ITEMS) break
            }
            return out.toList()
        }
    }
}
