package com.david.pomodoro.ui.about

import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalUriHandler
import com.david.pomodoro.ui.util.PageScaffold
import com.david.pomodoro.ui.util.firstCard
import com.david.pomodoro.ui.util.nextCard
import top.yukonga.miuix.kmp.basic.BasicComponent
import top.yukonga.miuix.kmp.basic.Card
import top.yukonga.miuix.kmp.basic.SmallTitle
import top.yukonga.miuix.kmp.preference.ArrowPreference

/**
 * 致谢页（关于 → 致谢）。
 *
 * 对齐 HyperMusicCover `CreditsPage` 的统一骨架：
 * - 首张说明卡使用 `Card(Modifier.firstCard()) + BasicComponent(summary = ...)`（16dp 圆角）；
 * - 各分组统一采用 `SmallTitle + Card(Modifier.nextCard()) + ArrowPreference`。
 */
@Composable
fun CreditsScreen(onBack: () -> Unit) {
    val uriHandler = LocalUriHandler.current

    PageScaffold(title = "致谢", onBack = onBack) {
        item(key = "intro") {
            Card(modifier = Modifier.firstCard().fillMaxWidth()) {
                BasicComponent(
                    summary = "番茄钟的界面、效果与计时模型有相当一部分来自下面这些项目。" +
                        "每一条都写明了取用的部分，点击可打开上游仓库核对。",
                )
            }
        }

        AboutData.creditGroups.forEach { group ->
            item(key = group.heading) {
                SmallTitle(text = group.heading)
                Card(modifier = Modifier.nextCard().fillMaxWidth()) {
                    group.credits.forEach { credit ->
                        ArrowPreference(
                            title = credit.name,
                            summary = credit.summary,
                            onClick = { uriHandler.openUri(credit.url) },
                        )
                    }
                }
            }
        }
    }
}
