package com.david.pomodoro.ui.stats

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.david.pomodoro.ui.util.PageScaffold
import com.david.pomodoro.ui.util.nextCard
import com.david.pomodoro.util.formatMinutesText
import kotlinx.coroutines.flow.filter
import top.yukonga.miuix.kmp.basic.Card
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.basic.LinearProgressIndicator
import top.yukonga.miuix.kmp.basic.SmallTitle
import top.yukonga.miuix.kmp.basic.Text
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
    viewModel: StatsViewModel = viewModel(),
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val current by rememberUpdatedState(isCurrent)

    LaunchedEffect(Unit) {
        snapshotFlow { current() }.filter { it }.collect { viewModel.refresh() }
    }

    PageScaffold(title = "统计") {
        item(key = "today") {
            SmallTitle("今天")
            Row(
                modifier = Modifier
                    .nextCard()
                    .fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                BigStatCard(
                    label = "专注",
                    value = formatMinutesText(state.todayFocusMinutes),
                    accent = true,
                    modifier = Modifier.weight(1f),
                )
                BigStatCard(
                    label = "休息",
                    value = formatMinutesText(state.todayBreakMinutes),
                    accent = false,
                    modifier = Modifier.weight(1f),
                )
            }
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
                                text = "每日目标",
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
            SmallTitle("趋势")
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

        item(key = "lifetime") {
            LifetimeCard(
                totalFocusMinutes = state.totalFocusMinutes,
                totalCount = state.totalCount,
            )
        }
    }
}

@Composable
private fun LifetimeCard(totalFocusMinutes: Int, totalCount: Int) {
    Card(modifier = Modifier.nextCard().fillMaxWidth()) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(20.dp),
        ) {
            Text(
                text = "永久记录",
                style = MiuixTheme.textStyles.main,
                color = MiuixTheme.colorScheme.onSurfaceContainer,
            )
            Spacer(modifier = Modifier.height(10.dp))
            Row(verticalAlignment = Alignment.Bottom) {
                Text(
                    text = formatMinutesText(totalFocusMinutes),
                    style = MiuixTheme.textStyles.headline1,
                    color = MiuixTheme.colorScheme.primary,
                )
                Spacer(modifier = Modifier.width(8.dp))
                Text(
                    text = "累计专注",
                    style = MiuixTheme.textStyles.footnote1,
                    color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                    modifier = Modifier.padding(bottom = 4.dp),
                )
            }
            Spacer(modifier = Modifier.height(6.dp))
            Text(
                text = if (totalCount > 0) {
                    "共完成 $totalCount 个番茄"
                } else {
                    "还没有完成的番茄"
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
                .padding(start = 20.dp, top = 20.dp, bottom = 16.dp),
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable(onClick = onClick)
                    .padding(end = 20.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = stats.range.cardTitle,
                    style = MiuixTheme.textStyles.main,
                    color = MiuixTheme.colorScheme.onSurfaceContainer,
                )
                Spacer(modifier = Modifier.weight(1f))
                Text(
                    text = "共 ${formatMinutesText(stats.focusMinutes)}",
                    style = MiuixTheme.textStyles.footnote1,
                    color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                )
                Icon(
                    imageVector = MiuixIcons.ChevronForward,
                    contentDescription = null,
                    tint = MiuixTheme.colorScheme.onSurfaceVariantActions,
                )
            }
            Spacer(modifier = Modifier.height(8.dp))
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
                    text = "每日平均专注",
                    style = MiuixTheme.textStyles.footnote1,
                    color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                    modifier = Modifier.padding(bottom = 4.dp),
                )
            }
            Spacer(modifier = Modifier.height(14.dp))
            BarChart(
                values = stats.focusBars,
                labels = stats.barLabels,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(end = 20.dp)
                    .height(96.dp),
            )
            Spacer(modifier = Modifier.height(8.dp))
            AxisLabels(
                labels = stats.barAxisLabels,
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
