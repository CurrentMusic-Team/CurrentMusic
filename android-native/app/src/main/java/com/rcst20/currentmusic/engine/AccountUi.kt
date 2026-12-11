package com.rcst20.currentmusic.engine

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import android.os.SystemClock
import android.util.Base64
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.text.DateFormat
import java.util.Date

internal enum class AccountSection(val title: String, val topic: ApiTopic) {
    OVERVIEW("账号与安全", ApiTopic.ACCOUNT), PROFILE("个人资料", ApiTopic.PROFILE),
    SECURITY("安全设置", ApiTopic.ACCOUNT), EMAIL("绑定邮箱", ApiTopic.BIND_EMAIL),
    PASSWORD("修改密码", ApiTopic.PASSWORD), TOTP("验证器与恢复码", ApiTopic.TWO_FACTOR),
    QUESTION("登录密保问题", ApiTopic.SECURITY_QUESTION), PASSKEYS("通行密钥", ApiTopic.PASSKEYS),
    DEVICES("登录设备", ApiTopic.DEVICES), GRANTS("已授权的应用", ApiTopic.PASSPORT_GRANTS),
    AUTHORIZE("应用授权确认", ApiTopic.PASSPORT_AUTHORIZE)
}

internal class AccountAction(private val scope: CoroutineScope) {
    var busy by mutableStateOf(false); private set
    var message by mutableStateOf<String?>(null)
    var error by mutableStateOf(false); private set
    fun run(action: suspend () -> String?) {
        if (busy) return
        busy = true; message = null; error = false
        scope.launch {
            try { message = action() }
            catch (e: CancellationException) { throw e }
            catch (e: ApiError) { message = e.message ?: "操作未完成，请重试"; error = true }
            catch (_: Exception) { message = "操作未完成，请重试"; error = true }
            finally { busy = false }
        }
    }
}
@Composable internal fun rememberAccountAction(): AccountAction {
    val scope = rememberCoroutineScope()
    return remember(scope) { AccountAction(scope) }
}
@Composable internal fun AccountMessage(action: AccountAction) {
    if (action.busy) LinearProgressIndicator(Modifier.fillMaxWidth())
    action.message?.let { Status(it, action.error) }
}
@Composable internal fun AccountField(value: String, change: (String) -> Unit, label: String,
    secret: Boolean = false, limit: Int = 128, enabled: Boolean = true, singleLine: Boolean = true) {
    OutlinedTextField(value, { change(it.take(limit)) }, label = { Text(label) }, enabled = enabled,
        singleLine = singleLine, visualTransformation = if (secret) PasswordVisualTransformation() else VisualTransformation.None,
        modifier = Modifier.fillMaxWidth())
}
@Composable internal fun AccountButton(text: String, topic: ApiTopic, enabled: Boolean = true,
    icon: Int = R.drawable.ic_shield, onClick: () -> Unit) {
    Button(onClick, enabled = enabled, modifier = Modifier.fillMaxWidth().apiHelp(topic)) { ActionLabel(icon, text) }
}
@Composable internal fun AccountEntry(title: String, detail: String, icon: Int, topic: ApiTopic, onClick: () -> Unit) {
    ListItem(headlineContent = { Text(title) }, supportingContent = { if (detail.isNotBlank()) Text(detail) },
        leadingContent = { Icon(painterResource(icon), null) }, trailingContent = { Icon(painterResource(R.drawable.ic_chevron), null) },
        colors = ListItemDefaults.colors(containerColor = Color.Transparent),
        modifier = Modifier.glassCard().helpClickable(topic, onClick = onClick))
}
@Composable internal fun AccountBody(content: @Composable ColumnScope.() -> Unit) {
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(shellContentPadding(horizontal = 16.dp, extraTop = 8.dp, extraBottom = 24.dp)),
        verticalArrangement = Arrangement.spacedBy(12.dp), content = content)
}
private data class AccountLoaded(val data: JSONObject? = null, val error: String? = null)
@Composable internal fun AccountData(client: AccountClient, load: suspend () -> JSONObject,
    content: @Composable (JSONObject, () -> Unit) -> Unit) {
    var retry by remember(client) { mutableIntStateOf(0) }
    val result by produceState(AccountLoaded(), client, retry) {
        value = AccountLoaded()
        value = try { AccountLoaded(load()) }
            catch (e: CancellationException) { throw e }
            catch (e: ApiError) { AccountLoaded(error = e.message ?: "读取失败") }
            catch (_: Exception) { AccountLoaded(error = "读取失败，请重试") }
    }
    val data = result.data
    when {
        data != null -> content(data) { retry++ }
        result.error != null -> AccountBody {
            Status(requireNotNull(result.error), true)
            AccountButton("重新加载", LocalApiTopic.current, icon = R.drawable.ic_refresh) { retry++ }
        }
        else -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { CircularProgressIndicator() }
    }
}
@Composable internal fun cooldownSeconds(until: Long): Int {
    val remaining by produceState(0, until) {
        do {
            value = ((until - SystemClock.elapsedRealtime() + 999) / 1000).coerceAtLeast(0).toInt()
            if (value > 0) delay(250)
        } while (value > 0)
    }
    return remaining
}
internal fun accountDate(seconds: Long): String = if (seconds <= 0) "尚无记录" else
    DateFormat.getDateTimeInstance(DateFormat.MEDIUM, DateFormat.SHORT).format(Date(seconds * 1000))

@Composable
internal fun AccountCenter(user: User, revision: Long, model: EngineViewModel, initial: AccountSection,
    authorization: AuthorizationRequest?, welcome: () -> Unit, authorizationDone: () -> Unit) {
    var section by remember(user.id, revision) { mutableStateOf(if (authorization != null) AccountSection.AUTHORIZE else initial) }
    val client = remember(user.id, revision) { model.accountClient() }
    LaunchedEffect(initial, authorization) { section = if (authorization != null) AccountSection.AUTHORIZE else initial }
    LaunchedEffect(revision) { try { model.refreshStaffPermissions() } catch (_: ApiError) { } }
    BackHandler(section != AccountSection.OVERVIEW) {
        if (section == AccountSection.AUTHORIZE) authorizationDone()
        section = AccountSection.OVERVIEW
    }
    val shell = LocalShellPadding.current
    Column(Modifier.fillMaxSize().padding(top = shell.calculateTopPadding())) {
        if (section != AccountSection.OVERVIEW) Row(
            Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically
        ) {
            IconButton(onClick = { if (section == AccountSection.AUTHORIZE) authorizationDone(); section = AccountSection.OVERVIEW },
                modifier = Modifier.apiHelp(section.topic)) { Icon(painterResource(R.drawable.ic_back), "返回账号中心") }
            Text(section.title, style = MaterialTheme.typography.titleMedium)
        }
        CompositionLocalProvider(
            LocalApiTopic provides section.topic,
            LocalShellPadding provides PaddingValues(top = 0.dp, bottom = shell.calculateBottomPadding())
        ) {
            key(user.id, revision, section) {
                when (section) {
                    AccountSection.OVERVIEW -> AccountBody {
                        GlassPanel(Modifier.fillMaxWidth()) {
                            Row(Modifier.padding(18.dp), verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                                Icon(painterResource(R.drawable.ic_user), null, Modifier.size(28.dp),
                                    tint = MaterialTheme.colorScheme.primary)
                                Column {
                                    Text(user.name, style = MaterialTheme.typography.headlineSmall)
                                    Text("账号 ${user.username} · ID ${user.id}", color = MaterialTheme.colorScheme.onSurfaceVariant)
                                }
                            }
                        }
                        val items = listOf(
                            Triple(AccountSection.PROFILE, "昵称、头像、简介和公开范围", R.drawable.ic_user),
                            Triple(AccountSection.SECURITY, "密码、登录保护与凭据", R.drawable.ic_shield),
                            Triple(AccountSection.DEVICES, "查看设备与退出其他会话", R.drawable.ic_devices),
                            Triple(AccountSection.GRANTS, "查看权限并解除应用授权", R.drawable.ic_key),
                            Triple(AccountSection.AUTHORIZE, "打开应用发来的授权链接", R.drawable.ic_link))
                        items.forEach { (target, detail, icon) -> AccountEntry(target.title, detail, icon, target.topic) { section = target } }
                        AccountEntry("重看使用引导", "账号、播放和安全功能", R.drawable.ic_explore, ApiTopic.WELCOME, welcome)
                    }
                    AccountSection.PROFILE -> ProfileEditor(client)
                    AccountSection.EMAIL -> EmailEditor(client)
                    AccountSection.PASSWORD -> PasswordEditor(client, user.hasEmail)
                    AccountSection.SECURITY -> AccountData(client, client::security) { state, _ -> AccountBody {
                        Text(when { state.optBoolean("enabled") -> "已开启验证器保护"; state.optBoolean("securityQuestionEnabled") -> "已开启密保保护"; else -> "可选择验证器或密保问题保护登录" }, style = MaterialTheme.typography.titleMedium)
                        listOf(AccountSection.EMAIL, AccountSection.PASSWORD, AccountSection.TOTP,
                            AccountSection.QUESTION, AccountSection.PASSKEYS).forEach { target ->
                            AccountEntry(target.title, when (target) { AccountSection.EMAIL -> if (user.hasEmail) "已绑定，可更换" else "绑定后可使用邮箱找回密码"; AccountSection.PASSKEYS -> "指纹、人脸或设备锁屏验证"; else -> "" },
                                if (target == AccountSection.EMAIL) R.drawable.ic_mail else R.drawable.ic_shield, target.topic) { section = target }
                        }
                    } }
                    AccountSection.TOTP -> TotpEditor(client)
                    AccountSection.QUESTION -> QuestionEditor(client)
                    AccountSection.PASSKEYS -> PasskeyEditor(client)
                    AccountSection.DEVICES -> AccountDevices(client)
                    AccountSection.GRANTS -> GrantsPage(client)
                    AccountSection.AUTHORIZE -> AuthorizationPage(client, authorization) { authorizationDone(); section = AccountSection.OVERVIEW }
                }
            }
        }
    }
}

@Composable private fun ProfileEditor(client: AccountClient) {
    AccountData(client, client::profile) { data, reload ->
        val user = EngineApi.parseUser(data)
        var nickname by remember(data) { mutableStateOf(user.nickname) }
        var bio by remember(data) { mutableStateOf(user.bio) }
        var public by remember(data) { mutableStateOf(user.publicSquare) }
        val action = rememberAccountAction()
        val context = LocalContext.current
        val picker = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri ->
            if (uri != null) action.run { client.avatar(avatarPayload(context, uri)); reload(); "头像已更新" }
        }
        AccountBody {
            if (user.avatar.matches(Regex("[0-9]+(?:-[0-9a-f]{1,8})?\\.(png|jpg|webp)")))
                Cover(EngineApi.ROOT.toString() + "/avatar/" + user.avatar, 76.dp)
            else Icon(painterResource(R.drawable.ic_user), null, Modifier.size(56.dp))
            AccountButton("更换头像", ApiTopic.AVATAR, !action.busy, R.drawable.ic_user) { picker.launch("image/*") }
            Text("ID ${user.id} · ${user.username} · 等级 ${user.level}")
            Text(when { user.isOwner -> "站长"; user.isSuper -> "超级管理员"; user.isAdmin -> "管理员"; else -> user.title.ifBlank { "流声用户" } },
                color = MaterialTheme.colorScheme.onSurfaceVariant)
            if (user.createdAt > 0) Text("注册：${accountDate(user.createdAt)}")
            if (user.ipRegion.isNotBlank()) Text("IP 属地：${user.ipRegion}")
            if (user.phone.isNotBlank()) Text("手机号：${user.phone}")
            Text(if (user.hasEmail) "邮箱已绑定" else "尚未绑定邮箱")
            AccountField(nickname, { nickname = it }, "昵称", limit = 300, enabled = !action.busy)
            AccountField(bio, { bio = it }, "个人简介", limit = 300, enabled = !action.busy, singleLine = false)
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Text("在用户广场公开我", Modifier.weight(1f))
                Switch(public, { public = it }, enabled = !action.busy, modifier = Modifier.apiHelp(ApiTopic.PROFILE))
            }
            AccountButton("保存资料", ApiTopic.PROFILE, !action.busy, R.drawable.ic_user) {
                action.run { client.saveProfile(nickname, bio, public); reload(); "资料已保存" }
            }
            AccountMessage(action)
        }
    }
}

private suspend fun avatarPayload(context: Context, uri: Uri): String = withContext(Dispatchers.IO) {
    val bytes = context.contentResolver.openInputStream(uri)?.use { input ->
        val out = ByteArrayOutputStream(); val buffer = ByteArray(8192)
        while (true) { val n = input.read(buffer); if (n < 0) break; if (out.size() + n > 8 * 1024 * 1024) throw ApiError(400, "image_size", null, "请选择 8 MB 以内的头像图片"); out.write(buffer, 0, n) }
        out.toByteArray()
    } ?: throw ApiError(400, "image", null, "无法读取这张图片")
    val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
    BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
    if (bounds.outWidth !in 1..16384 || bounds.outHeight !in 1..16384) throw ApiError(400, "image", null, "图片尺寸不支持")
    var sample = 1
    while (maxOf(bounds.outWidth, bounds.outHeight) / sample > 768) sample *= 2
    val image = BitmapFactory.decodeByteArray(bytes, 0, bytes.size, BitmapFactory.Options().apply { inSampleSize = sample })
        ?: throw ApiError(400, "image", null, "无法解码这张图片")
    val edge = minOf(image.width, image.height)
    val crop = Bitmap.createBitmap(image, (image.width - edge) / 2, (image.height - edge) / 2, edge, edge)
    val small = Bitmap.createScaledBitmap(crop, 256, 256, true)
    val out = ByteArrayOutputStream(); small.compress(if (small.hasAlpha()) Bitmap.CompressFormat.PNG else Bitmap.CompressFormat.JPEG, 90, out)
    if (small !== crop && small !== image) small.recycle()
    if (crop !== image) crop.recycle()
    image.recycle()
    Base64.encodeToString(out.toByteArray(), Base64.NO_WRAP)
}

@Composable private fun EmailEditor(client: AccountClient) {
    var email by remember { mutableStateOf("") }; var code by remember { mutableStateOf("") }
    var recipient by remember { mutableStateOf("") }; var until by remember { mutableLongStateOf(0) }
    val cooldown = cooldownSeconds(until); val action = rememberAccountAction()
    AccountBody {
        Text("向新邮箱发送验证码，验证通过后绑定或更换。")
        AccountField(email, { email = it }, "新邮箱地址", limit = 254, enabled = !action.busy)
        AccountButton(if (cooldown > 0) "$cooldown 秒后重发" else "发送验证码", ApiTopic.BIND_EMAIL,
            !action.busy && cooldown == 0 && email.matches(Regex("[^@\\s]+@[^@\\s]+\\.[^@\\s]+")), R.drawable.ic_mail) {
            action.run { client.emailCode(email); recipient = email.trim(); until = SystemClock.elapsedRealtime() + 60_000; "验证码已发送" }
        }
        AccountField(code, { code = it }, "邮箱验证码", secret = true, limit = 12, enabled = !action.busy)
        AccountButton("验证并绑定", ApiTopic.BIND_EMAIL, !action.busy && recipient == email.trim() && recipient.isNotBlank() && code.isNotBlank(), R.drawable.ic_mail) {
            action.run { client.bindEmail(email, code); code = ""; recipient = ""; "邮箱已绑定" }
        }
        AccountMessage(action)
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable private fun PasswordEditor(client: AccountClient, hasEmail: Boolean) {
    var byEmail by remember { mutableStateOf(false) }; var old by remember { mutableStateOf("") }
    var code by remember { mutableStateOf("") }; var password by remember { mutableStateOf("") }; var confirmation by remember { mutableStateOf("") }
    var until by remember { mutableLongStateOf(0) }; val cooldown = cooldownSeconds(until)
    val action = rememberAccountAction()
    AccountBody {
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            FilterChip(!byEmail, { byEmail = false; old = ""; code = "" }, { Text("原密码验证") }, enabled = !action.busy, modifier = Modifier.apiHelp(ApiTopic.PASSWORD))
            FilterChip(byEmail, { byEmail = true; old = ""; code = "" }, { Text("邮箱验证码") }, enabled = hasEmail && !action.busy, modifier = Modifier.apiHelp(ApiTopic.PASSWORD))
        }
        if (byEmail) {
            AccountButton(if (cooldown > 0) "$cooldown 秒后重发" else "向已绑定邮箱发送验证码", ApiTopic.PASSWORD,
                !action.busy && cooldown == 0, R.drawable.ic_mail) {
                action.run { val r = client.passwordCode(); until = SystemClock.elapsedRealtime() + 60_000; "验证码已发送至 ${r.value("email")}" }
            }
            AccountField(code, { code = it }, "邮箱验证码", true, enabled = !action.busy)
        } else AccountField(old, { old = it }, "原密码", true, enabled = !action.busy)
        AccountField(password, { password = it }, "新密码（6–64 位）", true, 64, !action.busy)
        AccountField(confirmation, { confirmation = it }, "确认新密码", true, 64, !action.busy)
        if (byEmail) Text("修改成功后，其他设备需重新登录。", style = MaterialTheme.typography.bodySmall)
        AccountButton("修改密码", ApiTopic.PASSWORD, !action.busy && password.length in 6..64 && password == confirmation &&
            (if (byEmail) code.isNotBlank() else old.isNotBlank())) {
            action.run { client.password(if (byEmail) "" else old, if (byEmail) code else "", password)
                old = ""; code = ""; password = ""; confirmation = ""; "密码已修改" }
        }
        AccountMessage(action)
    }
}

@Composable internal fun WelcomePage(user: User, security: () -> Unit, complete: () -> Unit) {
    var step by remember { mutableIntStateOf(0) }
    AccountBody {
        Icon(painterResource(listOf(R.drawable.ic_user, R.drawable.ic_music, R.drawable.ic_shield)[step]), null, Modifier.size(56.dp))
        Text(listOf("欢迎，${user.name}", "让音乐继续播放", "选择登录保护")[step], style = MaterialTheme.typography.headlineSmall)
        Text(listOf("App 与 Web 共用流声账号。你可以在账号中心修改资料，并管理设备和应用授权。", "搜索或打开歌单开始播放；播放页可调整队列、模式、音质与定时。重开应用后，点击播放可继续已保存的队列。", "可选择验证器或密保问题，也可绑定通行密钥。安全设置不会在引导中自动开启。")[step])
        if (step == 2) AccountButton("前往安全设置", ApiTopic.ACCOUNT) { security() }
        AccountButton(if (step == 2) "完成引导" else "下一步", ApiTopic.WELCOME, icon = R.drawable.ic_chevron) { if (step == 2) complete() else step++ }
        TextButton(onClick = complete, modifier = Modifier.apiHelp(ApiTopic.WELCOME)) { Text("稍后再看") }
    }
}
