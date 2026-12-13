package com.rcst20.currentmusic.engine

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.Alignment
import androidx.compose.ui.text.font.FontWeight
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
internal fun CtSettingsPage(tv: OpenCtViewModel, music: EngineViewModel, user: User, appearance: EngineAppearance,
    sources: () -> Unit, history: () -> Unit) {
    val state by tv.state.collectAsStateWithLifecycle()
    val scope = rememberCoroutineScope()
    val context = LocalContext.current
    var importText by remember { mutableStateOf(false) }
    var text by remember { mutableStateOf("") }
    var status by remember { mutableStateOf<String?>(null) }
    var confirm by rememberSaveable { mutableStateOf("") }
    var public by remember { mutableStateOf<Boolean?>(null) }
    var privacyBusy by remember { mutableStateOf(false) }
    var showBiliAccount by remember { mutableStateOf(false) }
    var showDanmakuSettings by remember { mutableStateOf(false) }
    val danmakuPrefs = remember(context) { OpenCtDanmakuPrefs(context) }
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
    LazyColumn(Modifier.fillMaxSize(), contentPadding = shellContentPadding(horizontal = CtDimens.Page, extraTop = 12.dp, extraBottom = 24.dp),
        verticalArrangement = Arrangement.spacedBy(24.dp)) {
        item(key = "account") {
            Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
                Text("设置", style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.SemiBold)
                CtSurfaceCard(shape = RoundedCornerShape(22.dp)) {
                    Row(Modifier.fillMaxWidth().padding(18.dp), horizontalArrangement = Arrangement.spacedBy(16.dp), verticalAlignment = Alignment.CenterVertically) {
                        CtAvatar(json("nickname" to user.name, "avatar" to user.avatar, "avatarDecoration" to user.avatarDecoration), 52)
                        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            Text(user.name, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.SemiBold)
                            CtStatusBadge(
                                if (state.connected) "CurrentTV 云同步已连接" else "本机观影记录",
                                if (state.connected) CtStatusTone.OK else CtStatusTone.NEUTRAL
                            )
                        }
                    }
                }
            }
        }
        item(key = "sync") {
            CtSettingsGroup("账号与同步") {
                CtSettingsRow(if (state.connected) "立即同步" else "连接云同步", state.sync, R.drawable.ic_refresh) {
                    if (state.connected) scope.launch { tv.syncNow() } else if (!state.busy) tv.connect()
                }
                if (state.connected) {
                    if (public != null) {
                        CtSettingsDivider()
                        CtSettingsToggle("公开观影主页", "展示收藏与进度；搜索记录、直播源保持私有", public!!, !privacyBusy) { value ->
                            scope.launch {
                                privacyBusy = true
                                try { tv.api.call("/users/me/privacy", body = json("public" to value), token = tv.syncToken()); public = value }
                                catch (e: CancellationException) { throw e } catch (e: Exception) { status = e.message }
                                finally { privacyBusy = false }
                            }
                        }
                    }
                    CtSettingsDivider()
                    CtSettingsRow("断开云同步", "保留此账号的本机数据", R.drawable.ic_link) { confirm = "disconnect" }
                }
                CtSettingsDivider()
                val biliDesc = if (state.biliLocalConnected) {
                    val vip = state.biliLocalVipLabel.ifBlank { if (state.biliLocalVip) "大会员" else "普通账号" }
                    val mode = if (state.biliDirectPreferred) "本机直连优先" else "流声引擎优先"
                    "已绑定 ${state.biliLocalName}（$vip）· $mode"
                } else "扫码或网页登录自己的 B 站账号，用手机本地网络直连播番"
                CtSettingsRow("哔哩哔哩本机直连", biliDesc, R.drawable.ic_qr) { showBiliAccount = true }
            }
        }
        if (state.message != null || status != null) item(key = "status") {
            CtMessage(status ?: state.message.orEmpty())
        }
        item(key = "playback") {
            CtSettingsGroup("播放与内容") {
                CtSettingsToggle("自动连播", "一集结束后继续播放下一集", tv.setting("autoplayNext", true)) { tv.setSetting("autoplayNext", it) }
                CtSettingsDivider()
                CtSettingsToggle("打开即全屏", "进入播放器后横屏观看", tv.setting("startFullscreen", false)) { tv.setSetting("startFullscreen", it) }
                CtSettingsDivider()
                CtSettingsToggle("过滤成人内容", "按来源与内容标记过滤搜索结果", tv.setting("filterAdult", false)) { tv.setSetting("filterAdult", it) }
                CtSettingsDivider()
                CtSettingsToggle("自动跳过广告", "播放到手动标记的广告区间时自动跳过", tv.setting("skipAds", true)) { tv.setSetting("skipAds", it) }
                CtSettingsDivider()
                CtSettingsToggle("B 站弹幕默认开启", "匹配到 B 站视频后自动显示弹幕", tv.setting("danmakuOn", true)) { tv.setSetting("danmakuOn", it) }
                CtSettingsDivider()
                CtSettingsRow("弹幕显示设置", "透明度、字号、速度、显示区域与类型屏蔽", R.drawable.ic_messages) { showDanmakuSettings = true }
                CtSettingsDivider()
                CtSettingsRow("播放源管理", "启用来源、检测连接与恢复搜索", R.drawable.ic_tv, onClick = sources)
                CtSettingsDivider()
                CtSettingsRow("观看历史", "继续观看并管理播放进度", R.drawable.ic_clock, onClick = history)
            }
        }
        item(key = "data") {
            CtSettingsGroup("数据与备份") {
                CtSettingsRow("导出备份", "收藏、进度与设置；不包含登录凭据", R.drawable.ic_download) { export.launch("OpenCT-backup.json") }
                CtSettingsDivider()
                CtSettingsRow("导入备份文件", "合并 CurrentTV / OpenCT JSON 备份", R.drawable.ic_import) { importFile.launch(arrayOf("application/json", "text/plain")) }
                CtSettingsDivider()
                CtSettingsRow("粘贴备份导入", "从文本恢复本机观影数据", R.drawable.ic_book) { text = ""; importText = true }
            }
        }
        item(key = "appearance") {
            CtSettingsGroup("外观") {
                Column(Modifier.padding(horizontal = 18.dp, vertical = 14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text("主题", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        ThemeChoice.entries.forEach { option ->
                            CtFilterPill(option.label, selected = appearance.theme == option) { appearance.theme(option) }
                        }
                    }
                }
                CtSettingsDivider()
                CtSettingsToggle("液态玻璃", "导航、卡片、弹层与播放控件，Android 11 起支持", appearance.glass) { appearance.glass(it) }
                CtSettingsDivider()
                CtSettingsToggle("封面雾化", "使用当前封面生成模糊背景；关闭后保持纯色", appearance.mist) { appearance.mist(it) }
            }
        }
        item(key = "about") {
            CtSettingsGroup("关于与更新") {
                Column(Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("OpenCT ${EngineUpdates(context).versionName}", style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.Medium)
                    Text("OpenCT · CurrentTV · 原生视频播放", style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant)
                    UpdateEntry()
                }
            }
        }
        item(key = "cleanup") {
            CtSettingsGroup("记录管理") {
                CtSettingsRow("清空观看进度", "连接云同步后会同步删除", R.drawable.ic_clock, danger = true) { confirm = "watch" }
                CtSettingsDivider()
                CtSettingsRow("清空收藏", "连接云同步后会同步删除", R.drawable.ic_heart, danger = true) { confirm = "favorites" }
                CtSettingsDivider()
                CtSettingsRow("清空广告标记", "删除所有手动标记的广告区间", R.drawable.ic_clock, danger = true) { confirm = "adMarks" }
                CtSettingsDivider()
                CtSettingsRow("退出 Current 账号", "同时退出影视与音乐模式", R.drawable.ic_logout, danger = true) { confirm = "logout" }
            }
        }
        item(key = "notice") {
            Text("B 站目录由流声引擎提供；播放可走流声引擎或使用已绑定的本机 B 站账号直连（凭据仅加密保存在本机，不上传服务器）。地区、会员或 DRM 限制会提示并提供官方入口。内容由已配置的第三方来源提供，请遵守来源许可与当地法律。",
                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp))
        }
    }
    if (showBiliAccount) CtBiliAccountSheet(tv, onDismiss = { showBiliAccount = false })
    if (showDanmakuSettings) CtDanmakuSettingsSheet(danmakuPrefs) { showDanmakuSettings = false }
    if (importText) AlertDialog(onDismissRequest = { importText = false }, title = { Text("导入 CurrentTV / OpenCT 数据") }, text = {
        Column { Text("与当前账号的数据合并，同一条记录以导入内容为准。")
            OutlinedTextField(text, { if (it.length <= 4_000_000) text = it }, label = { Text("备份 JSON") }, minLines = 4, maxLines = 8)
            status?.let { Text(it) }
        }
    }, confirmButton = { TextButton(onClick = {
        runCatching { tv.store?.import(text) }.onSuccess { status = "已导入 ${it ?: 0} 条记录"; tv.changed(); importText = false }
            .onFailure { status = "备份格式无效，请检查 JSON 内容" }
    }, enabled = text.isNotBlank()) { Text("合并导入") } }, dismissButton = { TextButton(onClick = { importText = false }) { Text("取消") } })
    if (confirm.isNotBlank()) CtConfirm(when (confirm) { "logout" -> "退出 Current 账号？"; "disconnect" -> "断开云同步？"; "watch" -> "清空观看进度？"; "adMarks" -> "清空广告标记？"; else -> "清空收藏？" },
        when (confirm) { "logout" -> "影视与音乐模式共用账号，退出后两个模式都需重新登录。本机观影记录将保留在原账号下。"; "disconnect" -> "保留本机数据，之后可重新连接。"; else -> "删除会参与 CurrentTV 云同步。" }, { confirm = "" }) {
        when (confirm) { "logout" -> { tv.disconnect(); music.logout() }; "disconnect" -> tv.disconnect(); else -> tv.clear(confirm) }; confirm = ""
    }
}
