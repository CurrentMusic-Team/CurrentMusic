package com.rcst20.currentmusic.engine

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import java.text.Collator
import java.util.Locale

internal enum class PlaylistViewOrder(val label: String) {
    ORIGINAL("原曲序"), REVERSE("倒序"), TITLE("歌名"), ARTIST("歌手")
}

/** Display-only filtering and ordering; the loaded page keeps its original sequence. */
internal fun presentPlaylist(rows: List<Track>, query: String, order: PlaylistViewOrder): List<Track> {
    val matching = if (query.isBlank()) rows else rows.filter {
        it.title.contains(query.trim(), ignoreCase = true) || it.artist.contains(query.trim(), ignoreCase = true)
    }
    val collation = Collator.getInstance(Locale.CHINA)
    return when (order) {
        PlaylistViewOrder.ORIGINAL -> matching
        PlaylistViewOrder.REVERSE -> matching.asReversed()
        PlaylistViewOrder.TITLE -> matching.sortedWith { a, b -> collation.compare(a.title, b.title) }
        PlaylistViewOrder.ARTIST -> matching.sortedWith { a, b -> collation.compare(a.artist, b.artist) }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun PlaylistViewControls(
    query: String, changeQuery: (String) -> Unit, order: PlaylistViewOrder,
    changeOrder: (PlaylistViewOrder) -> Unit, count: Int, complete: Boolean
) {
    Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        OutlinedTextField(query, changeQuery, label = { Text("筛选已加载曲目 · $count 首") }, singleLine = true,
            modifier = Modifier.fillMaxWidth())
        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            PlaylistViewOrder.entries.forEach { option ->
                FilterChip(order == option, { changeOrder(option) }, { Text(option.label) })
            }
        }
        Text(if (complete) "显示排序仅影响此页，歌单原曲序保留" else "筛选与显示排序仅针对已加载曲目，可继续加载更多",
            style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@Composable
internal fun PlaylistSongRow(track: Track, number: Int, active: Boolean, play: () -> Unit, actions: ((Track) -> Unit)?) {
    Row(
        Modifier.fillMaxWidth().background(
            if (active) MaterialTheme.colorScheme.primary.copy(alpha = 0.08f) else Color.Transparent
        ),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(if (active) "♪" else "$number", Modifier.width(34.dp).padding(start = 12.dp),
            style = MaterialTheme.typography.labelMedium,
            color = if (active) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant)
        Box(Modifier.weight(1f)) { TrackRow(track, play, actions) }
    }
}
