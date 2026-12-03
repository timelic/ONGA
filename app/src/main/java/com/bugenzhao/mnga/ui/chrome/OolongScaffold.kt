// Ported from Oolong's GlassScaffold.kt and GlassTopBar.kt (caaa39ef, GPL-3.0).
package com.bugenzhao.mnga.ui.chrome

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBars
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.material.Icon
import androidx.compose.material.IconButton
import androidx.compose.material.LocalContentColor
import androidx.compose.material.MaterialTheme
import androidx.compose.material.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.layout.SubcomposeLayout
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.bugenzhao.mnga.R
import com.bugenzhao.mnga.ui.settings.LocalOolongColors
import dev.chrisbanes.haze.ExperimentalHazeApi
import dev.chrisbanes.haze.rememberHazeState
import oolong.core.designsystem.theme.LocalReduceMotion
import oolong.core.designsystem.theme.Motion
import oolong.core.designsystem.theme.SmoothCornerShape

private val TopBarRowHeight = 56.dp
private val TopBarItemHeight = 48.dp
private val TopBarRowPadding = 16.dp
private val TopBarEdgeExtend = 24.dp
private val TopBarEdgeReveal = 32.dp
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
    content: @Composable (PaddingValues) -> Unit,
) {
    val state = rememberHazeState()
    val glass = remember(state) { GlassSource(state) }
    val systemBars = WindowInsets.systemBars.union(WindowInsets.displayCutout)
    val density = LocalDensity.current
    val top = with(density) { systemBars.getTop(this).toDp() }
    val bottom = with(density) { systemBars.getBottom(this).toDp() }

    val pageScroll = remember(title, selectedTab) { OolongPageScroll() }
    var compactWalk by remember(title, selectedTab) { mutableFloatStateOf(0f) }
    val revealPx = with(density) { TopBarEdgeReveal.toPx().coerceAtLeast(1f) }
    val edgeStrength = remember(pageScroll, revealPx) { { pageScroll.reveal(revealPx) } }
    val compactPx = with(density) { AutoCompactDistance.toPx() }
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
        if (tabs && !LocalReduceMotion.current && compactWalk >= compactPx) 1f else 0f,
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
                    Box(modifier = Modifier
                        .fillMaxWidth()
                        .height(top + TopBarRowHeight + TopBarEdgeExtend)
                        .topBarGlass(edgeStrength))

                    Column(
                        Modifier.fillMaxWidth().windowInsetsPadding(
                            systemBars.only(WindowInsetsSides.Top + WindowInsetsSides.Horizontal),
                        ),
                    ) {
                        OolongTitleRow(title = title, onBack = onBack, actions = actions)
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
    onBack: (() -> Unit)?,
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
                Text(
                    title,
                    modifier = Modifier.semantics { heading() },
                    style = MaterialTheme.typography.h6,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }.first().measure(loose.copy(maxWidth = titleRoom))
            layout(width, height) {
                nav?.placeRelative(0, (height - nav.height) / 2)
                acts.placeRelative(width - acts.width, (height - acts.height) / 2)
                text.placeRelative(titleStart, (height - text.height) / 2, zIndex = -1f)
            }
        }
    }
}
