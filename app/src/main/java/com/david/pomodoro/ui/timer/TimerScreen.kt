package com.david.pomodoro.ui.timer

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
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
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.david.pomodoro.timer.TimerUiState
import com.david.pomodoro.ui.navigation.LocalBottomBarInset
import com.david.pomodoro.ui.util.isWideLayout
import com.david.pomodoro.util.TimerPhase
import com.david.pomodoro.util.TimerStatus
import kotlinx.coroutines.launch
import top.yukonga.miuix.kmp.basic.Button
import top.yukonga.miuix.kmp.basic.ButtonDefaults
import top.yukonga.miuix.kmp.basic.SnackbarDuration
import top.yukonga.miuix.kmp.basic.SnackbarHost
import top.yukonga.miuix.kmp.basic.SnackbarHostState
import top.yukonga.miuix.kmp.basic.SnackbarResult
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.basic.TextButton
import top.yukonga.miuix.kmp.theme.MiuixTheme

/**
 * 计时页。
 *
 * 竖屏：圆环居中，操作按钮横排在底部（原有版式）。
 * 横屏：圆环在左、阶段与操作在右，两块各自垂直居中，整体宽度收在 [WIDE_CONTENT_MAX_WIDTH] 内。
 * 早先横屏也套用竖屏那套纵向堆叠，结果圆环被压扁到中间、三个按钮横跨整块 900dp 宽的屏，
 * 左右各 24dp 的内边距相对整屏显得又窄又空 —— 就是"缩进很丑"的由来。
 *
 * 阶段 11 借了 Tomato 的三件事：圆环下方预告「接下来」、本轮时间线、重置后带撤销的提示条。
 * 视觉仍全用 miuix 的 Text / Button / Snackbar，没有引入 Material 3 的 Expressive 组件。
 */
@Composable
fun TimerScreen(viewModel: TimerViewModel = viewModel()) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val autoStartNext by viewModel.autoStartNext.collectAsStateWithLifecycle()
    val snackbarHostState = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()

    // 重置后给一条带「撤销」的提示：误触重置是计时类应用最伤的一次操作。
    val onReset: () -> Unit = {
        if (viewModel.reset()) {
            scope.launch {
                val result = snackbarHostState.showSnackbar(
                    "已重置当前阶段",
                    "撤销",
                    false,
                    // 撤销是要用户「够得着」的动作，Short（约 4 秒）常常还没反应过来就没了。
                    SnackbarDuration.Long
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
                autoStartNext = autoStartNext,
                viewModel = viewModel,
                onReset = onReset
            )
        } else {
            TimerScreenPortrait(
                state = state,
                autoStartNext = autoStartNext,
                viewModel = viewModel,
                onReset = onReset
            )
        }

        SnackbarHost(
            state = snackbarHostState,
            modifier = Modifier
                .align(Alignment.BottomCenter)
                // 抬高到操作按钮之上：贴着底栏放会正好压住「重置/开始/跳过」那一行，
                // 用户点「撤销」时会连带戳到下面的「跳过」（实测 2400 高的屏上重叠了 18px）。
                .padding(
                    start = 16.dp,
                    end = 16.dp,
                    bottom = LocalBottomBarInset.current + SNACKBAR_CLEARANCE
                )
        )

        // 闹钟浮层压在最上层，连提示条一起盖住：响铃期间屏幕上不该有别的可点区域。
        if (state.alarmRinging) {
            AlarmOverlay(
                state = state,
                autoStartNext = autoStartNext,
                onDismiss = viewModel::dismissAlarm
            )
        }
    }
}

@Composable
private fun TimerScreenPortrait(
    state: TimerUiState,
    autoStartNext: Boolean,
    viewModel: TimerViewModel,
    onReset: () -> Unit,
) {
    val colors = MiuixTheme.colorScheme
    val secondaryText = colors.onBackgroundVariant

    Column(
        modifier = Modifier
            .fillMaxSize()
            .statusBarsPadding()
            .padding(
                start = 24.dp,
                end = 24.dp,
                bottom = LocalBottomBarInset.current
            ),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Spacer(Modifier.height(12.dp))

        PhaseHeader(state = state)

        // 圆环占满剩余高度，尺寸取「剩余宽/高」的较小值，横屏也不会溢出。
        BoxWithConstraints(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth(),
            contentAlignment = Alignment.Center
        ) {
            val ringSize = minOf(maxWidth, maxHeight)
            TimerRing(
                state = state,
                ringSize = ringSize,
                modifier = Modifier.size(ringSize)
            )
        }

        Spacer(Modifier.height(12.dp))

        RoundTimeline(state = state, modifier = Modifier.fillMaxWidth())

        Spacer(Modifier.height(12.dp))

        Text(
            text = state.taskTitle ?: "未关联任务",
            style = MiuixTheme.textStyles.body2,
            color = secondaryText
        )

        Spacer(Modifier.height(4.dp))

        Text(
            text = "接下来 ${state.upcomingText}",
            style = MiuixTheme.textStyles.footnote2,
            color = secondaryText
        )

        Spacer(Modifier.height(16.dp))

        TimerActions(
            state = state,
            autoStartNext = autoStartNext,
            viewModel = viewModel,
            onReset = onReset,
            modifier = Modifier.fillMaxWidth()
        )

        Spacer(Modifier.height(12.dp))
    }
}

/**
 * 横屏版式：左圆环 + 右侧信息与操作。
 *
 * 圆环按可用高度定尺寸（横屏高度才是稀缺的那一维），右侧一列宽度上限 360dp，
 * 这样按钮不会跟着屏幕一起变宽。
 */
@Composable
private fun TimerScreenWide(
    state: TimerUiState,
    autoStartNext: Boolean,
    viewModel: TimerViewModel,
    onReset: () -> Unit,
) {
    val colors = MiuixTheme.colorScheme
    val secondaryText = colors.onBackgroundVariant

    BoxWithConstraints(
        modifier = Modifier
            .fillMaxSize()
            .statusBarsPadding()
            .padding(
                start = 32.dp,
                end = 32.dp,
                bottom = LocalBottomBarInset.current
            ),
        contentAlignment = Alignment.Center
    ) {
        // 先在这里取尺寸：Row 里已经有一个布局作用域接收者，再隐式读 maxHeight 会歧义。
        val availableHeight = maxHeight
        val availableWidth = maxWidth

        Row(
            modifier = Modifier
                .widthIn(max = WIDE_CONTENT_MAX_WIDTH)
                .fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(40.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            // 圆环：高度是横屏的稀缺维度，直接按可用高度取尺寸并留出呼吸空间。
            val ringSize = minOf(availableHeight * 0.82f, availableWidth * 0.46f)
            TimerRing(
                state = state,
                ringSize = ringSize,
                modifier = Modifier.size(ringSize)
            )

            Column(
                modifier = Modifier.weight(1f),
                horizontalAlignment = Alignment.Start
            ) {
                Text(
                    text = state.phase.label,
                    style = MiuixTheme.textStyles.headline1,
                    color = colors.onBackground
                )
                Spacer(Modifier.height(4.dp))
                Text(
                    text = state.roundText,
                    style = MiuixTheme.textStyles.footnote1,
                    color = secondaryText
                )

                Spacer(Modifier.height(16.dp))
                Text(
                    text = state.taskTitle ?: "未关联任务",
                    style = MiuixTheme.textStyles.body2,
                    color = secondaryText
                )
                Spacer(Modifier.height(4.dp))
                Text(
                    text = "接下来 ${state.upcomingText}",
                    style = MiuixTheme.textStyles.footnote2,
                    color = secondaryText
                )

                Spacer(Modifier.height(20.dp))
                RoundTimeline(state = state, modifier = Modifier.fillMaxWidth())

                Spacer(Modifier.height(24.dp))
                TimerActions(
                    state = state,
                    autoStartNext = autoStartNext,
                    viewModel = viewModel,
                    onReset = onReset,
                    modifier = Modifier.widthIn(max = ACTION_MAX_WIDTH)
                )
                Spacer(Modifier.height(12.dp))
            }
        }
    }
}

/** 阶段标签 + 轮次，圆环上方的轻量说明。 */
@Composable
private fun PhaseHeader(state: TimerUiState) {
    val colors = MiuixTheme.colorScheme
    Text(
        text = state.phase.label,
        style = MiuixTheme.textStyles.headline1,
        color = colors.onBackground
    )
    Spacer(Modifier.height(4.dp))
    Text(
        text = state.roundText,
        style = MiuixTheme.textStyles.footnote1,
        color = colors.onBackgroundVariant
    )
}

/**
 * 本轮时间线：把「4 个番茄 + 中间休息」画成一条分段进度条。
 *
 * 专注段画高一点、休息段画矮一点，已完成的段填主色、当前段加一道描边、未开始的段留淡色，
 * 这样一眼能看出「这轮还剩几段」。数据来自 [TimerUiState.roundPhases]，
 * 没有它时（例如状态机还没初始化）整块不画。
 */
@Composable
private fun RoundTimeline(state: TimerUiState, modifier: Modifier = Modifier) {
    if (state.roundPhases.isEmpty()) return
    val colors = MiuixTheme.colorScheme
    val currentIndex = state.currentPhaseIndex

    Column(modifier = modifier) {
        Text(
            text = "本轮 ${state.longBreakInterval} 个番茄",
            style = MiuixTheme.textStyles.footnote2,
            color = colors.onBackgroundVariant
        )
        Spacer(Modifier.height(6.dp))
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(4.dp),
            verticalAlignment = Alignment.Bottom
        ) {
            state.roundPhases.forEachIndexed { index, phase ->
                val done = index < currentIndex
                val current = index == currentIndex
                val color = when {
                    current -> colors.primary
                    done -> colors.primary.copy(alpha = 0.55f)
                    else -> colors.primary.copy(alpha = 0.15f)
                }
                // 专注段比休息段高，光看形状就能分出节奏。
                val barHeight = if (phase == TimerPhase.WORK) 10.dp else 6.dp
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .height(barHeight)
                        .clip(RoundedCornerShape(3.dp))
                        .background(color)
                )
            }
        }
    }
}

/** 重置 / 主操作 / 跳过。竖屏铺满屏宽，横屏被调用方收窄。 */
@Composable
private fun TimerActions(
    state: TimerUiState,
    autoStartNext: Boolean,
    viewModel: TimerViewModel,
    onReset: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Row(
        modifier = modifier,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        TextButton(
            text = "重置",
            onClick = onReset,
            enabled = state.status != TimerStatus.IDLE,
            modifier = Modifier.weight(1f)
        )
        Button(
            onClick = {
                if (state.alarmRinging) viewModel.dismissAlarm() else viewModel.onPrimaryAction()
            },
            colors = ButtonDefaults.buttonColorsPrimary(),
            modifier = Modifier.weight(1.4f)
        ) {
            Text(
                text = primaryActionLabel(state),
                style = MiuixTheme.textStyles.button
            )
        }
        TextButton(
            text = "跳过",
            onClick = viewModel::skip,
            modifier = Modifier.weight(1f)
        )
    }
}

/** 横屏下左右两块内容的合计宽度上限。 */
private val WIDE_CONTENT_MAX_WIDTH = 820.dp

/** 横屏下操作按钮一列的宽度上限，避免按钮被拉成很长一条。 */
private val ACTION_MAX_WIDTH = 360.dp

/** 提示条与操作按钮之间留的净空：按钮行高约 64dp，再加这段才完全错开。 */
private val SNACKBAR_CLEARANCE = 96.dp

@Composable
private fun TimerRing(
    state: TimerUiState,
    ringSize: androidx.compose.ui.unit.Dp,
    modifier: Modifier = Modifier
) {
    val colors = MiuixTheme.colorScheme
    val trackColor = colors.primary.copy(alpha = 0.12f)
    val progressColor = colors.primary
    val secondaryText = colors.onBackgroundVariant

    // 字号随圆环尺寸缩放：300dp 圆环对应 56sp，横屏小圆环自动变小。
    // 阶段 14 把字重从 Light 提到 Medium 并加大字号 —— 用户要的是「中间的时间大、显得稳重」，
    // Light 在深色背景上细得像没对齐，中间那一大块数字撑不起整个页面。
    val timeFontSize = (64f * ringSize.value / 300f).coerceIn(32f, 64f)

    Box(modifier = modifier, contentAlignment = Alignment.Center) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val strokeWidth = 12.dp.toPx()
            val diameter = size.minDimension - strokeWidth
            val topLeft = Offset(
                x = (size.width - diameter) / 2f,
                y = (size.height - diameter) / 2f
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
                style = stroke
            )

            if (state.progress > 0f) {
                drawArc(
                    color = progressColor,
                    startAngle = -90f,
                    sweepAngle = 360f * state.progress,
                    useCenter = false,
                    topLeft = topLeft,
                    size = arcSize,
                    style = stroke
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
                    // 等宽数字：秒数跳动时整块数字的宽度不变，否则圆环里的文字会左右微抖。
                    fontFeatureSettings = "tnum",
                    textAlign = TextAlign.Center
                )
            )
            Spacer(Modifier.height(2.dp))
            Text(
                text = statusLabel(state),
                style = MiuixTheme.textStyles.footnote1,
                color = secondaryText
            )
        }
    }
}

/**
 * 闹钟浮层：阶段走完、铃还在响时盖在计时页最上层。
 *
 * 学 Tomato 的 AlarmDialog —— 整屏可点，点哪儿都算「我听见了」。
 * 区别是这里没有做成独立的 Activity，也不需要：计时本来就在前台服务里跑，
 * 用户解锁进 App 就该看到它，锁屏时则靠通知栏那个「停止闹钟」按钮。
 */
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
                onClick = onDismiss
            ),
        contentAlignment = Alignment.Center
    ) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Text(
                text = "计时结束",
                style = MiuixTheme.textStyles.headline1,
                color = colors.onPrimaryContainer
            )
            Spacer(Modifier.height(8.dp))
            Text(
                text = "轻点屏幕任意位置停止闹钟",
                style = MiuixTheme.textStyles.body2,
                color = colors.onPrimaryContainer.copy(alpha = 0.7f)
            )
            Spacer(Modifier.height(4.dp))
            Text(
                text = if (autoStartNext) {
                    "停止后将自动开始${state.phase.label}"
                } else {
                    "停止后停在${state.phase.label}起点"
                },
                style = MiuixTheme.textStyles.footnote2,
                color = colors.onPrimaryContainer.copy(alpha = 0.55f)
            )
        }
    }
}

/**
 * 主按钮文案。
 *
 * 闹钟响着时它变成「停止闹钟」—— 这是用户此刻唯一想按的东西；
 * 按停之后按「自动开始下一阶段」的开关，文案分别预告「开始短休」或「开始」，
 * 让人在按下之前就知道会发生什么。
 */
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
