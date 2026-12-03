package com.david.pomodoro.ui.stats

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.david.pomodoro.PomodoroApplication
import com.david.pomodoro.data.model.SessionPhase
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

class StatsViewModel(application: Application) : AndroidViewModel(application) {

    private val app = application as PomodoroApplication
    private val repository = app.sessionRepository

    private val _state = MutableStateFlow(StatsUiState())
    val state: StateFlow<StatsUiState> = _state.asStateFlow()

    init {
        // 目标改了就重算完成度，不必等下次滑回统计页。
        viewModelScope.launch {
            app.dailyGoalMinutes.collect { goal ->
                _state.update { it.copy(dailyGoalMinutes = goal) }
            }
        }
        refresh()
    }

    /**
     * 重新读一遍全部统计。
     *
     * 三档一起读：主页面三张卡片各自要「总时长 + 迷你柱状图」，
     * 详情页还要时段分布；按需加载会让卡片先空一下再跳数字。
     * 三档之间没有依赖，用 async 并发跑，总耗时约等于最慢的那一档。
     */
    fun refresh() {
        viewModelScope.launch {
            val todayFocus = repository.getTodayMinutes(SessionPhase.WORK)
            val todayBreak = repository.getTodayMinutes(SessionPhase.BREAK)
            val todayCount = repository.getTodayCount()
            val totalFocus = repository.getTotalFocusMinutes()
            val totalCount = repository.getTotalCount()
            val ranges = coroutineScope {
                StatsRange.entries.associateWith { range ->
                    async {
                        RangeStats(
                            range = range,
                            dailyMinutes = repository.getDailyMinutes(days = range.days),
                            hourMinutes = repository.getFocusMinutesByHour(days = range.days)
                        )
                    }
                }.mapValues { (_, deferred) -> deferred.await() }
            }
            _state.update {
                it.copy(
                    todayFocusMinutes = todayFocus,
                    todayBreakMinutes = todayBreak,
                    todayCount = todayCount,
                    totalFocusMinutes = totalFocus,
                    totalCount = totalCount,
                    ranges = ranges
                )
            }
        }
    }
}
