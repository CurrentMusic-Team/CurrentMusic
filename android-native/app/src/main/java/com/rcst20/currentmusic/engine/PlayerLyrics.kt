package com.rcst20.currentmusic.engine

import org.json.JSONObject

/** Normalized server lyrics retain provenance and real word endings; invalid axes never get rendered as real timing. */
internal fun parseLyrics(data: JSONObject): LyricDocument {
    val source = data.value("source").ifBlank { "none" }
    val raw = data.optJSONArray("lines")?.objects().orEmpty().take(2000)
        .filter { it.optLong("t", -1) >= 0 && it.value("txt").isNotBlank() }
        .sortedBy { it.optLong("t") }.distinctBy { it.optLong("t") to it.value("txt") }
    val lines = raw.mapIndexed { index, row ->
        val start = row.optLong("t")
        val text = row.value("txt").take(4000)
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
    return LyricDocument(lines, source, data.optBoolean("wordLevel") && lines.any { it.words.isNotEmpty() && !it.estimated },
        data.optBoolean("instrumental"), data.value("message"))
}

internal fun LyricDocument.sourceLabel(): String {
    val estimated = lines.any { it.estimated }
    return when {
        instrumental -> "纯音乐"
        estimated -> when {
            source == "ncm:yrc" -> "网易云官方 YRC · 含估算逐字"
            source.startsWith("lddc:") -> "LDDC 复核匹配 · 含估算逐字"
            source == "ncm:lrc" -> "网易云 LRC · 估算逐字"
            else -> "平台歌词 · 含估算逐字"
        }
        source == "ncm:yrc" && wordLevel -> "网易云官方 YRC · 逐字"
        source.startsWith("lddc:") -> "LDDC 复核匹配 · ${if (wordLevel) "逐字" else "逐行"}"
        lines.isEmpty() -> "暂无可用歌词"
        wordLevel -> "平台逐字歌词"
        else -> "逐行歌词"
    }
}
