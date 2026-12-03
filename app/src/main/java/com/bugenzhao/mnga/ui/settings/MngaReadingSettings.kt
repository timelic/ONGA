package com.bugenzhao.mnga.ui.settings

import android.content.Context
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import androidx.compose.foundation.layout.size
import com.bugenzhao.mnga.ui.chrome.oolongPageScroll
import oolong.core.designsystem.theme.Corners
import oolong.core.designsystem.theme.PressFeedback

@Immutable
data class ReadingOptions(
    val showImages: Boolean = true,
    val preferWeb: Boolean = false,
    val previewImages: Boolean = true,
    val confirmReply: Boolean = true,
)

class ReadingOptionsStore(context: Context) {
    private val preferences = context.applicationContext.getSharedPreferences("reading", Context.MODE_PRIVATE)
    var value by mutableStateOf(
        ReadingOptions(
            showImages = preferences.getBoolean("showImages", true),
            preferWeb = preferences.getBoolean("preferWeb", false),
            previewImages = preferences.getBoolean("previewImages", true),
            confirmReply = preferences.getBoolean("confirmReply", true),
        ),
    )
        private set

    fun save(value: ReadingOptions) {
        if (this.value == value) return
        this.value = value
        preferences.edit()
            .putBoolean("showImages", value.showImages)
            .putBoolean("preferWeb", value.preferWeb)
            .putBoolean("previewImages", value.previewImages)
            .putBoolean("confirmReply", value.confirmReply)
            .apply()
    }
}

// Reading and connection preferences follow MNGA PreferencesView; rows use the Oolong settings layout.
@Composable
fun MngaReadingSettings(
    options: ReadingOptions,
    onChange: (ReadingOptions) -> Unit,
    onClearCache: () -> Unit,
    padding: PaddingValues,
) {
    val scroll = rememberLazyListState()
    LazyColumn(
        state = scroll,
        modifier = Modifier.fillMaxSize().oolongPageScroll(scroll),
        contentPadding = padding,
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        item("reading") { GroupHeader("阅读") }
        item("images") {
            PrefsRow(
                title = "显示帖子图片",
                summary = "关闭后停止加载帖子正文中的图片",
                icon = SettingIcon.Image,
                modifier = Modifier.toggleable(
                    value = options.showImages,
                    role = Role.Switch,
                    onValueChange = { onChange(options.copy(showImages = it)) },
                ),
            ) { AppearanceSwitch(options.showImages) }
        }
        item("image-previews") {
            PrefsRow(
                title = "显示列表图片预览",
                summary = "在热帖和主题列表中加载缩略图",
                icon = SettingIcon.Image,
                modifier = Modifier.toggleable(
                    value = options.previewImages,
                    role = Role.Switch,
                    onValueChange = { onChange(options.copy(previewImages = it)) },
                ),
            ) { AppearanceSwitch(options.previewImages) }
        }
        item("interaction") { GroupHeader("发帖") }
        item("confirm-reply") {
            PrefsRow(
                title = "发送前确认",
                summary = "提交回复前显示确认窗口",
                icon = SettingIcon.Confirm,
                modifier = Modifier.toggleable(
                    value = options.confirmReply,
                    role = Role.Switch,
                    onValueChange = { onChange(options.copy(confirmReply = it)) },
                ),
            ) { AppearanceSwitch(options.confirmReply) }
        }
        item("connection") { GroupHeader("连接") }
        item("topic-details-api") {
            ChoiceRow(
                title = "帖子详情接口",
                selected = options.preferWeb,
                choices = listOf(false to "优先 XML", true to "优先网页"),
                icon = SettingIcon.Network,
            ) { onChange(options.copy(preferWeb = it)) }
        }
        item("cache") { GroupHeader("缓存") }
        item("clear-cache") {
            PrefsRow(
                title = "清除本地缓存",
                summary = "清理已加载的论坛数据，保留登录态",
                icon = SettingIcon.Cache,
                modifier = Modifier.clickable(
                    interactionSource = null,
                    indication = PressFeedback.overlay(Corners.md),
                    onClick = onClearCache,
                ),
            ) {
                OolongSettingIcon(SettingIcon.Chevron, Modifier.size(20.dp), LocalOolongColors.current.textSecondary)
            }
        }
        item("reading-bottom") { Spacer(Modifier.height(20.dp)) }
    }
}
