package io.github.fernbyte2.pomora.ui.settings

import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.fernbyte2.pomora.PomoraApplication
import io.github.fernbyte2.pomora.R
import io.github.fernbyte2.pomora.settings.AppLanguage
import io.github.fernbyte2.pomora.ui.util.PageScaffold
import io.github.fernbyte2.pomora.ui.util.nextCard
import top.yukonga.miuix.kmp.basic.BasicComponent
import top.yukonga.miuix.kmp.basic.Card
import top.yukonga.miuix.kmp.basic.SmallTitle
import top.yukonga.miuix.kmp.preference.CheckboxPreference

/**
 * 语言选择二级页。
 */
@Composable
fun LanguageScreen(onBack: () -> Unit) {
    val context = LocalContext.current
    val app = context.applicationContext as PomoraApplication
    val language by app.language.collectAsStateWithLifecycle()

    PageScaffold(title = stringResource(R.string.language_title), onBack = onBack) {
        item(key = "language") {
            SmallTitle(stringResource(R.string.language_section_interface))
            Card(modifier = Modifier.nextCard().fillMaxWidth()) {
                AppLanguage.entries.forEach { item ->
                    CheckboxPreference(
                        title = item.nativeLabel
                            ?: stringResource(R.string.language_follow_system),
                        summary = if (item == AppLanguage.System) {
                            stringResource(R.string.language_follow_system_summary)
                        } else {
                            null
                        },
                        checked = item == language,
                        onCheckedChange = { app.setLanguage(item) },
                    )
                }
            }
        }

        item(key = "more") {
            Card(modifier = Modifier.nextCard().fillMaxWidth()) {
                BasicComponent(
                    title = stringResource(R.string.language_more_title),
                    summary = stringResource(R.string.language_more_summary),
                )
            }
        }
    }
}
