package io.github.fernbyte2.pomora.ui.stats

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import io.github.fernbyte2.pomora.R
import io.github.fernbyte2.pomora.data.db.TaskFocusAggregate
import io.github.fernbyte2.pomora.ui.util.nextCard
import io.github.fernbyte2.pomora.util.formatMinutesText
import top.yukonga.miuix.kmp.basic.Card
import top.yukonga.miuix.kmp.basic.LinearProgressIndicator
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.basic.TextButton
import top.yukonga.miuix.kmp.theme.MiuixTheme
import kotlin.math.roundToInt

private const val DEFAULT_VISIBLE_TASK_COUNT = 5

/**
 * 按任务维度统计卡片（任务分布）。
 *
 * 按专注时长降序展示各任务的番茄数、专注总时长、占比与进度条；
 * `taskId == null` 的历史记录统一归入「未关联或已删除任务」，确保分项之和严格等于总专注时长。
 */
@Composable
internal fun TaskStatsCard(
    items: List<TaskFocusAggregate>,
    modifier: Modifier = Modifier,
    title: String = stringResource(R.string.stats_task_breakdown_title),
) {
    val colors = MiuixTheme.colorScheme
    val totalMinutes = items.sumOf { it.totalMinutes }.coerceAtLeast(0)
    var expanded by rememberSaveable(items.size) { mutableStateOf(false) }
    val visibleItems = if (expanded || items.size <= DEFAULT_VISIBLE_TASK_COUNT) {
        items
    } else {
        items.take(DEFAULT_VISIBLE_TASK_COUNT)
    }

    Card(modifier = modifier.nextCard().fillMaxWidth()) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(20.dp),
        ) {
            Text(
                text = title,
                style = MiuixTheme.textStyles.main,
                color = colors.onSurfaceContainer,
            )
            Spacer(modifier = Modifier.height(12.dp))

            if (items.isEmpty() || totalMinutes <= 0) {
                Text(
                    text = stringResource(R.string.stats_detail_not_enough_data),
                    style = MiuixTheme.textStyles.footnote1,
                    color = colors.onSurfaceVariantSummary,
                )
            } else {
                Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
                    visibleItems.forEach { item ->
                        val share = (item.totalMinutes.toFloat() / totalMinutes.toFloat())
                            .coerceIn(0f, 1f)
                        val percent = (share * 100f).roundToInt()
                        TaskStatsRow(
                            item = item,
                            share = share,
                            percent = percent,
                        )
                    }
                }

                if (items.size > DEFAULT_VISIBLE_TASK_COUNT) {
                    Spacer(modifier = Modifier.height(12.dp))
                    TextButton(
                        text = if (expanded) {
                            stringResource(R.string.stats_task_breakdown_collapse)
                        } else {
                            stringResource(R.string.stats_task_breakdown_expand_all, items.size)
                        },
                        onClick = { expanded = !expanded },
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 48.dp),
                    )
                }
            }
        }
    }
}

@Composable
private fun TaskStatsRow(
    item: TaskFocusAggregate,
    share: Float,
    percent: Int,
) {
    val colors = MiuixTheme.colorScheme
    val displayTitle = item.taskTitle
        ?.takeIf { it.isNotBlank() }
        ?: stringResource(R.string.stats_task_unlinked_or_deleted)

    Column(modifier = Modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Text(
                text = displayTitle,
                style = MiuixTheme.textStyles.body2,
                color = colors.onSurfaceContainer,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f, fill = false),
            )
            if (item.taskId != null && item.isArchived) {
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(50))
                        .background(colors.onSurfaceVariantSummary.copy(alpha = 0.12f))
                        .padding(horizontal = 6.dp, vertical = 2.dp),
                ) {
                    Text(
                        text = stringResource(R.string.tasks_archived_badge),
                        style = MiuixTheme.textStyles.footnote2,
                        color = colors.onSurfaceVariantSummary,
                        maxLines = 1,
                    )
                }
            }
            Spacer(modifier = Modifier.weight(1f))
            Text(
                text = "$percent%",
                style = MiuixTheme.textStyles.footnote1,
                color = colors.primary,
                maxLines = 1,
            )
        }
        Spacer(modifier = Modifier.height(4.dp))
        LinearProgressIndicator(
            progress = share,
            modifier = Modifier.fillMaxWidth(),
        )
        Spacer(modifier = Modifier.height(4.dp))
        Text(
            text = "${formatMinutesText(item.totalMinutes)} · " +
                pluralStringResource(
                    R.plurals.duration_pomodoros,
                    item.completedCount,
                    item.completedCount,
                ),
            style = MiuixTheme.textStyles.footnote2,
            color = colors.onSurfaceVariantSummary,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}
