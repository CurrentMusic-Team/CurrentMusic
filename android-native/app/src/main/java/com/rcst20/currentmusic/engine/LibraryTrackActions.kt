package com.rcst20.currentmusic.engine

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun TrackActions(track: Track, model: EngineViewModel, favoriteSource: String, dismiss: () -> Unit) {
    val context = LocalContext.current
    val account by model.account.collectAsStateWithLifecycle()
    val client = remember(account.revision) { model.libraryClient() }
    var choosing by remember { mutableStateOf(false) }
    var target by remember { mutableStateOf("aggregate") }
    var source by remember { mutableStateOf(favoriteSource) }
    var favorite by remember { mutableStateOf<FavoriteSelection?>(null) }
    var favoriteError by remember { mutableStateOf<ApiError?>(null) }
    var retry by remember { mutableIntStateOf(0) }
    val supportsFavorite = track.provider in listOf(Provider.NETEASE, Provider.KUGOU)
    val platform = if (track.provider == Provider.KUGOU) Provider.KUGOU else Provider.NETEASE
    val action = rememberLibraryMutation()
    LaunchedEffect(client, track.key, source, retry) {
        favorite = null; favoriteError = null
        if (supportsFavorite && !choosing) {
            try { favorite = client.favorite(track, source) }
            catch (error: ApiError) { favoriteError = error }
        }
    }
    val lists = if (choosing) libraryPages(listOf(client, platform, target), CloudPlaylist::id) {
        client.playlists(platform, target, it)
    } else null
    AlertDialog(onDismissRequest = { if (!action.busy) dismiss() }, title = { Text(track.title, maxLines = 2) }, text = {
        Column(Modifier.heightIn(max = 460.dp).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            if (!choosing) {
                TextButton(onClick = { model.enqueueTrack(track, next = true); dismiss() }, modifier = Modifier.apiHelp(ApiTopic.QUEUE)) {
                    ActionLabel(R.drawable.ic_next, "下一首播放")
                }
                TextButton(onClick = { model.enqueueTrack(track); dismiss() }, modifier = Modifier.apiHelp(ApiTopic.QUEUE)) {
                    ActionLabel(R.drawable.ic_add, "加入播放队列")
                }
                if (supportsFavorite) {
                    Text("本次收藏来源", style = MaterialTheme.typography.labelMedium)
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        listOf("auto" to "账号默认", "aggregate" to "流声聚合", "native" to "平台收藏").forEach { (value, label) ->
                            FilterChip(source == value, { source = value; action.reset() }, { Text(label) }, enabled = !action.busy,
                                modifier = Modifier.apiHelp(ApiTopic.FAVORITES))
                        }
                    }
                    val current = favorite
                    when {
                        current != null -> {
                            Text("${if (current.source == "native") "平台收藏" else "流声聚合"} · ${if (current.selected) "已喜欢" else "未喜欢"}",
                                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            TextButton(onClick = { action.run { client.setFavorite(track, current); dismiss(); null } },
                                enabled = current.writable && !action.busy, modifier = Modifier.apiHelp(ApiTopic.FAVORITES)) {
                                ActionLabel(if (current.selected) R.drawable.ic_clear else R.drawable.ic_heart,
                                    if (current.selected) "移出我喜欢" else "加入我喜欢")
                            }
                            if (!current.writable) Text("当前来源只读，可切换到流声聚合收藏。", style = MaterialTheme.typography.bodySmall)
                        }
                        favoriteError != null -> {
                            Status(favoriteError?.message ?: "红心状态读取失败", true)
                            TextButton(onClick = { retry++ }, modifier = Modifier.apiHelp(ApiTopic.FAVORITES)) { Text("重新读取红心状态") }
                        }
                        else -> CircularProgressIndicator(Modifier.size(20.dp))
                    }
                }
                if (track.provider in listOf(Provider.NETEASE, Provider.KUGOU, Provider.QQ)) TextButton(onClick = { choosing = true; action.reset() },
                    enabled = !action.busy, modifier = Modifier.apiHelp(ApiTopic.ADD_TRACK)) { ActionLabel(R.drawable.ic_add, "添加到歌单") }
                TextButton(onClick = { context.openApiDocs(ApiTopic.PLAYBACK) }, modifier = Modifier.apiHelp(ApiTopic.PLAYBACK)) {
                    ActionLabel(R.drawable.ic_book, "如何调用它？")
                }
            } else {
                Text("选择可编辑歌单", style = MaterialTheme.typography.titleSmall)
                if (supportsFavorite) FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf("aggregate" to "流声聚合", "native" to "本平台歌单").forEach { (value, label) ->
                        FilterChip(target == value, { target = value; action.reset() }, { Text(label) }, enabled = !action.busy,
                            modifier = Modifier.apiHelp(ApiTopic.ADD_TRACK))
                    }
                }
                if (track.provider == Provider.QQ) Text("QQ 音乐曲目可加入流声聚合歌单。", style = MaterialTheme.typography.bodySmall)
                lists?.let { pages ->
                    LazyColumn(Modifier.heightIn(max = 250.dp)) {
                        items(pages.rows.filter { it.canEdit }, key = { it.id }) { playlist ->
                            TextButton(onClick = { action.run { client.add(playlist, track); dismiss(); null } },
                                enabled = !action.busy && !action.conflict && !pages.busy, modifier = Modifier.apiHelp(ApiTopic.ADD_TRACK)) {
                                Icon(painterResource(R.drawable.ic_library), null, Modifier.padding(end = 8.dp).size(18.dp))
                                Text(playlist.name)
                            }
                        }
                        item { LibraryFeedback(pages, "当前来源没有歌单", ApiTopic.ADD_TRACK) }
                        if (!pages.busy && pages.rows.isNotEmpty() && pages.rows.none { it.canEdit }) item {
                            Text("此页歌单只读；可继续加载或选择流声聚合来源。", style = MaterialTheme.typography.bodySmall)
                        }
                    }
                }
                TextButton(onClick = { choosing = false; retry++; action.reset() }, enabled = !action.busy,
                    modifier = Modifier.apiHelp(ApiTopic.ADD_TRACK)) { Text("返回曲目操作") }
            }
            LibraryMutationMessage(action) { action.reset(); retry++; lists?.refresh() }
        }
    }, confirmButton = { TextButton(onClick = dismiss, enabled = !action.busy) { Text("关闭") } })
}
