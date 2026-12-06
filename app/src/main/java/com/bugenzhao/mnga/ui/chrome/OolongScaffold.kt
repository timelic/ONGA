// Ported from Oolong's GlassScaffold.kt and GlassTopBar.kt (caaa39ef, GPL-3.0).
package com.bugenzhao.mnga.ui.chrome

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBars
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.material.Icon
import androidx.compose.material.IconButton
import androidx.compose.material.LocalContentColor
import androidx.compose.material.MaterialTheme
import androidx.compose.material.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.layout.SubcomposeLayout
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.text
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.lerp
import androidx.compose.ui.unit.sp
import com.bugenzhao.mnga.R
import com.bugenzhao.mnga.ui.discover.ForumIcon
import com.bugenzhao.mnga.ui.settings.LocalOolongColors
import dev.chrisbanes.haze.ExperimentalHazeApi
import dev.chrisbanes.haze.rememberHazeState
import oolong.core.designsystem.theme.LocalReduceMotion
import oolong.core.designsystem.theme.Motion
import oolong.core.designsystem.theme.SmoothCornerShape

import kotlin.math.roundToInt

internal val TopBarRowHeight = 56.dp
private val TopBarItemHeight = 48.dp
private val TopBarRowPadding = 16.dp
private val TopBarEdgeExtend = 24.dp
private val TopBarEdgeReveal = 32.dp
private val TitleRollStart = 24.dp
private val TitleRollDistance = 56.dp
private val DockedAvatarSize = 28.dp
private val DockedNameGap = 10.dp
private val AutoCompactDistance = 24.dp

/**
 * Page content fills the window and is sampled by its floating chrome. Apply the supplied padding
 * as a scrolling list's contentPadding so rows scroll behind the bars.
 */
@OptIn(ExperimentalHazeApi::class)
@Composable
fun OolongScaffold(
    title: String,
    tabs: Boolean = false,
    selectedTab: Int = 0,
    onTab: (Int) -> Unit = {},
    onBack: (() -> Unit)? = null,
    actions: @Composable RowScope.() -> Unit = {},
    sampleContent: Boolean = true,
    unreadCount: Int = 0,
    titleIcon: String = "",
    scrolledTitle: String = "",
    showTitleIcon: Boolean = titleIcon.isNotBlank(),
    topBarContent: (@Composable (compactFraction: Float) -> Unit)? = null,
    holdTopBarGlass: Boolean = false,
    topBarHideProgress: (() -> Float)? = null,
    onTitleClick: (() -> Unit)? = null,
    pinnedOffset: () -> Int = { 0 },
    pinnedContent: (@Composable () -> Unit)? = null,
    content: @Composable (PaddingValues) -> Unit,
) {
    val state = rememberHazeState()
    val glass = remember(state) { GlassSource(state) }
    val systemBars = WindowInsets.systemBars.union(WindowInsets.displayCutout)
    val density = LocalDensity.current
    val top = with(density) { systemBars.getTop(this).toDp() }
    val bottom = with(density) { systemBars.getBottom(this).toDp() }

    val toastFloors = LocalToastFloors.current
    val toastOwner = remember { Any() }
    val toastFloor = with(density) { (bottom + if (tabs) FloatingNavBarHeight else 0.dp).roundToPx() }
    androidx.compose.runtime.SideEffect { toastFloors?.report(toastOwner, toastFloor) }
    androidx.compose.runtime.DisposableEffect(toastFloors, toastOwner) {
        onDispose { toastFloors?.remove(toastOwner) }
    }
    val pageScroll = remember(title, selectedTab) { OolongPageScroll() }
    var compactWalk by remember(title, selectedTab) { mutableFloatStateOf(0f) }
    val revealPx = with(density) { TopBarEdgeReveal.toPx().coerceAtLeast(1f) }
    val scrollEdge = remember(pageScroll, revealPx) { { pageScroll.reveal(revealPx) } }
    var settledEdge by remember(pageScroll) { mutableFloatStateOf(0f) }
    LaunchedEffect(scrollEdge, holdTopBarGlass, topBarContent != null) {
        if (topBarContent != null && !holdTopBarGlass) {
            snapshotFlow { scrollEdge() }.collect { settledEdge = it }
        }
    }
    // Keep the outgoing backdrop through the horizontal gesture, then hand off to the new page.
    val heldEdge by animateFloatAsState(
        if (holdTopBarGlass) settledEdge else 0f,
        animationSpec = if (holdTopBarGlass) snap() else Motion.fadeOut(),
        label = "横滑顶部模糊",
    )
    val edgeStrength = remember(scrollEdge) { { maxOf(scrollEdge(), heldEdge) } }
    val rollStart = with(density) { TitleRollStart.toPx() }
    val rollDistance = with(density) { TitleRollDistance.toPx().coerceAtLeast(1f) }
    val titleRoll = remember(pageScroll, rollStart, rollDistance) {
        { pageScroll.reveal(rollDistance, start = rollStart, fallback = 0f) }
    }
    val compactPx = with(density) { AutoCompactDistance.toPx() }
    val reduceMotion = LocalReduceMotion.current
    val scroll = remember(title, selectedTab, compactPx) {
        object : NestedScrollConnection {
            override fun onPostScroll(consumed: Offset, available: Offset, source: NestedScrollSource): Offset {
                compactWalk = (compactWalk - consumed.y).coerceIn(0f, compactPx)
                if (available.y > 0f && consumed.y == 0f) {
                    compactWalk = 0f
                }
                return Offset.Zero
            }
        }
    }
    val fraction by animateFloatAsState(
        if (tabs && !reduceMotion && compactWalk >= compactPx) 1f else 0f,
        animationSpec = Motion.snap(),
        label = "导航栏收起",
    )
    CompositionLocalProvider(LocalGlassSource provides glass, LocalOolongPageScroll provides pageScroll) {
        ProvideGlassAppearance {
            Box(
                modifier = Modifier.fillMaxSize().background(MaterialTheme.colors.background)
                    .onGloballyPositioned { pageScroll.originX = it.positionInRoot().x }
                    .nestedScroll(scroll),
            ) {
                val source = if (sampleContent) Modifier.oolongGlassContent() else Modifier
                Box(modifier = Modifier.fillMaxSize().then(source)) {
                    // Keep Haze effects out of a subtree that is itself sampled. A reader registers
                    // just its list as the source, leaving its own floating controls outside it.
                    CompositionLocalProvider(LocalGlassSource provides if (sampleContent) null else glass) {
                        content(PaddingValues(
                            top = top + TopBarRowHeight,
                            bottom = bottom + if (tabs) FloatingNavBarHeight else 0.dp,
                        ))
                    }
                }
                Box(modifier = Modifier.fillMaxWidth().align(Alignment.TopCenter)) {
                    val hideProgress = topBarHideProgress?.invoke()?.coerceIn(0f, 1f) ?: 0f
                    var pinnedHeightPx by remember { mutableIntStateOf(0) }
                    val extraOffsetPx = pinnedOffset().coerceAtLeast(0)
                    val topBarRowPx = with(density) { TopBarRowHeight.toPx() }
                    val hiddenPx = (topBarRowPx * hideProgress).roundToInt()
                    val glassHeight = if (pinnedContent != null) {
                        val uncoveredPx = minOf(extraOffsetPx, pinnedHeightPx)
                        val coveredPinnedDp = with(density) { (pinnedHeightPx - uncoveredPx).coerceAtLeast(0).toDp() }
                        val visibleBarDp = with(density) { (topBarRowPx - hiddenPx).coerceAtLeast(0f).toDp() }
                        top + visibleBarDp + coveredPinnedDp + TopBarEdgeExtend
                    } else {
                        top + lerp(TopBarRowHeight + TopBarEdgeExtend, 16.dp, hideProgress)
                    }
                    Box(modifier = Modifier
                        .fillMaxWidth()
                        .height(glassHeight)
                        .lensTarget()
                        .topBarGlass(edgeStrength, stableBlur = topBarContent != null))

                    Column(
                        Modifier.fillMaxWidth().windowInsetsPadding(
                            systemBars.only(WindowInsetsSides.Top + WindowInsetsSides.Horizontal),
                        ),
                    ) {
                        if (topBarContent == null) {
                            Box(Modifier.fillMaxWidth().height(TopBarRowHeight).clipToBounds()) {
                                if (hideProgress < 1f) {
                                    Box(Modifier.graphicsLayer {
                                        alpha = 1f - hideProgress
                                        if (!reduceMotion) translationY = -TopBarRowHeight.toPx() * hideProgress
                                    }) {
                                        OolongTitleRow(
                                            title = title,
                                            titleIcon = titleIcon,
                                            showTitleIcon = showTitleIcon,
                                            scrolledTitle = scrolledTitle,
                                            titleRoll = titleRoll,
                                            onBack = onBack,
                                            onTitleClick = onTitleClick,
                                            actions = actions,
                                        )
                                    }
                                }
                            }
                        } else {
                            Box(Modifier.fillMaxWidth().height(TopBarRowHeight), contentAlignment = Alignment.Center) {
                                topBarContent(fraction.coerceIn(0f, 1f))
                            }
                        }
                        if (pinnedContent != null) {
                            Box(
                                Modifier
                                    .fillMaxWidth()
                                    .onSizeChanged { pinnedHeightPx = it.height }
                                    .offset { IntOffset(0, extraOffsetPx - hiddenPx) },
                            ) {
                                pinnedContent()
                            }
                        }
                    }
                }
                if (tabs) {
                    FloatingNavBar(
                        currentPosition = selectedTab,
                        onSelect = onTab,
                        unreadCount = unreadCount,
                        collapsedFraction = { fraction },
                        modifier = Modifier.align(Alignment.BottomCenter),
                    )
                }
            }
        }
    }
}

private enum class TopBarSlot { Navigation, Title, Actions }

@Composable
private fun OolongTitleRow(
    title: String,
    titleIcon: String,
    showTitleIcon: Boolean,
    scrolledTitle: String,
    titleRoll: () -> Float,
    onBack: (() -> Unit)?,
    onTitleClick: (() -> Unit)?,
    actions: @Composable RowScope.() -> Unit,
) {
    val capsule = SmoothCornerShape.Capsule
    CompositionLocalProvider(LocalContentColor provides LocalOolongColors.current.topBarContent) {
        SubcomposeLayout(
            Modifier.fillMaxWidth().height(TopBarRowHeight).padding(horizontal = TopBarRowPadding),
        ) { constraints ->
            val width = constraints.maxWidth
            val height = constraints.maxHeight
            val loose = constraints.copy(minWidth = 0, minHeight = 0)
            val nav = onBack?.let { back ->
                subcompose(TopBarSlot.Navigation) {
                    IconButton(onClick = back, modifier = Modifier.size(TopBarItemHeight).oolongFloatingGlass(capsule)) {
                        Icon(painterResource(R.drawable.oolong_round_arrow_back), contentDescription = "返回")
                    }
                }.first().measure(loose)
            }
            val acts = subcompose(TopBarSlot.Actions) {
                Row(modifier = Modifier.oolongFloatingGlass(capsule), verticalAlignment = Alignment.CenterVertically,
                    content = actions)
            }.first().measure(loose)
            val titleStart = (nav?.width ?: 0) + (if (nav != null) 8.dp else 4.dp).roundToPx()
            val titleRoom = (width - titleStart - 8.dp.roundToPx() - acts.width).coerceAtLeast(0)
            val text = subcompose(TopBarSlot.Title) {
                OolongTopBarTitle(title, titleIcon, showTitleIcon, scrolledTitle, titleRoll, onTitleClick)
            }.first().measure(loose.copy(maxWidth = titleRoom))
            layout(width, height) {
                nav?.placeRelative(0, (height - nav.height) / 2)
                acts.placeRelative(width - acts.width, (height - acts.height) / 2)
                text.placeRelative(titleStart, (height - text.height) / 2, zIndex = -1f)
            }
        }
    }
}

/**
 * Uses Oolong's docked avatar and name spacing. The reader's title rolls with the list itself,
 * so even a fast reversal or a restored scroll position keeps its heading in the same place.
 */
@Composable
private fun OolongTopBarTitle(
    title: String,
    titleIcon: String,
    showTitleIcon: Boolean,
    scrolledTitle: String,
    progress: () -> Float,
    onTitleClick: (() -> Unit)?,
) {
    if (scrolledTitle.isBlank()) {
        val action = if (onTitleClick != null) Modifier.clickable(role = Role.Button, onClick = onTitleClick) else Modifier
        ForumTitle(
            title, titleIcon, showTitleIcon, reader = false,
            modifier = action.semantics(mergeDescendants = true) { heading() },
        )
        return
    }

    val threadHeading by remember(progress) { derivedStateOf { progress() >= 0.5f } }
    val heading = if (threadHeading) scrolledTitle else title
    val openForum = onTitleClick?.takeUnless { threadHeading }
    val action = if (openForum != null) Modifier.clickable(
        interactionSource = null, indication = null, role = Role.Button, onClick = openForum,
    ) else Modifier
    val accessible = Modifier.clearAndSetSemantics {
        heading()
        text = AnnotatedString(heading)
        if (openForum != null) {
            role = Role.Button
            onClick("打开版面") {
                openForum()
                true
            }
        }
    }.then(action)
    if (LocalReduceMotion.current) {
        ForumTitle(
            heading,
            titleIcon,
            showTitleIcon && !threadHeading,
            reader = true,
            modifier = accessible,
            threadTitle = threadHeading,
        )
        return
    }

    val travel = with(LocalDensity.current) { DockedAvatarSize.toPx() }
    Box(
        modifier = accessible.height(TopBarItemHeight).clipToBounds(),
        contentAlignment = Alignment.CenterStart,
    ) {
        ForumTitle(
            title,
            titleIcon,
            showTitleIcon,
            reader = true,
            modifier = Modifier.graphicsLayer {
                val fraction = progress()
                translationY = -travel * fraction
                alpha = 1f - fraction
            },
        )
        ForumTitle(
            scrolledTitle,
            "",
            false,
            reader = true,
            threadTitle = true,
            modifier = Modifier.graphicsLayer {
                val fraction = progress()
                translationY = travel * (1f - fraction)
                alpha = fraction
            },
        )
    }
}

@Composable
private fun ForumTitle(
    title: String,
    icon: String,
    showIcon: Boolean,
    reader: Boolean,
    modifier: Modifier,
    threadTitle: Boolean = false,
) {
    val headingStyle = MaterialTheme.typography.h6
    val shadow = if (threadTitle) {
        val tint = if (MaterialTheme.colors.isLight) Color.White else Color.Black
        Shadow(color = tint.copy(alpha = 0.84f), blurRadius = with(LocalDensity.current) { 4.dp.toPx() })
    } else headingStyle.shadow
    val style = if (reader) headingStyle.copy(
        fontSize = 15.sp, lineHeight = 19.sp,
        fontWeight = if (threadTitle) FontWeight.Bold else FontWeight.SemiBold,
        shadow = shadow,
    ) else headingStyle.copy(fontWeight = FontWeight.Bold)
    Row(modifier, verticalAlignment = Alignment.CenterVertically) {
        if (showIcon) {
            ForumIcon(icon, DockedAvatarSize)
            Spacer(Modifier.width(DockedNameGap))
        }
        Text(
            text = title,
            modifier = Modifier.weight(1f, fill = false),
            style = style,
            maxLines = if (threadTitle) 2 else 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}
