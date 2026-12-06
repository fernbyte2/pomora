package io.github.fernbyte2.pomora.ui.util

import androidx.compose.foundation.layout.padding
import androidx.compose.ui.Modifier

/**
 * 全局统一的卡片外边距规范（对齐 Miuix 示例与 HyperMusicCover `CardSpacing`）：
 * - 页面首张无标题卡片使用 [firstCard]，四边均为 12dp；
 * - 后续卡片或上方紧邻 `SmallTitle` 的卡片使用 [nextCard]，左右 12dp、底部 12dp（`SmallTitle` 自带纵向间距）。
 */
fun Modifier.firstCard(): Modifier =
    padding(HmcStyleTokens.CardOuterPadding)

fun Modifier.nextCard(): Modifier =
    padding(horizontal = HmcStyleTokens.CardOuterPadding)
        .padding(bottom = HmcStyleTokens.CardOuterPadding)
