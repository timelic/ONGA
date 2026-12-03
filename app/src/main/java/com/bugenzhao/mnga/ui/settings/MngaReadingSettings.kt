package com.bugenzhao.mnga.ui.settings

import android.content.Context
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
    ) {
        item("reading") {
            GroupHeader("阅读")
            PreferenceGroup {
                ReadingToggle("显示帖子图片", "关闭后停止加载帖子正文中的图片", options.showImages) {
                    onChange(options.copy(showImages = it))
                }
                PreferenceDivider()
                ReadingToggle("显示列表图片预览", "显示列表自带的配图", options.previewImages) {
                    onChange(options.copy(previewImages = it))
                }
            }
        }
        item("interaction") {
            GroupHeader("发帖")
            PreferenceGroup {
                ReadingToggle("发送前确认", "提交回复前显示确认窗口", options.confirmReply) {
                    onChange(options.copy(confirmReply = it))
                }
            }
        }
        item("connection") {
            GroupHeader("连接")
            PreferenceGroup {
                ChoiceRow(
                    title = "帖子详情接口",
                    selected = options.preferWeb,
                    choices = listOf(false to "优先官方 App", true to "优先网页"),
                ) { onChange(options.copy(preferWeb = it)) }
            }
        }
        item("cache") {
            GroupHeader("缓存")
            PreferenceGroup {
                PrefsRow(
                    title = "清除本地缓存",
                    summary = "清理已加载的论坛数据，保留登录态",
                    modifier = preferenceAction(onClearCache),
                ) {
                    OolongSettingIcon(SettingIcon.Chevron, Modifier.size(20.dp), LocalOolongColors.current.textSecondary)
                }
            }
        }
        item("reading-bottom") { Spacer(Modifier.height(20.dp)) }
    }
}

@Composable
private fun ReadingToggle(title: String, summary: String, checked: Boolean, onChange: (Boolean) -> Unit) {
    PrefsRow(
        title,
        summary,
        modifier = Modifier.toggleable(value = checked, role = Role.Switch, onValueChange = onChange),
    ) { AppearanceSwitch(checked) }
}
