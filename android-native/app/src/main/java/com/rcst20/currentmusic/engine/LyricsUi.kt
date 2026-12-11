package com.rcst20.currentmusic.engine

import android.content.Context
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.interaction.DragInteraction
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/** Lyrics are normalized in start-time order. Equal starts select the last line. */
private fun activeLyricIndex(lines: List<LyricLine>, time: Long): Int {
    var low = 0
    var high = lines.size
    while (low < high) {
        val middle = (low + high) ushr 1
        if (lines[middle].start <= time) low = middle + 1 else high = middle
    }
    return low - 1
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

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun LyricPage(track: Track, clock: State<Long>, model: EngineViewModel, request: PlayerLyricRequest,
    result: Loaded<LyricDocument>) {
    val topic = if (track.provider == Provider.BILIBILI) ApiTopic.BILIBILI_LYRICS else ApiTopic.LYRICS
    val offset = request.offset
    val query = request.query
    var options by remember { mutableStateOf(false) }
    var follow by rememberSaveable(track.key) { mutableStateOf(true) }
    val document = result.data
    val lines = document?.lines.orEmpty()
    val current by remember(lines, clock, offset) {
        derivedStateOf { activeLyricIndex(lines, clock.value + offset) }
    }
    val scroll = rememberLazyListState()
    LaunchedEffect(scroll) {
        scroll.interactionSource.interactions.collect { if (it is DragInteraction.Start) follow = false }
    }
    val fg = LocalContentColor.current
    Column(Modifier.fillMaxSize()) {
        Row(Modifier.fillMaxWidth().padding(horizontal = 12.dp), verticalAlignment = Alignment.CenterVertically) {
            val source = remember(document) { document?.sourceLabel() }
            Text(source ?: if (result.pending) "正在读取歌词" else "歌词",
                style = MaterialTheme.typography.labelMedium, maxLines = 2, overflow = TextOverflow.Ellipsis,
                color = fg.copy(alpha = 0.68f), modifier = Modifier.weight(1f))
            if (offset != 0) Surface(
                shape = CircleShape,
                color = fg.copy(alpha = 0.12f),
                modifier = Modifier.padding(horizontal = 4.dp)
            ) {
                Text(
                    "偏移 ${if (offset > 0) "+" else ""}$offset ms",
                    style = MaterialTheme.typography.labelSmall,
                    color = fg.copy(alpha = 0.92f),
                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                )
            }
            TextButton(
                onClick = { follow = !follow },
                enabled = lines.isNotEmpty(),
                colors = ButtonDefaults.textButtonColors(
                    contentColor = fg.copy(alpha = 0.88f),
                    disabledContentColor = fg.copy(alpha = 0.32f)
                ),
                modifier = Modifier.apiHelp(topic)
            ) {
                Text(if (follow) "暂停跟随" else "回到当前")
            }
            IconButton(onClick = { options = true }, modifier = Modifier.apiHelp(topic)) {
                Icon(
                    painterResource(R.drawable.ic_settings),
                    if (offset != 0) "歌词偏移与匹配，当前偏移 $offset 毫秒" else "歌词偏移与匹配",
                    tint = fg.copy(alpha = 0.86f)
                )
            }
        }
        BoxWithConstraints(Modifier.weight(1f).fillMaxWidth()) {
            val inset = if (maxWidth >= 400.dp) 24.dp else 14.dp
            val anchor = with(LocalDensity.current) { (maxHeight * 0.30f).roundToPx() }
            LaunchedEffect(current, follow, anchor, lines) {
                if (follow && current >= 0 && anchor > 0) {
                    if (kotlin.math.abs(scroll.firstVisibleItemIndex - current) > 8) scroll.scrollToItem(current, -anchor)
                    else scroll.animateScrollToItem(current, -anchor)
                }
            }
            LazyColumn(
                Modifier
                    .fillMaxSize()
                    .graphicsLayer(compositingStrategy = CompositingStrategy.Offscreen)
                    .drawWithContent {
                        drawContent()
                        drawRect(
                            brush = Brush.verticalGradient(
                                0f to Color.Transparent,
                                0.08f to Color.Black,
                                0.88f to Color.Black,
                                1f to Color.Transparent
                            ),
                            blendMode = BlendMode.DstIn
                        )
                    },
                state = scroll,
                contentPadding = PaddingValues(start = inset, end = inset, top = 20.dp,
                    bottom = if (lines.isEmpty()) 20.dp else maxHeight * 0.65f),
                verticalArrangement = Arrangement.spacedBy(16.dp)
            ) {
                itemsIndexed(lines, key = { index, line -> "$index:${line.start}" }) { index, line ->
                    val active = index == current
                    val lineAlpha by animateFloatAsState(
                        targetValue = if (active) 1f else 0.40f,
                        animationSpec = tween(260),
                        label = "lyric-alpha"
                    )
                    Column(
                        Modifier
                            .fillMaxWidth()
                            .heightIn(min = 48.dp)
                            .alpha(lineAlpha)
                            .semantics {
                                selected = active
                                if (active) stateDescription = "当前歌词"
                            }
                            .helpClickable(topic, onClickLabel = "跳转到此句") {
                                val now = model.now.value
                                if (now.track?.key == track.key && now.connected && now.knownDuration() > 0 &&
                                    model.seek((line.start - offset).coerceAtLeast(0))) follow = true
                            }
                            .padding(vertical = 6.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        LyricText(line, active, clock, offset, fg)
                        if (line.translation.isNotBlank()) Text(
                            line.translation,
                            style = MaterialTheme.typography.bodyMedium,
                            color = fg.copy(alpha = if (active) 0.78f else 0.56f)
                        )
                        if (line.romanization.isNotBlank()) Text(
                            line.romanization,
                            style = MaterialTheme.typography.bodySmall,
                            color = fg.copy(alpha = if (active) 0.70f else 0.50f)
                        )
                    }
                }
                if (lines.isEmpty()) item {
                    Column(Modifier.fillMaxWidth().padding(vertical = 12.dp), horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        if (result.pending) CircularProgressIndicator(Modifier.size(24.dp), color = fg)
                        else {
                            Text(result.error ?: document?.notice?.takeIf(String::isNotBlank)
                                ?: if (document?.instrumental == true) "这是一首纯音乐" else "暂未取得可用歌词",
                                color = fg.copy(alpha = 0.72f))
                            TextButton(
                                onClick = request::retry,
                                colors = ButtonDefaults.textButtonColors(contentColor = fg),
                                modifier = Modifier.apiHelp(topic)
                            ) { ActionLabel(R.drawable.ic_refresh, "重新读取") }
                            if (track.provider == Provider.BILIBILI) TextButton(
                                onClick = { options = true },
                                colors = ButtonDefaults.textButtonColors(contentColor = fg),
                                modifier = Modifier.apiHelp(topic)
                            ) {
                                ActionLabel(R.drawable.ic_search, "修正歌名与歌手")
                            }
                        }
                    }
                }
            }
        }
    }
    if (options) {
        val fields = remember(query) { query.split('\n', limit = 2) }
        var title by remember(track.key, query) { mutableStateOf(fields[0].ifBlank { track.title }) }
        var artist by remember(track.key, query) { mutableStateOf(fields.getOrElse(1) { "" }.ifBlank { track.artist }) }
        AlertDialog(onDismissRequest = { options = false }, title = { Text("歌词设置") }, text = {
            Column(Modifier.verticalScroll(rememberScrollState()).imePadding(), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text("${if (offset >= 0) "歌词提前" else "歌词延后"} ${kotlin.math.abs(offset)} ms")
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    TextButton(onClick = { request.shift(offset - 500) },
                        modifier = Modifier.apiHelp(ApiTopic.LYRICS)) { Text("−500 ms") }
                    TextButton(onClick = { request.shift(0) }, modifier = Modifier.apiHelp(ApiTopic.LYRICS)) { Text("重置") }
                    TextButton(onClick = { request.shift(offset + 500) },
                        modifier = Modifier.apiHelp(ApiTopic.LYRICS)) { Text("+500 ms") }
                }
                if (track.provider == Provider.BILIBILI) {
                    Text("匹配仅用于歌词，不改变当前音源。请核对现场、翻唱等录音版本。", style = MaterialTheme.typography.bodySmall)
                    OutlinedTextField(title, { title = it.replace('\n', ' ').take(200) }, label = { Text("匹配歌名") }, singleLine = true)
                    OutlinedTextField(artist, { artist = it.replace('\n', ' ').take(100) }, label = { Text("歌手（非上传者）") }, singleLine = true)
                    TextButton(onClick = {
                        request.match(title.trim() + "\n" + artist.trim())
                        options = false
                    }, enabled = title.isNotBlank(), modifier = Modifier.apiHelp(ApiTopic.BILIBILI_LYRICS)) { ActionLabel(R.drawable.ic_search, "重新匹配") }
                    TextButton(onClick = { request.match(""); options = false },
                        modifier = Modifier.apiHelp(ApiTopic.BILIBILI_LYRICS)) { Text("恢复自动匹配") }
                }
                Text("估算逐字轴会明确标注，不作为官方逐字时间。", style = MaterialTheme.typography.bodySmall)
            }
        }, confirmButton = { TextButton(onClick = { options = false }, modifier = Modifier.apiHelp(ApiTopic.LYRICS)) { Text("完成") } })
    }
}

@Composable
private fun LyricText(line: LyricLine, active: Boolean, clock: State<Long>, offset: Int, fg: Color) {
    val style = if (active) MaterialTheme.typography.headlineSmall.copy(fontSize = 23.sp, lineHeight = 31.sp)
    else MaterialTheme.typography.titleMedium.copy(fontSize = 18.sp, lineHeight = 25.sp)
    if (active && line.words.isNotEmpty()) {
        val time = clock.value + offset
        val text = buildAnnotatedString {
            for (word in line.words) {
                val progress = ((time - word.start).toFloat() / (word.end - word.start).coerceAtLeast(1)).coerceIn(0f, 1f)
                withStyle(SpanStyle(color = lerp(fg.copy(alpha = 0.36f), fg, progress))) { append(word.text) }
            }
        }
        Text(text, style = style, fontWeight = FontWeight.Bold)
    } else {
        Text(
            line.text,
            style = style,
            color = fg,
            fontWeight = if (active) FontWeight.Bold else FontWeight.Medium
        )
    }
}
