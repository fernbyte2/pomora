/*
 * 移植自 HyperMusicCover（https://github.com/zyl6932/HyperMusicCover）的
 * ui/component/effect/BgEffectPainter.kt，后者又源自 HyperNavBar。
 *
 * Licensed under the Apache License, Version 2.0.
 */
// Copyright 2026, compose-miuix-ui contributors
// SPDX-License-Identifier: Apache-2.0

package io.github.fernbyte2.pomora.ui.effect

import androidx.compose.ui.graphics.Brush
import kotlin.math.cos
import kotlin.math.sin
import top.yukonga.miuix.kmp.blur.RuntimeShader
import top.yukonga.miuix.kmp.blur.asBrush

/**
 * 把 [OS3_BG_FRAG] 包装成一个可绘制的 [Brush]，并负责所有 uniform 的写入与去重。
 *
 * 为什么要自己缓存：`setFloatUniform` 每帧调用会触发 JNI + AGSL 侧的状态更新，
 * 而这些值里大部分（分辨率、预设、色斑半径、静态系数）只在尺寸或主题变化时才动。
 * 所以每个 uniform 都配一份「上次的值」，只有真变了才写进 shader。
 *
 * uniform 名字必须和 [OS3_BG_FRAG] 里的声明逐字一致。
 *
 * 线程约定：所有方法都在 DrawScope（UI 线程）里调用，不需要额外同步。
 */
internal class BgEffectPainter {

    /** 懒创建的 shader。首次绘制时才编译，避免没显示就先付一次 AGSL 编译成本。 */
    val runtimeShader: RuntimeShader by lazy {
        RuntimeShader(OS3_BG_FRAG).also { initStaticUniforms(it) }
    }

    /** 给 `drawRect(brush)` 用的画笔。shader 内容变了之后 Compose 会自动重新采样。 */
    val brush: Brush get() = runtimeShader.asBrush()

    private val resolution = FloatArray(2)
    private val bound = FloatArray(4)
    private val colorsBuffer = FloatArray(16)
    private val pointsAnimBuffer = FloatArray(8)

    private var animTime = Float.NaN
    private var isDarkCached: Boolean? = null
    private var presetApplied = false

    private var cachedDrawHeight = Float.NaN
    private var cachedTotalHeight = Float.NaN
    private var cachedTotalWidth = Float.NaN

    private var cachedColorStage = Float.NaN
    private var cachedColorsPreset: BgEffectConfig? = null

    private var cachedPointsAnimTime = Float.NaN
    private var cachedPointsAnimPreset: BgEffectConfig? = null

    private companion object {

        /** 整体上下位移，这里恒为 0（保留 uniform，方便以后微调）。 */
        const val U_TRANSLATE_Y = 0f

        /** 整体透明度系数，逐帧的淡入淡出走 drawRect 的 alpha 参数，不在这里调。 */
        const val U_ALPHA_MULTI = 1f

        /** 噪声频率：越大颗粒越细。1.5 是原效果的取值。 */
        const val U_NOISE_SCALE = 1.5f

        /** 色斑半径系数，1 表示完全按预设的半径。 */
        const val U_POINT_RADIUS_MULTI = 1f
    }

    /** 写一遍只在启动时变一次的 uniform。 */
    private fun initStaticUniforms(shader: RuntimeShader) {
        shader.setFloatUniform("uTranslateY", U_TRANSLATE_Y)
        shader.setFloatUniform("uNoiseScale", U_NOISE_SCALE)
        shader.setFloatUniform("uPointRadiusMulti", U_POINT_RADIUS_MULTI)
        shader.setFloatUniform("uAlphaMulti", U_ALPHA_MULTI)
    }

    /** 更新画布尺寸（像素）。尺寸没变就什么都不做。 */
    fun updateResolution(width: Float, height: Float) {
        if (resolution[0] == width && resolution[1] == height) return
        resolution[0] = width
        resolution[1] = height
        runtimeShader.setFloatUniform("uResolution", resolution)
    }

    /** 更新动画时间（秒），驱动噪声的滚动。 */
    fun updateAnimTime(time: Float) {
        if (animTime == time) return
        animTime = time
        runtimeShader.setFloatUniform("uAnimTime", animTime)
    }

    /**
     * 更新 4 个色斑的当前位置：在预设点位的基础上按 [time] 做正弦/余弦摆动。
     *
     * 注意 y 分量用上 `cos(time + animX)` 而不是 `cos(time + srcY)`，两轴相位不同，
     * 色斑才会绕圈而不是沿直线来回。这是原实现的写法，照搬。
     */
    fun updatePointsAnim(time: Float, preset: BgEffectConfig) {
        if (cachedPointsAnimTime == time && cachedPointsAnimPreset === preset) return

        val offset = preset.pointOffset
        var i = 0
        while (i < 4) {
            val srcX = preset.points[i * 3]
            val srcY = preset.points[i * 3 + 1]
            val animX = srcX + sin(time + srcY) * offset
            val animY = srcY + cos(time + animX) * offset
            pointsAnimBuffer[i * 2] = animX
            pointsAnimBuffer[i * 2 + 1] = animY
            i++
        }
        runtimeShader.setFloatUniform("uPointsAnim", pointsAnimBuffer)

        cachedPointsAnimTime = time
        cachedPointsAnimPreset = preset
    }

    /**
     * 更新 4 个色斑的颜色：在 [PomoraBgPreset] 的三套配色之间循环插值。
     *
     * @param stage 连续进度值，`stage.toInt()` 是当前键位、小数部分是插值比例
     * （由外部 Animatable 以弹簧动画推进，所以过渡是软的）
     */
    fun updateColors(preset: BgEffectConfig, stage: Float) {
        if (cachedColorsPreset === preset && cachedColorStage == stage) return

        val base = stage.toInt()
        val fraction = stage - base
        val start = colorsForCycleIndex(preset, base)
        val end = colorsForCycleIndex(preset, base + 1)
        for (i in 0 until 16) {
            colorsBuffer[i] = start[i] + (end[i] - start[i]) * fraction
        }
        runtimeShader.setFloatUniform("uColors", colorsBuffer)

        cachedColorsPreset = preset
        cachedColorStage = stage
    }

    /** 循环取色：0/2 用 colors2，1 用 colors1，3 用 colors3（与原实现一致）。 */
    private fun colorsForCycleIndex(preset: BgEffectConfig, index: Int): FloatArray = when (index.mod(4)) {
        1 -> preset.colors1
        3 -> preset.colors3
        else -> preset.colors2
    }

    /**
     * 在尺寸变化时重算 `uBound`（色斑坐标系的包围盒）。
     *
     * 这个盒子把「画面下方那块内容区域」映射到 0..1 的 uv 空间，
     * 色斑坐标就是相对它定义的。竖屏时盒子是下方一条，横屏时按宽高比放大并居中。
     */
    fun updateBoundIfNeeded(
        drawHeight: Float,
        totalHeight: Float,
        totalWidth: Float,
    ) {
        if (cachedDrawHeight == drawHeight &&
            cachedTotalHeight == totalHeight &&
            cachedTotalWidth == totalWidth
        ) {
            return
        }

        updateBound(drawHeight, totalHeight, totalWidth)
        runtimeShader.setFloatUniform("uBound", bound)

        cachedDrawHeight = drawHeight
        cachedTotalHeight = totalHeight
        cachedTotalWidth = totalWidth
    }

    /**
     * 明暗切换时重写与配色有关的 uniform（点位、亮度偏移、饱和偏移）。
     *
     * @param isDark 是否深色主题
     * @param preset 要应用的那套预设，通常是 `presetFor(isDark)`
     */
    fun updatePresetIfNeeded(isDark: Boolean, preset: BgEffectConfig) {
        if (presetApplied && isDarkCached == isDark) return

        runtimeShader.setFloatUniform("uPoints", preset.points)
        runtimeShader.setFloatUniform("uLightOffset", preset.lightOffset)
        runtimeShader.setFloatUniform("uSaturateOffset", preset.saturateOffset)

        isDarkCached = isDark
        presetApplied = true
    }

    private fun updateBound(
        drawHeight: Float,
        totalHeight: Float,
        totalWidth: Float,
    ) {
        val heightRatio = drawHeight / totalHeight
        if (totalWidth <= totalHeight) {
            // 竖屏：色斑只铺在下方 heightRatio 的区域里。
            bound[0] = 0f
            bound[1] = 1f - heightRatio
            bound[2] = 1f
            bound[3] = heightRatio
        } else {
            // 横屏：按宽高比把盒子放大并垂直居中，避免色斑被横向拉伸。
            val aspectRatio = totalWidth / totalHeight
            val contentCenterY = 1f - heightRatio / 2f
            bound[0] = 0f
            bound[1] = contentCenterY - aspectRatio / 2f
            bound[2] = 1f
            bound[3] = aspectRatio
        }
    }
}
