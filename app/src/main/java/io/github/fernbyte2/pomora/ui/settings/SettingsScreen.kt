package io.github.fernbyte2.pomora.ui.settings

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
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.fernbyte2.pomora.BuildConfig
import io.github.fernbyte2.pomora.PomoraApplication
import io.github.fernbyte2.pomora.R
import io.github.fernbyte2.pomora.ui.util.FoldUnder
import io.github.fernbyte2.pomora.ui.util.PageScaffold
import io.github.fernbyte2.pomora.ui.util.nextCard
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
    val app = context.applicationContext as PomoraApplication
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

    PageScaffold(title = stringResource(R.string.settings_title)) {
        item(key = "interface") {
            SmallTitle(stringResource(R.string.settings_section_interface))
            Card(modifier = Modifier.nextCard().fillMaxWidth()) {
                ArrowPreference(
                    title = stringResource(R.string.settings_theme_title),
                    summary = stringResource(themeMode.labelRes),
                    onClick = onOpenTheme,
                )
            }
        }

        item(key = "general") {
            SmallTitle(stringResource(R.string.settings_section_general))
            Card(modifier = Modifier.nextCard().fillMaxWidth()) {
                ArrowPreference(
                    title = stringResource(R.string.settings_timer_title),
                    summary = stringResource(
                        R.string.settings_timer_summary,
                        timerConfig.workMillis / 60_000L,
                        timerConfig.shortBreakMillis / 60_000L,
                        timerConfig.longBreakMillis / 60_000L,
                    ),
                    onClick = onOpenTimer,
                )
                ArrowPreference(
                    title = stringResource(R.string.settings_alarm_title),
                    summary = when {
                        !ringEnabled && !vibrateEnabled ->
                            stringResource(R.string.settings_alarm_summary_none)
                        !ringEnabled -> stringResource(R.string.settings_alarm_summary_vibrate)
                        !vibrateEnabled -> stringResource(R.string.settings_alarm_summary_ring)
                        else -> stringResource(R.string.settings_alarm_summary_both)
                    },
                    onClick = onOpenAlarm,
                )
            }
        }

        item(key = "data") {
            SmallTitle(stringResource(R.string.settings_section_data))
            Card(modifier = Modifier.nextCard().fillMaxWidth()) {
                ArrowPreference(
                    title = stringResource(R.string.settings_backup_title),
                    summary = stringResource(R.string.settings_backup_summary),
                    onClick = onOpenBackup,
                )
                ArrowPreference(
                    title = stringResource(R.string.settings_language_title),
                    summary = language.nativeLabel
                        ?: stringResource(R.string.language_follow_system),
                    onClick = onOpenLanguage,
                )
            }
        }

        item(key = "developer") {
            SmallTitle(stringResource(R.string.settings_section_developer))
            Card(modifier = Modifier.nextCard().fillMaxWidth()) {
                SwitchPreference(
                    title = stringResource(R.string.settings_developer_mode_title),
                    summary = stringResource(R.string.settings_developer_mode_summary),
                    checked = developerMode,
                    onCheckedChange = { app.setDeveloperMode(it) },
                )
                FoldUnder(developerMode) {
                    Column(modifier = Modifier.fillMaxWidth()) {
                        ArrowPreference(
                            title = stringResource(R.string.settings_logs_title),
                            summary = stringResource(R.string.settings_logs_summary),
                            onClick = onOpenLogs,
                        )
                        SwitchPreference(
                            title = stringResource(R.string.settings_logging_title),
                            summary = stringResource(R.string.settings_logging_summary),
                            checked = loggingEnabled,
                            onCheckedChange = { app.setLoggingEnabled(it) },
                        )
                        FoldUnder(debuggable) {
                            Column(modifier = Modifier.fillMaxWidth()) {
                                SwitchPreference(
                                    title = stringResource(R.string.settings_fast_timer_title),
                                    summary = stringResource(R.string.settings_fast_timer_summary),
                                    checked = fastTimer,
                                    onCheckedChange = { app.setFastTimerEnabled(it) },
                                )
                                SwitchPreference(
                                    title = stringResource(R.string.settings_checkerboard_title),
                                    summary = stringResource(R.string.settings_checkerboard_summary),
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
            SmallTitle(stringResource(R.string.settings_section_about))
            Card(modifier = Modifier.nextCard().fillMaxWidth()) {
                ArrowPreference(
                    title = stringResource(R.string.settings_about_title),
                    summary = stringResource(
                        R.string.settings_about_version,
                        BuildConfig.VERSION_NAME,
                    ),
                    onClick = onOpenAbout,
                )
            }
        }
    }
}
