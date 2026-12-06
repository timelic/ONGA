package com.bugenzhao.mnga.ui.settings

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.os.Build
import androidx.compose.animation.core.Animatable
import androidx.compose.foundation.Image
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material.MaterialTheme
import androidx.compose.material.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.graphics.drawable.toBitmap
import com.bugenzhao.mnga.ui.chrome.AppToast
import com.bugenzhao.mnga.ui.chrome.condense
import com.bugenzhao.mnga.ui.chrome.oolongPageScroll
import oolong.core.designsystem.theme.Corners
import oolong.core.designsystem.theme.Motion
import oolong.core.designsystem.theme.PressFeedback
import oolong.core.designsystem.theme.SmoothCornerShape

// Adapted from Oolong ui/settings/about/AboutPage.kt (GPL-3.0).
@Composable
internal fun OolongAboutPage(padding: PaddingValues) {
    val context = LocalContext.current
    val density = LocalDensity.current
    val info = remember(context) { context.packageManager.getPackageInfo(context.packageName, 0) }
    val code = if (Build.VERSION.SDK_INT >= 28) info.longVersionCode else @Suppress("DEPRECATION") info.versionCode.toLong()
    val version = "版本 ${info.versionName} ($code)"
    val appName = remember(context) { context.applicationInfo.loadLabel(context.packageManager).toString() }
    val iconPx = with(density) { 80.dp.roundToPx() }
    val appIcon = remember(context, iconPx) {
        context.packageManager.getApplicationIcon(context.packageName)
            .toBitmap(width = iconPx, height = iconPx)
            .asImageBitmap()
    }
    val shown = remember { Animatable(0f) }
    LaunchedEffect(Unit) { shown.animateTo(1f, Motion.settle()) }
    val scroll = rememberLazyListState()
    val colors = LocalOolongColors.current
    LazyColumn(state = scroll, contentPadding = padding, modifier = Modifier.fillMaxSize().oolongPageScroll(scroll)) {
        item("header") {
            Column(
                Modifier.fillMaxWidth().padding(top = 48.dp, bottom = 36.dp, start = 16.dp, end = 16.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Image(
                    bitmap = appIcon,
                    contentDescription = appName,
                    modifier = Modifier.size(80.dp).clip(SmoothCornerShape(20.dp)),
                )
                Text(
                    text = appName,
                    modifier = Modifier.padding(top = 20.dp).condense({ shown.value }, blur = 12.dp, rise = 6.dp, fadeFaster = 1.15f),
                    color = colors.text,
                    fontSize = 24.sp,
                    fontWeight = FontWeight.Bold,
                )
                Text(
                    text = "面向 NGA 社区的原生阅读客户端",
                    modifier = Modifier.padding(top = 6.dp).condense({ shown.value }, blur = 8.dp, rise = 4.dp),
                    color = colors.textSecondary,
                    style = MaterialTheme.typography.body2,
                )
                Text(
                    text = version,
                    modifier = Modifier
                        .padding(top = 8.dp)
                        .clip(Corners.full)
                        .clickable(interactionSource = null, indication = PressFeedback.overlay(Corners.full)) {
                            val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                            clipboard.setPrimaryClip(ClipData.newPlainText("版本号", version))
                            AppToast.post("已复制版本号")
                        }
                        .padding(horizontal = 12.dp, vertical = 6.dp),
                    color = colors.textSecondary,
                    style = MaterialTheme.typography.caption,
                )
            }
        }
        item("details") {
            PreferenceGroup {
                PrefsRow("开源协议", summary = "GNU General Public License v3.0")
                PreferenceDivider()
                PrefsRow("设计语言", summary = "参考 Oolong 设计系统与组件")
            }
            Spacer(Modifier.height(24.dp))
        }
    }
}
