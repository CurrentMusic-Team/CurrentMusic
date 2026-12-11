package com.rcst20.currentmusic.engine

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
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

@Composable
internal fun HomePage(provider: Provider, user: User?, model: EngineViewModel, search: () -> Unit,
    open: (CatalogEntry) -> Unit, library: () -> Unit, discover: () -> Unit, actions: (Track) -> Unit) {
    var retry by remember(provider) { mutableIntStateOf(0) }
    val hasFeed = provider == Provider.NETEASE || provider == Provider.KUGOU
    val feed = if (hasFeed) Load(provider to user?.id, retry) { model.home(provider) } else null
    LazyColumn(Modifier.fillMaxSize(), contentPadding = shellContentPadding(extraTop = 6.dp, extraBottom = 24.dp)) {
        item {
            Column(Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 4.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Surface(
                    onClick = search,
                    shape = CircleShape,
                    color = MaterialTheme.colorScheme.surfaceContainerLow,
                    modifier = Modifier.fillMaxWidth().apiHelp(ApiTopic.platform(provider))
                ) {
                    Row(Modifier.padding(horizontal = 18.dp, vertical = 14.dp), verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        Icon(painterResource(R.drawable.ic_search), null, Modifier.size(19.dp), tint = MaterialTheme.colorScheme.primary)
                        Text("搜索歌曲、歌手或歌单", style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.weight(1f))
                        Icon(painterResource(R.drawable.ic_chevron), null, Modifier.size(16.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            }
        }
        item { Spacer(Modifier.height(6.dp)); PlatformTabs(provider, model::provider) }
        item {
            Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                HomeShortcut("我的歌单", "收藏与云端曲库", R.drawable.ic_library, ApiTopic.LIBRARY, Modifier.weight(1f), library)
                HomeShortcut("发现音乐", "热搜与排行榜", R.drawable.ic_chart, ApiTopic.platform(provider), Modifier.weight(1f), discover)
            }
        }
        if (feed != null) {
            if (feed.pending) item { LinearProgressIndicator(Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 12.dp)) }
            feed.error?.let { message -> item {
                Column(Modifier.padding(20.dp)) {
                    Status(message, true)
                    TextButton(onClick = { retry++ }, modifier = Modifier.apiHelp(ApiTopic.platform(provider))) { ActionLabel(R.drawable.ic_refresh, "重新加载") }
                }
            } }
            feed.data?.let { data ->
                data.playlists.firstOrNull()?.let { featured -> item { HomeFeature(featured, open) } }
                if (data.daily.isNotEmpty()) {
                    item { HomeSectionHeader("每日推荐", "${data.daily.size} 首", data.daily, model) }
                    item { HomeTrackShelf(data.daily, model, actions) }
                }
                if (data.forYou.isNotEmpty()) {
                    item { HomeSectionHeader(if (provider == Provider.KUGOU) "新歌推荐" else "猜你喜欢", "${data.forYou.size} 首", data.forYou, model) }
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
                    Column(Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text("今日推荐暂不可用", style = MaterialTheme.typography.titleMedium)
                        Text("试试搜索或切换音乐平台。", color = MaterialTheme.colorScheme.onSurfaceVariant)
                        TextButton(onClick = { retry++ }, modifier = Modifier.apiHelp(ApiTopic.platform(provider))) { ActionLabel(R.drawable.ic_refresh, "刷新推荐") }
                    }
                }
            }
        }
    }
}

@Composable
private fun HomeShortcut(title: String, subtitle: String, icon: Int, topic: ApiTopic, modifier: Modifier, click: () -> Unit) {
    Column(modifier.glassCard(RoundedCornerShape(18.dp)).helpClickable(topic, onClick = click).padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Surface(shape = CircleShape, color = MaterialTheme.colorScheme.primary.copy(alpha = 0.14f)) {
            Icon(painterResource(icon), null, Modifier.padding(8.dp).size(18.dp), tint = MaterialTheme.colorScheme.primary)
        }
        Text(title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
        Text(subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@Composable
private fun HomeFeature(entry: CatalogEntry, open: (CatalogEntry) -> Unit) {
    GlassPanel(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp), artwork = entry.artwork, shape = RoundedCornerShape(22.dp)) {
        Row(Modifier.fillMaxWidth().helpClickable(ApiTopic.platform(entry.provider)) { open(entry) }.padding(18.dp),
            horizontalArrangement = Arrangement.spacedBy(16.dp), verticalAlignment = Alignment.CenterVertically) {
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
    Row(Modifier.fillMaxWidth().padding(start = 20.dp, end = 12.dp, top = 22.dp, bottom = 12.dp),
        verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
            Text(subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        FilledTonalIconButton(onClick = { model.chooseFrom(tracks.first(), tracks) }, shape = CircleShape, modifier = Modifier.apiHelp(ApiTopic.PLAYBACK)) {
            Icon(painterResource(R.drawable.ic_play), "播放全部$title")
        }
    }
}

@Composable
private fun HomeTrackShelf(tracks: List<Track>, model: EngineViewModel, actions: (Track) -> Unit) {
    LazyRow(contentPadding = PaddingValues(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(14.dp)) {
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
                        Text(track.artist.ifBlank { track.provider.label }, maxLines = 1, overflow = TextOverflow.Ellipsis,
                            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    IconButton(onClick = { actions(track) }, modifier = Modifier.size(44.dp).apiHelp(ApiTopic.PLAYBACK)) {
                        Icon(painterResource(R.drawable.ic_more), "${track.title}的曲目操作", Modifier.size(18.dp))
                    }
                }
            }
        }
    }
}
