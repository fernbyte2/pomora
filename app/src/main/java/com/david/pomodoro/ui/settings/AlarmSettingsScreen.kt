package com.david.pomodoro.ui.settings

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.media.RingtoneManager
import android.net.Uri
import android.os.Build
import android.os.Vibrator
import android.os.VibratorManager
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Column
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.david.pomodoro.PomodoroApplication
import com.david.pomodoro.service.PhaseAlerter
import com.david.pomodoro.settings.AppSettings
import com.david.pomodoro.ui.util.PageScaffold
import com.david.pomodoro.ui.util.nextCard
import top.yukonga.miuix.kmp.basic.Card
import top.yukonga.miuix.kmp.basic.SmallTitle
import top.yukonga.miuix.kmp.preference.ArrowPreference
import top.yukonga.miuix.kmp.preference.SwitchPreference
import kotlin.math.roundToInt

/**
 * 响铃设置二级页：响铃/振动开关、耳机模式、铃声选择、音量、振动波形。
 *
 * 对标 Tomato 的 AlarmSettings。三块都照它的做法：
 * - 铃声选择直接拉 `RingtoneManager.ACTION_RINGTONE_PICKER`，不自己造列表；
 * - 耳机模式不改路由，只把 AudioAttributes 从 USAGE_ALARM 换成 USAGE_MEDIA，
 *   于是声音跟着媒体音量、跟着耳机走 —— 图书馆里不外放就靠它；
 * - 振动拆成「时长 / 间隔 / 强度」三个滑块，强度只在马达支持时才出现。
 */
@Composable
fun AlarmSettingsScreen(onBack: () -> Unit) {
    val context = LocalContext.current
    val app = context.applicationContext as PomodoroApplication
    val ringEnabled by app.ringEnabled.collectAsStateWithLifecycle()
    val vibrateEnabled by app.vibrateEnabled.collectAsStateWithLifecycle()
    val ringtoneUri by app.ringtoneUri.collectAsStateWithLifecycle()
    val ringVolume by app.ringVolume.collectAsStateWithLifecycle()
    val headphoneMode by app.headphoneMode.collectAsStateWithLifecycle()
    val vibrationOnMillis by app.vibrationOnMillis.collectAsStateWithLifecycle()
    val vibrationOffMillis by app.vibrationOffMillis.collectAsStateWithLifecycle()
    val vibrationAmplitude by app.vibrationAmplitude.collectAsStateWithLifecycle()

    val vibrator = rememberVibrator(context)
    val hasVibrator = vibrator != null
    val hasAmplitudeControl = vibrator?.hasAmplitudeControl() == true

    // 离开本页时把试听的声音和振动一起掐掉，否则试听会跟着用户走到别的页面。
    DisposableEffect(Unit) {
        onDispose { PhaseAlerter.stopAll(context) }
    }

    val picker = rememberLauncherForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) { result ->
        if (result.resultCode == Activity.RESULT_OK) {
            val picked = result.data
                ?.getParcelableExtra<Uri>(RingtoneManager.EXTRA_RINGTONE_PICKED_URI)
            // 用户可能选「静音」，此时 uri 为 null，落盘后回落到系统默认闹铃。
            app.setRingtoneUri(picked?.toString())
        }
    }

    fun openPicker() {
        val intent = Intent(RingtoneManager.ACTION_RINGTONE_PICKER).apply {
            putExtra(
                RingtoneManager.EXTRA_RINGTONE_TYPE,
                RingtoneManager.TYPE_ALARM or RingtoneManager.TYPE_NOTIFICATION
            )
            putExtra(RingtoneManager.EXTRA_RINGTONE_SHOW_DEFAULT, true)
            putExtra(RingtoneManager.EXTRA_RINGTONE_SHOW_SILENT, true)
            putExtra(RingtoneManager.EXTRA_RINGTONE_TITLE, "选择铃声")
            putExtra(
                RingtoneManager.EXTRA_RINGTONE_EXISTING_URI,
                ringtoneUri?.let { runCatching { Uri.parse(it) }.getOrNull() }
                    ?: RingtoneManager.getDefaultUri(RingtoneManager.TYPE_ALARM)
            )
        }
        runCatching { picker.launch(intent) }
    }

    PageScaffold(title = "响铃", onBack = onBack) {
        item(key = "alarm") {
            Column {
                SmallTitle("提醒")
                Card(modifier = Modifier.nextCard()) {
                    SwitchPreference(
                        title = "阶段结束响铃",
                        summary = "专注或休息走完时播放铃声",
                        checked = ringEnabled,
                        onCheckedChange = { app.setRingEnabled(it) }
                    )
                    SwitchPreference(
                        title = "耳机模式",
                        summary = "只用媒体音量、跟随耳机；耳机拔掉时音量会掉到媒体音量而不是闹铃音量",
                        checked = headphoneMode,
                        onCheckedChange = { app.setHeadphoneMode(it) }
                    )
                    if (hasVibrator) {
                        SwitchPreference(
                            title = "阶段结束振动",
                            summary = "响铃之外再振一下，静音时也能察觉",
                            checked = vibrateEnabled,
                            onCheckedChange = { app.setVibrateEnabled(it) }
                        )
                    }
                }

                SmallTitle("铃声")
                Card(modifier = Modifier.nextCard()) {
                    ArrowPreference(
                        title = "铃声",
                        summary = "当前：${ringtoneLabel(context, ringtoneUri)}",
                        onClick = { openPicker() }
                    )
                    ArrowPreference(
                        title = "试听",
                        summary = if (headphoneMode) "按媒体音量播放一遍" else "按闹铃音量播放一遍",
                        onClick = {
                            PhaseAlerter.previewRingtone(
                                context = context,
                                ringtoneUri = ringtoneUri,
                                volume = ringVolume,
                                headphoneMode = headphoneMode
                            )
                        }
                    )
                }

                SmallTitle("音量")
                Card(modifier = Modifier.nextCard()) {
                    DurationSlider(
                        title = "铃声音量",
                        value = ringVolume.toFloat(),
                        valueRange = 0f..100f,
                        // 5% 一档：连续拖动没意义，还会每帧改系统音量。
                        steps = 100 / 5 - 1,
                        valueText = { "${it.roundToInt()}%" },
                        onCommit = { app.setRingVolume(it.roundToInt()) }
                    )
                }

                if (hasVibrator) {
                    SmallTitle("振动")
                    Card(modifier = Modifier.nextCard()) {
                        DurationSlider(
                            title = "振动时长",
                            value = (vibrationOnMillis / 1_000f),
                            valueRange = (AppSettings.MIN_VIBRATION_MILLIS / 1_000f)..5f,
                            // 0.1 秒一档：10ms 的精度对手感没有意义，但滑块的格数会多到拖不动。
                            steps = ((5f - AppSettings.MIN_VIBRATION_MILLIS / 1_000f) * 10f)
                                .roundToInt() - 1,
                            valueText = { formatSeconds(it) },
                            onCommit = {
                                app.setVibrationOnMillis((it * 1_000f).roundToInt().toLong())
                            }
                        )
                        DurationSlider(
                            title = "振动间隔",
                            value = (vibrationOffMillis / 1_000f),
                            valueRange = (AppSettings.MIN_VIBRATION_MILLIS / 1_000f)..5f,
                            steps = ((5f - AppSettings.MIN_VIBRATION_MILLIS / 1_000f) * 10f)
                                .roundToInt() - 1,
                            valueText = { formatSeconds(it) },
                            onCommit = {
                                app.setVibrationOffMillis((it * 1_000f).roundToInt().toLong())
                            }
                        )
                        if (hasAmplitudeControl) {
                            DurationSlider(
                                title = "振动强度",
                                value = if (vibrationAmplitude < 0) {
                                    255f
                                } else {
                                    vibrationAmplitude.toFloat()
                                },
                                valueRange = 2f..255f,
                                steps = 253 - 1,
                                valueText = { amplitude ->
                                    // 存的是 -1（跟随系统）时滑块的起点落在最右端，
                                    // 一拖就变成具体值，所以读数统一按百分比显示。
                                    "${(amplitude * 100f / 255f).roundToInt()}%"
                                },
                                onCommit = { app.setVibrationAmplitude(it.roundToInt()) }
                            )
                        }
                        ArrowPreference(
                            title = "试听振动",
                            summary = "按当前波形振一轮",
                            onClick = {
                                PhaseAlerter.previewVibration(
                                    context = context,
                                    onMillis = vibrationOnMillis,
                                    offMillis = vibrationOffMillis,
                                    amplitude = vibrationAmplitude
                                )
                            }
                        )
                    }
                }
            }
        }
    }
}

/** 把毫秒级的滑块值读成「1.2 秒」；整数秒省掉小数位，读数更干净。 */
private fun formatSeconds(seconds: Float): String {
    val rounded = (seconds * 10f).roundToInt() / 10f
    return if (rounded % 1f == 0f) {
        "${rounded.toInt()} 秒"
    } else {
        "$rounded 秒"
    }
}

/**
 * 取系统振动器；没有马达的设备返回 null，界面上整块振动设置就不出现。
 *
 * API 31 起 Vibrator 要从 VibratorManager 拿，直接 `getSystemService(Vibrator::class)`
 * 在部分 ROM 上会返回 null。
 */
private fun rememberVibrator(context: Context): Vibrator? =
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
        (context.getSystemService(Context.VIBRATOR_MANAGER_SERVICE) as? VibratorManager)
            ?.defaultVibrator
    } else {
        @Suppress("DEPRECATION")
        context.getSystemService(Context.VIBRATOR_SERVICE) as? Vibrator
    }

/** 把铃声 URI 换成可读名字；拿不到就说明是默认铃声。 */
private fun ringtoneLabel(context: Context, ringtoneUri: String?): String {
    if (ringtoneUri == null) return "系统默认闹钟"
    return runCatching {
        val uri = Uri.parse(ringtoneUri)
        RingtoneManager.getRingtone(context, uri)?.getTitle(context)
    }.getOrNull() ?: "系统默认闹钟"
}
