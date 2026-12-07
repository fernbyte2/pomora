package io.github.fernbyte2.pomora.ui.timer

import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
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
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.core.content.ContextCompat
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import io.github.fernbyte2.pomora.R
import io.github.fernbyte2.pomora.timer.TimerUiState
import io.github.fernbyte2.pomora.ui.navigation.LocalBottomBarInset
import io.github.fernbyte2.pomora.ui.util.HmcStyleTokens
import io.github.fernbyte2.pomora.ui.util.centerPageWidth
import io.github.fernbyte2.pomora.ui.util.isWideLayout
import io.github.fernbyte2.pomora.util.TimerPhase
import io.github.fernbyte2.pomora.util.TimerStatus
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
    val context = LocalContext.current
    val resources = LocalResources.current
    var requestedNotificationOnce by rememberSaveable { mutableStateOf(false) }

    val notificationPermissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { /* 权限结果不影响核心计时 */ }

    val onPrimaryAction: () -> Unit = {
        if (state.alarmRinging) {
            viewModel.dismissAlarm()
        } else {
            if (state.status == TimerStatus.IDLE &&
                !requestedNotificationOnce &&
                Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU
            ) {
                val granted = ContextCompat.checkSelfPermission(
                    context,
                    Manifest.permission.POST_NOTIFICATIONS,
                ) == PackageManager.PERMISSION_GRANTED
                if (!granted) {
                    requestedNotificationOnce = true
                    notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                }
            }
            viewModel.onPrimaryAction()
        }
    }

    val onReset: () -> Unit = {
        if (viewModel.reset()) {
            scope.launch {
                val result = snackbarHostState.showSnackbar(
                    resources.getString(R.string.timer_reset_snackbar),
                    resources.getString(R.string.timer_reset_undo),
                    false,
                    SnackbarDuration.Long,
                )
                if (result == SnackbarResult.ActionPerformed) {
                    viewModel.undoReset()
                } else {
                    viewModel.commitResetAbandon()
                }
            }
        }
    }

    Box(modifier = Modifier.fillMaxSize()) {
        if (isWideLayout()) {
            TimerScreenWide(
                state = state,
                viewModel = viewModel,
                onPrimaryAction = onPrimaryAction,
                onReset = onReset,
            )
        } else {
            TimerScreenPortrait(
                state = state,
                viewModel = viewModel,
                onPrimaryAction = onPrimaryAction,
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
    onPrimaryAction: () -> Unit,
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
                onPrimaryAction = onPrimaryAction,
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
    onPrimaryAction: () -> Unit,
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
                    text = stringResource(state.phase.labelRes),
                    style = MiuixTheme.textStyles.headline1,
                    color = colors.onBackground,
                )
                Spacer(Modifier.height(4.dp))
                Text(
                    text = state.roundText(),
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
                    onPrimaryAction = onPrimaryAction,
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
                    text = state.taskTitle ?: stringResource(R.string.timer_no_task),
                    style = MiuixTheme.textStyles.main,
                    color = colors.onSurfaceContainer,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                )
                Spacer(Modifier.size(8.dp))
                Text(
                    text = state.upcomingText(),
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
        text = stringResource(state.phase.labelRes),
        style = MiuixTheme.textStyles.headline1,
        color = colors.onBackground,
    )
    Spacer(Modifier.height(4.dp))
    Text(
        text = state.roundText(),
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
            text = pluralStringResource(
                R.plurals.timer_round_timeline,
                state.longBreakInterval,
                state.longBreakInterval,
            ),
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
    onPrimaryAction: () -> Unit,
    onReset: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Row(
        modifier = modifier,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        TextButton(
            text = stringResource(R.string.timer_action_reset),
            onClick = onReset,
            enabled = state.status != TimerStatus.IDLE,
            cornerRadius = HmcStyleTokens.CardCornerRadius,
            modifier = Modifier.weight(1f),
        )
        Button(
            onClick = onPrimaryAction,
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
            text = stringResource(R.string.timer_action_skip),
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
                text = stringResource(R.string.timer_alarm_title),
                style = MiuixTheme.textStyles.headline1,
                color = colors.onPrimaryContainer,
            )
            Spacer(Modifier.height(8.dp))
            Text(
                text = stringResource(R.string.timer_alarm_tap_to_stop),
                style = MiuixTheme.textStyles.body2,
                color = colors.onPrimaryContainer.copy(alpha = 0.7f),
            )
            Spacer(Modifier.height(4.dp))
            val nextPhase = stringResource(state.phase.labelRes)
            Text(
                text = if (autoStartNext) {
                    stringResource(R.string.timer_alarm_auto_start, nextPhase)
                } else {
                    stringResource(R.string.timer_alarm_manual_start, nextPhase)
                },
                style = MiuixTheme.textStyles.footnote2,
                color = colors.onPrimaryContainer.copy(alpha = 0.55f),
            )
        }
    }
}

@Composable
private fun primaryActionLabel(state: TimerUiState): String = when {
    state.alarmRinging -> stringResource(R.string.timer_action_stop_alarm)
    state.status == TimerStatus.IDLE -> stringResource(
        R.string.timer_action_start_phase,
        stringResource(state.phase.labelRes),
    )
    state.status == TimerStatus.RUNNING -> stringResource(R.string.timer_action_pause)
    state.status == TimerStatus.PAUSED -> stringResource(R.string.timer_action_resume)
    else -> stringResource(R.string.timer_action_next)
}

@Composable
private fun statusLabel(state: TimerUiState): String = when {
    state.alarmRinging -> stringResource(R.string.timer_status_ringing)
    state.status == TimerStatus.IDLE -> stringResource(R.string.timer_status_idle)
    state.status == TimerStatus.RUNNING -> stringResource(R.string.timer_status_running)
    state.status == TimerStatus.PAUSED -> stringResource(R.string.timer_status_paused)
    else -> stringResource(R.string.timer_status_completed)
}
