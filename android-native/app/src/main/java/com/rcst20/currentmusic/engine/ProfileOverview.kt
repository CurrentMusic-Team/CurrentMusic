package com.rcst20.currentmusic.engine

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle

@Composable
internal fun ProfileOverview(user: User, state: AccountState, qq: QqState, model: EngineViewModel,
    edit: () -> Unit, library: () -> Unit, account: () -> Unit, devices: () -> Unit, platform: (Provider) -> Unit,
    footprint: () -> Unit = {}, assets: () -> Unit = {}, cloud: () -> Unit = {}, memberHub: () -> Unit = {}) {
    val queue by model.queueState.collectAsStateWithLifecycle()
    var logout by remember { mutableStateOf(false) }
    GlassPanel(Modifier.fillMaxWidth().padding(top = 6.dp, bottom = 8.dp)) {
        Column(Modifier.fillMaxWidth().padding(20.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                Box(
                    Modifier
                        .semantics { contentDescription = "编辑个人资料" }
                        .helpClickable(ApiTopic.PROFILE, onClick = edit),
                    contentAlignment = Alignment.Center
                ) {
                    UnifiedAvatar(user.name, user.avatar, user.avatarDecoration, size = 72)
                }
                Column(Modifier.weight(1f)) {
                    Text(user.name, style = MaterialTheme.typography.headlineSmall, maxLines = 2, overflow = TextOverflow.Ellipsis)
                    Text("@${user.username.ifBlank { user.id.toString() }}", style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    if (user.title.isNotBlank()) Text(user.title, style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.primary)
                }
                IconButton(onClick = edit, modifier = Modifier.apiHelp(ApiTopic.PROFILE)) {
                    Icon(painterResource(R.drawable.ic_chevron), "编辑个人资料")
                }
            }
            if (user.bio.isNotBlank()) Text(user.bio, style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 3, overflow = TextOverflow.Ellipsis)
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f))
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                ProfileFact("音乐等级", "Lv.${user.level}", Modifier.weight(1f))
                ProfileFact("播放队列", "${queue.tracks.size} 首", Modifier.weight(1f))
                ProfileFact("默认音质", qualityName(queue.defaultQuality, queue.tracks.getOrNull(queue.index)?.provider ?: Provider.NETEASE),
                    Modifier.weight(1f))
            }
        }
    }
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        ProfileShortcut("我的歌单", "收藏与云端曲库", R.drawable.ic_library, ApiTopic.LIBRARY, Modifier.weight(1f), library)
        ProfileShortcut("个人资料", "头像与个性简介", R.drawable.ic_user, ApiTopic.PROFILE, Modifier.weight(1f), edit)
    }
    ProfileHeading("音乐账号")
    GlassPanel(Modifier.fillMaxWidth()) {
        Column {
            ProfileRow("网易云音乐", "绑定账号与同步曲库", R.drawable.ic_music, ApiTopic.NCM_BIND) { platform(Provider.NETEASE) }
            ProfileRow("酷狗概念版", "绑定账号与同步曲库", R.drawable.ic_disc, ApiTopic.KUGOU_BIND) { platform(Provider.KUGOU) }
            ProfileRow("QQ 音乐", if (qq.authorized) "已连接 · 可重新扫码" else "扫码连接音乐账号",
                R.drawable.ic_qr, ApiTopic.QQ_LOGIN) { model.openQq() }
            if (qq.authorized) TextButton(onClick = model::disconnectQq, modifier = Modifier.padding(horizontal = 12.dp).apiHelp(ApiTopic.QQ_LOGIN)) {
                ActionLabel(R.drawable.ic_logout, "断开 QQ 音乐")
            }
        }
    }
    ProfileHeading("听歌足迹与资产")
    GlassPanel(Modifier.fillMaxWidth()) {
        Column {
            ProfileRow("听歌足迹与排行", "本机记录、六类最近播放、历史日推与唱片墙", R.drawable.ic_clock, ApiTopic.FOOTPRINT, footprint)
            ProfileRow("音乐资产", "已购单曲、数字单曲与下载记录", R.drawable.ic_disc, ApiTopic.ASSETS, assets)
            ProfileRow("音乐云盘", "云盘分页播放、详情、匹配与主播声音", R.drawable.ic_library, ApiTopic.CLOUD, cloud)
            ProfileRow("会员、服务与百科", "黑胶云贝、上游服务、云小编与百科贡献", R.drawable.ic_star, ApiTopic.MEMBER_HUB, memberHub)
        }
    }
    ProfileHeading("账号与设备")
    GlassPanel(Modifier.fillMaxWidth()) {
        Column {
            ProfileRow("账号与安全", "密码、通行密钥与应用授权", R.drawable.ic_shield, ApiTopic.ACCOUNT, account)
            ProfileRow("登录设备", "管理当前及其他登录会话", R.drawable.ic_devices, ApiTopic.DEVICES, devices)
        }
    }
    TextButton(onClick = { logout = true }, enabled = !state.busy,
        modifier = Modifier.fillMaxWidth().padding(vertical = 8.dp).apiHelp(ApiTopic.LOGOUT)) {
        ActionLabel(R.drawable.ic_logout, "退出登录")
    }
    state.message?.let { Status(it) }
    if (logout) AlertDialog(onDismissRequest = { logout = false }, title = { Text("退出 OpenCT？") },
        text = { Text("将退出当前流声账号并停止播放。") },
        confirmButton = { TextButton(onClick = { logout = false; model.logout() }, enabled = !state.busy,
            modifier = Modifier.apiHelp(ApiTopic.LOGOUT)) { Text("退出登录") } },
        dismissButton = { TextButton(onClick = { logout = false }) { Text("取消") } })
}

@Composable
private fun ProfileFact(label: String, value: String, modifier: Modifier) {
    Column(modifier, verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text(value, style = MaterialTheme.typography.titleSmall, maxLines = 2, overflow = TextOverflow.Ellipsis)
        Text(label, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@Composable
private fun ProfileShortcut(title: String, detail: String, icon: Int, topic: ApiTopic, modifier: Modifier, click: () -> Unit) {
    Column(modifier.glassCard().helpClickable(topic, onClick = click).padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Icon(painterResource(icon), null, tint = MaterialTheme.colorScheme.primary)
        Text(title, style = MaterialTheme.typography.titleSmall)
        Text(detail, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@Composable
private fun ProfileHeading(text: String) {
    Text(text, style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.padding(start = 4.dp, top = 16.dp, bottom = 4.dp))
}

@Composable
private fun ProfileRow(title: String, detail: String, icon: Int, topic: ApiTopic, click: () -> Unit) {
    ListItem(headlineContent = { Text(title) }, supportingContent = { Text(detail) },
        leadingContent = { Icon(painterResource(icon), null, tint = MaterialTheme.colorScheme.primary) },
        trailingContent = { Icon(painterResource(R.drawable.ic_chevron), null, Modifier.size(18.dp)) },
        colors = ListItemDefaults.colors(containerColor = androidx.compose.ui.graphics.Color.Transparent),
        modifier = Modifier.helpClickable(topic, onClick = click))
}
