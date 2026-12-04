package com.david.pomodoro.ui.glass

import android.os.Build
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.david.pomodoro.PomodoroApplication
import top.yukonga.miuix.kmp.blur.BackdropEffectScope
import top.yukonga.miuix.kmp.blur.LayerBackdrop
import top.yukonga.miuix.kmp.blur.blur
import top.yukonga.miuix.kmp.blur.drawBackdrop
import top.yukonga.miuix.kmp.blur.highlight.Highlight
import top.yukonga.miuix.kmp.blur.isRuntimeShaderSupported
import top.yukonga.miuix.kmp.blur.runtimeShaderEffect
import top.yukonga.miuix.kmp.theme.MiuixTheme

/** 运行时模糊能力检测：需 API 33+ 且运行时着色器可用。 */
object Glass {
    val supportsBlur: Boolean
        get() = Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU && isRuntimeShaderSupported()
}

/** 全局模糊开关上下文（默认开启；关闭或 API < 33 时所有玻璃层自动退回不透明实色并停止录制背景层）。 */
val LocalBlurEnabled = staticCompositionLocalOf { true }

/** 由 PomodoroApp 提供、供顶层组件共享的背景图层。 */
val LocalGlassBackdrop = staticCompositionLocalOf<LayerBackdrop?> { null }

/**
 * 全屏统一底色背景（对齐 Miuix `surface` / `background`）。
 *
 * 调试时可在设置里打开「棋盘背景」，用高对比图案直观检查模糊是否生效。
 */
@Composable
fun GlassBackground(modifier: Modifier = Modifier) {
    val base = MiuixTheme.colorScheme.surface
    val app = LocalContext.current.applicationContext as? PomodoroApplication
    val debugPatternFlow = app?.debugGlassPattern
    val debugPattern by if (debugPatternFlow != null) {
        debugPatternFlow.collectAsStateWithLifecycle()
    } else {
        remember { mutableStateOf(false) }
    }

    Canvas(modifier = modifier.background(base)) {
        if (debugPattern) {
            val cell = 64f
            var y = 0f
            var row = 0
            while (y < size.height) {
                var x = 0f
                var col = 0
                while (x < size.width) {
                    val dark = (row + col) % 2 == 0
                    drawRect(
                        color = if (dark) Color(0xFF303030) else Color(0xFFE8E8E8),
                        topLeft = Offset(x, y),
                        size = Size(cell, cell)
                    )
                    x += cell
                    col++
                }
                y += cell
                row++
            }
        }
    }
}

/**
 * 给容器叠加背景模糊、半透明表面混合与可选高光/折射。
 *
 * 当模糊关闭、设备不支持（API < 33）或 [backdrop] 为空时，直接退回不透明 [fallbackColor]，
 * 避免半透明残影与无意义的离屏合成。
 */
fun Modifier.glassBackdrop(
    backdrop: LayerBackdrop?,
    shape: Shape,
    tint: Color,
    fallbackColor: Color = tint.copy(alpha = 1f),
    blurRadiusDp: Float = 25f,
    highlight: Highlight? = null,
    refraction: Boolean = false,
    enabled: Boolean = true,
): Modifier {
    if (!enabled || !Glass.supportsBlur || backdrop == null) {
        return this.background(fallbackColor, shape)
    }
    return this.drawBackdrop(
        backdrop = backdrop,
        shape = { shape },
        effects = {
            blur(blurRadiusDp * density, blurRadiusDp * density)
            if (refraction) applyRefraction()
        },
        highlight = if (highlight != null) ({ highlight }) else null,
        onDrawSurface = {
            drawRect(tint)
        }
    )
}

private const val RefractionHeightDp = 18f
private const val RefractionAmountDp = 4f
private const val RefractionDepthEffect = 0.6f
private const val RefractionChromaticDp = 1f
private const val RefractionRimWidthDp = 1.5f
private const val RefractionHighlightAlpha = 0.28f

private fun BackdropEffectScope.applyRefraction() {
    val pad = padding
    val heightPx = RefractionHeightDp.dp.toPx()
    val amountPx = RefractionAmountDp.dp.toPx()
    val chromaticPx = RefractionChromaticDp.dp.toPx()
    val rimPx = RefractionRimWidthDp.dp.toPx()
    runtimeShaderEffect(
        key = GlassRefractionShaderKey,
        shaderString = GlassRefractionShader,
        uniformShaderName = "source",
    ) {
        setFloatUniform("content_origin", pad, pad)
        setFloatUniform("content_size", size.width, size.height)
        setFloatUniform("corner_radius", size.height / 2f)
        setFloatUniform("refraction_height", heightPx)
        setFloatUniform("refraction_amount", amountPx)
        setFloatUniform("depth_effect", RefractionDepthEffect)
        setFloatUniform("chromatic_aberration", chromaticPx)
        setFloatUniform("highlight_width", rimPx)
        setFloatUniform("highlight_alpha", RefractionHighlightAlpha)
        setFloatUniform("highlight_gray", 1f)
    }
}
