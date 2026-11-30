package com.rcst20.currentmusic.engine

import android.app.Application
import android.graphics.BitmapFactory
import android.os.Bundle
import android.os.SystemClock
import android.util.Base64
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.Image
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilterChip
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.ViewModelStore
import androidx.lifecycle.ViewModelStoreOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kotlinx.coroutines.delay

class EngineApplication : Application(), ViewModelStoreOwner {
    override val viewModelStore = ViewModelStore()
}

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        val model = ViewModelProvider(application as EngineApplication,
            ViewModelProvider.AndroidViewModelFactory.getInstance(application))[EngineViewModel::class.java]
        setContent { EngineScreen(model) }
    }
}

private val Light = lightColorScheme(
    primary = Color(0xFF17664F), onPrimary = Color.White, primaryContainer = Color(0xFFB7F0D3),
    onPrimaryContainer = Color(0xFF0B3227), surface = Color(0xFFF7FAF6), background = Color(0xFFF7FAF6)
)
private val Dark = darkColorScheme(
    primary = Color(0xFF95D8B7), onPrimary = Color(0xFF14372A), primaryContainer = Color(0xFF225541),
    onPrimaryContainer = Color(0xFFC8F5DA), surface = Color(0xFF101814), background = Color(0xFF101814)
)

@Composable
internal fun EngineScreen(model: EngineViewModel) {
    val account by model.account.collectAsStateWithLifecycle()
    val catalog by model.catalog.collectAsStateWithLifecycle()
    val now by model.now.collectAsStateWithLifecycle()
    val qq by model.qq.collectAsStateWithLifecycle()
    var accountOpen by rememberSaveable { mutableStateOf(false) }
    var mode by rememberSaveable { mutableStateOf(AuthMode.PASSWORD) }

    MaterialTheme(colorScheme = if (isSystemInDarkTheme()) Dark else Light) {
        Scaffold(
            modifier = Modifier.imePadding(),
            bottomBar = {
                if (!accountOpen && now.track != null) {
                    PlayerBar(now, model, account.user != null, qq.authorized,
                        account = { accountOpen = true })
                }
            }
        ) { padding ->
            Column(Modifier.fillMaxSize().padding(padding).padding(horizontal = 18.dp)) {
                Row(Modifier.fillMaxWidth().padding(top = 12.dp, bottom = 8.dp),
                    horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                    Text(if (accountOpen) "账号" else "流声引擎", style = MaterialTheme.typography.headlineSmall,
                        modifier = Modifier.weight(1f))
                    TextButton(onClick = {
                        if (accountOpen) model.clearChallenge()
                        accountOpen = !accountOpen
                    }, enabled = !accountOpen || !account.busy) {
                        Text(if (accountOpen) "返回搜索" else if (account.user != null) "我的" else "登录 / 注册")
                    }
                }
                if (accountOpen) {
                    AccountPanel(account, qq, mode, { model.clearChallenge(); mode = it }, model)
                } else {
                    SearchPanel(catalog, model)
                }
            }
        }
        if (qq.open) QqDialog(qq, model)
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun SearchPanel(state: CatalogState, model: EngineViewModel) {
    var keyword by rememberSaveable { mutableStateOf(state.query) }
    val focus = LocalFocusManager.current
    val submit = { focus.clearFocus(); model.search(keyword) }
    FlowRow(horizontalArrangement = Arrangement.spacedBy(7.dp)) {
        Provider.entries.forEach { provider ->
            FilterChip(selected = provider == state.provider, onClick = { model.provider(provider) },
                label = { Text(provider.label) })
        }
    }
    Row(Modifier.fillMaxWidth().padding(top = 4.dp, bottom = 8.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
        OutlinedTextField(value = keyword, onValueChange = { keyword = it.take(state.provider.searchLimit) },
            label = { Text("搜索歌曲") }, singleLine = true,
            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
            keyboardActions = KeyboardActions(onSearch = { submit() }),
            modifier = Modifier.weight(1f).testTag("search-input"))
        Button(onClick = submit, enabled = keyword.isNotBlank()) { Text("搜索") }
    }
    if (!state.searched) return
    LazyColumn(Modifier.fillMaxSize().testTag("search-results")) {
        items(state.tracks, key = { "${it.provider}:${it.id}" }) { track ->
            ListItem(headlineContent = { Text(track.title) },
                supportingContent = track.artist.takeIf { it.isNotBlank() }?.let { artist -> { Text(artist) } },
                trailingContent = { TextButton(onClick = { model.choose(track) }) { Text("播放") } })
        }
        item {
            when {
                state.busy -> Box(Modifier.fillMaxWidth().padding(12.dp), contentAlignment = Alignment.Center) {
                    CircularProgressIndicator(Modifier.size(28.dp))
                }
                state.error != null -> {
                    Status(state.error, error = true)
                    TextButton(onClick = { model.search(state.query, more = state.nextOffset != null) }) { Text("重试搜索") }
                }
                state.tracks.isEmpty() -> Status("未找到歌曲")
                state.nextOffset != null -> TextButton(onClick = { model.search(state.query, true) }) { Text("加载更多") }
            }
        }
    }
}

internal enum class AuthMode(val label: String) {
    PASSWORD("密码登录"), EMAIL("邮箱验证码登录"), REGISTER("注册"), RESET("找回密码")
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun AccountPanel(
    state: AccountState, qq: QqState, mode: AuthMode, changeMode: (AuthMode) -> Unit, model: EngineViewModel
) {
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(9.dp)) {
        if (state.checking) {
            CircularProgressIndicator(Modifier.size(28.dp))
            return@Column
        }
        state.user?.let {
            Text(it.name, style = MaterialTheme.typography.headlineSmall)
            TextButton(onClick = model::logout, enabled = !state.busy) { Text("退出流声账号") }
            if (qq.authorized) {
                Status("QQ 音乐已连接")
                TextButton(onClick = model::disconnectQq) { Text("断开 QQ 音乐") }
            } else Button(onClick = model::openQq) { Text("扫码连接 QQ 音乐") }
            state.message?.let { text -> Status(text) }
            return@Column
        }
        val challenge = state.challenge
        if (challenge != null) {
            var answer by remember(challenge.token) { mutableStateOf("") }
            Text(challenge.question ?: "输入验证器验证码或恢复码", style = MaterialTheme.typography.titleMedium)
            AuthField(answer, { answer = it }, if (challenge.question == null) "验证码 / 恢复码" else "密保答案",
                secret = true, enabled = !state.busy)
            Button(onClick = { model.verify(answer.trim()) }, enabled = !state.busy && answer.isNotBlank()) { Text("验证并登录") }
            TextButton(onClick = model::clearChallenge, enabled = !state.busy) { Text("返回登录") }
        } else {
            FlowRow(horizontalArrangement = Arrangement.spacedBy(7.dp)) {
                AuthMode.entries.forEach {
                    FilterChip(mode == it, { changeMode(it) }, label = { Text(it.label) }, enabled = !state.busy)
                }
            }
            AuthForm(state, mode, model, changeMode)
        }
        state.message?.let { Status(it) }
        Spacer(Modifier.height(12.dp))
    }
}

@Composable
private fun AuthForm(state: AccountState, mode: AuthMode, model: EngineViewModel, changeMode: (AuthMode) -> Unit) {
    var username by remember(mode) { mutableStateOf("") }
    var password by remember(mode) { mutableStateOf("") }
    var contact by remember(mode) { mutableStateOf("") }
    var code by remember(mode) { mutableStateOf("") }
    var phone by remember(mode) { mutableStateOf(false) }
    var remaining by remember { mutableStateOf(0L) }
    val enabled = !state.busy
    val isRegistration = mode == AuthMode.REGISTER
    val usesContact = mode != AuthMode.PASSWORD
    val uri = LocalUriHandler.current

    LaunchedEffect(state.retryAt) {
        while (true) {
            remaining = ((state.retryAt - SystemClock.elapsedRealtime() + 999) / 1000).coerceAtLeast(0)
            if (remaining == 0L) break
            delay(250)
        }
    }
    if (isRegistration || mode == AuthMode.PASSWORD) {
        AuthField(username, { username = it }, if (isRegistration) "用户名" else "用户名或手机号", enabled = enabled)
    }
    if (mode != AuthMode.EMAIL) {
        AuthField(password, { password = it }, if (mode == AuthMode.RESET) "新密码" else "密码",
            secret = true, enabled = enabled, type = KeyboardType.Password)
    }
    if (isRegistration && state.sms) {
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            FilterChip(!phone, { phone = false; code = ""; contact = "" }, { Text("邮箱注册") }, enabled = enabled)
            FilterChip(phone, { phone = true; code = ""; contact = "" }, { Text("短信注册") }, enabled = enabled)
        }
    }
    if (usesContact) {
        AuthField(contact, { contact = it }, if (phone) "手机号" else "邮箱地址", enabled = enabled,
            type = if (phone) KeyboardType.Phone else KeyboardType.Email)
        TextButton(enabled = enabled && contact.isNotBlank() && remaining == 0L, onClick = {
            val path = when (mode) {
                AuthMode.EMAIL -> "login/email/code"
                AuthMode.RESET -> "password/code"
                AuthMode.REGISTER -> if (phone) "phone/code" else "email/code"
                AuthMode.PASSWORD -> return@TextButton
            }
            model.sendCode(path, if (phone) "phone" else "email", contact)
        }) { Text(if (remaining > 0) "${remaining} 秒后重发" else "发送验证码") }
        AuthField(code, { code = it }, "验证码", enabled = enabled, type = KeyboardType.Number)
    }
    if (isRegistration) {
        Row {
            TextButton(onClick = { uri.openUri("https://music.20110208.xyz/app/#/legal/terms") }) { Text("用户协议") }
            TextButton(onClick = { uri.openUri("https://music.20110208.xyz/app/#/legal/privacy") }) { Text("隐私政策") }
        }
    }
    val valid = when (mode) {
        AuthMode.PASSWORD -> username.isNotBlank() && password.isNotBlank()
        AuthMode.EMAIL -> contact.isNotBlank() && code.isNotBlank()
        AuthMode.REGISTER -> username.trim().length in 2..24 && password.length in 6..64 && contact.isNotBlank() && code.isNotBlank()
        AuthMode.RESET -> password.length in 6..64 && contact.isNotBlank() && code.isNotBlank()
    }
    Button(enabled = enabled && valid, onClick = {
        val id = username.trim()
        val address = contact.trim()
        val verification = code.trim()
        when (mode) {
            AuthMode.PASSWORD -> model.login("login", json("username" to id, "password" to password))
            AuthMode.EMAIL -> model.login("login/email", json("email" to address, "code" to verification))
            AuthMode.REGISTER -> model.login("register", json("username" to id, "password" to password,
                (if (phone) "phone" else "email") to address, (if (phone) "phoneCode" else "emailCode") to verification))
            AuthMode.RESET -> model.reset(address, verification, password) { changeMode(AuthMode.PASSWORD) }
        }
    }, modifier = Modifier.testTag("submit-auth")) {
        Text(when (mode) {
            AuthMode.PASSWORD, AuthMode.EMAIL -> "登录"
            AuthMode.REGISTER -> "创建账号"
            AuthMode.RESET -> "设置新密码"
        })
    }
}

@Composable
private fun AuthField(
    value: String, change: (String) -> Unit, label: String, secret: Boolean = false,
    enabled: Boolean = true, type: KeyboardType = KeyboardType.Text
) {
    OutlinedTextField(value, change, label = { Text(label) }, enabled = enabled, singleLine = true,
        visualTransformation = if (secret) PasswordVisualTransformation() else VisualTransformation.None,
        keyboardOptions = KeyboardOptions(keyboardType = type), modifier = Modifier.fillMaxWidth().testTag("auth-$label"))
}

@Composable
private fun QqDialog(state: QqState, model: EngineViewModel) {
    var channel by remember(state.channels) { mutableStateOf(state.channels.firstOrNull().orEmpty()) }
    val bitmap = remember(state.qr) {
        state.qr?.substringAfter(',')?.let {
            runCatching {
                val bytes = Base64.decode(it, Base64.NO_WRAP)
                val options = BitmapFactory.Options().apply { inJustDecodeBounds = true }
                BitmapFactory.decodeByteArray(bytes, 0, bytes.size, options)
                if (options.outWidth !in 1..1024 || options.outHeight !in 1..1024) null
                else BitmapFactory.decodeByteArray(bytes, 0, bytes.size)?.asImageBitmap()
            }.getOrNull()
        }
    }
    AlertDialog(onDismissRequest = model::closeQq, title = { Text("连接 QQ 音乐") }, text = {
        Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            if (bitmap != null) Image(bitmap, "QQ 音乐登录二维码", Modifier.size(200.dp).align(Alignment.CenterHorizontally))
            if (state.status.isNotBlank()) Status(state.status)
            if (!state.busy) state.channels.forEach {
                FilterChip(channel == it, { channel = it }, label = {
                    Text(when (it) { "qqmusic" -> "QQ 音乐"; "wechat" -> "微信"; "mobile" -> "手机"; else -> "QQ" })
                })
            }
        }
    }, confirmButton = {
        if (state.channels.isNotEmpty() && !state.busy) {
            TextButton(onClick = { model.startQq(channel) }) { Text("生成二维码") }
        }
    }, dismissButton = { TextButton(onClick = model::closeQq) { Text("取消") } })
}

@Composable
private fun PlayerBar(now: NowPlaying, model: EngineViewModel, loggedIn: Boolean, qq: Boolean, account: () -> Unit) {
    val track = now.track ?: return
    var menu by remember { mutableStateOf(false) }
    var dragging by remember(track) { mutableStateOf(false) }
    var seek by remember(track) { mutableFloatStateOf(0f) }
    val stream = now.stream
    Surface(tonalElevation = 5.dp, modifier = Modifier.fillMaxWidth()) {
        Column(Modifier.navigationBarsPadding().padding(horizontal = 16.dp).padding(top = 8.dp, bottom = 10.dp)) {
            Text(track.title, style = MaterialTheme.typography.titleMedium, maxLines = 2)
            if (stream != null && now.ready && !now.loading) {
                val tier = if (stream.tier == "dolby") "杜比全景声源" else qualityName(stream.tier, stream.source)
                Status(listOf(stream.source.label, tier, stream.sourceTitle).filter { it.isNotBlank() }.joinToString(" · "))
            }
            if (now.loading) Status("正在加载音源")
            now.notice?.let { Status(it) }
            if (now.duration > 0) {
                Slider(value = if (dragging) seek else now.position.toFloat().coerceIn(0f, now.duration.toFloat()),
                    onValueChange = { dragging = true; seek = it },
                    onValueChangeFinished = { model.seek(seek.toLong()); dragging = false },
                    valueRange = 0f..now.duration.toFloat(), modifier = Modifier.fillMaxWidth())
            }
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                TextButton(onClick = { model.move(-1) }) { Text("上一首") }
                TextButton(onClick = {
                    if (!loggedIn) account() else if (track.provider == Provider.QQ && !qq) model.openQq() else model.toggle()
                }, enabled = !now.loading) {
                    Text(if (!loggedIn) "登录播放" else if (track.provider == Provider.QQ && !qq) "连接 QQ"
                        else if (now.playing) "暂停" else "播放")
                }
                TextButton(onClick = { model.move(1) }) { Text("下一首") }
                Box {
                    TextButton(onClick = { menu = true }) { Text("音质") }
                    DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                        (listOf("auto") + track.provider.tiers).forEach {
                            val available = it != "dolby" || now.dolby
                            val name = qualityName(it, track.provider)
                            DropdownMenuItem(onClick = { menu = false; model.quality(it) }, enabled = available,
                                text = { Text(name + if (!available) "（当前输出不可用）" else if (it == now.requested) " ✓" else "") })
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun Status(message: String, error: Boolean = false) {
    Text(message, style = MaterialTheme.typography.bodySmall,
        color = if (error) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite })
}
