package io.github.fernbyte2.pomora.ui.timer

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import io.github.fernbyte2.pomora.PomoraApplication
import io.github.fernbyte2.pomora.timer.TimerUiState
import kotlinx.coroutines.flow.StateFlow

/** 计时页 ViewModel：只做 UI 与 TimerController 之间的转发，计时状态在 Application 作用域。 */
class TimerViewModel(application: Application) : AndroidViewModel(application) {

    private val app = application as PomoraApplication
    private val controller = app.timerController

    val uiState: StateFlow<TimerUiState> = controller.state

    /** 「自动开始下一阶段」开关，计时页在闹钟响时的按钮文案要读它。 */
    val autoStartNext: StateFlow<Boolean> = app.autoStartNext

    fun onPrimaryAction() = controller.toggle()

    /** 按停闹钟，并按设置决定要不要立刻开始下一阶段。 */
    fun dismissAlarm() = controller.dismissAlarm()

    /** 返回是否真的重置了（空闲态下重置是空操作，不弹撤销提示）。 */
    fun reset(): Boolean = controller.reset()

    fun undoReset(): Boolean = controller.undoReset()

    /** 重置撤销提示关闭且未被撤销时，把暂存的放弃记录正式落库。 */
    fun commitResetAbandon() = controller.commitResetAbandon()

    fun skip() = controller.skip()
}
