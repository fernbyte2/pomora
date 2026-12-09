package io.github.fernbyte2.pomora.service

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import io.github.fernbyte2.pomora.PomoraApplication
import io.github.fernbyte2.pomora.logger.Logger
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

/**
 * 到点唤醒广播。
 *
 * 这里刻意保持极薄：**只把「闹钟响了」这件事转交给 [TimerController]**，不做任何结算判断。
 * 到点这件事有三条路径会同时到（协程 tick、这个广播、重启后的恢复结算），
 * 判定与幂等必须只有一处，否则迟早出现「记两次」或「谁都没记」。
 *
 * `goAsync()` + `finally { finish() }` 是必须的：广播接收器的 onReceive 返回后
 * 系统随时可能回收进程，异步结算期间不占住 pendingResult 就等于赌博。
 */
class TimerAlarmReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != AndroidPhaseAlarmScheduler.ACTION_PHASE_DEADLINE) return

        val pendingResult = goAsync()
        val instanceId = intent.getStringExtra(AndroidPhaseAlarmScheduler.EXTRA_PHASE_INSTANCE_ID)
        Logger.i("Alarm", "到点广播触发 instance=$instanceId")

        val app = context.applicationContext as? PomoraApplication
        if (app == null) {
            pendingResult.finish()
            return
        }

        CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate).launch {
            try {
                app.timerController.onDeadlineAlarmFired(instanceId)
            } catch (e: Throwable) {
                Logger.w("Alarm", "到点结算异常：${e.message}")
            } finally {
                pendingResult.finish()
            }
        }
    }
}
