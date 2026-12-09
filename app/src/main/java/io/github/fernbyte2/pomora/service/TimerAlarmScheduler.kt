package io.github.fernbyte2.pomora.service

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
import io.github.fernbyte2.pomora.logger.Logger

/**
 * 到点唤醒的调度抽象。
 *
 * 抽接口不是为了「以后可能换实现」，而是为了让恢复/排布逻辑能在 JVM 单测里跑：
 * `AlarmManager` 在本地单元测试里永远是 null 桩，只有把排布动作变成可注入的假对象，
 * 才测得到「进入 RUNNING 排一次、进入 PAUSED 取消」这种时序。
 */
interface PhaseAlarmScheduler {

    /**
     * 排一次到点唤醒。
     *
     * @param triggerAtElapsedMillis 触发时刻（`SystemClock.elapsedRealtime()` 基准）——
     *   用单调时钟而不是墙钟，用户改系统时间不会把闹钟推到几小时后。
     * @param phaseInstanceId 当前阶段实例 ID；广播回来时用它校验「这个闹钟还是不是这一轮的」。
     */
    fun schedule(triggerAtElapsedMillis: Long, phaseInstanceId: String)

    /** 取消已排的闹钟（暂停、重置、回到空闲、按停闹钟）。 */
    fun cancel()

    /** 当前是否允许排精确闹钟。Android 14+ 需要用户在系统设置里授权。 */
    fun canScheduleExact(): Boolean
}

/**
 * 基于 [AlarmManager] 的生产实现。
 *
 * 关键取舍：**不强制索权**。精确闹钟权限在 Android 14+ 属于「特殊访问权限」，
 * 弹窗逼用户授权只会换来一个「算了不用了」。没有权限时静默降级成
 * `setAndAllowWhileIdle`：Deep Doze 下可能延迟几分钟，但计时本身不受影响
 * （剩余时间始终由状态机与持久化快照算，闹钟只负责把进程叫醒）。
 */
class AndroidPhaseAlarmScheduler(context: Context) : PhaseAlarmScheduler {

    private val appContext = context.applicationContext

    private val alarmManager: AlarmManager? =
        runCatching { appContext.getSystemService(AlarmManager::class.java) }.getOrNull()

    private fun pendingIntentForCancel(): PendingIntent? = runCatching {
        PendingIntent.getBroadcast(
            appContext,
            REQUEST_CODE_DEADLINE,
            Intent(appContext, TimerAlarmReceiver::class.java).setAction(ACTION_PHASE_DEADLINE),
            PendingIntent.FLAG_NO_CREATE or PendingIntent.FLAG_IMMUTABLE,
        )
    }.getOrNull()

    override fun canScheduleExact(): Boolean =
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S) {
            true
        } else {
            runCatching { alarmManager?.canScheduleExactAlarms() == true }.getOrDefault(false)
        }

    override fun schedule(triggerAtElapsedMillis: Long, phaseInstanceId: String) {
        val manager = alarmManager ?: return
        val intent = Intent(appContext, TimerAlarmReceiver::class.java).setAction(ACTION_PHASE_DEADLINE)
            .putExtra(EXTRA_PHASE_INSTANCE_ID, phaseInstanceId)
        val pi = runCatching {
            PendingIntent.getBroadcast(
                appContext,
                REQUEST_CODE_DEADLINE,
                intent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
            )
        }.getOrNull() ?: return

        if (canScheduleExact()) {
            val exact = runCatching {
                manager.setExactAndAllowWhileIdle(
                    AlarmManager.ELAPSED_REALTIME_WAKEUP,
                    triggerAtElapsedMillis,
                    pi,
                )
            }
            if (exact.isSuccess) {
                Logger.d("Alarm", "排定精确闹钟 $triggerAtElapsedMillis ($phaseInstanceId)")
                return
            }
            // 权限在两次检查之间被收回（用户刚在设置里关掉）：继续往下降级，别把计时搞哑。
            Logger.w("Alarm", "精确闹钟被拒，降级为非精确：${exact.exceptionOrNull()?.message}")
        }

        runCatching {
            manager.setAndAllowWhileIdle(
                AlarmManager.ELAPSED_REALTIME_WAKEUP,
                triggerAtElapsedMillis,
                pi,
            )
        }.onSuccess {
            Logger.d("Alarm", "排定非精确闹钟 $triggerAtElapsedMillis ($phaseInstanceId)")
        }.onFailure {
            Logger.w("Alarm", "排定闹钟失败：${it.message}")
        }
    }

    override fun cancel() {
        val manager = alarmManager ?: return
        runCatching {
            val pi = pendingIntentForCancel() ?: return
            manager.cancel(pi)
            pi.cancel()
        }.onFailure { Logger.w("Alarm", "取消闹钟失败：${it.message}") }
    }

    companion object {
        const val ACTION_PHASE_DEADLINE = "io.github.fernbyte2.pomora.action.PHASE_DEADLINE"
        const val EXTRA_PHASE_INSTANCE_ID = "extra_phase_instance_id"
        const val REQUEST_CODE_DEADLINE = 2001

        /**
         * 跳转系统「精确闹钟」授权页。
         *
         * `ACTION_REQUEST_SCHEDULE_EXACT_ALARM` 在部分 ROM 上不存在，回退到应用详情页，
         * 至少用户还找得到路。
         */
        fun openExactAlarmSettings(context: Context) {
            if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S) return
            val request = Intent(Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM)
                .setData(Uri.parse("package:${context.packageName}"))
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            runCatching { context.startActivity(request) }.onFailure {
                val fallback = Intent(
                    Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                    Uri.fromParts("package", context.packageName, null),
                ).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                runCatching { context.startActivity(fallback) }
                    .onFailure { e -> Logger.w("Alarm", "打不开精确闹钟设置页：${e.message}") }
            }
        }
    }
}
