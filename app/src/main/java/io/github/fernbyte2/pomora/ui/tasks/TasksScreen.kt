package io.github.fernbyte2.pomora.ui.tasks

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import io.github.fernbyte2.pomora.R
import io.github.fernbyte2.pomora.data.model.Task
import io.github.fernbyte2.pomora.data.repository.TaskRepository
import io.github.fernbyte2.pomora.ui.util.PageScaffold
import io.github.fernbyte2.pomora.ui.util.firstCard
import io.github.fernbyte2.pomora.ui.util.nextCard
import top.yukonga.miuix.kmp.basic.Button
import top.yukonga.miuix.kmp.basic.ButtonDefaults
import top.yukonga.miuix.kmp.basic.Card
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.basic.IconButton
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.basic.TextButton
import top.yukonga.miuix.kmp.basic.TextField
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.icon.extended.ChevronForward
import top.yukonga.miuix.kmp.icon.extended.Delete
import top.yukonga.miuix.kmp.icon.extended.Edit
import top.yukonga.miuix.kmp.overlay.OverlayDialog
import top.yukonga.miuix.kmp.theme.MiuixTheme

@Composable
fun TasksScreen(viewModel: TasksViewModel = viewModel()) {
    val tasks by viewModel.tasks.collectAsStateWithLifecycle()
    val archivedTasks by viewModel.archivedTasks.collectAsStateWithLifecycle()
    val selectedTaskId by viewModel.selectedTaskId.collectAsStateWithLifecycle()
    val dialog by viewModel.dialog.collectAsStateWithLifecycle()
    var archivedExpanded by rememberSaveable { mutableStateOf(false) }

    PageScaffold(
        title = stringResource(R.string.tasks_title),
        actions = {
            TextButton(
                text = stringResource(R.string.tasks_action_new),
                onClick = viewModel::openCreate,
            )
        },
    ) {
        if (tasks.isEmpty() && archivedTasks.isEmpty()) {
            item(key = "empty") {
                Box(
                    modifier = Modifier.fillParentMaxSize(),
                    contentAlignment = Alignment.Center,
                ) {
                    EmptyTasks(onCreate = viewModel::openCreate)
                }
            }
        } else {
            if (tasks.isEmpty()) {
                item(key = "empty_active") {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 24.dp, vertical = 48.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        EmptyTasks(onCreate = viewModel::openCreate)
                    }
                }
            } else {
                itemsIndexed(tasks, key = { _, task -> task.id }) { index, task ->
                    TaskCard(
                        task = task,
                        selected = task.id == selectedTaskId,
                        modifier = if (index == 0) Modifier.firstCard() else Modifier.nextCard(),
                        onSelect = { viewModel.toggleSelection(task) },
                        onEdit = { viewModel.openEdit(task) },
                        onDelete = { viewModel.requestDelete(task) },
                    )
                }
            }

            if (archivedTasks.isNotEmpty()) {
                item(key = "archived_header") {
                    ArchivedSectionHeader(
                        count = archivedTasks.size,
                        expanded = archivedExpanded,
                        onToggle = { archivedExpanded = !archivedExpanded },
                    )
                }
                if (archivedExpanded) {
                    items(archivedTasks, key = { task -> "archived_${task.id}" }) { task ->
                        ArchivedTaskCard(
                            task = task,
                            modifier = Modifier.nextCard(),
                            onRestore = { viewModel.unarchive(task) },
                            onDelete = { viewModel.requestDelete(task) },
                        )
                    }
                }
            }
        }
    }

    when (val current = dialog) {
        is TaskDialog.Editor -> TaskEditorDialog(
            task = current.task,
            onDismiss = viewModel::dismissDialog,
            onSave = { title, description, target ->
                viewModel.save(current.task, title, description, target)
            },
            onArchive = current.task?.takeIf { !it.isArchived }?.let { task ->
                { viewModel.archive(task) }
            },
        )

        is TaskDialog.DeleteConfirm -> TaskDeleteDialog(
            task = current.task,
            onDismiss = viewModel::dismissDialog,
            onConfirm = viewModel::confirmDelete,
        )

        null -> Unit
    }
}

@Composable
private fun TaskCard(
    task: Task,
    selected: Boolean,
    onSelect: () -> Unit,
    onEdit: () -> Unit,
    onDelete: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = MiuixTheme.colorScheme
    val reachedGoal = task.targetPomodoros > 0 && task.completedPomodoros >= task.targetPomodoros
    val countText = if (task.targetPomodoros > 0) {
        "${task.completedPomodoros}/${task.targetPomodoros}"
    } else {
        "${task.completedPomodoros}"
    }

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
                Text(
                    text = task.title,
                    style = MiuixTheme.textStyles.headline2,
                    color = colors.onSurfaceContainer,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                if (task.description.isNotBlank()) {
                    Spacer(Modifier.height(2.dp))
                    Text(
                        text = task.description,
                        style = MiuixTheme.textStyles.body2,
                        color = colors.onSurfaceVariantSummary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }

            if (selected) {
                Spacer(Modifier.size(8.dp))
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(50))
                        .background(colors.primary.copy(alpha = 0.12f))
                        .padding(horizontal = 10.dp, vertical = 4.dp),
                ) {
                    Text(
                        text = stringResource(R.string.tasks_current_badge),
                        style = MiuixTheme.textStyles.footnote1,
                        color = colors.primary,
                        maxLines = 1,
                    )
                }
            }

            Spacer(Modifier.size(8.dp))
            Text(
                text = countText,
                style = MiuixTheme.textStyles.headline2,
                color = if (reachedGoal) colors.primary else colors.onSurfaceContainerVariant,
                maxLines = 1,
            )
            Spacer(Modifier.size(4.dp))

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

@Composable
private fun ArchivedSectionHeader(
    count: Int,
    expanded: Boolean,
    onToggle: () -> Unit,
) {
    val colors = MiuixTheme.colorScheme
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = 12.dp, start = 16.dp, end = 16.dp)
            .heightIn(min = 48.dp)
            .clip(RoundedCornerShape(12.dp))
            .clickable(onClick = onToggle)
            .padding(horizontal = 12.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = stringResource(R.string.tasks_archived_header, count),
            style = MiuixTheme.textStyles.footnote1,
            color = colors.onSurfaceVariantSummary,
            modifier = Modifier.weight(1f),
        )
        Text(
            text = if (expanded) {
                stringResource(R.string.tasks_archived_collapse)
            } else {
                stringResource(R.string.tasks_archived_expand)
            },
            style = MiuixTheme.textStyles.footnote1,
            color = colors.onSurfaceVariantSummary,
        )
        Spacer(Modifier.size(4.dp))
        Icon(
            imageVector = MiuixIcons.ChevronForward,
            contentDescription = null,
            modifier = Modifier
                .size(16.dp)
                .graphicsLayer { rotationZ = if (expanded) 90f else 0f },
            tint = colors.onSurfaceVariantActions,
        )
    }
}

@Composable
private fun ArchivedTaskCard(
    task: Task,
    onRestore: () -> Unit,
    onDelete: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = MiuixTheme.colorScheme
    val countText = if (task.targetPomodoros > 0) {
        "${task.completedPomodoros}/${task.targetPomodoros}"
    } else {
        "${task.completedPomodoros}"
    }

    Card(
        modifier = modifier.fillMaxWidth(),
        insideMargin = PaddingValues(horizontal = 20.dp, vertical = 12.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = task.title,
                    style = MiuixTheme.textStyles.main,
                    color = colors.onSurfaceVariantSummary,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                if (task.description.isNotBlank()) {
                    Spacer(Modifier.height(2.dp))
                    Text(
                        text = task.description,
                        style = MiuixTheme.textStyles.footnote1,
                        color = colors.onSurfaceVariantSummary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
            Spacer(Modifier.size(8.dp))
            Text(
                text = countText,
                style = MiuixTheme.textStyles.main,
                color = colors.onSurfaceVariantSummary,
                maxLines = 1,
            )
            Spacer(Modifier.size(8.dp))
            TextButton(
                text = stringResource(R.string.tasks_action_unarchive),
                onClick = onRestore,
                modifier = Modifier.heightIn(min = 48.dp),
            )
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

@Composable
private fun EmptyTasks(onCreate: () -> Unit) {
    Column(
        modifier = Modifier.padding(horizontal = 24.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(
            text = stringResource(R.string.tasks_empty_title),
            style = MiuixTheme.textStyles.title2,
            color = MiuixTheme.colorScheme.onBackground,
        )
        Spacer(Modifier.height(8.dp))
        Text(
            text = stringResource(R.string.tasks_empty_subtitle),
            style = MiuixTheme.textStyles.body2,
            color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
            textAlign = TextAlign.Center,
        )
        Spacer(Modifier.height(20.dp))
        Button(
            onClick = onCreate,
            colors = ButtonDefaults.buttonColorsPrimary(),
        ) {
            Text(
                text = stringResource(R.string.tasks_create_button),
                style = MiuixTheme.textStyles.button,
                color = MiuixTheme.colorScheme.onPrimary,
            )
        }
    }
}

@Composable
private fun TaskEditorDialog(
    task: Task?,
    onDismiss: () -> Unit,
    onSave: (title: String, description: String, targetPomodoros: Int) -> Unit,
    onArchive: (() -> Unit)? = null,
) {
    var title by rememberSaveable { mutableStateOf(task?.title.orEmpty()) }
    var description by rememberSaveable { mutableStateOf(task?.description.orEmpty()) }
    var targetPomodoros by rememberSaveable { mutableIntStateOf(task?.targetPomodoros ?: 0) }
    val colors = MiuixTheme.colorScheme

    OverlayDialog(
        show = true,
        title = if (task == null) {
            stringResource(R.string.tasks_dialog_new_title)
        } else {
            stringResource(R.string.tasks_dialog_edit_title)
        },
        onDismissRequest = onDismiss,
    ) {
        Column(
            modifier = Modifier.fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            TextField(
                value = title,
                onValueChange = { title = it },
                label = stringResource(R.string.tasks_field_title),
                useLabelAsPlaceholder = true,
                singleLine = true,
                modifier = Modifier.fillMaxWidth(),
            )
            TextField(
                value = description,
                onValueChange = { description = it },
                label = stringResource(R.string.tasks_field_description),
                useLabelAsPlaceholder = true,
                minLines = 2,
                maxLines = 4,
                modifier = Modifier.fillMaxWidth(),
            )

            // 预计番茄数步进器（0 = 不设目标，范围 0..99）
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(12.dp))
                    .background(colors.surfaceContainerHigh)
                    .padding(horizontal = 14.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = stringResource(R.string.tasks_field_target_pomodoros),
                        style = MiuixTheme.textStyles.main,
                        color = colors.onSurfaceContainer,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        text = if (targetPomodoros == 0) {
                            stringResource(R.string.tasks_target_none)
                        } else {
                            stringResource(R.string.tasks_target_value, targetPomodoros)
                        },
                        style = MiuixTheme.textStyles.footnote1,
                        color = colors.onSurfaceVariantSummary,
                        maxLines = 1,
                    )
                }
                TextButton(
                    text = "−",
                    onClick = { if (targetPomodoros > 0) targetPomodoros-- },
                    enabled = targetPomodoros > 0,
                    modifier = Modifier
                        .widthIn(min = 48.dp)
                        .heightIn(min = 48.dp),
                )
                TextButton(
                    text = "+",
                    onClick = {
                        if (targetPomodoros < TaskRepository.MAX_TARGET_POMODOROS) {
                            targetPomodoros++
                        }
                    },
                    enabled = targetPomodoros < TaskRepository.MAX_TARGET_POMODOROS,
                    modifier = Modifier
                        .widthIn(min = 48.dp)
                        .heightIn(min = 48.dp),
                )
            }

            if (onArchive != null) {
                TextButton(
                    text = stringResource(R.string.tasks_action_archive),
                    onClick = onArchive,
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 48.dp),
                )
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
                Button(
                    onClick = { onSave(title, description, targetPomodoros) },
                    enabled = title.isNotBlank(),
                    colors = ButtonDefaults.buttonColorsPrimary(),
                    modifier = Modifier.weight(1f),
                ) {
                    Text(
                        text = stringResource(R.string.action_save),
                        style = MiuixTheme.textStyles.button,
                        color = if (title.isNotBlank()) {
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
private fun TaskDeleteDialog(
    task: Task,
    onDismiss: () -> Unit,
    onConfirm: () -> Unit,
) {
    OverlayDialog(
        show = true,
        title = stringResource(R.string.tasks_delete_title),
        summary = stringResource(R.string.tasks_delete_summary, task.title),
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
