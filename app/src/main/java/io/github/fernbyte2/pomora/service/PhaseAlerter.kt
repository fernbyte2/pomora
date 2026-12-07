package io.github.fernbyte2.pomora.service

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioManager
import android.media.Ringtone
import android.media.RingtoneManager
import android.net.Uri
import android.os.Build
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import androidx.core.net.toUri
import io.github.fernbyte2.pomora.logger.Logger

/**
 * 阶段结束的提醒：响铃 + 振动。
 *
 * 为什么不走通知渠道：计时通知是 IMPORTANCE_LOW 的常驻静音通知，
 * 把它改成会响的渠道会让高频刷新的进度通知反复打扰；
 * 而阶段结束只有每 25 分钟一次，用独立的一次性 Ringtone 播更干净，
 * 也才能让用户单独调「铃声音量」而不是跟着通知音量走。
 *
 * 响铃默认走 STREAM_ALARM：番茄钟属于「到时该提醒你」的场景，
 * 手机静音时闹钟流通常仍然有声音，这也符合番茄钟的使用习惯。
 *
 * 耳机模式：`USAGE_ALARM` 在 Android 的音频策略里会被强制路由到扬声器，
 * 哪怕插着耳机也照样外放 —— 在图书馆里这是灾难。切到 `USAGE_MEDIA` 之后，
 * 声音才会跟着耳机/蓝牙走。代价是音量归媒体流管，所以两种模式的音量目标流不同。
 */
object PhaseAlerter {

    /** 振动波形里「停」的那一段至少要有一点，否则 createWaveform 会退化成连续振动。 */
    private const val MIN_GAP_MILLIS = 1L

    /** `timings = [0, on, off, on]` 从下标 2（off）开始循环，避免首尾相连的双击感。 */
    internal const val VIBRATION_REPEAT_INDEX = 2

    /** `VibrationEffect.createWaveform` 的不重复哨兵值（只震一轮）。 */
    internal const val VIBRATION_NO_REPEAT = -1

    /** 正在播放的铃声；新的一次响起前要先停掉上一次，否则会叠着响。 */
    private var current: Ringtone? = null

    /** 当前正在响的是否只是设置页试听（避免退出设置页时误停正在响的真实闹钟）。 */
    private var isPreviewPlaying = false

    /** 临时修改系统音频流音量前的原始状态，停响后恢复。 */
    private var savedVolumeStream: Int? = null
    private var savedVolumeLevel: Int? = null
    private var savedAppContext: Context? = null

    /**
     * 阶段结束提醒。
     *
     * @param ringtoneUri 自定义铃声；null 用系统默认闹钟铃声
     * @param volume 0..100，按对应音频流的最大音量折算
     * @param headphoneMode true = 走媒体流（跟着耳机/蓝牙），false = 走闹钟流（强制外放）
     * @param vibrationOnMillis 振动单次持续时长
     * @param vibrationOffMillis 振动间隔
     * @param vibrationAmplitude 振动强度，-1 表示系统默认
     */
    fun alert(
        context: Context,
        ringEnabled: Boolean,
        vibrateEnabled: Boolean,
        ringtoneUri: String?,
        volume: Int,
        headphoneMode: Boolean = false,
        vibrationOnMillis: Long = 1_000L,
        vibrationOffMillis: Long = 1_000L,
        vibrationAmplitude: Int = VibrationEffect.DEFAULT_AMPLITUDE,
    ) {
        isPreviewPlaying = false
        if (ringEnabled && volume > 0) {
            playRingtone(context, ringtoneUri, volume, headphoneMode, loop = true)
        }
        if (vibrateEnabled) {
            vibrate(
                context = context,
                onMillis = vibrationOnMillis,
                offMillis = vibrationOffMillis,
                amplitude = vibrationAmplitude,
                repeatIndex = VIBRATION_REPEAT_INDEX,
            )
        }
    }

    /** 只响铃试听（设置页的「试听」按钮），不振动，也不循环。 */
    fun previewRingtone(
        context: Context,
        ringtoneUri: String?,
        volume: Int,
        headphoneMode: Boolean = false,
    ) {
        isPreviewPlaying = true
        playRingtone(context, ringtoneUri, volume, headphoneMode, loop = false)
    }

    /**
     * 振动试听。
     *
     * 与真正提醒用同一条波形，这样设置页里调出来的手感就是实际听到的手感。
     * 试听传 [VIBRATION_NO_REPEAT]（-1），只震一轮就停，不循环。
     */
    fun previewVibration(
        context: Context,
        onMillis: Long,
        offMillis: Long,
        amplitude: Int,
    ) {
        isPreviewPlaying = true
        vibrate(
            context = context,
            onMillis = onMillis,
            offMillis = offMillis,
            amplitude = amplitude,
            repeatIndex = VIBRATION_NO_REPEAT,
        )
    }

    /** 停掉正在播放的铃声并恢复修改前的系统音量。 */
    fun stop(context: Context? = null) {
        runCatching { current?.stop() }
        current = null
        val restoreCtx = context ?: savedAppContext
        if (restoreCtx != null) {
            restoreVolume(restoreCtx)
        }
    }

    /** 停掉正在响的铃声并取消振动；「按停闹钟」按钮用它。 */
    fun stopAll(context: Context) {
        isPreviewPlaying = false
        stop(context)
        runCatching { vibratorOf(context)?.cancel() }
    }

    /** 仅当当前是设置页试听时才停止，避免离开设置页时把正在响的真实番茄闹钟误停。 */
    fun stopPreview(context: Context) {
        if (!isPreviewPlaying) return
        stopAll(context)
    }

    private fun playRingtone(
        context: Context,
        ringtoneUri: String?,
        volume: Int,
        headphoneMode: Boolean,
        loop: Boolean,
    ) {
        stop(context)
        val defaultUri = defaultRingtoneUri()
        val customUri = ringtoneUri?.let { runCatching { it.toUri() }.getOrNull() }
        val primaryUri = customUri ?: defaultUri

        applyVolume(context, volume, headphoneMode)

        val played = tryStartRingtone(context, primaryUri, headphoneMode, loop)
        if (played != null) {
            current = played
            Logger.i("Alerter", "响铃 uri=$primaryUri volume=$volume headphone=$headphoneMode loop=$loop")
            return
        }

        // 自定义铃声失效或无权限时自动回退系统默认闹钟，避免阶段结束完全静默。
        if (customUri != null && defaultUri != null && customUri != defaultUri) {
            Logger.w("Alerter", "自定义铃声不可用，回退系统默认：$customUri")
            val fallback = tryStartRingtone(context, defaultUri, headphoneMode, loop)
            if (fallback != null) {
                current = fallback
                Logger.i("Alerter", "已回退默认铃声 uri=$defaultUri volume=$volume headphone=$headphoneMode loop=$loop")
                return
            }
        }

        // 彻底播放失败时立刻恢复刚刚改过的系统音量。
        restoreVolume(context)
        Logger.w("Alerter", "铃声播放失败，无可用回退：$primaryUri")
    }

    private fun tryStartRingtone(
        context: Context,
        uri: Uri?,
        headphoneMode: Boolean,
        loop: Boolean,
    ): Ringtone? {
        if (uri == null) return null
        val ringtone = runCatching { RingtoneManager.getRingtone(context, uri) }.getOrNull()
            ?: return null
        val usage = if (headphoneMode) {
            AudioAttributes.USAGE_MEDIA
        } else {
            AudioAttributes.USAGE_ALARM
        }
        // API 28 起 Ringtone 才支持 isLooping / audioAttributes。
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            ringtone.isLooping = loop
            ringtone.audioAttributes = AudioAttributes.Builder()
                .setUsage(usage)
                .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                .build()
        }
        return runCatching {
            ringtone.play()
            ringtone
        }.onFailure {
            Logger.w("Alerter", "铃声播放失败 uri=$uri：${it.message}")
        }.getOrNull()
    }

    /**
     * 给对应音频流设音量，并保存原音量以便停响后恢复。
     *
     * 必须在 [Ringtone.play] 之前调用，避免起播瞬间按原音量爆音。
     */
    private fun applyVolume(context: Context, volume: Int, headphoneMode: Boolean) {
        val audio = context.getSystemService(AudioManager::class.java) ?: return
        val stream = if (headphoneMode) AudioManager.STREAM_MUSIC else AudioManager.STREAM_ALARM
        if (savedVolumeStream != null && savedVolumeStream != stream) {
            restoreVolume(context)
        }
        if (savedVolumeStream == null) {
            runCatching {
                savedVolumeLevel = audio.getStreamVolume(stream)
                savedVolumeStream = stream
                savedAppContext = context.applicationContext
            }
        }
        val max = audio.getStreamMaxVolume(stream).coerceAtLeast(1)
        val target = (max * volume.coerceIn(0, 100) / 100f).toInt().coerceIn(0, max)
        runCatching { audio.setStreamVolume(stream, target, 0) }
    }

    private fun restoreVolume(context: Context) {
        val stream = savedVolumeStream ?: return
        val level = savedVolumeLevel ?: return
        savedVolumeStream = null
        savedVolumeLevel = null
        savedAppContext = null
        val audio = context.getSystemService(AudioManager::class.java) ?: return
        runCatching { audio.setStreamVolume(stream, level, 0) }
            .onFailure { Logger.w("Alerter", "恢复音量失败：${it.message}") }
    }

    private fun defaultRingtoneUri(): Uri? =
        RingtoneManager.getDefaultUri(RingtoneManager.TYPE_ALARM)
            ?: RingtoneManager.getDefaultUri(RingtoneManager.TYPE_NOTIFICATION)

    /**
     * 按「响 on / 停 off」波形振动。
     *
     * 波形与 Tomato 一致：`timings = [0, on, off, on]`、`amplitudes = [0, amp, 0, amp]`：
     * - 提醒模式传 [VIBRATION_REPEAT_INDEX]（2）：第一轮立刻响 on、停 off、响 on，之后从下标 2（off）无限循环；
     * - 试听模式传 [VIBRATION_NO_REPEAT]（-1）：只震一轮自动停止。
     */
    private fun vibrate(
        context: Context,
        onMillis: Long,
        offMillis: Long,
        amplitude: Int,
        repeatIndex: Int = VIBRATION_REPEAT_INDEX,
    ) {
        val vibrator = vibratorOf(context) ?: return
        if (!vibrator.hasVibrator()) return

        val spec = buildVibrationSpec(
            onMillis = onMillis,
            offMillis = offMillis,
            amplitude = amplitude,
            hasAmplitudeControl = vibrator.hasAmplitudeControl(),
            loop = repeatIndex != VIBRATION_NO_REPEAT,
        )
        // 系统默认强度用 createWaveform 的无振幅重载（带 -1 的 amplitudes 在部分 ROM 上会被当成 0）。
        val effect = if (spec.amplitudes == null) {
            VibrationEffect.createWaveform(spec.timings, spec.repeatIndex)
        } else {
            VibrationEffect.createWaveform(spec.timings, spec.amplitudes, spec.repeatIndex)
        }
        runCatching { vibrator.vibrate(effect) }
            .onFailure { Logger.w("Alerter", "振动失败：${it.message}") }
    }

    /** 纯 Kotlin 波形参数构造，供 JVM 单测直接验证循环下标与振幅边界。 */
    internal fun buildVibrationSpec(
        onMillis: Long,
        offMillis: Long,
        amplitude: Int,
        hasAmplitudeControl: Boolean,
        loop: Boolean,
    ): VibrationSpec {
        val on = onMillis.coerceAtLeast(MIN_GAP_MILLIS)
        val off = offMillis.coerceAtLeast(MIN_GAP_MILLIS)
        val timings = longArrayOf(0L, on, off, on)
        val repeatIndex = if (loop) VIBRATION_REPEAT_INDEX else VIBRATION_NO_REPEAT
        val amplitudes = if (amplitude < 0 || !hasAmplitudeControl) {
            null
        } else {
            val clamped = amplitude.coerceIn(1, 255)
            intArrayOf(0, clamped, 0, clamped)
        }
        return VibrationSpec(
            timings = timings,
            amplitudes = amplitudes,
            repeatIndex = repeatIndex,
        )
    }

    private fun vibratorOf(context: Context): Vibrator? =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            context.getSystemService(VibratorManager::class.java)?.defaultVibrator
        } else {
            @Suppress("DEPRECATION")
            context.getSystemService(Vibrator::class.java)
        }
}

internal data class VibrationSpec(
    val timings: LongArray,
    val amplitudes: IntArray?,
    val repeatIndex: Int,
) {
    override fun equals(other: Any?): Boolean {
        if (this === other) return true
        if (other !is VibrationSpec) return false
        return timings.contentEquals(other.timings) &&
            (amplitudes == null && other.amplitudes == null ||
                amplitudes != null && other.amplitudes != null && amplitudes.contentEquals(other.amplitudes)) &&
            repeatIndex == other.repeatIndex
    }

    override fun hashCode(): Int {
        var result = timings.contentHashCode()
        result = 31 * result + (amplitudes?.contentHashCode() ?: 0)
        result = 31 * result + repeatIndex
        return result
    }
}
