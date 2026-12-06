package io.github.fernbyte2.pomora.data.model

/** 一次番茄钟会话的结果。 */
enum class SessionStatus {
    /** 完整走完并完成。 */
    COMPLETED,

    /** 中途取消 / 放弃。 */
    CANCELLED
}
