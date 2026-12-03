package com.david.pomodoro.ui.about

import android.content.Context
import android.widget.Toast
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.add
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBars
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.res.colorResource
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.core.graphics.ColorUtils
import com.david.pomodoro.BuildConfig
import com.david.pomodoro.DetailDestination
import com.david.pomodoro.R
import com.david.pomodoro.openDetail
import com.david.pomodoro.openLicenseText
import com.david.pomodoro.theme.LocalIsDarkTheme
import com.david.pomodoro.ui.util.BlurredPageBar
import com.david.pomodoro.ui.util.PageBackButton
import com.david.pomodoro.ui.util.centerPageWidth
import com.david.pomodoro.ui.util.rememberPageBackdrop
import top.yukonga.miuix.kmp.basic.Scaffold
import top.yukonga.miuix.kmp.basic.SmallTopAppBar
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.blur.layerBackdrop
import top.yukonga.miuix.kmp.theme.MiuixTheme

/**
 * 关于页（二级）：设置 → 关于番茄钟。
 *
 * 视觉结构直接借鉴 HyperModifier 的 AboutSettingsPage：
 * - 三团缓慢漂移的径向柔光铺在主题底色上，随前 320px 滚动淡出；
 * - 96dp 图标、应用名和版本号放在 404dp 头部中，随正文自然滚走；
 * - 分组卡片使用 24dp 圆角和半透明实色，不做 backdrop blur，避免深色主题透白、发糊；
 * - 滚动时卡片不透明度由 50% 渐增至 100%，柔光消失后内容回到清晰的实色卡片；
 * - 顶栏沿用参考实现的渐进模糊，并叠一层 95% 实底的渐变遮罩，
 *   设备不支持运行时模糊时正文同样不会裸露在返回键下方。
 */
@Composable
fun AboutScreen(onBack: () -> Unit) {
    val context = LocalContext.current
    val uriHandler = LocalUriHandler.current
    val layoutDirection = LocalLayoutDirection.current
    val scroll = rememberScrollState()
    val progress by remember(scroll) {
        derivedStateOf { (scroll.value / 320f).coerceIn(0f, 1f) }
    }
    // 只给顶栏录制内容层：参考项目的卡片是无模糊 Surface，不参与 backdrop。
    val backdrop = rememberPageBackdrop()

    Scaffold(
        popupHost = {},
        containerColor = Color.Transparent,
        topBar = {
            if (progress > 0f && backdrop != null) {
                BlurredPageBar(backdrop = backdrop) {
                    AboutTopBar(onBack)
                }
            } else {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(
                            MiuixTheme.colorScheme.surface.copy(
                                alpha = if (backdrop == null) progress else 0f,
                            ),
                        ),
                ) {
                    AboutTopBar(onBack)
                }
            }
        },
        contentWindowInsets = WindowInsets.systemBars
            .add(WindowInsets.displayCutout)
            .only(WindowInsetsSides.Horizontal),
    ) { padding ->
        val contentLayer = if (progress > 0f) backdrop else null
        Box(
            modifier = Modifier
                .fillMaxSize()
                .then(if (contentLayer != null) Modifier.layerBackdrop(contentLayer) else Modifier),
            contentAlignment = Alignment.TopCenter,
        ) {
            AboutFloatingBackground(
                modifier = Modifier.fillMaxSize(),
                alpha = 1f - progress,
            )
            Column(
                modifier = Modifier
                    .centerPageWidth()
                    .fillMaxSize()
                    .verticalScroll(scroll)
                    // 与参考页一致：顶栏悬浮在空白头部上，不把图标向下推。
                    .padding(
                        start = padding.calculateLeftPadding(layoutDirection),
                        end = padding.calculateRightPadding(layoutDirection),
                        bottom = padding.calculateBottomPadding(),
                    )
                    .navigationBarsPadding()
                    .padding(horizontal = 16.dp)
                    .padding(bottom = 82.dp),
            ) {
                AboutAppHeader()
                val containerAlpha = 0.5f + progress * 0.5f

                AboutSection(topLabel = "版本信息", containerAlpha = containerAlpha) {
                    AboutSettingItem("版本", "v${BuildConfig.VERSION_NAME}")
                    AboutSettingItem("版本号", BuildConfig.VERSION_CODE.toString())
                    AboutSettingItem("包名", BuildConfig.APPLICATION_ID)
                    AboutSettingItem(
                        headlineText = "检查更新",
                        supportingText = "检查是否有新版本",
                        onClick = { showPlaceholder(context, "检查更新") },
                    )
                }
                AboutSection(topLabel = "项目", containerAlpha = containerAlpha) {
                    AboutSettingItem(
                        headlineText = "项目地址",
                        supportingText = "查看源代码与项目主页",
                        onClick = { showPlaceholder(context, "项目地址") },
                    )
                    AboutSettingItem(
                        headlineText = "反馈与建议",
                        supportingText = "提交问题或功能建议",
                        onClick = { showPlaceholder(context, "反馈与建议") },
                    )
                }
                AboutSection(topLabel = "致谢", containerAlpha = containerAlpha) {
                    AboutSettingItem(
                        headlineText = "致谢",
                        supportingText = "HyperMusicCover、HyperModifier、Tomato 等项目的取用清单",
                        onClick = { context.openDetail(DetailDestination.Credits) },
                    )
                }
                AboutSection(topLabel = "使用的库", containerAlpha = containerAlpha) {
                    AboutData.featuredLibraries.forEach { library ->
                        AboutSettingItem(
                            headlineText = library.name,
                            supportingText = "${library.version} · ${library.license}",
                            // 点了就打开这个库自己的上游页面。之前六行全都跳到许可证列表页，
                            // 点「MIUIX Compose」还要在列表里自己找一遍，等于点了没用。
                            onClick = { uriHandler.openUri(library.website) },
                        )
                    }
                }
                AboutSection(topLabel = "开源许可", containerAlpha = containerAlpha) {
                    AboutSettingItem(
                        headlineText = AboutData.applicationLicenseTitle,
                        supportingText = AboutData.applicationLicenseSummary,
                        onClick = {
                            context.openLicenseText(LicenseDocument.ApplicationAgpl)
                        },
                    )
                    AboutSettingItem(
                        headlineText = "第三方许可证",
                        supportingText = "查看所用开源组件的版本与许可证",
                        onClick = { context.openDetail(DetailDestination.License) },
                    )
                }
            }
            // 与 HyperModifier 的顶栏材质一致：顶部 94% 不透明的渐变遮罩向下淡出。
            // 这层不依赖运行时模糊，设备不支持模糊时正文也不会裸露在返回键下方。
            if (progress > 0f) {
                Box(
                    modifier = Modifier
                        .align(Alignment.TopCenter)
                        .fillMaxWidth()
                        .height(AboutTopBarScrimHeight)
                        .background(
                            Brush.verticalGradient(
                                // 顶栏 64dp 内保持接近实底，向下 48dp 柔和淡出。
                                0f to MiuixTheme.colorScheme.surface.copy(alpha = 0.95f * progress),
                                0.57f to MiuixTheme.colorScheme.surface.copy(alpha = 0.92f * progress),
                                1f to Color.Transparent,
                            ),
                        ),
                )
            }
        }
    }
}

/** 顶栏遮罩高度：64dp 栏高 + 48dp 淡出区，对应参考实现的顶栏材质厚度。 */
private val AboutTopBarScrimHeight = 112.dp

@Composable
private fun AboutTopBar(onBack: () -> Unit) {
    // HyperModifier 的关于页没有标题；这里只增加二级页所需的返回按钮。
    Box(modifier = Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
        SmallTopAppBar(
            title = "",
            modifier = Modifier.centerPageWidth(),
            color = Color.Transparent,
            navigationIcon = { PageBackButton(onBack) },
        )
    }
}

/** 与 HyperModifier AboutAppHeader 一致：404dp 总高、180dp 顶部留白、96dp 图标。 */
@Composable
private fun AboutAppHeader() {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .height(404.dp)
            .padding(top = 180.dp, bottom = 28.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Box(
            modifier = Modifier
                .size(96.dp)
                .clip(RoundedCornerShape(28.dp))
                .background(colorResource(R.color.ic_launcher_background)),
            contentAlignment = Alignment.Center,
        ) {
            Image(
                painter = painterResource(R.drawable.ic_launcher_about),
                contentDescription = null,
                modifier = Modifier.fillMaxSize(),
                contentScale = ContentScale.Fit,
            )
        }
        Text(
            text = "番茄钟",
            style = MiuixTheme.textStyles.title1,
            fontWeight = FontWeight.Bold,
            textAlign = TextAlign.Center,
        )
        Text(
            text = "v${BuildConfig.VERSION_NAME}",
            color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
        )
    }
}

/** 直接借鉴 HyperModifier SettingsSection：24dp 圆角、半透明 surfaceContainer、红色分节标题。 */
@Composable
private fun AboutSection(
    topLabel: String,
    containerAlpha: Float,
    content: @Composable ColumnScope.() -> Unit,
) {
    val container = MiuixTheme.colorScheme.surfaceContainer
    Column(modifier = Modifier.fillMaxWidth().padding(vertical = 8.dp)) {
        Text(
            text = topLabel,
            color = MiuixTheme.colorScheme.primary,
            style = MiuixTheme.textStyles.footnote1,
            modifier = Modifier.padding(horizontal = 24.dp, vertical = 8.dp),
        )
        Surface(
            shape = RoundedCornerShape(24.dp),
            color = container.copy(alpha = container.alpha * containerAlpha),
        ) {
            Column(modifier = Modifier.fillMaxWidth(), content = content)
        }
    }
}

/** 与参考项目 SettingItem 一致的两行设置项；无分割线，支持可选点击动作。 */
@Composable
private fun AboutSettingItem(
    headlineText: String,
    supportingText: String,
    onClick: (() -> Unit)? = null,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .then(if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier)
            .padding(horizontal = 20.dp, vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = headlineText,
                style = MiuixTheme.textStyles.body1,
                color = MiuixTheme.colorScheme.onSurface,
            )
            if (supportingText.isNotBlank()) {
                Text(
                    text = supportingText,
                    color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                    style = MiuixTheme.textStyles.footnote1,
                    modifier = Modifier.padding(top = 3.dp),
                )
            }
        }
    }
}

/** 直接借鉴 HyperModifier AboutFloatingBackground 的三团动态径向柔光。 */
@Composable
private fun AboutFloatingBackground(modifier: Modifier = Modifier, alpha: Float) {
    val transition = rememberInfiniteTransition(label = "aboutFloatingBackground")
    val horizontalOffset = transition.animateFloat(
        initialValue = -0.12f,
        targetValue = 0.12f,
        animationSpec = infiniteRepeatable(tween(7_500, easing = LinearEasing), RepeatMode.Reverse),
        label = "aboutBackgroundHorizontalOffset",
    )
    val verticalOffset = transition.animateFloat(
        initialValue = 0.08f,
        targetValue = -0.08f,
        animationSpec = infiniteRepeatable(tween(5_600, easing = LinearEasing), RepeatMode.Reverse),
        label = "aboutBackgroundVerticalOffset",
    )
    val accentOffset = transition.animateFloat(
        initialValue = -0.08f,
        targetValue = 0.1f,
        animationSpec = infiniteRepeatable(tween(6_400, easing = LinearEasing), RepeatMode.Reverse),
        label = "aboutBackgroundAccentOffset",
    )
    val colors = MiuixTheme.colorScheme
    val primary = colors.primary.toVividGlowColor()
    val secondary = colors.primaryContainer.toVividGlowColor()
    val tertiary = colors.tertiaryContainer.toVividGlowColor()
    val surface = colors.surface
    // 参考项目三团柔光取 Material 的 primary/secondary/tertiary 三个色相；
    // 本项目只有番茄红一种强调色，浅色下三团同色叠加会整屏泛粉，故按比例压低。
    val glow = if (LocalIsDarkTheme.current) 1f else 0.55f

    Canvas(modifier) {
        drawRect(surface)
        if (alpha <= 0f) return@Canvas
        val radius = maxOf(size.width, size.height) * 0.9f
        fun center(x: Float, y: Float) = Offset(size.width * x, size.height * y)
        val first = center(0.18f + horizontalOffset.value, 0.22f + verticalOffset.value)
        val second = center(0.86f - horizontalOffset.value, 0.66f - verticalOffset.value)
        val third = center(0.52f + accentOffset.value, 0.96f - accentOffset.value)
        drawCircle(
            Brush.radialGradient(listOf(primary.copy(alpha = 0.22f * alpha * glow), Color.Transparent), first, radius),
            radius,
            first,
        )
        drawCircle(
            Brush.radialGradient(listOf(secondary.copy(alpha = 0.18f * alpha * glow), Color.Transparent), second, radius),
            radius * 0.86f,
            second,
        )
        drawCircle(
            Brush.radialGradient(listOf(tertiary.copy(alpha = 0.16f * alpha), Color.Transparent), third, radius * 0.7f),
            radius * 0.72f,
            third,
        )
    }
}

/** 与参考项目一致：提高柔光饱和度并调整亮度，让明暗主题下都能看见背景层次。 */
private fun Color.toVividGlowColor(): Color {
    val hsl = FloatArray(3)
    ColorUtils.colorToHSL(toArgb(), hsl)
    hsl[1] = (hsl[1] * 1.55f).coerceIn(0.56f, 0.92f)
    hsl[2] = if (hsl[2] < 0.5f) {
        (hsl[2] + 0.14f).coerceAtMost(0.68f)
    } else {
        (hsl[2] - 0.06f).coerceAtLeast(0.36f)
    }
    return Color(ColorUtils.HSLToColor(hsl))
}

private fun showPlaceholder(context: Context, title: String) {
    Toast.makeText(context, "「$title」内容待补充", Toast.LENGTH_SHORT).show()
}
