/*
 * Progressive top bar blur and scroll modifiers adapted from HyperNavBar
 * (https://github.com/HyperNavBar/HyperNavBar), licensed under the Apache License, Version 2.0.
 *
 * Changes in Pomora: unified PageScaffold around Miuix 0.9.4 public APIs, gated backdrop
 * recording on blur state and overlap so idle top-of-list pages do not record offscreen layers,
 * preserved wide-screen centering (`centerPageWidth`) and secondary-page system bottom insets.
 */
package io.github.fernbyte2.pomora.ui.util

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.add
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.systemBars
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import io.github.fernbyte2.pomora.R
import io.github.fernbyte2.pomora.ui.glass.Glass
import io.github.fernbyte2.pomora.ui.glass.LocalBlurEnabled
import io.github.fernbyte2.pomora.ui.navigation.LocalBottomBarInset
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.basic.IconButton
import top.yukonga.miuix.kmp.basic.MiuixScrollBehavior
import top.yukonga.miuix.kmp.basic.Scaffold
import top.yukonga.miuix.kmp.basic.ScrollBehavior
import top.yukonga.miuix.kmp.basic.TopAppBar
import top.yukonga.miuix.kmp.blur.BlendColorEntry
import top.yukonga.miuix.kmp.blur.BlurDefaults
import top.yukonga.miuix.kmp.blur.LayerBackdrop
import top.yukonga.miuix.kmp.blur.ProgressiveBlur
import top.yukonga.miuix.kmp.blur.layerBackdrop
import top.yukonga.miuix.kmp.blur.progressiveTextureBlur
import top.yukonga.miuix.kmp.blur.rememberLayerBackdrop
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.icon.extended.Back
import top.yukonga.miuix.kmp.theme.MiuixTheme
import top.yukonga.miuix.kmp.utils.overScrollVertical
import top.yukonga.miuix.kmp.utils.scrollEndHaptic

/**
 * 统一页面骨架：可折叠大标题 `TopAppBar` + `BlurredBar` + 单一内容 `LayerBackdrop` + `LazyColumn`。
 *
 * 契约：
 * - 单页最多只录制一张内容 backdrop，且仅在模糊开启、设备支持（API 33+）且顶栏开始折叠/与正文重叠时挂载；
 * - 顶栏与列表内容 inset 仅通过 `contentPadding` 传入，确保滚动内容可穿过顶栏与悬浮底栏下方供采样；
 * - `overscrollEffect = null` 与 Miuix `overScrollVertical()` 成套使用；
 * - 一级页读取 `LocalBottomBarInset`，二级页无悬浮底栏时自动补齐系统 `navigationBars` 底部 inset；
 * - 宽屏下沿用 [centerPageWidth] 居中收窄。
 */
@Composable
fun PageScaffold(
    title: String,
    modifier: Modifier = Modifier,
    isBlurEnabled: Boolean = LocalBlurEnabled.current,
    extraBottomPadding: Dp = 0.dp,
    listState: LazyListState = rememberLazyListState(),
    onBack: (() -> Unit)? = null,
    actions: @Composable RowScope.() -> Unit = {},
    floatingActionButton: @Composable () -> Unit = {},
    content: LazyListScope.() -> Unit,
) {
    val scrollBehavior = MiuixScrollBehavior()

    // 列表位于顶部且大标题完全展开时，顶栏下方尚无正文穿过，此时不创建/挂载离屏录制与全宽渐进模糊，
    // 直接使用与正文背景一致的实色 surface：既省去冷启动时为未滚动页面预分配 3 张离屏 GraphicsLayer，
    // 也省去空闲/横滑时的双倍合成，同时保证顶栏与背景零色差。
    val barOverlapsContent by remember(scrollBehavior) {
        derivedStateOf {
            val state = scrollBehavior.state
            state.collapsedFraction > 0f || state.overlappedFraction > 0f
        }
    }
    var hasEverOverlapped by remember { mutableStateOf(false) }
    if (barOverlapsContent && !hasEverOverlapped) {
        hasEverOverlapped = true
    }
    val backdrop = rememberBlurBackdrop(isBlurEnabled && hasEverOverlapped)
    val blurActive = isBlurEnabled && backdrop != null && barOverlapsContent
    val barColor = if (blurActive) Color.Transparent else MiuixTheme.colorScheme.surface

    Scaffold(
        modifier = modifier,
        popupHost = {},
        containerColor = Color.Transparent,
        floatingActionButton = floatingActionButton,
        topBar = {
            BlurredBar(
                backdrop = backdrop,
                blurEnabled = blurActive,
                scrollBehavior = scrollBehavior,
            ) {
                Box(
                    modifier = Modifier.fillMaxWidth(),
                    contentAlignment = Alignment.Center,
                ) {
                    TopAppBar(
                        title = title,
                        modifier = Modifier.centerPageWidth(),
                        color = barColor,
                        scrollBehavior = scrollBehavior,
                        navigationIcon = { if (onBack != null) PageBackButton(onBack) },
                        actions = actions,
                    )
                }
            }
        },
        contentWindowInsets = WindowInsets.systemBars
            .add(WindowInsets.displayCutout)
            .only(WindowInsetsSides.Horizontal),
    ) { innerPadding ->
        val navBarInset = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
        val bottomInset = maxOf(LocalBottomBarInset.current, navBarInset) + extraBottomPadding

        val activeBackdrop = backdrop?.takeIf { blurActive }

        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(MiuixTheme.colorScheme.surface)
                .then(if (activeBackdrop != null) Modifier.layerBackdrop(activeBackdrop) else Modifier),
            contentAlignment = Alignment.TopCenter,
        ) {
            LazyColumn(
                state = listState,
                overscrollEffect = null,
                modifier = Modifier
                    .centerPageWidth()
                    .fillMaxHeight()
                    .pageScrollModifiers(
                        showTopAppBar = true,
                        topAppBarScrollBehavior = scrollBehavior,
                    ),
                contentPadding = PaddingValues(
                    top = innerPadding.calculateTopPadding(),
                    bottom = innerPadding.calculateBottomPadding() + bottomInset,
                ),
                content = content,
            )
        }
    }
}

/**
 * 顶栏渐进模糊容器（对齐 HyperMusicCover `BlurredBar` 与 `TopBarBlurConfig`）。
 */
@Composable
fun BlurredBar(
    backdrop: LayerBackdrop?,
    blurEnabled: Boolean,
    scrollBehavior: ScrollBehavior? = null,
    content: @Composable () -> Unit,
) {
    val blurActive = blurEnabled && backdrop != null
    val scrollFadePx = with(LocalDensity.current) { TopBarBlurConfig.ScrollFadeDistance.toPx() }
    val surfaceColor = MiuixTheme.colorScheme.surface
    val blurBlendColors = remember(surfaceColor) {
        listOf(
            BlendColorEntry(
                color = surfaceColor.copy(TopBarBlurConfig.SurfaceAlpha),
            ),
        )
    }
    val blurColors = BlurDefaults.blurColors(blendColors = blurBlendColors)
    val gradient = remember { ProgressiveBlur.Top.copy(curve = TopBarBlurConfig.GradientCurve) }
    Box {
        if (blurActive) {
            Box(
                modifier = Modifier
                    .matchParentSize()
                    .graphicsLayer {
                        alpha = if (scrollFadePx > 0f) {
                            scrollBehavior?.state
                                ?.let { (-it.contentOffset / scrollFadePx).coerceIn(0f, 1f) }
                                ?: 1f
                        } else {
                            1f
                        }
                    }
                    .progressiveTextureBlur(
                        backdrop = backdrop,
                        shape = RectangleShape,
                        gradient = gradient,
                        blurRadius = TopBarBlurConfig.BlurRadius,
                        colors = blurColors,
                    ),
            )
        }
        content()
    }
}

/**
 * 创建页面内容采样图层（先铺不透明 `surface` 底色再录内容，防止文字模糊向透明像素晕染）。
 * 当模糊关闭或 API < 33 时返回 `null`，不分配无用图层。
 */
@Composable
fun rememberBlurBackdrop(isBlurEnabled: Boolean = LocalBlurEnabled.current): LayerBackdrop? {
    if (!isBlurEnabled || !Glass.supportsBlur) return null
    val surfaceColor = MiuixTheme.colorScheme.surface
    return rememberLayerBackdrop {
        drawRect(surfaceColor)
        drawContent()
    }
}

/**
 * 宽屏下收窄到 [PageLayout.ContentMaxWidth] 并居中，窄屏占满宽度。
 */
fun Modifier.centerPageWidth(): Modifier = this
    .widthIn(max = PageLayout.ContentMaxWidth)
    .fillMaxWidth()

/**
 * 列表标准滚动修饰符：触底触觉反馈 + Miuix 阻尼越界回弹 + 可选顶栏折叠联动。
 * 调用方的 `LazyColumn` 必须同时显式传入 `overscrollEffect = null`。
 */
fun Modifier.pageScrollModifiers(
    showTopAppBar: Boolean = true,
    topAppBarScrollBehavior: ScrollBehavior? = null,
): Modifier = this
    .scrollEndHaptic()
    .overScrollVertical()
    .then(
        if (showTopAppBar && topAppBarScrollBehavior != null) {
            Modifier.nestedScroll(topAppBarScrollBehavior.nestedScrollConnection)
        } else {
            Modifier
        }
    )

/**
 * 二级页统一返回按钮：使用 Miuix `Back` 图标并支持 RTL 水平镜像。
 */
@Composable
fun PageBackButton(onBack: () -> Unit) {
    IconButton(onClick = onBack) {
        val layoutDirection = LocalLayoutDirection.current
        Icon(
            modifier = Modifier.graphicsLayer {
                if (layoutDirection == LayoutDirection.Rtl) scaleX = -1f
            },
            imageVector = MiuixIcons.Back,
            contentDescription = stringResource(R.string.action_back),
            tint = MiuixTheme.colorScheme.onBackground,
        )
    }
}
