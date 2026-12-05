package com.rcst20.currentmusic.engine

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch

internal class LibraryMutation(private val scope: CoroutineScope) {
    var busy by mutableStateOf(false); private set
    var failure by mutableStateOf<ApiError?>(null); private set
    var message by mutableStateOf<String?>(null); private set
    val conflict: Boolean get() = failure?.code == "revision_conflict"
    fun reset() { if (!busy) { failure = null; message = null } }
    fun run(operation: suspend () -> String?) {
        if (busy || conflict) return
        busy = true; failure = null; message = null
        scope.launch {
            try { message = operation() }
            catch (error: CancellationException) { throw error }
            catch (error: ApiError) { failure = error }
            catch (_: Exception) { failure = ApiError(0, "operation", null, "操作未确认，请刷新检查结果") }
            finally { busy = false }
        }
    }
}

@Composable internal fun rememberLibraryMutation(): LibraryMutation {
    val scope = rememberCoroutineScope()
    return remember(scope) { LibraryMutation(scope) }
}

@Composable internal fun LibraryMutationMessage(action: LibraryMutation, refresh: (() -> Unit)? = null) {
    if (action.busy) LinearProgressIndicator(Modifier.fillMaxWidth())
    action.message?.let { Status(it) }
    action.failure?.let { failure ->
        Status(if (action.conflict) "歌单已在其他设备修改，请重新读取后再操作。" else failure.message ?: "操作失败", true)
        if (refresh != null) TextButton(onClick = refresh, enabled = !action.busy,
            modifier = Modifier.apiHelp(ApiTopic.PLAYLIST_DETAIL)) { ActionLabel(R.drawable.ic_refresh, "重新读取") }
    }
}

@Composable
internal fun SharedPlaylistDialog(close: () -> Unit, open: (CloudPlaylist) -> Unit) {
    var text by remember { mutableStateOf("") }
    val id = sharedPlaylistId(text)
    AlertDialog(onDismissRequest = close, title = { Text("打开分享歌单") }, text = {
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text("粘贴流声歌单分享链接或分享编号，以只读方式浏览。")
            OutlinedTextField(text, { text = it.take(2048) }, label = { Text("分享链接 / 编号") },
                isError = text.isNotBlank() && id == null, modifier = Modifier.fillMaxWidth(), maxLines = 3)
        }
    }, confirmButton = { TextButton(onClick = {
        if (id != null) open(CloudPlaylist("aggregate:$id", "分享歌单", "", null, "", sharedView = true))
    }, enabled = id != null, modifier = Modifier.apiHelp(ApiTopic.SHARE_PLAYLIST)) { Text("打开") } },
        dismissButton = { TextButton(onClick = close) { Text("取消") } })
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun LibraryPreferencesDialog(client: LibraryClient, close: () -> Unit, bind: (Provider) -> Unit) {
    var settings by remember(client) { mutableStateOf<Map<Provider, LibraryPreference>?>(null) }
    var modes by remember(client) { mutableStateOf<Map<Provider, String>>(emptyMap()) }
    var failure by remember(client) { mutableStateOf<ApiError?>(null) }
    var retry by remember(client) { mutableIntStateOf(0) }
    val action = rememberLibraryMutation()
    LaunchedEffect(client, retry) {
        failure = null
        try { settings = client.preferences(); modes = settings.orEmpty().mapValues { it.value.mode } }
        catch (error: ApiError) { failure = error }
    }
    val changed = modes.filter { (provider, mode) -> settings?.get(provider)?.mode != mode }
    AlertDialog(onDismissRequest = { if (!action.busy) close() }, title = { Text("歌单与收藏来源") }, text = {
        Column(Modifier.heightIn(max = 460.dp).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Text("保存在流声账号中，Web 与 App 共用。临时浏览来源不会修改这项设置。", style = MaterialTheme.typography.bodySmall)
            if (settings == null && failure == null) CircularProgressIndicator(Modifier.size(24.dp))
            failure?.let {
                Status(it.message ?: "读取失败", true)
                TextButton(onClick = { retry++ }, modifier = Modifier.apiHelp(ApiTopic.LIBRARY_PREFERENCES)) { Text("重新读取") }
            }
            settings?.forEach { (provider, preference) ->
                Text(provider.label, style = MaterialTheme.typography.titleMedium)
                listOf("auto" to "自动", "aggregate" to "流声聚合", "native" to "平台歌单").forEach { (mode, label) ->
                    Row(Modifier.fillMaxWidth().helpClickable(ApiTopic.LIBRARY_PREFERENCES) {
                        if (!action.busy) modes = modes + (provider to mode)
                    }, verticalAlignment = Alignment.CenterVertically) {
                        RadioButton(modes[provider] == mode, onClick = { modes = modes + (provider to mode) },
                            enabled = !action.busy, modifier = Modifier.apiHelp(ApiTopic.LIBRARY_PREFERENCES))
                        Text(label, style = MaterialTheme.typography.bodyMedium)
                    }
                }
                Text("当前生效：${if (preference.source == "native") "平台歌单" else "流声聚合"} · ${if (preference.writable) "可写" else "只读或未绑定"}",
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                if (preference.binding != "bound") TextButton(onClick = { close(); bind(provider) },
                    enabled = !action.busy, modifier = Modifier.apiHelp(if (provider == Provider.KUGOU) ApiTopic.KUGOU_BIND else ApiTopic.NCM_BIND)) {
                    ActionLabel(R.drawable.ic_link, "管理${provider.label}绑定")
                }
                HorizontalDivider()
            }
            Text("自动模式：已绑定时使用平台歌单，否则使用聚合曲库。酷狗平台写入还取决于服务端是否开放。",
                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            LibraryMutationMessage(action)
        }
    }, confirmButton = { TextButton(onClick = { action.run { client.savePreferences(changed); close(); null } },
        enabled = settings != null && changed.isNotEmpty() && !action.busy,
        modifier = Modifier.apiHelp(ApiTopic.LIBRARY_PREFERENCES)) { Text("保存") } },
        dismissButton = { TextButton(onClick = close, enabled = !action.busy) { Text("取消") } })
}

@Composable
internal fun EditPlaylistDialog(playlist: CloudPlaylist, client: LibraryClient, close: () -> Unit, refresh: () -> Unit,
    saved: (CloudPlaylist) -> Unit) {
    var name by remember(playlist.id, playlist.version) { mutableStateOf(playlist.name) }
    var description by remember(playlist.id, playlist.version) { mutableStateOf(playlist.description) }
    val action = rememberLibraryMutation()
    AlertDialog(onDismissRequest = { if (!action.busy) close() }, title = { Text("编辑歌单") }, text = {
        Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            OutlinedTextField(name, { name = it.take(60) }, label = { Text("名称") }, enabled = !action.busy,
                singleLine = true, modifier = Modifier.fillMaxWidth())
            OutlinedTextField(description, { description = it.take(300) }, label = { Text("简介") }, enabled = !action.busy,
                minLines = 2, maxLines = 5, modifier = Modifier.fillMaxWidth())
            LibraryMutationMessage(action) { close(); refresh() }
        }
    }, confirmButton = { TextButton(onClick = { action.run { saved(client.edit(playlist, name, description)); null } },
        enabled = !action.busy && !action.conflict && name.isNotBlank(), modifier = Modifier.apiHelp(ApiTopic.EDIT_PLAYLIST)) { Text("保存") } },
        dismissButton = { TextButton(onClick = close, enabled = !action.busy) { Text("取消") } })
}

@Composable
internal fun LibraryConfirmDialog(title: String, body: String, topic: ApiTopic, close: () -> Unit, refresh: () -> Unit,
    submit: suspend () -> Unit) {
    val action = rememberLibraryMutation()
    AlertDialog(onDismissRequest = { if (!action.busy) close() }, title = { Text(title) }, text = {
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text(body)
            LibraryMutationMessage(action) { close(); refresh() }
        }
    }, confirmButton = { TextButton(onClick = { action.run { submit(); close(); null } },
        enabled = !action.busy && !action.conflict, modifier = Modifier.apiHelp(topic)) { Text("确认") } },
        dismissButton = { TextButton(onClick = close, enabled = !action.busy) { Text("取消") } })
}

@Composable
internal fun PlaylistShareDialog(playlist: CloudPlaylist, client: LibraryClient, close: () -> Unit, refresh: () -> Unit,
    saved: (CloudPlaylist) -> Unit) {
    val context = LocalContext.current
    val action = rememberLibraryMutation()
    AlertDialog(onDismissRequest = { if (!action.busy) close() }, title = { Text("歌单分享") }, text = {
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text(if (playlist.shared) "公开分享已开启。持有链接的人可以只读查看歌曲列表。" else "开启后，持有链接的人都可以查看列表。关闭分享后该入口不再可读。")
            if (playlist.shared) {
                Text(sharedPlaylistUrl(playlist), style = MaterialTheme.typography.bodySmall)
                TextButton(onClick = {
                    (context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager)
                        .setPrimaryClip(ClipData.newPlainText("歌单分享链接", sharedPlaylistUrl(playlist)))
                }, modifier = Modifier.apiHelp(ApiTopic.SHARE_PLAYLIST)) { ActionLabel(R.drawable.ic_link, "复制链接") }
                TextButton(onClick = {
                    context.startActivity(Intent.createChooser(Intent(Intent.ACTION_SEND).apply {
                        type = "text/plain"; putExtra(Intent.EXTRA_TEXT, "${playlist.name}\n${sharedPlaylistUrl(playlist)}")
                    }, "分享歌单"))
                }, modifier = Modifier.apiHelp(ApiTopic.SHARE_PLAYLIST)) { ActionLabel(R.drawable.ic_more, "系统分享") }
            }
            LibraryMutationMessage(action) { close(); refresh() }
        }
    }, confirmButton = { TextButton(onClick = { action.run { saved(client.share(playlist, !playlist.shared)); null } },
        enabled = !action.busy && !action.conflict, modifier = Modifier.apiHelp(ApiTopic.EDIT_PLAYLIST)) {
        Text(if (playlist.shared) "确认关闭分享" else "确认公开分享")
    } }, dismissButton = { TextButton(onClick = close, enabled = !action.busy) { Text("完成") } })
}

@Composable
internal fun PlaylistOrderSheet(snapshot: CloudPlaylistDetail, client: LibraryClient, close: () -> Unit, refresh: () -> Unit,
    saved: (CloudPlaylist) -> Unit) {
    var ordered by remember(snapshot) { mutableStateOf(snapshot.tracks.items) }
    val action = rememberLibraryMutation()
    val move: (Int, Int) -> Unit = { from, to ->
        if (!action.busy && to in ordered.indices) ordered = ordered.toMutableList().apply { add(to, removeAt(from)) }
    }
    GlassSheet(onDismissRequest = { if (!action.busy) close() }) {
        Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp).padding(bottom = 20.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text("调整完整曲序 · ${ordered.size} 首", style = MaterialTheme.typography.titleLarge)
            Text("使用上下箭头调整，保存后同步到账号。", style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant)
            LazyColumn(Modifier.weight(1f, fill = false).heightIn(max = 360.dp)) {
                itemsIndexed(ordered, key = { _, track -> track.key }) { index, track ->
                    Row(Modifier.fillMaxWidth().padding(vertical = 4.dp), verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Cover(track.artwork, 36.dp)
                        Column(Modifier.weight(1f)) {
                            Text("${index + 1}. ${track.title}", maxLines = 2, overflow = TextOverflow.Ellipsis)
                            Text(track.artist, style = MaterialTheme.typography.bodySmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                        IconButton(onClick = { move(index, index - 1) }, enabled = index > 0 && !action.busy,
                            modifier = Modifier.apiHelp(ApiTopic.ORDER_PLAYLIST)) { Icon(painterResource(R.drawable.ic_chevron), "上移${track.title}", Modifier.rotate(-90f)) }
                        IconButton(onClick = { move(index, index + 1) }, enabled = index < ordered.lastIndex && !action.busy,
                            modifier = Modifier.apiHelp(ApiTopic.ORDER_PLAYLIST)) { Icon(painterResource(R.drawable.ic_chevron), "下移${track.title}", Modifier.rotate(90f)) }
                    }
                }
            }
            LibraryMutationMessage(action) { close(); refresh() }
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                TextButton(onClick = close, enabled = !action.busy) { Text("取消") }
                TextButton(onClick = { action.run { saved(client.order(snapshot.playlist, ordered)); null } },
                    enabled = !action.busy && !action.conflict && ordered != snapshot.tracks.items,
                    modifier = Modifier.apiHelp(ApiTopic.ORDER_PLAYLIST)) { Text("保存曲序") }
            }
        }
    }
}
