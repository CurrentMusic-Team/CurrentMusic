package com.rcst20.currentmusic.engine

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import java.io.File
import java.util.Locale
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch

/** A process-wide latch keeps the startup check to once per launch, not once per recomposition. */
private var startupUpdateChecked = false

/** Checks the preferred update channel when the app starts and surfaces a dialog if a newer build exists. */
@Composable
internal fun StartupUpdatePrompt() {
    val context = LocalContext.current
    val updates = remember(context) { EngineUpdates(context) }
    var release by remember { mutableStateOf<UpdateRelease?>(null) }

    LaunchedEffect(Unit) {
        if (startupUpdateChecked) return@LaunchedEffect
        startupUpdateChecked = true
        val preferred = updates.preferredSource()
        release = try {
            updates.latest(preferred)
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            null
        }
    }

    release?.let { available ->
        UpdateInstallDialog(
            release = available,
            updates = updates,
            initialSource = updates.preferredSource(),
            onSourceChange = { updates.setPreferredSource(it) },
            onDismiss = { release = null }
        )
    }
}

@Composable
internal fun UpdateEntry() {
    val context = LocalContext.current
    val updates = remember(context) { EngineUpdates(context) }
    val scope = rememberCoroutineScope()
    var selectedSource by remember(context) { mutableStateOf(updates.preferredSource()) }
    var showSourcePicker by remember { mutableStateOf(false) }
    var latest by remember { mutableStateOf<UpdateRelease?>(null) }
    var notice by remember { mutableStateOf<String?>(null) }
    var noticeFailed by remember { mutableStateOf(false) }
    var checking by remember { mutableStateOf(false) }
    val cardShape = RoundedCornerShape(14.dp)

    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Surface(
            color = glassContainer(MaterialTheme.colorScheme.surfaceContainerHigh),
            contentColor = MaterialTheme.colorScheme.onSurface,
            shape = cardShape,
            modifier = Modifier
                .fillMaxWidth()
                .engineFocusRing(cardShape)
                .clip(cardShape)
                .glassFinish(cardShape)
                .clickable(enabled = !checking) { showSourcePicker = true }
        ) {
            Row(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Text(
                            "更新源：${selectedSource.label}",
                            style = MaterialTheme.typography.labelLarge,
                            fontWeight = FontWeight.Medium
                        )
                        if (selectedSource == UpdateSource.SERVER) {
                            DefaultSourceBadge()
                        }
                    }
                    Text(
                        selectedSource.subtitle,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(2.dp)
                ) {
                    Text(
                        "切换",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.primary
                    )
                    Icon(
                        painter = painterResource(R.drawable.ic_chevron_down),
                        contentDescription = null,
                        modifier = Modifier.size(18.dp),
                        tint = MaterialTheme.colorScheme.primary
                    )
                }
            }
        }

        TextButton(
            enabled = !checking,
            onClick = {
                notice = null
                noticeFailed = false
                checking = true
                scope.launch {
                    try {
                        val found = updates.latest(selectedSource)
                        latest = found
                        if (found == null) {
                            notice = "当前已是最新版本（${selectedSource.label}）"
                            noticeFailed = false
                        }
                    } catch (e: CancellationException) {
                        throw e
                    } catch (e: Exception) {
                        notice = e.message?.takeIf { it.length <= 70 } ?: "检查更新失败，可切换更新源重试"
                        noticeFailed = true
                    } finally {
                        checking = false
                    }
                }
            },
            modifier = Modifier.apiHelp(ApiTopic.UPDATES)
        ) {
            ActionLabel(
                R.drawable.ic_download,
                if (checking) "正在从${selectedSource.label}检查…" else "检查更新 · v${updates.versionName}"
            )
        }
    }

    if (showSourcePicker) {
        UpdateSourcePickerDialog(
            selected = selectedSource,
            onSelect = { option ->
                selectedSource = option
                updates.setPreferredSource(option)
                showSourcePicker = false
            },
            onDismiss = { showSourcePicker = false }
        )
    }

    latest?.let { available ->
        UpdateInstallDialog(
            release = available,
            updates = updates,
            initialSource = selectedSource,
            onSourceChange = { option ->
                selectedSource = option
                updates.setPreferredSource(option)
            },
            onDismiss = { latest = null }
        )
    }

    if (latest == null) notice?.let { text ->
        AlertDialog(
            onDismissRequest = { notice = null },
            title = { Text("在线更新") },
            text = { Text(text) },
            confirmButton = {
                TextButton(onClick = { notice = null }, modifier = Modifier.apiHelp(ApiTopic.UPDATES)) {
                    Text("确定")
                }
            },
            dismissButton = if (noticeFailed) {
                {
                    TextButton(onClick = {
                        notice = null
                        showSourcePicker = true
                    }) {
                        Text("切换更新源")
                    }
                }
            } else null
        )
    }
}

@Composable
private fun UpdateSourcePickerDialog(
    selected: UpdateSource,
    onSelect: (UpdateSource) -> Unit,
    onDismiss: () -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("选择更新源") },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Text(
                    "默认使用主站公网服务器源，检查与下载更稳定；如当前网络环境受限可切换其他线路或 GitHub Releases。",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                UpdateSourceList(selected = selected, enabled = true, onSelect = onSelect)
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) { Text("关闭") }
        }
    )
}

@Composable
private fun UpdateSourceList(
    selected: UpdateSource,
    enabled: Boolean,
    onSelect: (UpdateSource) -> Unit
) {
    val rowShape = RoundedCornerShape(12.dp)
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        UpdateSource.entries.forEach { option ->
            val isSelected = option == selected
            Surface(
                color = if (isSelected) MaterialTheme.colorScheme.secondaryContainer
                else MaterialTheme.colorScheme.surfaceContainerLow,
                shape = rowShape,
                modifier = Modifier
                    .fillMaxWidth()
                    .engineFocusRing(rowShape)
                    .clip(rowShape)
                    .clickable(enabled = enabled) { onSelect(option) }
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 10.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    RadioButton(
                        selected = isSelected,
                        onClick = if (enabled) ({ onSelect(option) }) else null,
                        enabled = enabled
                    )
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Text(
                                option.label,
                                style = MaterialTheme.typography.bodyMedium,
                                fontWeight = FontWeight.Medium
                            )
                            if (option == UpdateSource.SERVER) {
                                DefaultSourceBadge()
                            }
                        }
                        Text(
                            option.subtitle,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun DefaultSourceBadge() {
    Surface(
        color = MaterialTheme.colorScheme.primaryContainer,
        shape = RoundedCornerShape(6.dp)
    ) {
        Text(
            "默认",
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onPrimaryContainer,
            modifier = Modifier.padding(horizontal = 6.dp, vertical = 1.dp)
        )
    }
}

/** Shared download/install dialog for the startup reminder and the settings entry. */
@Composable
private fun UpdateInstallDialog(
    release: UpdateRelease,
    updates: EngineUpdates,
    initialSource: UpdateSource,
    onSourceChange: (UpdateSource) -> Unit,
    onDismiss: () -> Unit
) {
    val scope = rememberCoroutineScope()
    var activeSource by remember(release) { mutableStateOf(initialSource) }
    var prepared by remember(release) { mutableStateOf<File?>(null) }
    var loading by remember(release) { mutableStateOf(false) }
    var progress by remember(release) { mutableFloatStateOf(0f) }
    var message by remember(release) { mutableStateOf<String?>(null) }

    AlertDialog(
        onDismissRequest = { if (!loading) onDismiss() },
        title = { Text("更新到 v${release.name}") },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Text(
                    "当前 v${updates.versionName} → v${release.name} · ${formatApkSize(release.size)}",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                if (release.changelog.isNotBlank()) {
                    Text("更新内容", style = MaterialTheme.typography.labelLarge)
                    Text(
                        release.changelog,
                        style = MaterialTheme.typography.bodySmall,
                        modifier = Modifier.heightIn(max = 160.dp).verticalScroll(rememberScrollState())
                    )
                }
                Text("选择下载源（默认服务器源）", style = MaterialTheme.typography.labelLarge)
                UpdateSourceList(
                    selected = activeSource,
                    enabled = !loading,
                    onSelect = { option ->
                        activeSource = option
                        onSourceChange(option)
                        message = null
                    }
                )
                if (loading) {
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        LinearProgressIndicator(progress = { progress }, modifier = Modifier.fillMaxWidth())
                        Text(
                            "正在从 ${activeSource.label} 下载… ${(progress * 100).toInt()}%",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
                Text(
                    message ?: "下载后校验 SHA-256 与原签名，再由 Android 安装器确认更新，不会清除账号与本机数据。",
                    style = MaterialTheme.typography.bodySmall,
                    color = if (message != null) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        },
        confirmButton = {
            TextButton(
                enabled = !loading,
                onClick = {
                    loading = true
                    message = null
                    progress = 0f
                    scope.launch {
                        try {
                            val file = prepared ?: updates.download(release, activeSource) { progress = it / 100f }
                            prepared = file
                            if (updates.install(file)) onDismiss()
                            else message = "请在系统设置允许安装，再返回点「安装」"
                        } catch (e: CancellationException) {
                            throw e
                        } catch (e: Exception) {
                            val raw = e.message?.takeIf { it.length <= 55 } ?: "更新未完成"
                            message = "$raw，可切换下载源重试"
                        } finally {
                            loading = false
                        }
                    }
                },
                modifier = Modifier.apiHelp(ApiTopic.UPDATES)
            ) {
                Text(if (prepared != null) "安装" else "下载并安装")
            }
        },
        dismissButton = {
            TextButton(enabled = !loading, onClick = onDismiss, modifier = Modifier.apiHelp(ApiTopic.UPDATES)) {
                Text("稍后")
            }
        }
    )
}

private fun formatApkSize(bytes: Long): String =
    if (bytes >= 1_048_576L) String.format(Locale.US, "%.1f MB", bytes / 1_048_576.0)
    else "${(bytes / 1024L).coerceAtLeast(1L)} KB"
