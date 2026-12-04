package com.rcst20.currentmusic.engine

import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import org.json.JSONObject

@Composable internal fun AccountDevices(client: AccountClient) {
    AccountData(client, client::sessions) { data, reload ->
        val sessions = data.optJSONArray("sessions")?.objects().orEmpty()
        val action = rememberAccountAction()
        var pending by remember { mutableStateOf<JSONObject?>(null) }
        var others by remember { mutableStateOf(false) }
        AccountBody {
            Text("已登录 ${sessions.size} 台设备", style = MaterialTheme.typography.titleLarge)
            if (sessions.count { !it.optBoolean("current") } > 0) AccountButton("退出其他设备", ApiTopic.REVOKE_OTHERS,
                !action.busy, R.drawable.ic_logout) { others = true }
            sessions.forEach { device ->
                ListItem(headlineContent = { Text(device.value("device").ifBlank { "未知设备" }) },
                    supportingContent = { Text("${if (device.optBoolean("current")) "当前设备 · " else ""}${device.value("platform")}\n登录：${accountDate(device.optLong("createdAt"))}\n最近使用：${accountDate(device.optLong("lastSeen"))}") },
                    leadingContent = { Icon(painterResource(R.drawable.ic_devices), null) },
                    trailingContent = { if (!device.optBoolean("current")) TextButton(onClick = { pending = device }, enabled = !action.busy,
                        modifier = Modifier.apiHelp(ApiTopic.REVOKE_DEVICE)) { Text("退出") } })
            }
            AccountMessage(action)
        }
        if (pending != null || others) AlertDialog(onDismissRequest = { if (!action.busy) { pending = null; others = false } },
            title = { Text(if (others) "退出其他设备？" else "退出此设备？") },
            text = { Column { Text(if (others) "保留当前设备，其他设备需要重新登录。" else "「${pending?.value("device")}"需要重新登录。与该会话关联的应用授权也会失效。"); AccountMessage(action) } },
            confirmButton = { TextButton(enabled = !action.busy, onClick = {
                action.run {
                    if (others) client.revokeOthers() else client.revokeSession(requireNotNull(pending).value("id"))
                    pending = null; others = false; reload(); "设备会话已退出"
                }
            }, modifier = Modifier.apiHelp(if (others) ApiTopic.REVOKE_OTHERS else ApiTopic.REVOKE_DEVICE)) { Text("确认退出") } },
            dismissButton = { TextButton(enabled = !action.busy, onClick = { pending = null; others = false }) { Text("取消") } })
    }
}

@Composable internal fun GrantsPage(client: AccountClient) {
    AccountData(client, client::grants) { data, reload ->
        val grants = data.optJSONArray("grants")?.objects().orEmpty()
        var pending by remember { mutableStateOf<JSONObject?>(null) }
        val action = rememberAccountAction()
        AccountBody {
            Text("已授权的应用", style = MaterialTheme.typography.titleLarge)
            if (grants.isEmpty()) Text("尚无应用授权")
            grants.forEach { grant ->
                val scopes = grant.optJSONArray("scopes")?.objects().orEmpty()
                ListItem(headlineContent = { Text(grant.value("app")) },
                    leadingContent = { Icon(painterResource(R.drawable.ic_key), null) },
                    supportingContent = { Text("${scopes.joinToString("、") { it.value("label").ifBlank { it.value("scope") } }}\n${grant.value("device")} · ${grant.value("platform")}\n最近使用：${accountDate(grant.optLong("lastUsed"))}") },
                    trailingContent = { TextButton(onClick = { pending = grant }, enabled = !action.busy,
                        modifier = Modifier.apiHelp(ApiTopic.REVOKE_GRANT)) { Text("解除") } })
            }
            AccountMessage(action)
        }
        pending?.let { grant -> AlertDialog(onDismissRequest = { if (!action.busy) pending = null },
            title = { Text("解除应用授权？") }, text = { Column { Text("「${grant.value("app")}"将无法继续使用此授权。"); AccountMessage(action) } },
            confirmButton = { TextButton(onClick = { action.run { client.revokeGrant(grant.value("id")); pending = null; reload(); "授权已解除" } },
                enabled = !action.busy, modifier = Modifier.apiHelp(ApiTopic.REVOKE_GRANT)) { Text("解除授权") } },
            dismissButton = { TextButton(onClick = { pending = null }, enabled = !action.busy) { Text("取消") } }) }
    }
}

@Composable internal fun AuthorizationPage(client: AccountClient, incoming: AuthorizationRequest?, completed: () -> Unit) {
    var input by remember { mutableStateOf("") }
    var request by remember(incoming) { mutableStateOf(incoming) }
    var inputError by remember { mutableStateOf<String?>(null) }
    val current = request
    if (current == null) {
        AccountBody {
            Text("打开应用发来的授权链接，核对应用与权限后再决定是否同意。")
            AccountField(input, { input = it }, "流声引擎授权链接", limit = 8192, singleLine = false)
            inputError?.let { Status(it, true) }
            AccountButton("读取授权请求", ApiTopic.PASSPORT_AUTHORIZE, input.isNotBlank(), R.drawable.ic_link) {
                request = runCatching { AuthorizationRequest.parse(input) }.getOrElse { inputError = "链接无效，请使用官方流声域名的授权链接"; null }
            }
        }
        return
    }
    key(current) {
        AccountData(client, { client.authorize(current) }) { info, _ ->
            val context = LocalContext.current
            val action = rememberAccountAction()
            var returned by remember { mutableStateOf<String?>(null) }
            val app = info.optJSONObject("app") ?: JSONObject()
            val scopes = info.optJSONArray("scopes")?.objects().orEmpty()
            val submit: (Boolean) -> Unit = { approve ->
                action.run {
                    val result = client.approve(current.copy(params = current.params + ("scope" to info.value("scope"))), approve)
                    val target = current.verifiedReturn(info.value("redirectUri"), result.value("redirect"))
                    returned = target
                    runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(target)).addCategory(Intent.CATEGORY_BROWSABLE)) }
                        .onSuccess { completed() }
                    if (approve) "授权已完成，可返回应用" else "已拒绝授权，可返回应用"
                }
            }
            AccountBody {
                Text(app.value("name").ifBlank { "应用授权" }, style = MaterialTheme.typography.headlineSmall)
                Text("使用账号：${info.optJSONObject("user")?.value("nickname").orEmpty()}")
                Text("返回地址：${Uri.parse(info.value("redirectUri")).host.orEmpty()}", style = MaterialTheme.typography.bodyMedium)
                if (app.optBoolean("firstParty")) Text("官方应用")
                scopes.forEach { scope ->
                    ListItem(headlineContent = { Text(scope.value("label").ifBlank { scope.value("scope") }) },
                        supportingContent = { Text(scope.value("desc") + if (scope.optBoolean("already")) "（已授权）" else "") },
                        leadingContent = { Icon(painterResource(R.drawable.ic_shield), null) }, modifier = Modifier.apiHelp(ApiTopic.PASSPORT_AUTHORIZE))
                }
                if (returned == null) {
                    AccountButton("同意并返回", ApiTopic.PASSPORT_APPROVE, !action.busy, R.drawable.ic_key) { submit(true) }
                    TextButton(onClick = { submit(false) }, enabled = !action.busy, modifier = Modifier.apiHelp(ApiTopic.PASSPORT_APPROVE)) { Text("拒绝并返回") }
                }
                returned?.let { target -> AccountButton("返回应用", ApiTopic.PASSPORT_AUTHORIZE, icon = R.drawable.ic_back) {
                    runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(target)).addCategory(Intent.CATEGORY_BROWSABLE)) }.onSuccess { completed() }
                } }
                AccountMessage(action)
            }
        }
    }
}
