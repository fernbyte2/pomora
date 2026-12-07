package io.github.fernbyte2.pomora.timer

import io.github.fernbyte2.pomora.util.TimerPhase
import io.github.fernbyte2.pomora.util.TimerStatus
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class TimerControllerLogicTest {

    @Test
    fun notificationCompletedPhase_usesFinishedWorkPhaseRatherThanNextBreakPhase() {
        val state = TimerUiState(
            phase = TimerPhase.SHORT_BREAK,
            status = TimerStatus.IDLE,
            alarmRinging = true,
            completedPhase = TimerPhase.WORK,
        )

        assertEquals(TimerPhase.WORK, TimerController.resolveNotificationCompletedPhase(state))
    }

    @Test
    fun notificationCompletedPhase_fallsBackToCurrentPhaseWhenUnset() {
        val state = TimerUiState(
            phase = TimerPhase.WORK,
            status = TimerStatus.RUNNING,
            alarmRinging = false,
            completedPhase = null,
        )

        assertEquals(TimerPhase.WORK, TimerController.resolveNotificationCompletedPhase(state))
    }

    @Test
    fun resetUndoBuffer_undoDiscardsPendingAbandonAndPreventsGhostCancelledSession() {
        val buffer = ResetUndoBuffer()
        val abandon = PendingAbandon(taskId = 7L, startedAt = 1_000L, elapsedMillis = 120_000L)
        val snapshot = ResetSnapshot(
            phase = TimerPhase.WORK,
            status = TimerStatus.RUNNING,
            remainingMillis = 1_380_000L,
            pendingAbandon = abandon,
        )

        assertNull(buffer.capture(snapshot))
        assertEquals(snapshot, buffer.undo())
        // 撤销后再触发 commit（例如 Snackbar 关闭或下一次操作）不应再落库。
        assertNull(buffer.commit())
    }

    @Test
    fun resetUndoBuffer_commitReturnsPendingAbandonOnce() {
        val buffer = ResetUndoBuffer()
        val abandon = PendingAbandon(taskId = 3L, startedAt = 5_000L, elapsedMillis = 180_000L)
        val snapshot = ResetSnapshot(
            phase = TimerPhase.WORK,
            status = TimerStatus.PAUSED,
            remainingMillis = 1_320_000L,
            pendingAbandon = abandon,
        )

        assertNull(buffer.capture(snapshot))
        assertEquals(abandon, buffer.commit())
        assertNull(buffer.commit())
        assertNull(buffer.undo())
    }

    @Test
    fun resetUndoBuffer_secondCaptureFlushesPreviousPendingAbandon() {
        val buffer = ResetUndoBuffer()
        val firstAbandon = PendingAbandon(taskId = 1L, startedAt = 1_000L, elapsedMillis = 90_000L)
        val secondAbandon = PendingAbandon(taskId = 2L, startedAt = 2_000L, elapsedMillis = 120_000L)

        assertNull(
            buffer.capture(
                ResetSnapshot(TimerPhase.WORK, TimerStatus.RUNNING, 1_000_000L, firstAbandon)
            )
        )
        val flushed = buffer.capture(
            ResetSnapshot(TimerPhase.WORK, TimerStatus.RUNNING, 900_000L, secondAbandon)
        )
        assertEquals(firstAbandon, flushed)
        assertEquals(secondAbandon, buffer.commit())
    }
}
