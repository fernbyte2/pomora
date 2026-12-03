package com.david.pomodoro.ui.util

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
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.systemBars
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.runtime.Composable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.unit.dp
import com.david.pomodoro.ui.glass.Glass
import com.david.pomodoro.ui.navigation.LocalBottomBarInset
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
import top.yukonga.miuix.kmp.icon.extended.ChevronBackward
import top.yukonga.miuix.kmp.theme.MiuixTheme
import top.yukonga.miuix.kmp.utils.overScrollVertical
import top.yukonga.miuix.kmp.utils.scrollEndHaptic

/**
 * 页面骨架：可折叠大标题 + 渐进模糊顶栏 + LazyColumn。
 *
 * 结构照搬 HyperMusicCover 的 PageScaffold：
 * - 标题用 `TopAppBar`（展开是大标题 title1，上滑收起为居中小标题），由 `MiuixScrollBehavior` 驱动；
 * - 顶栏背后用页面内容层做渐进模糊，滚动时内容从栏下穿过；
 * - 内容用 LazyColumn，`overscrollEffect = null` + miuix 阻尼回弹（两者不能混用）。
 *
 * 宽屏（横屏 / 平板 / 折叠屏展开）时，列表与顶栏一起收进 [PageLayout.ContentMaxWidth] 并居中：
 * 1080p 横屏有 900dp 宽，卡片拉满屏宽既难读，标题和正文左右边距也会被扯得很怪。
 *
 * 页面内部只需关心往列表里放什么：分节用 `SmallTitle`，卡片用 [firstCard] / [nextCard]。
 */
@Composable
fun PageScaffold(
    title: String,
    modifier: Modifier = Modifier,
    onBack: (() -> Unit)? = null,
    actions: @Composable RowScope.() -> Unit = {},
    content: LazyListScope.() -> Unit,
) {
    val scrollBehavior = MiuixScrollBehavior()
    // 一个页面只录一张背景层：顶栏与内容共用，顶栏才能糊到真正的内容。
    val backdrop = rememberPageBackdrop()
    val barColor = if (backdrop != null) Color.Transparent else MiuixTheme.colorScheme.surface
    // 顶栏没被内容顶上去时（列表在顶部、标题还展开着），栏下没有东西要糊，
    // 这时挂一层全宽 RuntimeShader 纯属浪费 —— 每页一份、pager 里还常驻两页。
    // 用 derivedStateOf 读 collapsedFraction：只有「有没有开始收起」这个布尔值变了才重组。
    val barOverlapsContent by remember(scrollBehavior) {
        derivedStateOf {
            val state = scrollBehavior.state
            state.heightOffsetLimit > 0f && state.heightOffset / state.heightOffsetLimit > 0f
        }
    }

    Scaffold(
        modifier = modifier,
        // 弹窗/下拉由根 Scaffold（PomodoroApp）托管，页面内不再重复挂一个 host。
        popupHost = {},
        containerColor = Color.Transparent,
        topBar = {
            BlurredPageBar(backdrop, enabled = barOverlapsContent) {
                // 顶栏与列表同宽同左缘，否则宽屏下标题会跑到屏幕最左边而内容是居中的。
                Box(
                    modifier = Modifier.fillMaxWidth(),
                    contentAlignment = Alignment.Center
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
        // 一级页有悬浮 Tab 栏（LocalBottomBarInset 已含手势条），二级页没有，得自己补系统的底部 inset。
        val navBarInset = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
        val bottomInset = maxOf(LocalBottomBarInset.current, navBarInset)
        // 只有顶栏确实压着内容时，才需要把页面内容录进一张离屏层给顶栏采样。
        // 平时（列表在顶部、翻页动画中）这一层是纯浪费：整页内容要多走一遍离屏合成，
        // 而 pager 滑动时相邻两页都在画，等于每帧多合成两屏。
        val contentLayer = if (backdrop != null && barOverlapsContent) backdrop else null
        Box(
            modifier = Modifier
                .fillMaxSize()
                .then(if (contentLayer != null) Modifier.layerBackdrop(contentLayer) else Modifier),
            contentAlignment = Alignment.TopCenter
        ) {
            LazyColumn(
                overscrollEffect = null,
                modifier = Modifier
                    .centerPageWidth()
                    .fillMaxHeight()
                    .pageScrollModifiers(scrollBehavior),
                contentPadding = PaddingValues(
                    top = innerPadding.calculateTopPadding(),
                    bottom = innerPadding.calculateBottomPadding() + bottomInset,
                ),
                content = content,
            )
        }
    }
}

/** 顶栏底下的渐进模糊条：从顶部最强，向下渐隐到清晰。参数与 HyperMusicCover 一致。 */
@Composable
fun BlurredPageBar(
    backdrop: LayerBackdrop?,
    enabled: Boolean = true,
    content: @Composable () -> Unit,
) {
    Box {
        if (backdrop != null && enabled) {
            Box(
                modifier = Modifier
                    .matchParentSize()
                    .progressiveTextureBlur(
                        backdrop = backdrop,
                        shape = RectangleShape,
                        gradient = ProgressiveBlur.Top.copy(curve = PageBarBlur.GradientCurve),
                        blurRadius = PageBarBlur.BlurRadius,
                        colors = BlurDefaults.blurColors(
                            blendColors = listOf(
                                BlendColorEntry(
                                    MiuixTheme.colorScheme.surface.copy(PageBarBlur.SurfaceAlpha)
                                )
                            )
                        ),
                    )
            )
        } else if (backdrop != null) {
            // 没在滚：栏下没有内容穿过，铺一层实色底就够了，省掉整条全宽 RuntimeShader。
            Box(
                modifier = Modifier
                    .matchParentSize()
                    .background(MiuixTheme.colorScheme.surface)
            )
        }
        content()
    }
}

/** 记录页面内容层（先铺底色再录内容），供顶栏模糊采样。API 33 以下返回 null，顶栏退回实色。 */
@Composable
fun rememberPageBackdrop(): LayerBackdrop? {
    if (!Glass.supportsBlur) return null
    val surface = MiuixTheme.colorScheme.surface
    return rememberLayerBackdrop {
        drawRect(surface)
        drawContent()
    }
}

private object PageBarBlur {
    /** 模糊半径（dp），取模糊最强处的强度。 */
    const val BlurRadius = 15f

    /** 渐变曲线指数：>1 让模糊更快衰减到清晰端。 */
    const val GradientCurve = 10f

    /** 顶栏底色混合透明度，越大栏越实。 */
    const val SurfaceAlpha = 0.3f
}

/**
 * 宽屏下收窄到 [PageLayout.ContentMaxWidth] 并居中，窄屏占满宽度。
 *
 * 先 `widthIn` 再 `fillMaxWidth`：外层限死上限，内层再填满这个上限。
 * 顺序反过来（先 fillMaxWidth）内层会被外面的约束钉死成全屏宽，`widthIn` 不起作用。
 */
fun Modifier.centerPageWidth(): Modifier = this
    .widthIn(max = PageLayout.ContentMaxWidth)
    .fillMaxWidth()

fun Modifier.pageScrollModifiers(scrollBehavior: ScrollBehavior): Modifier = this
    .scrollEndHaptic()
    .overScrollVertical()
    .nestedScroll(scrollBehavior.nestedScrollConnection)

/** 返回按钮（二级页面用）。 */
@Composable
fun PageBackButton(onBack: () -> Unit) {
    IconButton(onClick = onBack) {
        Icon(
            imageVector = MiuixIcons.ChevronBackward,
            contentDescription = "返回",
            tint = MiuixTheme.colorScheme.onBackground
        )
    }
}

/**
 * 卡片间距：miuix 示例里的唯一一套（首块四周 12，其后每块左右 12、下 12）。
 * `SmallTitle` 自带 8dp 上下内边距，所以有分节标题时一律用 [nextCard]。
 */
internal fun Modifier.firstCard(): Modifier = padding(12.dp)

internal fun Modifier.nextCard(): Modifier = padding(horizontal = 12.dp).padding(bottom = 12.dp)
