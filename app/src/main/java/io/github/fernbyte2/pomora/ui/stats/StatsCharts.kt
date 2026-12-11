package io.github.fernbyte2.pomora.ui.stats

import android.content.res.Resources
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
import androidx.compose.runtime.Immutable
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
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import io.github.fernbyte2.pomora.R
import io.github.fernbyte2.pomora.util.formatMinutesText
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
@Immutable
private data class BarSelection(
    val index: Int,
    val chartWidth: Int,
    val barWidth: Float,
    val step: Float,
)

private val HourAxisLabels: List<String> = listOf("0", "6", "12", "18", "24")

@Composable
internal fun BarChart(
    values: List<Int>,
    modifier: Modifier = Modifier,
    barColor: Color = MiuixTheme.colorScheme.primary,
    emptyColor: Color = MiuixTheme.colorScheme.primary.copy(alpha = 0.15f),
    labels: List<String> = emptyList(),
    contentDescription: String? = null,
) {
    if (values.isEmpty()) return
    val barCount = values.size
    val density = LocalDensity.current
    // 柱子在 30 根以上就细到快连成一片了，间距必须跟着收窄，否则柱子会缩成线。
    val gap = if (barCount > 14) 3.dp else 8.dp
    val gapPx = with(density) { gap.toPx() }
    val maxValue = remember(values) { values.maxOrNull()?.coerceAtLeast(1) ?: 1 }
    val fadedBarColor = remember(barColor) { barColor.copy(alpha = 0.55f) }
    var selection by remember(values) { mutableStateOf<BarSelection?>(null) }

    val semanticModifier = if (contentDescription != null) {
        modifier.semantics(mergeDescendants = true) {
            this.contentDescription = contentDescription
        }
    } else {
        modifier
    }

    // 绘制与点击直接读取 DrawScope / PointerInputScope 的 size.width，
    // 不再通过 onSizeChanged 写状态触发二次重组与二次测量，消除首次进入统计页的布局抖动。
    Box(modifier = semanticModifier) {
        Canvas(
            modifier = Modifier
                .matchParentSize()
                .pointerInput(values, gapPx) {
                    detectTapGestures { offset ->
                        val widthPx = size.width
                        if (widthPx <= 0) return@detectTapGestures
                        val barWidth = ((widthPx - gapPx * (barCount - 1)) / barCount).coerceAtLeast(2f)
                        val step = barWidth + gapPx
                        if (step <= 0f) return@detectTapGestures
                        val index = (offset.x / step).toInt().coerceIn(0, barCount - 1)
                        selection = if (selection?.index == index) {
                            null
                        } else {
                            BarSelection(
                                index = index,
                                chartWidth = widthPx,
                                barWidth = barWidth,
                                step = step,
                            )
                        }
                    }
                }
        ) {
            if (size.width <= 0f) return@Canvas
            val barWidth = ((size.width - gapPx * (barCount - 1)) / barCount).coerceAtLeast(2f)
            val step = barWidth + gapPx
            val radius = CornerRadius(barWidth / 2f, barWidth / 2f)
            val emptyHeight = 3.dp.toPx()
            val topMargin = 4.dp.toPx()
            val minNonZeroHeight = 4.dp.toPx()
            val usableHeight = size.height - topMargin
            values.forEachIndexed { index, value ->
                val left = index * step
                val isLast = index == barCount - 1
                val height = if (value <= 0) {
                    emptyHeight
                } else {
                    // 留 4dp 顶部余量，满值时柱子不会顶到边框。
                    (usableHeight * value / maxValue).coerceAtLeast(minNonZeroHeight)
                }
                val color = when {
                    value <= 0 -> emptyColor
                    isLast -> barColor
                    else -> fadedBarColor
                }
                drawRoundRect(
                    color = color,
                    topLeft = Offset(left, size.height - height),
                    size = Size(barWidth, height),
                    cornerRadius = radius
                )
            }
        }

        selection?.let { current ->
            BarTooltip(
                selected = current.index,
                values = values,
                labels = labels,
                chartWidth = current.chartWidth,
                barWidth = current.barWidth,
                step = current.step
            )
        }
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
    barColor: Color = MiuixTheme.colorScheme.primary,
    contentDescription: String? = null,
) {
    if (values.size != 24) return
    // MiuixTheme.colorScheme 是 @Composable 读的，不能进 Canvas 的 DrawScope，
    // 所以空柱的底色先在这里取好。
    val emptyColor = remember(barColor) { barColor.copy(alpha = 0.12f) }
    val fadedBarColor = remember(barColor) { barColor.copy(alpha = 0.55f) }
    val maxValue = remember(values) { values.maxOrNull()?.coerceAtLeast(1) ?: 1 }
    val resources = LocalResources.current
    val hourLabels = remember(resources) { List(24) { hourLabel(resources, it) } }
    var selection by remember(values) { mutableStateOf<BarSelection?>(null) }

    val semanticModifier = if (contentDescription != null) {
        modifier.semantics(mergeDescendants = true) {
            this.contentDescription = contentDescription
        }
    } else {
        modifier
    }

    Box(modifier = semanticModifier) {
        Canvas(
            modifier = Modifier
                .matchParentSize()
                .pointerInput(values) {
                    detectTapGestures { offset ->
                        val widthPx = size.width
                        if (widthPx <= 0) return@detectTapGestures
                        val slot = widthPx / values.size.toFloat()
                        if (slot <= 0f) return@detectTapGestures
                        val innerWidth = slot * 0.7f
                        val index = (offset.x / slot).toInt().coerceIn(0, values.lastIndex)
                        selection = if (selection?.index == index) {
                            null
                        } else {
                            BarSelection(
                                index = index,
                                chartWidth = widthPx,
                                barWidth = innerWidth,
                                step = slot,
                            )
                        }
                    }
                }
        ) {
            if (size.width <= 0f) return@Canvas
            val slot = size.width / values.size.toFloat()
            val innerWidth = slot * 0.7f
            val radius = CornerRadius(innerWidth / 2f, innerWidth / 2f)
            val emptyHeight = 2.dp.toPx()
            val topMargin = 2.dp.toPx()
            val minNonZeroHeight = 3.dp.toPx()
            val usableHeight = size.height - topMargin
            values.forEachIndexed { hour, value ->
                val height = if (value <= 0) {
                    emptyHeight
                } else {
                    (usableHeight * value / maxValue).coerceAtLeast(minNonZeroHeight)
                }
                val color = when {
                    value <= 0 -> emptyColor
                    value == maxValue -> barColor
                    else -> fadedBarColor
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

        selection?.let { current ->
            BarTooltip(
                selected = current.index,
                values = values,
                labels = hourLabels,
                chartWidth = current.chartWidth,
                barWidth = current.barWidth,
                step = current.step
            )
        }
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
        HourAxisLabels.forEach { label ->
            Text(
                text = label,
                style = MiuixTheme.textStyles.footnote2,
                color = MiuixTheme.colorScheme.onBackgroundVariant
            )
        }
    }
}

/**
 * 把 0..23 的整点格式化为当前语言的口语表达（中文「上午 10 点」/ 英文「10 AM」）。
 */
internal fun hourLabel(resources: Resources, hour: Int): String {
    val display = when {
        hour == 0 -> 12
        hour < 12 -> hour
        hour == 12 -> 12
        else -> hour - 12
    }
    val resId = when (hour) {
        in 0..5 -> R.string.hour_period_early_morning
        in 6..11 -> R.string.hour_period_morning
        12 -> R.string.hour_period_noon
        in 13..17 -> R.string.hour_period_afternoon
        else -> R.string.hour_period_evening
    }
    return resources.getString(resId, display)
}

@Composable
internal fun hourLabel(hour: Int): String = hourLabel(LocalResources.current, hour)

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
