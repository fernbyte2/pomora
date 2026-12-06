package io.github.fernbyte2.pomora.data.repository

import androidx.compose.runtime.Immutable

/**
 * 某一天里两种时长：专注与休息。
 *
 * 统计页的近 7 天 / 近 30 天 / 近 1 年每张卡片都要同时画「专注多还是休息多」，
 * 用一个结构体带回来比拆成两个 `List<Int>` 更不容易搞错索引。
 */
@Immutable
data class DailyMinutes(
    val focus: Int,
    val breakMinutes: Int
) {
    val total: Int get() = focus + breakMinutes
}
