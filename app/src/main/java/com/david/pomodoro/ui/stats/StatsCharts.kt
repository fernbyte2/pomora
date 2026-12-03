package com.david.pomodoro.ui.stats

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import com.david.pomodoro.util.formatMinutesText
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.theme.MiuixTheme
import kotlin.math.roundToInt

/**
 * 统计页的四个自绘图表与配套的刻度/文案。
 *
 * 全部用 Canvas 手画而不是引第三方图表库：需求只有柱状图和折线，
 * 自绘能保证和 miuix 的主题色、圆角、间距完全一致，也不必为图表加一个依赖。
 *
 * 阶段 14 起柱子可点：点一根柱子，柱顶浮出「哪天 · 多少分钟」的小气泡，再点一次收起。
 * Tomato 用 Vico 的 `ShowOnPressMarkerController`（按下显示、抬手立刻消失），
 * 抬手就没根本来不及看，这里改成点击后保持显示，直到点别的柱子或再点一次同一根。
 */

/**
 * 竖向柱状图。
 *
 * [values] 按时间从旧到新排，最后一根是今天，用主色强调；
 * 其余用低透明度，一眼能分出「哪根是今天」。
 * 0 值的日子画一小段底座，否则横轴会出现看不出是「没数据」还是「图断了」的空格。
 *
 * [labels] 与 [values] 一一对应，是点击气泡第一行的名字（日期或周次）；
 * 缺省时气泡只显示分钟数。
 */
@Composable
internal fun BarChart(
    values: List<Int>,
    modifier: Modifier = Modifier,
    barColor: Color = MiuixTheme.colorScheme.primary,
    emptyColor: Color = MiuixTheme.colorScheme.primary.copy(alpha = 0.15f),
    labels: List<String> = emptyList()
) {
    if (values.isEmpty()) return
    val barCount = values.size
    val density = LocalDensity.current
    // 柱子在 30 根以上就细到快连成一片了，间距必须跟着收窄，否则柱子会缩成线。
    val gap = if (barCount > 14) 3.dp else 8.dp
    val gapPx = with(density) { gap.toPx() }
    var selected by remember(values) { mutableStateOf<Int?>(null) }
    var chartWidth by remember { mutableIntStateOf(0) }

    val barWidth = if (chartWidth <= 0) {
        0f
    } else {
        ((chartWidth - gapPx * (barCount - 1)) / barCount).coerceAtLeast(2f)
    }
    val step = barWidth + gapPx

    Box(
        modifier = modifier.onSizeChanged { chartWidth = it.width }
    ) {
        Canvas(
            modifier = Modifier
                .matchParentSize()
                .pointerInput(values, step) {
                    if (step <= 0f) return@pointerInput
                    detectTapGestures { offset ->
                        val index = (offset.x / step).toInt().coerceIn(0, barCount - 1)
                        selected = if (selected == index) null else index
                    }
                }
        ) {
            val maxValue = values.maxOrNull()?.coerceAtLeast(1) ?: 1
            val radius = CornerRadius(barWidth / 2f, barWidth / 2f)
            values.forEachIndexed { index, value ->
                val left = index * step
                val isLast = index == barCount - 1
                val height = if (value <= 0) {
                    3.dp.toPx()
                } else {
                    // 留 4dp 顶部余量，满值时柱子不会顶到边框。
                    ((size.height - 4.dp.toPx()) * value / maxValue)
                        .coerceAtLeast(4.dp.toPx())
                }
                val color = when {
                    value <= 0 -> emptyColor
                    isLast -> barColor
                    else -> barColor.copy(alpha = 0.55f)
                }
                drawRoundRect(
                    color = color,
                    topLeft = Offset(left, size.height - height),
                    size = Size(barWidth, height),
                    cornerRadius = radius
                )
            }
        }

        BarTooltip(
            selected = selected,
            values = values,
            labels = labels,
            chartWidth = chartWidth,
            barWidth = barWidth,
            step = step
        )
    }
}

/**
 * 24 小时分布柱状图。
 *
 * 每根柱的槽位固定为 `宽度 / 24`，柱本身只占槽位的 70%，
 * 这样即使某个整点没有数据，横轴也不会错位。
 */
@Composable
internal fun HourChart(
    values: List<Int>,
    modifier: Modifier = Modifier,
    barColor: Color = MiuixTheme.colorScheme.primary
) {
    if (values.size != 24) return
    // MiuixTheme.colorScheme 是 @Composable 读的，不能进 Canvas 的 DrawScope，
    // 所以空柱的底色先在这里取好。
    val emptyColor = barColor.copy(alpha = 0.12f)
    var selected by remember(values) { mutableStateOf<Int?>(null) }
    var chartWidth by remember { mutableIntStateOf(0) }

    val slot = if (chartWidth <= 0) 0f else chartWidth / values.size.toFloat()
    val innerWidth = slot * 0.7f

    Box(
        modifier = modifier.onSizeChanged { chartWidth = it.width }
    ) {
        Canvas(
            modifier = Modifier
                .matchParentSize()
                .pointerInput(values, slot) {
                    if (slot <= 0f) return@pointerInput
                    detectTapGestures { offset ->
                        val index = (offset.x / slot).toInt().coerceIn(0, values.lastIndex)
                        selected = if (selected == index) null else index
                    }
                }
        ) {
            val maxValue = values.maxOrNull()?.coerceAtLeast(1) ?: 1
            val radius = CornerRadius(innerWidth / 2f, innerWidth / 2f)
            values.forEachIndexed { hour, value ->
                val height = if (value <= 0) {
                    2.dp.toPx()
                } else {
                    ((size.height - 2.dp.toPx()) * value / maxValue)
                        .coerceAtLeast(3.dp.toPx())
                }
                val color = if (value <= 0) {
                    emptyColor
                } else {
                    barColor.copy(alpha = if (value == maxValue) 1f else 0.55f)
                }
                drawRoundRect(
                    color = color,
                    topLeft = Offset(
                        hour * slot + (slot - innerWidth) / 2f,
                        size.height - height
                    ),
                    size = Size(innerWidth, height),
                    cornerRadius = radius
                )
            }
        }

        BarTooltip(
            selected = selected,
            values = values,
            labels = values.indices.map { hourLabel(it) },
            chartWidth = chartWidth,
            barWidth = innerWidth,
            step = slot
        )
    }
}

/**
 * 点击后浮在柱顶的小气泡：上一行是日期/时段，下一行是分钟数。
 *
 * 宽度要自己量：第一帧按 0 宽摆，量到实际宽度后靠 `offset` 重摆一次。
 * 一帧的错位肉眼看不出来，但比「气泡固定居中」或「贴边被裁掉」好得多。
 */
@Composable
private fun BarTooltip(
    selected: Int?,
    values: List<Int>,
    labels: List<String>,
    chartWidth: Int,
    barWidth: Float,
    step: Float
) {
    if (selected == null || selected !in values.indices) return
    if (chartWidth <= 0 || step <= 0f) return
    var tipWidth by remember { mutableIntStateOf(0) }
    val colors = MiuixTheme.colorScheme
    val barCenter = selected * step + barWidth / 2f
    val maxX = (chartWidth - tipWidth).coerceAtLeast(0).toFloat()
    val x = (barCenter - tipWidth / 2f).coerceIn(0f, maxX)

    Box(
        modifier = Modifier
            .offset { IntOffset(x.roundToInt(), 0) }
            .onSizeChanged { tipWidth = it.width }
            .background(colors.surfaceContainerHighest, RoundedCornerShape(8.dp))
            .padding(horizontal = 8.dp, vertical = 4.dp)
    ) {
        Column {
            labels.getOrNull(selected)?.let { title ->
                Text(
                    text = title,
                    style = MiuixTheme.textStyles.footnote2,
                    color = colors.onSurfaceVariantSummary
                )
            }
            Text(
                text = formatMinutesText(values[selected]),
                style = MiuixTheme.textStyles.footnote1,
                color = colors.primary
            )
        }
    }
}

/** 柱状图下方的刻度行：只标 [labels] 给定的几个点，等距铺开。 */
@Composable
internal fun AxisLabels(labels: List<String>, modifier: Modifier = Modifier) {
    if (labels.isEmpty()) return
    Row(
        modifier = modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        labels.forEach { label ->
            Text(
                text = label,
                style = MiuixTheme.textStyles.footnote2,
                color = MiuixTheme.colorScheme.onBackgroundVariant
            )
        }
    }
}

/** 24 小时横轴：只标 0 / 6 / 12 / 18 / 24 五个点。 */
@Composable
internal fun HourAxis(modifier: Modifier = Modifier) {
    Row(
        modifier = modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        listOf("0", "6", "12", "18", "24").forEach { label ->
            Text(
                text = label,
                style = MiuixTheme.textStyles.footnote2,
                color = MiuixTheme.colorScheme.onBackgroundVariant
            )
        }
    }
}

/**
 * 把 0..23 的整点说成「上午 10 点」这种口语表达。
 *
 * 只显示 12 小时制的数字，前面按时间段加前缀：
 * 「凌晨 2 点」「上午 10 点」「中午 12 点」「下午 3 点」「晚上 8 点」。
 */
internal fun hourLabel(hour: Int): String {
    val period = when (hour) {
        in 0..5 -> "凌晨"
        in 6..11 -> "上午"
        12 -> "中午"
        in 13..17 -> "下午"
        else -> "晚上"
    }
    val display = when {
        hour == 0 -> 12
        hour < 12 -> hour
        hour == 12 -> 12
        else -> hour - 12
    }
    return "$period $display 点"
}

/**
 * 专注 / 休息比例条：一段主色一段浅色，两端各标百分比。
 *
 * 两段的宽度直接按分钟数当 weight，所以不需要先算比例再回填 ——
 * 分钟数就是比例本身，少一次浮点换算。
 */
@Composable
internal fun FocusBreakRatio(
    focusMinutes: Int,
    breakMinutes: Int,
    modifier: Modifier = Modifier,
    height: Dp = 40.dp
) {
    val total = focusMinutes + breakMinutes
    val focusPct = if (total <= 0) 0 else (focusMinutes * 100f / total).roundToInt()
    val breakPct = if (total <= 0) 0 else 100 - focusPct
    // 一边为 0 时给个极小 weight：否则 weight(0f) 这一段会彻底消失，
    // 圆角收口就落在分割线上，看起来像画歪了。
    val focusWeight = focusMinutes.toFloat().coerceAtLeast(0.001f)
    val breakWeight = breakMinutes.toFloat().coerceAtLeast(0.001f)

    Row(
        modifier = modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = "$focusPct%",
            style = MiuixTheme.textStyles.body2,
            color = MiuixTheme.colorScheme.primary
        )
        Box(
            modifier = Modifier
                .weight(1f)
                .padding(horizontal = 12.dp)
                .height(height)
        ) {
            Row(modifier = Modifier.fillMaxWidth().height(height)) {
                Box(
                    modifier = Modifier
                        .weight(focusWeight)
                        .height(height)
                        .background(MiuixTheme.colorScheme.primary, RoundedCornerShape(height / 2))
                )
                Spacer(modifier = Modifier.padding(horizontal = 1.dp))
                Box(
                    modifier = Modifier
                        .weight(breakWeight)
                        .height(height)
                        .background(
                            MiuixTheme.colorScheme.primary.copy(alpha = 0.3f),
                            RoundedCornerShape(height / 2)
                        )
                )
            }
        }
        Text(
            text = "$breakPct%",
            style = MiuixTheme.textStyles.body2,
            color = MiuixTheme.colorScheme.onBackgroundVariant
        )
    }
}
