package com.rcst20.currentmusic.engine

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp

internal data class DiscoverySection(val tracks: List<Track> = emptyList(), val entries: List<CatalogEntry> = emptyList())
internal fun discoverySections(provider: Provider): List<Pair<String, String>> = when (provider) {
    Provider.NETEASE -> listOf("banner" to "精选推荐", "new" to "推荐新歌", "playlists" to "推荐歌单",
        "charts" to "排行榜", "styles" to "曲风分类", "premium" to "精品歌单", "albums" to "新碟上架", "artists" to "热门歌手")
    Provider.KUGOU -> listOf("new" to "推荐新歌", "playlists" to "推荐歌单", "charts" to "排行榜", "artists" to "热门歌手")
    Provider.QQ -> listOf("new" to "推荐新歌", "playlists" to "推荐歌单", "charts" to "排行榜")
    else -> emptyList()
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun DiscoveryShelf(provider: Provider, section: String, title: String, model: EngineViewModel, open: (CatalogEntry) -> Unit) {
    var retry by remember(provider, section) { mutableIntStateOf(0) }
    val result = Load(provider to section, retry) { model.discoverSection(provider, section) }
    Column(Modifier.fillMaxWidth().padding(vertical = 10.dp)) {
        Row(Modifier.fillMaxWidth().padding(horizontal = 20.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(title, style = MaterialTheme.typography.titleLarge, modifier = Modifier.weight(1f))
            result.data?.tracks?.takeIf { it.isNotEmpty() }?.let { tracks ->
                TextButton(onClick = { model.chooseFrom(tracks.first(), tracks) }) { Text("播放全部") }
            }
        }
        when {
            result.pending -> LinearProgressIndicator(Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 12.dp))
            result.error != null -> Column(Modifier.padding(horizontal = 20.dp)) {
                Text(result.error, style = MaterialTheme.typography.bodySmall)
                TextButton(onClick = { retry++ }) { Text("重新加载") }
            }
            result.data?.tracks?.isNotEmpty() == true -> {
                val tracks = result.data.tracks
                LazyRow(contentPadding = PaddingValues(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    items(tracks, key = Track::key) { track ->
                        Column(Modifier.width(148.dp).engineFocusRing(RoundedCornerShape(18.dp))
                            .clip(RoundedCornerShape(18.dp)).clickable { model.chooseFrom(track, tracks) }.padding(4.dp)) {
                            Cover(track.artwork, 140.dp)
                            Text(track.title, maxLines = 2, minLines = 2, overflow = TextOverflow.Ellipsis,
                                style = MaterialTheme.typography.titleSmall, modifier = Modifier.padding(top = 8.dp))
                            Text(track.artist, maxLines = 1, overflow = TextOverflow.Ellipsis,
                                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                }
            }
            result.data?.entries?.isNotEmpty() == true -> {
                val entries = result.data.entries
                if (section == "styles") FlowRow(Modifier.fillMaxWidth().padding(horizontal = 20.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    entries.forEach { entry -> FilterChip(false, { open(entry) }, { Text(entry.name) }) }
                } else BoxWithConstraints {
                    if (maxWidth >= 680.dp && section != "banner") {
                        val columns = (maxWidth / 168.dp).toInt().coerceIn(3, 6)
                        Column(Modifier.padding(horizontal = 16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                            entries.take(12).chunked(columns).forEach { row ->
                                Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                                    row.forEach { entry -> DiscoveryCard(entry, Modifier.weight(1f), open) }
                                    repeat(columns - row.size) { Spacer(Modifier.weight(1f)) }
                                }
                            }
                        }
                    } else LazyRow(contentPadding = PaddingValues(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        items(entries, key = { "${it.category}:${it.id}" }) { entry ->
                            DiscoveryCard(entry, Modifier.width(if (section == "banner") 280.dp else 148.dp), open, wide = section == "banner")
                        }
                    }
                }
            }
            else -> Text("暂无内容", Modifier.padding(horizontal = 20.dp), style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

@Composable
private fun DiscoveryCard(entry: CatalogEntry, modifier: Modifier, open: (CatalogEntry) -> Unit, wide: Boolean = false) {
    Column(modifier.engineFocusRing(RoundedCornerShape(18.dp)).clip(RoundedCornerShape(18.dp))
        .clickable { open(entry) }.padding(4.dp)) {
        BoxWithConstraints(Modifier.fillMaxWidth()) {
            val size = maxWidth
            Box(Modifier.fillMaxWidth().height(if (wide) size / 2.4f else size).clip(RoundedCornerShape(16.dp))) {
                Cover(entry.artwork, size, Modifier.align(Alignment.Center))
            }
        }
        Text(entry.name, style = MaterialTheme.typography.titleSmall, maxLines = 2, minLines = 2,
            overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 8.dp))
        if (entry.description.isNotBlank()) Text(entry.description, style = MaterialTheme.typography.bodySmall,
            maxLines = 1, overflow = TextOverflow.Ellipsis, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}
