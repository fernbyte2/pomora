package com.david.pomodoro.ui.about

import androidx.compose.foundation.layout.fillMaxWidth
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
 * 对齐 HyperMusicCover `LicensePage`：同组全部开源组件收纳于单张 `Card` 内，避免单行孤岛。
 */
@Composable
fun LicenseScreen(onBack: () -> Unit) {
    val context = LocalContext.current
    val uriHandler = LocalUriHandler.current

    PageScaffold(title = "第三方许可证", onBack = onBack) {
        item(key = "libraries") {
            SmallTitle("随应用分发的组件")
            Card(modifier = Modifier.nextCard().fillMaxWidth()) {
                AboutData.libraries.forEach { library ->
                    ArrowPreference(
                        title = library.name,
                        summary = "${library.version} · ${library.license}",
                        onClick = { uriHandler.openUri(library.website) },
                    )
                }
            }
        }

        item(key = "texts") {
            SmallTitle("许可证全文")
            Card(modifier = Modifier.nextCard().fillMaxWidth()) {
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
