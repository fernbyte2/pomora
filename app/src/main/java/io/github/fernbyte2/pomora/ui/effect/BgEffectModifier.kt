/*
 * 移植自 HyperMusicCover（https://github.com/zyl6932/HyperMusicCover）的
 * ui/component/effect/BgEffectModifier.kt，后者又源自 HyperNavBar。
 *
 * Licensed under the Apache License, Version 2.0.
 */
// Copyright 2026, compose-miuix-ui contributors
// SPDX-License-Identifier: Apache-2.0

package io.github.fernbyte2.pomora.ui.effect

import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.ContentDrawScope
import androidx.compose.ui.node.DrawModifierNode
import androidx.compose.ui.node.ModifierNodeElement
import androidx.compose.ui.node.invalidateDraw
import kotlinx.coroutines.Job
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

/**
 * 在被修饰节点的背景上绘制动态渐变，并按 60fps 自我刷新。
 *
 * 绘制顺序是：先铺 [surface] 实色底 → 再画 shader → 最后 `drawContent()`，
 * 所以内容永远盖在渐变之上，渐变不会糊住文字。
 *
 * 动画循环挂在这个 Node 自己身上（`coroutineScope`），节点从树上摘下来就自动停，
 * 不需要外部记得关动画。
 *
 * @param painter shader 与 uniform 的持有者，通常由 `remember { BgEffectPainter() }` 提供
 * @param preset 当前配色预设，见 [presetFor]
 * @param isDarkTheme 是否深色主题，决定用哪套预设的偏移量
 * @param surface 渐变的实色底
 * @param effectBackground 为 false 时只铺实色底、不画 shader（省一次全屏 AGSL 求值）
 * @param isFullSize true 表示背景内容占满高度的 80%，false 则压到下方 50%
 * @param playing 是否跑动画；熄屏 / 页面不可见时要传 false
 * @param colorStage 配色的连续进度（配合弹簧动画做柔和换色）
 * @param alpha 整体不透明度，每帧读取，用于滚动淡出
 */
internal fun Modifier.bgEffectDraw(
    painter: BgEffectPainter,
    preset: BgEffectConfig,
    isDarkTheme: Boolean,
    surface: Color,
    effectBackground: Boolean,
    isFullSize: Boolean,
    playing: Boolean,
    colorStage: () -> Float,
    alpha: () -> Float,
): Modifier = this then BgEffectElement(
    painter = painter,
    preset = preset,
    isDarkTheme = isDarkTheme,
    surface = surface,
    effectBackground = effectBackground,
    isFullSize = isFullSize,
    playing = playing,
    colorStage = colorStage,
    alpha = alpha,
)

/**
 * Modifier 元素：Compose 靠 `equals` 判断要不要调 [BgEffectNode.update]。
 *
 * `colorStage` / `alpha` 是 lambda，每次重组都是新实例，所以数据类会一直不相等——
 * 这没关系，`update` 里只是写字段，真正昂贵的 uniform 写入在 [BgEffectPainter] 里做了去重。
 */
private data class BgEffectElement(
    val painter: BgEffectPainter,
    val preset: BgEffectConfig,
    val isDarkTheme: Boolean,
    val surface: Color,
    val effectBackground: Boolean,
    val isFullSize: Boolean,
    val playing: Boolean,
    val colorStage: () -> Float,
    val alpha: () -> Float,
) : ModifierNodeElement<BgEffectNode>() {

    override fun create(): BgEffectNode = BgEffectNode(
        painter = painter,
        preset = preset,
        isDarkTheme = isDarkTheme,
        surface = surface,
        effectBackground = effectBackground,
        isFullSize = isFullSize,
        playing = playing,
        colorStage = colorStage,
        alpha = alpha,
    )

    override fun update(node: BgEffectNode) {
        node.update(
            painter = painter,
            preset = preset,
            isDarkTheme = isDarkTheme,
            surface = surface,
            effectBackground = effectBackground,
            isFullSize = isFullSize,
            playing = playing,
            colorStage = colorStage,
            alpha = alpha,
        )
    }
}

/**
 * 真正干活的绘制节点。
 *
 * 动画用 `withFrameNanos` 自己节流到 60fps：Choreographer 的帧回调在 120Hz 屏上是
 * 120 次/秒，直接跟会让 shader 白算一倍。限流后每个 vsync 只 `invalidateDraw()` 一次，
 * 重绘合并在同一帧里完成。
 */
private class BgEffectNode(
    private var painter: BgEffectPainter,
    private var preset: BgEffectConfig,
    private var isDarkTheme: Boolean,
    private var surface: Color,
    private var effectBackground: Boolean,
    private var isFullSize: Boolean,
    private var playing: Boolean,
    private var colorStage: () -> Float,
    private var alpha: () -> Float,
) : Modifier.Node(),
    DrawModifierNode {

    private var animationJob: Job? = null
    private var animTime: Float = 0f
    private var startOffset: Float = 0f

    override fun onAttach() {
        if (playing) startAnimation()
    }

    override fun onDetach() {
        animationJob?.cancel()
        animationJob = null
    }

    /** 由 [BgEffectElement.update] 调用；参数变了就同步到字段，必要时启停动画。 */
    fun update(
        painter: BgEffectPainter,
        preset: BgEffectConfig,
        isDarkTheme: Boolean,
        surface: Color,
        effectBackground: Boolean,
        isFullSize: Boolean,
        playing: Boolean,
        colorStage: () -> Float,
        alpha: () -> Float,
    ) {
        this.painter = painter
        this.preset = preset
        this.isDarkTheme = isDarkTheme
        this.surface = surface
        this.effectBackground = effectBackground
        this.isFullSize = isFullSize
        this.colorStage = colorStage
        this.alpha = alpha

        if (this.playing != playing) {
            this.playing = playing
            if (playing) {
                startAnimation()
            } else {
                animationJob?.cancel()
                animationJob = null
            }
        }
        invalidateDraw()
    }

    private fun startAnimation() {
        animationJob?.cancel()
        // 从当前时刻接着走，playing 反复切换时时间轴不会跳回 0。
        startOffset = animTime
        animationJob = coroutineScope.launch {
            val minDeltaNanos = 1_000_000_000L / 60L
            val origin = withFrameNanos { it }
            var lastEmit = origin
            while (isActive) {
                val now = withFrameNanos { it }
                if (now - lastEmit < minDeltaNanos) continue
                lastEmit = now
                animTime = startOffset + (now - origin) / 1_000_000_000f
                invalidateDraw()
            }
        }
    }

    override fun ContentDrawScope.draw() {
        drawRect(surface)
        if (effectBackground) {
            val alphaValue = alpha()
            if (alphaValue > 0f) {
                // 背景内容区域的相对高度：满屏版 80%，否则 50%。
                val drawHeight = if (isFullSize) size.height * 0.8f else size.height * 0.5f

                painter.updateResolution(size.width, size.height)
                painter.updateBoundIfNeeded(drawHeight, size.height, size.width)
                painter.updatePresetIfNeeded(isDarkTheme, preset)
                painter.updateColors(preset, colorStage())
                painter.updateAnimTime(animTime)
                painter.updatePointsAnim(animTime, preset)

                drawRect(painter.brush, alpha = alphaValue)
            }
        }
        drawContent()
    }
}
