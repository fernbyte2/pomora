package com.david.pomodoro.ui.about

import androidx.compose.foundation.layout.Column
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalUriHandler
import com.david.pomodoro.openLicenseText
import com.david.pomodoro.ui.util.PageScaffold
import com.david.pomodoro.ui.util.nextCard
import top.yukonga.miuix.kmp.basic.Card
import top.yukonga.miuix.kmp.basic.SmallTitle
import top.yukonga.miuix.kmp.preference.ArrowPreference

/**
 * 第三方许可证页（关于 → 第三方许可证）。
 *
 * 版式照 HyperMusicCover 的 `LicensePage`：**所有组件只放一张 Card**，一行一个组件。
 * 那边的代码里留了这条决定的原因 —— 「a card per library was a column of
 * single-row islands」，每个库一张卡会变成一列孤岛，既占屏也看不出是一个整体。
 *
 * 每行的 summary 是「版本 · 许可证」，点击打开上游主页 —— 与参考项目一致：
 * 每一行都必须能点开，写一个点不动的条目等于没写。
 */
@Composable
fun LicenseScreen(onBack: () -> Unit) {
    val context = LocalContext.current
    val uriHandler = LocalUriHandler.current

    PageScaffold(title = "第三方许可证", onBack = onBack) {
        item(key = "libraries") {
            Column {
                SmallTitle("随应用分发的组件")
                Card(modifier = Modifier.nextCard()) {
                    AboutData.libraries.forEach { library ->
                        ArrowPreference(
                            title = library.name,
                            summary = "${library.version} · ${library.license}",
                            onClick = { uriHandler.openUri(library.website) },
                        )
                    }
                }
            }
        }
        item(key = "texts") {
            Column {
                SmallTitle("许可证全文")
                Card(modifier = Modifier.nextCard()) {
                    LicenseDocument.entries.forEach { document ->
                        ArrowPreference(
                            title = document.title,
                            summary = "应用内查看全文",
                            onClick = { context.openLicenseText(document) },
                        )
                    }
                }
            }
        }
    }
}
