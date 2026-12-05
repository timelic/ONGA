package com.bugenzhao.mnga.ui.chrome

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material.Icon
import androidx.compose.material.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.painter.Painter
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import com.bugenzhao.mnga.ui.settings.LocalOolongColors
import dev.chrisbanes.haze.hazeSource
import dev.chrisbanes.haze.rememberHazeState
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.getAndUpdate
import kotlinx.coroutines.withTimeoutOrNull
import oolong.core.designsystem.theme.Motion
import oolong.core.designsystem.theme.Radius
import oolong.core.designsystem.theme.SmoothCornerShape
import oolong.core.designsystem.theme.Spacing
import oolong.core.designsystem.theme.TextStyles


/**
 * The app's short messages, such as "saved" or a failure, shown as one [GlassToast] over every
 * page rather than as the system's toast, which looks and moves like no part of the app.
 */
object AppToast {
    private class Message(val text: String, val action: String? = null, val answer: CompletableDeferred<Boolean>? = null)

    /**
     * The message to show. A new one replaces the one showing rather than waiting behind it: a
     * message waiting its turn would by then be about something already over, as when a switch is
     * flipped twice in a row.
     */
    private val latest = MutableStateFlow<Message?>(null)

    private fun replaceWith(message: Message) {
        // One replaced before its button was taken counts as not taken
        latest.getAndUpdate { message }?.answer?.complete(false)
    }

    /** How many screens can show a message now; none while the app is in the background. */
    private var hosts by mutableIntStateOf(0)

    /**
     * Shows [text] over the app if it is in front, in place of any message showing now, and
     * returns whether it will; if not, the caller shows it some other way.
     */
    fun post(text: String): Boolean {
        if (hosts == 0) return false
        replaceWith(Message(text))
        return true
    }

    /**
     * Shows [text] with an [action] button for a while, and returns whether the button was
     * tapped; false at once when the app is not in front.
     */
    suspend fun ask(text: String, action: String): Boolean {
        if (hosts == 0) return false
        val answer = CompletableDeferred<Boolean>()
        replaceWith(Message(text, action, answer))
        return answer.await()
    }

    @Composable
    internal fun Host(content: @Composable () -> Unit) {
        val lifecycle = LocalLifecycleOwner.current.lifecycle
        DisposableEffect(lifecycle) {
            var counted = false
            val observer = LifecycleEventObserver { _, _ ->
                val started = lifecycle.currentState.isAtLeast(Lifecycle.State.STARTED)
                if (started != counted) {
                    hosts += if (started) 1 else -1
                    counted = started
                }
            }
            lifecycle.addObserver(observer)
            onDispose {
                lifecycle.removeObserver(observer)
                if (counted) hosts -= 1
            }
        }
        val floors = remember { ToastFloors() }
        // The whole app is what the message's glass shows through
        val glass = rememberHazeState()
        val source = remember(glass) { GlassSource(glass, AppToastKey) }
        var shown by remember { mutableStateOf(Message("")) }
        var visible by remember { mutableStateOf(false) }
        // Only a screen in front takes messages, so one under another screen doesn't show them unseen
        LaunchedEffect(lifecycle) {
            lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) {
                // A new message cuts the wait of the one showing short and refocuses in its place
                latest.collectLatest { message ->
                    if (message == null) return@collectLatest
                    shown = message
                    visible = true
                    try {
                        // Waits its time, or until it is tapped away or its button taken
                        withTimeoutOrNull(shownMillis(message)) { snapshotFlow { visible }.first { !it } }
                    } finally {
                        // Replaced, it stays up for the next; done with, it goes
                        if (latest.compareAndSet(message, null)) visible = false
                        message.answer?.complete(false)
                    }
                }
            }
        }
        Box(modifier = Modifier.fillMaxSize()) {
            Box(modifier = Modifier.fillMaxSize().hazeSource(glass, key = AppToastKey)) {
                CompositionLocalProvider(LocalToastFloors provides floors, content = content)
            }
            val floor = with(LocalDensity.current) { floors.highest.toDp() }
            CompositionLocalProvider(LocalGlassSource provides source) {
                GlassToast(
                    visible = visible,
                    text = shown.text,
                    action = shown.action,
                    onAction = {
                        shown.answer?.complete(true)
                        visible = false
                    },
                    onClick = { visible = false },
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .padding(bottom = floor + FloorGap),
                )
            }
        }
    }

    /** Long enough to read: two seconds, a little more for a long message, and more to take its button. */
    private fun shownMillis(message: Message): Long =
        (if (message.action != null) 4000L else 2000L) + (message.text.length - 15).coerceAtLeast(0) * 40L

    private val FloorGap = 12.dp
}

private object AppToastKey

/**
 * Where messages stand: over the highest bottom chrome a page on screen has, in pixels from the
 * window's bottom, as each [GlassScaffold] reports its own.
 */
internal class ToastFloors {
    private val floors = mutableStateMapOf<Any, Int>()

    val highest: Int get() = floors.values.maxOrNull() ?: 0

    fun report(owner: Any, floor: Int) {
        if (floors[owner] != floor) floors[owner] = floor
    }

    fun remove(owner: Any) {
        floors.remove(owner)
    }
}

internal val LocalToastFloors = staticCompositionLocalOf<ToastFloors?> { null }

/**
 * A toast (design-system.md §9.3): a glass capsule of [text] and, when given, an [action] button, with an
 * [icon] before the text when given. With a [detail], a line or two saying more under the text,
 * it is a rounded card instead. While [visible] it condenses where it stands, from blurred and
 * small, and when not it comes apart there again (§7.2), so it never crosses the bar it stands
 * over. Tapping it anywhere else runs [onClick], when given. The caller keeps [text] while it leaves.
 */
@Composable
fun GlassToast(
    visible: Boolean,
    text: String,
    action: String?,
    onAction: () -> Unit,
    modifier: Modifier = Modifier,
    onClick: (() -> Unit)? = null,
    icon: Painter? = null,
    detail: String? = null,
) {
    val progress = remember { Animatable(0f) }
    LaunchedEffect(visible) {
        progress.animateTo(
            targetValue = if (visible) 1f else 0f,
            animationSpec = if (visible) Motion.morph(Motion.ProgressThreshold) else Motion.dismiss(Motion.ProgressThreshold),
        )
    }
    // Read through a derived state, so the toast isn't composed again on every frame it moves
    val gone by remember { derivedStateOf { progress.value == 0f } }
    if (!visible && gone) return
    val colors = LocalOolongColors.current
    val interactionSource = remember { MutableInteractionSource() }
    // Leaving, it keeps what it said, rather than taking up the next message on its way out;
    // showing, a detail coming or going opens or closes in place
    var shownText by remember { mutableStateOf(text) }
    var shownDetail by remember { mutableStateOf(detail) }
    if (visible) {
        shownText = text
        shownDetail = detail
    }
    val detailed = shownDetail != null
    val shape = if (detailed) DetailedToastShape else ToastShape
    val inset by animateDpAsState(if (detailed) Spacing.sm else 0.dp, Motion.settle(), label = "toastInset")
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = modifier
            .condense({ progress.value }, blur = ToastBlur, rise = ToastRise, scale = ToastScale, fadeFaster = 3f)
            .padding(horizontal = Spacing.md)
            .widthIn(max = 480.dp)
            .heightIn(min = 48.dp)
            .floatingGlass(shape, touchLight = if (onClick != null) interactionSource else null)
            .then(if (onClick != null) Modifier.clickable(interactionSource, indication = null, onClick = onClick) else Modifier)
            .padding(start = if (icon != null) Spacing.md else Spacing.lg, end = Spacing.xxs)
            .padding(vertical = inset),
    ) {
        if (icon != null) {
            Icon(painter = icon, contentDescription = null, tint = colors.text, modifier = Modifier.size(24.dp))
            Spacer(modifier = Modifier.width(Spacing.sm))
        }
        Column(modifier = Modifier.weight(1f, fill = false)) {
            // A new message in a toast still showing refocuses in place
            Refocus(targetState = shownText) {
                Text(
                    text = it,
                    style = TextStyles.label,
                    fontWeight = if (detailed) FontWeight.Bold else null,
                    color = colors.text,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            Reveal(shownDetail) { detail ->
                Text(
                    text = detail,
                    style = TextStyles.caption,
                    color = colors.textSecondary,
                    maxLines = 3,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.padding(top = 2.dp),
                )
            }
        }
        // Clear of the text, and tinted as it is coloured: a grey ground under accent text read as
        // two controls in one
        if (action != null) {
            Spacer(modifier = Modifier.width(Spacing.md))
            androidx.compose.material.Button(onClick = onAction, shape = SmoothCornerShape.Capsule, colors = androidx.compose.material.ButtonDefaults.buttonColors(backgroundColor = colors.accent.copy(alpha = 0.1f), contentColor = colors.accent), elevation = null) {
                Text(text = action, style = TextStyles.label)
            }
        } else {
            // A message alone sits evenly in its capsule
            Spacer(modifier = Modifier.width(Spacing.lg - Spacing.xxs))
        }
    }
}

private val ToastShape = SmoothCornerShape.Capsule

/** With a detail the toast is a few lines tall: rounded as the menus are, rather than a capsule. */
private val DetailedToastShape = SmoothCornerShape(Radius.lg)
private val ToastBlur = 8.dp
private val ToastRise = 12.dp
private const val ToastScale = 0.9f