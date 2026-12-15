package io.github.fernbyte2.pomora.ui.stats

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import io.github.fernbyte2.pomora.R
import io.github.fernbyte2.pomora.ui.util.PageScaffold
import io.github.fernbyte2.pomora.ui.util.nextCard
import io.github.fernbyte2.pomora.util.StreakStats
import io.github.fernbyte2.pomora.util.formatMinutesText
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.filter
import top.yukonga.miuix.kmp.basic.Card
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.basic.LinearProgressIndicator
import top.yukonga.miuix.kmp.basic.SmallTitle
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.basic.TextButton
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.icon.extended.ChevronForward
import top.yukonga.miuix.kmp.theme.MiuixTheme
import kotlin.math.roundToInt

/**
 * 统计页：统一 `SmallTitle + Card(Modifier.nextCard().fillMaxWidth())` 间距与 Miuix 卡片容器，
 * 不改动任何统计查询与口径逻辑。
 */
@Composable
fun StatsScreen(
    isCurrent: () -> Boolean = { true },
    onOpenRange: (StatsRange) -> Unit = {},
    onOpenHistory: () -> Unit = {},
    viewModel: StatsViewModel = viewModel(),
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val current by rememberUpdatedState(isCurrent)

    LaunchedEffect(Unit) {
        combine(
            snapshotFlow { current() }.distinctUntilChanged(),
            viewModel.sessionsRevision,
        ) { settled, _ -> settled }
            .filter { it }
            .collect { viewModel.refreshIfNeeded() }
    }

    PageScaffold(
        title = stringResource(R.string.stats_title),
        actions = {
            TextButton(
                text = stringResource(R.string.stats_action_history),
                onClick = onOpenHistory,
            )
        },
    ) {
        item(key = "today") {
            SmallTitle(stringResource(R.string.stats_today))
            Row(
                modifier = Modifier
                    .nextCard()
                    .fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                BigStatCard(
                    label = stringResource(R.string.stats_focus),
                    value = formatMinutesText(state.todayFocusMinutes),
                    accent = true,
                    modifier = Modifier.weight(1f),
                )
                BigStatCard(
                    label = stringResource(R.string.stats_break),
                    value = formatMinutesText(state.todayBreakMinutes),
                    accent = false,
                    modifier = Modifier.weight(1f),
                )
            }
        }

        item(key = "streak") {
            StreakRow(streak = state.streak)
        }

        if (state.dailyGoalMinutes > 0) {
            item(key = "goal") {
                Card(modifier = Modifier.nextCard().fillMaxWidth()) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(20.dp),
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(
                                text = stringResource(R.string.stats_daily_goal),
                                style = MiuixTheme.textStyles.main,
                                color = MiuixTheme.colorScheme.onSurfaceContainer,
                            )
                            Spacer(modifier = Modifier.weight(1f))
                            Text(
                                text = "${(state.goalProgress * 100).roundToInt()}%",
                                style = MiuixTheme.textStyles.main,
                                color = MiuixTheme.colorScheme.primary,
                            )
                        }
                        Spacer(modifier = Modifier.height(12.dp))
                        LinearProgressIndicator(
                            progress = state.goalProgress,
                            modifier = Modifier.fillMaxWidth(),
                        )
                        Spacer(modifier = Modifier.height(8.dp))
                        Text(
                            text = "${formatMinutesText(state.todayFocusMinutes)} / " +
                                formatMinutesText(state.dailyGoalMinutes),
                            style = MiuixTheme.textStyles.footnote1,
                            color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                        )
                    }
                }
            }
        }

        item(key = "ranges_title") {
            SmallTitle(stringResource(R.string.stats_trends))
        }

        StatsRange.entries.forEach { range ->
            item(key = "range_${range.name}") {
                val stats = state.statsOf(range)
                RangeCard(
                    stats = stats,
                    onClick = { onOpenRange(range) },
                )
            }
        }

        item(key = "heatmap") {
            HeatmapCard(
                dailyMinutes = state.statsOf(StatsRange.Year).dailyMinutes,
                today = state.todayDate,
                dailyGoalMinutes = state.dailyGoalMinutes,
                weeks = 20,
            )
        }

        item(key = "lifetime") {
            LifetimeCard(
                totalFocusMinutes = state.totalFocusMinutes,
                totalCount = state.totalCount,
                onClick = onOpenHistory,
            )
        }

        if (state.allTimeTaskStats.isNotEmpty()) {
            item(key = "all_time_tasks") {
                TaskStatsCard(
                    items = state.allTimeTaskStats,
                    title = stringResource(R.string.stats_task_breakdown_all_time_title),
                )
            }
        }
    }
}

@Composable
private fun StreakRow(streak: StreakStats) {
    Row(
        modifier = Modifier
            .nextCard()
            .fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        StreakStatCard(
            label = stringResource(R.string.stats_streak_current),
            days = streak.currentStreak,
            subtitle = when {
                streak.todayReached -> stringResource(R.string.stats_streak_today_reached)
                streak.currentStreak > 0 -> stringResource(R.string.stats_streak_keep_today)
                else -> null
            },
            accent = streak.currentStreak > 0,
            modifier = Modifier.weight(1f),
        )
        StreakStatCard(
            label = stringResource(R.string.stats_streak_longest),
            days = streak.longestStreak,
            subtitle = null,
            accent = false,
            modifier = Modifier.weight(1f),
        )
    }
}

@Composable
private fun StreakStatCard(
    label: String,
    days: Int,
    subtitle: String?,
    accent: Boolean,
    modifier: Modifier = Modifier,
) {
    Card(
        modifier = modifier,
        insideMargin = PaddingValues(horizontal = 16.dp, vertical = 16.dp),
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            Text(
                text = label,
                style = MiuixTheme.textStyles.footnote1,
                color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
            )
            Spacer(modifier = Modifier.height(6.dp))
            Text(
                text = pluralStringResource(R.plurals.stats_streak_days, days, days),
                style = MiuixTheme.textStyles.title3,
                color = if (accent) {
                    MiuixTheme.colorScheme.primary
                } else {
                    MiuixTheme.colorScheme.onSurfaceContainer
                },
            )
            if (subtitle != null) {
                Spacer(modifier = Modifier.height(4.dp))
                Text(
                    text = subtitle,
                    style = MiuixTheme.textStyles.footnote2,
                    color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                )
            }
        }
    }
}

@Composable
private fun LifetimeCard(
    totalFocusMinutes: Int,
    totalCount: Int,
    onClick: () -> Unit,
) {
    Card(
        modifier = Modifier.nextCard().fillMaxWidth(),
        onClick = onClick,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(20.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = stringResource(R.string.stats_lifetime_title),
                    style = MiuixTheme.textStyles.main,
                    color = MiuixTheme.colorScheme.onSurfaceContainer,
                )
                Spacer(modifier = Modifier.weight(1f))
                Text(
                    text = stringResource(R.string.stats_action_history),
                    style = MiuixTheme.textStyles.footnote1,
                    color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                )
                Icon(
                    imageVector = MiuixIcons.ChevronForward,
                    contentDescription = null,
                    tint = MiuixTheme.colorScheme.onSurfaceVariantActions,
                )
            }
            Spacer(modifier = Modifier.height(10.dp))
            Row(verticalAlignment = Alignment.Bottom) {
                Text(
                    text = formatMinutesText(totalFocusMinutes),
                    style = MiuixTheme.textStyles.headline1,
                    color = MiuixTheme.colorScheme.primary,
                )
                Spacer(modifier = Modifier.width(8.dp))
                Text(
                    text = stringResource(R.string.stats_lifetime_total_focus),
                    style = MiuixTheme.textStyles.footnote1,
                    color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                    modifier = Modifier.padding(bottom = 4.dp),
                )
            }
            Spacer(modifier = Modifier.height(6.dp))
            Text(
                text = if (totalCount > 0) {
                    pluralStringResource(R.plurals.stats_lifetime_completed, totalCount, totalCount)
                } else {
                    stringResource(R.string.stats_lifetime_empty)
                },
                style = MiuixTheme.textStyles.footnote1,
                color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
            )
        }
    }
}

@Composable
private fun RangeCard(
    stats: RangeStats,
    onClick: () -> Unit,
) {
    Card(modifier = Modifier.nextCard().fillMaxWidth()) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 20.dp, top = 8.dp, bottom = 16.dp),
        ) {
            val rangeTitle = stringResource(stats.range.cardTitleRes)
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 48.dp)
                    .clickable(onClick = onClick)
                    .padding(end = 20.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = rangeTitle,
                    style = MiuixTheme.textStyles.main,
                    color = MiuixTheme.colorScheme.onSurfaceContainer,
                )
                Spacer(modifier = Modifier.weight(1f))
                Text(
                    text = stringResource(R.string.stats_range_total, formatMinutesText(stats.focusMinutes)),
                    style = MiuixTheme.textStyles.footnote1,
                    color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                )
                Icon(
                    imageVector = MiuixIcons.ChevronForward,
                    contentDescription = null,
                    tint = MiuixTheme.colorScheme.onSurfaceVariantActions,
                )
            }
            Spacer(modifier = Modifier.height(4.dp))
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(end = 20.dp),
                verticalAlignment = Alignment.Bottom,
            ) {
                Text(
                    text = formatMinutesText(stats.averageFocusMinutes),
                    style = MiuixTheme.textStyles.headline1,
                    color = MiuixTheme.colorScheme.onSurfaceContainer,
                )
                Spacer(modifier = Modifier.width(8.dp))
                Text(
                    text = stringResource(R.string.stats_daily_average_focus),
                    style = MiuixTheme.textStyles.footnote1,
                    color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                    modifier = Modifier.padding(bottom = 4.dp),
                )
            }
            Spacer(modifier = Modifier.height(14.dp))
            BarChart(
                values = stats.focusBars,
                labels = stats.localizedBarLabels(),
                contentDescription = stringResource(
                    R.string.stats_chart_bar_summary,
                    rangeTitle,
                    formatMinutesText(stats.focusMinutes),
                    formatMinutesText(stats.averageFocusMinutes),
                ),
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(end = 20.dp)
                    .height(96.dp),
            )
            Spacer(modifier = Modifier.height(8.dp))
            AxisLabels(
                labels = stats.range.localizedAxisLabels(),
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(end = 20.dp),
            )
        }
    }
}

@Composable
internal fun BigStatCard(
    label: String,
    value: String,
    accent: Boolean,
    modifier: Modifier = Modifier,
) {
    Card(
        modifier = modifier,
        insideMargin = PaddingValues(horizontal = 16.dp, vertical = 18.dp),
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            Text(
                text = label,
                style = MiuixTheme.textStyles.footnote1,
                color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
            )
            Spacer(modifier = Modifier.height(6.dp))
            Text(
                text = value,
                style = MiuixTheme.textStyles.title3,
                color = if (accent) {
                    MiuixTheme.colorScheme.primary
                } else {
                    MiuixTheme.colorScheme.onSurfaceContainer
                },
            )
        }
    }
}
