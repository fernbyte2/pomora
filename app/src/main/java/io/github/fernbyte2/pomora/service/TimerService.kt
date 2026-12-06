package io.github.fernbyte2.pomora.service

import android.annotation.SuppressLint
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import io.github.fernbyte2.pomora.MainActivity
import io.github.fernbyte2.pomora.PomoraApplication
import io.github.fernbyte2.pomora.R
import io.github.fernbyte2.pomora.logger.Logger
import io.github.fernbyte2.pomora.util.appLocalizedContext

/**
 * 计时前台服务：只负责把当前计时状态渲染成常驻通知，真正的计时逻辑在 TimerController。
 *
 * 通过 [start] / [update] / [stop] 三个静态入口驱动，避免与 Controller 双向绑定。
 *
 * 阶段 14 起多了一个「停止闹钟」动作：阶段走完后闹钟会一直响到用户按停为止，
 * 如果用户此刻不在 App 里（甚至锁屏），通知栏上的这个按钮就是唯一能按到的入口。
 */
class TimerService : Service() {

    override fun onCreate() {
        super.onCreate()
        createChannel()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_START -> {
                ServiceCompat.startForeground(
                    this,
                    NOTIFICATION_ID,
                    buildNotification(readState(intent)),
                    foregroundServiceType()
                )
                Logger.i("Service", "前台服务启动")
            }

            ACTION_UPDATE -> {
                val notification = buildNotification(readState(intent))
                if (canPostNotifications()) {
                    postUpdate(notification)
                }
            }

            ACTION_STOP_ALARM -> {
                // 通知栏的「停止闹钟」：走 Controller 的统一入口，
                // 这样「按停后是否自动开始下一阶段」的开关对两种入口表现一致。
                (application as? PomoraApplication)?.timerController?.dismissAlarm()
                Logger.i("Service", "从通知停止闹钟")
            }

            ACTION_STOP -> {
                ServiceCompat.stopForeground(this, ServiceCompat.STOP_FOREGROUND_REMOVE)
                Logger.i("Service", "前台服务停止")
                stopSelf()
            }
        }
        return START_NOT_STICKY
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onDestroy() {
        ServiceCompat.stopForeground(this, ServiceCompat.STOP_FOREGROUND_REMOVE)
        super.onDestroy()
    }

    private fun createChannel() {
        val res = appLocalizedContext().resources
        val channel = NotificationChannel(
            CHANNEL_ID,
            res.getString(R.string.notification_channel_name),
            NotificationManager.IMPORTANCE_LOW
        ).apply {
            description = res.getString(R.string.notification_channel_desc)
            setShowBadge(false)
            enableVibration(false)
            setSound(null, null)
        }
        getSystemService(NotificationManager::class.java).createNotificationChannel(channel)
    }

    private fun buildNotification(state: TimerNotificationState): Notification {
        val contentIntent = PendingIntent.getActivity(
            this,
            0,
            Intent(this, MainActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
            },
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val builder = NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_notification_timer)
            .setContentTitle(state.title)
            .setContentText(state.text)
            .setContentIntent(contentIntent)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setSilent(true)
            .setShowWhen(false)
            .setCategory(NotificationCompat.CATEGORY_STOPWATCH)
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .setForegroundServiceBehavior(NotificationCompat.FOREGROUND_SERVICE_IMMEDIATE)

        if (state.alarmRinging) {
            val res = appLocalizedContext().resources
            // 闹钟响着时不再画进度条 —— 进度已经走完，画一条满格只是噪音；
            // 改成一个明确的「停止闹钟」按钮更有用。
            builder.addAction(
                0,
                res.getString(R.string.notification_action_stop_alarm),
                PendingIntent.getService(
                    this,
                    REQUEST_STOP_ALARM,
                    Intent(this, TimerService::class.java).setAction(ACTION_STOP_ALARM),
                    PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
                )
            )
        } else {
            builder.setProgress(100, state.progressPercent, false)
        }

        return builder.build()
    }

    private fun canPostNotifications(): Boolean =
        Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU ||
            ContextCompat.checkSelfPermission(
                this,
                android.Manifest.permission.POST_NOTIFICATIONS
            ) == PackageManager.PERMISSION_GRANTED

    /** 调用方已用 [canPostNotifications] 做过运行时检查，这里只是消除 lint 的静态误报。 */
    @SuppressLint("MissingPermission")
    private fun postUpdate(notification: Notification) {
        NotificationManagerCompat.from(this).notify(NOTIFICATION_ID, notification)
    }

    private fun foregroundServiceType(): Int =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE
        } else {
            0
        }

    private fun readState(intent: Intent): TimerNotificationState = TimerNotificationState(
        title = intent.getStringExtra(EXTRA_TITLE).orEmpty(),
        text = intent.getStringExtra(EXTRA_TEXT).orEmpty(),
        progressPercent = intent.getIntExtra(EXTRA_PROGRESS, 0),
        alarmRinging = intent.getBooleanExtra(EXTRA_ALARM, false)
    )

    companion object {
        const val ACTION_START = "io.github.fernbyte2.pomora.timer.START"
        const val ACTION_UPDATE = "io.github.fernbyte2.pomora.timer.UPDATE"
        const val ACTION_STOP = "io.github.fernbyte2.pomora.timer.STOP"
        const val ACTION_STOP_ALARM = "io.github.fernbyte2.pomora.timer.STOP_ALARM"

        private const val CHANNEL_ID = "pomora_timer"
        private const val NOTIFICATION_ID = 1001
        private const val REQUEST_STOP_ALARM = 1002

        private const val EXTRA_TITLE = "extra_title"
        private const val EXTRA_TEXT = "extra_text"
        private const val EXTRA_PROGRESS = "extra_progress"
        private const val EXTRA_ALARM = "extra_alarm"

        fun start(context: Context, state: TimerNotificationState) {
            ContextCompat.startForegroundService(
                context,
                buildIntent(context, ACTION_START, state)
            )
        }

        fun update(context: Context, state: TimerNotificationState) {
            context.startService(buildIntent(context, ACTION_UPDATE, state))
        }

        fun stop(context: Context) {
            context.stopService(Intent(context, TimerService::class.java))
        }

        private fun buildIntent(
            context: Context,
            action: String,
            state: TimerNotificationState
        ): Intent = Intent(context, TimerService::class.java).apply {
            this.action = action
            putExtra(EXTRA_TITLE, state.title)
            putExtra(EXTRA_TEXT, state.text)
            putExtra(EXTRA_PROGRESS, state.progressPercent)
            putExtra(EXTRA_ALARM, state.alarmRinging)
        }
    }
}

/** 通知里展示的计时快照。 */
data class TimerNotificationState(
    val title: String,
    val text: String,
    val progressPercent: Int,
    val alarmRinging: Boolean = false
)
