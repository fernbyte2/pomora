package io.github.fernbyte2.pomora.ui.settings

import android.widget.Toast
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.fernbyte2.pomora.PomoraApplication
import io.github.fernbyte2.pomora.R
import io.github.fernbyte2.pomora.data.model.TimerPlan
import io.github.fernbyte2.pomora.settings.AppSettings
import io.github.fernbyte2.pomora.ui.util.PageScaffold
import io.github.fernbyte2.pomora.ui.util.firstCard
import io.github.fernbyte2.pomora.ui.util.nextCard
import top.yukonga.miuix.kmp.basic.Button
import top.yukonga.miuix.kmp.basic.ButtonDefaults
import top.yukonga.miuix.kmp.basic.Card
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.basic.IconButton
import top.yukonga.miuix.kmp.basic.SmallTitle
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.basic.TextButton
import top.yukonga.miuix.kmp.basic.TextField
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.icon.extended.Delete
import top.yukonga.miuix.kmp.icon.extended.Edit
import top.yukonga.miuix.kmp.overlay.OverlayDialog
import top.yukonga.miuix.kmp.theme.MiuixTheme

private data class PlanTemplate(
    val nameRes: Int,
    val workMinutes: Int,
    val shortBreakMinutes: Int,
    val longBreakMinutes: Int,
    val longBreakInterval: Int,
)

private val RecommendedPlanTemplates = listOf(
    PlanTemplate(R.string.timer_plan_default_name, 25, 5, 15, 4),
    PlanTemplate(R.string.timer_plan_template_deep_work, 50, 10, 25, 3),
    PlanTemplate(R.string.timer_plan_template_light, 15, 3, 10, 4),
    PlanTemplate(R.string.timer_plan_template_sprint, 45, 15, 30, 2),
)

private sealed interface PlanDialog {
    data class Editor(val plan: TimerPlan?) : PlanDialog
    data class DeleteConfirm(val plan: TimerPlan) : PlanDialog
}

/**
 * 计时方案管理页（设置 → 计时 → 计时方案）。
 *
 * 支持切换、新建、编辑、删除自定义方案及一键从推荐模板添加；
 * 至少保留 1 套方案，运行中切换方案仅在下一阶段生效。
 */
@Composable
fun TimerPlansScreen(onBack: () -> Unit) {
    val context = LocalContext.current
    val resources = LocalResources.current
    val app = context.applicationContext as PomoraApplication
    val plans by app.timerPlans.collectAsStateWithLifecycle()
    val activePlanId by app.activePlanId.collectAsStateWithLifecycle()
    var dialog by remember { mutableStateOf<PlanDialog?>(null) }

    val selectPlan: (TimerPlan) -> Unit = { plan ->
        val busy = app.isTimerBusyForRestore()
        app.selectTimerPlan(plan)
        if (busy) {
            Toast.makeText(
                context,
                resources.getString(R.string.timer_plan_next_phase_notice),
                Toast.LENGTH_SHORT,
            ).show()
        }
    }

    PageScaffold(
        title = stringResource(R.string.timer_plans_title),
        onBack = onBack,
        actions = {
            TextButton(
                text = stringResource(R.string.tasks_action_new),
                onClick = { dialog = PlanDialog.Editor(plan = null) },
            )
        },
    ) {
        item(key = "section_saved") {
            SmallTitle(stringResource(R.string.timer_plans_section_saved))
        }

        itemsIndexed(plans, key = { _, plan -> plan.id }) { index, plan ->
            TimerPlanCard(
                plan = plan,
                selected = plan.id == activePlanId,
                canDelete = plans.size > 1,
                modifier = if (index == 0) Modifier.firstCard() else Modifier.nextCard(),
                onSelect = { selectPlan(plan) },
                onEdit = { dialog = PlanDialog.Editor(plan = plan) },
                onDelete = { dialog = PlanDialog.DeleteConfirm(plan = plan) },
            )
        }

        item(key = "section_templates") {
            SmallTitle(stringResource(R.string.timer_plans_section_templates))
            Card(modifier = Modifier.nextCard().fillMaxWidth()) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    RecommendedPlanTemplates.forEach { template ->
                        val templateName = stringResource(template.nameRes)
                        TemplateRow(
                            name = templateName,
                            summary = stringResource(
                                R.string.timer_plan_summary_format,
                                template.workMinutes,
                                template.shortBreakMinutes,
                                template.longBreakMinutes,
                                template.longBreakInterval,
                            ),
                            onAdd = {
                                app.createTimerPlan(
                                    name = templateName,
                                    workMinutes = template.workMinutes,
                                    shortBreakMinutes = template.shortBreakMinutes,
                                    longBreakMinutes = template.longBreakMinutes,
                                    longBreakInterval = template.longBreakInterval,
                                )
                                Toast.makeText(
                                    context,
                                    resources.getString(R.string.timer_plan_added_toast, templateName),
                                    Toast.LENGTH_SHORT,
                                ).show()
                            },
                        )
                    }
                }
            }
        }
    }

    when (val current = dialog) {
        is PlanDialog.Editor -> TimerPlanEditorDialog(
            plan = current.plan,
            onDismiss = { dialog = null },
            onSave = { name, work, shortBreak, longBreak, interval ->
                val editing = current.plan
                if (editing == null) {
                    app.createTimerPlan(
                        name = name,
                        workMinutes = work,
                        shortBreakMinutes = shortBreak,
                        longBreakMinutes = longBreak,
                        longBreakInterval = interval,
                        selectAfterCreate = false,
                    )
                } else {
                    val busy = app.isTimerBusyForRestore() && editing.id == activePlanId
                    app.updateTimerPlan(
                        editing.copy(
                            name = name,
                            workMinutes = work,
                            shortBreakMinutes = shortBreak,
                            longBreakMinutes = longBreak,
                            longBreakInterval = interval,
                        )
                    )
                    if (busy) {
                        Toast.makeText(
                            context,
                            resources.getString(R.string.timer_plan_next_phase_notice),
                            Toast.LENGTH_SHORT,
                        ).show()
                    }
                }
                dialog = null
            },
        )

        is PlanDialog.DeleteConfirm -> TimerPlanDeleteDialog(
            plan = current.plan,
            onDismiss = { dialog = null },
            onConfirm = {
                app.deleteTimerPlan(current.plan.id)
                dialog = null
            },
        )

        null -> Unit
    }
}

@Composable
private fun TimerPlanCard(
    plan: TimerPlan,
    selected: Boolean,
    canDelete: Boolean,
    onSelect: () -> Unit,
    onEdit: () -> Unit,
    onDelete: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = MiuixTheme.colorScheme
    Card(
        modifier = modifier.fillMaxWidth(),
        insideMargin = PaddingValues(horizontal = 20.dp, vertical = 14.dp),
        onClick = onSelect,
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Text(
                        text = plan.name,
                        style = MiuixTheme.textStyles.headline2,
                        color = if (selected) colors.primary else colors.onSurfaceContainer,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f, fill = false),
                    )
                    if (selected) {
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(50))
                                .background(colors.primary.copy(alpha = 0.12f))
                                .padding(horizontal = 8.dp, vertical = 2.dp),
                        ) {
                            Text(
                                text = stringResource(R.string.tasks_current_badge),
                                style = MiuixTheme.textStyles.footnote2,
                                color = colors.primary,
                                maxLines = 1,
                            )
                        }
                    }
                }
                Spacer(Modifier.height(4.dp))
                Text(
                    text = stringResource(
                        R.string.timer_plan_summary_format,
                        plan.workMinutes,
                        plan.shortBreakMinutes,
                        plan.longBreakMinutes,
                        plan.longBreakInterval,
                    ),
                    style = MiuixTheme.textStyles.footnote1,
                    color = colors.onSurfaceVariantSummary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }

            IconButton(
                onClick = onEdit,
                modifier = Modifier.size(48.dp),
            ) {
                Icon(
                    imageVector = MiuixIcons.Edit,
                    contentDescription = stringResource(R.string.tasks_action_edit),
                    modifier = Modifier.size(18.dp),
                    tint = colors.onSurfaceVariantActions,
                )
            }

            if (canDelete) {
                IconButton(
                    onClick = onDelete,
                    modifier = Modifier.size(48.dp),
                ) {
                    Icon(
                        imageVector = MiuixIcons.Delete,
                        contentDescription = stringResource(R.string.action_delete),
                        modifier = Modifier.size(18.dp),
                        tint = colors.onSurfaceVariantActions,
                    )
                }
            }
        }
    }
}

@Composable
private fun TemplateRow(
    name: String,
    summary: String,
    onAdd: () -> Unit,
) {
    val colors = MiuixTheme.colorScheme
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .background(colors.surfaceContainerHigh)
            .padding(start = 14.dp, end = 8.dp, top = 8.dp, bottom = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = name,
                style = MiuixTheme.textStyles.main,
                color = colors.onSurfaceContainer,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                text = summary,
                style = MiuixTheme.textStyles.footnote2,
                color = colors.onSurfaceVariantSummary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        TextButton(
            text = stringResource(R.string.timer_plan_add_template),
            onClick = onAdd,
            modifier = Modifier.heightIn(min = 48.dp),
        )
    }
}

@Composable
private fun TimerPlanEditorDialog(
    plan: TimerPlan?,
    onDismiss: () -> Unit,
    onSave: (name: String, work: Int, shortBreak: Int, longBreak: Int, interval: Int) -> Unit,
) {
    var name by rememberSaveable { mutableStateOf(plan?.name.orEmpty()) }
    var workMinutes by rememberSaveable {
        mutableIntStateOf(plan?.workMinutes ?: AppSettings.DEFAULT_WORK_MINUTES)
    }
    var shortBreakMinutes by rememberSaveable {
        mutableIntStateOf(plan?.shortBreakMinutes ?: AppSettings.DEFAULT_SHORT_BREAK_MINUTES)
    }
    var longBreakMinutes by rememberSaveable {
        mutableIntStateOf(plan?.longBreakMinutes ?: AppSettings.DEFAULT_LONG_BREAK_MINUTES)
    }
    var longBreakInterval by rememberSaveable {
        mutableIntStateOf(plan?.longBreakInterval ?: AppSettings.DEFAULT_LONG_BREAK_INTERVAL)
    }
    val colors = MiuixTheme.colorScheme

    OverlayDialog(
        show = true,
        title = if (plan == null) {
            stringResource(R.string.timer_plan_dialog_new_title)
        } else {
            stringResource(R.string.timer_plan_dialog_edit_title)
        },
        onDismissRequest = onDismiss,
    ) {
        Column(
            modifier = Modifier.fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            TextField(
                value = name,
                onValueChange = { name = it },
                label = stringResource(R.string.timer_plan_field_name),
                useLabelAsPlaceholder = true,
                singleLine = true,
                modifier = Modifier.fillMaxWidth(),
            )

            PlanStepperRow(
                label = stringResource(R.string.timer_settings_focus_duration),
                valueText = stringResource(R.string.duration_minutes, workMinutes),
                canDecrease = workMinutes > AppSettings.MIN_WORK_MINUTES,
                canIncrease = workMinutes < AppSettings.MAX_WORK_MINUTES,
                onDecrease = { workMinutes = (workMinutes - 5).coerceAtLeast(AppSettings.MIN_WORK_MINUTES) },
                onIncrease = { workMinutes = (workMinutes + 5).coerceAtMost(AppSettings.MAX_WORK_MINUTES) },
            )
            PlanStepperRow(
                label = stringResource(R.string.timer_settings_short_break_duration),
                valueText = stringResource(R.string.duration_minutes, shortBreakMinutes),
                canDecrease = shortBreakMinutes > AppSettings.MIN_SHORT_BREAK_MINUTES,
                canIncrease = shortBreakMinutes < AppSettings.MAX_SHORT_BREAK_MINUTES,
                onDecrease = { shortBreakMinutes = (shortBreakMinutes - 1).coerceAtLeast(AppSettings.MIN_SHORT_BREAK_MINUTES) },
                onIncrease = { shortBreakMinutes = (shortBreakMinutes + 1).coerceAtMost(AppSettings.MAX_SHORT_BREAK_MINUTES) },
            )
            PlanStepperRow(
                label = stringResource(R.string.timer_settings_long_break_duration),
                valueText = stringResource(R.string.duration_minutes, longBreakMinutes),
                canDecrease = longBreakMinutes > AppSettings.MIN_LONG_BREAK_MINUTES,
                canIncrease = longBreakMinutes < AppSettings.MAX_LONG_BREAK_MINUTES,
                onDecrease = { longBreakMinutes = (longBreakMinutes - 5).coerceAtLeast(AppSettings.MIN_LONG_BREAK_MINUTES) },
                onIncrease = { longBreakMinutes = (longBreakMinutes + 5).coerceAtMost(AppSettings.MAX_LONG_BREAK_MINUTES) },
            )
            PlanStepperRow(
                label = stringResource(R.string.timer_settings_long_break_interval),
                valueText = pluralStringResource(
                    R.plurals.duration_pomodoros,
                    longBreakInterval,
                    longBreakInterval,
                ),
                canDecrease = longBreakInterval > AppSettings.MIN_LONG_BREAK_INTERVAL,
                canIncrease = longBreakInterval < AppSettings.MAX_LONG_BREAK_INTERVAL,
                onDecrease = { longBreakInterval = (longBreakInterval - 1).coerceAtLeast(AppSettings.MIN_LONG_BREAK_INTERVAL) },
                onIncrease = { longBreakInterval = (longBreakInterval + 1).coerceAtMost(AppSettings.MAX_LONG_BREAK_INTERVAL) },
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
                    onClick = {
                        onSave(
                            name,
                            workMinutes,
                            shortBreakMinutes,
                            longBreakMinutes,
                            longBreakInterval,
                        )
                    },
                    enabled = name.isNotBlank(),
                    colors = ButtonDefaults.buttonColorsPrimary(),
                    modifier = Modifier.weight(1f),
                ) {
                    Text(
                        text = stringResource(R.string.action_save),
                        style = MiuixTheme.textStyles.button,
                        color = if (name.isNotBlank()) {
                            colors.onPrimary
                        } else {
                            colors.disabledOnPrimaryButton
                        },
                    )
                }
            }
        }
    }
}

@Composable
private fun PlanStepperRow(
    label: String,
    valueText: String,
    canDecrease: Boolean,
    canIncrease: Boolean,
    onDecrease: () -> Unit,
    onIncrease: () -> Unit,
) {
    val colors = MiuixTheme.colorScheme
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .background(colors.surfaceContainerHigh)
            .padding(horizontal = 12.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = label,
                style = MiuixTheme.textStyles.body2,
                color = colors.onSurfaceContainer,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                text = valueText,
                style = MiuixTheme.textStyles.footnote2,
                color = colors.onSurfaceVariantSummary,
                maxLines = 1,
            )
        }
        TextButton(
            text = "−",
            onClick = onDecrease,
            enabled = canDecrease,
            modifier = Modifier
                .widthIn(min = 48.dp)
                .heightIn(min = 48.dp),
        )
        TextButton(
            text = "+",
            onClick = onIncrease,
            enabled = canIncrease,
            modifier = Modifier
                .widthIn(min = 48.dp)
                .heightIn(min = 48.dp),
        )
    }
}

@Composable
private fun TimerPlanDeleteDialog(
    plan: TimerPlan,
    onDismiss: () -> Unit,
    onConfirm: () -> Unit,
) {
    OverlayDialog(
        show = true,
        title = stringResource(R.string.timer_plan_delete_title),
        summary = stringResource(R.string.timer_plan_delete_summary, plan.name),
        onDismissRequest = onDismiss,
    ) {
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
                onClick = onConfirm,
                colors = ButtonDefaults.buttonColorsPrimary(),
                modifier = Modifier.weight(1f),
            ) {
                Text(
                    text = stringResource(R.string.action_delete),
                    style = MiuixTheme.textStyles.button,
                    color = MiuixTheme.colorScheme.onPrimary,
                )
            }
        }
    }
}
