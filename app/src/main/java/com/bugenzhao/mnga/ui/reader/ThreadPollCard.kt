package com.bugenzhao.mnga.ui.reader

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material.AlertDialog
import androidx.compose.material.Button
import androidx.compose.material.Checkbox
import androidx.compose.material.LinearProgressIndicator
import androidx.compose.material.MaterialTheme
import androidx.compose.material.RadioButton
import androidx.compose.material.Surface
import androidx.compose.material.Text
import androidx.compose.material.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import com.bugenzhao.mnga.ThreadPoll
import com.bugenzhao.mnga.ThreadPollOption
import kotlinx.coroutines.delay
import oolong.core.designsystem.theme.TextStyles
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter

private const val InitialPollOptions = 8

@Composable
internal fun ThreadPollCard(
    poll: ThreadPoll,
    pending: Boolean,
    offline: Boolean,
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
    var expanded by rememberSaveable { mutableStateOf(false) }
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
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = MaterialTheme.shapes.medium,
        color = MaterialTheme.colors.primary.copy(alpha = 0.07f),
    ) {
        Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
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

            if (poll.options.size > InitialPollOptions) {
                TextButton(onClick = { expanded = true }) {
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
    }
    if (expanded) {
        Dialog(onDismissRequest = { expanded = false }) {
            Surface(shape = MaterialTheme.shapes.medium) {
                val maxHeight = LocalConfiguration.current.screenHeightDp.dp * 0.8f
                Column(Modifier.fillMaxWidth().heightIn(max = maxHeight).padding(14.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text("投票选项", Modifier.weight(1f), style = TextStyles.body, fontWeight = FontWeight.Bold)
                        TextButton(onClick = { expanded = false }) { Text("收起选项") }
                    }
                    LazyColumn(
                        Modifier.weight(1f, fill = false),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        items(poll.options, key = { it.id }) { optionContent(it) }
                    }
                }
            }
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
