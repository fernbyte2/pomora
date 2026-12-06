package io.github.fernbyte2.pomora.data.db

/** 按时段聚合的专注时长（分钟）。[hour] 为本地时区的整点 0..23。 */
data class HourBucket(
    val hour: Int,
    val minutes: Int
)
