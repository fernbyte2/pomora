package com.david.pomodoro.ui.settings

import android.content.pm.ApplicationInfo
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.david.pomodoro.BuildConfig
import com.david.pomodoro.PomodoroApplication
import com.david.pomodoro.ui.util.FoldUnder
import com.david.pomodoro.ui.util.PageScaffold
import com.david.pomodoro.ui.util.nextCard
import top.yukonga.miuix.kmp.basic.Card
import top.yukonga.miuix.kmp.basic.SmallTitle
import top.yukonga.miuix.kmp.preference.ArrowPreference
import top.yukonga.miuix.kmp.preference.SwitchPreference

/**
 * 设置页：界面 / 通用 / 数据 / 开发者 / 关于。
 *
 * 严格遵循 HyperMusicCover 的 `SmallTitle + Card(Modifier.nextCard().fillMaxWidth())` 分组节奏，
 * 每个分组作为独立 LazyColumn item，不改动任何设置读写逻辑。
 */
@Composable
fun SettingsScreen(
    onOpenTheme: () -> Unit,
    onOpenTimer: () -> Unit,
    onOpenAlarm: () -> Unit,
    onOpenBackup: () -> Unit,
    onOpenLanguage: () -> Unit,
    onOpenLogs: () -> Unit,
    onOpenAbout: () -> Unit,
) {
    val context = LocalContext.current
    val app = context.applicationContext as PomodoroApplication
    val debuggable = (context.applicationInfo.flags and ApplicationInfo.FLAG_DEBUGGABLE) != 0
    var glassPattern by remember { mutableStateOf(app.debugGlassPattern.value) }
    val themeMode by app.themeMode.collectAsStateWithLifecycle()
    val fastTimer by app.isFastTimerEnabled.collectAsStateWithLifecycle()
    val timerConfig by app.timerConfig.collectAsStateWithLifecycle()
    val developerMode by app.developerMode.collectAsStateWithLifecycle()
    val loggingEnabled by app.loggingEnabled.collectAsStateWithLifecycle()
    val ringEnabled by app.ringEnabled.collectAsStateWithLifecycle()
    val vibrateEnabled by app.vibrateEnabled.collectAsStateWithLifecycle()
    val language by app.language.collectAsStateWithLifecycle()

    PageScaffold(title = "设置") {
        item(key = "interface") {
            SmallTitle("界面")
            Card(modifier = Modifier.nextCard().fillMaxWidth()) {
                ArrowPreference(
                    title = "主题",
                    summary = themeMode.label,
                    onClick = onOpenTheme,
                )
            }
        }

        item(key = "general") {
            SmallTitle("通用")
            Card(modifier = Modifier.nextCard().fillMaxWidth()) {
                ArrowPreference(
                    title = "计时",
                    summary = "专注 ${timerConfig.workMillis / 60_000L} 分钟 · " +
                        "短休 ${timerConfig.shortBreakMillis / 60_000L} 分钟 · " +
                        "长休 ${timerConfig.longBreakMillis / 60_000L} 分钟",
                    onClick = onOpenTimer,
                )
                ArrowPreference(
                    title = "响铃",
                    summary = when {
                        !ringEnabled && !vibrateEnabled -> "都不提醒"
                        !ringEnabled -> "只振动"
                        !vibrateEnabled -> "只响铃"
                        else -> "响铃并振动"
                    },
                    onClick = onOpenAlarm,
                )
            }
        }

        item(key = "data") {
            SmallTitle("数据")
            Card(modifier = Modifier.nextCard().fillMaxWidth()) {
                ArrowPreference(
                    title = "备份与恢复",
                    summary = "导出或导入任务与专注记录",
                    onClick = onOpenBackup,
                )
                ArrowPreference(
                    title = "语言",
                    summary = language.label,
                    onClick = onOpenLanguage,
                )
            }
        }

        item(key = "developer") {
            SmallTitle("开发者")
            Card(modifier = Modifier.nextCard().fillMaxWidth()) {
                SwitchPreference(
                    title = "开发者模式",
                    summary = "开启后显示调试选项",
                    checked = developerMode,
                    onCheckedChange = { app.setDeveloperMode(it) },
                )
                FoldUnder(developerMode) {
                    Column(modifier = Modifier.fillMaxWidth()) {
                        ArrowPreference(
                            title = "日志",
                            summary = "查看运行日志、级别过滤与导出",
                            onClick = onOpenLogs,
                        )
                        SwitchPreference(
                            title = "日志记录",
                            summary = "关闭后不再写入日志文件",
                            checked = loggingEnabled,
                            onCheckedChange = { app.setLoggingEnabled(it) },
                        )
                        FoldUnder(debuggable) {
                            Column(modifier = Modifier.fillMaxWidth()) {
                                SwitchPreference(
                                    title = "快速计时（调试）",
                                    summary = "专注 5 秒 / 短休 65 秒，用于验证通知与数据写入",
                                    checked = fastTimer,
                                    onCheckedChange = { app.setFastTimerEnabled(it) },
                                )
                                SwitchPreference(
                                    title = "棋盘背景（调试）",
                                    summary = "用高对比图案检查导航栏/卡片的模糊是否生效",
                                    checked = glassPattern,
                                    onCheckedChange = {
                                        glassPattern = it
                                        app.setDebugGlassPattern(it)
                                    },
                                )
                            }
                        }
                    }
                }
            }
        }

        item(key = "about") {
            SmallTitle("关于")
            Card(modifier = Modifier.nextCard().fillMaxWidth()) {
                ArrowPreference(
                    title = "关于番茄钟",
                    summary = "版本 v${BuildConfig.VERSION_NAME}",
                    onClick = onOpenAbout,
                )
            }
        }
    }
}
