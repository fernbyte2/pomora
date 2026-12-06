package io.github.fernbyte2.pomora.util

import android.content.res.Resources
import androidx.compose.runtime.Composable
import androidx.compose.ui.platform.LocalResources
import io.github.fernbyte2.pomora.R

/**
 * 把分钟数格式化为当前语言的易读文案（如「45 分钟」/「45 min」、「1 小时 30 分钟」/「1 h 30 min」）。
 */
fun formatMinutesText(resources: Resources, minutes: Int): String {
    if (minutes <= 0) return resources.getString(R.string.duration_minutes, 0)
    if (minutes < 60) return resources.getString(R.string.duration_minutes, minutes)
    val hours = minutes / 60
    val rest = minutes % 60
    return if (rest == 0) {
        resources.getString(R.string.duration_hours, hours)
    } else {
        resources.getString(R.string.duration_hours_minutes, hours, rest)
    }
}

/** Compose 便捷版：自动跟随当前 [LocalResources] 语言。 */
@Composable
fun formatMinutesText(minutes: Int): String =
    formatMinutesText(LocalResources.current, minutes)

/** 毫秒版，内部先折成分钟（不足 1 分钟按 1 分钟算）。 */
fun formatMillisAsMinutesText(resources: Resources, millis: Long): String =
    formatMinutesText(resources, (millis / 60_000L).coerceAtLeast(1L).toInt())

@Composable
fun formatMillisAsMinutesText(millis: Long): String =
    formatMillisAsMinutesText(LocalResources.current, millis)
