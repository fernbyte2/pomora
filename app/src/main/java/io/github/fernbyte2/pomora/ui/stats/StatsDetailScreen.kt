package io.github.fernbyte2.pomora.ui.stats

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.fernbyte2.pomora.R
import io.github.fernbyte2.pomora.data.db.TaskFocusAggregate
import io.github.fernbyte2.pomora.ui.util.PageScaffold
import io.github.fernbyte2.pomora.ui.util.firstCard
import io.github.fernbyte2.pomora.ui.util.nextCard
import io.github.fernbyte2.pomora.util.formatMinutesText
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import top.yukonga.miuix.kmp.basic.Card
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.theme.MiuixTheme
import java.time.LocalDate

/**
 * 区间详情页（二级）：统计 → 点某张区间卡进来。
 *
 * 照 Tomato 的详情页三段式，但只用本项目已有的自绘图表：
 * 1. 总时长 / 日均 / 完成的番茄数；
 * 2. 放大版的柱状图（近 1 年按周合并，否则 365 根柱子在手机上就是一片糊）；
 * 3. 时段分布 + 最专注时段，再下面是专注 / 休息比例。
 *
 * 阶段 17 起这是一个独立 Activity（`DetailActivity`），不再和主页共享 `StatsViewModel`
 * （跨 Activity 各自新建实例，作用域不重叠）。数据自己查一遍库：
 * 数量级很小（最多 365 天的逐日聚合），一次性读 [range] 的逐日与逐小时两路即可。
 */
@Composable
fun StatsDetailScreen(
    range: StatsRange,
    onBack: () -> Unit,
) {
    val context = LocalContext.current
    val app = context.applicationContext as io.github.fernbyte2.pomora.PomoraApplication
    val repository = app.sessionRepository
    val dailyGoalMinutes by app.dailyGoalMinutes.collectAsStateWithLifecycle()
    val today = remember(range) { LocalDate.now() }

    var stats by remember(range) { mutableStateOf<RangeStats?>(null) }
    var taskStats by remember(range) { mutableStateOf<List<TaskFocusAggregate>>(emptyList()) }
    LaunchedEffect(range) {
        val loaded = withContext(Dispatchers.IO) {
            val daily = repository.getDailyMinutes(days = range.days)
            val hourly = repository.getFocusMinutesByHour(days = range.days)
            val byTask = repository.getFocusByTaskInLastDays(days = range.days)
            RangeStats(range = range, dailyMinutes = daily, hourMinutes = hourly) to byTask
        }
        stats = loaded.first
        taskStats = loaded.second
    }
    val resolved = stats ?: RangeStats(range)

    PageScaffold(title = stringResource(range.cardTitleRes), onBack = onBack) {
        item(key = "summary") {
            Row(
                modifier = Modifier
                    .firstCard()
                    .fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                BigStatCard(
                    label = stringResource(R.string.stats_detail_focus_total),
                    value = formatMinutesText(resolved.focusMinutes),
                    accent = true,
                    modifier = Modifier.weight(1f)
                )
                BigStatCard(
                    label = stringResource(R.string.stats_detail_daily_avg),
                    value = formatMinutesText(resolved.averageFocusMinutes),
                    accent = false,
                    modifier = Modifier.weight(1f)
                )
            }
        }

        item(key = "chart") {
            Card(modifier = Modifier.nextCard().fillMaxWidth()) {
                Column(modifier = Modifier.padding(start = 20.dp, end = 20.dp, top = 20.dp, bottom = 16.dp)) {
                    Text(
                        text = if (range == StatsRange.Year) {
                            stringResource(R.string.stats_detail_weekly_focus)
                        } else {
                            stringResource(R.string.stats_detail_daily_focus)
                        },
                        style = MiuixTheme.textStyles.main,
                        color = MiuixTheme.colorScheme.onSurfaceContainer
                    )
                    Spacer(modifier = Modifier.height(14.dp))
                    BarChart(
                        values = resolved.focusBars,
                        labels = resolved.localizedBarLabels(),
                        contentDescription = stringResource(
                            R.string.stats_chart_bar_summary,
                            stringResource(range.cardTitleRes),
                            formatMinutesText(resolved.focusMinutes),
                            formatMinutesText(resolved.averageFocusMinutes),
                        ),
                        modifier = Modifier.fillMaxWidth().height(160.dp)
                    )
                    Spacer(modifier = Modifier.height(8.dp))
                    AxisLabels(labels = range.localizedAxisLabels())
                }
            }
        }

        item(key = "hourly") {
            Card(modifier = Modifier.nextCard().fillMaxWidth()) {
                Column(modifier = Modifier.padding(start = 20.dp, end = 20.dp, top = 20.dp, bottom = 16.dp)) {
                    Text(
                        text = stringResource(R.string.stats_detail_hourly_title),
                        style = MiuixTheme.textStyles.main,
                        color = MiuixTheme.colorScheme.onSurfaceContainer
                    )
                    Spacer(modifier = Modifier.height(6.dp))
                    Text(
                        text = resolved.peakHour?.let {
                            stringResource(R.string.stats_detail_peak_hour, hourLabel(it))
                        } ?: stringResource(R.string.stats_detail_not_enough_data),
                        style = MiuixTheme.textStyles.footnote1,
                        color = MiuixTheme.colorScheme.onSurfaceContainerVariant
                    )
                    Spacer(modifier = Modifier.height(14.dp))
                    HourChart(
                        values = resolved.hourMinutes,
                        contentDescription = resolved.peakHour?.let {
                            stringResource(R.string.stats_chart_hour_summary_peak, hourLabel(it))
                        } ?: stringResource(R.string.stats_chart_hour_summary_empty),
                        modifier = Modifier.fillMaxWidth().height(120.dp)
                    )
                    Spacer(modifier = Modifier.height(6.dp))
                    HourAxis()
                }
            }
        }

        item(key = "ratio") {
            Card(modifier = Modifier.nextCard().fillMaxWidth()) {
                Column(modifier = Modifier.padding(start = 20.dp, end = 20.dp, top = 20.dp, bottom = 20.dp)) {
                    Text(
                        text = stringResource(R.string.stats_detail_ratio_title),
                        style = MiuixTheme.textStyles.main,
                        color = MiuixTheme.colorScheme.onSurfaceContainer
                    )
                    Spacer(modifier = Modifier.height(14.dp))
                    FocusBreakRatio(
                        focusMinutes = resolved.focusMinutes,
                        breakMinutes = resolved.breakMinutes
                    )
                    Spacer(modifier = Modifier.height(10.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = stringResource(
                                R.string.stats_detail_focus_value,
                                formatMinutesText(resolved.focusMinutes),
                            ),
                            style = MiuixTheme.textStyles.footnote1,
                            color = MiuixTheme.colorScheme.onSurfaceContainerVariant
                        )
                        Spacer(modifier = Modifier.weight(1f))
                        Text(
                            text = stringResource(
                                R.string.stats_detail_break_value,
                                formatMinutesText(resolved.breakMinutes),
                            ),
                            style = MiuixTheme.textStyles.footnote1,
                            color = MiuixTheme.colorScheme.onSurfaceContainerVariant
                        )
                    }
                }
            }
        }

        if (range == StatsRange.Year) {
            item(key = "year_heatmap") {
                HeatmapCard(
                    dailyMinutes = resolved.dailyMinutes,
                    today = today,
                    dailyGoalMinutes = dailyGoalMinutes,
                    weeks = 53,
                    title = stringResource(R.string.stats_heatmap_year_title),
                )
            }
        }

        item(key = "tasks_breakdown") {
            TaskStatsCard(items = taskStats)
        }
    }
}
