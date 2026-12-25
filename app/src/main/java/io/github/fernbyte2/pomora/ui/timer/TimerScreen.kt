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
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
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
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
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
import io.github.fernbyte2.pomora.DetailDestination
import io.github.fernbyte2.pomora.R
import io.github.fernbyte2.pomora.data.model.Task
import io.github.fernbyte2.pomora.data.model.TimerPlan
import io.github.fernbyte2.pomora.openDetail
import io.github.fernbyte2.pomora.timer.TimerUiState
import io.github.fernbyte2.pomora.ui.navigation.LocalBottomBarInset
import io.github.fernbyte2.pomora.ui.util.HmcStyleTokens
import io.github.fernbyte2.pomora.ui.util.centerPageWidth
import io.github.fernbyte2.pomora.ui.util.isWideLayout
import io.github.fernbyte2.pomora.util.TimerPhase
import io.github.fernbyte2.pomora.util.TimerStatus
import kotlinx.coroutines.launch
import kotlin.math.ceil
import top.yukonga.miuix.kmp.basic.Button
import top.yukonga.miuix.kmp.basic.ButtonDefaults
import top.yukonga.miuix.kmp.basic.Card
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.basic.SnackbarDuration
import top.yukonga.miuix.kmp.basic.SnackbarHost
import top.yukonga.miuix.kmp.basic.SnackbarHostState
import top.yukonga.miuix.kmp.basic.SnackbarResult
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.basic.TextButton
import top.yukonga.miuix.kmp.basic.TextField
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.icon.extended.ChevronForward
import top.yukonga.miuix.kmp.overlay.OverlayDialog
import top.yukonga.miuix.kmp.theme.MiuixTheme

/**
 * 计时页：保留番茄红圆环、状态机与按钮语义，统一 Miuix 表面、16dp 信息卡片与底栏净空。
 */
@Composable
fun TimerScreen(
    isCurrent: () -> Boolean = { true },
    viewModel: TimerViewModel = viewModel(),
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val autoStartNext by viewModel.autoStartNext.collectAsStateWithLifecycle()
    val keepScreenOn by viewModel.keepScreenOn.collectAsStateWithLifecycle()
    val tasks by viewModel.tasks.collectAsStateWithLifecycle()
    val selectedTaskId by viewModel.selectedTaskId.collectAsStateWithLifecycle()
    val timerPlans by viewModel.timerPlans.collectAsStateWithLifecycle()
    val activeTimerPlan by viewModel.activeTimerPlan.collectAsStateWithLifecycle()
    val snackbarHostState = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()
    val context = LocalContext.current
    val resources = LocalResources.current
    val view = LocalView.current
    val currentProvider by rememberUpdatedState(isCurrent)
    val isTimerPageVisible by remember { derivedStateOf { currentProvider() } }
    val shouldKeepScreenOn = keepScreenOn && state.status == TimerStatus.RUNNING && isTimerPageVisible
    var requestedNotificationOnce by rememberSaveable { mutableStateOf(false) }
    var showTaskPicker by rememberSaveable { mutableStateOf(false) }
    var showPlanPicker by rememberSaveable { mutableStateOf(false) }

    // 仅在计时页可见且运行中设置 View 级 keepScreenOn：无需额外权限，暂停或切走自动释放。
    DisposableEffect(view, shouldKeepScreenOn) {
        view.keepScreenOn = shouldKeepScreenOn
        onDispose {
            view.keepScreenOn = false
        }
    }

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
                activePlan = activeTimerPlan,
                viewModel = viewModel,
                onPrimaryAction = onPrimaryAction,
                onReset = onReset,
                onOpenTaskPicker = { showTaskPicker = true },
                onOpenPlanPicker = { showPlanPicker = true },
            )
        } else {
            TimerScreenPortrait(
                state = state,
                activePlan = activeTimerPlan,
                viewModel = viewModel,
                onPrimaryAction = onPrimaryAction,
                onReset = onReset,
                onOpenTaskPicker = { showTaskPicker = true },
                onOpenPlanPicker = { showPlanPicker = true },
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

    if (showTaskPicker) {
        TimerTaskPickerDialog(
            tasks = tasks,
            selectedTaskId = selectedTaskId,
            onSelectTask = { task ->
                viewModel.selectTask(task)
                showTaskPicker = false
            },
            onCreateAndSelect = { title ->
                viewModel.createAndSelectTask(title)
                showTaskPicker = false
            },
            onDismiss = { showTaskPicker = false },
        )
    }

    if (showPlanPicker) {
        TimerPlanPickerDialog(
            plans = timerPlans,
            activePlanId = activeTimerPlan?.id,
            onSelectPlan = { plan ->
                val deferred = viewModel.selectTimerPlan(plan)
                showPlanPicker = false
                if (deferred) {
                    scope.launch {
                        snackbarHostState.showSnackbar(
                            message = resources.getString(R.string.timer_plan_next_phase_notice),
                            duration = SnackbarDuration.Short,
                        )
                    }
                }
            },
            onManagePlans = {
                showPlanPicker = false
                context.openDetail(DetailDestination.TimerPlans)
            },
            onDismiss = { showPlanPicker = false },
        )
    }
}

@Composable
private fun TimerScreenPortrait(
    state: TimerUiState,
    activePlan: TimerPlan?,
    viewModel: TimerViewModel,
    onPrimaryAction: () -> Unit,
    onReset: () -> Unit,
    onOpenTaskPicker: () -> Unit,
    onOpenPlanPicker: () -> Unit,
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

            PhaseHeader(
                state = state,
                activePlan = activePlan,
                onOpenPlanPicker = onOpenPlanPicker,
            )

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
                onClick = onOpenTaskPicker,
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
    activePlan: TimerPlan?,
    viewModel: TimerViewModel,
    onPrimaryAction: () -> Unit,
    onReset: () -> Unit,
    onOpenTaskPicker: () -> Unit,
    onOpenPlanPicker: () -> Unit,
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
                if (activePlan != null) {
                    Spacer(Modifier.height(8.dp))
                    PlanPillChip(
                        plan = activePlan,
                        onClick = onOpenPlanPicker,
                    )
                }

                Spacer(Modifier.height(14.dp))
                TimerSessionCard(
                    state = state,
                    onClick = onOpenTaskPicker,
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
 *
 * 轻点卡片可直接切换、取消或快速新建关联任务，无需切换标签页。
 */
@Composable
private fun TimerSessionCard(
    state: TimerUiState,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = MiuixTheme.colorScheme
    Card(
        modifier = modifier,
        cornerRadius = HmcStyleTokens.CardCornerRadius,
        insideMargin = PaddingValues(horizontal = 20.dp, vertical = 14.dp),
        onClick = onClick,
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
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Spacer(Modifier.size(4.dp))
                Icon(
                    imageVector = MiuixIcons.ChevronForward,
                    contentDescription = stringResource(R.string.timer_task_picker_title),
                    modifier = Modifier.size(16.dp),
                    tint = colors.onSurfaceVariantActions,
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
private fun TimerTaskPickerDialog(
    tasks: List<Task>,
    selectedTaskId: Long?,
    onSelectTask: (Task?) -> Unit,
    onCreateAndSelect: (String) -> Unit,
    onDismiss: () -> Unit,
) {
    var quickTitle by rememberSaveable { mutableStateOf("") }
    val colors = MiuixTheme.colorScheme

    OverlayDialog(
        show = true,
        title = stringResource(R.string.timer_task_picker_title),
        onDismissRequest = onDismiss,
    ) {
        Column(
            modifier = Modifier.fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            TaskPickerRow(
                title = stringResource(R.string.timer_no_task),
                trailingText = null,
                selected = selectedTaskId == null,
                onClick = { onSelectTask(null) },
            )

            if (tasks.isNotEmpty()) {
                LazyColumn(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(max = 240.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    items(tasks, key = { it.id }) { task ->
                        val countLabel = if (task.targetPomodoros > 0) {
                            "${task.completedPomodoros}/${task.targetPomodoros}"
                        } else {
                            pluralStringResource(
                                R.plurals.duration_pomodoros,
                                task.completedPomodoros,
                                task.completedPomodoros,
                            )
                        }
                        TaskPickerRow(
                            title = task.title,
                            trailingText = countLabel,
                            selected = task.id == selectedTaskId,
                            onClick = { onSelectTask(task) },
                        )
                    }
                }
            }

            TextField(
                value = quickTitle,
                onValueChange = { quickTitle = it },
                label = stringResource(R.string.timer_task_picker_quick_create_hint),
                useLabelAsPlaceholder = true,
                singleLine = true,
                modifier = Modifier.fillMaxWidth(),
            )

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                TextButton(
                    text = stringResource(R.string.action_cancel),
                    onClick = onDismiss,
                    modifier = Modifier.weight(1f),
                )
                Button(
                    onClick = { onCreateAndSelect(quickTitle) },
                    enabled = quickTitle.isNotBlank(),
                    colors = ButtonDefaults.buttonColorsPrimary(),
                    modifier = Modifier.weight(1f),
                ) {
                    Text(
                        text = stringResource(R.string.timer_task_picker_create_action),
                        style = MiuixTheme.textStyles.button,
                        color = if (quickTitle.isNotBlank()) {
                            colors.onPrimary
                        } else {
                            colors.disabledOnPrimaryButton
                        },
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }
    }
}

@Composable
private fun TaskPickerRow(
    title: String,
    trailingText: String?,
    selected: Boolean,
    onClick: () -> Unit,
) {
    val colors = MiuixTheme.colorScheme
    val background = if (selected) {
        colors.primary.copy(alpha = 0.12f)
    } else {
        colors.surfaceContainerHigh
    }
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 48.dp)
            .clip(RoundedCornerShape(12.dp))
            .background(background)
            .clickable(onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Text(
            text = title,
            style = MiuixTheme.textStyles.main,
            color = if (selected) colors.primary else colors.onSurfaceContainer,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f),
        )
        if (trailingText != null) {
            Text(
                text = trailingText,
                style = MiuixTheme.textStyles.footnote1,
                color = colors.onSurfaceVariantSummary,
                maxLines = 1,
            )
        }
        if (selected) {
            Box(
                modifier = Modifier
                    .clip(RoundedCornerShape(50))
                    .background(colors.primary.copy(alpha = 0.16f))
                    .padding(horizontal = 8.dp, vertical = 2.dp),
            ) {
                Text(
                    text = stringResource(R.string.tasks_current_badge),
                    style = MiuixTheme.textStyles.footnote2,
                    color = colors.primary,
                )
            }
        }
    }
}

@Composable
private fun PhaseHeader(
    state: TimerUiState,
    activePlan: TimerPlan?,
    onOpenPlanPicker: () -> Unit,
) {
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
    if (activePlan != null) {
        Spacer(Modifier.height(8.dp))
        PlanPillChip(
            plan = activePlan,
            onClick = onOpenPlanPicker,
        )
    }
}

@Composable
private fun PlanPillChip(
    plan: TimerPlan,
    onClick: () -> Unit,
) {
    val colors = MiuixTheme.colorScheme
    Row(
        modifier = Modifier
            .clip(RoundedCornerShape(50))
            .background(colors.surfaceContainer)
            .clickable(onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        Text(
            text = "${plan.name} · ${plan.workMinutes}/${plan.shortBreakMinutes}",
            style = MiuixTheme.textStyles.footnote2,
            color = colors.onSurfaceVariantSummary,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        Icon(
            imageVector = MiuixIcons.ChevronForward,
            contentDescription = stringResource(R.string.timer_plan_picker_title),
            modifier = Modifier.size(12.dp),
            tint = colors.onSurfaceVariantActions,
        )
    }
}

@Composable
private fun TimerPlanPickerDialog(
    plans: List<TimerPlan>,
    activePlanId: Long?,
    onSelectPlan: (TimerPlan) -> Unit,
    onManagePlans: () -> Unit,
    onDismiss: () -> Unit,
) {
    OverlayDialog(
        show = true,
        title = stringResource(R.string.timer_plan_picker_title),
        onDismissRequest = onDismiss,
    ) {
        Column(
            modifier = Modifier.fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            LazyColumn(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = 260.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                items(plans, key = { it.id }) { plan ->
                    TaskPickerRow(
                        title = plan.name,
                        trailingText = "${plan.workMinutes}/${plan.shortBreakMinutes}/${plan.longBreakMinutes}",
                        selected = plan.id == activePlanId,
                        onClick = { onSelectPlan(plan) },
                    )
                }
            }
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                TextButton(
                    text = stringResource(R.string.action_cancel),
                    onClick = onDismiss,
                    modifier = Modifier.weight(1f),
                )
                TextButton(
                    text = stringResource(R.string.timer_plan_manage_action),
                    onClick = onManagePlans,
                    modifier = Modifier.weight(1f),
                )
            }
        }
    }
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
            modifier = Modifier
                .weight(1f)
                .heightIn(min = 48.dp),
        )
        Button(
            onClick = onPrimaryAction,
            colors = ButtonDefaults.buttonColorsPrimary(),
            cornerRadius = HmcStyleTokens.CardCornerRadius,
            modifier = Modifier
                .weight(1.4f)
                .heightIn(min = 48.dp),
        ) {
            Text(
                text = primaryActionLabel(state),
                style = MiuixTheme.textStyles.button,
                color = MiuixTheme.colorScheme.onPrimary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        TextButton(
            text = stringResource(R.string.timer_action_skip),
            onClick = viewModel::skip,
            cornerRadius = HmcStyleTokens.CardCornerRadius,
            modifier = Modifier
                .weight(1f)
                .heightIn(min = 48.dp),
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
    val fontScale = LocalDensity.current.fontScale.coerceAtLeast(1f)

    // 按圆环直径与系统字体缩放同步限幅，避免 1.3x / 1.5x 大字体下倒计时数字溢出圆环边界。
    val baseFontSize = (64f * ringSize.value / 300f).coerceIn(32f, 64f)
    val timeFontSize = (baseFontSize / fontScale).coerceIn(24f, baseFontSize)

    val remainingSeconds = ceil(state.remainingMillis / 1000.0).toLong().coerceAtLeast(0L)
    val ringDescription = stringResource(
        R.string.timer_ring_content_description,
        stringResource(state.phase.labelRes),
        (remainingSeconds / 60).toInt(),
        (remainingSeconds % 60).toInt(),
        statusLabel(state),
    )

    Box(
        modifier = modifier.semantics(mergeDescendants = true) {
            contentDescription = ringDescription
        },
        contentAlignment = Alignment.Center,
    ) {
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
