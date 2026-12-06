package io.github.fernbyte2.pomora.data.model

/**
 * 会话所属的计时阶段。
 *
 * 借鉴 Tomato 的统计思路：只记「专注」的次数看不出实际投入，
 * 把休息也落库之后才能算出「今天专注了多久、休息了多久」。
 * 短休与长休不再细分 —— 统计上它们都只是休息。
 */
enum class SessionPhase {
    /** 专注阶段。 */
    WORK,

    /** 短休或长休。 */
    BREAK
}
