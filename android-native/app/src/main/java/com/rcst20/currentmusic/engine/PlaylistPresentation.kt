package com.rcst20.currentmusic.engine

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.ui.res.painterResource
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
    var expanded by remember { mutableStateOf(false) }
    Column(Modifier.fillMaxWidth().padding(vertical = 6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            OutlinedTextField(query, changeQuery, placeholder = { Text("歌名或歌手", maxLines = 1) },
                singleLine = true, shape = CircleShape, modifier = Modifier.weight(1f),
                leadingIcon = { Icon(painterResource(R.drawable.ic_search), null) },
                trailingIcon = { if (query.isNotEmpty()) IconButton(onClick = { changeQuery("") }) {
                    Icon(painterResource(R.drawable.ic_clear), "清空搜索")
                } })
            Box {
                TextButton(onClick = { expanded = true }) { Text("${order.label} ▾") }
                DropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
                    PlaylistViewOrder.entries.forEach { option ->
                        DropdownMenuItem(text = { Text(if (option == order) "✓ ${option.label}" else option.label) },
                            onClick = { expanded = false; changeOrder(option) })
                    }
                }
            }
        }
        Text(if (complete) "共 $count 首" else "已载入 $count 首，可继续加载",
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
