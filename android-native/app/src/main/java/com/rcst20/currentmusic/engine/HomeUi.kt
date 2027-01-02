package com.rcst20.currentmusic.engine

import androidx.compose.foundation.background
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun HomePage(
    provider: Provider, user: User?, model: EngineViewModel, search: () -> Unit,
    open: (CatalogEntry) -> Unit, library: () -> Unit, discover: () -> Unit, actions: (Track) -> Unit
) {
    var retry by remember(provider) { mutableIntStateOf(0) }
    var refreshing by remember { mutableStateOf(false) }
    val hasFeed = provider == Provider.NETEASE || provider == Provider.KUGOU || provider == Provider.QQ
    val feed = if (hasFeed) Load(provider to user?.id, retry) { model.home(provider) } else null
    LaunchedEffect(feed?.pending) {
        if (refreshing && feed?.pending == false) refreshing = false
    }
    val pagePad = enginePagePadding()
    PullToRefreshBox(
        isRefreshing = refreshing,
        onRefresh = {
            if (hasFeed) {
                refreshing = true
                retry++
            }
        },
        modifier = Modifier.fillMaxSize()
    ) {
        LazyColumn(
            Modifier.fillMaxSize(),
            contentPadding = shellContentPadding(extraTop = 6.dp, extraBottom = 24.dp)
        ) {
            item {
                Column(
                    Modifier.fillMaxWidth().padding(horizontal = pagePad, vertical = 4.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    val searchInteraction = remember { MutableInteractionSource() }
                    Surface(
                        onClick = search,
                        interactionSource = searchInteraction,
                        shape = CircleShape,
                        color = MaterialTheme.colorScheme.surfaceContainerLow,
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = EngineSpacing.MinTouchTarget)
                            .engineFocusRing(CircleShape)
                            .enginePressScale(searchInteraction, 0.985f)
                            .apiHelp(ApiTopic.platform(provider))
                    ) {
                        Row(
                            Modifier.padding(horizontal = 18.dp, vertical = 14.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            Icon(painterResource(R.drawable.ic_search), null, Modifier.size(19.dp), tint = MaterialTheme.colorScheme.primary)
                            Text(
                                when (provider) {
                                    Provider.BILIBILI -> "搜索歌曲、MV 或粘贴 BV 号"
                                    Provider.YTMUSIC -> "搜索歌曲、歌手或粘贴 YouTube 链接"
                                    else -> "搜索${provider.label}歌曲、歌手或歌单"
                                },
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.weight(1f),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Icon(painterResource(R.drawable.ic_chevron), null, Modifier.size(16.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                }
            }
            item {
                Spacer(Modifier.height(4.dp))
                GlobalSourceSwitcher(provider, model::provider)
            }
            item {
                Row(
                    Modifier.fillMaxWidth().padding(horizontal = pagePad, vertical = 12.dp),
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    HomeShortcut("我的歌单", "收藏与云端曲库", R.drawable.ic_library, ApiTopic.LIBRARY, Modifier.weight(1f), library)
                    HomeShortcut("发现音乐", "热搜与排行榜", R.drawable.ic_chart, ApiTopic.platform(provider), Modifier.weight(1f), discover)
                }
            }
            if (provider == Provider.BILIBILI || provider == Provider.YTMUSIC) {
                item { SourceHeroCard(provider, search) }
            }
            if (feed != null) {
                if (feed.pending && feed.data == null) item { HomeFeedSkeleton(pagePad) }
                feed.error?.let { message ->
                    item {
                        Column(Modifier.padding(pagePad)) {
                            Status(message, true)
                            TextButton(onClick = { retry++ }, modifier = Modifier.apiHelp(ApiTopic.platform(provider))) {
                                ActionLabel(R.drawable.ic_refresh, "重新加载")
                            }
                        }
                    }
                }
                feed.data?.let { data ->
                    data.playlists.firstOrNull()?.let { featured -> item { HomeFeature(featured, open) } }
                    if (data.daily.isNotEmpty()) {
                        item { HomeSectionHeader("每日推荐", "${data.daily.size} 首", data.daily, model) }
                        item { HomeTrackShelf(data.daily, model, actions) }
                    }
                    if (data.forYou.isNotEmpty()) {
                        item { HomeSectionHeader(if (provider == Provider.KUGOU || provider == Provider.QQ) "新歌推荐" else "猜你喜欢", "${data.forYou.size} 首", data.forYou, model) }
                        items(data.forYou.take(5).distinctBy { it.key }, key = { "pick:${it.key}" }) { track ->
                            TrackRow(track, { model.chooseFrom(track, data.forYou) }, actions)
                        }
                    }
                    if (data.recent.isNotEmpty()) {
                        item { HomeSectionHeader("最近播放", "${data.recent.size} 首", data.recent, model) }
                        item { HomeTrackShelf(data.recent, model, actions) }
                    }
                    if (data.playlists.size > 1) {
                        item { SectionTitle("更多推荐歌单") }
                        item { CatalogShelf(data.playlists.drop(1), open) }
                    }
                    if (data.daily.isEmpty() && data.forYou.isEmpty() && data.recent.isEmpty() && data.playlists.isEmpty()) item {
                        Column(Modifier.padding(pagePad), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Text("今日推荐暂不可用", style = MaterialTheme.typography.titleMedium)
                            Text("试试搜索或切换全局音源。", color = MaterialTheme.colorScheme.onSurfaceVariant)
                            TextButton(onClick = { retry++ }, modifier = Modifier.apiHelp(ApiTopic.platform(provider))) {
                                ActionLabel(R.drawable.ic_refresh, "刷新推荐")
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun HomeFeedSkeleton(pagePad: androidx.compose.ui.unit.Dp) {
    val fill = MaterialTheme.colorScheme.surfaceContainer.copy(alpha = 0.72f)
    Column(Modifier.fillMaxWidth().padding(horizontal = pagePad, vertical = 8.dp), verticalArrangement = Arrangement.spacedBy(20.dp)) {
        Box(Modifier.fillMaxWidth().height(136.dp).clip(RoundedCornerShape(22.dp)).background(fill))
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Box(Modifier.width(120.dp).height(18.dp).clip(RoundedCornerShape(6.dp)).background(fill))
            Row(horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                repeat(3) {
                    Column(Modifier.width(136.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Box(Modifier.size(136.dp).clip(RoundedCornerShape(16.dp)).background(fill))
                        Box(Modifier.fillMaxWidth(.8f).height(12.dp).clip(RoundedCornerShape(6.dp)).background(fill))
                        Box(Modifier.fillMaxWidth(.5f).height(10.dp).clip(RoundedCornerShape(5.dp)).background(fill))
                    }
                }
            }
        }
    }
}

@Composable
private fun SourceHeroCard(provider: Provider, search: () -> Unit) {
    val description = when (provider) {
        Provider.BILIBILI -> "支持关键词、BV 号与哔哩哔哩视频链接搜索，支持高音质与杜比音源，并可通过 LDDC 复核匹配逐字歌词。"
        Provider.YTMUSIC -> "覆盖 YouTube Music 单曲、歌手、专辑与公开歌单，支持粘贴 YouTube / YT Music 链接直达与同步/纯文本歌词。"
        else -> provider.capabilityTag
    }
    GlassPanel(Modifier.fillMaxWidth().padding(horizontal = enginePagePadding(), vertical = 8.dp), shape = RoundedCornerShape(22.dp)) {
        Column(Modifier.fillMaxWidth().padding(18.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Surface(shape = CircleShape, color = provider.accentColor.copy(alpha = 0.16f)) {
                    Icon(
                        painterResource(provider.iconRes),
                        contentDescription = null,
                        modifier = Modifier.padding(10.dp).size(20.dp),
                        tint = provider.accentColor
                    )
                }
                Column(Modifier.weight(1f)) {
                    Text(provider.label, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                    Text("搜索驱动音源", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
            Text(description, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Button(
                onClick = search,
                shape = CircleShape,
                modifier = Modifier.apiHelp(ApiTopic.platform(provider))
            ) {
                ActionLabel(R.drawable.ic_search, "搜索${provider.label}")
            }
        }
    }
}

@Composable
private fun HomeShortcut(title: String, subtitle: String, icon: Int, topic: ApiTopic, modifier: Modifier, click: () -> Unit) {
    val interaction = remember { MutableInteractionSource() }
    val shape = RoundedCornerShape(18.dp)
    Column(
        modifier
            .engineFocusRing(shape)
            .enginePressScale(interaction, 0.975f)
            .glassCard(shape)
            .helpClickable(topic, onClick = click)
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        Surface(shape = CircleShape, color = MaterialTheme.colorScheme.primary.copy(alpha = 0.14f)) {
            Icon(painterResource(icon), null, Modifier.padding(8.dp).size(18.dp), tint = MaterialTheme.colorScheme.primary)
        }
        Text(title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
        Text(subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@Composable
private fun HomeFeature(entry: CatalogEntry, open: (CatalogEntry) -> Unit) {
    GlassPanel(Modifier.fillMaxWidth().padding(horizontal = enginePagePadding(), vertical = 8.dp), artwork = entry.artwork, shape = RoundedCornerShape(22.dp)) {
        Row(
            Modifier.fillMaxWidth().helpClickable(ApiTopic.platform(entry.provider)) { open(entry) }.padding(18.dp),
            horizontalArrangement = Arrangement.spacedBy(16.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Cover(entry.artwork, 108.dp, Modifier.shadow(10.dp, RoundedCornerShape(16.dp), ambientColor = Color.Black.copy(alpha = 0.3f)))
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("为你精选 · 歌单", style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.SemiBold, color = MaterialTheme.colorScheme.primary)
                Text(entry.name, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold, maxLines = 3, overflow = TextOverflow.Ellipsis)
                ActionLabel(R.drawable.ic_chevron, "探索歌单")
            }
        }
    }
}

@Composable
private fun HomeSectionHeader(title: String, subtitle: String, tracks: List<Track>, model: EngineViewModel) {
    val pagePad = enginePagePadding()
    Row(
        Modifier.fillMaxWidth().padding(start = pagePad, end = pagePad - 8.dp, top = 22.dp, bottom = 12.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
            Text(subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        FilledTonalIconButton(
            onClick = { model.chooseFrom(tracks.first(), tracks) },
            shape = CircleShape,
            modifier = Modifier.size(EngineSpacing.MinTouchTarget).apiHelp(ApiTopic.PLAYBACK)
        ) {
            Icon(painterResource(R.drawable.ic_play), "播放全部$title")
        }
    }
}

@Composable
private fun HomeTrackShelf(tracks: List<Track>, model: EngineViewModel, actions: (Track) -> Unit) {
    val pagePad = enginePagePadding()
    LazyRow(contentPadding = PaddingValues(horizontal = pagePad), horizontalArrangement = Arrangement.spacedBy(14.dp)) {
        items(tracks.take(16).distinctBy { it.key }, key = { it.key }) { track ->
            Column(Modifier.width(156.dp)) {
                Box(Modifier.helpClickable(ApiTopic.PLAYBACK) { model.chooseFrom(track, tracks) }) {
                    Cover(track.artwork, 156.dp, Modifier.shadow(8.dp, RoundedCornerShape(16.dp), ambientColor = Color.Black.copy(alpha = 0.28f)))
                    Box(
                        Modifier
                            .align(Alignment.BottomEnd)
                            .padding(8.dp)
                            .size(34.dp)
                            .clip(CircleShape)
                            .background(Color.Black.copy(alpha = 0.58f)),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(painterResource(R.drawable.ic_play), null, Modifier.size(16.dp), tint = Color.White)
                    }
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f).helpClickable(ApiTopic.PLAYBACK) { model.chooseFrom(track, tracks) }.padding(top = 8.dp)) {
                        Text(track.title, maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                        Text(
                            track.artist.ifBlank { track.provider.label },
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    IconButton(
                        onClick = { actions(track) },
                        modifier = Modifier.size(EngineSpacing.MinTouchTarget).apiHelp(ApiTopic.PLAYBACK)
                    ) {
                        Icon(painterResource(R.drawable.ic_more), "${track.title}的曲目操作", Modifier.size(18.dp))
                    }
                }
            }
        }
    }
}
