package com.rcst20.currentmusic.engine

import androidx.compose.foundation.layout.Column
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import java.io.File
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch

@Composable
internal fun UpdateEntry() {
    val context = LocalContext.current
    val updates = remember(context) { EngineUpdates(context) }
    val scope = rememberCoroutineScope()
    var latest by remember { mutableStateOf<UpdateRelease?>(null) }
    var message by remember { mutableStateOf<String?>(null) }
    var prepared by remember { mutableStateOf<File?>(null) }
    var loading by remember { mutableStateOf(false) }
    var progress by remember { mutableFloatStateOf(0f) }

    TextButton(enabled = !loading, onClick = {
        message = null
        loading = true
        scope.launch {
            try {
                latest = updates.latest()
                if (latest == null) message = "当前已是最新版本"
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                message = "检查更新失败，请稍后重试"
            } finally { loading = false }
        }
    }, modifier = Modifier.apiHelp(ApiTopic.UPDATES)) { ActionLabel(R.drawable.ic_download, "检查更新 · v${updates.versionName}") }

    val release = latest
    if (release != null || message != null) AlertDialog(
        onDismissRequest = { if (!loading) { latest = null; prepared = null; message = null } },
        title = { Text(release?.let { "更新到 v${it.name}" } ?: "在线更新") },
        text = {
            Column {
                if (loading) LinearProgressIndicator(progress = { progress })
                Text(message ?: "下载后由 Android 安装器确认更新")
            }
        },
        confirmButton = {
            TextButton(enabled = !loading, onClick = {
                if (release == null) message = null
                else {
                    loading = true
                    scope.launch {
                        try {
                            val file = prepared ?: updates.download(release) { progress = it / 100f }
                            prepared = file
                            if (updates.install(file)) { latest = null; message = null }
                            else message = "请在系统设置允许安装，再返回点「安装」"
                        } catch (e: CancellationException) {
                            throw e
                        } catch (e: Exception) {
                            message = e.message?.takeIf { it.length <= 70 } ?: "更新未完成，请重试"
                        } finally { loading = false }
                    }
                }
            }, modifier = Modifier.apiHelp(ApiTopic.UPDATES)) { Text(if (release == null) "确定" else if (prepared != null) "安装" else "下载并安装") }
        },
        dismissButton = {
            if (release != null) TextButton(enabled = !loading, onClick = { latest = null; prepared = null; message = null }, modifier = Modifier.apiHelp(ApiTopic.UPDATES)) {
                Text("稍后")
            }
        }
    )
}
