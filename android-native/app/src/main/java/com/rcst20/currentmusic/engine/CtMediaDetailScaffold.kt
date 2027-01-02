package com.rcst20.currentmusic.engine

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import dev.chrisbanes.haze.hazeSource
import dev.chrisbanes.haze.rememberHazeState

/**
 * Shared cinema detail scaffold unifying parallax hero, dynamically measured sticky-header
 * clearance, floating glass top capsules, bottom quick-play CTA, and >=680dp wide split layout.
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
internal fun CtMediaDetailScaffold(
    title: String,
    cover: String,
    onBack: () -> Unit,
    topEndAction: (@Composable () -> Unit)? = null,
    heroMeta: @Composable ColumnScope.() -> Unit,
    primaryActions: @Composable (Modifier) -> Unit,
    ratingSection: @Composable () -> Unit,
    showFloatingCta: Boolean,
    floatingCta: @Composable () -> Unit,
    stickyTitleThreshold: Int = 1,
    floatingCtaThreshold: Int = 2,
    content: LazyListScope.(stickyClearance: Dp, isStickyIndex: (Int) -> Boolean) -> Unit
) {
    val listState = rememberLazyListState()
    val reduced = LocalReducedMotion.current
    val density = LocalDensity.current
    var topBarHeightPx by remember { mutableIntStateOf(0) }
    val measuredTopBarDp = with(density) { topBarHeightPx.toDp() }.coerceAtLeast(64.dp)

    val showFloating by remember(showFloatingCta, floatingCtaThreshold) {
        derivedStateOf { showFloatingCta && listState.firstVisibleItemIndex >= floatingCtaThreshold }
    }
    val showStickyTitle by remember(stickyTitleThreshold) {
        derivedStateOf { listState.firstVisibleItemIndex >= stickyTitleThreshold }
    }
    val heroScrollPx by remember(listState) {
        derivedStateOf {
            if (listState.firstVisibleItemIndex == 0) listState.firstVisibleItemScrollOffset.toFloat() else 1200f
        }
    }
    val isSticky: (Int) -> Boolean = { threshold -> listState.firstVisibleItemIndex >= threshold }
    val localHaze = rememberHazeState()
    val posterShape = RoundedCornerShape(CtDimens.HeroRadius)

    val heroBlock: @Composable (Boolean) -> Unit = { applyParallax ->
        Box(Modifier.fillMaxWidth().clipToBounds()) {
            Box(
                Modifier.matchParentSize().graphicsLayer {
                    if (applyParallax && !reduced) translationY = heroScrollPx * 0.34f
                }
            ) {
                CtCoverAtmosphere(cover)
            }
            Row(
                Modifier
                    .fillMaxWidth()
                    .statusBarsPadding()
                    .padding(top = 60.dp, start = CtDimens.Page, end = CtDimens.Page, bottom = 12.dp),
                horizontalArrangement = Arrangement.spacedBy(18.dp),
                verticalAlignment = Alignment.Bottom
            ) {
                Box(
                    Modifier
                        .width(114.dp)
                        .height(171.dp)
                        .graphicsLayer {
                            if (applyParallax && !reduced) {
                                val s = (1f - heroScrollPx / 2400f).coerceIn(0.94f, 1f)
                                scaleX = s
                                scaleY = s
                                translationY = heroScrollPx * 0.12f
                            }
                        }
                        .shadow(16.dp, posterShape, ambientColor = Color.Black.copy(alpha = .45f), spotColor = Color.Black.copy(alpha = .45f))
                        .clip(posterShape)
                        .background(MaterialTheme.colorScheme.surfaceContainerLow)
                ) {
                    Icon(
                        painterResource(R.drawable.ic_tv), null,
                        Modifier.align(Alignment.Center).size(30.dp),
                        tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = .38f)
                    )
                    AsyncImage(OpenCtApi.image(cover), title, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
                }
                Column(
                    Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                    content = heroMeta
                )
            }
        }
    }

    CompositionLocalProvider(LocalHazeState provides localHaze) {
        BoxWithConstraints(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background)) {
            val wideSplit = maxWidth >= 680.dp
            if (wideSplit) {
                val leftWidth = minOf(maxWidth * 0.42f, 380.dp)
                Row(Modifier.fillMaxSize().hazeSource(localHaze)) {
                    Column(
                        Modifier
                            .width(leftWidth)
                            .fillMaxHeight()
                            .verticalScroll(rememberScrollState())
                            .padding(bottom = 28.dp),
                        verticalArrangement = Arrangement.spacedBy(18.dp)
                    ) {
                        heroBlock(false)
                        primaryActions(Modifier.padding(horizontal = CtDimens.Page))
                        Box(Modifier.padding(horizontal = CtDimens.Page)) { ratingSection() }
                    }
                    VerticalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = .24f))
                    LazyColumn(
                        Modifier.weight(1f).fillMaxHeight(),
                        contentPadding = PaddingValues(top = measuredTopBarDp + 8.dp, bottom = 36.dp),
                        verticalArrangement = Arrangement.spacedBy(20.dp)
                    ) {
                        content(0.dp) { false }
                    }
                }
            } else {
                LazyColumn(
                    state = listState,
                    modifier = Modifier.fillMaxSize().hazeSource(localHaze),
                    contentPadding = PaddingValues(bottom = 112.dp),
                    verticalArrangement = Arrangement.spacedBy(20.dp)
                ) {
                    item(key = "hero") { heroBlock(true) }
                    item(key = "actions") { primaryActions(Modifier.padding(horizontal = CtDimens.Page)) }
                    item(key = "rating") {
                        Box(Modifier.padding(horizontal = CtDimens.Page)) { ratingSection() }
                    }
                    content(measuredTopBarDp, isSticky)
                }
            }

            // Floating translucent back pill + sticky title capsule over full-bleed hero.
            val backInteraction = remember { MutableInteractionSource() }
            Row(
                Modifier
                    .fillMaxWidth()
                    .onSizeChanged { topBarHeightPx = it.height }
                    .statusBarsPadding()
                    .padding(horizontal = 16.dp, vertical = 8.dp),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Box(Modifier.size(EngineSpacing.MinTouchTarget), contentAlignment = Alignment.Center) {
                    LiquidGlassCapsule(
                        Modifier
                            .size(42.dp)
                            .engineFocusRing(CircleShape)
                            .enginePressScale(backInteraction, 0.94f)
                            .clip(CircleShape)
                            .clickable(
                                interactionSource = backInteraction,
                                indication = LocalIndication.current,
                                role = Role.Button,
                                onClickLabel = "返回",
                                onClick = onBack
                            ),
                        shape = CircleShape
                    ) {
                        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                            Icon(painterResource(R.drawable.ic_back), "返回", Modifier.size(20.dp))
                        }
                    }
                }
                AnimatedVisibility(
                    visible = !wideSplit && showStickyTitle,
                    enter = EngineMotion.overlayEnter(reduced),
                    exit = EngineMotion.overlayExit(reduced),
                    modifier = Modifier.weight(1f, fill = false)
                ) {
                    LiquidGlassCapsule(shape = CircleShape) {
                        Text(
                            title,
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.padding(horizontal = 14.dp, vertical = 9.dp)
                        )
                    }
                }
                Spacer(Modifier.weight(1f))
                topEndAction?.invoke()
            }

            AnimatedVisibility(
                visible = !wideSplit && showFloating,
                enter = EngineMotion.floatingBarEnter(reduced),
                exit = EngineMotion.floatingBarExit(reduced),
                modifier = Modifier.align(Alignment.BottomCenter)
            ) {
                Box(
                    Modifier
                        .fillMaxWidth()
                        .navigationBarsPadding()
                        .padding(horizontal = 20.dp, vertical = 12.dp),
                    contentAlignment = Alignment.Center
                ) {
                    LiquidGlassCapsule(Modifier.widthIn(max = 520.dp).fillMaxWidth(), shape = CircleShape) {
                        floatingCta()
                    }
                }
            }
        }
    }
}

@Composable
internal fun CtDetailStickyHeader(
    stuck: Boolean,
    clearance: Dp,
    content: @Composable ColumnScope.() -> Unit
) {
    val reduced = LocalReducedMotion.current
    val topPad by animateDpAsState(
        targetValue = if (stuck) clearance else 0.dp,
        animationSpec = EngineMotion.decelTween(EngineMotion.DurationTab, reduced),
        label = "detail-sticky-pad"
    )
    Column(
        Modifier
            .fillMaxWidth()
            .background(MaterialTheme.colorScheme.background.copy(alpha = if (stuck) 0.96f else 0f))
            .padding(top = topPad, start = CtDimens.Page, end = CtDimens.Page, bottom = if (stuck) 8.dp else 0.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        content()
        if (stuck) HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = .24f))
    }
}
