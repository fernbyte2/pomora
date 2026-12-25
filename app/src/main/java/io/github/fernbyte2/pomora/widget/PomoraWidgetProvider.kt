package io.github.fernbyte2.pomora.widget

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.os.SystemClock
import android.view.View
import android.widget.RemoteViews
import io.github.fernbyte2.pomora.MainActivity
import io.github.fernbyte2.pomora.PomoraApplication
import io.github.fernbyte2.pomora.R
import io.github.fernbyte2.pomora.data.model.SessionPhase
import io.github.fernbyte2.pomora.logger.Logger
import io.github.fernbyte2.pomora.timer.TimerUiState
import io.github.fernbyte2.pomora.util.TimerStatus
import io.github.fernbyte2.pomora.util.appLocalizedContext
import io.github.fernbyte2.pomora.util.formatMinutesText
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlin.math.roundToInt

/**
 * 轻量桌面小组件（原生 `AppWidgetProvider` + `RemoteViews`，零额外依赖）。
 *
 * 省电策略：
 * - 绝不每秒刷新小组件；
 * - 仅在状态跃迁、会话入库、目标变更或系统 30 分钟定期更新时刷新一次；
 * - 运行中利用系统原生 `<Chronometer android:countDown="true" />` 由桌面自行倒计时，零唤醒耗电。
 */
class PomoraWidgetProvider : AppWidgetProvider() {

    override fun onUpdate(
        context: Context,
        appWidgetManager: AppWidgetManager,
        appWidgetIds: IntArray,
    ) {
        val pendingResult = goAsync()
        widgetScope.launch {
            try {
                updateWidgets(context, appWidgetManager, appWidgetIds)
            } finally {
                pendingResult.finish()
            }
        }
    }

    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action == ACTION_TOGGLE) {
            val pendingResult = goAsync()
            widgetScope.launch {
                try {
                    val app = context.applicationContext as? PomoraApplication
                    if (app != null) {
                        val controller = app.timerController
                        controller.awaitRecovered()
                        Logger.i("Widget", "桌面小组件触发一键切换")
                        if (controller.state.value.alarmRinging) {
                            controller.dismissAlarm()
                        } else {
                            controller.toggle()
                        }
                    }
                    updateAllSync(context)
                } finally {
                    pendingResult.finish()
                }
            }
            return
        }
        super.onReceive(context, intent)
    }

    companion object {
        const val ACTION_TOGGLE = "io.github.fernbyte2.pomora.widget.ACTION_TOGGLE"

        private const val REQUEST_OPEN_APP = 2001
        private const val REQUEST_TOGGLE = 2002

        private val widgetScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

        /** 异步刷新桌面上全部 Pomora 小组件（若用户未添加小组件则立即返回，零查询开销）。 */
        fun requestUpdate(context: Context) {
            val appContext = context.applicationContext
            val manager = AppWidgetManager.getInstance(appContext) ?: return
            val ids = manager.getAppWidgetIds(ComponentName(appContext, PomoraWidgetProvider::class.java))
            if (ids.isEmpty()) return
            widgetScope.launch {
                runCatching { updateWidgets(appContext, manager, ids) }
                    .onFailure { Logger.w("Widget", "刷新桌面小组件失败：${it.message}") }
            }
        }

        private suspend fun updateAllSync(context: Context) {
            val appContext = context.applicationContext
            val manager = AppWidgetManager.getInstance(appContext) ?: return
            val ids = manager.getAppWidgetIds(ComponentName(appContext, PomoraWidgetProvider::class.java))
            if (ids.isEmpty()) return
            runCatching { updateWidgets(appContext, manager, ids) }
                .onFailure { Logger.w("Widget", "刷新桌面小组件失败：${it.message}") }
        }

        private suspend fun updateWidgets(
            context: Context,
            manager: AppWidgetManager,
            appWidgetIds: IntArray,
        ) {
            if (appWidgetIds.isEmpty()) return
            val app = context.applicationContext as? PomoraApplication
            val todayMinutes = runCatching {
                app?.sessionRepository?.getTodayMinutes(SessionPhase.WORK) ?: 0
            }.getOrDefault(0)
            val dailyGoal = app?.dailyGoalMinutes?.value ?: 0
            val timerState: TimerUiState? = if (app?.isTimerControllerInitialized == true) {
                app.timerController.state.value
            } else {
                null
            }

            val views = buildRemoteViews(
                context = context,
                todayMinutes = todayMinutes,
                dailyGoalMinutes = dailyGoal,
                timerState = timerState,
            )
            for (widgetId in appWidgetIds) {
                manager.updateAppWidget(widgetId, views)
            }
        }

        private fun buildRemoteViews(
            context: Context,
            todayMinutes: Int,
            dailyGoalMinutes: Int,
            timerState: TimerUiState?,
        ): RemoteViews {
            val localized = context.appLocalizedContext()
            val res = localized.resources
            val views = RemoteViews(context.packageName, R.layout.widget_pomora)

            val openIntent = PendingIntent.getActivity(
                context,
                REQUEST_OPEN_APP,
                Intent(context, MainActivity::class.java).apply {
                    flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
                },
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
            )
            views.setOnClickPendingIntent(R.id.widget_root, openIntent)

            val toggleIntent = PendingIntent.getBroadcast(
                context,
                REQUEST_TOGGLE,
                Intent(context, PomoraWidgetProvider::class.java).setAction(ACTION_TOGGLE),
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
            )
            views.setOnClickPendingIntent(R.id.widget_action_button, toggleIntent)

            val isRunning = timerState?.status == TimerStatus.RUNNING
            val isPaused = timerState?.status == TimerStatus.PAUSED
            val isRinging = timerState?.alarmRinging == true

            val phaseText = timerState?.let { res.getString(it.phase.labelRes) }
                ?: res.getString(R.string.app_name)
            views.setTextViewText(R.id.widget_title, phaseText)

            val buttonLabel = when {
                isRinging -> res.getString(R.string.timer_action_stop_alarm)
                isRunning -> res.getString(R.string.timer_action_pause)
                isPaused -> res.getString(R.string.timer_action_resume)
                else -> res.getString(R.string.widget_action_start)
            }
            views.setTextViewText(R.id.widget_action_button, buttonLabel)

            if (isRunning && timerState != null) {
                val baseElapsed = SystemClock.elapsedRealtime() + timerState.remainingMillis.coerceAtLeast(0L)
                views.setViewVisibility(R.id.widget_chronometer, View.VISIBLE)
                views.setViewVisibility(R.id.widget_status_text, View.GONE)
                views.setChronometer(R.id.widget_chronometer, baseElapsed, null, true)
                views.setChronometerCountDown(R.id.widget_chronometer, true)
            } else {
                views.setChronometer(R.id.widget_chronometer, SystemClock.elapsedRealtime(), null, false)
                views.setViewVisibility(R.id.widget_chronometer, View.GONE)
                views.setViewVisibility(R.id.widget_status_text, View.VISIBLE)
                val statusText = when {
                    isRinging -> res.getString(R.string.timer_alarm_title)
                    isPaused && timerState != null ->
                        "${res.getString(R.string.timer_status_paused)} · ${timerState.timeText}"
                    else -> res.getString(R.string.timer_status_idle)
                }
                views.setTextViewText(R.id.widget_status_text, statusText)
            }

            val todayFormatted = formatMinutesText(res, todayMinutes)
            val summaryText = if (dailyGoalMinutes > 0) {
                res.getString(
                    R.string.widget_today_with_goal,
                    todayFormatted,
                    formatMinutesText(res, dailyGoalMinutes),
                )
            } else {
                res.getString(R.string.widget_today_focus, todayFormatted)
            }
            views.setTextViewText(R.id.widget_today_text, summaryText)

            if (dailyGoalMinutes > 0) {
                val progress = ((todayMinutes.toFloat() / dailyGoalMinutes.toFloat()) * 100f)
                    .roundToInt()
                    .coerceIn(0, 100)
                views.setViewVisibility(R.id.widget_goal_progress, View.VISIBLE)
                views.setProgressBar(R.id.widget_goal_progress, 100, progress, false)
            } else {
                views.setViewVisibility(R.id.widget_goal_progress, View.GONE)
            }

            return views
        }
    }
}
