package com.rcst20.currentmusic.engine

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.autofill.ContentType
import androidx.compose.ui.focus.FocusDirection
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.contentType
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.launch

@Composable
internal fun AccountPanel(
    state: AccountState, qq: QqState, mode: AuthMode, changeMode: (AuthMode) -> Unit,
    model: EngineViewModel, devices: () -> Unit, platform: (Provider) -> Unit, accountCenter: () -> Unit,
    editProfile: () -> Unit, library: () -> Unit, brand: String = "OpenCM",
    footprint: () -> Unit = {}, assets: () -> Unit = {}, cloud: () -> Unit = {}, memberHub: () -> Unit = {}
) {
    val user = state.user
    if (user != null && !state.checking) {
        Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(shellContentPadding(horizontal = 16.dp, extraTop = 8.dp, extraBottom = 24.dp)),
            verticalArrangement = Arrangement.spacedBy(12.dp)) {
            if (state.busy) LinearProgressIndicator(Modifier.fillMaxWidth())
            ProfileOverview(user, state, qq, model, editProfile, library, accountCenter, devices, platform, footprint, assets, cloud, memberHub)
            state.message?.let { Status(it) }
        }
        return
    }
    BackHandler(enabled = !state.busy && (state.challenge != null || mode != AuthMode.PASSWORD)) {
        if (state.challenge != null) model.clearChallenge() else changeMode(AuthMode.PASSWORD)
    }
    val context = LocalContext.current
    val focus = LocalFocusManager.current
    val scope = rememberCoroutineScope()
    val selectMode: (AuthMode) -> Unit = { focus.clearFocus(); changeMode(it) }
    BoxWithConstraints(Modifier.fillMaxSize()) {
        val compact = maxHeight < 500.dp
        val shell = LocalShellPadding.current
        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
            Column(Modifier.widthIn(max = 520.dp).fillMaxWidth().verticalScroll(rememberScrollState())
                .padding(start = 20.dp, end = 20.dp, top = shell.calculateTopPadding() + if (compact) 12.dp else 24.dp, bottom = shell.calculateBottomPadding() + 28.dp),
                verticalArrangement = Arrangement.spacedBy(if (compact) 18.dp else 24.dp)) {
                if (state.checking) {
                    CircularProgressIndicator(Modifier.align(Alignment.CenterHorizontally).padding(24.dp))
                    Text("正在恢复账号…", Modifier.align(Alignment.CenterHorizontally), color = MaterialTheme.colorScheme.onSurfaceVariant)
                } else {
                    AuthHeader(mode, state.challenge != null, brand)
                    Surface(shape = RoundedCornerShape(26.dp), color = MaterialTheme.colorScheme.surfaceContainerLow,
                        contentColor = MaterialTheme.colorScheme.onSurface) {
                        Column(Modifier.fillMaxWidth().padding(if (compact) 18.dp else 22.dp), verticalArrangement = Arrangement.spacedBy(18.dp)) {
                            if (state.busy) LinearProgressIndicator(Modifier.fillMaxWidth())
                            val challenge = state.challenge
                            when {
                                challenge != null -> key(challenge.token) { AuthVerification(state, model) }
                                else -> {
                                    if (mode == AuthMode.RESET) {
                                        TextButton(onClick = { selectMode(AuthMode.PASSWORD) }, enabled = !state.busy,
                                            contentPadding = PaddingValues(0.dp), modifier = Modifier.apiHelp(ApiTopic.auth(mode))) {
                                            Icon(painterResource(R.drawable.ic_back), null, Modifier.size(18.dp))
                                            Spacer(Modifier.width(6.dp)); Text("返回登录")
                                        }
                                    } else AuthModeTabs(listOf(AuthMode.PASSWORD, AuthMode.REGISTER),
                                        if (mode == AuthMode.REGISTER) AuthMode.REGISTER else AuthMode.PASSWORD,
                                        enabled = !state.busy, prominent = true, select = selectMode)
                                    if (mode == AuthMode.PASSWORD || mode == AuthMode.EMAIL) AuthModeTabs(
                                        listOf(AuthMode.PASSWORD, AuthMode.EMAIL), mode, !state.busy, select = selectMode)
                                    AuthForm(state, mode, model, selectMode)
                                }
                            }
                        }
                    }
                    if (state.challenge == null && mode in listOf(AuthMode.PASSWORD, AuthMode.EMAIL)) {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                            HorizontalDivider(Modifier.weight(1f), color = MaterialTheme.colorScheme.outlineVariant)
                            Text("其他登录方式", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            HorizontalDivider(Modifier.weight(1f), color = MaterialTheme.colorScheme.outlineVariant)
                        }
                        OutlinedButton(onClick = { focus.clearFocus(); scope.launch { model.loginPasskey(context) } }, enabled = !state.busy,
                            modifier = Modifier.fillMaxWidth().heightIn(min = 52.dp).apiHelp(ApiTopic.PASSKEYS), shape = RoundedCornerShape(16.dp)) {
                            Icon(painterResource(R.drawable.ic_key), null, Modifier.size(20.dp))
                            Spacer(Modifier.width(8.dp)); Text("使用通行密钥登录")
                        }
                    }
                    Text("影视与音乐共用 Current 账号", style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.align(Alignment.CenterHorizontally))
                }
            }
        }
    }
}

@Composable
private fun AuthHeader(mode: AuthMode, challenge: Boolean, brand: String) {
    Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Surface(shape = RoundedCornerShape(16.dp), color = MaterialTheme.colorScheme.primaryContainer) {
                Icon(painterResource(if (brand == "OpenCT") R.drawable.ic_tv else R.drawable.ic_music), null,
                    Modifier.padding(13.dp).size(24.dp), tint = MaterialTheme.colorScheme.onPrimaryContainer)
            }
            Text("Current 账号", style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(when { challenge -> "完成身份验证"; mode == AuthMode.REGISTER -> "创建你的账号"; mode == AuthMode.RESET -> "找回密码"; else -> "欢迎回来" },
                style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.SemiBold)
            Text(when {
                challenge -> "再完成一步验证，即可继续登录。"
                mode == AuthMode.REGISTER -> "收藏喜欢的内容，让观看与聆听都有迹可循。"
                mode == AuthMode.RESET -> "验证邮箱后，为账号设置新的密码。"
                brand == "OpenCT" -> "登录后收藏影片，继续上次的观看。"
                else -> "登录后连接音乐与歌单，继续上次的聆听。"
            }, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

@Composable
internal fun AuthModeTabs(options: List<AuthMode>, selected: AuthMode, enabled: Boolean, prominent: Boolean = false, select: (AuthMode) -> Unit) {
    Surface(shape = RoundedCornerShape(16.dp), color = if (prominent) MaterialTheme.colorScheme.surfaceContainer else MaterialTheme.colorScheme.surfaceContainerLow) {
        Row(Modifier.fillMaxWidth().selectableGroup().padding(if (prominent) 4.dp else 0.dp), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            options.forEach { item ->
                val active = item == selected
                Surface(onClick = { if (!active) select(item) }, enabled = enabled, modifier = Modifier.weight(1f), shape = RoundedCornerShape(12.dp),
                    selected = active,
                    color = if (active) MaterialTheme.colorScheme.primaryContainer else if (prominent) MaterialTheme.colorScheme.surfaceContainer else MaterialTheme.colorScheme.surfaceContainerLow,
                    contentColor = if (active) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSurfaceVariant) {
                    Box(Modifier.heightIn(min = 44.dp).padding(horizontal = 8.dp, vertical = 12.dp), contentAlignment = Alignment.Center) {
                        Text(if (prominent && item == AuthMode.PASSWORD) "登录" else item.label,
                            style = MaterialTheme.typography.labelLarge, fontWeight = if (active) FontWeight.SemiBold else FontWeight.Normal)
                    }
                }
            }
        }
    }
}

@Composable
internal fun AuthField(value: String, change: (String) -> Unit, label: String, icon: Int,
    secret: Boolean = false, enabled: Boolean = true, type: KeyboardType = KeyboardType.Text,
    hint: String? = null, error: String? = null, autofill: ContentType? = null,
    action: ImeAction = ImeAction.Next, onDone: () -> Unit = {}, identity: String = label,
    modifier: Modifier = Modifier, trailing: (@Composable () -> Unit)? = null) {
    var visible by remember(identity) { mutableStateOf(false) }
    var focusedOnce by remember(identity) { mutableStateOf(false) }
    var blurred by remember(identity) { mutableStateOf(false) }
    val focus = LocalFocusManager.current
    val secretLabel = if (label.contains("密码")) "密码" else "内容"
    val showError = blurred && error != null
    val supporting = if (showError) error else hint
    val supportingContent: (@Composable () -> Unit)? = if (supporting == null) null else { { Text(supporting) } }
    OutlinedTextField(value, change, enabled = enabled, singleLine = true, label = { Text(label) },
        leadingIcon = { Icon(painterResource(icon), null, Modifier.size(20.dp)) },
        trailingIcon = if (secret) ({
            IconButton(onClick = { visible = !visible }, enabled = enabled) {
                Icon(painterResource(if (visible) R.drawable.ic_eye_off else R.drawable.ic_eye),
                    if (visible) "隐藏$secretLabel" else "显示$secretLabel", Modifier.size(21.dp))
            }
        }) else trailing,
        isError = showError, supportingText = supportingContent,
        shape = RoundedCornerShape(16.dp),
        colors = OutlinedTextFieldDefaults.colors(unfocusedContainerColor = MaterialTheme.colorScheme.surface,
            focusedContainerColor = MaterialTheme.colorScheme.surface, disabledContainerColor = MaterialTheme.colorScheme.surface,
            unfocusedBorderColor = MaterialTheme.colorScheme.outlineVariant),
        visualTransformation = if (secret && !visible) PasswordVisualTransformation() else VisualTransformation.None,
        keyboardOptions = KeyboardOptions(keyboardType = type, imeAction = action),
        keyboardActions = KeyboardActions(onNext = { focus.moveFocus(FocusDirection.Down) }, onDone = { onDone() }),
        modifier = modifier.fillMaxWidth().testTag("auth-$label").onFocusChanged {
            if (it.isFocused) focusedOnce = true else if (focusedOnce) blurred = true
        }.then(if (autofill != null) Modifier.semantics { contentType = autofill } else Modifier))
}

@Composable
internal fun AuthNotice(message: String) {
    Surface(shape = RoundedCornerShape(14.dp), color = MaterialTheme.colorScheme.surfaceContainerHigh,
        contentColor = MaterialTheme.colorScheme.onSurface) {
        Row(Modifier.fillMaxWidth().padding(14.dp), horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.Top) {
            Icon(painterResource(R.drawable.ic_messages), null, Modifier.size(18.dp), tint = MaterialTheme.colorScheme.primary)
            Text(message, style = MaterialTheme.typography.bodyMedium,
                modifier = Modifier.weight(1f).semantics { liveRegion = LiveRegionMode.Polite })
        }
    }
}

@Composable
private fun AuthVerification(state: AccountState, model: EngineViewModel) {
    val challenge = state.challenge ?: return
    var answer by remember { mutableStateOf("") }
    val focus = LocalFocusManager.current
    val submit = {
        if (!state.busy && answer.isNotBlank()) { focus.clearFocus(); model.verify(answer.trim()) }
    }
    Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
        Text(challenge.question ?: "输入验证器验证码或恢复码", style = MaterialTheme.typography.titleMedium)
        AuthField(answer, { answer = it }, if (challenge.question == null) "验证码 / 恢复码" else "密保答案", R.drawable.ic_shield,
            secret = true, type = KeyboardType.Password, enabled = !state.busy, action = ImeAction.Done, onDone = submit)
        state.message?.let { AuthNotice(it) }
        Button(onClick = submit, enabled = !state.busy && answer.isNotBlank(),
            modifier = Modifier.fillMaxWidth().heightIn(min = 56.dp).apiHelp(ApiTopic.ACCOUNT), shape = RoundedCornerShape(16.dp)) {
            if (state.busy) { CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp, color = LocalContentColor.current); Spacer(Modifier.width(10.dp)) }
            Text(if (state.busy) "正在验证…" else "验证并登录")
        }
        TextButton(onClick = model::clearChallenge, enabled = !state.busy, modifier = Modifier.align(Alignment.CenterHorizontally)) { Text("返回登录") }
    }
}
