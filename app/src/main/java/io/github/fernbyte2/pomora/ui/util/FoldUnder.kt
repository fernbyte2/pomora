package io.github.fernbyte2.pomora.ui.util

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.MutableTransitionState
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember

/**
 * 主开关底下挂着的行：开关打开时展开在它下面，关闭时折叠收起（不是变灰）。
 *
 * 抄自 HyperMusicCover 的同名工具：折叠而不是禁用，卡片自己说明了"为什么没有"。
 * [visible] 第一次赋值时直接落位，之后的变化才走动画，避免进页面就播一次展开。
 */
@Composable
internal fun FoldUnder(
    visible: Boolean,
    content: @Composable () -> Unit,
) {
    // 初值直接落位，之后只改 targetState，才会走展开/收起动画。
    val state = remember { MutableTransitionState(visible) }
    state.targetState = visible
    AnimatedVisibility(
        visibleState = state,
        enter = fadeIn() + expandVertically(),
        exit = fadeOut() + shrinkVertically(),
    ) {
        content()
    }
}
