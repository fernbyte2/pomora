package io.github.fernbyte2.pomora.ui.settings

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.Settings
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.fernbyte2.pomora.PomoraApplication
import io.github.fernbyte2.pomora.R
import io.github.fernbyte2.pomora.service.DndController
import io.github.fernbyte2.pomora.ui.util.PageScaffold
import io.github.fernbyte2.pomora.ui.util.nextCard
import top.yukonga.miuix.kmp.basic.Card
import top.yukonga.miuix.kmp.basic.SmallTitle
import top.yukonga.miuix.kmp.preference.ArrowPreference
import top.yukonga.miuix.kmp.preference.SwitchPreference
import kotlin.math.roundToInt

/**
 * 「计时」二级页：时长、休息、行为开关、每日目标、通知、勿扰。
 */
@Composable
fun TimerSettingsScreen(onBack: () -> Unit) {
    val context = LocalContext.current
    val app = context.applicationContext as PomoraApplication
    val timerConfig by app.timerConfig.collectAsStateWithLifecycle()
    val autoStartNext by app.autoStartNext.collectAsStateWithLifecycle()
    val simplifiedProgress by app.simplifiedProgress.collectAsStateWithLifecycle()
    val dailyGoalMinutes by app.dailyGoalMinutes.collectAsStateWithLifecycle()
    val dndEnabled by app.dndEnabled.collectAsStateWithLifecycle()
    val resources = LocalResources.current

    var notificationsGranted by remember { mutableStateOf(DndController.canPostNotifications(context)) }
    var hasDndAccess by remember { mutableStateOf(DndController.hasAccess(context)) }

    // 用户跳转系统设置授权后按返回回到本页时立即刷新权限状态。
    LifecycleResumeEffect(Unit) {
        notificationsGranted = DndController.canPostNotifications(context)
        hasDndAccess = DndController.hasAccess(context)
        onPauseOrDispose { }
    }

    PageScaffold(title = stringResource(R.string.timer_settings_title), onBack = onBack) {
        item(key = "focus") {
            SmallTitle(stringResource(R.string.timer_settings_section_focus))
            Card(modifier = Modifier.nextCard().fillMaxWidth()) {
                DurationSlider(
                    title = stringResource(R.string.timer_settings_focus_duration),
                    value = (timerConfig.workMillis / 60_000L).toFloat(),
                    valueRange = 5f..90f,
                    steps = 90 - 5 - 1,
                    valueText = { resources.getString(R.string.duration_minutes, it.roundToInt()) },
                    onCommit = { minutes ->
                        app.setTimerConfig(
                            timerConfig.copy(workMillis = minutes.roundToInt() * 60_000L)
                        )
                    },
                )
            }
        }

        item(key = "break") {
            SmallTitle(stringResource(R.string.timer_settings_section_break))
            Card(modifier = Modifier.nextCard().fillMaxWidth()) {
                DurationSlider(
                    title = stringResource(R.string.timer_settings_short_break_duration),
                    value = (timerConfig.shortBreakMillis / 60_000L).toFloat(),
                    valueRange = 1f..30f,
                    steps = 30 - 1 - 1,
                    valueText = { resources.getString(R.string.duration_minutes, it.roundToInt()) },
                    onCommit = { minutes ->
                        app.setTimerConfig(
                            timerConfig.copy(shortBreakMillis = minutes.roundToInt() * 60_000L)
                        )
                    },
                )
                DurationSlider(
                    title = stringResource(R.string.timer_settings_long_break_duration),
                    value = (timerConfig.longBreakMillis / 60_000L).toFloat(),
                    valueRange = 5f..60f,
                    steps = 60 - 5 - 1,
                    valueText = { resources.getString(R.string.duration_minutes, it.roundToInt()) },
                    onCommit = { minutes ->
                        app.setTimerConfig(
                            timerConfig.copy(longBreakMillis = minutes.roundToInt() * 60_000L)
                        )
                    },
                )
                DurationSlider(
                    title = stringResource(R.string.timer_settings_long_break_interval),
                    value = timerConfig.longBreakInterval.toFloat(),
                    valueRange = 2f..12f,
                    steps = 12 - 2 - 1,
                    valueText = {
                        val count = it.roundToInt()
                        resources.getQuantityString(R.plurals.duration_pomodoros, count, count)
                    },
                    onCommit = { interval ->
                        app.setTimerConfig(
                            timerConfig.copy(longBreakInterval = interval.roundToInt())
                        )
                    },
                )
            }
        }

        item(key = "behavior") {
            SmallTitle(stringResource(R.string.timer_settings_section_behavior))
            Card(modifier = Modifier.nextCard().fillMaxWidth()) {
                SwitchPreference(
                    title = stringResource(R.string.timer_settings_auto_start_title),
                    summary = stringResource(R.string.timer_settings_auto_start_summary),
                    checked = autoStartNext,
                    onCheckedChange = { app.setAutoStartNext(it) },
                )
            }
        }

        item(key = "goal") {
            SmallTitle(stringResource(R.string.timer_settings_section_goal))
            Card(modifier = Modifier.nextCard().fillMaxWidth()) {
                DurationSlider(
                    title = stringResource(R.string.timer_settings_daily_goal),
                    value = dailyGoalMinutes.toFloat(),
                    valueRange = 0f..720f,
                    steps = 0,
                    valueText = { resources.getString(R.string.duration_minutes, it.roundToInt()) },
                    onCommit = { app.setDailyGoalMinutes(it.roundToInt()) },
                )
            }
        }

        item(key = "notifications") {
            SmallTitle(stringResource(R.string.timer_settings_section_notifications))
            Card(modifier = Modifier.nextCard().fillMaxWidth()) {
                ArrowPreference(
                    title = stringResource(R.string.timer_settings_notifications_title),
                    summary = if (notificationsGranted) {
                        stringResource(R.string.timer_settings_notifications_granted)
                    } else {
                        stringResource(R.string.timer_settings_notifications_denied)
                    },
                    onClick = { openAppNotificationSettings(context) },
                )
                SwitchPreference(
                    title = stringResource(R.string.timer_settings_simplified_progress_title),
                    summary = if (simplifiedProgress) {
                        stringResource(R.string.timer_settings_simplified_progress_on)
                    } else {
                        stringResource(R.string.timer_settings_simplified_progress_off)
                    },
                    checked = simplifiedProgress,
                    onCheckedChange = { app.setSimplifiedProgress(it) },
                )
            }
        }

        item(key = "dnd") {
            SmallTitle(stringResource(R.string.timer_settings_section_dnd))
            Card(modifier = Modifier.nextCard().fillMaxWidth()) {
                SwitchPreference(
                    title = stringResource(R.string.timer_settings_dnd_title),
                    summary = if (hasDndAccess) {
                        stringResource(R.string.timer_settings_dnd_summary_granted)
                    } else {
                        stringResource(R.string.timer_settings_dnd_summary_denied)
                    },
                    checked = dndEnabled,
                    onCheckedChange = { enabled ->
                        if (enabled && !hasDndAccess) {
                            DndController.openAccessSettings(context)
                        } else {
                            app.setDndEnabled(enabled)
                        }
                    },
                )
            }
        }
    }
}

private fun openAppNotificationSettings(context: Context) {
    val notificationIntent = Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).apply {
        putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName)
        addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    }
    runCatching {
        context.startActivity(notificationIntent)
    }.onFailure {
        val fallback = Intent(
            Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
            Uri.fromParts("package", context.packageName, null),
        ).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        runCatching { context.startActivity(fallback) }
    }
}
