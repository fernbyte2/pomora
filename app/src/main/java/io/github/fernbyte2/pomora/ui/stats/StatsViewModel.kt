package io.github.fernbyte2.pomora.ui.stats

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import io.github.fernbyte2.pomora.PomoraApplication
import io.github.fernbyte2.pomora.data.repository.StatsOverview
import io.github.fernbyte2.pomora.util.DateTimeUtils
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class StatsViewModel(application: Application) : AndroidViewModel(application) {

    private val app = application as PomoraApplication
    private val repository by lazy { app.sessionRepository }

    val sessionsRevision: StateFlow<Long> = app.sessionsRevision

    private val initialPreload = app.peekPreloadedStats()
    private val _state = MutableStateFlow(
        if (initialPreload != null) {
            StatsUiState.fromOverview(
                overview = initialPreload.second,
                dailyGoalMinutes = app.dailyGoalMinutes.value,
            )
        } else {
            StatsUiState.initial(dailyGoalMinutes = app.dailyGoalMinutes.value)
        }
    )
    val state: StateFlow<StatsUiState> = _state.asStateFlow()

    @Volatile
    private var loadedRevision: Long = initialPreload?.first ?: -1L

    @Volatile
    private var loadedDayStart: Long = initialPreload?.second?.dayStartMillis ?: -1L

    private var refreshJob: Job? = null
    private var inFlightRevision: Long = -1L
    private var inFlightDayStart: Long = -1L

    init {
        // 目标改了就重算完成度，不必等下次滑回统计页。
        viewModelScope.launch {
            app.dailyGoalMinutes.collect { goal ->
                _state.update { current ->
                    if (current.dailyGoalMinutes == goal) current
                    else current.copy(dailyGoalMinutes = goal)
                }
            }
        }
        if (initialPreload == null) {
            viewModelScope.launch {
                val preloaded = app.awaitInitialStats()
                if (preloaded != null) {
                    applyOverview(preloaded.first, preloaded.second)
                    // 预热期间若发生过写入，再补刷一次保证数据最新。
                    if (app.sessionsRevision.value != preloaded.first) {
                        refresh()
                    }
                } else {
                    refresh()
                }
            }
        }
    }

    /**
     * 按需刷新：只有 `sessions` 表发生过写操作或已跨自然日（或尚未完成首次加载）时才查库。
     *
     * 避免冷启动后立刻切到统计页、或在各 Tab 间来回切换时无意义地重复扫库和触发整页重组。
     */
    fun refreshIfNeeded() {
        val currentRev = app.sessionsRevision.value
        val todayStart = DateTimeUtils.startOfDay(System.currentTimeMillis())
        if (loadedRevision == currentRev && loadedDayStart == todayStart) {
            return
        }
        refresh(targetRevision = currentRev, targetDayStart = todayStart)
    }

    /** 强制重新加载统计首页快照（2 条并发 SQL + IO 线程构建不可变 UI 状态）。 */
    fun refresh(
        targetRevision: Long = app.sessionsRevision.value,
        targetDayStart: Long = DateTimeUtils.startOfDay(System.currentTimeMillis()),
    ) {
        if (refreshJob?.isActive == true &&
            inFlightRevision == targetRevision &&
            inFlightDayStart == targetDayStart
        ) {
            return
        }
        refreshJob?.cancel()
        inFlightRevision = targetRevision
        inFlightDayStart = targetDayStart
        refreshJob = viewModelScope.launch {
            val revBeforeQuery = app.sessionsRevision.value
            val (overview, nextState) = withContext(Dispatchers.IO) {
                val loaded = repository.loadStatsOverview()
                loaded to StatsUiState.fromOverview(
                    overview = loaded,
                    dailyGoalMinutes = app.dailyGoalMinutes.value,
                )
            }
            loadedRevision = revBeforeQuery
            loadedDayStart = overview.dayStartMillis
            _state.update { current ->
                // 若查库期间目标有更新，保留最新 dailyGoalMinutes。
                val resolved = if (nextState.dailyGoalMinutes == current.dailyGoalMinutes) {
                    nextState
                } else {
                    nextState.copy(dailyGoalMinutes = current.dailyGoalMinutes)
                }
                if (current == resolved) current else resolved
            }
        }
    }

    private suspend fun applyOverview(revision: Long, overview: StatsOverview) {
        val nextState = withContext(Dispatchers.Default) {
            StatsUiState.fromOverview(
                overview = overview,
                dailyGoalMinutes = app.dailyGoalMinutes.value,
            )
        }
        loadedRevision = revision
        loadedDayStart = overview.dayStartMillis
        _state.update { current ->
            val resolved = if (nextState.dailyGoalMinutes == current.dailyGoalMinutes) {
                nextState
            } else {
                nextState.copy(dailyGoalMinutes = current.dailyGoalMinutes)
            }
            if (current == resolved) current else resolved
        }
    }
}
