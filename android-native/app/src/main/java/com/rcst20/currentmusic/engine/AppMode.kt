package com.rcst20.currentmusic.engine

import android.content.Context
import androidx.compose.foundation.clickable
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.compose.collectAsStateWithLifecycle

internal enum class AppMode { OpenCM, OpenCT }

@Composable
internal fun EngineScreen(model: EngineViewModel, incomingAuthorization: AuthorizationRequest? = null, consumeAuthorization: () -> Unit = {}) {
    val context = LocalContext.current
    val app = context.applicationContext as EngineApplication
    val prefs = remember { app.getSharedPreferences("engine_style", Context.MODE_PRIVATE) }
    var mode by remember {
        // Apply the new default once to both existing installations and fresh installs.
        if (!prefs.getBoolean("openct_default_applied", false)) {
            prefs.edit().putString("app_mode", AppMode.OpenCT.name)
                .putBoolean("openct_default_applied", true).apply()
        }
        mutableStateOf(if (prefs.getString("app_mode", AppMode.OpenCT.name) == AppMode.OpenCM.name) AppMode.OpenCM else AppMode.OpenCT)
    }
    val tv = remember { ViewModelProvider(app, ViewModelProvider.AndroidViewModelFactory.getInstance(app))[OpenCtViewModel::class.java] }
    val account by model.account.collectAsStateWithLifecycle()
    val holder = rememberSaveableStateHolder()
    LaunchedEffect(account.user?.id, account.revision, account.checking) {
        if (!account.checking) tv.bind(account.user, account.revision, if (account.user != null) model.accountClient() else null)
    }
    val change: (AppMode) -> Unit = { selected ->
        if (selected == AppMode.OpenCT) model.pause() else tv.pauseVideo()
        mode = selected; prefs.edit().putString("app_mode", selected.name).apply()
    }
    LaunchedEffect(incomingAuthorization) { if (incomingAuthorization != null) change(AppMode.OpenCM) }
    LaunchedEffect(mode) { if (mode == AppMode.OpenCT) model.pause() }
    holder.SaveableStateProvider(mode.name) {
        if (mode == AppMode.OpenCM) MusicScreen(model, incomingAuthorization, consumeAuthorization, change)
        else OpenCtScreen(tv, model, account, change)
    }
    val theme = prefs.getString("theme", "SYSTEM")
    val dark = theme == "DARK" || (theme != "LIGHT" && isSystemInDarkTheme())
    MaterialTheme(colorScheme = if (dark) Dark else Light, shapes = EngineShapes, typography = EngineTypography) {
        StartupUpdatePrompt()
    }
}

@Composable
internal fun ModePicker(mode: AppMode, change: (AppMode) -> Unit, modifier: Modifier = Modifier) {
    var expanded by remember { mutableStateOf(false) }
    Box(modifier) {
        Row(Modifier.clickable(role = Role.Button, onClickLabel = "切换应用模式") { expanded = !expanded }
            .heightIn(min = 48.dp).padding(horizontal = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(mode.name, style = MaterialTheme.typography.titleLarge)
            Icon(painterResource(if (expanded) R.drawable.ic_triangle_up else R.drawable.ic_triangle_down),
                if (expanded) "收起模式菜单" else "展开模式菜单", Modifier.padding(start = 6.dp).size(16.dp))
        }
        DropdownMenu(expanded, { expanded = false }) {
            AppMode.entries.forEach { item ->
                DropdownMenuItem(text = { Column {
                    Text(item.name)
                    Text(if (item == AppMode.OpenCM) "音乐" else "影视 · CurrentTV", style = MaterialTheme.typography.bodySmall)
                } }, leadingIcon = { Icon(painterResource(if (item == AppMode.OpenCM) R.drawable.ic_music else R.drawable.ic_tv), null) },
                    trailingIcon = { if (mode == item) Text("当前") },
                    onClick = { expanded = false; if (item != mode) change(item) })
            }
        }
    }
}
