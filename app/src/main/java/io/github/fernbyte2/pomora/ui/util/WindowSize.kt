package io.github.fernbyte2.pomora.ui.util

import androidx.compose.runtime.Composable
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.unit.dp

/**
 * 宽屏判定与页面内容的宽度上限。
 *
 * 横屏手机（1080x2400 转过来约 870dp 宽）、折叠屏展开、平板都算宽屏。
 * 这些设备上内容不再拉满整屏，而是居中收在 [ContentMaxWidth] 里留出两侧空白：
 * 一行文字横跨 870dp 很难读，卡片贴到屏幕边缘也会显得被"强行拉伸"。
 */
object PageLayout {
    /** 宽屏断点（Material 的 medium 宽度）。 */
    val WideBreakpoint = 600.dp

    /** 宽屏下页面内容（列表与顶栏标题）的最大宽度。 */
    val ContentMaxWidth = 680.dp
}

/** 当前窗口是否为宽屏（横屏 / 平板 / 折叠屏展开）。 */
@Composable
@ReadOnlyComposable
fun isWideLayout(): Boolean {
    val windowInfo = LocalWindowInfo.current
    val density = LocalDensity.current
    val widthDp = with(density) { windowInfo.containerSize.width.toDp() }
    return widthDp >= PageLayout.WideBreakpoint
}
