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
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.core.content.IntentCompat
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

    DisposableEffect(Unit) {
        onDispose { PhaseAlerter.stopAll(context) }
    }

    val picker = rememberLauncherForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) { result ->
        if (result.resultCode == Activity.RESULT_OK) {
            val picked = result.data?.let { data ->
                IntentCompat.getParcelableExtra(
                    data,
                    RingtoneManager.EXTRA_RINGTONE_PICKED_URI,
                    Uri::class.java,
                )
            }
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
        item(key = "alert") {
            SmallTitle("提醒")
            Card(modifier = Modifier.nextCard().fillMaxWidth()) {
                SwitchPreference(
                    title = "阶段结束响铃",
                    summary = "专注或休息走完时播放铃声",
                    checked = ringEnabled,
                    onCheckedChange = { app.setRingEnabled(it) },
                )
                SwitchPreference(
                    title = "耳机模式",
                    summary = "只用媒体音量、跟随耳机；耳机拔掉时音量会掉到媒体音量而不是闹铃音量",
                    checked = headphoneMode,
                    onCheckedChange = { app.setHeadphoneMode(it) },
                )
                if (hasVibrator) {
                    SwitchPreference(
                        title = "阶段结束振动",
                        summary = "响铃之外再振一下，静音时也能察觉",
                        checked = vibrateEnabled,
                        onCheckedChange = { app.setVibrateEnabled(it) },
                    )
                }
            }
        }

        item(key = "ringtone") {
            SmallTitle("铃声")
            Card(modifier = Modifier.nextCard().fillMaxWidth()) {
                ArrowPreference(
                    title = "铃声",
                    summary = "当前：${ringtoneLabel(context, ringtoneUri)}",
                    onClick = { openPicker() },
                )
                ArrowPreference(
                    title = "试听",
                    summary = if (headphoneMode) "按媒体音量播放一遍" else "按闹铃音量播放一遍",
                    onClick = {
                        PhaseAlerter.previewRingtone(
                            context = context,
                            ringtoneUri = ringtoneUri,
                            volume = ringVolume,
                            headphoneMode = headphoneMode,
                        )
                    },
                )
            }
        }

        item(key = "volume") {
            SmallTitle("音量")
            Card(modifier = Modifier.nextCard().fillMaxWidth()) {
                DurationSlider(
                    title = "铃声音量",
                    value = ringVolume.toFloat(),
                    valueRange = 0f..100f,
                    steps = 100 / 5 - 1,
                    valueText = { "${it.roundToInt()}%" },
                    onCommit = { app.setRingVolume(it.roundToInt()) },
                )
            }
        }

        if (hasVibrator) {
            item(key = "vibration") {
                SmallTitle("振动")
                Card(modifier = Modifier.nextCard().fillMaxWidth()) {
                    DurationSlider(
                        title = "振动时长",
                        value = (vibrationOnMillis / 1_000f),
                        valueRange = (AppSettings.MIN_VIBRATION_MILLIS / 1_000f)..5f,
                        steps = ((5f - AppSettings.MIN_VIBRATION_MILLIS / 1_000f) * 10f)
                            .roundToInt() - 1,
                        valueText = { formatSeconds(it) },
                        onCommit = {
                            app.setVibrationOnMillis((it * 1_000f).roundToInt().toLong())
                        },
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
                        },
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
                                "${(amplitude * 100f / 255f).roundToInt()}%"
                            },
                            onCommit = { app.setVibrationAmplitude(it.roundToInt()) },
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
                                amplitude = vibrationAmplitude,
                            )
                        },
                    )
                }
            }
        }
    }
}

private fun formatSeconds(seconds: Float): String {
    val rounded = (seconds * 10f).roundToInt() / 10f
    return if (rounded % 1f == 0f) {
        "${rounded.toInt()} 秒"
    } else {
        "$rounded 秒"
    }
}

private fun rememberVibrator(context: Context): Vibrator? =
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
        (context.getSystemService(Context.VIBRATOR_MANAGER_SERVICE) as? VibratorManager)
            ?.defaultVibrator
    } else {
        @Suppress("DEPRECATION")
        context.getSystemService(Context.VIBRATOR_SERVICE) as? Vibrator
    }

private fun ringtoneLabel(context: Context, ringtoneUri: String?): String {
    if (ringtoneUri == null) return "系统默认闹钟"
    return runCatching {
        val uri = Uri.parse(ringtoneUri)
        RingtoneManager.getRingtone(context, uri)?.getTitle(context)
    }.getOrNull() ?: "系统默认闹钟"
}
