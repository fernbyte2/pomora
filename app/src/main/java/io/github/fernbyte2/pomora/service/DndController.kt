package io.github.fernbyte2.pomora.service

import android.app.NotificationManager
import android.content.Context
import android.content.Intent
import android.provider.Settings
import androidx.core.app.NotificationManagerCompat
import io.github.fernbyte2.pomora.PomoraApplication
import io.github.fernbyte2.pomora.logger.Logger

/**
 * 系统勿扰（Do Not Disturb）控制。
 *
 * 借鉴 Tomato：专注计时期间自动把手机切到「仅优先」，
 * 休息和计时结束时再恢复。区别是 Tomato 把它做成「每个主题一个开关」，
 * 本项目没有主题概念，所以只留一个全局开关。
 *
 * 权限上有一点必须记住：勿扰不是运行时权限，而是「特殊访问权限」——
 * `ACCESS_NOTIFICATION_POLICY` 只能在 Manifest 里声明，用户得去系统设置里手动打开。
 * 没授权时 [setEnabled] 是安静的空操作，绝不能因此崩掉计时。
 *
 * v1.1.0 起，[appliedByUs] 这个内存标记不再是唯一凭据：它随进程一起消失，
 * 而进程被系统回收正是本版要处理的场景。接管成功时同步写一份
 * `ActiveTimerStorage.setDndTakenOver(true)`，恢复时再清掉 —— 否则用户会在
 * 某次专注被强杀之后，发现手机永久停在「仅优先」且谁都没在计时。
 * 内存标记仍在，是因为 [restoreIfApplied] 得在「本次进程确实开过勿扰」时才动手，
 * 不该去关用户自己开的勿扰。
 */
object DndController {

    /** 当前系统的勿扰是否由我们打开（用来判断结束时该不该恢复）。 */
    private var appliedByUs = false

    /** 应用是否拿到了勿扰访问权限。 */
    fun hasAccess(context: Context): Boolean {
        val manager = context.getSystemService(NotificationManager::class.java) ?: return false
        return runCatching { manager.isNotificationPolicyAccessGranted }.getOrDefault(false)
    }

    /** 打开系统里「勿扰访问权限」的授权页。 */
    fun openAccessSettings(context: Context) {
        runCatching {
            context.startActivity(
                Intent(Settings.ACTION_NOTIFICATION_POLICY_ACCESS_SETTINGS)
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            )
        }.onFailure { Logger.w("Dnd", "打不开勿扰授权页：${it.message}") }
    }

    /**
     * 切换勿扰。
     *
     * 用 `INTERRUPTION_FILTER_PRIORITY`（仅优先）而不是 `TOTAL_SILENCE`：
     * 完全静音会把来电、重复来电的闹钟一起吞掉，番茄钟不该有这么大的权力。
     * 这与 Tomato 的选择一致。
     *
     * @param enabled true = 进入仅优先；false = 恢复全部
     */
    fun setEnabled(context: Context, enabled: Boolean) {
        val manager = context.getSystemService(NotificationManager::class.java) ?: return
        if (!runCatching { manager.isNotificationPolicyAccessGranted }.getOrDefault(false)) {
            Logger.d("Dnd", "没有勿扰访问权限，跳过")
            return
        }
        if (enabled && !appliedByUs) {
            val current = runCatching { manager.currentInterruptionFilter }
                .getOrDefault(NotificationManager.INTERRUPTION_FILTER_UNKNOWN)
            if (current != NotificationManager.INTERRUPTION_FILTER_ALL &&
                current != NotificationManager.INTERRUPTION_FILTER_UNKNOWN
            ) {
                // 用户或系统日程已经开启了勿扰：不要接管，也绝不在专注结束时帮用户关掉。
                Logger.i("Dnd", "系统已处于勿扰模式（filter=$current），不接管")
                return
            }
        }
        val filter = if (enabled) {
            NotificationManager.INTERRUPTION_FILTER_PRIORITY
        } else {
            NotificationManager.INTERRUPTION_FILTER_ALL
        }
        runCatching { manager.setInterruptionFilter(filter) }
            .onSuccess {
                appliedByUs = enabled
                persistTakenOver(context, enabled)
                Logger.i("Dnd", "勿扰 -> $enabled")
            }
            .onFailure { Logger.w("Dnd", "设置勿扰失败：${it.message}") }
    }

    /**
     * 退出时无条件恢复。
     *
     * 只在「确实是我们打开的」时候才动系统设置 —— 否则用户自己开的勿扰
     * 会被番茄钟随手关掉，这是很讨厌的行为。
     */
    fun restoreIfApplied(context: Context) {
        if (!appliedByUs) return
        setEnabled(context, false)
        appliedByUs = false
        persistTakenOver(context, false)
    }

    /**
     * 进程恢复专用：认领上一个进程留下的勿扰所有权。
     *
     * 冷启动恢复到「专注还在跑」时必须有这一步，否则会出现最隐蔽的一种卡死：
     * 新进程里 [appliedByUs] 是 false，而系统还停在「仅优先」；接着
     * [setEnabled]`(true)` 撞上「系统已处于勿扰 → 不接管」的守卫直接 return，
     * 所有权永远认不回来。等这一轮专注结束，[restoreIfApplied] 又因为
     * [appliedByUs] 仍是 false 而空操作 —— 用户就把手机卡在「仅优先」里了，
     * 直到自己想起来手动关掉。
     *
     * 认领条件收紧到只看「当前 filter 恰好是仅优先」：那是我们唯一切进去的一档。
     * 若是「完全静音」或别的档位，说明用户后来自己改过，不去碰。
     */
    fun adoptOwnership(context: Context) {
        val manager = context.getSystemService(NotificationManager::class.java) ?: return
        val current = runCatching { manager.currentInterruptionFilter }
            .getOrDefault(NotificationManager.INTERRUPTION_FILTER_UNKNOWN)
        if (adoptsOnRecovery(current)) {
            appliedByUs = true
            Logger.i("Dnd", "进程恢复：认领此前设置的勿扰所有权")
        } else {
            // 系统已不在我们切入的「仅优先」档位（可能已被用户手动关闭或切到完全静音），
            // 立即清除陈旧的接管标记，防止将来误关用户自己开启的勿扰。
            appliedByUs = false
            persistTakenOver(context, false)
            Logger.i("Dnd", "进程恢复：当前 filter=$current，放弃并清除旧勿扰接管标记")
        }
    }

    /**
     * 恢复时该不该认领所有权 —— 纯函数，便于单测锁死判定条件。
     *
     * 「仅优先」是 [setEnabled] 唯一切进去的那一档，所以它本身就是最强的证据；
     * 其它档位（尤其是「完全静音」）都是用户后来自己改的，不去碰。
     */
    fun adoptsOnRecovery(currentFilter: Int): Boolean =
        currentFilter == NotificationManager.INTERRUPTION_FILTER_PRIORITY

    /**
     * 进程恢复专用：把系统勿扰切回 `INTERRUPTION_FILTER_ALL` 并清掉持久化标记。
     *
     * 与 [restoreIfApplied] 的区别在于**不看内存标记**：进程被强杀后新进程里
     * `appliedByUs` 永远是 false，可系统那个「仅优先」还挂在那儿。
     *
     * 但也不能无条件关：用户自己/系统日程开的勿扰要保留。判据是
     * 1. 持久化标记显示曾由我们接管（调用方已确认）；
     * 2. 当前 filter 恰好是「仅优先」—— 这是我们唯一切进去的那一档，
     *    若是「完全静音」则说明用户后来自己改过，不去碰。
     */
    fun restoreAfterRecovery(context: Context) {
        val manager = context.getSystemService(NotificationManager::class.java) ?: return
        val current = runCatching { manager.currentInterruptionFilter }
            .getOrDefault(NotificationManager.INTERRUPTION_FILTER_UNKNOWN)
        if (current == NotificationManager.INTERRUPTION_FILTER_PRIORITY) {
            runCatching { manager.setInterruptionFilter(NotificationManager.INTERRUPTION_FILTER_ALL) }
                .onSuccess { Logger.i("Dnd", "进程恢复：已把系统勿扰切回全部") }
                .onFailure { Logger.w("Dnd", "进程恢复恢复勿扰失败：${it.message}") }
        } else if (current != NotificationManager.INTERRUPTION_FILTER_ALL) {
            Logger.i("Dnd", "进程恢复：当前 filter=$current 非我方所设，保留用户设置")
        }
        appliedByUs = false
        persistTakenOver(context, false)
    }

    /** 通知权限是否授予（API 33 起是运行时权限）。 */
    fun canPostNotifications(context: Context): Boolean =
        NotificationManagerCompat.from(context).areNotificationsEnabled()

    /**
     * 把「勿扰是否由我们接管」写进持久化层。
     *
     * 只在拿到真正的 Application 时写：`DndController` 的 Context 也可能来自
     * 测试或配置派生 Context，那时没有存储可用，静默跳过即可。
     */
    private fun persistTakenOver(context: Context, takenOver: Boolean) {
        val app = context.applicationContext as? PomoraApplication ?: return
        app.appScopeLaunch { app.activeTimerStore.setDndTakenOver(takenOver) }
    }
}
