package com.david.pomodoro.ui.settings

import androidx.compose.foundation.layout.Column
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.david.pomodoro.PomodoroApplication
import com.david.pomodoro.theme.ThemeMode
import com.david.pomodoro.ui.util.PageScaffold
import com.david.pomodoro.ui.util.nextCard
import top.yukonga.miuix.kmp.basic.Card
import top.yukonga.miuix.kmp.basic.SmallTitle
import top.yukonga.miuix.kmp.preference.WindowDropdownPreference

/**
 * 主题页（二级）：设置 → 主题。
 *
 * 照 HyperMusicCover 的做法，把「所有会重绘界面的选项」收进单独一页：
 * 设置页只留一行入口，主题页里用下拉选项切换明暗模式。
 */
@Composable
fun ThemeScreen(onBack: () -> Unit) {
    val app = LocalContext.current.applicationContext as PomodoroApplication
    val themeMode by app.themeMode.collectAsStateWithLifecycle()

    PageScaffold(title = "主题", onBack = onBack) {
        item(key = "theme") {
            Column {
                SmallTitle("外观")
                Card(modifier = Modifier.nextCard()) {
                    WindowDropdownPreference(
                        title = "主题模式",
                        summary = "决定整个应用的明暗配色",
                        items = ThemeMode.entries.map { it.label },
                        selectedIndex = ThemeMode.entries.indexOf(themeMode),
                        onSelectedIndexChange = { index ->
                            app.setThemeMode(ThemeMode.entries[index])
                        }
                    )
                }
            }
        }
    }
}
