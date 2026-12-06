package com.bugenzhao.mnga.ui.settings

import androidx.annotation.DrawableRes
import androidx.compose.foundation.layout.size
import androidx.compose.material.Icon
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.dp
import com.bugenzhao.mnga.R

// Oolong caaa39ef, GPL-3.0. Uses the upstream Me-tab drawables and paths from Symbols.kt.
enum class SettingIcon(@get:DrawableRes val drawable: Int) {
    Appearance(R.drawable.oolong_setting_appearance),
    Reading(R.drawable.oolong_setting_reading),
    Bookmark(R.drawable.oolong_setting_bookmark),
    History(R.drawable.oolong_setting_history),
    Notifications(R.drawable.oolong_setting_notifications),
    Profile(R.drawable.oolong_setting_profile),
    Settings(R.drawable.oolong_setting_settings),
    SignOut(R.drawable.oolong_setting_signout),
    Image(R.drawable.oolong_setting_image),
    Network(R.drawable.oolong_setting_network),
    Cache(R.drawable.oolong_setting_cache),
    Motion(R.drawable.oolong_setting_motion),
    Text(R.drawable.oolong_setting_text),
    Glass(R.drawable.oolong_setting_glass),
    Dark(R.drawable.oolong_setting_dark),
    Confirm(R.drawable.oolong_setting_confirm),
    Chevron(R.drawable.oolong_setting_chevron),
    Expand(R.drawable.oolong_setting_expand),
    Check(R.drawable.oolong_setting_check),
    About(R.drawable.oolong_setting_about),
    Reply(R.drawable.oolong_setting_reply),
}

@Composable
fun OolongSettingIcon(icon: SettingIcon, modifier: Modifier = Modifier, tint: Color = LocalOolongColors.current.text) {
    Icon(
        painter = painterResource(icon.drawable),
        contentDescription = null,
        modifier = modifier.size(24.dp),
        tint = tint,
    )
}
