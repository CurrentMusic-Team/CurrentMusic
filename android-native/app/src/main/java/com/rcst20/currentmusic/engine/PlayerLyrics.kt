package com.rcst20.currentmusic.engine

import kotlin.math.abs
import org.json.JSONObject

internal enum class LyricPriorityMode(val label: String, val subtitle: String) {
    AUTO_VERBATIM("自动择优（推荐）", "QQ 逐字 → 官方 YRC → LDDC → 跨源 KRC → 逐行/估算"),
    OFFICIAL_FIRST("官方 YRC 优先", "官方 YRC → QQ 逐字 → LDDC → 跨源 KRC → 逐行/估算")
}

private val LYRIC_SIMPLIFY_REGEX = Regex("[\\s\\u3000·・.,，。!！?？:：;；'\"“”‘’()（）\\[\\]【】<>《》/\\\\\\-—_~～]+")
private val LYRIC_CREDIT_REGEX = Regex(
    "^\\s*(?:(?:作词|作詞|作曲|编曲|編曲|制作|製作|监制|監制|录音|錄音|混音|母带|母帶|" +
        "和声|和聲|和音|合声|配唱|出品|演唱|原唱|翻唱|歌词|歌詞|吉他|贝斯|貝斯|鼓|" +
        "弦乐|弦樂|键盘|鍵盤|统筹|統籌|企划|企劃|宣发|宣發|发行|發行|音乐制作|OP|SP|" +
        "Lyricist|Composer|Arranger|Producer|Lyrics|Music|Vocal|Guitar|Bass|Drum|Mix|Master)" +
        "[^:：\\n]{0,36}|(?:词|詞|曲)(?:\\s*[A-Za-z][A-Za-z\\s/]{0,24})?)\\s*[:：]",
    RegexOption.IGNORE_CASE
)
private val LYRIC_TOKEN_REGEX = Regex("[\\p{IsHan}\\p{IsHiragana}\\p{IsKatakana}]|[A-Za-z0-9]+(?:['’\\-][A-Za-z0-9]+)*|.", RegexOption.DOT_MATCHES_ALL)
private val ARTIST_SPLIT_REGEX = Regex("\\s*(?:/|,|、|&|feat\\.?|ft\\.?)\\s*", RegexOption.IGNORE_CASE)

private fun simplifyLyricText(text: String): String =
    LYRIC_SIMPLIFY_REGEX.replace(text.lowercase(), "")

private fun isValidWordSequence(words: List<LyricWord>, text: String): Boolean =
    words.isNotEmpty() &&
        words.joinToString("") { it.text } == text &&
        words.zipWithNext().all { (a, b) -> b.start > a.start }

private fun sanitizeWordObjects(start: Long, text: String, raw: List<LyricWord>): List<LyricWord> {
    if (raw.isEmpty()) return emptyList()
    val merged = mutableListOf<LyricWord>()
    for (word in raw) {
        val s = maxOf(word.start, start)
        val e = maxOf(word.end, s + 1)
        val prev = merged.lastOrNull()
        if (prev == null) {
            merged += LyricWord(s, e, word.text)
        } else if (s <= prev.start) {
            merged[merged.lastIndex] = prev.copy(end = maxOf(prev.end, e, prev.start + 1), text = prev.text + word.text)
        } else {
            merged += LyricWord(s, e, word.text)
        }
    }
    return if (isValidWordSequence(merged, text)) merged else emptyList()
}

private fun sanitizeWordPoints(start: Long, end: Long, text: String, points: List<Pair<Long, String>>): List<LyricWord> {
    if (points.isEmpty()) return emptyList()
    val merged = mutableListOf<Pair<Long, String>>()
    for ((time, token) in points) {
        val s = maxOf(time, start)
        val prev = merged.lastOrNull()
        if (prev == null) {
            merged += s to token
        } else if (s <= prev.first) {
            merged[merged.lastIndex] = prev.first to (prev.second + token)
        } else {
            merged += s to token
        }
    }
    val words = merged.mapIndexed { i, (time, token) ->
        val nextStart = merged.getOrNull(i + 1)?.first?.takeIf { it > time }
        LyricWord(time, nextStart ?: maxOf(time + 80, end), token)
    }
    return if (isValidWordSequence(words, text)) words else emptyList()
}

private fun estimateLineWords(start: Long, end: Long, text: String): List<LyricWord> {
    val tokens = LYRIC_TOKEN_REGEX.findAll(text).map { it.value }.toList()
    if (tokens.isEmpty()) return emptyList()
    val weights = tokens.map { maxOf(0.35, it.trim().length.toDouble()) }
    val total = weights.sum().coerceAtLeast(1.0)
    val span = (end - start).coerceIn(500, 8000)
    var cursor = start.toDouble()
    return tokens.mapIndexed { i, token ->
        val a = cursor.toLong()
        cursor += span * weights[i] / total
        LyricWord(a, maxOf(a + 1, cursor.toLong()), token)
    }
}

/** Normalized server lyrics retain provenance and real word endings; invalid axes never get rendered as real timing. */
internal fun parseLyrics(data: JSONObject, crossMatched: Boolean = false): LyricDocument {
    val source = data.value("source").ifBlank { "none" }
    val hasTimestamps = if (data.has("hasTimestamps")) data.optBoolean("hasTimestamps", true) else (source != "ytmusic:plain")
    val attribution = data.value("attribution")
    val status = data.value("status")
    val retryable = data.optBoolean("retryable")
    val queryObj = data.optJSONObject("query")
    val queryTitle = queryObj?.value("title").orEmpty()
    val queryArtist = queryObj?.value("artist").orEmpty()
    val instrumental = data.optBoolean("instrumental")
    val filtered = data.optJSONArray("lines")?.objects().orEmpty().take(2000)
        .filter { it.optLong("t", -1) >= 0 && it.value("txt").isNotBlank() }
    val raw = if (hasTimestamps) {
        filtered.sortedBy { it.optLong("t") }.distinctBy { it.optLong("t") to it.value("txt") }
    } else filtered
    val initialLines = raw.mapIndexed { index, row ->
        val start = row.optLong("t")
        val text = row.value("txt").take(4000)
        if (!hasTimestamps) {
            return@mapIndexed LyricLine(start, text, row.value("trans"), row.value("roma"), emptyList(), false)
        }
        val end = minOf(raw.getOrNull(index + 1)?.optLong("t")?.takeIf { it > start } ?: (start + 5000), start + 8000)
        val objects = row.optJSONArray("words")?.objects().orEmpty().mapNotNull { word ->
            val a = word.optLong("start", -1); val b = word.optLong("end", -1); val token = word.value("text")
            if (a >= 0 && b > a && token.isNotEmpty()) LyricWord(a, b, token) else null
        }
        val axis = row.optJSONArray("w")
        val points = (0 until (axis?.length() ?: 0)).mapNotNull { i ->
            val pair = axis?.optJSONArray(i) ?: return@mapNotNull null
            val time = pair.optLong(0, -1); val token = pair.optString(1)
            if (time >= 0 && token.isNotEmpty()) time to token else null
        }
        val validObjects = sanitizeWordObjects(start, text, objects)
        val validPoints = sanitizeWordPoints(start, end, text, points)
        val words = validObjects.ifEmpty { validPoints }
        val estimated = row.optBoolean("wSynth")
        LyricLine(start, text, row.value("trans"), row.value("roma"), words, estimated)
    }
    val realWordLines = initialLines.count { it.words.isNotEmpty() && !it.estimated }
    val hasRealWordLevel = hasTimestamps && !instrumental &&
        (data.optBoolean("wordLevel") || realWordLines >= maxOf(2, initialLines.size / 2))
    val lines = initialLines.mapIndexed { index, line ->
        if (!hasTimestamps || instrumental) return@mapIndexed line
        if (hasRealWordLevel) {
            // Do not mark stray credit/non-verbatim lines as estimated on real verbatim tracks.
            if (line.estimated) line.copy(words = emptyList(), estimated = false) else line
        } else if (line.words.isEmpty()) {
            val end = minOf(initialLines.getOrNull(index + 1)?.start?.takeIf { it > line.start } ?: (line.start + 5000), line.start + 8000)
            val est = estimateLineWords(line.start, end, line.text)
            if (est.isNotEmpty()) line.copy(words = est, estimated = true) else line
        } else {
            line
        }
    }
    return LyricDocument(
        lines = lines,
        source = source,
        wordLevel = hasRealWordLevel && lines.any { it.words.isNotEmpty() && !it.estimated },
        instrumental = instrumental,
        notice = data.value("message"),
        hasTimestamps = hasTimestamps,
        attribution = attribution,
        status = status,
        retryable = retryable,
        crossMatched = crossMatched,
        queryTitle = queryTitle,
        queryArtist = queryArtist
    )
}

internal fun scoreCrossMatchTrack(
    targetTitle: String,
    targetArtist: String,
    targetDurationMs: Long,
    candidate: Track
): Double {
    val normTargetTitle = simplifyLyricText(targetTitle)
    val normCandTitle = simplifyLyricText(candidate.title)
    if (normTargetTitle.isBlank() || normCandTitle.isBlank()) return -1.0
    if (targetDurationMs > 0L && candidate.durationMs > 0L && abs(targetDurationMs - candidate.durationMs) > 6500L) {
        return -1.0
    }
    val titleScore = when {
        normTargetTitle == normCandTitle -> 1.0
        normCandTitle.contains(normTargetTitle) || normTargetTitle.contains(normCandTitle) -> {
            minOf(normTargetTitle.length, normCandTitle.length).toDouble() / maxOf(normTargetTitle.length, normCandTitle.length)
        }
        else -> orderedCharSimilarity(normTargetTitle, normCandTitle)
    }
    if (titleScore < 0.65) return -1.0

    val targetArtists = targetArtist.split(ARTIST_SPLIT_REGEX).map(::simplifyLyricText).filter { it.isNotEmpty() }
    val candArtists = candidate.artist.split(ARTIST_SPLIT_REGEX).map(::simplifyLyricText).filter { it.isNotEmpty() }
    val artistMatched = when {
        targetArtists.isEmpty() -> true
        candArtists.isEmpty() -> targetDurationMs > 0L && candidate.durationMs > 0L && abs(targetDurationMs - candidate.durationMs) <= 5000L
        else -> targetArtists.any { ta ->
            candArtists.any { ca ->
                ta == ca || (minOf(ta.length, ca.length) >= 2 && (ta.contains(ca) || ca.contains(ta)))
            }
        }
    }
    if (!artistMatched) return -1.0
    val durBonus = if (targetDurationMs > 0L && candidate.durationMs > 0L) {
        (1.0 - abs(targetDurationMs - candidate.durationMs).toDouble() / 6500.0).coerceIn(0.0, 1.0) * 0.25
    } else 0.0
    return titleScore + durBonus + if (candArtists.isNotEmpty()) 0.2 else 0.0
}

private fun lyricBodyKeys(document: LyricDocument): List<String> =
    document.lines.mapIndexedNotNull { idx, line ->
        val txt = line.text.trim()
        if (txt.isEmpty() || LYRIC_CREDIT_REGEX.containsMatchIn(txt)) return@mapIndexedNotNull null
        if (idx == 0 && line.start <= 1500L && txt.contains(" - ")) return@mapIndexedNotNull null
        simplifyLyricText(txt).takeIf { it.isNotEmpty() }
    }

private fun orderedCharSimilarity(a: String, b: String): Double {
    val s1 = a.take(1200)
    val s2 = b.take(1200)
    if (s1.isEmpty() || s2.isEmpty()) return 0.0
    val m = s1.length
    val n = s2.length
    var prev = IntArray(n + 1)
    var curr = IntArray(n + 1)
    for (i in 1..m) {
        val c1 = s1[i - 1]
        for (j in 1..n) {
            curr[j] = if (c1 == s2[j - 1]) prev[j - 1] + 1 else maxOf(prev[j], curr[j - 1])
        }
        val tmp = prev
        prev = curr
        curr = tmp
        curr.fill(0)
    }
    return (2.0 * prev[n]) / (m + n).toDouble()
}

private fun orderedLineMatchCount(a: List<String>, b: List<String>): Int {
    if (a.isEmpty() || b.isEmpty()) return 0
    val m = a.size
    val n = b.size
    var prev = IntArray(n + 1)
    var curr = IntArray(n + 1)
    for (i in 1..m) {
        val lineA = a[i - 1]
        for (j in 1..n) {
            curr[j] = if (lineA == b[j - 1]) prev[j - 1] + 1 else maxOf(prev[j], curr[j - 1])
        }
        val tmp = prev
        prev = curr
        curr = tmp
        curr.fill(0)
    }
    return prev[n]
}

internal fun verifyCrossLyricBody(reference: LyricDocument?, candidate: LyricDocument): Boolean {
    if (reference == null || !reference.hasTimestamps) return true
    val refKeys = lyricBodyKeys(reference)
    if (refKeys.size < 3) return true
    val candKeys = lyricBodyKeys(candidate)
    if (candKeys.isEmpty()) return false
    val matchedLines = orderedLineMatchCount(refKeys, candKeys)
    if (matchedLines * 2 > maxOf(refKeys.size, candKeys.size)) return true
    val refText = refKeys.joinToString("")
    val candText = candKeys.joinToString("")
    val minLen = minOf(refText.length, candText.length)
    val maxLen = maxOf(refText.length, candText.length)
    return minLen >= 40 && maxLen > 0 && (minLen.toDouble() / maxLen.toDouble()) >= 0.72 &&
        orderedCharSimilarity(refText, candText) >= 0.78
}

internal fun mergeCrossLyricsWithBase(verbatim: LyricDocument, base: LyricDocument?): LyricDocument {
    if (base == null || base.lines.isEmpty()) return verbatim.copy(crossMatched = true)
    val byKey = base.lines.groupBy { simplifyLyricText(it.text) }
    val used = HashSet<Int>()
    val indexedBase = base.lines.withIndex().toList()
    val mergedLines = verbatim.lines.map { line ->
        val key = simplifyLyricText(line.text)
        val candidate = byKey[key]?.firstOrNull { cand ->
            val idx = indexedBase.indexOfFirst { it.value === cand }
            idx >= 0 && !used.contains(idx)
        }?.let { cand ->
            val matches = indexedBase.filter { it.value.text == cand.text && !used.contains(it.index) }
            matches.minByOrNull { abs(it.value.start - line.start) }
        } ?: indexedBase
            .filter { !used.contains(it.index) && abs(it.value.start - line.start) <= 600L }
            .minByOrNull { abs(it.value.start - line.start) }
        if (candidate != null) {
            used.add(candidate.index)
            line.copy(
                translation = line.translation.ifBlank { candidate.value.translation },
                romanization = line.romanization.ifBlank { candidate.value.romanization }
            )
        } else {
            line
        }
    }
    return verbatim.copy(lines = mergedLines, crossMatched = true)
}

internal fun LyricDocument.sourceLabel(estimatedEnabled: Boolean = true): String {
    val hasEstimated = estimatedEnabled && lines.any { it.estimated }
    val suffix = if (wordLevel) "逐字" else if (hasEstimated) "估算逐字" else "逐行"
    return when {
        instrumental -> "纯音乐"
        lines.isEmpty() -> if (status == "unconfirmed") "暂无确认匹配歌词" else "暂无可用歌词"
        crossMatched -> when {
            source == "lddc:qm" -> "跨源补全（QQ 逐字）· 逐字"
            source == "ncm:yrc" -> "跨源补全（网易云 YRC）· 逐字"
            source == "kugou:krc" || source == "lddc:kg" -> "跨源补全（酷狗 KRC）· 逐字"
            else -> "跨源补全 · $suffix"
        }
        source == "ytmusic:timed" -> if (hasEstimated) "YouTube Music · 估算逐字" else "YouTube Music · 同步歌词"
        source == "ytmusic:plain" -> "YouTube Music · 纯文本歌词"
        source == "kugou:krc" -> "酷狗概念版 KRC · 逐字"
        source == "kugou:lrc" -> "酷狗概念版 LRC · $suffix"
        source == "qqmusic:lrc" -> "QQ 音乐 LRC · $suffix"
        source == "ncm:yrc" -> if (wordLevel) "网易云官方 YRC · 逐字" else "网易云官方 YRC · $suffix"
        source == "ncm:lrc" -> "网易云 LRC · $suffix"
        source.startsWith("lddc:") -> {
            val origin = when (source) {
                "lddc:qm" -> "QQ 音乐 QRC"
                "lddc:kg" -> "LDDC 酷狗源"
                "lddc:ne" -> "LDDC 网易云源"
                "lddc:lrclib" -> "LRCLIB"
                else -> "LDDC 外部源"
            }
            if (source == "lddc:qm" && wordLevel) "$origin · 逐字" else "$origin · $suffix"
        }
        wordLevel -> "平台逐字歌词"
        else -> if (hasEstimated) "平台歌词 · 估算逐字" else "逐行歌词"
    }
}
