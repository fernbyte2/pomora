package io.github.fernbyte2.pomora.ui.stats

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import io.github.fernbyte2.pomora.R
import io.github.fernbyte2.pomora.data.repository.DailyMinutes
import io.github.fernbyte2.pomora.theme.isInMiuixDarkTheme
import io.github.fernbyte2.pomora.ui.util.nextCard
import io.github.fernbyte2.pomora.util.formatMinutesText
import top.yukonga.miuix.kmp.basic.Card
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.theme.MiuixTheme
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.time.temporal.TemporalAdjusters
import kotlin.math.ceil

private val HEATMAP_DATE_FORMATTER: DateTimeFormatter = DateTimeFormatter.ISO_LOCAL_DATE
private val CELL_SIZE = 13.dp
private val CELL_GAP = 3.dp
private val CELL_CORNER = 3.dp
private const val DAYS_PER_WEEK = 7

/**
 * 专注日历热力图卡片（纯 Compose Canvas 自绘）。
 *
 * 严格复用 M3 `java.time` 日桶（`yearDailyMinutes` 末尾对应 [today]）：
 * - 7 行（周一至周日）× [weeks] 列，默认自动滚动至最右侧（最近一周）；
 * - 4 档番茄红透明度（`0.25f / 0.50f / 0.75f / 1.0f`），按每日目标或 90 分位分档；
 * - 点击任意日期格子高亮并展示「YYYY-MM-DD · X 小时 Y 分钟」详情。
 */
@Composable
internal fun HeatmapCard(
    dailyMinutes: List<DailyMinutes>,
    today: LocalDate,
    dailyGoalMinutes: Int,
    weeks: Int,
    modifier: Modifier = Modifier,
    title: String = stringResource(R.string.stats_heatmap_title),
) {
    val colors = MiuixTheme.colorScheme
    val isDark = isInMiuixDarkTheme()
    val focusByDate = remember(dailyMinutes, today) {
        buildMap(dailyMinutes.size) {
            val lastIndex = dailyMinutes.lastIndex
            dailyMinutes.forEachIndexed { index, item ->
                val date = today.minusDays((lastIndex - index).toLong())
                put(date, item.focus)
            }
        }
    }

    val safeWeeks = weeks.coerceAtLeast(1)
    val gridStart = remember(today, safeWeeks) {
        today.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY))
            .minusWeeks((safeWeeks - 1).toLong())
    }
    val thresholdRef = remember(focusByDate, dailyGoalMinutes) {
        computeThresholdReference(focusByDate.values, dailyGoalMinutes)
    }

    val activeDays = remember(focusByDate, gridStart, today) {
        focusByDate.count { (date, minutes) ->
            !date.isBefore(gridStart) && !date.isAfter(today) && minutes > 0
        }
    }
    val totalMinutesInGrid = remember(focusByDate, gridStart, today) {
        focusByDate.entries.sumOf { (date, minutes) ->
            if (!date.isBefore(gridStart) && !date.isAfter(today)) minutes else 0
        }
    }

    var selectedDate by remember(today, safeWeeks) { mutableStateOf<LocalDate?>(null) }

    val primary = colors.primary
    val emptyColor = if (isDark) {
        colors.onSurfaceContainer.copy(alpha = 0.12f)
    } else {
        colors.onSurfaceContainer.copy(alpha = 0.08f)
    }
    val levelColors = remember(primary, emptyColor) {
        listOf(
            emptyColor,
            primary.copy(alpha = 0.25f),
            primary.copy(alpha = 0.50f),
            primary.copy(alpha = 0.75f),
            primary,
        )
    }

    val summaryDescription = stringResource(
        R.string.stats_heatmap_summary,
        safeWeeks,
        activeDays,
        formatMinutesText(totalMinutesInGrid),
    )

    Card(modifier = modifier.nextCard().fillMaxWidth()) {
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
                    text = title,
                    style = MiuixTheme.textStyles.main,
                    color = colors.onSurfaceContainer,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                )
                Spacer(modifier = Modifier.width(8.dp))
                Text(
                    text = pluralStringResource(
                        R.plurals.stats_heatmap_active_days,
                        activeDays,
                        activeDays,
                    ),
                    style = MiuixTheme.textStyles.footnote1,
                    color = colors.onSurfaceVariantSummary,
                    maxLines = 1,
                )
            }

            Spacer(modifier = Modifier.height(12.dp))

            HeatmapGrid(
                weeks = safeWeeks,
                gridStart = gridStart,
                today = today,
                focusByDate = focusByDate,
                thresholdRef = thresholdRef,
                levelColors = levelColors,
                selectionStrokeColor = colors.onSurfaceContainer,
                selectedDate = selectedDate,
                contentDescription = summaryDescription,
                onSelectDate = { date ->
                    selectedDate = if (selectedDate == date) null else date
                },
            )

            Spacer(modifier = Modifier.height(10.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                val captionText = selectedDate?.let { picked ->
                    val mins = focusByDate[picked] ?: 0
                    "${HEATMAP_DATE_FORMATTER.format(picked)} · ${formatMinutesText(mins)}"
                } ?: stringResource(R.string.stats_heatmap_tap_hint)
                Text(
                    text = captionText,
                    style = MiuixTheme.textStyles.footnote2,
                    color = if (selectedDate != null) {
                        colors.primary
                    } else {
                        colors.onSurfaceVariantSummary
                    },
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                )
                Spacer(modifier = Modifier.width(8.dp))
                HeatmapLegend(levelColors = levelColors)
            }
        }
    }
}

@Composable
private fun HeatmapGrid(
    weeks: Int,
    gridStart: LocalDate,
    today: LocalDate,
    focusByDate: Map<LocalDate, Int>,
    thresholdRef: Float,
    levelColors: List<Color>,
    selectionStrokeColor: Color,
    selectedDate: LocalDate?,
    contentDescription: String,
    onSelectDate: (LocalDate) -> Unit,
) {
    val scrollState = rememberScrollState()
    LaunchedEffect(weeks, today) {
        scrollState.scrollTo(scrollState.maxValue)
    }

    val density = LocalDensity.current
    val cellPx = with(density) { CELL_SIZE.toPx() }
    val gapPx = with(density) { CELL_GAP.toPx() }
    val stepPx = cellPx + gapPx
    val cornerPx = with(density) { CELL_CORNER.toPx() }
    val strokePx = with(density) { 1.5.dp.toPx() }

    val canvasWidth = CELL_SIZE * weeks + CELL_GAP * (weeks - 1).coerceAtLeast(0)
    val canvasHeight = CELL_SIZE * DAYS_PER_WEEK + CELL_GAP * (DAYS_PER_WEEK - 1)

    Box(
        modifier = Modifier
            .fillMaxWidth()
            .horizontalScroll(scrollState)
            .semantics(mergeDescendants = true) {
                this.contentDescription = contentDescription
            },
    ) {
        Canvas(
            modifier = Modifier
                .width(canvasWidth)
                .height(canvasHeight)
                .pointerInput(weeks, gridStart, today, stepPx) {
                    detectTapGestures { offset ->
                        val col = (offset.x / stepPx).toInt()
                        val row = (offset.y / stepPx).toInt()
                        if (col !in 0 until weeks || row !in 0 until DAYS_PER_WEEK) {
                            return@detectTapGestures
                        }
                        val tapped = gridStart.plusDays(col * 7L + row)
                        if (!tapped.isAfter(today)) {
                            onSelectDate(tapped)
                        }
                    }
                },
        ) {
            val cellSize = Size(cellPx, cellPx)
            val corner = CornerRadius(cornerPx, cornerPx)

            for (col in 0 until weeks) {
                for (row in 0 until DAYS_PER_WEEK) {
                    val date = gridStart.plusDays(col * 7L + row)
                    if (date.isAfter(today)) continue

                    val minutes = focusByDate[date] ?: 0
                    val level = intensityLevel(minutes, thresholdRef)
                    val topLeft = Offset(col * stepPx, row * stepPx)

                    drawRoundRect(
                        color = levelColors[level],
                        topLeft = topLeft,
                        size = cellSize,
                        cornerRadius = corner,
                    )

                    if (date == selectedDate) {
                        drawRoundRect(
                            color = selectionStrokeColor,
                            topLeft = topLeft,
                            size = cellSize,
                            cornerRadius = corner,
                            style = Stroke(width = strokePx),
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun HeatmapLegend(levelColors: List<Color>) {
    val labelColor = MiuixTheme.colorScheme.onSurfaceVariantSummary
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(3.dp),
    ) {
        Text(
            text = stringResource(R.string.stats_heatmap_less),
            style = MiuixTheme.textStyles.footnote2,
            color = labelColor,
        )
        levelColors.forEach { color ->
            Box(
                modifier = Modifier
                    .size(10.dp)
                    .clip(RoundedCornerShape(2.dp))
                    .background(color),
            )
        }
        Text(
            text = stringResource(R.string.stats_heatmap_more),
            style = MiuixTheme.textStyles.footnote2,
            color = labelColor,
        )
    }
}

internal fun computeThresholdReference(
    minutes: Collection<Int>,
    dailyGoalMinutes: Int,
): Float {
    if (dailyGoalMinutes > 0) return dailyGoalMinutes.toFloat()
    val positives = minutes.filter { it > 0 }.sorted()
    if (positives.isEmpty()) return 25f
    val p90Index = (ceil(positives.size * 0.9) - 1).toInt().coerceIn(0, positives.lastIndex)
    return positives[p90Index].coerceAtLeast(25).toFloat()
}

internal fun intensityLevel(minutes: Int, thresholdRef: Float): Int {
    if (minutes <= 0) return 0
    val ratio = minutes / thresholdRef.coerceAtLeast(1f)
    return when {
        ratio >= 1.0f -> 4
        ratio >= 0.65f -> 3
        ratio >= 0.35f -> 2
        else -> 1
    }
}
