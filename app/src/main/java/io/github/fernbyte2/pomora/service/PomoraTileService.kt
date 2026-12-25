package io.github.fernbyte2.pomora.service

import android.content.ComponentName
import android.content.Context
import android.os.Build
import android.service.quicksettings.Tile
import android.service.quicksettings.TileService
import io.github.fernbyte2.pomora.PomoraApplication
import io.github.fernbyte2.pomora.R
import io.github.fernbyte2.pomora.logger.Logger
import io.github.fernbyte2.pomora.timer.TimerUiState
import io.github.fernbyte2.pomora.util.TimerStatus
import io.github.fernbyte2.pomora.util.appLocalizedContext
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch

/**
 * 系统控制中心快捷设置磁贴（Quick Settings Tile）。
 *
 * - 展开控制中心（`onStartListening`）时订阅计时状态，实时展示当前阶段与剩余时间；
 * - 收起控制中心（`onStopListening`）立即取消订阅，后台零消耗；
 * - 点击磁贴一键开始 / 暂停 / 继续，响铃中则按停闹钟。
 */
class PomoraTileService : TileService() {

    private var listenScope: CoroutineScope? = null
    private var listenJob: Job? = null

    override fun onStartListening() {
        super.onStartListening()
        val app = application as? PomoraApplication ?: return
        render(app.timerController.state.value)
        listenJob?.cancel()
        listenScope?.cancel()
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
        listenScope = scope
        listenJob = scope.launch {
            app.timerController.state.collect { state ->
                render(state)
            }
        }
    }

    override fun onStopListening() {
        listenJob?.cancel()
        listenJob = null
        listenScope?.cancel()
        listenScope = null
        super.onStopListening()
    }

    override fun onClick() {
        super.onClick()
        val app = application as? PomoraApplication ?: return
        val controller = app.timerController
        Logger.i("Tile", "快捷磁贴被点击，当前状态=${controller.state.value.status} ringing=${controller.state.value.alarmRinging}")
        if (controller.state.value.alarmRinging) {
            controller.dismissAlarm()
        } else {
            controller.toggle()
        }
        render(controller.state.value)
    }

    private fun render(state: TimerUiState) {
        val tile = qsTile ?: return
        val res = appLocalizedContext().resources
        val phaseLabel = res.getString(state.phase.labelRes)

        tile.label = res.getString(R.string.tile_label)
        tile.state = when {
            state.alarmRinging || state.status == TimerStatus.RUNNING -> Tile.STATE_ACTIVE
            else -> Tile.STATE_INACTIVE
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            tile.subtitle = when {
                state.alarmRinging -> res.getString(R.string.timer_action_stop_alarm)
                state.status == TimerStatus.RUNNING -> "$phaseLabel ${state.timeText}"
                state.status == TimerStatus.PAUSED ->
                    "${res.getString(R.string.timer_status_paused)} · ${state.timeText}"
                else -> res.getString(R.string.tile_subtitle_idle)
            }
        }
        tile.updateTile()
    }

    companion object {
        /** 计时状态跃迁时主动通知系统刷新控制中心磁贴。 */
        fun requestUpdate(context: Context) {
            runCatching {
                requestListeningState(
                    context.applicationContext,
                    ComponentName(context.applicationContext, PomoraTileService::class.java),
                )
            }
        }
    }
}
