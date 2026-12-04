package com.rcst20.currentmusic.engine

import android.app.Activity
import android.content.Intent
import android.graphics.Bitmap
import android.net.Uri
import android.os.Build
import android.os.SystemClock
import android.view.WindowManager
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.unit.dp
import com.google.zxing.BarcodeFormat
import com.google.zxing.qrcode.QRCodeWriter
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject

@Composable private fun ProtectSecrets(enabled: Boolean) {
    val window = (LocalContext.current as? Activity)?.window
    DisposableEffect(window, enabled) {
        val prior = window?.attributes?.flags?.and(WindowManager.LayoutParams.FLAG_SECURE) != 0
        if (enabled) window?.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
        onDispose { if (enabled && !prior) window?.clearFlags(WindowManager.LayoutParams.FLAG_SECURE) }
    }
}
@Composable private fun SecretQr(content: String) {
    val bitmap by produceState<Bitmap?>(null, content) {
        value = withContext(Dispatchers.Default) {
            runCatching {
                val matrix = QRCodeWriter().encode(content, BarcodeFormat.QR_CODE, 256, 256)
                Bitmap.createBitmap(256, 256, Bitmap.Config.ARGB_8888).apply {
                    val pixels = IntArray(256 * 256) { i -> if (matrix[i % 256, i / 256]) android.graphics.Color.BLACK else android.graphics.Color.WHITE }
                    setPixels(pixels, 0, 256, 0, 0, 256, 256)
                }
            }.getOrNull()
        }
    }
    bitmap?.let { Image(it.asImageBitmap(), "验证器绑定二维码", Modifier.size(224.dp)) }
}

@Composable internal fun TotpEditor(client: AccountClient) {
    var setup by remember { mutableStateOf<JSONObject?>(null) }
    var expires by remember { mutableLongStateOf(0) }
    var recovery by remember { mutableStateOf(emptyList<String>()) }
    var password by remember { mutableStateOf("") }; var code by remember { mutableStateOf("") }
    val action = rememberAccountAction(); val context = LocalContext.current
    ProtectSecrets(setup != null || recovery.isNotEmpty())
    when {
        recovery.isNotEmpty() -> {
            AccountBody {
                Text("保存一次性恢复码", style = MaterialTheme.typography.headlineSmall)
                Text("仅在这里展示。每枚只能使用一次，请保存到自己的安全位置，完成后关闭页面。")
                SelectionContainer { Text(recovery.joinToString("\n"), style = MaterialTheme.typography.bodyLarge) }
                AccountButton("复制恢复码", ApiTopic.TWO_FACTOR, icon = R.drawable.ic_key) { val clip = android.content.ClipData.newPlainText("流声账号恢复码", recovery.joinToString("\n"))
                    clip.description.extras = android.os.PersistableBundle().apply { putBoolean("android.content.extra.IS_SENSITIVE", true) }
                    (context.getSystemService(android.content.Context.CLIPBOARD_SERVICE) as android.content.ClipboardManager).setPrimaryClip(clip) }
                AccountButton("已保存，关闭恢复码", ApiTopic.TWO_FACTOR) { recovery = emptyList() }
            }
        }
        setup != null -> {
            val current = requireNotNull(setup); val remaining = cooldownSeconds(expires)
            AccountBody {
                Text("使用验证器扫码，或手动输入密钥。")
                SecretQr(current.value("uri"))
                SelectionContainer { Text(current.value("secret")) }
                Text(if (remaining > 0) "绑定请求剩余 ${remaining / 60} 分 ${remaining % 60} 秒" else "绑定请求已过期，请重新开始")
                TextButton(onClick = {
                    val uri = Uri.parse(current.value("uri"))
                    if (uri.scheme == "otpauth" && uri.host == "totp") runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, uri)) }
                        .onFailure { action.message = "未找到验证器，可扫码或手动输入密钥" }
                }, modifier = Modifier.apiHelp(ApiTopic.TWO_FACTOR)) { Text("在验证器中打开") }
                AccountField(code, { code = it }, "验证器 6 位验证码", secret = true, limit = 6, enabled = !action.busy)
                AccountButton("验证并开启", ApiTopic.TWO_FACTOR, !action.busy && remaining > 0 && code.matches(Regex("[0-9]{6}"))) {
                    action.run {
                        val result = client.enableTotp(code)
                        val codes = result.optJSONArray("recoveryCodes")
                        recovery = (0 until (codes?.length() ?: 0)).mapNotNull { codes?.optString(it) }.filter(String::isNotBlank)
                        setup = null; code = ""; password = ""
                        if (recovery.isEmpty()) "已开启验证器，请检查账号安全状态" else null
                    }
                }
                TextButton(onClick = { setup = null; code = "" }, enabled = !action.busy, modifier = Modifier.apiHelp(ApiTopic.TWO_FACTOR)) { Text("重新开始") }
                AccountMessage(action)
            }
        }
        else -> AccountData(client, client::security) { state, reload ->
            val enabled = state.optBoolean("enabled"); val question = state.optBoolean("securityQuestionEnabled")
            AccountBody {
                Text(if (enabled) "验证器保护已开启" else "开启验证器保护", style = MaterialTheme.typography.titleLarge)
                Text(if (enabled) "剩余恢复码：${state.optInt("recoveryCodesRemaining")}" else "登录时除密码外，还需输入验证器验证码。开启后其他设备需重新登录。")
                if (question) Text("当前已开启密保问题，请先关闭密保，再绑定验证器。")
                AccountField(password, { password = it }, "当前密码", true, enabled = !action.busy)
                if (enabled) AccountField(code, { code = it }, "验证码或恢复码", true, enabled = !action.busy)
                AccountButton(if (enabled) "验证并关闭验证器" else "获取绑定二维码", ApiTopic.TWO_FACTOR,
                    !action.busy && !question && password.isNotBlank() && (!enabled || code.isNotBlank())) {
                    action.run {
                        try {
                            if (enabled) { client.disableTotp(password, code); code = ""; reload(); "验证器保护已关闭" }
                            else {
                                val r = client.setupTotp(password)
                                if (r.value("secret").isBlank() || r.value("uri").isBlank()) throw ApiError(502, "totp_setup", null, "服务未返回有效绑定信息")
                                expires = SystemClock.elapsedRealtime() + r.optLong("expiresIn", 600).coerceIn(1, 600) * 1000
                                setup = r; code = ""; null
                            }
                        } finally { password = "" }
                    }
                }
                AccountMessage(action)
            }
        }
    }
}

@Composable internal fun QuestionEditor(client: AccountClient) {
    AccountData(client, client::security) { state, reload ->
        val enabled = state.optBoolean("securityQuestionEnabled"); val totp = state.optBoolean("enabled")
        var password by remember { mutableStateOf("") }; var question by remember { mutableStateOf("") }
        var answer by remember { mutableStateOf("") }; var confirmation by remember { mutableStateOf("") }
        val action = rememberAccountAction()
        AccountBody {
            Text(if (enabled) "密保问题已开启" else "设置登录密保问题", style = MaterialTheme.typography.titleLarge)
            Text("密保与验证器二选一。启停后其他设备需重新登录；找回密码不会关闭密保。")
            if (totp) Text("当前已开启验证器，请先关闭验证器，再设置密保问题。")
            if (enabled) Text(state.value("securityQuestion"))
            else AccountField(question, { question = it }, "问题（4–100 字）", limit = 100, enabled = !action.busy)
            AccountField(password, { password = it }, "当前密码", true, enabled = !action.busy)
            AccountField(answer, { answer = it }, if (enabled) "原密保答案" else "设置答案（2–128 字）", true, enabled = !action.busy)
            if (!enabled) AccountField(confirmation, { confirmation = it }, "确认答案", true, enabled = !action.busy)
            AccountButton(if (enabled) "验证并关闭密保" else "开启登录密保", ApiTopic.SECURITY_QUESTION,
                !action.busy && !totp && password.isNotBlank() && answer.trim().length in 2..128 &&
                    (enabled || (question.trim().length in 4..100 && answer == confirmation))) {
                action.run {
                    try {
                        client.question(!enabled, password, question, answer)
                        answer = ""; confirmation = ""; reload()
                        if (enabled) "密保问题已关闭" else "密保问题已开启"
                    } finally { password = "" }
                }
            }
            AccountMessage(action)
        }
    }
}

@Composable internal fun PasskeyEditor(client: AccountClient) {
    AccountData(client, client::passkeys) { data, reload ->
        val keys = data.optJSONArray("keys")?.objects().orEmpty()
        var name by remember { mutableStateOf("") }; var password by remember { mutableStateOf("") }
        var factor by remember { mutableStateOf("") }; var pending by remember { mutableStateOf<JSONObject?>(null) }
        val context = LocalContext.current; val action = rememberAccountAction()
        AccountBody {
            Text("通过指纹、人脸、设备锁屏或安全密钥登录。当前凭据域：music.20110208.xyz。")
            if (keys.isEmpty()) Text("尚未绑定通行密钥")
            keys.forEach { key ->
                ListItem(headlineContent = { Text(key.value("name").ifBlank { "通行密钥" }) },
                    supportingContent = { Text("${key.value("rp")}\n绑定：${accountDate(key.optLong("created"))}\n最近使用：${accountDate(key.optLong("last_used"))}") },
                    leadingContent = { Icon(androidx.compose.ui.res.painterResource(R.drawable.ic_key), null) },
                    trailingContent = { TextButton(onClick = { pending = key }, enabled = !action.busy,
                        modifier = Modifier.apiHelp(ApiTopic.PASSKEYS)) { Text("撤销") } })
            }
            AccountField(name, { name = it }, "密钥名称", limit = 64, enabled = !action.busy)
            AccountField(password, { password = it }, "当前密码", true, enabled = !action.busy)
            AccountField(factor, { factor = it }, "已启用的验证码或密保答案；未开启可留空", true, enabled = !action.busy)
            if (Build.VERSION.SDK_INT < 28) Text("此设备暂不支持创建通行密钥，已有密钥仍可撤销。")
            AccountButton("绑定通行密钥", ApiTopic.PASSKEYS, !action.busy && password.isNotBlank() && Build.VERSION.SDK_INT >= 28, R.drawable.ic_key) {
                action.run {
                    try {
                        val bridge = PasskeyBridge(context)
                        val start = client.beginPasskey(password, factor, bridge.origin)
                        password = ""; factor = ""
                        val credential = bridge.create(start.getJSONObject("publicKey"))
                        client.finishPasskey(start.getString("challengeToken"), credential, name, bridge.origin)
                        name = ""; reload(); "通行密钥已绑定"
                    } finally { password = ""; factor = "" }
                }
            }
            AccountMessage(action)
        }
        pending?.let { key -> AlertDialog(onDismissRequest = { if (!action.busy) pending = null },
            title = { Text("撤销通行密钥？") }, text = { Column {
                Text("将撤销「${key.value("name").ifBlank { "通行密钥" }}」。")
                AccountField(password, { password = it }, "当前密码", true, enabled = !action.busy)
                AccountField(factor, { factor = it }, "已启用的验证码或密保答案", true, enabled = !action.busy)
                AccountMessage(action)
            } },
            confirmButton = { TextButton(onClick = {
                action.run {
                    try { client.deletePasskey(key.value("id"), password, factor, PasskeyBridge(context).origin); pending = null; reload(); "通行密钥已撤销" }
                    finally { password = ""; factor = "" }
                }
            }, enabled = !action.busy && password.isNotBlank(), modifier = Modifier.apiHelp(ApiTopic.PASSKEYS)) { Text("验证并撤销") } },
            dismissButton = { TextButton(onClick = { pending = null }, enabled = !action.busy) { Text("取消") } }) }
    }
}
