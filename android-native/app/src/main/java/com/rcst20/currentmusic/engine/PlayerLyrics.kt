package com.rcst20.currentmusic.engine

import org.json.JSONObject

/** Normalized server lyrics retain provenance and real word endings; invalid axes never get rendered as real timing. */
internal fun parseLyrics(data: JSONObject): LyricDocument {
    val source = data.value("source").ifBlank { "none" }
    val hasTimestamps = if (data.has("hasTimestamps")) data.optBoolean("hasTimestamps", true) else (source != "ytmusic:plain")
    val attribution = data.value("attribution")
    val status = data.value("status")
    val retryable = data.optBoolean("retryable")
    val filtered = data.optJSONArray("lines")?.objects().orEmpty().take(2000)
        .filter { it.optLong("t", -1) >= 0 && it.value("txt").isNotBlank() }
    val raw = if (hasTimestamps) {
        filtered.sortedBy { it.optLong("t") }.distinctBy { it.optLong("t") to it.value("txt") }
    } else filtered
    val lines = raw.mapIndexed { index, row ->
        val start = row.optLong("t")
        val text = row.value("txt").take(4000)
        if (!hasTimestamps) {
            return@mapIndexed LyricLine(start, text, row.value("trans"), row.value("roma"), emptyList(), false)
        }
        val end = minOf(raw.getOrNull(index + 1)?.optLong("t")?.takeIf { it > start } ?: (start + 5000), start + 8000)
        val objects = row.optJSONArray("words")?.objects().orEmpty().mapNotNull { word ->
            val a = word.optLong("start", -1); val b = word.optLong("end", -1); val token = word.value("text")
            if (a >= start && b > a && token.isNotEmpty()) LyricWord(a, b, token) else null
        }
        val axis = row.optJSONArray("w")
        val points = (0 until (axis?.length() ?: 0)).mapNotNull { i ->
            val pair = axis?.optJSONArray(i) ?: return@mapNotNull null
            val time = pair.optLong(0, -1); val token = pair.optString(1)
            if (time >= start && token.isNotEmpty()) time to token else null
        }
        val fromPoints = points.mapIndexed { i, (time, token) ->
            LyricWord(time, points.getOrNull(i + 1)?.first?.takeIf { it > time } ?: maxOf(time + 80, end), token)
        }
        fun valid(words: List<LyricWord>) = words.isNotEmpty() && words.joinToString("") { it.text } == text &&
            words.zipWithNext().all { (a, b) -> b.start > a.start }
        var words = when { valid(objects) -> objects; valid(fromPoints) -> fromPoints; else -> emptyList() }
        var estimated = row.optBoolean("wSynth")
        if (words.isEmpty() && source == "ncm:lrc" && !data.optBoolean("instrumental")) {
            // Same bounded, character-weighted final fallback as Web; never labelled genuine karaoke timing.
            val tokens = Regex("[\\p{IsHan}\\p{IsHiragana}\\p{IsKatakana}]|[A-Za-z0-9]+(?:['’\\-][A-Za-z0-9]+)*|.", RegexOption.DOT_MATCHES_ALL)
                .findAll(text).map { it.value }.toList()
            val weights = tokens.map { maxOf(0.35, it.trim().length.toDouble()) }
            val total = weights.sum().coerceAtLeast(1.0)
            val span = (end - start).coerceIn(500, 8000)
            var cursor = start.toDouble()
            words = tokens.mapIndexed { i, token ->
                val a = cursor.toLong(); cursor += span * weights[i] / total
                LyricWord(a, maxOf(a + 1, cursor.toLong()), token)
            }
            estimated = words.isNotEmpty()
        }
        LyricLine(start, text, row.value("trans"), row.value("roma"), words, estimated)
    }
    return LyricDocument(
        lines = lines,
        source = source,
        wordLevel = hasTimestamps && data.optBoolean("wordLevel") && lines.any { it.words.isNotEmpty() && !it.estimated },
        instrumental = data.optBoolean("instrumental"),
        notice = data.value("message"),
        hasTimestamps = hasTimestamps,
        attribution = attribution,
        status = status,
        retryable = retryable
    )
}

internal fun LyricDocument.sourceLabel(): String {
    val estimated = lines.any { it.estimated }
    val estSuffix = if (estimated) " · 含估算逐字" else ""
    return when {
        instrumental -> "纯音乐"
        lines.isEmpty() -> if (status == "unconfirmed") "暂无确认匹配歌词" else "暂无可用歌词"
        source == "ytmusic:timed" -> "YouTube Music · 同步歌词"
        source == "ytmusic:plain" -> "YouTube Music · 纯文本歌词"
        source == "kugou:krc" -> "酷狗概念版 KRC · 逐字"
        source == "kugou:lrc" -> "酷狗概念版 LRC · 逐行"
        source == "qqmusic:lrc" -> if (estimated) "QQ 音乐 LRC · 含估算逐字" else "QQ 音乐 LRC · 逐行"
        source == "ncm:yrc" -> if (wordLevel) "网易云官方 YRC · 逐字$estSuffix" else "网易云官方 YRC$estSuffix"
        source == "ncm:lrc" -> if (estimated) "网易云 LRC · 估算逐字" else "网易云 LRC · 逐行"
        source.startsWith("lddc:") -> {
            val origin = when (source) {
                "lddc:qm" -> "QQ 源"
                "lddc:kg" -> "酷狗源"
                "lddc:ne" -> "网易云源"
                "lddc:lrclib" -> "LRCLIB"
                else -> "外部源"
            }
            "LDDC 复核（$origin）· ${if (wordLevel) "逐字" else "逐行"}$estSuffix"
        }
        wordLevel -> "平台逐字歌词$estSuffix"
        else -> if (estimated) "平台歌词 · 含估算逐字" else "逐行歌词"
    }
}
