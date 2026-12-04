package com.david.pomodoro.ui.timer

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.david.pomodoro.timer.TimerUiState
import com.david.pomodoro.ui.navigation.LocalBottomBarInset
import com.david.pomodoro.ui.util.HmcStyleTokens
import com.david.pomodoro.ui.util.centerPageWidth
import com.david.pomodoro.ui.util.isWideLayout
import com.david.pomodoro.util.TimerPhase
import com.david.pomodoro.util.TimerStatus
import kotlinx.coroutines.launch
import top.yukonga.miuix.kmp.basic.Button
import top.yukonga.miuix.kmp.basic.ButtonDefaults
import top.yukonga.miuix.kmp.basic.Card
import top.yukonga.miuix.kmp.basic.SnackbarDuration
import top.yukonga.miuix.kmp.basic.SnackbarHost
import top.yukonga.miuix.kmp.basic.SnackbarHostState
import top.yukonga.miuix.kmp.basic.SnackbarResult
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.basic.TextButton
import top.yukonga.miuix.kmp.theme.MiuixTheme

/**
 * 计时页：保留番茄红圆环、状态机与按钮语义，统一 Miuix 表面、16dp 信息卡片与底栏净空。
 */
@Composable
fun TimerScreen(viewModel: TimerViewModel = viewModel()) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val autoStartNext by viewModel.autoStartNext.collectAsStateWithLifecycle()
    val snackbarHostState = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()

    val onReset: () -> Unit = {
        if (viewModel.reset()) {
            scope.launch {
                val result = snackbarHostState.showSnackbar(
                    "已重置当前阶段",
                    "撤销",
                    false,
                    SnackbarDuration.Long,
                )
                if (result == SnackbarResult.ActionPerformed) {
                    viewModel.undoReset()
                }
            }
        }
    }

    Box(modifier = Modifier.fillMaxSize()) {
        if (isWideLayout()) {
            TimerScreenWide(
                state = state,
                viewModel = viewModel,
                onReset = onReset,
            )
        } else {
            TimerScreenPortrait(
                state = state,
                viewModel = viewModel,
                onReset = onReset,
            )
        }

        SnackbarHost(
            state = snackbarHostState,
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .padding(
                    start = 16.dp,
                    end = 16.dp,
                    bottom = LocalBottomBarInset.current + SNACKBAR_CLEARANCE,
                ),
        )

        if (state.alarmRinging) {
            AlarmOverlay(
                state = state,
                autoStartNext = autoStartNext,
                onDismiss = viewModel::dismissAlarm,
            )
        }
    }
}

@Composable
private fun TimerScreenPortrait(
    state: TimerUiState,
    viewModel: TimerViewModel,
    onReset: () -> Unit,
) {
    Box(
        modifier = Modifier.fillMaxSize(),
        contentAlignment = Alignment.TopCenter,
    ) {
        Column(
            modifier = Modifier
                .centerPageWidth()
                .fillMaxSize()
                .statusBarsPadding()
                .padding(
                    start = HmcStyleTokens.CardOuterPadding,
                    end = HmcStyleTokens.CardOuterPadding,
                    bottom = LocalBottomBarInset.current,
                ),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Spacer(Modifier.height(16.dp))

            PhaseHeader(state = state)

            BoxWithConstraints(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 8.dp),
                contentAlignment = Alignment.Center,
            ) {
                val ringSize = minOf(maxWidth, maxHeight)
                TimerRing(
                    state = state,
                    ringSize = ringSize,
                    modifier = Modifier.size(ringSize),
                )
            }

            TimerSessionCard(
                state = state,
                modifier = Modifier.fillMaxWidth(),
            )

            Spacer(Modifier.height(12.dp))

            TimerActions(
                state = state,
                viewModel = viewModel,
                onReset = onReset,
                modifier = Modifier.fillMaxWidth(),
            )

            Spacer(Modifier.height(8.dp))
        }
    }
}

@Composable
private fun TimerScreenWide(
    state: TimerUiState,
    viewModel: TimerViewModel,
    onReset: () -> Unit,
) {
    val colors = MiuixTheme.colorScheme

    BoxWithConstraints(
        modifier = Modifier
            .fillMaxSize()
            .statusBarsPadding()
            .padding(
                start = 32.dp,
                end = 32.dp,
                bottom = LocalBottomBarInset.current,
            ),
        contentAlignment = Alignment.Center,
    ) {
        val availableHeight = maxHeight
        val availableWidth = maxWidth

        Row(
            modifier = Modifier
                .widthIn(max = WIDE_CONTENT_MAX_WIDTH)
                .fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(36.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            val ringSize = minOf(availableHeight * 0.82f, availableWidth * 0.45f)
            TimerRing(
                state = state,
                ringSize = ringSize,
                modifier = Modifier.size(ringSize),
            )

            Column(
                modifier = Modifier.weight(1f),
                horizontalAlignment = Alignment.Start,
            ) {
                Text(
                    text = state.phase.label,
                    style = MiuixTheme.textStyles.headline1,
                    color = colors.onBackground,
                )
                Spacer(Modifier.height(4.dp))
                Text(
                    text = state.roundText,
                    style = MiuixTheme.textStyles.footnote1,
                    color = colors.onSurfaceVariantSummary,
                )

                Spacer(Modifier.height(14.dp))
                TimerSessionCard(
                    state = state,
                    modifier = Modifier.fillMaxWidth(),
                )

                Spacer(Modifier.height(16.dp))
                TimerActions(
                    state = state,
                    viewModel = viewModel,
                    onReset = onReset,
                    modifier = Modifier.widthIn(max = ACTION_MAX_WIDTH),
                )
                Spacer(Modifier.height(8.dp))
            }
        }
    }
}

/**
 * 本轮时间线与当前关联任务信息卡（16dp 圆角 Miuix Card，与其他一级页卡片材质统一）。
 */
@Composable
private fun TimerSessionCard(
    state: TimerUiState,
    modifier: Modifier = Modifier,
) {
    val colors = MiuixTheme.colorScheme
    Card(
        modifier = modifier,
        cornerRadius = HmcStyleTokens.CardCornerRadius,
        insideMargin = PaddingValues(horizontal = 20.dp, vertical = 14.dp),
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = state.taskTitle ?: "未关联任务",
                    style = MiuixTheme.textStyles.main,
                    color = colors.onSurfaceContainer,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                )
                Spacer(Modifier.size(8.dp))
                Text(
                    text = "接下来 ${state.upcomingText}",
                    style = MiuixTheme.textStyles.footnote1,
                    color = colors.onSurfaceVariantSummary,
                )
            }
            if (state.roundPhases.isNotEmpty()) {
                Spacer(Modifier.height(10.dp))
                RoundTimeline(state = state, modifier = Modifier.fillMaxWidth())
            }
        }
    }
}

@Composable
private fun PhaseHeader(state: TimerUiState) {
    val colors = MiuixTheme.colorScheme
    Text(
        text = state.phase.label,
        style = MiuixTheme.textStyles.headline1,
        color = colors.onBackground,
    )
    Spacer(Modifier.height(4.dp))
    Text(
        text = state.roundText,
        style = MiuixTheme.textStyles.footnote1,
        color = colors.onSurfaceVariantSummary,
    )
}

@Composable
private fun RoundTimeline(state: TimerUiState, modifier: Modifier = Modifier) {
    if (state.roundPhases.isEmpty()) return
    val colors = MiuixTheme.colorScheme
    val currentIndex = state.currentPhaseIndex

    Column(modifier = modifier) {
        Text(
            text = "本轮 ${state.longBreakInterval} 个番茄",
            style = MiuixTheme.textStyles.footnote2,
            color = colors.onSurfaceVariantSummary,
        )
        Spacer(Modifier.height(6.dp))
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(4.dp),
            verticalAlignment = Alignment.Bottom,
        ) {
            state.roundPhases.forEachIndexed { index, phase ->
                val done = index < currentIndex
                val current = index == currentIndex
                val color = when {
                    current -> colors.primary
                    done -> colors.primary.copy(alpha = 0.55f)
                    else -> colors.primary.copy(alpha = 0.15f)
                }
                val barHeight = if (phase == TimerPhase.WORK) 10.dp else 6.dp
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .height(barHeight)
                        .clip(RoundedCornerShape(3.dp))
                        .background(color),
                )
            }
        }
    }
}

@Composable
private fun TimerActions(
    state: TimerUiState,
    viewModel: TimerViewModel,
    onReset: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Row(
        modifier = modifier,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        TextButton(
            text = "重置",
            onClick = onReset,
            enabled = state.status != TimerStatus.IDLE,
            cornerRadius = HmcStyleTokens.CardCornerRadius,
            modifier = Modifier.weight(1f),
        )
        Button(
            onClick = {
                if (state.alarmRinging) viewModel.dismissAlarm() else viewModel.onPrimaryAction()
            },
            colors = ButtonDefaults.buttonColorsPrimary(),
            cornerRadius = HmcStyleTokens.CardCornerRadius,
            modifier = Modifier.weight(1.4f),
        ) {
            Text(
                text = primaryActionLabel(state),
                style = MiuixTheme.textStyles.button,
                color = MiuixTheme.colorScheme.onPrimary,
            )
        }
        TextButton(
            text = "跳过",
            onClick = viewModel::skip,
            cornerRadius = HmcStyleTokens.CardCornerRadius,
            modifier = Modifier.weight(1f),
        )
    }
}

private val WIDE_CONTENT_MAX_WIDTH = 820.dp
private val ACTION_MAX_WIDTH = 360.dp
private val SNACKBAR_CLEARANCE = 96.dp

@Composable
private fun TimerRing(
    state: TimerUiState,
    ringSize: Dp,
    modifier: Modifier = Modifier,
) {
    val colors = MiuixTheme.colorScheme
    val trackColor = colors.primary.copy(alpha = 0.12f)
    val progressColor = colors.primary

    val timeFontSize = (64f * ringSize.value / 300f).coerceIn(32f, 64f)

    Box(modifier = modifier, contentAlignment = Alignment.Center) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val strokeWidth = 12.dp.toPx()
            val diameter = size.minDimension - strokeWidth
            val topLeft = Offset(
                x = (size.width - diameter) / 2f,
                y = (size.height - diameter) / 2f,
            )
            val arcSize = Size(diameter, diameter)
            val stroke = Stroke(width = strokeWidth, cap = StrokeCap.Round)

            drawArc(
                color = trackColor,
                startAngle = -90f,
                sweepAngle = 360f,
                useCenter = false,
                topLeft = topLeft,
                size = arcSize,
                style = stroke,
            )

            if (state.progress > 0f) {
                drawArc(
                    color = progressColor,
                    startAngle = -90f,
                    sweepAngle = 360f * state.progress,
                    useCenter = false,
                    topLeft = topLeft,
                    size = arcSize,
                    style = stroke,
                )
            }
        }

        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Text(
                text = state.timeText,
                color = colors.onBackground,
                style = TextStyle(
                    fontSize = timeFontSize.sp,
                    fontWeight = FontWeight.SemiBold,
                    fontFeatureSettings = "tnum",
                    textAlign = TextAlign.Center,
                ),
            )
            Spacer(Modifier.height(2.dp))
            Text(
                text = statusLabel(state),
                style = MiuixTheme.textStyles.footnote1,
                color = colors.onSurfaceVariantSummary,
            )
        }
    }
}

@Composable
private fun AlarmOverlay(
    state: TimerUiState,
    autoStartNext: Boolean,
    onDismiss: () -> Unit,
) {
    val colors = MiuixTheme.colorScheme
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(colors.primaryContainer)
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = onDismiss,
            ),
        contentAlignment = Alignment.Center,
    ) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Text(
                text = "计时结束",
                style = MiuixTheme.textStyles.headline1,
                color = colors.onPrimaryContainer,
            )
            Spacer(Modifier.height(8.dp))
            Text(
                text = "轻点屏幕任意位置停止闹钟",
                style = MiuixTheme.textStyles.body2,
                color = colors.onPrimaryContainer.copy(alpha = 0.7f),
            )
            Spacer(Modifier.height(4.dp))
            Text(
                text = if (autoStartNext) {
                    "停止后将自动开始${state.phase.label}"
                } else {
                    "停止后停在${state.phase.label}起点"
                },
                style = MiuixTheme.textStyles.footnote2,
                color = colors.onPrimaryContainer.copy(alpha = 0.55f),
            )
        }
    }
}

private fun primaryActionLabel(state: TimerUiState): String = when {
    state.alarmRinging -> "停止闹钟"
    state.status == TimerStatus.IDLE -> "开始${state.phase.label}"
    state.status == TimerStatus.RUNNING -> "暂停"
    state.status == TimerStatus.PAUSED -> "继续"
    else -> "下一个"
}

private fun statusLabel(state: TimerUiState): String = when {
    state.alarmRinging -> "闹钟响着，轻点停止"
    state.status == TimerStatus.IDLE -> "准备开始"
    state.status == TimerStatus.RUNNING -> "进行中"
    state.status == TimerStatus.PAUSED -> "已暂停"
    else -> "已完成"
}
