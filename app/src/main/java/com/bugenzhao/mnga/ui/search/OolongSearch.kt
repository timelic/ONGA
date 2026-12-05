package com.bugenzhao.mnga.ui.search

import android.content.Context
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.displayCutoutPadding
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.CircularProgressIndicator
import androidx.compose.material.Divider
import androidx.compose.material.Icon
import androidx.compose.material.MaterialTheme
import androidx.compose.material.Text
import androidx.compose.material.TextButton
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.Search
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.bugenzhao.mnga.ForumItem
import com.bugenzhao.mnga.TopicItem
import com.bugenzhao.mnga.ui.chrome.GlassSource
import com.bugenzhao.mnga.ui.chrome.LocalGlassSource
import com.bugenzhao.mnga.ui.chrome.ProvideGlassAppearance
import com.bugenzhao.mnga.ui.chrome.floatingGlass
import com.bugenzhao.mnga.ui.chrome.oolongGlassContent
import com.bugenzhao.mnga.ui.discover.ForumIcon
import com.bugenzhao.mnga.ui.discover.OolongHot
import com.bugenzhao.mnga.ui.settings.LocalOolongColors
import dev.chrisbanes.haze.rememberHazeState
import com.bugenzhao.mnga.ui.settings.OolongSegments
import kotlinx.coroutines.launch
import oolong.core.designsystem.theme.Corners
import oolong.core.designsystem.theme.LocalReduceMotion
import oolong.core.designsystem.theme.Motion
import oolong.core.designsystem.theme.PressFeedback
import oolong.core.designsystem.theme.SmoothCornerShape
import oolong.core.designsystem.theme.pressScale
import org.json.JSONArray

// Adapted from Oolong caaa39ef, GPL-3.0: ui/search/SearchPage.kt, SearchHistory.kt,
// ui/search/forum/SearchForumPage.kt and ui/main/MainSearch.kt (the top MainSearchField).
@Composable
fun OolongSearch(
    query: String,
    onQueryChange: (String) -> Unit,
    onSearch: () -> Unit,
    forums: List<ForumItem>,
    topics: List<TopicItem>,
    forumsLoading: Boolean,
    topicsLoading: Boolean,
    forumsError: String?,
    topicsError: String?,
    onForum: (ForumItem) -> Unit,
    onTopic: (TopicItem) -> Unit,
    onTag: (String) -> Unit,
    onBack: () -> Unit,
    forumScope: ForumItem? = null,
    initialQuery: String = "",
    onVisibleTopics: ((List<TopicItem>) -> Unit)? = null,
    onAuthor: ((String) -> Unit)? = null,
) {
    val colors = LocalOolongColors.current
    val context = LocalContext.current
    val preferences = remember(context) { context.getSharedPreferences("search_history", Context.MODE_PRIVATE) }
    val historyKey = forumScope?.let { "keywords-${it.key}" } ?: "keywords"
    var history by remember(preferences, historyKey) {
        val saved = runCatching { JSONArray(preferences.getString(historyKey, "[]") ?: "[]") }.getOrElse { JSONArray() }
        mutableStateOf(List(saved.length()) { saved.optString(it) }.filter(String::isNotBlank))
    }
    fun saveHistory(entries: List<String>) {
        history = entries
        preferences.edit().putString(historyKey, JSONArray(entries).toString()).apply()
    }
    var submitted by rememberSaveable { mutableStateOf(initialQuery) }
    val focus = LocalFocusManager.current
    val pager = rememberPagerState(initialPage = 0) { if (forumScope == null) 2 else 1 }
    val scope = rememberCoroutineScope()
    val hazeState = rememberHazeState()
    val glass = remember(hazeState) { GlassSource(hazeState) }
    val editing = submitted.isNotEmpty() && submitted != query.trim()
    val back: () -> Unit = { if (editing) submitted = "" else onBack() }
    val submit: (String) -> Unit = { input ->
        val term = input.trim()
        if (term.isNotEmpty()) {
            onQueryChange(term)
            submitted = term
            saveHistory((listOf(term) + history.filterNot { it == term }).take(30))
            focus.clearFocus()
            onSearch()
        }
    }
    BackHandler(editing, onBack = back)

    CompositionLocalProvider(LocalGlassSource provides glass) {
        ProvideGlassAppearance {
            Column(
                Modifier.fillMaxSize().background(colors.background)
                    .statusBarsPadding().displayCutoutPadding().navigationBarsPadding().imePadding(),
            ) {
                OolongTopSearchField(
                    query = query,
                    placeholder = forumScope?.let { "在 ${it.name} 内搜索" } ?: "搜索版面或主题",
                    focusOnOpen = submitted.isEmpty(),
                    onChange = onQueryChange,
                    onSearch = { submit(query) },
                    onBack = back,
                    onClear = { onQueryChange(""); submitted = "" },
                )
                AnimatedVisibility(submitted.isNotEmpty() && forumScope == null) {
                    OolongSegments(
                        listOf("主题", "板块"), pager.currentPage,
                        { scope.launch { pager.animateScrollToPage(it) } },
                        Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 4.dp),
                        fill = true,
                    )
                }
                Box(Modifier.weight(1f).fillMaxWidth().oolongGlassContent()) {
                    CompositionLocalProvider(LocalGlassSource provides null) {
                        if (submitted.isEmpty()) {
                            SearchHistory(history, submit, { term -> saveHistory(history - term) }, { saveHistory(emptyList()) })
                        } else {
                            HorizontalPager(pager, modifier = Modifier.fillMaxSize()) { page ->
                                if (page == 0) {
                                    val scroll = rememberLazyListState()
                                    if (topics.isEmpty()) {
                                        SearchState(topicsLoading, topicsError, "没有相关主题") { submit(submitted) }
                                    } else {
                                        OolongHot(topics, topicsLoading, topicsError, onTopic, onTag, { submit(submitted) },
                                            scroll, PaddingValues(0.dp), onVisibleTopics, onAuthor)
                                    }
                                } else {
                                    LazyColumn(Modifier.fillMaxSize()) {
                                        items(forums, key = { it.key }) { forum ->
                                            Row(
                                                Modifier.fillMaxWidth().clickable(role = Role.Button) { onForum(forum) }
                                                    .semantics { contentDescription = "版面 ${forum.name}" }.padding(16.dp),
                                                verticalAlignment = Alignment.CenterVertically,
                                                horizontalArrangement = Arrangement.spacedBy(16.dp),
                                            ) {
                                                ForumIcon(forum.iconUrl, 48.dp)
                                                Text(forum.name, style = MaterialTheme.typography.subtitle1)
                                            }
                                            Divider(Modifier.padding(horizontal = 16.dp), color = colors.divider)
                                        }
                                        if (forumsLoading || forumsError != null || forums.isEmpty()) item {
                                            SearchState(forumsLoading, forumsError, "没有相关版面") { submit(submitted) }
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

private val FieldHeight = 48.dp
private val FieldShape = SmoothCornerShape.Capsule

@Composable
private fun OolongTopSearchField(
    query: String,
    placeholder: String,
    focusOnOpen: Boolean,
    onChange: (String) -> Unit,
    onSearch: () -> Unit,
    onBack: () -> Unit,
    onClear: () -> Unit,
) {
    val colors = LocalOolongColors.current
    val requester = remember { FocusRequester() }
    var wantsFocus by rememberSaveable { mutableStateOf(focusOnOpen) }
    LaunchedEffect(Unit) {
        if (wantsFocus) {
            withFrameNanos { }
            requester.requestFocus()
            wantsFocus = false
        }
    }
    val reduced = LocalReduceMotion.current
    Row(
        Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 4.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        val backPress = remember { MutableInteractionSource() }
        FieldButton(
            icon = Icons.AutoMirrored.Filled.ArrowBack, label = "返回", onClick = onBack,
            modifier = Modifier.size(FieldHeight).floatingGlass(FieldShape, backPress),
            interaction = backPress,
        )
        Row(
            Modifier.weight(1f).height(FieldHeight).floatingGlass(FieldShape),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(Modifier.size(width = 46.dp, height = FieldHeight), contentAlignment = Alignment.Center) {
                if (query.isBlank()) {
                    Icon(Icons.Default.Search, contentDescription = null, tint = colors.text, modifier = Modifier.size(24.dp))
                } else {
                    FieldButton(Icons.Default.Search, "提交搜索", onSearch, Modifier.fillMaxSize())
                }
            }
            BasicTextField(
                value = query,
                onValueChange = onChange,
                singleLine = true,
                textStyle = MaterialTheme.typography.body1.copy(color = colors.text),
                cursorBrush = SolidColor(colors.accent),
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                keyboardActions = KeyboardActions(onSearch = { onSearch() }),
                modifier = Modifier.weight(1f).focusRequester(requester).semantics { contentDescription = placeholder },
                decorationBox = { field ->
                    Box(contentAlignment = Alignment.CenterStart) {
                        if (query.isEmpty()) {
                            Text(placeholder, color = colors.textSecondary, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                        field()
                    }
                },
            )
            AnimatedVisibility(
                visible = query.isNotEmpty(),
                enter = if (reduced) fadeIn(Motion.fadeIn()) else fadeIn(Motion.fadeIn()) + scaleIn(Motion.settle(), initialScale = 0.6f),
                exit = if (reduced) fadeOut(Motion.fadeOut()) else fadeOut(Motion.fadeOut()) + scaleOut(Motion.dismiss(), targetScale = 0.6f),
            ) {
                FieldButton(Icons.Default.Close, "清除", onClick = {
                    onClear()
                    requester.requestFocus()
                }, modifier = Modifier.size(FieldHeight))
            }
        }
    }
}

@Composable
private fun FieldButton(
    icon: ImageVector,
    label: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    interaction: MutableInteractionSource = remember { MutableInteractionSource() },
) {
    Box(
        modifier.clickable(interaction, PressFeedback.overlay(FieldShape), role = Role.Button, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Icon(icon, contentDescription = label, tint = LocalOolongColors.current.text, modifier = Modifier.size(24.dp))
    }
}

@Composable
private fun SearchHistory(entries: List<String>, onSearch: (String) -> Unit, forget: (String) -> Unit, clear: () -> Unit) {
    var expanded by rememberSaveable { mutableStateOf(false) }
    val colors = LocalOolongColors.current
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState())) {
        Row(
            Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 16.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text("搜索历史", Modifier.weight(1f), style = MaterialTheme.typography.subtitle1)
            if (entries.isNotEmpty()) Text("清空", Modifier.clickable(role = Role.Button, onClick = clear),
                style = MaterialTheme.typography.button)
        }
        FlowRow(
            Modifier.fillMaxWidth().padding(horizontal = 16.dp).animateContentSize(Motion.settle()),
            horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            (if (expanded) entries else entries.take(6)).forEach { keyword ->
                key(keyword) {
                    val press = remember { MutableInteractionSource() }
                    Text(keyword, Modifier.pressScale(press).clip(Corners.full).background(colors.chip)
                        .combinedClickable(press, PressFeedback.overlay(Corners.full), onLongClickLabel = "删除",
                            onLongClick = { forget(keyword) }, onClick = { onSearch(keyword) })
                        .padding(horizontal = 16.dp, vertical = 8.dp),
                        maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            }
        }
        if (entries.size > 6) {
            TextButton(onClick = { expanded = !expanded }, modifier = Modifier.fillMaxWidth()) {
                Icon(Icons.Default.ExpandMore, null, Modifier.size(16.dp).rotate(if (expanded) 180f else 0f))
                Text(if (expanded) "收起" else "展开更多")
            }
        }
        if (entries.isEmpty()) {
            Box(Modifier.fillMaxWidth().padding(16.dp), contentAlignment = Alignment.Center) {
                Text("暂无搜索历史", color = colors.textSecondary)
            }
        }
    }
}

@Composable
private fun SearchState(loading: Boolean, error: String?, empty: String, retry: () -> Unit) {
    val colors = LocalOolongColors.current
    Column(Modifier.fillMaxWidth().padding(32.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        when {
            loading -> CircularProgressIndicator(Modifier.size(24.dp), strokeWidth = 2.dp)
            error != null -> {
                Text(error, color = colors.textSecondary, maxLines = 3, overflow = TextOverflow.Ellipsis)
                TextButton(onClick = retry) { Text("重试") }
            }
            else -> Text(empty, color = colors.textSecondary)
        }
    }
}
