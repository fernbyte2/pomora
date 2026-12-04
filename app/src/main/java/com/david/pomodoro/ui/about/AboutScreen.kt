/*
 * Visual layout and scroll fade thresholds adapted from HyperNavBar
 * (https://github.com/HyperNavBar/HyperNavBar), licensed under the Apache License, Version 2.0.
 *
 * Changes in Pomodoro: retained finalized Pomodoro 'A' icon resource, replaced placeholder Toasts
 * with real destinations/hidden entries, gated OS3 shader animation on RESUMED lifecycle and
 * visibility, and ensured at most one LayerBackdrop is active at any scroll phase.
 */
package com.david.pomodoro.ui.about

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.add
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBars
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.res.colorResource
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.david.pomodoro.BuildConfig
import com.david.pomodoro.DetailDestination
import com.david.pomodoro.R
import com.david.pomodoro.openDetail
import com.david.pomodoro.openLicenseText
import com.david.pomodoro.theme.isInMiuixDarkTheme
import com.david.pomodoro.ui.effect.BgEffectBackground
import com.david.pomodoro.ui.glass.LocalBlurEnabled
import com.david.pomodoro.ui.util.BlurredBar
import com.david.pomodoro.ui.util.ColorBlendToken
import com.david.pomodoro.ui.util.HmcStyleTokens
import com.david.pomodoro.ui.util.PageBackButton
import com.david.pomodoro.ui.util.centerPageWidth
import com.david.pomodoro.ui.util.nextCard
import com.david.pomodoro.ui.util.pageScrollModifiers
import com.david.pomodoro.ui.util.rememberBlurBackdrop
import top.yukonga.miuix.kmp.basic.BasicComponent
import top.yukonga.miuix.kmp.basic.Card
import top.yukonga.miuix.kmp.basic.CardDefaults
import top.yukonga.miuix.kmp.basic.MiuixScrollBehavior
import top.yukonga.miuix.kmp.basic.Scaffold
import top.yukonga.miuix.kmp.basic.SmallTopAppBar
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.blur.BlurColors
import top.yukonga.miuix.kmp.blur.BlurDefaults
import top.yukonga.miuix.kmp.blur.LayerBackdrop
import top.yukonga.miuix.kmp.blur.layerBackdrop
import top.yukonga.miuix.kmp.blur.textureBlur
import top.yukonga.miuix.kmp.preference.ArrowPreference
import top.yukonga.miuix.kmp.squircle.squircleClip
import top.yukonga.miuix.kmp.theme.MiuixTheme
import kotlin.math.abs

/**
 * 关于页样板（设置 → 关于番茄钟）。
 *
 * 对齐 HyperMusicCover `AboutPage` 视觉规范：
 * - 顶部 100dp 超椭圆（圆角 28dp）A 图标 + 约 52dp 顶部留白；
 * - OS3 动态渐变背景，仅在页面处于前台可见且尚未完全滚出时运行动画；
 * - 顶部 `logoSpacer` 驱动滚动进度，版本号（0.05..0.20）、标题（0.20..0.35）、图标（0.35..0.50）分段淡出并轻微缩小；
 * - 16dp 圆角分组卡片，支持模糊时对渐变背景做 `textureBlur`，折叠后或不支持模糊时退回实色 `surfaceContainer`；
 * - 任意时刻最多只激活一张 `LayerBackdrop`（头部展开期采样背景渐变，卡片到达顶栏后切换为顶栏渐进模糊）。
 */
@Composable
fun AboutScreen(
    onBack: () -> Unit,
    isBlurEnabled: Boolean = LocalBlurEnabled.current,
    isCurrent: () -> Boolean = { true },
) {
    val context = LocalContext.current
    val uriHandler = LocalUriHandler.current
    val density = LocalDensity.current
    val isDark = isInMiuixDarkTheme()
    val scrollBehavior = MiuixScrollBehavior()
    val lazyListState = rememberLazyListState()

    val lifecycleOwner = LocalLifecycleOwner.current
    val lifecycleState by lifecycleOwner.lifecycle.currentStateFlow.collectAsStateWithLifecycle()

    val scrollProgress by remember {
        derivedStateOf {
            when {
                lazyListState.firstVisibleItemIndex > 0 -> 1f
                else -> {
                    val spacer = lazyListState.layoutInfo.visibleItemsInfo
                        .firstOrNull { it.key == "logoSpacer" }
                    if (spacer != null && spacer.size > 0) {
                        (lazyListState.firstVisibleItemScrollOffset.toFloat() / spacer.size)
                            .coerceIn(0f, 1f)
                    } else {
                        0f
                    }
                }
            }
        }
    }

    val collapsed by remember { derivedStateOf { scrollProgress >= 1f } }
    val backdrop = rememberBlurBackdrop(isBlurEnabled)
    val blurCapable = isBlurEnabled && backdrop != null

    // 单一活跃 backdrop：展开期（scrollProgress < 1f）用于卡片模糊背景渐变；
    // 折叠期（scrollProgress == 1f，背景渐变已完全淡出）切换给顶栏渐进模糊采样列表正文。
    val topBarBlurActive = blurCapable && collapsed
    val cardBlurBackdrop = if (blurCapable && !collapsed) backdrop else null

    val isForegroundVisible = isCurrent() &&
        lifecycleState.isAtLeast(Lifecycle.State.RESUMED) &&
        !collapsed

    val cardBlend = if (isDark) {
        ColorBlendToken.OverlayThinDark
    } else {
        ColorBlendToken.PuredRegularLight
    }
    val cardBlurColors = BlurDefaults.blurColors(blendColors = cardBlend)

    var logoHeightDp by remember { mutableStateOf(210.dp) }
    val appName = stringResource(R.string.app_name)
    val versionText = "v${BuildConfig.VERSION_NAME}"

    Scaffold(
        popupHost = {},
        containerColor = Color.Transparent,
        topBar = {
            val nonBlurBarAlpha = ((scrollProgress - 0.75f) / 0.25f).coerceIn(0f, 1f)
            val barColor = when {
                topBarBlurActive -> Color.Transparent
                !blurCapable -> MiuixTheme.colorScheme.surface.copy(alpha = nonBlurBarAlpha)
                collapsed -> MiuixTheme.colorScheme.surface
                else -> Color.Transparent
            }
            val titleAlpha = ((scrollProgress - 0.35f) / 0.65f).coerceIn(0f, 1f)
            BlurredBar(
                backdrop = backdrop,
                blurEnabled = topBarBlurActive,
                scrollBehavior = scrollBehavior,
            ) {
                Box(
                    modifier = Modifier.fillMaxWidth(),
                    contentAlignment = Alignment.Center,
                ) {
                    SmallTopAppBar(
                        title = "关于",
                        modifier = Modifier.centerPageWidth(),
                        scrollBehavior = scrollBehavior,
                        color = barColor,
                        titleColor = MiuixTheme.colorScheme.onSurface.copy(alpha = titleAlpha),
                        navigationIcon = { PageBackButton(onBack) },
                    )
                }
            }
        },
        contentWindowInsets = WindowInsets.systemBars
            .add(WindowInsets.displayCutout)
            .only(WindowInsetsSides.Horizontal),
    ) { innerPadding ->
        val topBarInset = innerPadding.calculateTopPadding()
        val bottomInset = innerPadding.calculateBottomPadding() +
            WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()

        val topBarBackdrop = backdrop?.takeIf { topBarBlurActive }

        Box(
            modifier = Modifier
                .fillMaxSize()
                .then(
                    if (topBarBackdrop != null) {
                        Modifier.layerBackdrop(topBarBackdrop)
                    } else {
                        Modifier
                    }
                ),
        ) {
            BgEffectBackground(
                isDark = isDark,
                dynamicBackground = isForegroundVisible,
                isFullSize = true,
                modifier = Modifier.fillMaxSize(),
                bgModifier = if (cardBlurBackdrop != null) {
                    Modifier.layerBackdrop(cardBlurBackdrop)
                } else {
                    Modifier
                },
                alpha = { 1f - scrollProgress },
            ) {
                Box(
                    modifier = Modifier.fillMaxSize(),
                    contentAlignment = Alignment.TopCenter,
                ) {
                    LazyColumn(
                        state = lazyListState,
                        overscrollEffect = null,
                        modifier = Modifier
                            .centerPageWidth()
                            .fillMaxSize()
                            .pageScrollModifiers(
                                showTopAppBar = true,
                                topAppBarScrollBehavior = scrollBehavior,
                            ),
                        contentPadding = PaddingValues(
                            top = topBarInset,
                            bottom = bottomInset,
                        ),
                    ) {
                        item(key = "logoSpacer") {
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(
                                        logoHeightDp +
                                            HmcStyleTokens.AboutHeaderTopPadding +
                                            40.dp +
                                            96.dp
                                    ),
                            )
                        }

                        item(key = "info") {
                            AboutFrostedCard(
                                backdrop = cardBlurBackdrop,
                                blurColors = cardBlurColors,
                            ) {
                                BasicComponent(
                                    title = "版本",
                                    summary = "$versionText (${BuildConfig.VERSION_CODE})",
                                )
                                BasicComponent(
                                    title = "包名",
                                    summary = BuildConfig.APPLICATION_ID,
                                )
                            }
                        }

                        item(key = "credits") {
                            AboutFrostedCard(
                                backdrop = cardBlurBackdrop,
                                blurColors = cardBlurColors,
                            ) {
                                ArrowPreference(
                                    title = "致谢",
                                    summary = "HyperMusicCover、HyperNavBar、HyperModifier、Tomato 等项目的取用清单",
                                    onClick = { context.openDetail(DetailDestination.Credits) },
                                )
                            }
                        }

                        item(key = "libraries") {
                            AboutFrostedCard(
                                backdrop = cardBlurBackdrop,
                                blurColors = cardBlurColors,
                            ) {
                                AboutData.featuredLibraries.forEach { library ->
                                    ArrowPreference(
                                        title = library.name,
                                        summary = "${library.version} · ${library.license}",
                                        onClick = { uriHandler.openUri(library.website) },
                                    )
                                }
                            }
                        }

                        item(key = "licenses") {
                            AboutFrostedCard(
                                backdrop = cardBlurBackdrop,
                                blurColors = cardBlurColors,
                            ) {
                                ArrowPreference(
                                    title = AboutData.applicationLicenseTitle,
                                    summary = AboutData.applicationLicenseSummary,
                                    onClick = {
                                        context.openLicenseText(LicenseDocument.ApplicationAgpl)
                                    },
                                )
                                ArrowPreference(
                                    title = "第三方许可证",
                                    summary = "查看所用开源组件的版本与许可证",
                                    onClick = { context.openDetail(DetailDestination.License) },
                                )
                            }
                        }
                    }

                    // 悬浮头部：随滚动按三段阈值依次淡出（版本号 -> 标题 -> 图标）
                    Column(
                        modifier = Modifier
                            .centerPageWidth()
                            .padding(
                                top = topBarInset + 40.dp + HmcStyleTokens.AboutHeaderTopPadding,
                                start = 24.dp,
                                end = 24.dp,
                            )
                            .onSizeChanged { size ->
                                val measured = with(density) { size.height.toDp() }
                                if (abs(measured.value - logoHeightDp.value) >= 1f) {
                                    logoHeightDp = measured
                                }
                            },
                        horizontalAlignment = Alignment.CenterHorizontally,
                    ) {
                        Box(
                            contentAlignment = Alignment.Center,
                            modifier = Modifier
                                .size(HmcStyleTokens.AboutIconSize)
                                .graphicsLayer {
                                    val iconProgress =
                                        ((scrollProgress - 0.35f) / 0.15f).coerceIn(0f, 1f)
                                    alpha = 1f - iconProgress
                                    scaleX = 1f - iconProgress * 0.05f
                                    scaleY = 1f - iconProgress * 0.05f
                                }
                                .squircleClip(cornerRadius = HmcStyleTokens.AboutIconCornerRadius)
                                .background(colorResource(R.color.ic_launcher_background)),
                        ) {
                            Image(
                                painter = painterResource(R.drawable.ic_launcher_about),
                                contentDescription = null,
                                modifier = Modifier.fillMaxSize(),
                                contentScale = ContentScale.Fit,
                            )
                        }

                        Text(
                            text = appName,
                            color = MiuixTheme.colorScheme.onBackground,
                            fontWeight = FontWeight.Bold,
                            fontSize = 35.sp,
                            textAlign = TextAlign.Center,
                            modifier = Modifier
                                .padding(top = 12.dp, bottom = 5.dp)
                                .graphicsLayer {
                                    val nameProgress =
                                        ((scrollProgress - 0.20f) / 0.15f).coerceIn(0f, 1f)
                                    alpha = 1f - nameProgress
                                    scaleX = 1f - nameProgress * 0.05f
                                    scaleY = 1f - nameProgress * 0.05f
                                },
                        )

                        Text(
                            text = versionText,
                            color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                            style = MiuixTheme.textStyles.body2,
                            textAlign = TextAlign.Center,
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(vertical = 4.dp)
                                .graphicsLayer {
                                    val versionProgress =
                                        ((scrollProgress - 0.05f) / 0.15f).coerceIn(0f, 1f)
                                    alpha = 1f - versionProgress
                                    scaleX = 1f - versionProgress * 0.05f
                                    scaleY = 1f - versionProgress * 0.05f
                                },
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun AboutFrostedCard(
    backdrop: LayerBackdrop?,
    blurColors: BlurColors,
    content: @Composable ColumnScope.() -> Unit,
) {
    val shape = remember { RoundedCornerShape(HmcStyleTokens.CardCornerRadius) }
    Card(
        modifier = Modifier
            .nextCard()
            .fillMaxWidth()
            .then(
                if (backdrop != null) {
                    Modifier.textureBlur(
                        backdrop = backdrop,
                        shape = shape,
                        blurRadius = HmcStyleTokens.AboutCardBlurRadius,
                        noiseCoefficient = BlurDefaults.NoiseCoefficient,
                        colors = blurColors,
                    )
                } else {
                    Modifier
                }
            ),
        cornerRadius = HmcStyleTokens.CardCornerRadius,
        colors = CardDefaults.defaultColors(
            color = if (backdrop != null) {
                Color.Transparent
            } else {
                MiuixTheme.colorScheme.surfaceContainer
            },
            contentColor = Color.Transparent,
        ),
        content = content,
    )
}
