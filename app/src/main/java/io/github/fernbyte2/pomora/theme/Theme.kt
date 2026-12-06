/*
 * System bar icon synchronization adapted from HyperNavBar
 * (https://github.com/HyperNavBar/HyperNavBar), licensed under the Apache License, Version 2.0.
 *
 * Changes in Pomora: retained fixed Tomato Red primary palette (#E5484D / #FF5A5F) with
 * Miuix 0.9.4 standard neutral surfaces so top bars, cards, and backgrounds match HMC's material hierarchy.
 */
package io.github.fernbyte2.pomora.theme

import android.app.Activity
import androidx.annotation.StringRes
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalView
import androidx.core.view.WindowCompat
import io.github.fernbyte2.pomora.R
import top.yukonga.miuix.kmp.theme.ColorSchemeMode
import top.yukonga.miuix.kmp.theme.Colors
import top.yukonga.miuix.kmp.theme.MiuixTheme
import top.yukonga.miuix.kmp.theme.ThemeController
import top.yukonga.miuix.kmp.theme.darkColorScheme
import top.yukonga.miuix.kmp.theme.lightColorScheme

/** 主题模式：跟随系统 / 强制浅色 / 强制深色。 */
enum class ThemeMode(@StringRes val labelRes: Int) {
    System(R.string.theme_mode_system),
    Light(R.string.theme_mode_light),
    Dark(R.string.theme_mode_dark)
}

/** 当前生效的明暗状态，供玻璃层等读取。 */
val LocalIsDarkTheme = staticCompositionLocalOf { false }

/** 按当前 Miuix surface 相对亮度判定深色主题（与 HyperMusicCover `isInDarkTheme` 口径一致）。 */
@Composable
@ReadOnlyComposable
fun isInMiuixDarkTheme(): Boolean {
    val surface = MiuixTheme.colorScheme.surface
    val luminance = 0.2126f * surface.red + 0.7152f * surface.green + 0.0722f * surface.blue
    return luminance < 0.5f
}

/**
 * 番茄钟配色：
 * 保留固定番茄红作为品牌主色（不使用动态取色），中性表面、分割线与次级文字对齐 Miuix 0.9.4 标准色板，
 * 且令 `background == surface`，确保顶栏与正文背景连续、不出现横向色带。
 */
object PomoraColors {

    private val TomatoLight = Color(0xFFE5484D)
    private val TomatoDark = Color(0xFFFF5A5F)

    val Light: Colors = lightColorScheme(
        primary = TomatoLight,
        onPrimary = Color.White,
        primaryVariant = TomatoLight,
        onPrimaryVariant = Color(0xFFF6C6C7),
        disabledPrimary = Color(0xFFF0B4B6),
        disabledOnPrimary = Color(0xFFFFF5F5),
        disabledPrimaryButton = Color(0xFFF0B4B6),
        disabledOnPrimaryButton = Color.White,
        disabledPrimarySlider = Color(0xFFE9A0A2),
        primaryContainer = Color(0xFFFDECEC),
        onPrimaryContainer = TomatoLight,
        tertiaryContainer = Color(0xFFFDECEC),
        onTertiaryContainer = TomatoLight,
        tertiaryContainerVariant = Color(0xFFFDECEC),
        // 与 surface (#F7F7F7) 保持完全一致，防止透明 Scaffold 与实色顶栏之间出现色差断层
        background = Color(0xFFF7F7F7),
        surface = Color(0xFFF7F7F7),
        sliderKeyPoint = Color(0x4DE0A3A5),
        sliderKeyPointForeground = TomatoLight,
    )

    val Dark: Colors = darkColorScheme(
        primary = TomatoDark,
        onPrimary = Color.White,
        primaryVariant = TomatoDark,
        onPrimaryVariant = Color(0xFF5A2A2C),
        disabledPrimary = Color(0xFF7A3B3D),
        disabledOnPrimary = Color(0xFFD9B8B9),
        disabledPrimaryButton = Color(0xFF7A3B3D),
        disabledOnPrimaryButton = Color(0xFFD9B8B9),
        disabledPrimarySlider = Color(0xFF8C4749),
        primaryContainer = Color(0xFF3A2021),
        onPrimaryContainer = TomatoDark,
        tertiaryContainer = Color(0xFF3A2021),
        onTertiaryContainer = TomatoDark,
        tertiaryContainerVariant = Color(0xFF3A2021),
        // 与 surface (#000000) 保持完全一致，深色背景纯粹且无接缝
        background = Color.Black,
        surface = Color.Black,
        sliderKeyPoint = Color(0x4DA67A7C),
        sliderKeyPointForeground = TomatoDark,
    )
}

/**
 * 应用主题：固定番茄红 + Miuix 标准中性表面，并实时同步系统状态栏/导航栏图标明暗。
 */
@Composable
fun PomoraTheme(
    themeMode: ThemeMode = ThemeMode.System,
    content: @Composable () -> Unit
) {
    val isDark = when (themeMode) {
        ThemeMode.System -> isSystemInDarkTheme()
        ThemeMode.Light -> false
        ThemeMode.Dark -> true
    }
    val controller = remember(isDark) {
        ThemeController(
            colorSchemeMode = ColorSchemeMode.System,
            lightColors = PomoraColors.Light,
            darkColors = PomoraColors.Dark,
            isDark = isDark
        )
    }

    CompositionLocalProvider(LocalIsDarkTheme provides isDark) {
        MiuixTheme(controller = controller) {
            val view = LocalView.current
            if (!view.isInEditMode) {
                SideEffect {
                    val window = (view.context as? Activity)?.window ?: return@SideEffect
                    val insetsController = WindowCompat.getInsetsController(window, view)
                    insetsController.isAppearanceLightStatusBars = !isDark
                    insetsController.isAppearanceLightNavigationBars = !isDark
                }
            }
            content()
        }
    }
}
