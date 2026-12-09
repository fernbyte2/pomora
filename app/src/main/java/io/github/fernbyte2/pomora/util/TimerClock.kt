package io.github.fernbyte2.pomora.util

import android.content.Context
import android.os.SystemClock
import android.provider.Settings

/**
 * 可替换时间源：隔离 `SystemClock` / `System.currentTimeMillis()` / `BOOT_COUNT`。
 *
 * 计时可靠性逻辑（进程恢复、重启恢复、跨时区、系统改时间）全部依赖「现在」，如果业务代码里
 * 直接调 `SystemClock.elapsedRealtime()`，这些分支就只能上真机手测，无法在 JVM 单测里覆盖。
 * 抽成接口之后，单测可以随手把「重启了一次」「墙钟被往前调两小时」这些场景构造出来。
 */
interface TimerClock {
    /** 单调时钟（不受用户改系统时间影响，但设备重启会归零）。 */
    fun elapsedRealtime(): Long

    /** 墙钟（跨重启有意义，但会被用户或时区改掉）。 */
    fun wallTimeMillis(): Long

    /** 设备自出厂以来的启动次数；不可读取时返回 -1。 */
    fun bootCount(): Int
}

class AndroidTimerClock(context: Context) : TimerClock {

    private val appContext = context.applicationContext

    override fun elapsedRealtime(): Long = SystemClock.elapsedRealtime()

    override fun wallTimeMillis(): Long = System.currentTimeMillis()

    override fun bootCount(): Int = runCatching {
        Settings.Global.getInt(appContext.contentResolver, Settings.Global.BOOT_COUNT, -1)
    }.getOrDefault(-1)
}
