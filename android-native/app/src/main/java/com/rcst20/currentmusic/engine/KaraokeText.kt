// Sweep mask adapted from RowRenderState.kt and LyricsRowRenderer.kt in
// 6xingyv/accompanist-lyrics-ui (e563638). Copyright 2025 6xingyv.
// Apache-2.0, see assets/licenses/accompanist-lyrics-ui-Apache-2.0.txt.
// OpenCT uses the existing Text layout and isolates overlapping and bidi runs.
package com.rcst20.currentmusic.engine

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LongState
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.ResolvedTextDirection
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.sp
import kotlin.math.abs
import kotlin.math.roundToLong

@Composable
internal fun LyricText(
    text: String,
    line: LyricLine,
    active: Boolean,
    usesKaraoke: Boolean,
    clock: LongState,
    offset: Int,
    sizeSp: Float,
    fg: Color
) {
    val style = MaterialTheme.typography.titleMedium.copy(
        fontSize = sizeSp.sp,
        lineHeight = (sizeSp * 1.44f).sp,
        fontWeight = FontWeight.Bold,
        textAlign = TextAlign.Center
    )
    val timed = usesKaraoke && text == line.text
    if (!timed) {
        Text(text, style = style, color = fg)
        return
    }

    // Prepare while a row is visible, before it becomes active. A seek or a change
    // of focus must not invalidate shaping, word geometry or gradient brushes.
    val layout = remember(text) { mutableStateOf<TextLayoutResult?>(null) }
    val sweeps = remember(layout, line.words) {
        derivedStateOf { layout.value?.let { prepareSweeps(it, line.words) }.orEmpty() }
    }
    Text(
        text = text,
        style = style,
        color = fg,
        onTextLayout = { layout.value = it },
        modifier = Modifier
            .graphicsLayer {
                compositingStrategy = if (active) CompositingStrategy.Offscreen else CompositingStrategy.Auto
            }
            .drawWithContent {
                val rows = sweeps.value
                drawContent()
                if (active && rows.isNotEmpty()) {
                    val time = clock.longValue + offset
                    for (i in rows.indices) rows[i].mask(this, time)
                }
            }
            .graphicsLayer() // Retain the static text display list under the moving mask.
    )
}

private class RowSweep(
    private val bounds: Rect,
    segments: List<SweepSegment>,
    rtl: Boolean
) {
    private val timeline = KaraokeTimeline(segments)
    private val end = segments.last().end
    private val halfFade = minOf(bounds.height * .22f, bounds.width * .5f)
    private val gradient = Brush.horizontalGradient(
        colors = if (rtl) listOf(Unlit, Color.White) else listOf(Color.White, Unlit),
        startX = -halfFade,
        endX = halfFade
    )

    fun mask(scope: DrawScope, time: Long) {
        if (time >= end) return
        val center = timeline.centerAt(time, halfFade)
        // Translate the canvas so the brush and its shader stay unchanged.
        scope.translate(left = center) {
            drawRect(gradient, Offset(bounds.left - center, bounds.top), bounds.size, blendMode = BlendMode.DstIn)
        }
    }

    private companion object {
        val Unlit = Color.White.copy(alpha = .38f)
    }
}

private data class WordPart(val bounds: Rect, val rtl: Boolean)

/** Split a single timed token where shaping changes direction or wraps. */
private fun TextLayoutResult.wordParts(start: Int, end: Int, parts: MutableList<WordPart>): Float {
    parts.clear()
    var offset = start
    var width = 0f
    while (offset < end) {
        val row = getLineForOffset(offset)
        val direction = getBidiRunDirection(offset)
        val limit = minOf(end, getLineEnd(row))
        var left = Float.POSITIVE_INFINITY
        var right = Float.NEGATIVE_INFINITY
        do {
            val box = getBoundingBox(offset++)
            left = minOf(left, box.left)
            right = maxOf(right, box.right)
        } while (offset < limit && getBidiRunDirection(offset) == direction)
        if (right <= left) continue
        val bounds = Rect(left, getLineTop(row), right, getLineBottom(row))
        parts.add(WordPart(bounds, direction == ResolvedTextDirection.Rtl))
        width += bounds.width
    }
    return width
}

/** A wrapped word keeps its original duration, divided by visual advance.
 * Overlaps get independent cursors so starting a word never completes its neighbour. */
private fun prepareSweeps(layout: TextLayoutResult, words: List<LyricWord>): List<RowSweep> {
    val result = mutableListOf<RowSweep>()
    val parts = mutableListOf<WordPart>()
    var segments = mutableListOf<SweepSegment>()
    var bounds = Rect.Zero
    var rtl = false
    var offset = 0
    for (word in words) {
        val end = offset + word.text.length
        val width = layout.wordParts(offset, end, parts)
        offset = end
        var advance = 0f
        var start = word.start
        for (i in parts.indices) {
            val part = parts[i]
            val box = part.bounds
            val from = if (part.rtl) box.right else box.left
            val to = if (part.rtl) box.left else box.right
            val previous = segments.lastOrNull()
            if (previous != null && (bounds.top != box.top || rtl != part.rtl ||
                    previous.end > start || abs(previous.to - from) > .5f)) {
                result.add(RowSweep(bounds, segments, rtl))
                segments = mutableListOf()
            }
            rtl = part.rtl
            bounds = if (segments.isEmpty()) box else Rect(
                minOf(bounds.left, box.left), box.top, maxOf(bounds.right, box.right), box.bottom
            )
            advance += box.width
            val until = if (i == parts.lastIndex) word.end else
                word.start + ((word.end - word.start) * (advance.toDouble() / width)).roundToLong()
            segments.add(SweepSegment(start, until, from, to))
            start = until
        }
    }
    if (segments.isNotEmpty()) result.add(RowSweep(bounds, segments, rtl))
    return result
}
