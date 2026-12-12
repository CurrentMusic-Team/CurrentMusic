package com.rcst20.currentmusic.engine

import android.animation.ValueAnimator
import android.content.Context
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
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
    LaunchedEffect(mode, switching) {
        if (switching) delay(220)
        switching = false
        if (mode == AppMode.OpenCT) model.pause()
    }
    AnimatedContent(
        targetState = mode,
        transitionSpec = {
            if (!ValueAnimator.areAnimatorsEnabled()) EnterTransition.None togetherWith ExitTransition.None
            else (fadeIn(tween(180)) + scaleIn(initialScale = .985f, animationSpec = tween(180))) togetherWith fadeOut(tween(120))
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

/** Segmented liquid-glass capsule switcher displaying the current mode brand (OpenCT / OpenCM). */
@Composable
internal fun ModePicker(mode: AppMode, change: (AppMode) -> Unit, modifier: Modifier = Modifier) {
    val colors = MaterialTheme.colorScheme
    val dark = colors.background.luminance() < 0.5f
    val glass = LocalGlassEnabled.current
    val compactWidth = LocalConfiguration.current.screenWidthDp < 360
    val trackColor = if (glass) {
        if (dark) Color.White.copy(alpha = 0.09f) else Color.Black.copy(alpha = 0.06f)
    } else colors.surfaceContainerHigh
    val borderColor = if (dark) Color.White.copy(alpha = 0.12f) else Color.Black.copy(alpha = 0.06f)
    Row(
        modifier = modifier
            .height(40.dp)
            .clip(CircleShape)
            .background(trackColor)
            .border(0.5.dp, borderColor, CircleShape)
            .padding(3.dp),
        horizontalArrangement = Arrangement.spacedBy(2.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        AppMode.entries.forEach { item ->
            val active = item == mode
            val brand = item.name
            val roleLabel = if (item == AppMode.OpenCT) "影视" else "音乐"
            val icon = if (item == AppMode.OpenCT) R.drawable.ic_tv else R.drawable.ic_music
            val showLabel = active || !compactWidth
            val pillColor by animateColorAsState(
                targetValue = if (active) colors.primary else Color.Transparent,
                animationSpec = spring(stiffness = Spring.StiffnessMedium),
                label = "mode-pill"
            )
            val contentColor by animateColorAsState(
                targetValue = if (active) colors.onPrimary else colors.onSurfaceVariant,
                animationSpec = spring(stiffness = Spring.StiffnessMedium),
                label = "mode-fg"
            )
            val interaction = remember { MutableInteractionSource() }
            Row(
                modifier = Modifier
                    .fillMaxHeight()
                    .clip(CircleShape)
                    .background(pillColor)
                    .semantics {
                        this.selected = active
                        contentDescription = "$brand · $roleLabel"
                    }
                    .clickable(
                        interactionSource = interaction,
                        indication = null,
                        role = Role.Tab,
                        onClickLabel = "切换到 $brand $roleLabel",
                        onClick = { if (!active) change(item) }
                    )
                    .padding(horizontal = if (showLabel) 13.dp else 10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Icon(painterResource(icon), contentDescription = null, modifier = Modifier.size(15.dp), tint = contentColor)
                if (showLabel) {
                    Text(
                        brand,
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = if (active) FontWeight.Bold else FontWeight.Medium,
                        letterSpacing = (-0.2).sp,
                        color = contentColor,
                        maxLines = 1
                    )
                }
            }
        }
    }
}
