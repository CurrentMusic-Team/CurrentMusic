package com.rcst20.currentmusic.engine

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import java.io.File
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch

/** A process-wide latch keeps the startup check to once per launch, not once per recomposition. */
private var startupUpdateChecked = false

/** Checks the update channel when the app starts and only surfaces a dialog when a newer build exists. */
@Composable
internal fun StartupUpdatePrompt() {
    val context = LocalContext.current
    val updates = remember(context) { EngineUpdates(context) }
    var release by remember { mutableStateOf<UpdateRelease?>(null) }

    LaunchedEffect(Unit) {
        if (startupUpdateChecked) return@LaunchedEffect
        startupUpdateChecked = true
        release = try {
            updates.latest()
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            null
        }
    }

    release?.let { available ->
        UpdateInstallDialog(available, updates) { release = null }
    }
}

@Composable
internal fun UpdateEntry() {
    val context = LocalContext.current
    val updates = remember(context) { EngineUpdates(context) }
    val scope = rememberCoroutineScope()
    var latest by remember { mutableStateOf<UpdateRelease?>(null) }
    var notice by remember { mutableStateOf<String?>(null) }
    var checking by remember { mutableStateOf(false) }

    TextButton(enabled = !checking, onClick = {
        notice = null
        checking = true
        scope.launch {
            try {
                latest = updates.latest()
                if (latest == null) notice = "当前已是最新版本"
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                notice = "检查更新失败，请稍后重试"
            } finally { checking = false }
        }
    }, modifier = Modifier.apiHelp(ApiTopic.UPDATES)) { ActionLabel(R.drawable.ic_download, "检查更新 · v${updates.versionName}") }

    latest?.let { available ->
        UpdateInstallDialog(available, updates) { latest = null }
    }
    if (latest == null) notice?.let { text ->
        AlertDialog(
            onDismissRequest = { notice = null },
            title = { Text("在线更新") },
            text = { Text(text) },
            confirmButton = {
                TextButton(onClick = { notice = null }, modifier = Modifier.apiHelp(ApiTopic.UPDATES)) { Text("确定") }
            }
        )
    }
}

/** Shared download/install dialog for the startup reminder and the settings entry. */
@Composable
private fun UpdateInstallDialog(release: UpdateRelease, updates: EngineUpdates, onDismiss: () -> Unit) {
    val scope = rememberCoroutineScope()
    var prepared by remember(release) { mutableStateOf<File?>(null) }
    var loading by remember(release) { mutableStateOf(false) }
    var progress by remember(release) { mutableFloatStateOf(0f) }
    var message by remember(release) { mutableStateOf<String?>(null) }

    AlertDialog(
        onDismissRequest = { if (!loading) onDismiss() },
        title = { Text("更新到 v${release.name}") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                if (release.changelog.isNotBlank()) {
                    Text("更新内容")
                    Text(release.changelog, modifier = Modifier.heightIn(max = 240.dp).verticalScroll(rememberScrollState()))
                }
                if (loading) LinearProgressIndicator(progress = { progress }, modifier = Modifier.fillMaxWidth())
                Text(message ?: "当前 v${updates.versionName}。下载后由 Android 安装器确认更新，不会清除账号与本机数据。")
            }
        },
        confirmButton = {
            TextButton(enabled = !loading, onClick = {
                loading = true
                message = null
                scope.launch {
                    try {
                        val file = prepared ?: updates.download(release) { progress = it / 100f }
                        prepared = file
                        if (updates.install(file)) onDismiss()
                        else message = "请在系统设置允许安装，再返回点「安装」"
                    } catch (e: CancellationException) {
                        throw e
                    } catch (e: Exception) {
                        message = e.message?.takeIf { it.length <= 70 } ?: "更新未完成，请重试"
                    } finally { loading = false }
                }
            }, modifier = Modifier.apiHelp(ApiTopic.UPDATES)) { Text(if (prepared != null) "安装" else "下载并安装") }
        },
        dismissButton = {
            TextButton(enabled = !loading, onClick = onDismiss, modifier = Modifier.apiHelp(ApiTopic.UPDATES)) {
                Text("稍后")
            }
        }
    )
}
