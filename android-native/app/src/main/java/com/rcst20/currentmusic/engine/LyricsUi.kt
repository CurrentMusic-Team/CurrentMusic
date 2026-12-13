package com.rcst20.currentmusic.engine

import android.content.Context
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.interaction.DragInteraction
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.style.ResolvedTextDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest

/** Lyrics are normalized in start-time order. Equal starts select the last line. */
internal fun activeLyricIndex(lines: List<LyricLine>, time: Long): Int {
    var low = 0
    var high = lines.size
    while (low < high) {
        val middle = (low + high) ushr 1
        if (lines[middle].start <= time) low = middle + 1 else high = middle
    }
    return low - 1
}

internal enum class LyricLang(val label: String) {
    BI("双语"),
    ORIG("原文"),
    TRANS("翻译"),
    ROMA("罗马音"),
    ORIG_ROMA("原文+罗马")
}

internal enum class LyricSize(val label: String, val sp: Float) {
    S("小", 15f),
    M("中", 17f),
    L("大", 19f),
    XL("特大", 22f)
}

internal class PlayerLyricPreferences(context: Context) {
    private val preferences = context.getSharedPreferences("engine_lyrics", Context.MODE_PRIVATE)
    var lang by mutableStateOf(LyricLang.entries.firstOrNull { it.name == preferences.getString("pref.lang", null) } ?: LyricLang.BI)
        private set
    var size by mutableStateOf(LyricSize.entries.firstOrNull { it.name == preferences.getString("pref.size", null) } ?: LyricSize.L)
        private set
    var karaokeEnabled by mutableStateOf(preferences.getBoolean("pref.karaoke", true))
        private set
    var estimatedEnabled by mutableStateOf(preferences.getBoolean("pref.estimated", true))
        private set
    var showSource by mutableStateOf(preferences.getBoolean("pref.show_source", false))
        private set
    var priorityMode by mutableStateOf(
        LyricPriorityMode.entries.firstOrNull { it.name == preferences.getString("pref.priority_mode", null) }
            ?: LyricPriorityMode.AUTO_VERBATIM
    )
        private set

    fun lang(value: LyricLang) { lang = value; preferences.edit().putString("pref.lang", value.name).apply() }
    fun size(value: LyricSize) { size = value; preferences.edit().putString("pref.size", value.name).apply() }
    fun karaoke(value: Boolean) { karaokeEnabled = value; preferences.edit().putBoolean("pref.karaoke", value).apply() }
    fun estimated(value: Boolean) { estimatedEnabled = value; preferences.edit().putBoolean("pref.estimated", value).apply() }
    fun showSource(value: Boolean) { showSource = value; preferences.edit().putBoolean("pref.show_source", value).apply() }
    fun priorityMode(value: LyricPriorityMode) { priorityMode = value; preferences.edit().putString("pref.priority_mode", value.name).apply() }
}

@Composable
internal fun rememberLyricPreferences(): PlayerLyricPreferences {
    val context = LocalContext.current
    return remember(context) { PlayerLyricPreferences(context) }
}

/** The screen owns one request per track so switching panes retains the result and any in-flight request. */
internal class PlayerLyricRequest(context: Context, track: Track) {
    private val preferences = context.getSharedPreferences("engine_lyrics", Context.MODE_PRIVATE)
    private val queryKey = "match.${track.key}"
    private val offsetKey = "offset.${track.key}"
    var query by mutableStateOf(preferences.getString(queryKey, "").orEmpty())
        private set
    var offset by mutableIntStateOf(preferences.getInt(offsetKey, 0).coerceIn(-30_000, 30_000))
        private set
    var revision by mutableIntStateOf(0)
        private set

    fun retry() { revision++ }

    fun match(value: String) {
        query = value
        preferences.edit().apply { if (value.isEmpty()) remove(queryKey) else putString(queryKey, value) }.apply()
        retry()
    }

    fun shift(milliseconds: Int) {
        offset = milliseconds.coerceIn(-30_000, 30_000)
        preferences.edit().putInt(offsetKey, offset).apply()
    }
}

@Composable
internal fun LyricPage(
    track: Track,
    clock: State<Long>,
    model: EngineViewModel,
    request: PlayerLyricRequest,
    result: Loaded<LyricDocument>,
    prefs: PlayerLyricPreferences = rememberLyricPreferences(),
    openSettings: (() -> Unit)? = null
) {
    val topic = if (track.provider == Provider.BILIBILI) ApiTopic.BILIBILI_LYRICS else ApiTopic.LYRICS
    val lyricContext = LocalContext.current
    val offset = request.offset
    var internalSettings by remember { mutableStateOf(false) }
    var shareLine by remember(track.key) { mutableStateOf<Int?>(null) }
    val showSettings = { if (openSettings != null) openSettings() else internalSettings = true }
    var follow by rememberSaveable(track.key) { mutableStateOf(true) }
    val document = result.data
    val lines = document?.lines.orEmpty()
    val hasTimestamps = document?.hasTimestamps != false
    val current by remember(lines, clock, offset, hasTimestamps) {
        derivedStateOf(structuralEqualityPolicy()) { if (hasTimestamps) activeLyricIndex(lines, clock.value + offset) else -1 }
    }
    val scroll = rememberLazyListState()
    LaunchedEffect(scroll) {
        scroll.interactionSource.interactions.collect { if (it is DragInteraction.Start) follow = false }
    }
    LaunchedEffect(follow, scroll.isScrollInProgress, hasTimestamps, lines.size) {
        if (hasTimestamps && !follow && !scroll.isScrollInProgress && lines.isNotEmpty()) {
            delay(3000)
            follow = true
        }
    }
    val fg = LocalContentColor.current
    val density = LocalDensity.current
    Column(Modifier.fillMaxSize()) {
        val showStatusBadges = prefs.showSource || offset != 0 || (!hasTimestamps && lines.isNotEmpty())
        if (showStatusBadges) {
            Row(
                Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 2.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                if (prefs.showSource) {
                    val sourceText = remember(document, result.pending, prefs.estimatedEnabled) {
                        document?.sourceLabel(prefs.estimatedEnabled) ?: if (result.pending) "正在读取歌词…" else "歌词"
                    }
                    Text(
                        sourceText,
                        style = MaterialTheme.typography.labelSmall,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        color = fg.copy(alpha = 0.62f),
                        modifier = Modifier.weight(1f)
                    )
                } else {
                    Spacer(Modifier.weight(1f))
                }
                if (offset != 0) {
                    Surface(shape = CircleShape, color = fg.copy(alpha = 0.12f)) {
                        Text(
                            "${if (offset > 0) "+" else ""}$offset ms",
                            style = MaterialTheme.typography.labelSmall,
                            color = fg.copy(alpha = 0.90f),
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                        )
                    }
                }
                if (!hasTimestamps && lines.isNotEmpty()) {
                    Surface(shape = CircleShape, color = fg.copy(alpha = 0.12f)) {
                        Text(
                            "纯文本",
                            style = MaterialTheme.typography.labelSmall,
                            color = fg.copy(alpha = 0.85f),
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                        )
                    }
                }
            }
        }

        var viewportHeightPx by remember { mutableIntStateOf(0) }
        Box(
            Modifier
                .weight(1f)
                .fillMaxWidth()
                .onSizeChanged { viewportHeightPx = it.height }
        ) {
            val inset = 20.dp
            val verticalPad = if (lines.isEmpty() || viewportHeightPx <= 0) 16.dp
            else with(density) { (viewportHeightPx / 2f).toDp() }
            val reduced = LocalReducedMotion.current
            // LazyList offsets include negative before-content padding. Keep measurements
            // and the visible midpoint in the same coordinate system, including after resize.
            LaunchedEffect(follow, viewportHeightPx, lines, hasTimestamps, prefs.size, prefs.lang, reduced, offset, clock) {
                if (!hasTimestamps || !follow || viewportHeightPx <= 0 || lines.isEmpty()) return@LaunchedEffect
                snapshotFlow { current }.collectLatest { index ->
                    if (index !in lines.indices || !follow) return@collectLatest
                    withFrameNanos { }
                    if (scroll.layoutInfo.visibleItemsInfo.none { it.index == index }) {
                        // With half a viewport of top padding this puts a distant cue near centre.
                        scroll.scrollToItem(index)
                    }
                    var last = withFrameNanos { it }
                    scroll.scroll {
                        // Re-target from the current measured position. No competing scroll animations.
                        var stableFrames = 0
                        while (follow && current == index && stableFrames < 2) {
                            val frame = withFrameNanos { it }
                            val layout = scroll.layoutInfo
                            val row = layout.visibleItemsInfo.firstOrNull { it.index == index } ?: break
                            val delta = row.offset + row.size * 0.5f -
                                (layout.viewportStartOffset + layout.viewportEndOffset) * 0.5f
                            val ms = ((frame - last) * 1e-6f).coerceIn(1f, 50f)
                            last = frame
                            if (kotlin.math.abs(delta) <= 1f) { stableFrames++; continue }
                            stableFrames = 0
                            val step = if (reduced || kotlin.math.abs(delta) <= 2f) delta
                                else delta * (1f - kotlin.math.exp(-ms / 90f))
                            if (kotlin.math.abs(scrollBy(step)) < 0.01f) break
                        }
                    }
                }
            }
            LazyColumn(
                Modifier.fillMaxSize(),
                state = scroll,
                contentPadding = PaddingValues(
                    start = inset,
                    end = inset,
                    top = verticalPad,
                    bottom = verticalPad
                ),
                verticalArrangement = Arrangement.spacedBy(18.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                itemsIndexed(lines, key = { index, line -> "$index:${line.start}" }) { index, line ->
                    val active = hasTimestamps && index == current
                    val distance = if (current >= 0 && hasTimestamps) kotlin.math.abs(index - current) else 0
                    val targetAlpha = when {
                        !hasTimestamps -> 0.88f
                        active -> 1f
                        distance == 1 -> 0.62f
                        distance == 2 -> 0.45f
                        else -> 0.30f
                    }
                    val lineAlpha by animateFloatAsState(
                        targetValue = targetAlpha,
                        animationSpec = EngineMotion.decelTween(EngineMotion.DurationTab, reduced),
                        label = "lyric-alpha"
                    )
                    val lineScale by animateFloatAsState(
                        targetValue = if (active) 1.028f else 1f,
                        animationSpec = EngineMotion.microSpring(reduced),
                        label = "lyric-scale"
                    )
                    val primaryText = when (prefs.lang) {
                        LyricLang.TRANS -> line.translation.ifBlank { line.text }
                        LyricLang.ROMA -> line.romanization.ifBlank { line.text }
                        else -> line.text
                    }
                    val showSubText = when (prefs.lang) {
                        LyricLang.BI -> line.translation.ifBlank { line.romanization }
                        LyricLang.ORIG_ROMA -> line.romanization
                        else -> ""
                    }
                    val usesKaraoke = hasTimestamps && active && line.words.isNotEmpty() &&
                        prefs.lang in setOf(LyricLang.BI, LyricLang.ORIG, LyricLang.ORIG_ROMA) &&
                        (if (line.estimated) prefs.estimatedEnabled else prefs.karaokeEnabled)
                    val itemModifier = Modifier
                        .fillMaxWidth()
                        .graphicsLayer {
                            // Fade the existing row layers instead of compositing a viewport-size
                            // offscreen texture for every new word position.
                            val info = scroll.layoutInfo
                            val row = info.visibleItemsInfo.firstOrNull { it.index == index }
                            val fade = if (row == null) 1f else {
                                val center = row.offset + row.size * .5f
                                val edge = minOf(center - info.viewportStartOffset, info.viewportEndOffset - center)
                                (edge / ((info.viewportEndOffset - info.viewportStartOffset) * .16f).coerceAtLeast(1f))
                                    .coerceIn(0f, 1f)
                            }
                            alpha = lineAlpha * fade
                            scaleX = lineScale
                            scaleY = lineScale
                            transformOrigin = TransformOrigin.Center
                        }
                        .semantics {
                            selected = active
                            if (active) stateDescription = "当前歌词"
                        }
                        // Long press owns the share action, so the help entry stays accessibility-only here.
                        .helpAction(topic)
                        .engineFocusRing(RoundedCornerShape(10.dp), ringColor = fg)
                        .combinedClickable(
                            onClickLabel = if (hasTimestamps) "跳转到此句" else "选择歌词分享",
                            onLongClickLabel = "分享歌词",
                            onLongClick = { shareLine = index },
                            onClick = {
                                if (!hasTimestamps) {
                                    shareLine = index
                                    return@combinedClickable
                                }
                                val now = model.now.value
                                if (now.track?.key == track.key && model.seek((line.start - offset).coerceAtLeast(0))) {
                                    follow = true
                                } else {
                                    android.widget.Toast.makeText(lyricContext, "当前音轨暂不能跳转", android.widget.Toast.LENGTH_SHORT).show()
                                }
                            }
                        )
                        .padding(vertical = 4.dp)

                    Column(
                        itemModifier,
                        verticalArrangement = Arrangement.spacedBy(5.dp),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        LyricText(
                            text = primaryText,
                            line = line,
                            active = active,
                            usesKaraoke = usesKaraoke,
                            clock = clock,
                            offset = offset,
                            sizeSp = prefs.size.sp,
                            fg = fg
                        )
                        if (showSubText.isNotBlank()) {
                            Text(
                                showSubText,
                                fontSize = (prefs.size.sp - 3f).coerceAtLeast(12f).sp,
                                lineHeight = ((prefs.size.sp - 3f).coerceAtLeast(12f) * 1.40f).sp,
                                fontWeight = FontWeight.Medium,
                                textAlign = TextAlign.Center,
                                color = fg.copy(alpha = if (active) 0.82f else 0.62f)
                            )
                        }
                    }
                }
                if (lines.isNotEmpty() && document?.attribution?.isNotBlank() == true) {
                    item(key = "attribution") {
                        Text(
                            document.attribution,
                            style = MaterialTheme.typography.bodySmall,
                            color = fg.copy(alpha = 0.45f),
                            textAlign = TextAlign.Center,
                            modifier = Modifier.padding(top = 12.dp)
                        )
                    }
                }
                if (lines.isEmpty()) item(key = "empty") {
                    Column(
                        Modifier.fillMaxWidth().padding(vertical = 12.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        if (result.pending) {
                            CircularProgressIndicator(Modifier.size(24.dp), color = fg)
                        } else {
                            Text(
                                result.error ?: document?.notice?.takeIf(String::isNotBlank)
                                    ?: if (document?.instrumental == true) "这是一首纯音乐" else "暂未取得可用歌词",
                                color = fg.copy(alpha = 0.72f),
                                textAlign = TextAlign.Center
                            )
                            TextButton(
                                onClick = request::retry,
                                colors = ButtonDefaults.textButtonColors(contentColor = fg),
                                modifier = Modifier.apiHelp(topic)
                            ) { ActionLabel(R.drawable.ic_refresh, "重新读取") }
                            if (track.provider == Provider.BILIBILI) TextButton(
                                onClick = showSettings,
                                colors = ButtonDefaults.textButtonColors(contentColor = fg),
                                modifier = Modifier.apiHelp(topic)
                            ) {
                                ActionLabel(R.drawable.ic_search, "修正歌名与歌手")
                            }
                        }
                    }
                }
            }
            androidx.compose.animation.AnimatedVisibility(
                visible = hasTimestamps && lines.isNotEmpty() && !follow,
                enter = EngineMotion.overlayEnter(reduced),
                exit = EngineMotion.overlayExit(reduced),
                modifier = Modifier
                    .align(Alignment.BottomEnd)
                    .padding(end = 12.dp, bottom = 12.dp)
            ) {
                Surface(
                    onClick = { follow = true },
                    shape = CircleShape,
                    color = fg.copy(alpha = 0.18f)
                ) {
                    Text(
                        "回到当前",
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.SemiBold,
                        color = fg,
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp)
                    )
                }
            }
        }
    }
    if (internalSettings) {
        LyricSettingsDialog(track, request, prefs, document) { internalSettings = false }
    }
    shareLine?.let { index ->
        LyricShareSheet(track, lines, index) { shareLine = null }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun LyricSettingsDialog(
    track: Track,
    request: PlayerLyricRequest,
    prefs: PlayerLyricPreferences,
    document: LyricDocument?,
    close: () -> Unit
) {
    val offset = request.offset
    val query = request.query
    val fields = remember(query) { query.split('\n', limit = 2) }
    var title by remember(track.key, query) { mutableStateOf(fields[0].ifBlank { track.title }) }
    var artist by remember(track.key, query) { mutableStateOf(fields.getOrElse(1) { "" }.ifBlank { track.artist }) }
    AlertDialog(
        onDismissRequest = close,
        title = { Text("歌词设置") },
        text = {
            Column(
                Modifier.verticalScroll(rememberScrollState()).imePadding(),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                document?.sourceLabel(prefs.estimatedEnabled)?.let {
                    Text("当前来源：$it", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary)
                }
                Text("逐字匹配优先级", style = MaterialTheme.typography.labelLarge)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    LyricPriorityMode.entries.forEach { option ->
                        FilterChip(
                            selected = prefs.priorityMode == option,
                            onClick = {
                                if (prefs.priorityMode != option) {
                                    prefs.priorityMode(option)
                                    request.retry()
                                }
                            },
                            label = { Text(option.label) }
                        )
                    }
                }
                Text(
                    prefs.priorityMode.subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Text("显示语言", style = MaterialTheme.typography.labelLarge)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    LyricLang.entries.forEach { option ->
                        FilterChip(
                            selected = prefs.lang == option,
                            onClick = { prefs.lang(option) },
                            label = { Text(option.label) }
                        )
                    }
                }
                Text("歌词字号", style = MaterialTheme.typography.labelLarge)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    LyricSize.entries.forEach { option ->
                        FilterChip(
                            selected = prefs.size == option,
                            onClick = { prefs.size(option) },
                            label = { Text(option.label) }
                        )
                    }
                }
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Text("逐字卡拉 OK", Modifier.weight(1f))
                    Switch(checked = prefs.karaokeEnabled, onCheckedChange = prefs::karaoke)
                }
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text("启用估算逐字动画")
                        Text("非官方逐字轴会明确标注", style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    Switch(checked = prefs.estimatedEnabled, onCheckedChange = prefs::estimated)
                }
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text("显示歌词来源")
                        Text("在歌词页顶部显示匹配来源标识", style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    Switch(checked = prefs.showSource, onCheckedChange = prefs::showSource)
                }
                HorizontalDivider()
                Text("${if (offset >= 0) "歌词提前" else "歌词延后"} ${kotlin.math.abs(offset)} ms")
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    TextButton(onClick = { request.shift(offset - 500) },
                        modifier = Modifier.apiHelp(ApiTopic.LYRICS)) { Text("−500 ms") }
                    TextButton(onClick = { request.shift(0) }, modifier = Modifier.apiHelp(ApiTopic.LYRICS)) { Text("重置") }
                    TextButton(onClick = { request.shift(offset + 500) },
                        modifier = Modifier.apiHelp(ApiTopic.LYRICS)) { Text("+500 ms") }
                }
                if (track.provider == Provider.BILIBILI) {
                    HorizontalDivider()
                    Text("B 站 LDDC 匹配仅用于歌词，不改变当前音源。", style = MaterialTheme.typography.bodySmall)
                    OutlinedTextField(title, { title = it.replace('\n', ' ').take(200) }, label = { Text("匹配歌名") }, singleLine = true)
                    OutlinedTextField(artist, { artist = it.replace('\n', ' ').take(100) }, label = { Text("歌手（非上传者）") }, singleLine = true)
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        TextButton(onClick = {
                            request.match(title.trim() + "\n" + artist.trim())
                            close()
                        }, enabled = title.isNotBlank(), modifier = Modifier.apiHelp(ApiTopic.BILIBILI_LYRICS)) { ActionLabel(R.drawable.ic_search, "重新匹配") }
                        TextButton(onClick = { request.match(""); close() },
                            modifier = Modifier.apiHelp(ApiTopic.BILIBILI_LYRICS)) { Text("恢复自动匹配") }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = close, modifier = Modifier.apiHelp(ApiTopic.LYRICS)) { Text("完成") }
        }
    )
}

@Composable
private fun LyricText(
    text: String,
    line: LyricLine,
    active: Boolean,
    usesKaraoke: Boolean,
    clock: State<Long>,
    offset: Int,
    sizeSp: Float,
    fg: Color
) {
    // Fixed font metrics across active/inactive states prevent vertical text reflow when lines switch.
    val style = MaterialTheme.typography.titleMedium.copy(
        fontSize = sizeSp.sp,
        lineHeight = (sizeSp * 1.44f).sp,
        fontWeight = FontWeight.Bold,
        textAlign = TextAlign.Center,
        shadow = if (active) Shadow(color = fg.copy(alpha = 0.28f), blurRadius = 14f) else null
    )
    val timed = usesKaraoke && remember(text, line.words) { line.words.joinToString("") { it.text } == text }

    // Keep shaping, wrapping and accessibility in Text. Only the draw pass reads the frame clock.
    val layout = remember(text) { mutableStateOf<TextLayoutResult?>(null) }
    Text(
        text = text,
        style = style,
        color = fg,
        onTextLayout = { layout.value = it },
        modifier = if (!timed) Modifier else Modifier
            .graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }
            .drawWithCache {
                val runs = layout.value?.let { karaokeRuns(it, line.words) }.orEmpty()
                val sweep = KaraokeSweep.create(runs)
                val mask = if (sweep == null) Path() else null
                val dim = Color.Black.copy(alpha = 0.62f)
                onDrawWithContent {
                    drawContent()
                    if (runs.isNotEmpty()) {
                        val time = clock.value + offset
                        if (sweep != null) {
                            val left = sweep.edgeAt(time)
                            val end = runs.last().bounds
                            if (left < end.right) drawRect(dim, Offset(left, end.top),
                                Size(end.right - left, end.height), blendMode = BlendMode.DstOut)
                            return@onDrawWithContent
                        }
                        if (mask == null) return@onDrawWithContent
                        mask.reset()
                        var masked = false
                        for (i in runs.indices) {
                            val run = runs[i]
                            if (time >= run.word.end) continue
                            val bounds = run.bounds
                            val elapsed = (time - run.word.start).toFloat()
                            val duration = (run.word.end - run.word.start).coerceAtLeast(1L)
                            val sung = elapsed / duration * run.totalWidth - run.prefixWidth
                            if (sung >= bounds.width) continue
                            masked = true
                            mask.addRect(when {
                                sung <= 0f -> bounds
                                run.rtl -> Rect(bounds.left, bounds.top, bounds.right - sung, bounds.bottom)
                                else -> Rect(bounds.left + sung, bounds.top, bounds.right, bounds.bottom)
                            })
                        }
                        if (masked) drawPath(mask, dim, blendMode = BlendMode.DstOut)
                    }
                }
            }
            .graphicsLayer()
    )
}

// A timed word may wrap or change direction. Divide its duration by the measured
// widths of its visual runs, retaining the original word's pauses and overlaps.
private data class KaraokeRun(
    val word: LyricWord,
    val bounds: Rect,
    val rtl: Boolean,
    val prefixWidth: Float,
    val totalWidth: Float
)

private fun karaokeRuns(layout: TextLayoutResult, words: List<LyricWord>): List<KaraokeRun> {
    val result = ArrayList<KaraokeRun>(words.size)
    var offset = 0
    for (word in words) {
        val first = result.size
        var width = 0f
        val end = offset + word.text.length
        while (offset < end) {
            val lineIndex = layout.getLineForOffset(offset)
            val direction = layout.getBidiRunDirection(offset)
            val lineEnd = minOf(end, layout.getLineEnd(lineIndex))
            var left = Float.POSITIVE_INFINITY
            var right = Float.NEGATIVE_INFINITY
            do {
                val box = layout.getBoundingBox(offset)
                left = minOf(left, box.left)
                right = maxOf(right, box.right)
                offset++
            } while (offset < lineEnd && layout.getBidiRunDirection(offset) == direction)
            if (right <= left) continue
            val bounds = Rect(left, layout.getLineTop(lineIndex), right, layout.getLineBottom(lineIndex))
            result.add(KaraokeRun(word, bounds, direction == ResolvedTextDirection.Rtl, width, 0f))
            width += bounds.width
        }
        for (i in first until result.size) result[i] = result[i].copy(totalWidth = width)
    }
    return result
}

/** A single moving edge for a contiguous LTR line. Wrapped, bidirectional and
 * overlapping timings keep the independent masks above. No mutable cursor on seek. */
private class KaraokeSweep(private val runs: List<KaraokeRun>) {
    companion object {
        fun create(runs: List<KaraokeRun>): KaraokeSweep? {
            if (runs.isEmpty()) return null
            for (i in runs.indices) {
                val run = runs[i]
                if (run.rtl || run.bounds.top != runs.first().bounds.top) return null
                if (i > 0) {
                    val prev = runs[i - 1]
                    if (prev.word.end > run.word.start ||
                        kotlin.math.abs(prev.bounds.right - run.bounds.left) > 1f) return null
                }
            }
            return KaraokeSweep(runs)
        }
    }

    fun edgeAt(time: Long): Float {
        var low = 0
        var high = runs.size
        while (low < high) {
            val mid = (low + high) ushr 1
            if (runs[mid].word.end <= time) low = mid + 1 else high = mid
        }
        if (low == runs.size) return runs.last().bounds.right
        val run = runs[low]
        val duration = (run.word.end - run.word.start).coerceAtLeast(1L)
        val elapsed = (time - run.word.start).coerceIn(0L, duration)
        return run.bounds.left + run.bounds.width * (elapsed.toFloat() / duration)
    }
}
