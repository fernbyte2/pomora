package com.david.pomodoro.ui.settings

import androidx.compose.foundation.layout.Column
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.david.pomodoro.PomodoroApplication
import com.david.pomodoro.settings.AppLanguage
import com.david.pomodoro.ui.util.PageScaffold
import com.david.pomodoro.ui.util.nextCard
import top.yukonga.miuix.kmp.basic.Card
import top.yukonga.miuix.kmp.basic.SmallTitle
import top.yukonga.miuix.kmp.preference.ArrowPreference
import top.yukonga.miuix.kmp.preference.CheckboxPreference

/**
 * 语言选择二级页。
 *
 * 目前只有简体中文一种，但这一层照 Tomato 的形状做出来：
 * 一个列表页 + 每行一个语言，以后加语言只要往 [AppLanguage] 补枚举。
 * 真正切换 Locale 需要 `AppCompatDelegate.setApplicationLocales`，
 * 那要求 AppCompatActivity + 每种语言都有对应 values-* 资源，
 * 现阶段只有一个语言，先只做选择与持久化。
 */
@Composable
fun LanguageScreen(onBack: () -> Unit) {
    val context = LocalContext.current
    val app = context.applicationContext as PomodoroApplication
    val language by app.language.collectAsStateWithLifecycle()

    PageScaffold(title = "语言", onBack = onBack) {
        item(key = "language") {
            Column {
                SmallTitle("界面语言")
                Card(modifier = Modifier.nextCard()) {
                    AppLanguage.entries.forEach { item ->
                        CheckboxPreference(
                            title = item.label,
                            summary = if (item == AppLanguage.SimplifiedChinese) {
                                "当前唯一提供的语言"
                            } else {
                                null
                            },
                            checked = item == language,
                            onCheckedChange = { app.setLanguage(item) }
                        )
                    }
                }

                Card(modifier = Modifier.nextCard()) {
                    ArrowPreference(
                        title = "更多语言",
                        summary = "后续版本会补充",
                        onClick = { }
                    )
                }
            }
        }
    }
}
