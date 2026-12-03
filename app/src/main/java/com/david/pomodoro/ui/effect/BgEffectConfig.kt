/*
 * 移植自 HyperMusicCover（https://github.com/zyl6932/HyperMusicCover）的
 * ui/component/effect/BgEffectConfig.kt，后者又源自 HyperNavBar。
 *
 * Licensed under the Apache License, Version 2.0.
 */
// Copyright 2026, compose-miuix-ui contributors
// SPDX-License-Identifier: Apache-2.0

package com.david.pomodoro.ui.effect

/**
 * 一组动态渐变背景（OS3 效果）的顶点与配色参数。
 *
 * GLSL 侧固定 4 个「色斑」，每个色斑有一个位置（`uPoints`，`vec3[4]`，xy 为归一化坐标、
 * z 为半径）和一种颜色（`uColors`，`vec4[4]`）。配色会按键位在 `colors1/2/3` 之间循环
 * 插值，周期由 [colorInterpPeriod] 控制。
 *
 * 这里只是纯数据，不含任何 Compose 依赖；具体怎么喂给 shader 见 [BgEffectPainter]。
 */
class BgEffectConfig(
    /** 4 个色斑的 `(x, y, radius)`，共 12 个 float，顺序即 `uPoints[i]`。 */
    val points: FloatArray,
    /** 循环第 1 帧的 4 个 `rgba` 颜色，共 16 个 float（r,g,b,a 依次排列）。 */
    val colors1: FloatArray,
    /** 循环第 2 帧的配色。 */
    val colors2: FloatArray,
    /** 循环第 3 帧的配色。 */
    val colors3: FloatArray,
    /** 配色插值的半周期（秒 × 10）：每 `period * 500ms` 推进一个键位。 */
    val colorInterpPeriod: Float,
    /** 噪声驱动的明暗偏移量，浅色为正（提亮）、深色为负或 0。 */
    val lightOffset: Float,
    /** 噪声驱动的降饱和比例，0 表示完全不去饱和。 */
    val saturateOffset: Float,
    /** 色斑位置随时间摆动的幅度。 */
    val pointOffset: Float,
)

/**
 * 番茄钟内置的 OS3 动态背景预设。
 *
 * 只保留手机档的两组（[Os3PhoneLight] / [Os3PhoneDark]），对应移植前的
 * `OS3_PHONE_LIGHT` / `OS3_PHONE_DARK`：点位相同，配色与亮度/饱和偏移不同。
 * 取值与 HyperMusicCover 完全一致，不要随手改，改一次就是换了一套美术。
 */
object PomodoroBgPreset {

    /** 浅色主题：粉紫系，整体偏亮。 */
    val Os3PhoneLight = BgEffectConfig(
        points = floatArrayOf(0.8f, 0.2f, 1.0f, 0.8f, 0.9f, 1.0f, 0.2f, 0.9f, 1.0f, 0.2f, 0.2f, 1.0f),
        colors1 = floatArrayOf(
            1.0f, 0.9f, 0.94f, 1.0f, 1.0f, 0.84f, 0.89f, 1.0f,
            0.97f, 0.73f, 0.82f, 1.0f, 0.64f, 0.65f, 0.98f, 1.0f,
        ),
        colors2 = floatArrayOf(
            0.58f, 0.74f, 1.0f, 1.0f, 1.0f, 0.9f, 0.93f, 1.0f,
            0.74f, 0.76f, 1.0f, 1.0f, 0.97f, 0.77f, 0.84f, 1.0f,
        ),
        colors3 = floatArrayOf(
            0.98f, 0.86f, 0.9f, 1.0f, 0.6f, 0.73f, 0.98f, 1.0f,
            0.92f, 0.93f, 1.0f, 1.0f, 0.56f, 0.69f, 1.0f, 1.0f,
        ),
        colorInterpPeriod = 5.0f,
        lightOffset = 0.1f,
        saturateOffset = 0.2f,
        pointOffset = 0.2f,
    )

    /** 深色主题：深夜蓝紫系，整体压暗、半透明。 */
    val Os3PhoneDark = BgEffectConfig(
        points = floatArrayOf(0.8f, 0.2f, 1.0f, 0.8f, 0.9f, 1.0f, 0.2f, 0.9f, 1.0f, 0.2f, 0.2f, 1.0f),
        colors1 = floatArrayOf(
            0.2f, 0.06f, 0.88f, 0.4f, 0.3f, 0.14f, 0.55f, 0.5f,
            0.0f, 0.64f, 0.96f, 0.5f, 0.11f, 0.16f, 0.83f, 0.4f,
        ),
        colors2 = floatArrayOf(
            0.07f, 0.15f, 0.79f, 0.5f, 0.62f, 0.21f, 0.67f, 0.5f,
            0.06f, 0.25f, 0.84f, 0.5f, 0.0f, 0.2f, 0.78f, 0.5f,
        ),
        colors3 = floatArrayOf(
            0.58f, 0.3f, 0.74f, 0.4f, 0.27f, 0.18f, 0.6f, 0.5f,
            0.66f, 0.26f, 0.62f, 0.5f, 0.12f, 0.16f, 0.7f, 0.6f,
        ),
        colorInterpPeriod = 8.0f,
        lightOffset = 0.0f,
        saturateOffset = 0.17f,
        pointOffset = 0.4f,
    )
}

/**
 * 按明暗挑一套预设。
 *
 * 调用方只需要知道「现在是深色吗」，配色本身对调用方不可见——
 * 换皮只改 [PomodoroBgPreset] 即可，所有使用处（关于页、计时页……）自动跟上。
 *
 * @param isDark 当前是否深色主题
 * @return 深色返回 [PomodoroBgPreset.Os3PhoneDark]，否则返回 [PomodoroBgPreset.Os3PhoneLight]
 */
fun presetFor(isDark: Boolean): BgEffectConfig =
    if (isDark) PomodoroBgPreset.Os3PhoneDark else PomodoroBgPreset.Os3PhoneLight
