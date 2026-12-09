package io.github.fernbyte2.pomora.service

import android.app.NotificationManager
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 进程恢复时勿扰所有权的认领判定。
 *
 * 背景：进程被强杀后新进程的内存标记 `appliedByUs` 恒为 false，而系统可能还停在
 * 上次专注时切好的「仅优先」。若恢复时不认领，`setEnabled(true)` 会被
 * 「系统已处于勿扰 → 不接管」的守卫挡掉，这一轮专注结束后 `restoreIfApplied`
 * 也因标记为 false 而空操作，手机就永久卡在「仅优先」了。
 */
class DndControllerRecoveryTest {

    @Test
    fun adoptsOwnership_whenSystemStillInPriorityFilter() {
        assertTrue(
            DndController.adoptsOnRecovery(NotificationManager.INTERRUPTION_FILTER_PRIORITY)
        )
    }

    @Test
    fun doesNotAdopt_whenSystemIsNormal() {
        assertFalse(
            DndController.adoptsOnRecovery(NotificationManager.INTERRUPTION_FILTER_ALL)
        )
    }

    @Test
    fun doesNotAdopt_whenUserChangedToTotalSilence() {
        // 用户自己改成「完全静音」（INTERRUPTION_FILTER_NONE）：我们没切过这一档，
        // 不能替用户关掉。
        assertFalse(
            DndController.adoptsOnRecovery(NotificationManager.INTERRUPTION_FILTER_NONE)
        )
    }

    @Test
    fun doesNotAdopt_whenFilterUnknown() {
        assertFalse(
            DndController.adoptsOnRecovery(NotificationManager.INTERRUPTION_FILTER_UNKNOWN)
        )
    }

    @Test
    fun doesNotAdopt_onAlarmsFilter() {
        assertFalse(
            DndController.adoptsOnRecovery(NotificationManager.INTERRUPTION_FILTER_ALARMS)
        )
    }
}
