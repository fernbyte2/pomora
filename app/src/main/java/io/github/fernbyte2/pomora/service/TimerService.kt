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
 * 通过 [start] / [update] / [stop] 三个静态入口驱动，避免与 Controller 双向绑定：
 * - [start] 启动前台服务并挂上常驻通知；
 * - [update] 直接通过 [NotificationManagerCompat.notify] 刷新已有通知，避免后台反复 `startService()`
 *   在 Android 12+ 触发 `BackgroundServiceStartNotAllowedException`；
 * - [stop] 停止服务并移除常驻通知。
 *
 * 阶段走完后闹钟会一直响到用户按停为止，通知栏上挂「停止闹钟」按钮，锁屏时也能一键按停。
 */
class TimerService : Service() {

    override fun onCreate() {
        super.onCreate()
        createChannel(this)
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_START -> {
                ServiceCompat.startForeground(
                    this,
                    NOTIFICATION_ID,
                    buildNotification(this, readState(intent)),
                    foregroundServiceType()
                )
                isForegroundRunning = true
                Logger.i("Service", "前台服务启动")
            }

            ACTION_UPDATE -> {
                val notification = buildNotification(this, readState(intent))
                if (canPostNotifications(this)) {
                    postUpdate(this, notification)
                }
            }

            ACTION_TOGGLE -> {
                val app = application as? PomoraApplication
                Logger.i("Service", "从通知切换暂停/继续")
                if (app != null) {
                    app.timerController.toggleFromNotification {
                        if (!isForegroundRunning) stopSelf(startId)
                    }
                } else {
                    stopSelf(startId)
                }
            }

            ACTION_SKIP -> {
                val app = application as? PomoraApplication
                Logger.i("Service", "从通知跳过当前阶段")
                if (app != null) {
                    app.timerController.skipFromNotification {
                        if (!isForegroundRunning) stopSelf(startId)
                    }
                } else {
                    stopSelf(startId)
                }
            }

            ACTION_STOP_ALARM -> {
                // 通知栏的「停止闹钟」：走 Controller 的异步恢复入口，
                // 即使进程已被回收或刚开机也能先恢复状态再按停，同时遵循「自动开始下一阶段」开关。
                val app = application as? PomoraApplication
                Logger.i("Service", "从通知停止闹钟")
                if (app != null) {
                    app.timerController.dismissAlarmFromNotification {
                        if (!isForegroundRunning) stopSelf(startId)
                    }
                } else {
                    stopSelf(startId)
                }
            }

            ACTION_STOP -> {
                isForegroundRunning = false
                ServiceCompat.stopForeground(this, ServiceCompat.STOP_FOREGROUND_REMOVE)
                Logger.i("Service", "前台服务停止")
                stopSelf()
            }
        }
        return START_NOT_STICKY
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onDestroy() {
        isForegroundRunning = false
        ServiceCompat.stopForeground(this, ServiceCompat.STOP_FOREGROUND_REMOVE)
        (application as? PomoraApplication)?.onTimerServiceDestroyed()
        super.onDestroy()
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
        alarmRinging = intent.getBooleanExtra(EXTRA_ALARM, false),
        isPaused = intent.getBooleanExtra(EXTRA_PAUSED, false),
    )

    companion object {
        const val ACTION_START = "io.github.fernbyte2.pomora.timer.START"
        const val ACTION_UPDATE = "io.github.fernbyte2.pomora.timer.UPDATE"
        const val ACTION_STOP = "io.github.fernbyte2.pomora.timer.STOP"
        const val ACTION_STOP_ALARM = "io.github.fernbyte2.pomora.timer.STOP_ALARM"
        const val ACTION_TOGGLE = "io.github.fernbyte2.pomora.timer.TOGGLE"
        const val ACTION_SKIP = "io.github.fernbyte2.pomora.timer.SKIP"

        private const val CHANNEL_ID = "pomora_timer"
        private const val NOTIFICATION_ID = 1001
        private const val REQUEST_STOP_ALARM = 1002
        private const val REQUEST_TOGGLE = 1003
        private const val REQUEST_SKIP = 1004

        private const val EXTRA_TITLE = "extra_title"
        private const val EXTRA_TEXT = "extra_text"
        private const val EXTRA_PROGRESS = "extra_progress"
        private const val EXTRA_ALARM = "extra_alarm"
        private const val EXTRA_PAUSED = "extra_paused"

        @Volatile
        var isForegroundRunning: Boolean = false
            private set

        fun start(context: Context, state: TimerNotificationState): Boolean = runCatching {
            ContextCompat.startForegroundService(
                context,
                buildIntent(context, ACTION_START, state)
            )
            true
        }.onFailure {
            Logger.w("Service", "启动前台服务失败：${it.message}")
        }.getOrDefault(false)

        fun update(context: Context, state: TimerNotificationState) {
            if (!isForegroundRunning) return
            if (!canPostNotifications(context)) return
            createChannel(context)
            postUpdate(context, buildNotification(context, state))
        }

        fun stop(context: Context) {
            isForegroundRunning = false
            runCatching {
                context.stopService(Intent(context, TimerService::class.java))
            }
        }

        /**
         * 降级通道：用普通通知发布同一条计时/提醒通知。
         *
         * 两个场景会走到这里：
         * - `targetSdk 35+` 限制下 `startForegroundService()` 被系统拒绝（例如用户刚锁屏、
         *   应用在后台被判定为不允许启动前台服务）；
         * - [io.github.fernbyte2.pomora.service.BootCompletedReceiver] 结算超期阶段 ——
         *   那里**绝对不能**调 `startForegroundService()`，否则重启后必崩。
         *
         * 通知本身没变（点进去仍然是 App 的计时页，响铃时带「停止闹钟」按钮），
         * 只是它不再绑定前台服务：进程被回收后通知可能被系统清掉，提醒已经发出去了就算达标。
         */
        @SuppressLint("MissingPermission")
        fun postFallbackNotification(context: Context, state: TimerNotificationState) {
            if (!canPostNotifications(context)) return
            createChannel(context)
            runCatching {
                NotificationManagerCompat.from(context)
                    .notify(NOTIFICATION_ID, buildNotification(context, state, ongoing = false))
            }.onFailure { Logger.w("Service", "降级通知发布失败：${it.message}") }
        }

        /** 主动清除常驻或降级通道发出的计时通知。 */
        fun cancelNotification(context: Context) {
            runCatching {
                NotificationManagerCompat.from(context).cancel(NOTIFICATION_ID)
            }.onFailure { Logger.w("Service", "清除通知失败：${it.message}") }
        }

        private fun createChannel(context: Context) {
            val res = context.appLocalizedContext().resources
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
            context.getSystemService(NotificationManager::class.java)
                ?.createNotificationChannel(channel)
        }

        private fun buildNotification(
            context: Context,
            state: TimerNotificationState,
            ongoing: Boolean = true,
        ): Notification {
            val contentIntent = PendingIntent.getActivity(
                context,
                0,
                Intent(context, MainActivity::class.java).apply {
                    flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
                },
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )

            val builder = NotificationCompat.Builder(context, CHANNEL_ID)
                .setSmallIcon(R.drawable.ic_notification_timer)
                .setContentTitle(state.title)
                .setContentText(state.text)
                .setContentIntent(contentIntent)
                .setOngoing(ongoing)
                .setAutoCancel(!ongoing)
                .setOnlyAlertOnce(true)
                .setSilent(true)
                .setShowWhen(false)
                .setCategory(NotificationCompat.CATEGORY_STOPWATCH)
                .setPriority(NotificationCompat.PRIORITY_LOW)
                .setForegroundServiceBehavior(NotificationCompat.FOREGROUND_SERVICE_IMMEDIATE)

            val res = context.appLocalizedContext().resources
            if (state.alarmRinging) {
                // 闹钟响着时不再画进度条，保留唯一的「停止闹钟」按钮，避免误触跳过。
                builder.addAction(
                    0,
                    res.getString(R.string.notification_action_stop_alarm),
                    PendingIntent.getService(
                        context,
                        REQUEST_STOP_ALARM,
                        Intent(context, TimerService::class.java).setAction(ACTION_STOP_ALARM),
                        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
                    )
                )
            } else {
                builder.setProgress(100, state.progressPercent, false)
                val toggleLabel = if (state.isPaused) {
                    res.getString(R.string.notification_action_resume)
                } else {
                    res.getString(R.string.notification_action_pause)
                }
                builder.addAction(
                    0,
                    toggleLabel,
                    PendingIntent.getService(
                        context,
                        REQUEST_TOGGLE,
                        Intent(context, TimerService::class.java).setAction(ACTION_TOGGLE),
                        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
                    )
                )
                builder.addAction(
                    0,
                    res.getString(R.string.notification_action_skip),
                    PendingIntent.getService(
                        context,
                        REQUEST_SKIP,
                        Intent(context, TimerService::class.java).setAction(ACTION_SKIP),
                        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
                    )
                )
            }

            return builder.build()
        }

        private fun canPostNotifications(context: Context): Boolean =
            Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU ||
                ContextCompat.checkSelfPermission(
                    context,
                    android.Manifest.permission.POST_NOTIFICATIONS
                ) == PackageManager.PERMISSION_GRANTED

        /** 调用方已用 [canPostNotifications] 做过运行时检查，这里只是消除 lint 的静态误报。 */
        @SuppressLint("MissingPermission")
        private fun postUpdate(context: Context, notification: Notification) {
            NotificationManagerCompat.from(context).notify(NOTIFICATION_ID, notification)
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
            putExtra(EXTRA_PAUSED, state.isPaused)
        }
    }
}

/** 通知里展示的计时快照。 */
data class TimerNotificationState(
    val title: String,
    val text: String,
    val progressPercent: Int,
    val alarmRinging: Boolean = false,
    val isPaused: Boolean = false,
)
