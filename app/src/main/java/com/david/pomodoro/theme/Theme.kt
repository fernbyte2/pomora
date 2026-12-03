package com.david.pomodoro.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import top.yukonga.miuix.kmp.theme.ColorSchemeMode
import top.yukonga.miuix.kmp.theme.Colors
import top.yukonga.miuix.kmp.theme.MiuixTheme
import top.yukonga.miuix.kmp.theme.ThemeController
import top.yukonga.miuix.kmp.theme.darkColorScheme
import top.yukonga.miuix.kmp.theme.lightColorScheme

/** 主题模式：跟随系统 / 强制浅色 / 强制深色。 */
enum class ThemeMode(val label: String) {
    System("跟随系统"),
    Light("浅色"),
    Dark("深色")
}

/** 当前生效的明暗状态，供玻璃层等读取。 */
val LocalIsDarkTheme = staticCompositionLocalOf { false }

/**
 * 番茄钟配色（参考 HyperModifier 的 HyperOS 中性色策略）：
 * 固定番茄红作为强调色 + HyperOS 风格的中性色，不使用动态取色（Monet）。
 */
object PomodoroColors {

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
        secondaryContainer = Color(0xFFF0F0F0),
        onSecondaryContainer = Color(0xFF6F6F6F),
        secondaryContainerVariant = Color(0xFFF0F0F0),
        onSecondaryContainerVariant = Color(0xFF6F6F6F),
        tertiaryContainer = Color(0xFFFDECEC),
        onTertiaryContainer = TomatoLight,
        tertiaryContainerVariant = Color(0xFFFDECEC),
        background = Color(0xFFF3F3F3),
        onBackground = Color(0xFF191919),
        onBackgroundVariant = Color(0xFF6F6F6F),
        surface = Color(0xFFF3F3F3),
        onSurface = Color(0xFF191919),
        surfaceVariant = Color(0xFFECECEC),
        onSurfaceSecondary = Color(0xCC191919),
        onSurfaceVariantSummary = Color(0x99191919),
        onSurfaceVariantActions = Color(0x66191919),
        surfaceContainer = Color(0xFFFFFFFF),
        onSurfaceContainer = Color(0xFF191919),
        onSurfaceContainerVariant = Color(0xFF6F6F6F),
        surfaceContainerHigh = Color(0xFFFFFFFF),
        onSurfaceContainerHigh = Color(0xFF191919),
        surfaceContainerHighest = Color(0xFFF7F7F7),
        onSurfaceContainerHighest = Color(0xFF191919),
        outline = Color(0xFFC9C9C9),
        dividerLine = Color(0xFFE2E2E2),
        windowDimming = Color.Black.copy(alpha = 0.28f),
        sliderBackground = Color(0xFFE6E6E6)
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
        secondaryContainer = Color(0xFF1F1F1F),
        onSecondaryContainer = Color(0xFFA6A6A6),
        secondaryContainerVariant = Color(0xFF1F1F1F),
        onSecondaryContainerVariant = Color(0xFFA6A6A6),
        tertiaryContainer = Color(0xFF3A2021),
        onTertiaryContainer = TomatoDark,
        tertiaryContainerVariant = Color(0xFF3A2021),
        background = Color(0xFF000000),
        onBackground = Color(0xFFF2F2F2),
        onBackgroundVariant = Color(0xFFA6A6A6),
        surface = Color(0xFF000000),
        onSurface = Color(0xFFF2F2F2),
        surfaceVariant = Color(0xFF1C1C1C),
        onSurfaceSecondary = Color(0xCCF2F2F2),
        onSurfaceVariantSummary = Color(0x99F2F2F2),
        onSurfaceVariantActions = Color(0x66F2F2F2),
        surfaceContainer = Color(0xFF1C1C1C),
        onSurfaceContainer = Color(0xFFF2F2F2),
        onSurfaceContainerVariant = Color(0xFFA6A6A6),
        surfaceContainerHigh = Color(0xFF1C1C1C),
        onSurfaceContainerHigh = Color(0xFFF2F2F2),
        surfaceContainerHighest = Color(0xFF262626),
        onSurfaceContainerHighest = Color(0xFFF2F2F2),
        outline = Color(0xFF4A4A4A),
        dividerLine = Color(0xFF2E2E2E),
        windowDimming = Color.Black.copy(alpha = 0.44f),
        sliderBackground = Color(0x26FFFFFF)
    )
}

/**
 * 应用主题：固定番茄红 + HyperOS 中性色，不再使用 Monet 动态取色。
 *
 * @param themeMode 主题模式，由设置页控制（跟随系统 / 浅色 / 深色）
 */
@Composable
fun PomodoroTheme(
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
            lightColors = PomodoroColors.Light,
            darkColors = PomodoroColors.Dark,
            isDark = isDark
        )
    }

    CompositionLocalProvider(LocalIsDarkTheme provides isDark) {
        MiuixTheme(controller = controller, content = content)
    }
}
