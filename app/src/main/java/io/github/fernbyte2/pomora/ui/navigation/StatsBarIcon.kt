package io.github.fernbyte2.pomora.ui.navigation

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.path
import androidx.compose.ui.unit.dp

/**
 * 「统计」Tab 的图标：三根递增的柱状图。
 *
 * 为什么自己画而不是继续用 `MiuixIcons`：
 * 原先用的是 `MiuixIcons.Store`（一个购物袋），与统计语义完全不搭；
 * 而 miuix 0.9.4 的 `icon.extended` 包里 132 个图标**没有任何柱状图/折线趋势图**
 * （最近的候选 Report / Weeks / Months / Years 也都是别的形状），只能自绘一个。
 *
 * 几何：24×24 视口，三根柱子宽 4.8、圆角 1.4、间距 1.6，横向整体居中（左右各留 3.2）；
 * 底边统一落在 y=19.6，顶端 13.2 / 8.8 / 4.4 —— 高度 6.4 / 10.8 / 15.2，
 * 每级递增 4.4，纵向中心正好 12.0。
 * 与 miuix 那批图标一样用实心 `fill` 而不是描边，缩到 26dp 也不会糊成一团。
 */
val StatsBarIcon: ImageVector by lazy {
    ImageVector.Builder(
        name = "StatsBar",
        defaultWidth = 24.dp,
        defaultHeight = 24.dp,
        viewportWidth = 24f,
        viewportHeight = 24f,
    ).apply {
        // 三根柱子合成一条路径：同色填充、互不重叠，一次 drawPath 就画完。
        path(fill = SolidColor(Color.Black)) {
            roundedBar(left = 3.2f, top = 13.2f, bottom = 19.6f, radius = 1.4f)
            roundedBar(left = 9.6f, top = 8.8f, bottom = 19.6f, radius = 1.4f)
            roundedBar(left = 16.0f, top = 4.4f, bottom = 19.6f, radius = 1.4f)
        }
    }.build()
}

/** 柱宽 4.8；圆角用 `arcTo` 画四分之一椭圆，半径 [radius]。 */
private const val BAR_WIDTH = 4.8f

/**
 * 往当前路径里追加一根底边平齐的圆角竖柱。
 *
 * 顺时针一圈：左上圆角 → 右上圆角 → 右下圆角 → 左下圆角 → 闭合。
 * `arcTo` 的 `isPositiveArc = true` 在屏幕坐标系（y 向下）里正好是顺时针。
 */
private fun androidx.compose.ui.graphics.vector.PathBuilder.roundedBar(
    left: Float,
    top: Float,
    bottom: Float,
    radius: Float,
) {
    val right = left + BAR_WIDTH
    moveTo(left + radius, top)
    // 顶边 → 右上角
    lineTo(right - radius, top)
    arcTo(radius, radius, 0f, isMoreThanHalf = false, isPositiveArc = true, right, top + radius)
    // 右边 → 右下角
    lineTo(right, bottom - radius)
    arcTo(radius, radius, 0f, isMoreThanHalf = false, isPositiveArc = true, right - radius, bottom)
    // 底边 → 左下角
    lineTo(left + radius, bottom)
    arcTo(radius, radius, 0f, isMoreThanHalf = false, isPositiveArc = true, left, bottom - radius)
    // 左边 → 回到左上角
    lineTo(left, top + radius)
    arcTo(radius, radius, 0f, isMoreThanHalf = false, isPositiveArc = true, left + radius, top)
    close()
}
