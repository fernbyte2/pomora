/*
 * 移植自 HyperMusicCover（https://github.com/zyl6932/HyperMusicCover）的
 * ui/component/effect/BgEffectBackground.kt，后者又源自 HyperNavBar。
 *
 * Licensed under the Apache License, Version 2.0.
 */
// Copyright 2026, compose-miuix-ui contributors
// SPDX-License-Identifier: Apache-2.0

package io.github.fernbyte2.pomora.ui.effect

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.spring
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import kotlin.math.floor
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import top.yukonga.miuix.kmp.blur.isRuntimeShaderSupported
import top.yukonga.miuix.kmp.theme.MiuixTheme

/**
 * OS3 动态渐变背景容器：底部铺动态渐变，上面正常放页面内容。
 *
 * 渐变是一个全屏 AGSL 着色器（见 [OS3_BG_FRAG]），逐帧重绘；配色在
 * [PomoraBgPreset] 的三种色板之间循环插值。API 33 以下没有 RuntimeShader，
 * 自动退化成一层纯色底，其余行为不变。
 *
 * 用法：
 * ```
 * BgEffectBackground(
 *     isDark = isDark,
 *     dynamicBackground = isCurrent,
 *     modifier = Modifier.fillMaxSize(),
 * ) {
 *     LazyColumn { ... }
 * }
 * ```
 *
 * @param isDark 当前是否深色主题。配色由它决定（见 [presetFor]），组件本身不读主题。
 * @param dynamicBackground 是否让背景动起来。传 false 时只保留静态一帧：
 *   页面被缓存但不可见（例如 Pager 里隔一屏的页面）时务必传 false，
 *   否则全屏 shader 会一直每帧求值。
 * @param modifier 作用于外层 Box 的修饰符（尺寸、内边距等）。
 * @param bgModifier 只作用于背景层的修饰符（例如 `Modifier.layerBackdrop(...)`，
 *   让别处的玻璃组件能采样到这块渐变）。
 * @param isFullSize 背景内容区占满高度的比例：true 为 80%，false 为下方 50%。
 * @param effectBackground 为 false 时完全跳过 shader，只留纯色底（用于彻底关掉特效的开关）。
 * @param alpha 背景层整体不透明度，每帧读取，可用来做滚动淡出。
 * @param content 覆盖在渐变之上的页面内容。
 */
@Composable
fun BgEffectBackground(
    isDark: Boolean,
    dynamicBackground: Boolean,
    modifier: Modifier = Modifier,
    bgModifier: Modifier = Modifier,
    isFullSize: Boolean = true,
    effectBackground: Boolean = true,
    alpha: () -> Float = { 1f },
    content: @Composable BoxScope.() -> Unit,
) {
    // shader 支持与否一次问清即可，不会随重组变化。
    val shaderSupported = remember { isRuntimeShaderSupported() }
    // 底色跟着主题走：渐变是半透明的，底下必须有一层实色，否则深色主题会透出后面的页面。
    val surface = MiuixTheme.colorScheme.surface

    if (!shaderSupported) {
        Box(
            modifier = modifier.background(surface),
            content = content,
        )
        return
    }

    Box(modifier = modifier) {
        // painter 与预设都只依赖 isDark，明暗切换时才重建。
        val painter = remember { BgEffectPainter() }
        val preset = remember(isDark) { presetFor(isDark) }

        // 配色循环的连续进度：每半个周期 +1，弹簧动画负责把跳变磨成渐变。
        val colorStage = remember { Animatable(0f) }

        LaunchedEffect(dynamicBackground, preset) {
            if (!dynamicBackground) return@LaunchedEffect
            // 三套色板完全相同时没什么可插值的（调色时会这样），直接省掉这条常驻协程。
            val animatesColors = preset.colors1 !== preset.colors2 || preset.colors2 !== preset.colors3
            if (!animatesColors) return@LaunchedEffect

            var targetStage = floor(colorStage.value) + 1f
            while (isActive) {
                delay((preset.colorInterpPeriod * 500).toLong())
                colorStage.animateTo(
                    targetValue = targetStage,
                    animationSpec = spring(dampingRatio = 0.9f, stiffness = 35f),
                )
                targetStage += 1f
            }
        }

        Spacer(
            modifier = Modifier
                .fillMaxSize()
                .then(bgModifier)
                .bgEffectDraw(
                    painter = painter,
                    preset = preset,
                    isDarkTheme = isDark,
                    surface = surface,
                    effectBackground = effectBackground,
                    isFullSize = isFullSize,
                    playing = dynamicBackground,
                    colorStage = { colorStage.value },
                    alpha = alpha,
                ),
        )
        content()
    }
}
