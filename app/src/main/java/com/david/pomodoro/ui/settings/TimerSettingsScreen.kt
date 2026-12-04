package com.david.pomodoro.ui.settings

import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.david.pomodoro.PomodoroApplication
import com.david.pomodoro.service.DndController
import com.david.pomodoro.ui.util.PageScaffold
import com.david.pomodoro.ui.util.nextCard
import top.yukonga.miuix.kmp.basic.Card
import top.yukonga.miuix.kmp.basic.SmallTitle
import top.yukonga.miuix.kmp.preference.SwitchPreference
import kotlin.math.roundToInt

/**
 * 「计时」二级页：时长、休息、行为开关、每日目标、通知、勿扰。
 */
@Composable
fun TimerSettingsScreen(onBack: () -> Unit) {
    val context = LocalContext.current
    val app = context.applicationContext as PomodoroApplication
    val timerConfig by app.timerConfig.collectAsStateWithLifecycle()
    val notificationsEnabled by app.notificationsEnabled.collectAsStateWithLifecycle()
    val autoStartNext by app.autoStartNext.collectAsStateWithLifecycle()
    val simplifiedProgress by app.simplifiedProgress.collectAsStateWithLifecycle()
    val dailyGoalMinutes by app.dailyGoalMinutes.collectAsStateWithLifecycle()
    val dndEnabled by app.dndEnabled.collectAsStateWithLifecycle()

    PageScaffold(title = "计时", onBack = onBack) {
        item(key = "focus") {
            SmallTitle("专注")
            Card(modifier = Modifier.nextCard().fillMaxWidth()) {
                DurationSlider(
                    title = "专注时长",
                    value = (timerConfig.workMillis / 60_000L).toFloat(),
                    valueRange = 5f..90f,
                    steps = 90 - 5 - 1,
                    valueText = { "${it.roundToInt()} 分钟" },
                    onCommit = { minutes ->
                        app.setTimerConfig(
                            timerConfig.copy(workMillis = minutes.roundToInt() * 60_000L)
                        )
                    },
                )
            }
        }

        item(key = "break") {
            SmallTitle("休息")
            Card(modifier = Modifier.nextCard().fillMaxWidth()) {
                DurationSlider(
                    title = "短休时长",
                    value = (timerConfig.shortBreakMillis / 60_000L).toFloat(),
                    valueRange = 1f..30f,
                    steps = 30 - 1 - 1,
                    valueText = { "${it.roundToInt()} 分钟" },
                    onCommit = { minutes ->
                        app.setTimerConfig(
                            timerConfig.copy(shortBreakMillis = minutes.roundToInt() * 60_000L)
                        )
                    },
                )
                DurationSlider(
                    title = "长休时长",
                    value = (timerConfig.longBreakMillis / 60_000L).toFloat(),
                    valueRange = 5f..60f,
                    steps = 60 - 5 - 1,
                    valueText = { "${it.roundToInt()} 分钟" },
                    onCommit = { minutes ->
                        app.setTimerConfig(
                            timerConfig.copy(longBreakMillis = minutes.roundToInt() * 60_000L)
                        )
                    },
                )
                DurationSlider(
                    title = "长休间隔",
                    value = timerConfig.longBreakInterval.toFloat(),
                    valueRange = 2f..12f,
                    steps = 12 - 2 - 1,
                    valueText = { "${it.roundToInt()} 个番茄" },
                    onCommit = { interval ->
                        app.setTimerConfig(
                            timerConfig.copy(longBreakInterval = interval.roundToInt())
                        )
                    },
                )
            }
        }

        item(key = "behavior") {
            SmallTitle("行为")
            Card(modifier = Modifier.nextCard().fillMaxWidth()) {
                SwitchPreference(
                    title = "自动开始下一阶段",
                    summary = "按停闹钟后立刻开始下一阶段；关闭则停在下一阶段起点等你开始",
                    checked = autoStartNext,
                    onCheckedChange = { app.setAutoStartNext(it) },
                )
            }
        }

        item(key = "goal") {
            SmallTitle("目标")
            Card(modifier = Modifier.nextCard().fillMaxWidth()) {
                DurationSlider(
                    title = "每日专注目标",
                    value = dailyGoalMinutes.toFloat(),
                    valueRange = 0f..720f,
                    steps = 0,
                    valueText = { "${it.roundToInt()} 分钟" },
                    onCommit = { app.setDailyGoalMinutes(it.roundToInt()) },
                )
            }
        }

        item(key = "notifications") {
            SmallTitle("通知")
            Card(modifier = Modifier.nextCard().fillMaxWidth()) {
                SwitchPreference(
                    title = "计时通知",
                    summary = "计时进行时在通知栏显示倒计时",
                    checked = notificationsEnabled,
                    onCheckedChange = { app.setNotificationsEnabled(it) },
                )
                SwitchPreference(
                    title = "简化进度显示",
                    summary = if (simplifiedProgress) {
                        "通知栏只显示当前阶段的进度"
                    } else {
                        "通知栏显示整个工作时段（本轮所有专注与休息）的进度"
                    },
                    checked = simplifiedProgress,
                    onCheckedChange = { app.setSimplifiedProgress(it) },
                )
            }
        }

        item(key = "dnd") {
            SmallTitle("勿扰")
            Card(modifier = Modifier.nextCard().fillMaxWidth()) {
                SwitchPreference(
                    title = "专注时开启勿扰",
                    summary = if (DndController.hasAccess(context)) {
                        "专注计时期间自动把手机切到「仅优先」，休息或暂停时恢复"
                    } else {
                        "需要授予勿扰访问权限才能生效，点击开关会跳到系统设置"
                    },
                    checked = dndEnabled,
                    onCheckedChange = { enabled ->
                        if (enabled && !DndController.hasAccess(context)) {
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
