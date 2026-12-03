package com.david.pomodoro.util

/**
 * 把分钟数说成人话：「45 分钟」「1 小时 30 分钟」「2 小时」。
 *
 * 统计页与计时页的「即将开始」都要用，放一处免得两边写法不一致。
 */
fun formatMinutesText(minutes: Int): String {
    if (minutes <= 0) return "0 分钟"
    if (minutes < 60) return "$minutes 分钟"
    val hours = minutes / 60
    val rest = minutes % 60
    return if (rest == 0) "$hours 小时" else "$hours 小时 $rest 分钟"
}

/** 毫秒版，内部先折成分钟（不足 1 分钟按 1 分钟算）。 */
fun formatMillisAsMinutesText(millis: Long): String =
    formatMinutesText((millis / 60_000L).coerceAtLeast(1L).toInt())
