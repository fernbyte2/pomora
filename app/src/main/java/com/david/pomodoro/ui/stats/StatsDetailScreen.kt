package com.david.pomodoro.ui.stats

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
import androidx.compose.ui.unit.dp
import com.david.pomodoro.ui.util.PageScaffold
import com.david.pomodoro.ui.util.firstCard
import com.david.pomodoro.ui.util.nextCard
import com.david.pomodoro.util.formatMinutesText
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import top.yukonga.miuix.kmp.basic.Card
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.theme.MiuixTheme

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
    val app = context.applicationContext as com.david.pomodoro.PomodoroApplication
    val repository = app.sessionRepository

    var stats by remember(range) { mutableStateOf<RangeStats?>(null) }
    LaunchedEffect(range) {
        stats = withContext(Dispatchers.IO) {
            val daily = repository.getDailyMinutes(days = range.days)
            val hourly = repository.getFocusMinutesByHour(days = range.days)
            RangeStats(range = range, dailyMinutes = daily, hourMinutes = hourly)
        }
    }
    val resolved = stats ?: RangeStats(range)

    PageScaffold(title = range.cardTitle, onBack = onBack) {
        item(key = "summary") {
            Row(
                modifier = Modifier
                    .firstCard()
                    .fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                BigStatCard(
                    label = "专注总计",
                    value = formatMinutesText(resolved.focusMinutes),
                    accent = true,
                    modifier = Modifier.weight(1f)
                )
                BigStatCard(
                    label = "每日平均",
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
                        text = if (range == StatsRange.Year) "每周专注" else "每日专注",
                        style = MiuixTheme.textStyles.main,
                        color = MiuixTheme.colorScheme.onSurfaceContainer
                    )
                    Spacer(modifier = Modifier.height(14.dp))
                    BarChart(
                        values = resolved.focusBars,
                        labels = resolved.barLabels,
                        modifier = Modifier.fillMaxWidth().height(160.dp)
                    )
                    Spacer(modifier = Modifier.height(8.dp))
                    AxisLabels(labels = resolved.barAxisLabels)
                }
            }
        }

        item(key = "hourly") {
            Card(modifier = Modifier.nextCard().fillMaxWidth()) {
                Column(modifier = Modifier.padding(start = 20.dp, end = 20.dp, top = 20.dp, bottom = 16.dp)) {
                    Text(
                        text = "时段分布",
                        style = MiuixTheme.textStyles.main,
                        color = MiuixTheme.colorScheme.onSurfaceContainer
                    )
                    Spacer(modifier = Modifier.height(6.dp))
                    Text(
                        text = resolved.peakHour?.let { "最专注的时段：${hourLabel(it)}" } ?: "还没有足够的数据",
                        style = MiuixTheme.textStyles.footnote1,
                        color = MiuixTheme.colorScheme.onSurfaceContainerVariant
                    )
                    Spacer(modifier = Modifier.height(14.dp))
                    HourChart(
                        values = resolved.hourMinutes,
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
                        text = "专注 / 休息比例",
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
                            text = "专注 ${formatMinutesText(resolved.focusMinutes)}",
                            style = MiuixTheme.textStyles.footnote1,
                            color = MiuixTheme.colorScheme.onSurfaceContainerVariant
                        )
                        Spacer(modifier = Modifier.weight(1f))
                        Text(
                            text = "休息 ${formatMinutesText(resolved.breakMinutes)}",
                            style = MiuixTheme.textStyles.footnote1,
                            color = MiuixTheme.colorScheme.onSurfaceContainerVariant
                        )
                    }
                }
            }
        }
    }
}
