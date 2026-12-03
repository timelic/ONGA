package com.bugenzhao.mnga.ui.discover

// Adapted from Oolong at caaa39ef: ui/main/home/{HomePage,RecentForums}.kt and ui/designsystem/{Chip,SharedHeader}.kt.
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.Icon
import androidx.compose.material.MaterialTheme
import androidx.compose.material.Text
import androidx.compose.material.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil3.compose.AsyncImage
import com.bugenzhao.mnga.ForumGroup
import com.bugenzhao.mnga.ForumItem
import com.bugenzhao.mnga.R
import com.bugenzhao.mnga.ui.chrome.oolongPageScroll
import com.bugenzhao.mnga.ui.settings.LocalOolongColors
import oolong.core.designsystem.theme.Corners
import oolong.core.designsystem.theme.LocalReduceMotion
import oolong.core.designsystem.theme.Motion
import oolong.core.designsystem.theme.PressFeedback
import oolong.core.designsystem.theme.pressScale
import oolong.core.designsystem.theme.Spacing
import oolong.core.designsystem.theme.TextStyles

@Composable
fun OolongHome(
    groups: List<ForumGroup>,
    favorites: List<ForumItem>,
    loading: Boolean,
    error: String?,
    onForum: (ForumItem) -> Unit,
    onRetry: () -> Unit,
    scroll: LazyListState,
    padding: PaddingValues,
    recentForums: List<ForumItem> = emptyList(),
) {
    val largeText = LocalDensity.current.fontScale > 1.2f
    val reduceMotion = LocalReduceMotion.current
    val favoriteRows = remember(favorites) { favorites.chunked(ForumColumnCount) }
    val recentColumns = if (largeText) 4 else 5
    val recentRows = remember(recentForums, recentColumns) { recentForums.take(recentColumns * 3).chunked(recentColumns) }
    var recentOpen by rememberSaveable { mutableStateOf(false) }
    val categoryIndex = (if (recentRows.isNotEmpty()) 1 else 0) +
        (if (favoriteRows.isNotEmpty()) favoriteRows.size + 1 else 0)

    var selectedKey by rememberSaveable { mutableStateOf<String?>(null) }
    val selected = groups.indexOfFirst { it.categoryKey() == selectedKey }.coerceAtLeast(0)
    val rows = remember(groups) { groups.map { it.forums.chunked(ForumColumnCount) } }
    val direction = if (LocalLayoutDirection.current == LayoutDirection.Ltr) 1 else -1
    val select: (Int) -> Unit = { index ->
        if (index in groups.indices && index != selected) {
            selectedKey = groups[index].categoryKey()
            if (scroll.firstVisibleItemIndex > categoryIndex) scroll.requestScrollToItem(categoryIndex)
        }
    }
    val currentSelection by rememberUpdatedState(selected)
    val currentSelect by rememberUpdatedState(select)
    // Only the category grid handles horizontal swipes. The shared content stays in one list.
    val categorySwipe = Modifier.pointerInput(direction, groups.size) {
        if (groups.size <= 1) return@pointerInput
        var distance = 0f
        val threshold = 36.dp.toPx()
        detectHorizontalDragGestures(
            onDragStart = { distance = 0f },
            onHorizontalDrag = { _, delta -> distance += delta * direction },
            onDragEnd = {
                if (distance > threshold) currentSelect(currentSelection - 1)
                else if (distance < -threshold) currentSelect(currentSelection + 1)
            },
        )
    }

    OolongPullRefresh(
        refreshing = loading && groups.isNotEmpty(),
        onRefresh = onRetry,
        indicatorTop = padding.calculateTopPadding(),
    ) {
        LazyColumn(state = scroll, contentPadding = padding, modifier = Modifier.fillMaxSize().oolongPageScroll(scroll)) {
            if (recentRows.isNotEmpty()) {
                item(key = "RecentForums") {
                    QuickForums("最近访问", recentRows, recentColumns, recentOpen, { recentOpen = !recentOpen }, onForum)
                }
            }
            if (favoriteRows.isNotEmpty()) {
                item(key = "TopForumHeader") { ForumSectionHeader("收藏版面") }
                items(favoriteRows, key = { "favorite-${it.first().key}" }) { row ->
                    ForumRow(row, onForum)
                }
            }
            if (groups.isNotEmpty()) {
                stickyHeader(key = "CategoryTabs") { CategoryTabs(groups, selected, select) }
                items(rows[selected].size, key = { index -> "category-row-$index" }) { index ->
                    AnimatedContent(
                        targetState = selected,
                        modifier = Modifier.fillMaxWidth().clipToBounds().then(categorySwipe),
                        transitionSpec = {
                            if (reduceMotion) EnterTransition.None togetherWith ExitTransition.None
                            else {
                                val side = (if (targetState > initialState) 1 else -1) * direction
                                slideInHorizontally(Motion.settle()) { it * side } togetherWith
                                    slideOutHorizontally(Motion.settle()) { -it * side }
                            }
                        },
                        label = "forum category row",
                    ) { category ->
                        rows.getOrNull(category)?.getOrNull(index)?.let { ForumRow(it, onForum) }
                    }
                }
            }
            if (groups.isEmpty() || error != null) {
                item(key = "State") { DiscoverState(loading, error, "暂无版面", onRetry) }
            }
            item(key = "EndSpace") { Spacer(Modifier.height(12.dp)) }
        }
    }
}

@Composable
private fun CategoryTabs(
    groups: List<ForumGroup>,
    selected: Int,
    onSelect: (Int) -> Unit,
) {
    val colors = LocalOolongColors.current
    val tabs = rememberLazyListState()
    val reduceMotion = LocalReduceMotion.current
    LaunchedEffect(selected, groups.size) {
        if (selected !in groups.indices) return@LaunchedEffect
        if (tabs.layoutInfo.visibleItemsInfo.none { it.index == selected }) {
            if (reduceMotion) tabs.scrollToItem(selected) else tabs.animateScrollToItem(selected)
        }
    }
    LazyRow(
        state = tabs,
        modifier = Modifier.fillMaxWidth().background(colors.background).selectableGroup(),
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 6.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        itemsIndexed(groups, key = { _, group -> group.categoryKey() }) { index, group ->
            val active = index == selected
            val press = remember { MutableInteractionSource() }
            val background by animateColorAsState(
                if (active) colors.accent.copy(alpha = 0.14f) else colors.chip,
                Motion.snap(), label = "category capsule",
            )
            Text(
                text = group.name,
                modifier = Modifier.pressScale(press)
                    .clip(Corners.full)
                    .background(background)
                    .semantics { contentDescription = "分类 ${group.name}" }
                    .selectable(
                        selected = active,
                        interactionSource = press,
                        indication = PressFeedback.overlay(Corners.full),
                        role = Role.Tab,
                        onClick = { onSelect(index) },
                    )
                    .padding(horizontal = 12.dp, vertical = 6.dp),
                color = if (active) colors.accent else colors.textSecondary,
                fontSize = 13.sp,
                fontWeight = if (active) FontWeight.Bold else FontWeight.Medium,
                maxLines = 1,
            )
        }
    }
}

private const val ForumColumnCount = 2

private fun ForumGroup.categoryKey(): String = "category:${name}:${forums.firstOrNull()?.key.orEmpty()}"

@Composable
private fun ForumSectionHeader(title: String) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier.fillMaxWidth().padding(start = 16.dp, end = 8.dp).heightIn(min = 40.dp),
    ) {
        SectionChip(title)
    }
}

@Composable
private fun SectionChip(title: String) {
    val colors = MaterialTheme.colors
    val background = if (colors.isLight) colors.primary else colors.primary.copy(alpha = 0.30f)
    val textColor = if (colors.isLight) colors.onPrimary else colors.primary
    Text(
        title,
        fontSize = 12.sp,
        fontWeight = FontWeight.Bold,
        color = textColor,
        modifier = Modifier.background(background, Corners.full).padding(horizontal = 16.dp, vertical = 4.dp),
    )
}

@Composable
private fun ForumRow(forums: List<ForumItem>, onForum: (ForumItem) -> Unit) {
    Row(Modifier.fillMaxWidth()) {
        forums.forEach { forum ->
            val press = remember(forum.key) { MutableInteractionSource() }
            Row(
                modifier = Modifier
                    .weight(1f)
                    .semantics { contentDescription = "版面 ${forum.name}" }
                    .clickable(
                        interactionSource = press,
                        indication = PressFeedback.overlay(Corners.md),
                        role = Role.Button,
                        onClick = { onForum(forum) },
                    )
                    .padding(horizontal = 16.dp, vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                ForumIcon(forum.iconUrl, 24.dp)
                Spacer(Modifier.width(8.dp))
                Text(
                    text = forum.name,
                    modifier = Modifier.weight(1f),
                    fontSize = 15.sp,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
        repeat(ForumColumnCount - forums.size) { Spacer(Modifier.weight(1f)) }
    }
}

@Composable
private fun QuickForums(
    title: String,
    rows: List<List<ForumItem>>,
    columns: Int,
    open: Boolean,
    onToggle: () -> Unit,
    onForum: (ForumItem) -> Unit,
) {
    val expandable = rows.size > 1
    val reduceMotion = LocalReduceMotion.current
    val angle by animateFloatAsState(
        if (open) 180f else 0f, if (reduceMotion) snap() else Motion.settle(), label = "recent forums arrow",
    )
    Column {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.fillMaxWidth().padding(start = 16.dp, end = Spacing.sm, top = Spacing.xs, bottom = Spacing.xxs),
        ) {
            SectionChip(title)
            Spacer(Modifier.weight(1f))
            if (expandable) {
                val press = remember { MutableInteractionSource() }
                Box(
                    modifier = Modifier.pressScale(press)
                        .size(width = 36.dp, height = 28.dp)
                        .clip(Corners.full)
                        .background(chipColor())
                        .semantics { contentDescription = if (open) "收起常用版面" else "展开常用版面" }
                        .clickable(
                            interactionSource = press,
                            indication = PressFeedback.overlay(Corners.full),
                            role = Role.Button,
                            onClick = onToggle,
                        ),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        DiscoverIcons.ExpandMore,
                        contentDescription = null,
                        tint = mutedColor(),
                        modifier = Modifier.size(20.dp).rotate(angle),
                    )
                }
            }
        }
        rows.firstOrNull()?.let { TileRow(it, columns, onForum) }
        AnimatedVisibility(
            visible = expandable && open,
            enter = if (reduceMotion) EnterTransition.None else fadeIn(Motion.fadeIn()) + expandVertically(Motion.settle()),
            exit = if (reduceMotion) ExitTransition.None else fadeOut(Motion.fadeOut()) + shrinkVertically(Motion.dismiss()),
        ) {
            Column { rows.drop(1).forEach { TileRow(it, columns, onForum) } }
        }
        Spacer(Modifier.height(Spacing.xs))
    }
}

@Composable
private fun TileRow(forums: List<ForumItem>, columns: Int, onForum: (ForumItem) -> Unit) {
    Row(Modifier.fillMaxWidth().padding(horizontal = Spacing.xs)) {
        forums.forEach { forum ->
            val press = remember(forum.key) { MutableInteractionSource() }
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(6.dp),
                modifier = Modifier.weight(1f).padding(horizontal = 2.dp)
                    .pressScale(press)
                    .clip(Corners.lg)
                    .semantics { contentDescription = "版面 ${forum.name}" }
                    .clickable(
                        interactionSource = press,
                        indication = PressFeedback.overlay(Corners.lg),
                        role = Role.Button,
                        onClick = { onForum(forum) },
                    )
                    .padding(vertical = 6.dp),
            ) {
                ForumIcon(forum.iconUrl, 56.dp, shape = Corners.lg)
                Text(
                    forum.name, style = TextStyles.footnote, textAlign = TextAlign.Center,
                    maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(horizontal = 2.dp),
                )
            }
        }
        repeat(columns - forums.size) { Spacer(Modifier.weight(1f)) }
    }
}

/** MNGA's default board icon, shown until NGA's board image is available. */
@Composable
internal fun ForumIcon(url: String, size: Dp, shape: Shape = CircleShape) {
    var loaded by remember(url) { mutableStateOf(false) }
    Box(
        modifier = Modifier.size(size).clip(shape).background(chipColor()).semantics {
            stateDescription = if (loaded) "已加载" else "默认版面图标"
        },
        contentAlignment = Alignment.Center,
    ) {
        if (!loaded) {
            Icon(
                painterResource(R.drawable.nga_default_forum_icon),
                contentDescription = null,
                tint = LocalOolongColors.current.accent,
                modifier = Modifier.fillMaxSize(0.74f),
            )
        }
        if (url.isNotBlank()) {
            AsyncImage(
                model = url,
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier.matchParentSize(),
                onLoading = { loaded = false },
                onSuccess = { loaded = true },
                onError = { loaded = false },
            )
        }
    }
}

@Composable
internal fun DiscoverState(loading: Boolean, error: String?, emptyText: String, onRetry: () -> Unit) {
    Column(
        modifier = Modifier.fillMaxWidth().padding(horizontal = 24.dp, vertical = 32.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        when {
            loading -> WavyLoader()
            error != null -> {
                Text(error, color = mutedColor(), textAlign = TextAlign.Center)
                TextButton(onClick = onRetry) { Text("重试") }
            }
            else -> Text(emptyText, color = mutedColor(), textAlign = TextAlign.Center)
        }
    }
}

@Composable
internal fun chipColor() = MaterialTheme.colors.onBackground.copy(alpha = if (MaterialTheme.colors.isLight) 0.045f else 0.13f)

@Composable
internal fun mutedColor() = MaterialTheme.colors.onBackground.copy(alpha = 0.60f)
