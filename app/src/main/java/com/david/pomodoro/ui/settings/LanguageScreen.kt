package com.david.pomodoro.ui.settings

import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.david.pomodoro.PomodoroApplication
import com.david.pomodoro.settings.AppLanguage
import com.david.pomodoro.ui.util.PageScaffold
import com.david.pomodoro.ui.util.nextCard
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
    val app = context.applicationContext as PomodoroApplication
    val language by app.language.collectAsStateWithLifecycle()

    PageScaffold(title = "语言", onBack = onBack) {
        item(key = "language") {
            SmallTitle("界面语言")
            Card(modifier = Modifier.nextCard().fillMaxWidth()) {
                AppLanguage.entries.forEach { item ->
                    CheckboxPreference(
                        title = item.label,
                        summary = if (item == AppLanguage.SimplifiedChinese) {
                            "当前唯一提供的语言"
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
                    title = "更多语言",
                    summary = "后续版本会补充",
                )
            }
        }
    }
}
