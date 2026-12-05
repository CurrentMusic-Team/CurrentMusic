package com.rcst20.currentmusic.engine

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.util.Locale

@Composable
internal fun HomePage(provider: Provider, user: User?, model: EngineViewModel, search: () -> Unit,
    open: (CatalogEntry) -> Unit, library: () -> Unit, discover: () -> Unit, actions: (Track) -> Unit) {
    var retry by remember(provider) { mutableIntStateOf(0) }
    val feed = Load(provider to user?.id, retry) { model.home(provider) }
    val date = LocalDate.now().format(DateTimeFormatter.ofPattern("M月d日 EEEE", Locale.CHINESE))
    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = 20.dp)) {
        item {
            Column(Modifier.fillMaxWidth().padding(horizontal = 20.dp).padding(top = 18.dp, bottom = 12.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(date, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Text("今天想听点什么？", style = MaterialTheme.typography.headlineMedium)
                Text(if (user == null) "发现音乐，也发现今天的好心情。" else "${user.name}，让喜欢的音乐陪伴今天。",
                    style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Surface(onClick = search, shape = MaterialTheme.shapes.extraLarge,
                    color = MaterialTheme.colorScheme.surfaceContainerLow,
                    modifier = Modifier.fillMaxWidth().padding(top = 8.dp).apiHelp(ApiTopic.platform(provider))) {
                    Row(Modifier.padding(horizontal = 18.dp, vertical = 16.dp), verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        Icon(painterResource(R.drawable.ic_search), null, tint = MaterialTheme.colorScheme.primary)
                        Text("搜索歌曲、歌手或歌单", style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.weight(1f))
                        Icon(painterResource(R.drawable.ic_chevron), null, Modifier.size(16.dp))
                    }
                }
            }
        }
        item { PlatformTabs(provider, model::provider) }
        item {
            Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 10.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                HomeShortcut("我的歌单", "收藏与云端曲库", R.drawable.ic_library, ApiTopic.LIBRARY, Modifier.weight(1f), library)
                HomeShortcut("发现音乐", "热搜与排行榜", R.drawable.ic_chart, ApiTopic.platform(provider), Modifier.weight(1f), discover)
            }
        }
        if (provider == Provider.QQ || provider == Provider.BILIBILI) {
            item {
                GlassPanel(Modifier.fillMaxWidth().padding(16.dp)) {
                    Column(Modifier.padding(24.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        Icon(painterResource(R.drawable.ic_music), null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(32.dp))
                        Text("探索${provider.label}", style = MaterialTheme.typography.titleLarge)
                        Text("搜索喜欢的作品，选择音质后开始播放。", color = MaterialTheme.colorScheme.onSurfaceVariant)
                        Button(onClick = search, modifier = Modifier.apiHelp(ApiTopic.platform(provider))) { ActionLabel(R.drawable.ic_search, "开始搜索") }
                    }
                }
            }
        } else {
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
                    item { HomeSectionHeader("每日推荐", "${data.daily.size} 首，为今天挑选", data.daily, model) }
                    item { HomeTrackShelf(data.daily, model, actions) }
                }
                if (data.forYou.isNotEmpty()) {
                    item { HomeSectionHeader(if (provider == Provider.KUGOU) "新歌推荐" else "猜你喜欢", "下一首，也许正合心意", data.forYou, model) }
                    items(data.forYou.take(5).distinctBy { it.key }, key = { "pick:${it.key}" }) { track ->
                        TrackRow(track, { model.chooseFrom(track, data.forYou) }, actions)
                    }
                }
                if (data.recent.isNotEmpty()) {
                    item { HomeSectionHeader("最近播放", "让好音乐再次响起", data.recent, model) }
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
    Column(modifier.glassCard().helpClickable(topic, click).padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Icon(painterResource(icon), null, tint = MaterialTheme.colorScheme.primary)
        Text(title, style = MaterialTheme.typography.titleMedium)
        Text(subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@Composable
private fun HomeFeature(entry: CatalogEntry, open: (CatalogEntry) -> Unit) {
    GlassPanel(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp), artwork = entry.artwork) {
        Row(Modifier.fillMaxWidth().helpClickable(ApiTopic.platform(entry.provider)) { open(entry) }.padding(18.dp),
            horizontalArrangement = Arrangement.spacedBy(16.dp), verticalAlignment = Alignment.CenterVertically) {
            Cover(entry.artwork, 104.dp)
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("为你精选 · 歌单", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.primary)
                Text(entry.name, style = MaterialTheme.typography.titleLarge, maxLines = 3, overflow = TextOverflow.Ellipsis)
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
            Text(title, style = MaterialTheme.typography.titleLarge)
            Text(subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        FilledTonalIconButton(onClick = { model.chooseFrom(tracks.first(), tracks) }, modifier = Modifier.apiHelp(ApiTopic.PLAYBACK)) {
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
                    Cover(track.artwork, 156.dp)
                    Surface(shape = androidx.compose.foundation.shape.CircleShape,
                        color = MaterialTheme.colorScheme.surface.copy(alpha = 0.9f), modifier = Modifier.align(Alignment.BottomEnd).padding(8.dp)) {
                        Icon(painterResource(R.drawable.ic_play), null, Modifier.padding(8.dp).size(18.dp), tint = MaterialTheme.colorScheme.primary)
                    }
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f).helpClickable(ApiTopic.PLAYBACK) { model.chooseFrom(track, tracks) }.padding(top = 8.dp)) {
                        Text(track.title, maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.titleSmall)
                        Text(track.artist.ifBlank { track.provider.label }, maxLines = 1, overflow = TextOverflow.Ellipsis,
                            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    IconButton(onClick = { actions(track) }, modifier = Modifier.size(48.dp).apiHelp(ApiTopic.PLAYBACK)) {
                        Icon(painterResource(R.drawable.ic_more), "${track.title}的曲目操作", Modifier.size(18.dp))
                    }
                }
            }
        }
    }
}
