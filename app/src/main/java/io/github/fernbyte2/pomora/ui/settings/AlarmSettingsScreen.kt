package io.github.fernbyte2.pomora.ui.settings

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.content.res.Resources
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
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.stringResource
import androidx.core.content.IntentCompat
import androidx.core.net.toUri
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.fernbyte2.pomora.PomoraApplication
import io.github.fernbyte2.pomora.R
import io.github.fernbyte2.pomora.service.PhaseAlerter
import io.github.fernbyte2.pomora.settings.AppSettings
import io.github.fernbyte2.pomora.ui.util.PageScaffold
import io.github.fernbyte2.pomora.ui.util.nextCard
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
    val app = context.applicationContext as PomoraApplication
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
    val resources = LocalResources.current

    DisposableEffect(Unit) {
        onDispose { PhaseAlerter.stopPreview(context) }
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
            // 静音统一由顶部的「阶段结束响铃」开关控制，避免选静音返回 null 与「系统默认闹钟」语义冲突。
            putExtra(RingtoneManager.EXTRA_RINGTONE_SHOW_SILENT, false)
            putExtra(
                RingtoneManager.EXTRA_RINGTONE_TITLE,
                resources.getString(R.string.alarm_settings_ringtone_picker_title),
            )
            putExtra(
                RingtoneManager.EXTRA_RINGTONE_EXISTING_URI,
                ringtoneUri?.let { runCatching { it.toUri() }.getOrNull() }
                    ?: RingtoneManager.getDefaultUri(RingtoneManager.TYPE_ALARM)
            )
        }
        runCatching { picker.launch(intent) }
    }

    PageScaffold(title = stringResource(R.string.alarm_settings_title), onBack = onBack) {
        item(key = "alert") {
            SmallTitle(stringResource(R.string.alarm_settings_section_alert))
            Card(modifier = Modifier.nextCard().fillMaxWidth()) {
                SwitchPreference(
                    title = stringResource(R.string.alarm_settings_ring_title),
                    summary = stringResource(R.string.alarm_settings_ring_summary),
                    checked = ringEnabled,
                    onCheckedChange = { app.setRingEnabled(it) },
                )
                SwitchPreference(
                    title = stringResource(R.string.alarm_settings_headphone_title),
                    summary = stringResource(R.string.alarm_settings_headphone_summary),
                    checked = headphoneMode,
                    onCheckedChange = { app.setHeadphoneMode(it) },
                )
                if (hasVibrator) {
                    SwitchPreference(
                        title = stringResource(R.string.alarm_settings_vibrate_title),
                        summary = stringResource(R.string.alarm_settings_vibrate_summary),
                        checked = vibrateEnabled,
                        onCheckedChange = { app.setVibrateEnabled(it) },
                    )
                }
            }
        }

        item(key = "ringtone") {
            SmallTitle(stringResource(R.string.alarm_settings_section_ringtone))
            Card(modifier = Modifier.nextCard().fillMaxWidth()) {
                ArrowPreference(
                    title = stringResource(R.string.alarm_settings_ringtone_title),
                    summary = stringResource(
                        R.string.alarm_settings_ringtone_current,
                        ringtoneLabel(context, resources, ringtoneUri),
                    ),
                    onClick = { openPicker() },
                )
                ArrowPreference(
                    title = stringResource(R.string.alarm_settings_preview_ringtone_title),
                    summary = if (headphoneMode) {
                        stringResource(R.string.alarm_settings_preview_ringtone_media)
                    } else {
                        stringResource(R.string.alarm_settings_preview_ringtone_alarm)
                    },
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
            SmallTitle(stringResource(R.string.alarm_settings_section_volume))
            Card(modifier = Modifier.nextCard().fillMaxWidth()) {
                DurationSlider(
                    title = stringResource(R.string.alarm_settings_ring_volume),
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
                SmallTitle(stringResource(R.string.alarm_settings_section_vibration))
                Card(modifier = Modifier.nextCard().fillMaxWidth()) {
                    DurationSlider(
                        title = stringResource(R.string.alarm_settings_vibration_duration),
                        value = (vibrationOnMillis / 1_000f),
                        valueRange = (AppSettings.MIN_VIBRATION_MILLIS / 1_000f)..5f,
                        steps = ((5f - AppSettings.MIN_VIBRATION_MILLIS / 1_000f) * 10f)
                            .roundToInt() - 1,
                        valueText = { formatSeconds(resources, it) },
                        onCommit = {
                            app.setVibrationOnMillis((it * 1_000f).roundToInt().toLong())
                        },
                    )
                    DurationSlider(
                        title = stringResource(R.string.alarm_settings_vibration_interval),
                        value = (vibrationOffMillis / 1_000f),
                        valueRange = (AppSettings.MIN_VIBRATION_MILLIS / 1_000f)..5f,
                        steps = ((5f - AppSettings.MIN_VIBRATION_MILLIS / 1_000f) * 10f)
                            .roundToInt() - 1,
                        valueText = { formatSeconds(resources, it) },
                        onCommit = {
                            app.setVibrationOffMillis((it * 1_000f).roundToInt().toLong())
                        },
                    )
                    if (hasAmplitudeControl) {
                        DurationSlider(
                            title = stringResource(R.string.alarm_settings_vibration_strength),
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
                        title = stringResource(R.string.alarm_settings_preview_vibration_title),
                        summary = stringResource(R.string.alarm_settings_preview_vibration_summary),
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

private fun formatSeconds(resources: Resources, seconds: Float): String {
    val rounded = (seconds * 10f).roundToInt() / 10f
    return if (rounded % 1f == 0f) {
        resources.getString(R.string.duration_seconds_int, rounded.toInt())
    } else {
        resources.getString(R.string.duration_seconds_decimal, rounded.toString())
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

private fun ringtoneLabel(context: Context, resources: Resources, ringtoneUri: String?): String {
    val defaultLabel = resources.getString(R.string.alarm_settings_ringtone_default)
    if (ringtoneUri == null) return defaultLabel
    return runCatching {
        val uri = ringtoneUri.toUri()
        RingtoneManager.getRingtone(context, uri)?.getTitle(context)
    }.getOrNull() ?: defaultLabel
}
