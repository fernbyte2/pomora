/*
 * Adapted in part from HyperNavBar (https://github.com/HyperNavBar/HyperNavBar),
 * licensed under the Apache License, Version 2.0 (via HyperMusicCover ui/util/BlurUtils.kt).
 *
 * Changes in Pomora: consolidated shared visual tokens for top bar progressive blur,
 * card geometry, floating navigation bar, and About page header into one constants file.
 */
package io.github.fernbyte2.pomora.ui.util

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import top.yukonga.miuix.kmp.basic.CardDefaults
import top.yukonga.miuix.kmp.basic.FloatingToolbarDefaults
import top.yukonga.miuix.kmp.blur.BlendColorEntry
import top.yukonga.miuix.kmp.blur.BlurBlendMode

/**
 * 顶栏渐进模糊（Progressive Blur）统一参数，对齐 HyperMusicCover `TopBarBlurConfig`。
 */
object TopBarBlurConfig {
    /** 模糊半径（dp），模糊最强处的强度。 */
    const val BlurRadius: Float = 15f

    /** 渐变曲线指数：>1 让模糊更快衰减到清晰端。 */
    const val GradientCurve: Float = 10f

    /** 顶栏 surface 背景混合透明度（0~1）。 */
    const val SurfaceAlpha: Float = 0.3f

    /** 滚动渐显距离（dp）：0 = 顶栏需要模糊时直接呈现完整渐进模糊。 */
    val ScrollFadeDistance: Dp = 0.dp
}

/**
 * 全局视觉与布局常量（卡片、间距、悬浮导航、关于页样板）。
 */
object HmcStyleTokens {
    /** 页面卡片统一圆角（与 Miuix `CardDefaults.CornerRadius` 一致：16dp）。 */
    val CardCornerRadius: Dp = CardDefaults.CornerRadius

    /** 页面卡片外边距基准（首卡四边 12dp，后续卡片左右/底部 12dp）。 */
    val CardOuterPadding: Dp = 12.dp

    /** 悬浮模糊底栏圆角（与 Miuix `FloatingToolbarDefaults.CornerRadius` 一致：50dp）。 */
    val FloatingNavCornerRadius: Dp = FloatingToolbarDefaults.CornerRadius

    /** 悬浮模糊底栏高度。 */
    val FloatingNavHeight: Dp = 56.dp

    /** 悬浮模糊底栏模糊半径（dp），对齐 HMC `FloatingNavigationBar` 分支。 */
    const val FloatingNavBlurRadius: Float = 25f

    /** 悬浮模糊底栏表面混合透明度（开启模糊时）。 */
    const val FloatingNavSurfaceAlpha: Float = 0.4f

    /** 悬浮底栏未选中项透明度，对齐 Miuix `NavigationBarDefaults.UnselectedAlpha`。 */
    const val NavUnselectedAlpha: Float = 0.4f

    /** 一级页为底部悬浮导航预留的额外底部安全距离。 */
    val BottomNavContentClearance: Dp = 96.dp

    /** 关于页应用图标尺寸与超椭圆圆角。 */
    val AboutIconSize: Dp = 100.dp
    val AboutIconCornerRadius: Dp = 28.dp
    val AboutHeaderTopPadding: Dp = 52.dp
    const val AboutCardBlurRadius: Float = 60f
}

/**
 * 关于页模糊卡片混色预设（源自 HyperNavBar `ColorBlendToken`，Apache-2.0）。
 */
object ColorBlendToken {
    val PuredRegularLight = listOf(
        BlendColorEntry(Color(0x340034F9), BlurBlendMode.Overlay),
        BlendColorEntry(Color(0xB3FFFFFF), BlurBlendMode.HardLight),
    )
    val OverlayThinDark = listOf(
        BlendColorEntry(Color(0x4DA9A9A9), BlurBlendMode.Luminosity),
        BlendColorEntry(Color(0x1A9C9C9C), BlurBlendMode.PlusDarker),
    )
}
