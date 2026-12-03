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
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.david.pomodoro.PomodoroApplication
import top.yukonga.miuix.kmp.blur.BackdropEffectScope
import top.yukonga.miuix.kmp.blur.LayerBackdrop
import top.yukonga.miuix.kmp.blur.blur
import top.yukonga.miuix.kmp.blur.drawBackdrop
import top.yukonga.miuix.kmp.blur.runtimeShaderEffect
import top.yukonga.miuix.kmp.theme.MiuixTheme

/** 柔光玻璃能力开关：RuntimeShader 需要 API 33+。 */
object Glass {
    val supportsBlur: Boolean
        get() = Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU
}

/** 由 PomodoroApp 提供、页面内部使用的背景图层。 */
val LocalGlassBackdrop = staticCompositionLocalOf<LayerBackdrop?> { null }

/**
 * 全屏背景，也是整屏唯一的一层底色。
 *
 * 早先这里在底色之上还叠了两团柔光（上白下黑），结果顶栏那块仍是纯底色、
 * 底下的内容却带着柔光，于是标题带和内容区之间出现一条横向色带。
 * 现在整屏只有这一种颜色：顶栏、内容、卡片之间的空隙完全同色，不再有接缝，
 * 玻璃模糊依然工作，因为它采样的是滚动中的内容而不是这层背景。
 *
 * 调试时可在设置里打开「棋盘背景」，用高对比图案直观检查模糊是否生效。
 */
@Composable
fun GlassBackground(modifier: Modifier = Modifier) {
    val base = MiuixTheme.colorScheme.background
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
 * 给组件加背景模糊 + 半透明底色（参考 HyperMusicCover IosLiquidGlassNavigationBar）。
 *
 * 这里直接用 `drawBackdrop`：模糊绘制在容器内容之下，`onDrawSurface` 再叠一层半透明底色，
 * 避免 `textureBlur` + `background()` 的绘制顺序问题（background 会盖住模糊）。
 * API 32 及以下退回 `fallbackColor` 的半透明底。
 *
 * [refraction] 打开后会在模糊之上再跑一层折射着色器（[GlassRefractionShader]）：
 * 边缘被当成环形透镜把采样坐标往里推，并加一圈方向性高光。
 * 只靠 `blur()` 的时候，背后滚动的文字会在胶囊边缘留下半清晰的残影，看起来像在闪；
 * 加上折射之后边缘是明确的玻璃轮廓，文字被真正糊掉，观感稳定。
 * 两条路径都不做噪点抖动，避免深色背景上的颗粒被放大成马赛克。
 */
fun Modifier.glassBackdrop(
    backdrop: LayerBackdrop?,
    shape: Shape,
    tint: Color,
    blurRadiusDp: Float = 24f,
    refraction: Boolean = false,
): Modifier {
    if (!Glass.supportsBlur || backdrop == null) {
        return this.background(tint, shape)
    }
    return this.drawBackdrop(
        backdrop = backdrop,
        shape = { shape },
        effects = {
            blur(blurRadiusDp * density, blurRadiusDp * density)
            if (refraction) applyRefraction()
        },
        onDrawSurface = {
            drawRect(tint)
        }
    )
}

/**
 * 折射效果参数（单位 dp / 无量纲），取 HyperModifier `DeadlinerGlassRecipes` 的量级。
 *
 * `RefractionHeightDp` 决定「玻璃有多厚」：只有贴着边缘这么厚的一圈才参与折射，
 * 中间区域完全交给模糊。`RefractionAmountDp` 是最大位移量，太大会把背景吸进来变形，
 * 太小又看不出玻璃感 —— 4dp 对 54dp 高的胶囊刚好。
 */
private const val RefractionHeightDp = 18f
private const val RefractionAmountDp = 4f
private const val RefractionDepthEffect = 0.6f
private const val RefractionChromaticDp = 1f
private const val RefractionRimWidthDp = 1.5f
private const val RefractionHighlightAlpha = 0.55f

/**
 * 在 [BackdropEffectScope] 里挂上折射着色器。
 *
 * 采样坐标以「内容区左上角」为原点，而 `drawBackdrop` 给模糊留出的 padding 是环绕在
 * 内容之外的，所以 `content_origin` 必须等于 `padding`，否则整个画面会整体偏移。
 * 这个 `padding` 是 miuix 的 `blur()` 自己按半径算好写回来的，直接读即可。
 */
private fun BackdropEffectScope.applyRefraction() {
    val pad = padding
    val heightPx = RefractionHeightDp.dp.toPx()
    val amountPx = RefractionAmountDp.dp.toPx()
    val chromaticPx = RefractionChromaticDp.dp.toPx()
    val rimPx = RefractionRimWidthDp.dp.toPx()
    // 半径变化时 blur() 会重算 padding；这里只在 padding 变化后重新取一次着色器实例，
    // 避免每帧都走一遍 shader 编译缓存查找。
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
