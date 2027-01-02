package com.rcst20.currentmusic.engine

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import java.util.UUID
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch

/**
 * Full playlist import sheet supporting both authenticated account-source selection (LIB-10)
 * and public URL import (LIB-09), with per-target stable UUID idempotency.
 */
@Composable
internal fun LibraryImportSheet(
    initialProvider: Provider,
    client: LibraryClient,
    model: EngineViewModel,
    onBind: (Provider) -> Unit,
    onImported: (CloudPlaylist) -> Unit,
    onDismiss: (changed: Boolean) -> Unit
) {
    val qq by model.qq.collectAsStateWithLifecycle()
    val scope = rememberCoroutineScope()
    val importProviders = remember { listOf(Provider.NETEASE, Provider.KUGOU, Provider.QQ) }
    var tab by rememberSaveable { mutableStateOf("从账号选择") }
    var selectedProvider by rememberSaveable {
        mutableStateOf(if (initialProvider in importProviders) initialProvider else Provider.NETEASE)
    }
    var urlText by rememberSaveable { mutableStateOf("") }
    var rows by remember(selectedProvider) { mutableStateOf(emptyList<ImportSourcePlaylist>()) }
    var nextOffset by remember(selectedProvider) { mutableStateOf<Int?>(null) }
    var loadingList by remember(selectedProvider) { mutableStateOf(false) }
    var listError by remember(selectedProvider) { mutableStateOf<String?>(null) }
    var retryTick by remember(selectedProvider) { mutableIntStateOf(0) }
    var importing by remember { mutableStateOf(false) }
    var statusText by remember { mutableStateOf<String?>(null) }
    var statusIsError by remember { mutableStateOf(false) }
    var needQqForLink by remember { mutableStateOf(false) }
    var importedResult by remember { mutableStateOf<ImportedPlaylist?>(null) }
    val requestIds = remember { mutableMapOf<String, String>() }

    fun requestIdFor(key: String): String = requestIds.getOrPut(key) { UUID.randomUUID().toString() }

    suspend fun loadSources(offset: Int) {
        if (selectedProvider == Provider.QQ && !qq.authorized) {
            rows = emptyList()
            nextOffset = null
            listError = null
            loadingList = false
            return
        }
        loadingList = true
        listError = null
        try {
            val page = client.importSources(selectedProvider, offset)
            rows = if (offset == 0) page.items else (rows + page.items).distinctBy { it.sourceId }
            nextOffset = page.next
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            listError = e.message ?: "读取平台歌单失败"
        } finally {
            loadingList = false
        }
    }

    LaunchedEffect(tab, selectedProvider, qq.authorized, retryTick) {
        if (tab == "从账号选择") {
            loadSources(0)
        }
    }

    fun runImport(sourceKey: String, action: suspend (String) -> ImportedPlaylist) {
        if (importing) return
        importing = true
        statusText = "正在读取歌单曲目并创建副本…"
        statusIsError = false
        needQqForLink = false
        scope.launch {
            try {
                val res = action(requestIdFor(sourceKey))
                importedResult = res
                statusText = null
            } catch (e: CancellationException) {
                throw e
            } catch (e: ApiError) {
                statusText = e.message ?: "导入失败"
                statusIsError = true
                needQqForLink = e.code == "binding_required"
            } catch (e: Exception) {
                statusText = e.message ?: "导入失败"
                statusIsError = true
            } finally {
                importing = false
            }
        }
    }

    GlassSheet(onDismissRequest = { if (!importing) onDismiss(importedResult != null) }) {
        val result = importedResult
        if (result != null) {
            Column(
                Modifier.fillMaxWidth().padding(horizontal = CtDimens.Page, vertical = 12.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Text("导入完成", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                CtSurfaceCard {
                    Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text(result.playlist.name, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                        Text(
                            if (result.skippedCount == 0) "已保存到流声聚合歌单"
                            else "已保存到流声聚合歌单，跳过 ${result.skippedCount} 首不可导入的曲目",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    OutlinedButton(
                        onClick = { onDismiss(true) },
                        modifier = Modifier.weight(1f).heightIn(min = EngineSpacing.MinTouchTarget),
                        shape = CircleShape
                    ) { Text("关闭") }
                    Button(
                        onClick = { onImported(result.playlist) },
                        modifier = Modifier.weight(1f).heightIn(min = EngineSpacing.MinTouchTarget).apiHelp(ApiTopic.IMPORT_PLAYLIST),
                        shape = CircleShape
                    ) { Text("查看歌单") }
                }
                Spacer(Modifier.height(10.dp))
            }
        } else {
            Column(Modifier.fillMaxWidth().heightIn(max = 600.dp)) {
                Text(
                    "导入歌单",
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier.padding(horizontal = CtDimens.Page, vertical = 6.dp)
                )
                CtTabs(listOf("从账号选择", "粘贴公开链接"), tab) { if (!importing) { tab = it; statusText = null } }
                if (tab == "从账号选择") {
                    CtFilterRow {
                        importProviders.forEach { p ->
                            CtFilterPill(p.label, selected = selectedProvider == p) {
                                if (!importing && selectedProvider != p) {
                                    selectedProvider = p
                                    statusText = null
                                }
                            }
                        }
                        if (selectedProvider == Provider.QQ) {
                            CtFilterPill(if (qq.authorized) "QQ 已连接" else "扫码登录 QQ", leadingIcon = R.drawable.ic_qr) {
                                model.openQq()
                            }
                        } else {
                            CtFilterPill("管理绑定", leadingIcon = R.drawable.ic_settings) {
                                onDismiss(false)
                                onBind(selectedProvider)
                            }
                        }
                    }
                    if (importing) LinearProgressIndicator(Modifier.fillMaxWidth().padding(horizontal = CtDimens.Page))
                    statusText?.let { msg ->
                        Box(Modifier.padding(horizontal = CtDimens.Page, vertical = 6.dp)) {
                            CtMessage(msg, error = statusIsError)
                        }
                    }
                    LazyColumn(
                        Modifier.fillMaxWidth().weight(1f, fill = false),
                        contentPadding = PaddingValues(horizontal = CtDimens.Page, vertical = 10.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        if (selectedProvider == Provider.QQ && !qq.authorized) {
                            item(key = "qq-auth") {
                                CtEmptyState(
                                    icon = R.drawable.ic_qr,
                                    title = "需先连接 QQ 音乐",
                                    description = "扫码登录 QQ 音乐后即可选择账号中的歌单导入到流声聚合曲库。",
                                    actionLabel = "扫码登录 QQ 音乐",
                                    onAction = { model.openQq() }
                                )
                            }
                        } else if (loadingList && rows.isEmpty()) {
                            item(key = "loading") {
                                Box(Modifier.fillMaxWidth().padding(vertical = 28.dp), contentAlignment = Alignment.Center) {
                                    CircularProgressIndicator()
                                }
                            }
                        } else if (listError != null && rows.isEmpty()) {
                            item(key = "error") {
                                CtMessage(listError.orEmpty(), error = true) { retryTick++ }
                            }
                        } else if (!loadingList && rows.isEmpty()) {
                            item(key = "empty") {
                                CtEmptyState(
                                    icon = R.drawable.ic_library,
                                    title = "未读取到可导入歌单",
                                    description = "请确认已绑定${selectedProvider.label}账号，或切换其他平台/使用公开链接导入。",
                                    actionLabel = if (selectedProvider == Provider.QQ) "刷新" else "去绑定",
                                    onAction = {
                                        if (selectedProvider == Provider.QQ) retryTick++
                                        else { onDismiss(false); onBind(selectedProvider) }
                                    }
                                )
                            }
                        } else {
                            items(rows, key = { it.sourceId }) { item ->
                                CtSurfaceCard(
                                    onClick = if (!importing) {
                                        { runImport("source:${item.sourceId}") { reqId -> client.importPlaylistBySource(item.sourceId, reqId) } }
                                    } else null,
                                    shape = RoundedCornerShape(16.dp)
                                ) {
                                    Row(
                                        Modifier.fillMaxWidth().padding(12.dp),
                                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Cover(item.artwork, 48.dp, shape = RoundedCornerShape(10.dp))
                                        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                            Text(
                                                item.name,
                                                style = MaterialTheme.typography.titleSmall,
                                                fontWeight = FontWeight.SemiBold,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                            Text(
                                                item.trackCount?.let { "$it 首" } ?: selectedProvider.label,
                                                style = MaterialTheme.typography.bodySmall,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant
                                            )
                                        }
                                        FilledTonalButton(
                                            onClick = { runImport("source:${item.sourceId}") { reqId -> client.importPlaylistBySource(item.sourceId, reqId) } },
                                            enabled = !importing,
                                            shape = CircleShape,
                                            contentPadding = PaddingValues(horizontal = 14.dp, vertical = 6.dp),
                                            modifier = Modifier.apiHelp(ApiTopic.IMPORT_PLAYLIST)
                                        ) { Text("导入") }
                                    }
                                }
                            }
                            if (nextOffset != null) {
                                item(key = "more") {
                                    FilledTonalButton(
                                        onClick = { val next = nextOffset; if (next != null) scope.launch { loadSources(next) } },
                                        enabled = !loadingList && !importing,
                                        modifier = Modifier.fillMaxWidth().heightIn(min = EngineSpacing.MinTouchTarget),
                                        shape = CircleShape
                                    ) { Text(if (loadingList) "加载中…" else "加载更多") }
                                }
                            }
                        }
                    }
                } else {
                    Column(
                        Modifier.fillMaxWidth().padding(horizontal = CtDimens.Page, vertical = 12.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        OutlinedTextField(
                            value = urlText,
                            onValueChange = { urlText = it.take(2048); needQqForLink = false },
                            label = { Text("完整歌单链接") },
                            placeholder = { Text("https://…") },
                            singleLine = true,
                            enabled = !importing,
                            shape = RoundedCornerShape(14.dp),
                            modifier = Modifier.fillMaxWidth()
                        )
                        Text(
                            "支持网易云音乐、酷狗概念版与 QQ 音乐公开歌单链接。短链接请先在浏览器展开后再粘贴。",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        statusText?.let { msg -> CtMessage(msg, error = statusIsError) }
                        if (needQqForLink) {
                            OutlinedButton(
                                onClick = { model.openQq() },
                                modifier = Modifier.fillMaxWidth().heightIn(min = EngineSpacing.MinTouchTarget),
                                shape = CircleShape
                            ) { Text("扫码登录 QQ 音乐") }
                        }
                        Button(
                            onClick = {
                                val target = urlText.trim()
                                runImport("url:$target") { reqId -> client.importPlaylist(target, reqId) }
                            },
                            enabled = !importing && urlText.isNotBlank(),
                            modifier = Modifier.fillMaxWidth().heightIn(min = EngineSpacing.MinTouchTarget).apiHelp(ApiTopic.IMPORT_PLAYLIST),
                            shape = CircleShape
                        ) { Text(if (importing) "导入中…" else "导入到流声歌单") }
                        Spacer(Modifier.height(10.dp))
                    }
                }
            }
        }
    }
}
