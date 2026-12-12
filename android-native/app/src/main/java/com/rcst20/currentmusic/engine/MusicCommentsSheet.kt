package com.rcst20.currentmusic.engine

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch

private class CommentPages(val client: MusicCommentsApi, val song: String, val sort: String, val parent: String?) {
    var rows by mutableStateOf<List<MusicComment>>(emptyList())
    var busy by mutableStateOf(false)
    var error by mutableStateOf<String?>(null)
    var more by mutableStateOf(true)
    var total by mutableIntStateOf(0)
    var me by mutableStateOf("")
    private var page = 1
    private var cursor: String? = null
    suspend fun load() {
        if (busy || !more) return
        busy = true; error = null
        try {
            val result = client.page(song, sort, page, cursor, parent)
            val before = rows.size
            rows = (rows + result.comments).distinctBy { it.id }
            total = result.total; me = result.me
            more = result.more && rows.size > before && (parent == null || result.cursor != cursor)
            cursor = result.cursor; page++
        } catch (e: CancellationException) { throw e }
        catch (e: Exception) { error = e.message ?: "评论读取失败" }
        finally { busy = false }
    }
}

@Composable
internal fun MusicCommentsSheet(track: Track, model: EngineViewModel, account: AccountState, login: () -> Unit, close: () -> Unit) {
    key(track.key, account.revision) {
        val client = remember { model.commentsClient() }
        var sort by remember { mutableStateOf("recommended") }
        var parent by remember { mutableStateOf<MusicComment?>(null) }
        var reply by remember { mutableStateOf<MusicComment?>(null) }
        var draft by remember { mutableStateOf("") }
        var revision by remember { mutableIntStateOf(0) }
        var writing by remember { mutableStateOf(false) }
        var issue by remember { mutableStateOf<String?>(null) }
        var deleting by remember { mutableStateOf<MusicComment?>(null) }
        val pages = remember(sort, parent?.id, revision) { CommentPages(client, track.id, sort, parent?.id) }
        val scope = rememberCoroutineScope()
        LaunchedEffect(pages, account.user) { if (account.user != null) pages.load() }
        fun mutate(action: suspend () -> Unit) {
            if (writing) return
            writing = true; issue = null
            scope.launch {
                try { action() }
                catch (e: CancellationException) { throw e }
                catch (e: Exception) { issue = e.message ?: "操作失败，请重试" }
                finally { writing = false }
            }
        }
        GlassSheet(onDismissRequest = close) {
            Column(Modifier.fillMaxWidth().imePadding().navigationBarsPadding().padding(horizontal = 20.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    if (parent != null) TextButton(onClick = { parent = null; reply = null }) { Text("返回评论") }
                    Text(if (parent == null) "评论 · ${track.title}" else "楼层回复", style = MaterialTheme.typography.titleLarge,
                        modifier = Modifier.weight(1f), maxLines = 2)
                }
                if (parent == null) Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf("recommended" to "推荐", "hot" to "最热", "latest" to "最新").forEach { (value, label) ->
                        FilterChip(sort == value, { if (!writing) { sort = value; reply = null } }, { Text(label) })
                    }
                } else Text(parent!!.content, maxLines = 3, style = MaterialTheme.typography.bodySmall)
                if (account.user == null) {
                    Text("登录流声账号后查看网易云评论")
                    Button(onClick = { close(); login() }) { Text("登录") }
                } else {
                    if (pages.total > 0) Text("${pages.total} 条评论", style = MaterialTheme.typography.labelSmall)
                    LazyColumn(Modifier.fillMaxWidth().heightIn(min = 80.dp, max = 380.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        items(pages.rows, key = { it.id }) { row ->
                            Column(Modifier.fillMaxWidth()) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Cover(row.avatar, 30.dp)
                                    Text(row.nickname, fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f).padding(start = 8.dp))
                                    if (pages.me.isNotBlank() && row.uid == pages.me)
                                        TextButton(enabled = !writing, onClick = { deleting = row }) { Text("删除") }
                                }
                                if (row.replyingTo.isNotBlank()) Text("回复 @${row.replyingTo}：${row.quoted}",
                                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                Text(row.content, modifier = Modifier.padding(top = 6.dp))
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    if (row.time > 0) Text(android.text.format.DateFormat.format("MM-dd HH:mm", row.time).toString(),
                                        style = MaterialTheme.typography.labelSmall, modifier = Modifier.weight(1f))
                                    TextButton(enabled = !writing && pages.me.isNotBlank(), onClick = { reply = row }) { Text("回复") }
                                    TextButton(enabled = !writing && pages.me.isNotBlank(), onClick = {
                                        mutate {
                                            client.write(track.id, if (row.likedByMe) 0 else 1, comment = row.id, like = true)
                                            pages.rows = pages.rows.map { if (it.id == row.id) it.copy(likedByMe = !row.likedByMe,
                                                liked = (row.liked + if (row.likedByMe) -1 else 1).coerceAtLeast(0)) else it }
                                        }
                                    }) { Text("${if (row.likedByMe) "已赞" else "赞"} ${row.liked}") }
                                }
                                if (parent == null && row.replyCount > 0) TextButton(onClick = { parent = row; reply = null }) {
                                    Text("查看 ${row.replyCount} 条回复")
                                }
                                HorizontalDivider()
                            }
                        }
                        item {
                            if (pages.busy) LinearProgressIndicator(Modifier.fillMaxWidth())
                            pages.error?.let { Text(it, color = MaterialTheme.colorScheme.error) }
                            if (!pages.busy && pages.more) TextButton(onClick = { scope.launch { pages.load() } }) {
                                Text(if (pages.error != null) "重试" else "加载更多")
                            }
                            if (!pages.busy && pages.rows.isEmpty() && pages.error == null) Text("暂无评论")
                        }
                    }
                    if (pages.me.isBlank()) Text("绑定网易云账号后可发表评论和点赞。", style = MaterialTheme.typography.bodySmall)
                    reply?.let { row -> Row(verticalAlignment = Alignment.CenterVertically) {
                        Text("回复 @${row.nickname}", Modifier.weight(1f)); TextButton(onClick = { reply = null }) { Text("取消") }
                    } }
                    OutlinedTextField(draft, { draft = it.take(140) }, enabled = !writing && pages.me.isNotBlank(),
                        label = { Text("评论（${draft.length}/140）") }, maxLines = 3, modifier = Modifier.fillMaxWidth())
                    issue?.let { Text(it, color = MaterialTheme.colorScheme.error) }
                    Button(enabled = !writing && pages.me.isNotBlank() && draft.isNotBlank(), onClick = {
                        val text = draft.trim(); val target = reply
                        mutate {
                            client.write(track.id, if (target == null) 1 else 2, text, target?.id)
                            draft = ""; reply = null; revision++
                        }
                    }, modifier = Modifier.align(Alignment.End)) { Text(if (writing) "处理中…" else "发送") }
                }
            }
        }
        deleting?.let { row -> AlertDialog(onDismissRequest = { deleting = null }, title = { Text("删除这条评论？") },
            text = { Text(row.content) }, confirmButton = { TextButton(onClick = {
                deleting = null
                mutate { client.write(track.id, 0, comment = row.id); revision++ }
            }) { Text("删除") } }, dismissButton = { TextButton(onClick = { deleting = null }) { Text("取消") } }) }
    }
}
