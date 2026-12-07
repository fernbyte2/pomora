package io.github.fernbyte2.pomora.ui.about

import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.res.stringResource
import io.github.fernbyte2.pomora.R
import io.github.fernbyte2.pomora.openLicenseText
import io.github.fernbyte2.pomora.ui.util.PageScaffold
import io.github.fernbyte2.pomora.ui.util.nextCard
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

    PageScaffold(title = stringResource(R.string.license_title), onBack = onBack) {
        item(key = "libraries") {
            SmallTitle(stringResource(R.string.license_section_libraries))
            Card(modifier = Modifier.nextCard().fillMaxWidth()) {
                AboutData.libraries.forEach { library ->
                    val version = if (library.debugOnly) {
                        stringResource(R.string.about_debug_only, library.version)
                    } else {
                        library.version
                    }
                    ArrowPreference(
                        title = library.name,
                        summary = "$version · ${library.license}",
                        onClick = { runCatching { uriHandler.openUri(library.website) } },
                    )
                }
            }
        }

        item(key = "texts") {
            SmallTitle(stringResource(R.string.license_section_texts))
            Card(modifier = Modifier.nextCard().fillMaxWidth()) {
                LicenseDocument.entries.forEach { document ->
                    ArrowPreference(
                        title = document.title,
                        summary = stringResource(R.string.license_view_in_app),
                        onClick = { context.openLicenseText(document) },
                    )
                }
            }
        }
    }
}
