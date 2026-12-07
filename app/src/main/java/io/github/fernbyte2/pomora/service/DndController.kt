package io.github.fernbyte2.pomora.service

import android.app.NotificationManager
import android.content.Context
import android.content.Intent
import android.provider.Settings
import androidx.core.app.NotificationManagerCompat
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
    }

    /** 通知权限是否授予（API 33 起是运行时权限）。 */
    fun canPostNotifications(context: Context): Boolean =
        NotificationManagerCompat.from(context).areNotificationsEnabled()
}
