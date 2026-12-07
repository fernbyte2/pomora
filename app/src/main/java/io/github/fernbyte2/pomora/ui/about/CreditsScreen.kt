package io.github.fernbyte2.pomora.ui.about

import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.res.stringResource
import io.github.fernbyte2.pomora.R
import io.github.fernbyte2.pomora.ui.util.PageScaffold
import io.github.fernbyte2.pomora.ui.util.firstCard
import io.github.fernbyte2.pomora.ui.util.nextCard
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

    PageScaffold(title = stringResource(R.string.credits_title), onBack = onBack) {
        item(key = "intro") {
            Card(modifier = Modifier.firstCard().fillMaxWidth()) {
                BasicComponent(
                    summary = stringResource(R.string.credits_intro),
                )
            }
        }

        AboutData.creditGroups.forEach { group ->
            item(key = group.key) {
                SmallTitle(text = stringResource(group.headingRes))
                Card(modifier = Modifier.nextCard().fillMaxWidth()) {
                    group.credits.forEach { credit ->
                        ArrowPreference(
                            title = credit.name,
                            summary = stringResource(credit.summaryRes),
                            onClick = { runCatching { uriHandler.openUri(credit.url) } },
                        )
                    }
                }
            }
        }
    }
}
