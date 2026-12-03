package com.bugenzhao.mnga.ui.settings

import android.os.Build
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.GenericShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.Slider
import androidx.compose.material.Surface
import androidx.compose.material.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntRect
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Popup
import androidx.compose.ui.window.PopupPositionProvider
import androidx.compose.ui.window.PopupProperties
import com.bugenzhao.mnga.ui.chrome.oolongPageScroll
import oolong.core.designsystem.theme.Corners
import oolong.core.designsystem.theme.LocalReduceMotion
import oolong.core.designsystem.theme.Motion
import oolong.core.designsystem.theme.PressFeedback
import oolong.core.designsystem.theme.SmoothCornerShape
import kotlin.math.roundToInt

// Adapted from Oolong caaa39ef, GPL-3.0, ui/settings/theme/AppThemePage.kt,
// ui/settings/components/prefs/PrefsListItem.kt, and ui/designsystem/Switch.kt.
@Composable
fun OolongAppearance(appearance: Appearance, onChange: (Appearance) -> Unit, padding: PaddingValues) {
    val colors = LocalOolongColors.current
    val context = LocalContext.current
    val scroll = rememberLazyListState()
    LazyColumn(
        state = scroll,
        modifier = Modifier.fillMaxSize().oolongPageScroll(scroll),
        contentPadding = padding,
    ) {
        item("appearance-preview") { AppearancePicker(appearance, onChange) }
        item("night-background") {
            val choices = listOf(
                DarkBackground.Blue to "静谧蓝",
                DarkBackground.Grey to "深邃灰",
                DarkBackground.Black to "纯黑",
            )
            PreferenceGroup {
                ChoiceRow(
                    "深色背景", appearance.darkBackground, choices,
                    choiceColor = { appearance.copy(darkBackground = it).colors(context, dark = true).background },
                ) { onChange(appearance.copy(darkBackground = it)) }
            }
        }
        item("accent-title") { GroupHeader("主题色") }
        item("accent-grid") { AccentGrid(appearance, onChange) }
        item("glass") {
            GroupHeader("玻璃效果")
            PreferenceGroup {
                ChoiceRow(
                    "材质", appearance.glass,
                    listOf(GlassMode.Glass to "液态玻璃", GlassMode.Blur to "磨砂", GlassMode.Solid to "不透明"),
                ) { onChange(appearance.copy(glass = it)) }
                if (appearance.glass != GlassMode.Solid && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                    PreferenceDivider()
                    Column(Modifier.padding(start = 16.dp, top = 12.dp, end = 16.dp)) {
                        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                            Text("通透度", Modifier.weight(1f), fontSize = 16.sp, color = colors.text)
                            Text("${(appearance.glassClarity * 100).roundToInt()}%", fontSize = 14.sp, color = colors.textSecondary)
                        }
                        Slider(
                            value = appearance.glassClarity,
                            onValueChange = { onChange(appearance.copy(glassClarity = it)) },
                            modifier = Modifier.fillMaxWidth().semantics { contentDescription = "通透度" },
                        )
                    }
                }
                PreferenceDivider()
                PrefsRow(
                    "减弱动态效果",
                    "减少页面切换和控件弹跳",
                    modifier = Modifier.toggleable(
                        value = appearance.reduceMotion,
                        role = Role.Switch,
                        onValueChange = { onChange(appearance.copy(reduceMotion = it)) },
                    ),
                ) { AppearanceSwitch(appearance.reduceMotion) }
            }
        }
        item("reading-scale") {
            GroupHeader("阅读")
            var draft by remember(appearance.readingScale) { mutableFloatStateOf(appearance.readingScale) }
            PreferenceGroup {
                Column(Modifier.padding(start = 16.dp, top = 10.dp, end = 16.dp, bottom = 12.dp)) {
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        Text("正文字号", Modifier.weight(1f), fontSize = 16.sp, fontWeight = FontWeight.Medium, color = colors.text)
                        Text("${(draft * 100).roundToInt()}%", fontSize = 14.sp, color = colors.textSecondary)
                    }
                    Slider(
                        value = draft,
                        onValueChange = { draft = it },
                        valueRange = 0.85f..1.4f,
                        onValueChangeFinished = { onChange(appearance.copy(readingScale = draft)) },
                        modifier = Modifier.semantics { contentDescription = "正文字号" },
                    )
                    Text(
                        "帖子正文预览",
                        modifier = Modifier.fillMaxWidth().background(colors.card, Corners.md).padding(14.dp),
                        color = colors.text,
                        fontSize = (16 * draft).sp,
                        lineHeight = (24 * draft).sp,
                    )
                }
            }
        }
        item("appearance-bottom") { Spacer(Modifier.height(20.dp)) }
    }
}

@Composable
private fun AppearancePicker(appearance: Appearance, onChange: (Appearance) -> Unit) {
    val context = LocalContext.current
    val light = appearance.colors(context, dark = false)
    val dark = appearance.colors(context, dark = true)
    Row(
        modifier = Modifier.fillMaxWidth().selectableGroup().padding(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 4.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        AppearanceOption("浅色", appearance.mode == ThemeMode.Light, { onChange(appearance.copy(mode = ThemeMode.Light)) }) {
            HomePreview(light)
        }
        AppearanceOption("深色", appearance.mode == ThemeMode.Dark, { onChange(appearance.copy(mode = ThemeMode.Dark)) }) {
            HomePreview(dark)
        }
        AppearanceOption("跟随系统", appearance.mode == ThemeMode.System, { onChange(appearance.copy(mode = ThemeMode.System)) }) {
            HomePreview(light)
            Box(modifier = Modifier.fillMaxSize().clip(LowerRightHalf)) { HomePreview(dark) }
        }
    }
}

private val LowerRightHalf = GenericShape { size, _ ->
    moveTo(size.width, 0f)
    lineTo(size.width, size.height)
    lineTo(0f, size.height)
    close()
}

@Composable
private fun RowScope.AppearanceOption(name: String, selected: Boolean, onClick: () -> Unit, preview: @Composable BoxScope.() -> Unit) {
    val colors = LocalOolongColors.current
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = Modifier
            .weight(1f)
            .selectable(
                selected = selected, interactionSource = null,
                indication = PressFeedback.overlay(SmoothCornerShape(16.dp)),
                role = Role.RadioButton, onClick = onClick,
            )
            .padding(bottom = 8.dp),
    ) {
        Box(
            modifier = Modifier.fillMaxWidth().aspectRatio(9f / 17f)
                .border(2.dp, if (selected) colors.emphasis else Color.Transparent, SmoothCornerShape(16.dp))
                .padding(4.dp).border(1.dp, colors.divider, Corners.md).clip(Corners.md),
        ) {
            preview()
            if (selected) {
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier.align(Alignment.TopEnd).padding(6.dp).size(20.dp).background(colors.emphasis, CircleShape),
                ) { OolongSettingIcon(SettingIcon.Check, Modifier.size(14.dp), colors.onEmphasis) }
            }
        }
        Spacer(Modifier.height(8.dp))
        Text(
            name, fontSize = 13.sp, fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
            color = if (selected) colors.text else colors.textSecondary,
        )
    }
}

/** A home page in miniature: title, search field, tabs, posts and floating bottom bar. */
@Composable
private fun BoxScope.HomePreview(colors: OolongColors) {
    Column(
        verticalArrangement = Arrangement.spacedBy(6.dp),
        modifier = Modifier.matchParentSize().background(colors.background).padding(horizontal = 8.dp, vertical = 12.dp),
    ) {
        Bar(colors.topBarContent, width = 0.45f, height = 6.dp)
        Box(Modifier.fillMaxWidth().height(10.dp).background(colors.searchField, SmoothCornerShape.Capsule))
        Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            Box(Modifier.size(width = 18.dp, height = 6.dp).background(colors.emphasis, SmoothCornerShape.Capsule))
            repeat(2) { Box(Modifier.size(width = 14.dp, height = 6.dp).background(colors.chip, SmoothCornerShape.Capsule)) }
        }
        repeat(2) {
            Column(
                verticalArrangement = Arrangement.spacedBy(4.dp),
                modifier = Modifier.fillMaxWidth().background(colors.card, SmoothCornerShape(6.dp)).padding(6.dp),
            ) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    Box(Modifier.size(8.dp).background(colors.emphasis, CircleShape))
                    Bar(colors.text, width = 0.5f, height = 4.dp)
                }
                Bar(colors.textSecondary, width = 0.9f, height = 3.dp)
                Bar(colors.accent, width = 0.6f, height = 3.dp)
            }
        }
    }
    Row(
        horizontalArrangement = Arrangement.SpaceEvenly,
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier.align(Alignment.BottomCenter).padding(horizontal = 14.dp, vertical = 8.dp)
            .fillMaxWidth().height(12.dp).background(colors.chip, SmoothCornerShape.Capsule),
    ) {
        Box(Modifier.size(5.dp).background(colors.emphasis, CircleShape))
        repeat(2) { Box(Modifier.size(5.dp).background(colors.textSecondary, CircleShape)) }
    }
}

@Composable
private fun Bar(color: Color, width: Float, height: Dp) {
    Box(Modifier.fillMaxWidth(width).height(height).background(color, SmoothCornerShape.Capsule))
}

@Composable
private fun AccentGrid(appearance: Appearance, onChange: (Appearance) -> Unit) {
    val context = LocalContext.current
    val colors = LocalOolongColors.current
    val choices = buildList {
        addAll(listOf(
            Accent.Black to "墨黑", Accent.Blue to "海蓝", Accent.Pink to "樱粉",
            Accent.Red to "朱红", Accent.Green to "竹青", Accent.Purple to "堇紫",
        ))
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) add(Accent.System to "随壁纸")
    }
    Column(Modifier.selectableGroup().padding(horizontal = 8.dp, vertical = 8.dp)) {
        choices.chunked(4).forEach { row ->
            Row(Modifier.fillMaxWidth()) {
                row.forEach { (accent, name) ->
                    val sample = appearance.copy(accent = accent).colors(context, colors.dark)
                    AccentSwatch(name, appearance.accent == accent, sample) { onChange(appearance.copy(accent = accent)) }
                }
                repeat(4 - row.size) { Spacer(Modifier.weight(1f)) }
            }
        }
    }
}

@Composable
private fun RowScope.AccentSwatch(name: String, selected: Boolean, sample: OolongColors, onClick: () -> Unit) {
    val colors = LocalOolongColors.current
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = Modifier.weight(1f).selectable(
            selected = selected, interactionSource = null, indication = PressFeedback.overlay(Corners.md),
            role = Role.RadioButton, onClick = onClick,
        ).padding(vertical = 8.dp),
    ) {
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier.size(52.dp)
                .border(2.dp, if (selected) colors.emphasis else Color.Transparent, CircleShape)
                .padding(4.dp).background(Brush.radialGradient(listOf(sample.emphasis, sample.accent)), CircleShape)
                .border(1.dp, colors.divider, CircleShape),
        ) {
            if (selected) OolongSettingIcon(SettingIcon.Check, Modifier.size(20.dp), sample.onEmphasis)
        }
        Spacer(Modifier.height(6.dp))
        Text(
            name, maxLines = 1, fontSize = 12.sp, fontWeight = if (selected) FontWeight.Bold else FontWeight.Normal,
            color = if (selected) colors.text else colors.textSecondary,
        )
    }
}

@Composable
internal fun GroupHeader(title: String) {
    Text(
        title, modifier = Modifier.padding(start = 32.dp, end = 16.dp, top = 16.dp, bottom = 8.dp)
            .semantics { heading() },
        fontSize = 13.sp, lineHeight = 18.sp, fontWeight = FontWeight.SemiBold, color = LocalOolongColors.current.textSecondary,
    )
}

@Composable
internal fun <T> ChoiceRow(
    title: String,
    selected: T,
    choices: List<Pair<T, String>>,
    choiceColor: ((T) -> Color)? = null,
    onSelect: (T) -> Unit,
) {
    var expanded by remember { mutableStateOf(false) }
    val colors = LocalOolongColors.current
    val label = choices.first { it.first == selected }.second
    BoxWithConstraints {
        val trailingWidth = maxWidth * 0.48f
        PrefsRow(
            title,
            modifier = Modifier.clickable(
                interactionSource = null,
                indication = PressFeedback.overlay(Corners.md),
                role = Role.Button,
            ) { expanded = true },
        ) {
            // Oolong anchors the menu to the selected value and arrow at the end of the row.
            Box(Modifier.widthIn(max = trailingWidth)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    if (choiceColor != null) {
                        ChoiceSwatch(choiceColor(selected))
                        Spacer(Modifier.width(8.dp))
                    }
                    Text(label, Modifier.weight(1f, fill = false), fontSize = 14.sp, color = colors.textSecondary)
                    Spacer(Modifier.width(4.dp))
                    OolongSettingIcon(SettingIcon.Expand, Modifier.size(18.dp), colors.textSecondary)
                }
                if (expanded) {
                    SettingsMenu(onDismiss = { expanded = false }) {
                        choices.forEach { (value, choiceLabel) ->
                            Row(
                                modifier = Modifier.fillMaxWidth()
                                    .clickable { expanded = false; onSelect(value) }
                                    .heightIn(min = 48.dp).padding(horizontal = 16.dp, vertical = 10.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                if (choiceColor != null) {
                                    ChoiceSwatch(choiceColor(value))
                                    Spacer(Modifier.width(12.dp))
                                }
                                Text(
                                    choiceLabel,
                                    Modifier.weight(1f),
                                    color = if (value == selected) colors.emphasis else colors.text,
                                )
                                if (value == selected) {
                                    Spacer(Modifier.width(10.dp))
                                    OolongSettingIcon(SettingIcon.Check, Modifier.size(18.dp), colors.emphasis)
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun ChoiceSwatch(color: Color) {
    Box(Modifier.size(16.dp).background(color, CircleShape)
        .border(1.dp, LocalOolongColors.current.divider, CircleShape))
}

@Composable
private fun SettingsMenu(onDismiss: () -> Unit, content: @Composable () -> Unit) {
    val configuration = LocalConfiguration.current
    val insets = WindowInsets.safeDrawing
    val density = LocalDensity.current
    val margin = with(density) { 8.dp.roundToPx() }
    val topInset = insets.getTop(density)
    val bottomInset = insets.getBottom(density)
    val insetHeight = with(density) { (topInset + bottomInset).toDp() }
    val maxHeight = (configuration.screenHeightDp.dp - insetHeight - 16.dp).coerceAtLeast(48.dp)
    val menuWidth = (configuration.screenWidthDp.dp - 16.dp).coerceIn(48.dp, 240.dp)
    val position = remember(margin, topInset, bottomInset) {
        SettingMenuPosition(margin, topInset, bottomInset)
    }
    Popup(
        popupPositionProvider = position,
        onDismissRequest = onDismiss,
        properties = PopupProperties(focusable = true),
    ) {
        Surface(
            color = LocalOolongColors.current.card,
            elevation = 8.dp,
            shape = Corners.lg,
            modifier = Modifier.width(menuWidth).heightIn(max = maxHeight),
        ) {
            Column(Modifier.verticalScroll(rememberScrollState()).padding(vertical = 5.dp)) {
                content()
            }
        }
    }
}

private data class SettingMenuPosition(
    val margin: Int,
    val topInset: Int,
    val bottomInset: Int,
) : PopupPositionProvider {
    override fun calculatePosition(
        anchorBounds: IntRect,
        windowSize: IntSize,
        layoutDirection: LayoutDirection,
        popupContentSize: IntSize,
    ): IntOffset {
        val width = popupContentSize.width
        val height = popupContentSize.height
        val horizontal = if (layoutDirection == LayoutDirection.Ltr) anchorBounds.right - width else anchorBounds.left
        val top = topInset + margin
        val bottom = windowSize.height - bottomInset - margin
        val vertical = if (anchorBounds.top + height <= bottom) anchorBounds.top else anchorBounds.bottom - height
        return IntOffset(
            horizontal.coerceIn(margin, (windowSize.width - width - margin).coerceAtLeast(margin)),
            vertical.coerceIn(top, (bottom - height).coerceAtLeast(top)),
        )
    }
}

/** Settings row geometry from Oolong PrefsListItem. */
@Composable
fun PrefsRow(
    title: String,
    summary: String? = null,
    modifier: Modifier = Modifier,
    icon: SettingIcon? = null,
    trailing: @Composable RowScope.() -> Unit = {},
) {
    val colors = LocalOolongColors.current
    Row(
        modifier = modifier.fillMaxWidth().heightIn(min = 52.dp)
            .padding(horizontal = 16.dp, vertical = if (summary == null) 14.dp else 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (icon != null) {
            OolongSettingIcon(icon)
            Spacer(Modifier.width(16.dp))
        }
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(title, color = colors.text, fontSize = 16.sp, lineHeight = 22.sp, fontWeight = FontWeight.Medium)
            if (summary != null) Text(summary, color = colors.textSecondary, fontSize = 13.sp, lineHeight = 18.sp)
        }
        Spacer(Modifier.width(16.dp))
        trailing()
    }
}

/** The fixed-track form of Oolong's elastic switch, toggled through the row. */
@Composable
internal fun AppearanceSwitch(checked: Boolean) {
    val p by animateFloatAsState(
        if (checked) 1f else 0f,
        animationSpec = if (LocalReduceMotion.current) androidx.compose.animation.core.snap() else Motion.snap(),
        label = "appearance switch",
    )
    val colors = LocalOolongColors.current
    val fill = lerp(colors.text.copy(alpha = if (colors.dark) 0.22f else 0.12f), colors.emphasis, p)
    Box(Modifier.size(50.dp, 26.dp).background(fill, Corners.full), contentAlignment = Alignment.CenterStart) {
        Box(Modifier.offset(x = 3.dp + 22.dp * p).size(22.dp, 20.dp).shadow(2.dp, Corners.full).background(Color.White, Corners.full))
    }
}
