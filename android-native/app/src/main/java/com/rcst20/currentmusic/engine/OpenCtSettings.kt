package com.rcst20.currentmusic.engine

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@Composable
internal fun CtSettingsPage(tv: OpenCtViewModel, music: EngineViewModel, user: User, sources: () -> Unit, history: () -> Unit) {
    val state by tv.state.collectAsStateWithLifecycle()
    val scope = rememberCoroutineScope()
    val context = LocalContext.current
    var importText by remember { mutableStateOf(false) }
    var text by remember { mutableStateOf("") }
    var status by remember { mutableStateOf<String?>(null) }
    var confirm by rememberSaveable { mutableStateOf("") }
    var public by remember { mutableStateOf<Boolean?>(null) }
    var privacyBusy by remember { mutableStateOf(false) }
    val export = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/json")) { uri ->
        if (uri != null) {
            val raw = tv.store?.export().orEmpty()
            scope.launch {
                try { withContext(Dispatchers.IO) { context.contentResolver.openOutputStream(uri)?.use { it.write(raw.toByteArray(Charsets.UTF_8)) } ?: error("无法写入备份") }; status = "备份已导出" }
                catch (e: CancellationException) { throw e } catch (_: Exception) { status = "无法导出，请重新选择文件位置" }
            }
        }
    }
    val importFile = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) scope.launch {
            val owner = state.owner
            try {
                val raw = withContext(Dispatchers.IO) { context.contentResolver.openInputStream(uri)?.use { input ->
                    val output = java.io.ByteArrayOutputStream()
                    val buffer = ByteArray(8192)
                    while (output.size() <= 4_000_000) { val n = input.read(buffer); if (n < 0) break; output.write(buffer, 0, n) }
                    val bytes = output.toByteArray()
                    require(bytes.size <= 4_000_000) { "备份文件过大" }
                    bytes.toString(Charsets.UTF_8)
                } ?: error("无法读取备份") }
                if (tv.state.value.owner == owner) { status = "已导入 ${tv.store?.import(raw) ?: 0} 条记录"; tv.changed() }
            } catch (e: CancellationException) { throw e } catch (_: Exception) { status = "无法导入，请检查备份格式和文件大小" }
        }
    }
    LaunchedEffect(state.connected) {
        if (state.connected) try { public = tv.api.call("/users/me", token = tv.syncToken()).optJSONObject("user")?.optBoolean("publicSquare", true) }
        catch (e: CancellationException) { throw e } catch (_: Exception) { public = null }
    }
    CtBody {
        Text("OpenCT 设置", style = MaterialTheme.typography.headlineSmall)
        Text("账号：${user.name}")
        Text("云同步", style = MaterialTheme.typography.titleLarge)
        Text(state.sync)
        if (!state.connected) Button(onClick = { tv.connect() }, enabled = !state.busy) { Text("连接 CurrentTV") }
        else {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(onClick = { scope.launch { tv.syncNow() } }) { Text("立即同步") }
                OutlinedButton(onClick = { confirm = "disconnect" }) { Text("断开同步") }
            }
            if (public != null) CtToggle("公开观影主页", "展示收藏与观看进度，搜索记录和直播源保持私有。", public!!, !privacyBusy) { value ->
                scope.launch {
                    privacyBusy = true
                    try { tv.api.call("/users/me/privacy", body = json("public" to value), token = tv.syncToken()); public = value }
                    catch (e: CancellationException) { throw e } catch (e: Exception) { status = e.message }
                    finally { privacyBusy = false }
                }
            }
        }
        state.message?.let { CtMessage(it) }
        Text("播放与内容", style = MaterialTheme.typography.titleLarge)
        CtToggle("自动连播", "一集播放结束后继续下一集。", tv.setting("autoplayNext", true)) { tv.setSetting("autoplayNext", it) }
        CtToggle("打开即全屏", "进入播放器时自动展开视频。", tv.setting("startFullscreen", false)) { tv.setSetting("startFullscreen", it) }
        CtToggle("过滤成人内容", "按服务端的来源及内容标记过滤搜索结果。", tv.setting("filterAdult", false)) { tv.setSetting("filterAdult", it) }
        OutlinedButton(onClick = sources, modifier = Modifier.fillMaxWidth()) { Text("点播源管理与测速") }
        OutlinedButton(onClick = history, modifier = Modifier.fillMaxWidth()) { Text("观看历史") }
        Text("数据管理", style = MaterialTheme.typography.titleLarge)
        Text("收藏与观看记录按 Current 账号保存。支持导入 CurrentTV JSON 备份；导出不包含登录凭据。", style = MaterialTheme.typography.bodySmall)
        Button(onClick = { export.launch("OpenCT-backup.json") }) { Text("导出备份文件") }
        OutlinedButton(onClick = { importFile.launch(arrayOf("application/json", "text/plain")) }) { Text("导入备份文件") }
        TextButton(onClick = { text = ""; importText = true }) { Text("粘贴 JSON 导入") }
        TextButton(onClick = { confirm = "watch" }) { Text("清空观看进度") }
        TextButton(onClick = { confirm = "favorites" }) { Text("清空收藏") }
        Text("外观", style = MaterialTheme.typography.titleLarge)
        Text("沿用 OpenCM 的深浅色与玻璃效果。可在 OpenCM 设置中调整。", style = MaterialTheme.typography.bodySmall)
        Text("服务与诊断", style = MaterialTheme.typography.titleLarge)
        Text("CurrentTV · https://tv.20110208.xyz\n原生界面 · Media3 播放\nOpenCM ${EngineUpdates(context).versionName}", style = MaterialTheme.typography.bodySmall)
        UpdateEntry()
        TextButton(onClick = { confirm = "logout" }) { Text("退出 Current 账号") }
        Text("内容由已配置的第三方来源提供，可用性与清晰度取决于实际片源。请遵守来源许可与当地法律。", style = MaterialTheme.typography.bodySmall)
        status?.let { CtMessage(it) }
    }
    if (importText) AlertDialog(onDismissRequest = { importText = false }, title = { Text("导入 CurrentTV / OpenCT 数据") }, text = {
        Column { Text("与当前账号的数据合并，同一条记录以导入内容为准。")
            OutlinedTextField(text, { if (it.length <= 4_000_000) text = it }, label = { Text("备份 JSON") }, minLines = 4, maxLines = 8)
            status?.let { Text(it) }
        }
    }, confirmButton = { TextButton(onClick = {
        runCatching { tv.store?.import(text) }.onSuccess { status = "已导入 ${it ?: 0} 条记录"; tv.changed(); importText = false }
            .onFailure { status = "备份格式无效，请检查 JSON 内容" }
    }, enabled = text.isNotBlank()) { Text("合并导入") } }, dismissButton = { TextButton(onClick = { importText = false }) { Text("取消") } })
    if (confirm.isNotBlank()) CtConfirm(when (confirm) { "logout" -> "退出 Current 账号？"; "disconnect" -> "断开云同步？"; "watch" -> "清空观看进度？"; else -> "清空收藏？" },
        when (confirm) { "logout" -> "OpenCM 与 OpenCT 共用账号，退出后两个模式都需重新登录。本机观影记录将保留在原账号下。"; "disconnect" -> "保留本机数据，之后可重新连接。"; else -> "删除会参与 CurrentTV 云同步。" }, { confirm = "" }) {
        when (confirm) { "logout" -> { tv.disconnect(); music.logout() }; "disconnect" -> tv.disconnect(); else -> tv.clear(confirm) }; confirm = ""
    }
}

@Composable
private fun CtToggle(title: String, description: String, checked: Boolean, enabled: Boolean = true, change: (Boolean) -> Unit) {
    ListItem(headlineContent = { Text(title) }, supportingContent = { Text(description) }, trailingContent = { Switch(checked, change, enabled = enabled) })
}
