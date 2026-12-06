package io.github.fernbyte2.pomora.ui.settings

import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.fernbyte2.pomora.PomoraApplication
import io.github.fernbyte2.pomora.R
import io.github.fernbyte2.pomora.theme.ThemeMode
import io.github.fernbyte2.pomora.ui.util.PageScaffold
import io.github.fernbyte2.pomora.ui.util.nextCard
import top.yukonga.miuix.kmp.basic.Card
import top.yukonga.miuix.kmp.basic.SmallTitle
import top.yukonga.miuix.kmp.preference.WindowDropdownPreference

/**
 * 主题页（二级）：设置 → 主题。
 */
@Composable
fun ThemeScreen(onBack: () -> Unit) {
    val app = LocalContext.current.applicationContext as PomoraApplication
    val themeMode by app.themeMode.collectAsStateWithLifecycle()
    val resources = LocalResources.current

    PageScaffold(title = stringResource(R.string.theme_title), onBack = onBack) {
        item(key = "theme") {
            SmallTitle(stringResource(R.string.theme_section_appearance))
            Card(modifier = Modifier.nextCard().fillMaxWidth()) {
                WindowDropdownPreference(
                    title = stringResource(R.string.theme_mode_title),
                    summary = stringResource(R.string.theme_mode_summary),
                    items = ThemeMode.entries.map { resources.getString(it.labelRes) },
                    selectedIndex = ThemeMode.entries.indexOf(themeMode),
                    onSelectedIndexChange = { index ->
                        app.setThemeMode(ThemeMode.entries[index])
                    },
                )
            }
        }
    }
}
