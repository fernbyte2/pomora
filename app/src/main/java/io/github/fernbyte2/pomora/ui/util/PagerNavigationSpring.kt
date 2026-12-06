package io.github.fernbyte2.pomora.ui.util

import androidx.compose.animation.core.SpringSpec
import androidx.compose.animation.core.spring
import kotlin.math.sqrt

/**
 * 换页用的弹簧曲线，与 HyperMusicCover 完全一致（stiffness 322.2，阻尼比按临界阻尼算得 0.9）。
 *
 * 用它而不是 Material 默认的 tween：弹簧起步就快、尾段自然收住，
 * 手指划过之后继续滑到下一格时不会出现"先顿一下再匀速走"的观感。
 */
internal val PagerNavigationSpringSpec: SpringSpec<Float> = spring(
    stiffness = 322.2f,
    dampingRatio = 32.31f / (2f * sqrt(322.2f)),
    visibilityThreshold = 0.5f
)
