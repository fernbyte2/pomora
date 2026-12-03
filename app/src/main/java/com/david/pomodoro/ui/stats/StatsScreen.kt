package com.david.pomodoro.ui.stats

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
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
import com.david.pomodoro.ui.util.firstCard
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
 * 统计页。
 *
 * 结构照 Tomato（除主题配色）：上半是「今天」两张卡，下半是三张可点的区间卡
 * （近 7 天 / 近 30 天 / 近 1 年），每张卡自带迷你柱状图，点进去看详情。
 *
 * 阶段 13 相对上一版的改动：
 * - 删掉底部「累计」三卡与累计时长卡（用户要求，也是 Tomato 的做法 ——
 *   累计信息放进详情页，主页面只放「一眼能扫完」的东西）；
 * - 「近 7 天 / 近 30 天」的 TabRow 换成三张卡片并列，不需要先切档再看；
 * - 24 小时分布图从主页面移到详情页，主页面不再挤四段图表。
 */
@Composable
fun StatsScreen(
    isCurrent: () -> Boolean = { true },
    onOpenRange: (StatsRange) -> Unit = {},
    viewModel: StatsViewModel = viewModel()
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val current by rememberUpdatedState(isCurrent)

    // pager 让页面常驻，LaunchedEffect(Unit) 只会跑一次；
    // 改成「成为当前页」时刷新，滑回来才看得到最新数据。
    LaunchedEffect(Unit) {
        snapshotFlow { current() }.filter { it }.collect { viewModel.refresh() }
    }

    PageScaffold(title = "统计") {
        item(key = "today_title") { SectionTitle("今天") }
        item(key = "today") {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = 12.dp, end = 12.dp, bottom = 12.dp),
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                BigStatCard(
                    label = "专注",
                    value = formatMinutesText(state.todayFocusMinutes),
                    accent = true,
                    modifier = Modifier.weight(1f)
                )
                BigStatCard(
                    label = "休息",
                    value = formatMinutesText(state.todayBreakMinutes),
                    accent = false,
                    modifier = Modifier.weight(1f)
                )
            }
        }

        if (state.dailyGoalMinutes > 0) {
            item(key = "goal") {
                Card(modifier = Modifier.nextCard()) {
                    Column(modifier = Modifier.padding(20.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = "每日目标",
                                style = MiuixTheme.textStyles.main,
                                color = MiuixTheme.colorScheme.onSurfaceContainer
                            )
                            Spacer(modifier = Modifier.weight(1f))
                            Text(
                                text = "${(state.goalProgress * 100).roundToInt()}%",
                                style = MiuixTheme.textStyles.main,
                                color = MiuixTheme.colorScheme.primary
                            )
                        }
                        Spacer(modifier = Modifier.height(12.dp))
                        LinearProgressIndicator(
                            progress = state.goalProgress,
                            modifier = Modifier.fillMaxWidth()
                        )
                        Spacer(modifier = Modifier.height(8.dp))
                        Text(
                            text = "${formatMinutesText(state.todayFocusMinutes)} / " +
                                formatMinutesText(state.dailyGoalMinutes),
                            style = MiuixTheme.textStyles.footnote1,
                            color = MiuixTheme.colorScheme.onSurfaceContainerVariant
                        )
                    }
                }
            }
        }

        item(key = "ranges_title") { SectionTitle("趋势") }

        // 三张卡各自一个 item：只有这样才能让每张卡都有自己的 nextCard 间距，
        // 而不是挤在同一个 Column 里靠手写 Spacer 撑。
        StatsRange.entries.forEach { range ->
            item(key = "range_${range.name}") {
                val stats = state.statsOf(range)
                RangeCard(
                    stats = stats,
                    onClick = { onOpenRange(range) }
                )
            }
        }

        // 永久记录（Tomato 的 Lifetime）：不带任何时间范围的累计，
        // 放最后一张、不可点，只用来看「一共专注了多久、完成了多少个番茄」。
        item(key = "lifetime") {
            LifetimeCard(
                totalFocusMinutes = state.totalFocusMinutes,
                totalCount = state.totalCount
            )
        }
    }
}

/**
 * 永久记录卡：累计专注时长 + 累计番茄数。
 *
 * 数值全部来自 `getTotalFocusMinutes()` / `getTotalCount()`，
 * 不受三档区间影响 —— 这正是它和上面三张卡的区别，也是用户第 12 条要的东西。
 */
@Composable
private fun LifetimeCard(totalFocusMinutes: Int, totalCount: Int) {
    // 必须显式 fillMaxWidth：这张卡内部没有 fillMaxWidth 的子元素（不像区间卡有贴边的图表），
    // 不写的话 Card 会收缩到内容宽度，在屏幕左侧缩成一小块。
    Card(modifier = Modifier.nextCard().fillMaxWidth()) {
        Column(modifier = Modifier.padding(20.dp)) {
            Text(
                text = "永久记录",
                style = MiuixTheme.textStyles.main,
                color = MiuixTheme.colorScheme.onSurfaceContainer
            )
            Spacer(modifier = Modifier.height(10.dp))
            Row(verticalAlignment = Alignment.Bottom) {
                Text(
                    text = formatMinutesText(totalFocusMinutes),
                    style = MiuixTheme.textStyles.headline1,
                    color = MiuixTheme.colorScheme.primary
                )
                Spacer(modifier = Modifier.width(8.dp))
                Text(
                    text = "累计专注",
                    style = MiuixTheme.textStyles.footnote1,
                    color = MiuixTheme.colorScheme.onSurfaceContainerVariant,
                    modifier = Modifier.padding(bottom = 4.dp)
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
                color = MiuixTheme.colorScheme.onSurfaceContainerVariant
            )
        }
    }
}

/**
 * 一张区间卡：标题 + 「每日平均专注」大数字 + 迷你柱状图 + 两端刻度。
 *
 * `end = 0` 是故意不给右边距：图表要贴到卡片右边缘，
 * 否则在窄屏上柱状图的可画宽度会被两边内边距吃掉一截。
 *
 * 卡片本身不再整块可点：柱状图要接管点击（点柱子看分钟数），
 * 两者叠在一起会抢事件 —— 点柱子会跳详情页，气泡永远出不来。
 * 所以只有标题那一行可点，语义上也更清楚：「点标题看详情，点柱子看数字」。
 */
@Composable
private fun RangeCard(
    stats: RangeStats,
    onClick: () -> Unit
) {
    Card(modifier = Modifier.nextCard()) {
        Column(modifier = Modifier.padding(start = 20.dp, top = 20.dp, bottom = 16.dp)) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable(onClick = onClick)
                    .padding(end = 20.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = stats.range.cardTitle,
                    style = MiuixTheme.textStyles.main,
                    color = MiuixTheme.colorScheme.onSurfaceContainer
                )
                Spacer(modifier = Modifier.weight(1f))
                Text(
                    text = "共 ${formatMinutesText(stats.focusMinutes)}",
                    style = MiuixTheme.textStyles.footnote1,
                    color = MiuixTheme.colorScheme.onSurfaceContainerVariant
                )
                Icon(
                    imageVector = MiuixIcons.ChevronForward,
                    contentDescription = null,
                    tint = MiuixTheme.colorScheme.onSurfaceContainerVariant
                )
            }
            Spacer(modifier = Modifier.height(8.dp))
            Row(
                modifier = Modifier.fillMaxWidth().padding(end = 20.dp),
                verticalAlignment = Alignment.Bottom
            ) {
                Text(
                    text = formatMinutesText(stats.averageFocusMinutes),
                    style = MiuixTheme.textStyles.headline1,
                    color = MiuixTheme.colorScheme.onSurfaceContainer
                )
                Spacer(modifier = Modifier.width(8.dp))
                Text(
                    text = "每日平均专注",
                    style = MiuixTheme.textStyles.footnote1,
                    color = MiuixTheme.colorScheme.onSurfaceContainerVariant,
                    modifier = Modifier.padding(bottom = 4.dp)
                )
            }
            Spacer(modifier = Modifier.height(14.dp))
            BarChart(
                values = stats.focusBars,
                labels = stats.barLabels,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(end = 20.dp)
                    .height(96.dp)
            )
            Spacer(modifier = Modifier.height(8.dp))
            AxisLabels(
                labels = stats.barAxisLabels,
                modifier = Modifier.fillMaxWidth().padding(end = 20.dp)
            )
        }
    }
}

/**
 * 分节标题。
 *
 * 默认的 SmallTitle 纵向内边距只有 8dp，白色卡片上方只留 22px，
 * 看起来像标题贴在卡上 —— 这里把上下都撑开一点。
 */
@Composable
internal fun SectionTitle(text: String) {
    SmallTitle(
        text = text,
        insideMargin = PaddingValues(start = 28.dp, end = 28.dp, top = 20.dp, bottom = 10.dp)
    )
}

/** 「今天」那两张卡：标签小字 + 大数字，专注用主色强调。 */
@Composable
internal fun BigStatCard(
    label: String,
    value: String,
    accent: Boolean,
    modifier: Modifier = Modifier
) {
    Card(
        modifier = modifier,
        insideMargin = PaddingValues(horizontal = 16.dp, vertical = 18.dp)
    ) {
        Column {
            Text(
                text = label,
                style = MiuixTheme.textStyles.footnote1,
                color = MiuixTheme.colorScheme.onSurfaceContainerVariant
            )
            Spacer(modifier = Modifier.height(6.dp))
            Text(
                text = value,
                style = MiuixTheme.textStyles.title3,
                color = if (accent) MiuixTheme.colorScheme.primary else MiuixTheme.colorScheme.onSurfaceContainer
            )
        }
    }
}
