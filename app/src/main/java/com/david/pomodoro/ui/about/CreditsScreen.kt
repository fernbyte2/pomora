package com.david.pomodoro.ui.about

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.unit.dp
import com.david.pomodoro.ui.util.PageScaffold
import com.david.pomodoro.ui.util.nextCard
import top.yukonga.miuix.kmp.basic.Card
import top.yukonga.miuix.kmp.basic.SmallTitle
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.preference.ArrowPreference
import top.yukonga.miuix.kmp.theme.MiuixTheme

/**
 * 致谢页（关于 → 致谢）。
 *
 * 版式照 HyperMusicCover 的 `CreditsPage`：一句前言 + 每个分组一个 `SmallTitle` 加一张
 * `Card`，卡里每行 `ArrowPreference`（名字 + 取了什么 + 上游地址）。
 *
 * 那条注释里写死的规矩照抄：只列代码、设计或数据真的进了构建的项目，
 * 每行都说明**取了什么** —— 「感谢 X」后面什么都不写，读者既判断不了轻重也核对不了。
 */
@Composable
fun CreditsScreen(onBack: () -> Unit) {
    val uriHandler = LocalUriHandler.current

    PageScaffold(title = "致谢", onBack = onBack) {
        item(key = "intro") {
            Column {
                Surface(
                    modifier = Modifier.nextCard(),
                    shape = androidx.compose.foundation.shape.RoundedCornerShape(24.dp),
                    color = MiuixTheme.colorScheme.surfaceContainer,
                ) {
                    Text(
                        text = "番茄钟的界面、效果与计时模型有相当一部分来自下面这些项目。" +
                            "每一条都写明了取用的部分，点击可打开上游仓库核对。",
                        style = MiuixTheme.textStyles.footnote1,
                        color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                        modifier = Modifier.padding(horizontal = 20.dp, vertical = 14.dp),
                    )
                }
            }
        }
        AboutData.creditGroups.forEach { group ->
            item(key = group.heading) {
                Column {
                    SmallTitle(group.heading)
                    Card(modifier = Modifier.nextCard()) {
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
}
