package com.rcst20.currentmusic.engine

import androidx.compose.foundation.background
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp

/** One button: tap cycles the play orders and then heart continuation, long press toggles heart directly. */
@Composable
internal fun PlayModeButton(
    state: QueueState,
    model: EngineViewModel,
    label: Boolean = false,
    immersive: Boolean = false,
    showHeartOnIcon: Boolean = true
) {
    var menu by remember { mutableStateOf(false) }
    val context = LocalContext.current
    val heartIcon = showHeartOnIcon && state.heart
    val title = if (state.heart) "心动模式" else state.mode.label
    val fg = LocalContentColor.current
    val iconTint = when {
        heartIcon -> Color(0xFFFF5E7E)
        immersive -> fg.copy(alpha = if (state.mode == PlayMode.ORDER) 0.72f else 0.96f)
        else -> MaterialTheme.colorScheme.primary
    }
    val iconSize = if (!label && !showHeartOnIcon) 22.dp else 24.dp
    val boxSize = if (!label && !showHeartOnIcon) 44.dp else 48.dp
    Row(Modifier.heightIn(min = boxSize).clip(CircleShape)
        .then(if (heartIcon) Modifier.background(Color(0xFFFF5E7E).copy(alpha = 0.14f)) else Modifier)
        .combinedClickable(
        role = Role.Button, onClick = model::cycleMode,
        onLongClickLabel = "切换心动模式",
        onLongClick = { model.setHeart(!state.heart) })
        .semantics {
            contentDescription = "$title，长按切换心动模式"
            customActions = listOf(CustomAccessibilityAction("切换心动模式") {
                model.setHeart(!state.heart); true
            }, CustomAccessibilityAction("选择播放顺序") { menu = true; true },
                CustomAccessibilityAction("如何调用它？") { context.openApiDocs(ApiTopic.HEART); true })
        }.padding(horizontal = if (label) 12.dp else 0.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Box(Modifier.size(boxSize), contentAlignment = Alignment.Center) {
            Icon(painterResource(if (heartIcon) R.drawable.ic_sparkles else state.mode.icon), null,
                Modifier.size(iconSize), tint = iconTint)
            if (showHeartOnIcon && state.heartBusy) CircularProgressIndicator(Modifier.size(34.dp), color = iconTint, strokeWidth = 1.5.dp)
        }
        if (label) Text(title, style = MaterialTheme.typography.labelLarge)
    }
    if (menu) GlassSheet(onDismissRequest = { menu = false }) {
        Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState())) {
            Text("播放顺序与心动续播", style = MaterialTheme.typography.titleLarge, modifier = Modifier.padding(20.dp))
            ListItem(headlineContent = { Text(if (state.heart) "关闭心动模式" else "开启心动模式") },
                supportingContent = { Text("网易云需绑定本人账号；酷狗使用漫游推荐。QQ 与 B 站暂无对应续播接口。") },
                leadingContent = { Icon(painterResource(R.drawable.ic_sparkles), null) },
                modifier = Modifier.helpClickable(ApiTopic.HEART) { model.setHeart(!state.heart); menu = false })
            PlayMode.entries.forEach { mode ->
                ListItem(headlineContent = { Text(mode.label) }, leadingContent = { Icon(painterResource(mode.icon), null) },
                    trailingContent = { if (mode == state.mode) RadioButton(true, null) },
                    modifier = Modifier.helpClickable(ApiTopic.QUEUE) {
                        model.chooseMode(mode)
                        menu = false
                    })
            }
            ListItem(headlineContent = { Text("如何调用它？") }, leadingContent = { Icon(painterResource(R.drawable.ic_book), null) },
                modifier = Modifier.helpClickable(ApiTopic.HEART) { menu = false; context.openApiDocs(ApiTopic.HEART) })
            Spacer(Modifier.navigationBarsPadding().height(12.dp))
        }
    }
}
