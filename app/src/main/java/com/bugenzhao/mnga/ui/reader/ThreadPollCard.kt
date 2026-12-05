package com.bugenzhao.mnga.ui.reader

import androidx.compose.animation.core.Animatable
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material.AlertDialog
import androidx.compose.material.Button
import androidx.compose.material.Checkbox
import androidx.compose.material.LinearProgressIndicator
import androidx.compose.material.MaterialTheme
import androidx.compose.material.RadioButton
import androidx.compose.material.Text
import androidx.compose.material.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.layout.layout
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.bugenzhao.mnga.ThreadPoll
import com.bugenzhao.mnga.ThreadPollOption
import kotlinx.coroutines.delay
import oolong.core.designsystem.theme.LocalReduceMotion
import oolong.core.designsystem.theme.Motion
import oolong.core.designsystem.theme.TextStyles
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import kotlin.math.roundToInt

private const val InitialPollOptions = 8

@Composable
internal fun ThreadPollCard(
    poll: ThreadPoll,
    pending: Boolean,
    offline: Boolean,
    expanded: Boolean,
    onExpandedChange: (Boolean) -> Unit,
    captureCollapseScroll: () -> ((Int) -> Unit)?,
    onSubmit: (Set<Long>) -> Unit,
) {
    var closed by remember(poll.endsAt) { mutableStateOf(poll.closed) }
    LaunchedEffect(poll.endsAt) {
        if (poll.endsAt > 0 && !closed) {
            delay((poll.endsAt * 1_000 - System.currentTimeMillis()).coerceAtLeast(0))
            closed = true
        }
    }
    var selection by rememberSaveable(poll.encoded) { mutableStateOf(longArrayOf()) }
    val selected = remember(selection) { selection.toSet() }
    var extraHeight by remember { mutableIntStateOf(0) }
    var measuredActionHeight by remember { mutableIntStateOf(0) }
    val actionHeight = measuredActionHeight.takeIf { it > 0 } ?: with(LocalDensity.current) { 48.dp.roundToPx() }
    val reveal = remember { Animatable(if (expanded) 1f else 0f, Motion.ProgressThreshold) }
    var showingExtra by remember { mutableStateOf(expanded) }
    var collapseScroll by remember { mutableStateOf<((Int) -> Unit)?>(null) }
    val transitioning by remember(reveal) { derivedStateOf { reveal.value < 1f } }
    val reduceMotion = LocalReduceMotion.current
    LaunchedEffect(expanded, reduceMotion) {
        if (expanded) {
            showingExtra = true
            if (reduceMotion) reveal.snapTo(1f) else reveal.animateTo(1f, Motion.settle())
        } else {
            val height = (extraHeight - actionHeight).coerceAtLeast(0)
            val keepPosition = collapseScroll
            if (reduceMotion) {
                reveal.snapTo(0f)
                keepPosition?.invoke(height)
            } else {
                reveal.animateTo(0f, Motion.dismiss()) {
                    keepPosition?.invoke((height * (1f - value)).roundToInt())
                }
            }
            showingExtra = false
            collapseScroll = null
        }
    }
    var confirming by rememberSaveable { mutableStateOf(false) }
    val canVote = !closed && !poll.hasVoted && !offline
    val showResults = poll.resultsVisible(closed) && poll.options.any { !it.heading && it.votes != null }
    val groupTotals = remember(poll.options) {
        poll.options.filterNot { it.heading }.groupBy { it.group }
            .mapValues { (_, options) -> options.sumOf { it.votes ?: 0 } }
    }
    val endLabel = remember(poll.endsAt) {
        poll.endsAt.takeIf { it > 0 }?.let {
            DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm").withZone(ZoneId.of("Asia/Shanghai"))
                .format(Instant.ofEpochSecond(it))
        }
    }
    val optionContent: @Composable (ThreadPollOption) -> Unit = { option ->
        val checked = option.id in if (canVote) selected else poll.chosen
        if (option.heading) {
            Text(option.label, style = TextStyles.caption, fontWeight = FontWeight.SemiBold)
        } else if (canVote) {
            val single = poll.maxSelections == 1
            val inGroup = poll.options.filter { it.group == option.group && it.id in selected }
                .map { it.id }.toSet()
            val enabled = !pending && (single || checked || inGroup.size < poll.maxSelections)
            val choose = {
                selection = when {
                    single -> (selected - inGroup + option.id).toLongArray()
                    checked -> (selected - option.id).toLongArray()
                    else -> (selected + option.id).toLongArray()
                }
            }
            val modifier = if (single) {
                Modifier.selectable(checked, enabled, Role.RadioButton, onClick = choose)
            } else {
                Modifier.toggleable(checked, enabled, Role.Checkbox) { choose() }
            }
            Row(
                Modifier.fillMaxWidth().then(modifier).padding(vertical = 6.dp),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                if (single) RadioButton(checked, onClick = null, enabled = enabled)
                else Checkbox(checked, onCheckedChange = null, enabled = enabled)
                Text(option.label, Modifier.weight(1f), style = TextStyles.caption)
                if (showResults && option.votes != null) {
                    Text("${option.votes} 票", style = TextStyles.footnote)
                }
            }
        } else {
            val total = groupTotals[option.group] ?: 0
            val votes = option.votes
            val fraction = if (votes != null && total > 0) (votes.toDouble() / total).toFloat() else 0f
            Column(verticalArrangement = Arrangement.spacedBy(5.dp)) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        if (checked) "${option.label}（已选）" else option.label,
                        Modifier.weight(1f), style = TextStyles.caption,
                    )
                    if (showResults && votes != null) {
                        val percent = (fraction * 1000).toInt() / 10.0
                        Text("$votes 票 · $percent%", style = TextStyles.footnote)
                    }
                }
                if (showResults && votes != null) {
                    LinearProgressIndicator(progress = fraction, modifier = Modifier.fillMaxWidth())
                }
            }
        }
    }
    Column(
        Modifier.fillMaxWidth()
            .background(MaterialTheme.colors.primary.copy(alpha = 0.07f), MaterialTheme.shapes.medium)
            .padding(14.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Text("投票", style = TextStyles.body, fontWeight = FontWeight.Bold)
        val metadata = buildList {
            add(if (poll.maxSelections == 1) "单选" else "最多选 ${poll.maxSelections} 项")
            if (closed) add("已结束") else if (poll.hasVoted) add("已投票")
            if (endLabel != null) add("截止 $endLabel")
            if (showResults) {
                poll.voters?.let { add("${it} 人参与") }
                add("${poll.totalVotes} 票")
            }
        }
        Text(metadata.joinToString(" · "), style = TextStyles.footnote)
        if (!showResults) {
            val status = when {
                !closed && poll.afterClosing -> "结束后可查看结果"
                !closed && poll.afterVoting && !poll.hasVoted -> "投票后可查看结果"
                else -> "统计暂不可用"
            }
            Text(status, style = TextStyles.footnote)
        }

        poll.options.take(InitialPollOptions).forEach { optionContent(it) }

        if (expanded || showingExtra) {
            // The settled card stays unclipped so a long list's last row remains tappable.
            val clip = if (transitioning) Modifier.clipToBounds() else Modifier
            Box(
                Modifier.fillMaxWidth().then(clip).layout { measurable, constraints ->
                    val options = measurable.measure(constraints.copy(minHeight = 0))
                    val baseline = minOf(actionHeight, options.height)
                    val height = baseline + ((options.height - baseline) * reveal.value.coerceIn(0f, 1f)).roundToInt()
                    layout(options.width, height) { options.placeRelative(0, 0) }
                },
            ) {
                Column(
                    Modifier.onSizeChanged { extraHeight = it.height },
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    poll.options.drop(InitialPollOptions).forEach { optionContent(it) }
                    TextButton(
                        onClick = {
                            collapseScroll = captureCollapseScroll()
                            onExpandedChange(false)
                        },
                        enabled = expanded && !transitioning,
                    ) { Text("收起选项") }
                }
            }
        } else if (poll.options.size > InitialPollOptions) {
            TextButton(
                onClick = { onExpandedChange(true) },
                modifier = Modifier.onSizeChanged { measuredActionHeight = it.height },
            ) {
                val count = poll.options.count { !it.heading }
                Text("查看全部 $count 项")
            }
        }
        if (canVote) {
            Button(
                onClick = { confirming = true },
                enabled = !pending && poll.allowsSelection(selected),
            ) {
                Text(if (pending) "正在提交…" else if (selected.isEmpty()) "提交投票" else "提交投票（已选 ${selected.size} 项）")
            }
        } else if (offline && !closed && !poll.hasVoted) {
            Text("联网后可参与投票", style = TextStyles.footnote)
        }
    }
    if (confirming && canVote) {
        AlertDialog(
            onDismissRequest = { confirming = false },
            title = { Text("提交投票") },
            text = { Text("已选 ${selected.size} 项，提交后无法修改。") },
            confirmButton = {
                TextButton(onClick = {
                    confirming = false
                    onSubmit(selected)
                }) { Text("确认提交") }
            },
            dismissButton = { TextButton(onClick = { confirming = false }) { Text("取消") } },
        )
    }
}
