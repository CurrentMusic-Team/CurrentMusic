package com.rcst20.currentmusic.engine

import android.content.Context
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kotlinx.coroutines.delay

internal enum class AppMode { OpenCT, OpenCM }

@Composable
internal fun EngineScreen(model: EngineViewModel, incomingAuthorization: AuthorizationRequest? = null, consumeAuthorization: () -> Unit = {}) {
    val context = LocalContext.current
    val app = context.applicationContext as EngineApplication
    val prefs = remember { app.getSharedPreferences("engine_style", Context.MODE_PRIVATE) }
    val appearance = remember(context) { EngineAppearance(context) }
    val reducedMotion = rememberReducedMotion()
    var mode by remember {
        // Apply the new default once to both existing installations and fresh installs.
        if (!prefs.getBoolean("openct_default_applied", false)) {
            prefs.edit().putString("app_mode", AppMode.OpenCT.name)
                .putBoolean("openct_default_applied", true).apply()
        }
        mutableStateOf(if (prefs.getString("app_mode", AppMode.OpenCT.name) == AppMode.OpenCM.name) AppMode.OpenCM else AppMode.OpenCT)
    }
    var switching by remember { mutableStateOf(false) }
    val tv = remember { ViewModelProvider(app, ViewModelProvider.AndroidViewModelFactory.getInstance(app))[OpenCtViewModel::class.java] }
    val account by model.account.collectAsStateWithLifecycle()
    val holder = rememberSaveableStateHolder()
    LaunchedEffect(account.user?.id, account.revision, account.checking) {
        if (!account.checking) tv.bind(account.user, account.revision, if (account.user != null) model.accountClient() else null)
    }
    val change: (AppMode) -> Unit = { selected ->
        if (!switching && selected != mode) {
            if (selected == AppMode.OpenCT) model.pause() else tv.pauseVideo()
            mode = selected; switching = true; prefs.edit().putString("app_mode", selected.name).apply()
        }
    }
    LaunchedEffect(incomingAuthorization) { if (incomingAuthorization != null) change(AppMode.OpenCM) }
    LaunchedEffect(mode, switching, reducedMotion) {
        if (switching && !reducedMotion) delay(EngineMotion.DurationStandard.toLong())
        switching = false
        if (mode == AppMode.OpenCT) model.pause()
    }
    CompositionLocalProvider(LocalReducedMotion provides reducedMotion) {
        AnimatedContent(
            targetState = mode,
            transitionSpec = {
                EngineMotion.modeTransition(
                    forward = targetState == AppMode.OpenCM,
                    reduced = reducedMotion
                )
            },
            label = "app-mode"
        ) { current ->
            holder.SaveableStateProvider(current.name) {
                if (current == AppMode.OpenCM) MusicScreen(model, incomingAuthorization, consumeAuthorization, change, appearance)
                else OpenCtScreen(tv, model, account, change, appearance)
            }
        }
        val dark = appearance.theme == ThemeChoice.DARK ||
            (appearance.theme != ThemeChoice.LIGHT && isSystemInDarkTheme())
        MaterialTheme(colorScheme = if (dark) Dark else Light, shapes = EngineShapes, typography = EngineTypography) {
            StartupUpdatePrompt()
        }
    }
}

/** Title-sized brand selector (`OpenCT` / `OpenCM`) with downward triangle dropdown trigger. */
@Composable
internal fun ModePicker(mode: AppMode, change: (AppMode) -> Unit, modifier: Modifier = Modifier) {
    val colors = MaterialTheme.colorScheme
    val reduced = LocalReducedMotion.current
    var expanded by remember { mutableStateOf(false) }
    val rotation by animateFloatAsState(
        targetValue = if (expanded) 180f else 0f,
        animationSpec = EngineMotion.microSpring(reduced),
        label = "mode-chevron"
    )
    val roleLabel = if (mode == AppMode.OpenCT) "影视" else "音乐"
    val interaction = remember { MutableInteractionSource() }
    val pillShape = RoundedCornerShape(12.dp)
    Box(modifier = modifier) {
        Row(
            modifier = Modifier
                .engineFocusRing(pillShape)
                .enginePressScale(interaction)
                .clip(pillShape)
                .glassFinish(pillShape)
                .semantics { contentDescription = "${mode.name} $roleLabel，点击切换模式" }
                .clickable(
                    interactionSource = interaction,
                    indication = null,
                    role = Role.DropdownList,
                    onClickLabel = "展开模式切换菜单",
                    onClick = { expanded = true }
                )
                .padding(horizontal = 6.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(7.dp)
        ) {
            Text(
                text = mode.name,
                fontSize = 22.sp,
                lineHeight = 28.sp,
                fontWeight = FontWeight.Bold,
                letterSpacing = (-0.4).sp,
                color = colors.onSurface,
                maxLines = 1
            )
            Icon(
                painter = painterResource(R.drawable.ic_triangle_down),
                contentDescription = null,
                modifier = Modifier
                    .size(14.dp)
                    .rotate(rotation),
                tint = colors.onSurfaceVariant
            )
        }
        DropdownMenu(
            expanded = expanded,
            onDismissRequest = { expanded = false },
            shape = RoundedCornerShape(18.dp),
            modifier = Modifier.glassFinish(RoundedCornerShape(18.dp), colors.surfaceContainerHigh.copy(alpha = .94f)),
            containerColor = glassContainer(colors.surfaceContainerHigh)
        ) {
            AppMode.entries.forEach { item ->
                val active = item == mode
                val itemRole = if (item == AppMode.OpenCT) "影视模式" else "音乐模式"
                val icon = if (item == AppMode.OpenCT) R.drawable.ic_tv else R.drawable.ic_music
                DropdownMenuItem(
                    text = {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                            modifier = Modifier.padding(end = 6.dp)
                        ) {
                            Icon(
                                painter = painterResource(icon),
                                contentDescription = null,
                                modifier = Modifier.size(18.dp),
                                tint = if (active) colors.primary else colors.onSurfaceVariant
                            )
                            Column(modifier = Modifier.weight(1f, fill = false)) {
                                Text(
                                    text = item.name,
                                    style = MaterialTheme.typography.titleSmall,
                                    fontWeight = if (active) FontWeight.Bold else FontWeight.Medium,
                                    color = if (active) colors.primary else colors.onSurface
                                )
                                Text(
                                    text = itemRole,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = colors.onSurfaceVariant
                                )
                            }
                        }
                    },
                    trailingIcon = {
                        if (active) {
                            Box(
                                Modifier
                                    .size(8.dp)
                                    .clip(CircleShape)
                                    .background(colors.primary)
                            )
                        }
                    },
                    onClick = {
                        expanded = false
                        if (!active) change(item)
                    }
                )
            }
        }
    }
}
