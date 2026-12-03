package com.david.pomodoro.ui.settings

import android.content.Context
import androidx.compose.foundation.layout.Column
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
 *
 * 用户要求「把设置里调整时间改成一个选项『计时』，然后在里面单独设置」——
 * 四个滑块放在设置主页上太占地方，一屏塞不下别的，移到二级页后主页只剩入口一行。
 *
 * 阶段 14 又往这里搬了三样东西，都对齐 Tomato：
 * - 「自动开始下一阶段」（Tomato 的 autostartNextSession）：闹钟按停后要不要接着跑。
 * - 「简化进度显示」（Tomato 的 single_progress_bar）：通知栏只显示当前阶段进度。
 * - 「每日专注目标」：原来在设置主页、5 分钟一档，现在搬到这里并改成每分钟可调。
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
        item(key = "timerSettings") {
            Column {
                SmallTitle("专注")
                Card(modifier = Modifier.nextCard()) {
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
                        }
                    )
                }

                SmallTitle("休息")
                Card(modifier = Modifier.nextCard()) {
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
                        }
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
                        }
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
                        }
                    )
                }

                SmallTitle("行为")
                Card(modifier = Modifier.nextCard()) {
                    SwitchPreference(
                        title = "自动开始下一阶段",
                        summary = "按停闹钟后立刻开始下一阶段；关闭则停在下一阶段起点等你开始",
                        checked = autoStartNext,
                        onCheckedChange = { app.setAutoStartNext(it) }
                    )
                }

                SmallTitle("目标")
                Card(modifier = Modifier.nextCard()) {
                    DurationSlider(
                        title = "每日专注目标",
                        value = dailyGoalMinutes.toFloat(),
                        valueRange = 0f..720f,
                        // 0 档 = 连续拖动，每分钟都能停 —— 用户要的就是这个精度。
                        // 早先是 5 分钟一档、上限 480，既跳格又不够长。
                        steps = 0,
                        valueText = { "${it.roundToInt()} 分钟" },
                        onCommit = { app.setDailyGoalMinutes(it.roundToInt()) }
                    )
                }

                SmallTitle("通知")
                Card(modifier = Modifier.nextCard()) {
                    SwitchPreference(
                        title = "计时通知",
                        summary = "计时进行时在通知栏显示倒计时",
                        checked = notificationsEnabled,
                        onCheckedChange = { app.setNotificationsEnabled(it) }
                    )
                    SwitchPreference(
                        title = "简化进度显示",
                        summary = if (simplifiedProgress) {
                            "通知栏只显示当前阶段的进度"
                        } else {
                            "通知栏显示整个工作时段（本轮所有专注与休息）的进度"
                        },
                        checked = simplifiedProgress,
                        onCheckedChange = { app.setSimplifiedProgress(it) }
                    )
                }

                SmallTitle("勿扰")
                Card(modifier = Modifier.nextCard()) {
                    SwitchPreference(
                        title = "专注时开启勿扰",
                        summary = if (DndController.hasAccess(context)) {
                            "专注计时期间自动把手机切到「仅优先」，休息或暂停时恢复"
                        } else {
                            "需要授予勿扰访问权限才能生效，点击开关会跳到系统设置"
                        },
                        checked = dndEnabled,
                        onCheckedChange = { enabled ->
                            // 想开但没权限：先把用户送到授权页，开关本身保持关闭，
                            // 否则会出现「开关是开的但功能没生效」这种最让人困惑的状态。
                            if (enabled && !DndController.hasAccess(context)) {
                                DndController.openAccessSettings(context)
                            } else {
                                app.setDndEnabled(enabled)
                            }
                        }
                    )
                }
            }
        }
    }
}
