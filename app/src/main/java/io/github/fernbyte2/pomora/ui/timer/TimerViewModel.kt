package io.github.fernbyte2.pomora.ui.timer

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import io.github.fernbyte2.pomora.PomoraApplication
import io.github.fernbyte2.pomora.data.model.Task
import io.github.fernbyte2.pomora.data.model.TimerPlan
import io.github.fernbyte2.pomora.timer.TimerUiState
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** 计时页 ViewModel：只做 UI 与 TimerController 之间的转发，计时状态在 Application 作用域。 */
class TimerViewModel(application: Application) : AndroidViewModel(application) {

    private val app = application as PomoraApplication
    private val controller = app.timerController
    private val taskRepository by lazy { app.taskRepository }

    val uiState: StateFlow<TimerUiState> = controller.state

    /** 「自动开始下一阶段」开关，计时页在闹钟响时的按钮文案要读它。 */
    val autoStartNext: StateFlow<Boolean> = app.autoStartNext

    /** 「计时期间保持屏幕常亮」开关。 */
    val keepScreenOn: StateFlow<Boolean> = app.keepScreenOn

    /** 全部计时方案列表。 */
    val timerPlans: StateFlow<List<TimerPlan>> = app.timerPlans

    /** 当前激活的计时方案。 */
    val activeTimerPlan: StateFlow<TimerPlan?> = app.activeTimerPlan

    /** 未归档任务列表，供计时页任务选择弹窗使用（在 IO 线程惰性订阅 Room，不拖慢首帧）。 */
    val tasks: StateFlow<List<Task>> = flow {
        emitAll(taskRepository.observeActive())
    }
        .flowOn(Dispatchers.IO)
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5_000),
            initialValue = emptyList(),
        )

    /** 当前计时关联的任务 id；未关联为 null。 */
    val selectedTaskId: StateFlow<Long?> = controller.currentTaskId

    fun onPrimaryAction() = controller.toggle()

    /** 按停闹钟，并按设置决定要不要立刻开始下一阶段。 */
    fun dismissAlarm() = controller.dismissAlarm()

    /** 返回是否真的重置了（空闲态下重置是空操作，不弹撤销提示）。 */
    fun reset(): Boolean = controller.reset()

    fun undoReset(): Boolean = controller.undoReset()

    /** 重置撤销提示关闭且未被撤销时，把暂存的放弃记录正式落库。 */
    fun commitResetAbandon() = controller.commitResetAbandon()

    fun skip() = controller.skip()

    /** 切换计时方案；返回 `true` 表示当前处于计时/暂停/响铃态，将在下一阶段生效。 */
    fun selectTimerPlan(plan: TimerPlan): Boolean {
        val deferred = app.isTimerBusyForRestore()
        app.selectTimerPlan(plan)
        return deferred
    }

    /** 切换或取消当前关联任务，立即同步任务卡片与通知栏。 */
    fun selectTask(task: Task?) {
        controller.attachTask(task?.id, task?.title)
    }

    /** 在计时页快速新建任务，并立即设为当前计时任务。 */
    fun createAndSelectTask(title: String) {
        val trimmed = title.trim()
        if (trimmed.isEmpty()) return
        viewModelScope.launch {
            val id = withContext(Dispatchers.IO) {
                taskRepository.create(trimmed)
            }
            controller.attachTask(id, trimmed)
        }
    }
}
