package com.rcst20.currentmusic.engine

import android.os.SystemClock
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.autofill.ContentType
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.delay

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun AuthForm(state: AccountState, mode: AuthMode, model: EngineViewModel, changeMode: (AuthMode) -> Unit) {
    // Credentials and verification codes stay in composition memory, never in saved instance state.
    var username by remember { mutableStateOf("") }
    var email by remember { mutableStateOf("") }
    var mobile by remember { mutableStateOf("") }
    var password by remember(mode) { mutableStateOf("") }
    var phone by remember(mode) { mutableStateOf(false) }
    var code by remember(mode, phone) { mutableStateOf("") }
    var remaining by remember { mutableLongStateOf(0) }
    var sending by remember(mode) { mutableStateOf(false) }
    var submitting by remember(mode) { mutableStateOf(false) }
    val codeFocus = remember { FocusRequester() }
    val enabled = !state.busy
    val registration = mode == AuthMode.REGISTER
    val usesContact = mode != AuthMode.PASSWORD
    val contact = if (phone) mobile else email
    val focus = LocalFocusManager.current
    val uri = LocalUriHandler.current
    val scale = LocalDensity.current.fontScale
    LaunchedEffect(state.retryAt) {
        do {
            remaining = ((state.retryAt - SystemClock.elapsedRealtime() + 999) / 1000).coerceAtLeast(0)
            if (remaining > 0) delay(250)
        } while (remaining > 0)
    }
    LaunchedEffect(state.busy, state.retryAt, state.message) {
        if (!state.busy) {
            if (usesContact && sending && state.message == "验证码已发送") codeFocus.requestFocus()
            sending = false; submitting = false
        }
    }
    val valid = when (mode) {
        AuthMode.PASSWORD -> username.isNotBlank() && password.isNotBlank()
        AuthMode.EMAIL -> contact.isNotBlank() && code.isNotBlank()
        AuthMode.REGISTER -> username.trim().length in 2..24 && password.length in 6..64 && contact.isNotBlank() && code.isNotBlank()
        AuthMode.RESET -> password.length in 6..64 && contact.isNotBlank() && code.isNotBlank()
    }
    val submit = {
        if (enabled && valid) {
            focus.clearFocus(); submitting = true
            val id = username.trim(); val address = contact.trim(); val verification = code.trim()
            when (mode) {
                AuthMode.PASSWORD -> model.login("login", json("username" to id, "password" to password))
                AuthMode.EMAIL -> model.login("login/email", json("email" to address, "code" to verification))
                AuthMode.REGISTER -> model.login("register", json("username" to id, "password" to password,
                    (if (phone) "phone" else "email") to address, (if (phone) "phoneCode" else "emailCode") to verification))
                AuthMode.RESET -> model.reset(address, verification, password) { changeMode(AuthMode.PASSWORD) }
            }
        }
    }
    val send = {
        if (enabled && contact.isNotBlank() && remaining == 0L) {
            val path = when (mode) {
                AuthMode.EMAIL -> "login/email/code"
                AuthMode.RESET -> "password/code"
                AuthMode.REGISTER -> if (phone) "phone/code" else "email/code"
                AuthMode.PASSWORD -> ""
            }
            if (path.isNotBlank()) { sending = true; model.sendCode(path, if (phone) "phone" else "email", contact) }
        }
    }
    BoxWithConstraints(Modifier.fillMaxWidth()) {
        val inlineSend = maxWidth >= 280.dp && scale <= 1.2f
        Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
            if (registration || mode == AuthMode.PASSWORD) AuthField(username, { username = it },
                if (registration) "用户名" else "用户名或手机号", R.drawable.ic_user, enabled = enabled,
                hint = if (registration) "2–24 个字符" else null,
                error = if (registration && username.isNotBlank() && username.trim().length !in 2..24) "用户名需为 2–24 个字符" else null,
                autofill = if (registration) ContentType.NewUsername else ContentType.Username, identity = "${mode.name}:username")
            if (registration && state.sms) {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilterChip(!phone, { phone = false }, { Text("邮箱注册") }, enabled = enabled, shape = RoundedCornerShape(12.dp))
                    FilterChip(phone, { phone = true }, { Text("短信注册") }, enabled = enabled, shape = RoundedCornerShape(12.dp))
                }
            }
            if (usesContact) {
                AuthField(contact, { if (phone) mobile = it else email = it }, if (phone) "手机号" else "邮箱地址",
                    if (phone) R.drawable.ic_devices else R.drawable.ic_mail, enabled = enabled,
                    type = if (phone) KeyboardType.Phone else KeyboardType.Email,
                    autofill = if (phone) ContentType.PhoneNumber else ContentType.EmailAddress, identity = "${mode.name}:$phone:contact")
                val sendEnabled = enabled && contact.isNotBlank() && remaining == 0L
                AuthField(code, { code = it }, "验证码", R.drawable.ic_shield, enabled = enabled, type = KeyboardType.Number,
                    modifier = Modifier.focusRequester(codeFocus), action = if (mode == AuthMode.EMAIL) ImeAction.Done else ImeAction.Next,
                    onDone = submit, identity = "${mode.name}:$phone:code",
                    trailing = if (inlineSend) ({
                        TextButton(onClick = send, enabled = sendEnabled,
                            modifier = Modifier.padding(end = 4.dp).apiHelp(ApiTopic.auth(mode))) {
                            if (state.busy && sending) CircularProgressIndicator(Modifier.size(16.dp), strokeWidth = 2.dp, color = LocalContentColor.current)
                            else Text(if (remaining > 0) "$remaining 秒" else "获取验证码")
                        }
                    }) else null)
                if (!inlineSend) FilledTonalButton(onClick = send, enabled = sendEnabled,
                    modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp).apiHelp(ApiTopic.auth(mode)), shape = RoundedCornerShape(14.dp)) {
                    Text(if (state.busy && sending) "正在发送…" else if (remaining > 0) "$remaining 秒后可重发" else "获取验证码")
                }
            }
            if (mode != AuthMode.EMAIL) AuthField(password, { password = it }, if (mode == AuthMode.RESET) "新密码" else "密码", R.drawable.ic_key,
                secret = true, enabled = enabled, type = KeyboardType.Password, action = ImeAction.Done, onDone = submit,
                hint = if (registration || mode == AuthMode.RESET) "6–64 位字符" else null,
                error = if ((registration || mode == AuthMode.RESET) && password.isNotBlank() && password.length !in 6..64) "密码需为 6–64 位字符" else null,
                autofill = if (registration || mode == AuthMode.RESET) ContentType.NewPassword else ContentType.Password,
                identity = "${mode.name}:password")
            if (mode == AuthMode.PASSWORD || mode == AuthMode.EMAIL) TextButton(onClick = { changeMode(AuthMode.RESET) },
                enabled = enabled, modifier = Modifier.align(Alignment.End).apiHelp(ApiTopic.auth(AuthMode.RESET)), contentPadding = PaddingValues(0.dp)) {
                Text("忘记密码？")
            }
            state.message?.let { AuthNotice(it) }
            Button(enabled = enabled && valid, onClick = submit, modifier = Modifier.fillMaxWidth().heightIn(min = 56.dp)
                .testTag("submit-auth").apiHelp(ApiTopic.auth(mode)), shape = RoundedCornerShape(16.dp)) {
                if (state.busy && submitting) {
                    CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp, color = LocalContentColor.current)
                    Spacer(Modifier.width(10.dp))
                }
                Text(if (state.busy && submitting) when (mode) {
                    AuthMode.PASSWORD, AuthMode.EMAIL -> "正在登录…"
                    AuthMode.REGISTER -> "正在创建…"
                    AuthMode.RESET -> "正在更新…"
                } else when (mode) {
                    AuthMode.PASSWORD, AuthMode.EMAIL -> "登录并继续"
                    AuthMode.REGISTER -> "创建账号"
                    AuthMode.RESET -> "设置新密码"
                })
            }
            if (registration) {
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(0.dp)) {
                    TextButton(onClick = { uri.openUri("https://music.20110208.xyz/app/#/legal/terms") }, modifier = Modifier.apiHelp(ApiTopic.POLICY)) { Text("用户协议") }
                    TextButton(onClick = { uri.openUri("https://music.20110208.xyz/app/#/legal/privacy") }, modifier = Modifier.apiHelp(ApiTopic.POLICY)) { Text("隐私政策") }
                }
            }
        }
    }
}
