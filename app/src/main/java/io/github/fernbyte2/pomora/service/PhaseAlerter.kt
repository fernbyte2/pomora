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
import io.github.fernbyte2.pomora.logger.Logger

/**
 * 阶段结束的提醒：响铃 + 振动。
 *
 * 为什么不走通知渠道：计时通知是 IMPORTANCE_LOW 的常驻静音通知，
 * 把它改成会响的渠道会让「每 200ms 刷新一次的进度通知」反复打扰；
 * 而阶段结束只有每 25 分钟一次，用独立的一次性 Ringtone 播更干净，
 * 也才能让用户单独调「铃声音量」而不是跟着通知音量走。
 *
 * 响铃默认走 STREAM_ALARM：番茄钟属于「到时该提醒你」的场景，
 * 手机静音时闹钟流通常仍然有声音，这也符合番茄钟的使用习惯。
 *
 * 阶段 14 起加了耳机模式：`USAGE_ALARM` 在 Android 的音频策略里会被强制路由到扬声器，
 * 哪怕插着耳机也照样外放 —— 在图书馆里这是灾难。切到 `USAGE_MEDIA` 之后，
 * 声音才会跟着耳机/蓝牙走。代价是音量归媒体流管，所以两种模式的音量目标流不同。
 */
object PhaseAlerter {

    /** 振动波形里「停」的那一段至少要有一点，否则 createWaveform 会退化成连续振动。 */
    private const val MIN_GAP_MILLIS = 1L

    /** 正在播放的铃声；新的一次响起前要先停掉上一次，否则会叠着响。 */
    private var current: Ringtone? = null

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
        if (ringEnabled && volume > 0) {
            playRingtone(context, ringtoneUri, volume, headphoneMode, loop = true)
        }
        if (vibrateEnabled) {
            vibrate(context, vibrationOnMillis, vibrationOffMillis, vibrationAmplitude)
        }
    }

    /** 只响铃试听（设置页的「试听」按钮），不振动，也不循环。 */
    fun previewRingtone(
        context: Context,
        ringtoneUri: String?,
        volume: Int,
        headphoneMode: Boolean = false,
    ) {
        playRingtone(context, ringtoneUri, volume, headphoneMode, loop = false)
    }

    /**
     * 振动试听。
     *
     * 与真正提醒用同一条波形，这样设置页里调出来的手感就是实际听到的手感。
     * 波形里重复次数给 2 次就停（不像提醒那样一直循环到用户按停），
     * 免得试听的人被自己设置的「响 5 秒停 0.01 秒」震到怀疑人生。
     */
    fun previewVibration(
        context: Context,
        onMillis: Long,
        offMillis: Long,
        amplitude: Int,
    ) {
        vibrate(context, onMillis, offMillis, amplitude, repeatCycles = 1)
    }

    /** 停掉正在播放的铃声（进入下一阶段或离开试听时调用）。 */
    fun stop() {
        runCatching { current?.stop() }
        current = null
    }

    /** 停掉正在响的铃声并取消振动；「按停闹钟」按钮用它。 */
    fun stopAll(context: Context) {
        stop()
        runCatching { vibratorOf(context)?.cancel() }
    }

    private fun playRingtone(
        context: Context,
        ringtoneUri: String?,
        volume: Int,
        headphoneMode: Boolean,
        loop: Boolean,
    ) {
        stop()
        val uri = resolveUri(ringtoneUri)
        val ringtone = runCatching { RingtoneManager.getRingtone(context, uri) }.getOrNull()
        if (ringtone == null) {
            Logger.w("Alerter", "拿不到铃声：$uri")
            return
        }
        val usage = if (headphoneMode) {
            AudioAttributes.USAGE_MEDIA
        } else {
            AudioAttributes.USAGE_ALARM
        }
        // API 28 起 Ringtone 才支持 isLooping / audioAttributes。
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            // 提醒要一直响到用户按停（Tomato 的 60 秒自动停只是兜底，这里交给用户）；
            // 试听则只响一遍，否则用户点一下就得等它自己停下来。
            ringtone.isLooping = loop
            ringtone.audioAttributes = AudioAttributes.Builder()
                .setUsage(usage)
                .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                .build()
        }
        runCatching { ringtone.play() }
            .onFailure { Logger.w("Alerter", "铃声播放失败：${it.message}") }
        current = ringtone
        applyVolume(context, volume, headphoneMode)
        Logger.i("Alerter", "响铃 uri=$uri volume=$volume headphone=$headphoneMode loop=$loop")
    }

    /**
     * 给对应音频流设音量。
     *
     * `Ringtone` 本身没有音量参数，只能改它所在音频流的音量。
     * 这里只改一次（不是常驻改），所以播完不会把用户的音量留在低值 ——
     * 严格说这仍会改动系统设置，但番茄钟叫醒用户正需要这个效果。
     *
     * 耳机模式下改的是媒体流（`STREAM_MUSIC`）：声音已经走媒体路由了，
     * 再去改闹钟流的音量对实际听到的音量没有任何影响，只会莫名其妙地动到别人的设置。
     */
    private fun applyVolume(context: Context, volume: Int, headphoneMode: Boolean) {
        val audio = context.getSystemService(AudioManager::class.java) ?: return
        val stream = if (headphoneMode) AudioManager.STREAM_MUSIC else AudioManager.STREAM_ALARM
        val max = audio.getStreamMaxVolume(stream).coerceAtLeast(1)
        val target = (max * volume.coerceIn(0, 100) / 100f).toInt().coerceIn(0, max)
        runCatching { audio.setStreamVolume(stream, target, 0) }
    }

    private fun resolveUri(ringtoneUri: String?): Uri {
        val custom = ringtoneUri?.let { runCatching { Uri.parse(it) }.getOrNull() }
        if (custom != null) return custom
        return RingtoneManager.getDefaultUri(RingtoneManager.TYPE_ALARM)
            ?: RingtoneManager.getDefaultUri(RingtoneManager.TYPE_NOTIFICATION)
    }

    /**
     * 按「响 on / 停 off」循环振动，直到 [stopAll] 被调用。
     *
     * 波形与 Tomato 一致：`timings = [0, on, off, on]`、`amplitudes = [0, amp, 0, amp]`、
     * 从下标 2 开始重复 —— 这样第一轮是「立刻响 on、停 off」，之后每次重复都从 off 段开始，
     * 不会出现「刚响完又立刻响一次」的双击感。
     *
     * @param repeatCycles 重复次数；-1 = 一直重复到用户按停，1 = 只震一轮（试听用）
     */
    private fun vibrate(
        context: Context,
        onMillis: Long,
        offMillis: Long,
        amplitude: Int,
        repeatCycles: Int = -1,
    ) {
        val vibrator = vibratorOf(context) ?: return
        if (!vibrator.hasVibrator()) return

        val on = onMillis.coerceAtLeast(MIN_GAP_MILLIS)
        val off = offMillis.coerceAtLeast(MIN_GAP_MILLIS)

        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) {
            @Suppress("DEPRECATION")
            runCatching { vibrator.vibrate(longArrayOf(0L, on, off, on), 2) }
            return
        }

        val timings = longArrayOf(0L, on, off, on)
        // 系统默认强度用 createWaveform 的重载（带 -1 的 amplitudes 在部分 ROM 上会被当成 0）。
        val effect = if (amplitude < 0 || !vibrator.hasAmplitudeControl()) {
            VibrationEffect.createWaveform(timings, repeatCycles)
        } else {
            val amps = intArrayOf(0, amplitude.coerceIn(1, 255), 0, amplitude.coerceIn(1, 255))
            VibrationEffect.createWaveform(timings, amps, repeatCycles)
        }
        runCatching { vibrator.vibrate(effect) }
            .onFailure { Logger.w("Alerter", "振动失败：${it.message}") }
    }

    private fun vibratorOf(context: Context): Vibrator? =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            context.getSystemService(VibratorManager::class.java)?.defaultVibrator
        } else {
            @Suppress("DEPRECATION")
            context.getSystemService(Vibrator::class.java)
        }
}
