package com.rcst20.currentmusic.engine

import android.content.Context
import android.content.Intent
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp

/** Routes and anchors are from the published complete API reference, never from media/user input. */
internal enum class ApiTopic(val title: String, val page: String, val anchor: String = "", val local: String = "") {
    OVERVIEW("完整 API 文档", "overview"),
    ENDPOINTS("全部接口索引", "endpoints"),
    HOME("首页推荐", "guide-netease-music-api", "操作用法"),
    DISCOVER("发现音乐", "guide-netease-music-api", "接口清单"),
    NETEASE("网易云音乐", "guide-netease-music-api"),
    KUGOU("酷狗概念版", "guide-kugou-concept-api"),
    QQ("QQ 音乐", "guide-qq-music-api"),
    BILIBILI("哔哩哔哩", "guide-bilibili-api"),
    YTMUSIC("YouTube Music", "guide-ytmusic-api"),
    SEARCH("搜索与详情", "guide-netease-music-api", "接口清单"),
    PLAYBACK("歌曲播放", "guide-playback-sources"),
    QUALITY("播放音质与空间音频", "guide-playback-sources", "自动最高音质"),
    LYRICS("同步歌词", "guide-lyrics-api"),
    BILIBILI_LYRICS("B 站 LDDC 歌词匹配", "guide-bilibili-lyrics-api"),
    CHORUS("副歌与播放进度", "guide-song-insights-api", "副歌段落"),
    PLAYER_BACKGROUND("播放背景", "guide-playback-sources", local = "player-background"),
    HEART("心动续播", "guide-netease-music-api", local = "heart"),
    SLEEP("后台定时关闭", "guide-playback-sources", local = "sleep"),
    QUEUE("播放队列与进度", "guide-playback-sources", local = "queue"),
    LIBRARY("我的歌单", "backend-28", "get-cmlibraryv2playlists"),
    PLAYLIST_DETAIL("歌单详情", "backend-28", "get-cmlibraryv2playlistsid"),
    NEW_PLAYLIST("新建歌单", "backend-28", "post-cmlibraryv2playlists"),
    LIBRARY_PREFERENCES("曲库来源偏好", "backend-28", "put-cmlibraryv2preferences"),
    EDIT_PLAYLIST("编辑歌单资料", "backend-28", "put-cmlibraryv2playlistsid"),
    DELETE_PLAYLIST("删除歌单", "backend-28", "delete-cmlibraryv2playlistsid"),
    REMOVE_TRACKS("移除歌单曲目", "backend-28", "delete-cmlibraryv2playlistsidtracks"),
    ORDER_PLAYLIST("保存完整曲序", "backend-28", "put-cmlibraryv2playlistsidorder"),
    SHARE_PLAYLIST("分享歌单", "backend-28", "get-cmlibraryv2sharedid"),
    IMPORT_PLAYLIST("导入歌单", "backend-28", "post-cmlibraryv2playlistsimport"),
    ADD_TRACK("添加歌曲到歌单", "backend-28", "post-cmlibraryv2playlistsidtracks"),
    FAVORITES("收藏与红心", "backend-28", "put-cmlibraryv2favorites"),
    AVATAR("头像上传", "backend-3", "put-cmprofileavatar"),
    PROFILE("个人资料与头像", "backend-3", "put-cmprofile"),
    BIND_EMAIL("绑定与更换邮箱", "backend-3", "put-cmprofileemail"),
    PASSWORD("已登录修改密码", "guide-password-api", "2-已登录修改密码"),
    TWO_FACTOR("验证器与恢复码", "guide-two-factor-api"),
    SECURITY_QUESTION("登录密保问题", "guide-two-factor-api", "登录密保问题与验证器-2fa-互斥"),
    PASSKEYS("通行密钥", "guide-passkeys-api"),
    REVOKE_OTHERS("退出其他设备", "backend-24", "delete-cmauthsessionsothers"),
    REVOKE_GRANT("解除应用授权", "backend-25", "delete-cmpassportgrantsgrant_id"),
    PASSPORT_APPROVE("授权同意与拒绝", "backend-25", "post-cmpassportauthorize"),
    PASSPORT_GRANTS("应用授权管理", "backend-25", "get-cmpassportgrants"),
    PASSPORT_AUTHORIZE("授权同意与回跳", "backend-25", "get-cmpassportauthorize"),
    WELCOME("账号与使用引导", "overview"),
    ACCOUNT("账号与认证", "backend-24"),
    LOGIN("密码登录", "backend-24", "post-cmauthlogin"),
    EMAIL_LOGIN("邮箱验证码登录", "backend-24", "post-cmauthloginemail"),
    REGISTER("注册流声账号", "backend-24", "post-cmauthregister"),
    RESET("找回密码", "guide-password-api", "1-找回密码未登录"),
    LOGOUT("退出流声账号", "backend-24", "post-cmauthlogout"),
    DEVICES("登录设备与会话", "backend-24", "get-cmauthsessions"),
    REVOKE_DEVICE("退出设备", "backend-24", "delete-cmauthsessionsid"),
    NCM_BIND("网易云账号绑定", "guide-third-party-ncm-sync", "4-未绑定时手机验证码绑定"),
    KUGOU_BIND("酷狗账号绑定", "guide-kugou-concept-api", "web-使用与账号绑定"),
    QQ_LOGIN("QQ 扫码与会话", "guide-qq-music-api", "扫码与会话"),
    FOOTPRINT("听歌足迹与历史", "guide-netease-music-api", "接口清单"),
    ASSETS("音乐资产", "guide-netease-music-api", "接口清单"),
    CLOUD("音乐云盘", "guide-netease-music-api", "接口清单"),
    MEMBER_HUB("会员服务与百科贡献", "guide-netease-music-api", "接口清单"),
    COMMUNITY("社区动态", "backend-6", "get-cmposts"),
    THEME("外观与主题", "overview", local = "theme"),
    UPDATES("原生客户端在线更新", "backend-10", "get-cmdownloadfilename", local = "updates"),
    POLICY("接入与内容许可", "about");

    val url: String get() = "https://music.20110208.xyz/api-docs/reference/$page/" +
        if (anchor.isBlank()) "" else "#${android.net.Uri.encode(anchor)}"

    companion object {
        fun platform(provider: Provider) = when (provider) {
            Provider.NETEASE -> NETEASE
            Provider.KUGOU -> KUGOU
            Provider.QQ -> QQ
            Provider.BILIBILI -> BILIBILI
            Provider.YTMUSIC -> YTMUSIC
        }
        fun auth(mode: AuthMode) = when (mode) {
            AuthMode.PASSWORD -> LOGIN
            AuthMode.EMAIL -> EMAIL_LOGIN
            AuthMode.REGISTER -> REGISTER
            AuthMode.RESET -> RESET
        }
    }
}

internal fun Context.openApiDocs(topic: ApiTopic = ApiTopic.OVERVIEW) {
    startActivity(Intent(this, DocumentationActivity::class.java).putExtra("topic", topic.name))
}

private val LocalHelpMenu = staticCompositionLocalOf<(ApiTopic) -> Unit> { {} }
internal val LocalApiTopic = staticCompositionLocalOf { ApiTopic.OVERVIEW }

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun ApiHelpHost(topic: ApiTopic, content: @Composable () -> Unit) {
    var selected by remember { mutableStateOf<ApiTopic?>(null) }
    val haptics = LocalHapticFeedback.current
    val context = LocalContext.current
    val show: (ApiTopic) -> Unit = remember(haptics) { { item ->
        haptics.performHapticFeedback(HapticFeedbackType.LongPress)
        selected = item
    } }
    CompositionLocalProvider(LocalHelpMenu provides show, LocalApiTopic provides topic, content = content)
    selected?.let { item ->
        GlassSheet(onDismissRequest = { selected = null }) {
            Column(Modifier.fillMaxWidth().padding(bottom = 28.dp)) {
                Text(item.title, style = MaterialTheme.typography.titleLarge,
                    modifier = Modifier.padding(horizontal = 24.dp, vertical = 12.dp))
                ListItem(headlineContent = { Text("如何调用它？") },
                    supportingContent = { Text("打开此功能的文档章节与调用说明") },
                    leadingContent = { Icon(painterResource(R.drawable.ic_book), null) },
                    modifier = Modifier.combinedClickable(onClick = {
                        selected = null
                        context.openApiDocs(item)
                    }))
            }
        }
    }
}

/** Observes stock controls without consuming taps or scrolls; claims only a stationary long press. */
@Composable
internal fun Modifier.apiHelp(topic: ApiTopic = LocalApiTopic.current): Modifier {
    val show = LocalHelpMenu.current
    return semantics {
        customActions = listOf(CustomAccessibilityAction("如何调用它？") { show(topic); true })
    }.pointerInput(topic, show) {
        awaitEachGesture {
            val down = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
            val finished = withTimeoutOrNull(viewConfiguration.longPressTimeoutMillis) {
                var ended = false
                while (!ended) {
                    val event = awaitPointerEvent(PointerEventPass.Initial)
                    val pointer = event.changes.firstOrNull { it.id == down.id }
                    ended = pointer == null || !pointer.pressed || event.changes.size > 1 ||
                        (pointer.position - down.position).getDistance() > viewConfiguration.touchSlop
                }
                true
            }
            if (finished == null) {
                show(topic)
                do {
                    val event = awaitPointerEvent(PointerEventPass.Initial)
                    event.changes.forEach { it.consume() }
                } while (event.changes.any { it.pressed })
            }
        }
    }
}

/** Clickable rows use Compose's gesture arbitration so nested buttons keep their own help topic. */
@Composable
internal fun Modifier.helpClickable(topic: ApiTopic = LocalApiTopic.current, onClickLabel: String? = null,
    onClick: () -> Unit): Modifier {
    val show = LocalHelpMenu.current
    return engineFocusRing().semantics {
        customActions = listOf(CustomAccessibilityAction("如何调用它？") { show(topic); true })
    }.combinedClickable(onClick = onClick, onClickLabel = onClickLabel,
        onLongClickLabel = "如何调用它？", onLongClick = { show(topic) })
}

/** Accessibility-only help entry for rows whose long press already belongs to their own action. */
@Composable
internal fun Modifier.helpAction(topic: ApiTopic = LocalApiTopic.current): Modifier {
    val show = LocalHelpMenu.current
    return semantics {
        customActions = listOf(CustomAccessibilityAction("如何调用它？") { show(topic); true })
    }
}
