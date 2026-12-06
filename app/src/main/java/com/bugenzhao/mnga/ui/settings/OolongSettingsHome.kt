package com.bugenzhao.mnga.ui.settings

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material.Divider
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import com.bugenzhao.mnga.AccountAvatar
import com.bugenzhao.mnga.NgaProfile
import com.bugenzhao.mnga.ui.chrome.oolongPageScroll
import oolong.core.designsystem.theme.Corners
import oolong.core.designsystem.theme.PressFeedback

// Adapted from Oolong ui/settings/SettingsPage.kt and components/prefs/PrefsScreen.kt (GPL-3.0).
@Composable
internal fun OolongSettingsHome(
    signedIn: Boolean,
    profile: NgaProfile?,
    padding: PaddingValues,
    onAccount: () -> Unit,
    onAppearance: () -> Unit,
    onReading: () -> Unit,
    onSignOut: () -> Unit,
    onClearCache: () -> Unit,
    themeName: String,
) {
    val scroll = rememberLazyListState()
    val colors = LocalOolongColors.current
    LazyColumn(
        state = scroll,
        modifier = Modifier.fillMaxSize().oolongPageScroll(scroll),
        contentPadding = padding,
    ) {
        item("account") {
            Spacer(Modifier.height(8.dp))
            PreferenceGroup {
                PrefsRow(
                    title = if (signedIn) profile?.name.orEmpty().ifBlank { "NGA 账号" } else "登录 NGA",
                    summary = if (signedIn) listOfNotNull(profile?.id?.takeIf { it.isNotBlank() }?.let { "UID $it" }, profile?.group?.takeIf { it.isNotBlank() }).joinToString(" · ") else null,
                    modifier = preferenceAction(onAccount),
                ) {
                    AccountAvatar(profile, Modifier.size(34.dp))
                    OolongSettingIcon(SettingIcon.Chevron, Modifier.padding(start = 8.dp).size(20.dp), colors.textSecondary)
                }
            }
        }
        item("preferences") {
            Spacer(Modifier.height(8.dp))
            PreferenceGroup {
                PrefsRow("主题选择", summary = themeName, icon = SettingIcon.Appearance, modifier = preferenceAction(onAppearance)) {
                    OolongSettingIcon(SettingIcon.Chevron, Modifier.size(20.dp), colors.textSecondary)
                }
                PreferenceDivider()
                SettingsLink("阅读与数据", SettingIcon.Reading, onReading)
            }
        }
        item("data-account") {
            Spacer(Modifier.height(8.dp))
            PreferenceGroup {
                SettingsLink("清理阅读缓存", SettingIcon.Cache, onClearCache)
                if (signedIn) { PreferenceDivider(); SettingsLink("退出登录", SettingIcon.SignOut, onSignOut) }
            }
        }
        item("bottom-space") { Spacer(Modifier.height(20.dp)) }
    }
}

@Composable
private fun SettingsLink(title: String, icon: SettingIcon, open: () -> Unit) {
    PrefsRow(title, icon = icon, modifier = preferenceAction(open)) {
        OolongSettingIcon(SettingIcon.Chevron, Modifier.size(20.dp), LocalOolongColors.current.textSecondary)
    }
}

internal fun preferenceAction(open: () -> Unit): Modifier = Modifier.clickable(
    interactionSource = null,
    indication = PressFeedback.overlay(Corners.md),
    role = Role.Button,
    onClick = open,
)

@Composable
internal fun PreferenceGroup(content: @Composable ColumnScope.() -> Unit) {
    Column(
        Modifier.fillMaxWidth().padding(horizontal = 16.dp)
            .clip(Corners.md).background(LocalOolongColors.current.chip).padding(vertical = 4.dp),
        content = content,
    )
}

@Composable
internal fun PreferenceDivider() {
    Divider(color = LocalOolongColors.current.divider)
}
