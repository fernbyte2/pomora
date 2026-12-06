package io.github.fernbyte2.pomora.ui.tasks

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import io.github.fernbyte2.pomora.PomoraApplication
import io.github.fernbyte2.pomora.data.model.Task
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

/** 任务页的弹窗状态。 */
sealed interface TaskDialog {
    data class Editor(val task: Task?) : TaskDialog
    data class DeleteConfirm(val task: Task) : TaskDialog
}

class TasksViewModel(application: Application) : AndroidViewModel(application) {

    private val app = application as PomoraApplication
    private val repository by lazy { app.taskRepository }
    private val controller = app.timerController

    val tasks: StateFlow<List<Task>> = flow {
        emitAll(repository.observeAll())
    }
        .flowOn(Dispatchers.IO)
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5_000),
            initialValue = emptyList()
        )

    /** 当前计时关联的任务 id。 */
    val selectedTaskId: StateFlow<Long?> = controller.currentTaskId

    private val _dialog = MutableStateFlow<TaskDialog?>(null)
    val dialog: StateFlow<TaskDialog?> = _dialog.asStateFlow()

    fun openCreate() {
        _dialog.value = TaskDialog.Editor(task = null)
    }

    fun openEdit(task: Task) {
        _dialog.value = TaskDialog.Editor(task = task)
    }

    fun requestDelete(task: Task) {
        _dialog.value = TaskDialog.DeleteConfirm(task = task)
    }

    fun dismissDialog() {
        _dialog.value = null
    }

    fun save(task: Task?, title: String, description: String) {
        val trimmedTitle = title.trim()
        if (trimmedTitle.isEmpty()) return
        val trimmedDescription = description.trim()
        viewModelScope.launch {
            if (task == null) {
                repository.create(trimmedTitle, trimmedDescription)
            } else {
                repository.update(task.copy(title = trimmedTitle, description = trimmedDescription))
                if (controller.currentTaskId.value == task.id) {
                    controller.attachTask(task.id, trimmedTitle)
                }
            }
            _dialog.value = null
        }
    }

    fun confirmDelete() {
        val task = (_dialog.value as? TaskDialog.DeleteConfirm)?.task ?: return
        viewModelScope.launch {
            repository.delete(task)
            if (controller.currentTaskId.value == task.id) {
                controller.attachTask(null, null)
            }
            _dialog.value = null
        }
    }

    /** 点任务卡片切换「当前计时任务」。 */
    fun toggleSelection(task: Task) {
        if (controller.currentTaskId.value == task.id) {
            controller.attachTask(null, null)
        } else {
            controller.attachTask(task.id, task.title)
        }
    }
}
