package io.github.fernbyte2.pomora.ui.stats

import android.content.res.Resources
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.fernbyte2.pomora.PomoraApplication
import io.github.fernbyte2.pomora.R
import io.github.fernbyte2.pomora.data.db.SessionWithTask
import io.github.fernbyte2.pomora.data.model.SessionPhase
import io.github.fernbyte2.pomora.data.model.SessionStatus
import io.github.fernbyte2.pomora.data.repository.SessionRepository
import io.github.fernbyte2.pomora.ui.util.PageScaffold
import io.github.fernbyte2.pomora.ui.util.nextCard
import io.github.fernbyte2.pomora.util.DateTimeUtils
import io.github.fernbyte2.pomora.util.formatMinutesText
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import top.yukonga.miuix.kmp.basic.Button
import top.yukonga.miuix.kmp.basic.ButtonDefaults
import top.yukonga.miuix.kmp.basic.Card
import top.yukonga.miuix.kmp.basic.HorizontalDivider
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.basic.IconButton
import top.yukonga.miuix.kmp.basic.SmallTitle
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.basic.TextButton
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.icon.extended.Delete
import top.yukonga.miuix.kmp.overlay.OverlayDialog
import top.yukonga.miuix.kmp.theme.MiuixTheme
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle

private enum class SessionHistoryFilter {
    ALL,
    FOCUS_ONLY,
}

/**
 * 专注记录明细页（二级）：按自然日分组展示历史专注/休息/放弃记录，支持筛选与安全删除单条误记录。
 *
 * 跨零点会话与统计页保持同一权威口径：统一按 `startTime` 归属到开始当天。
 */
@Composable
fun SessionHistoryScreen(onBack: () -> Unit) {
    val context = LocalContext.current
    val resources = LocalResources.current
    val app = context.applicationContext as PomoraApplication
    val scope = rememberCoroutineScope()

    val sessionsFlow = remember(app) {
        app.sessionRepository
            .observeRecentWithTask(SessionRepository.DEFAULT_HISTORY_LIMIT)
            .flowOn(Dispatchers.IO)
    }
    val allSessions by sessionsFlow.collectAsStateWithLifecycle(initialValue = emptyList())
    var filter by rememberSaveable { mutableStateOf(SessionHistoryFilter.ALL) }
    var pendingDelete by remember { mutableStateOf<SessionWithTask?>(null) }

    val zone = remember { ZoneId.systemDefault() }
    val today = remember(allSessions.size) { LocalDate.now(zone) }
    val filtered = remember(allSessions, filter) {
        when (filter) {
            SessionHistoryFilter.ALL -> allSessions
            SessionHistoryFilter.FOCUS_ONLY -> allSessions.filter { it.phase == SessionPhase.WORK }
        }
    }
    val grouped = remember(filtered, zone) {
        filtered.groupBy { DateTimeUtils.localDate(it.startTime, zone) }
            .entries
            .sortedByDescending { it.key }
    }

    PageScaffold(title = stringResource(R.string.session_history_title), onBack = onBack) {
        item(key = "filter") {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = 12.dp, end = 12.dp, top = 12.dp, bottom = 4.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                FilterChipButton(
                    text = stringResource(R.string.session_history_filter_all),
                    selected = filter == SessionHistoryFilter.ALL,
                    onClick = { filter = SessionHistoryFilter.ALL },
                    modifier = Modifier.weight(1f),
                )
                FilterChipButton(
                    text = stringResource(R.string.session_history_filter_focus),
                    selected = filter == SessionHistoryFilter.FOCUS_ONLY,
                    onClick = { filter = SessionHistoryFilter.FOCUS_ONLY },
                    modifier = Modifier.weight(1f),
                )
            }
        }

        if (grouped.isEmpty()) {
            item(key = "empty") {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 24.dp, vertical = 72.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Text(
                            text = stringResource(R.string.session_history_empty_title),
                            style = MiuixTheme.textStyles.title3,
                            color = MiuixTheme.colorScheme.onBackground,
                            textAlign = TextAlign.Center,
                        )
                        Spacer(Modifier.height(6.dp))
                        Text(
                            text = stringResource(R.string.session_history_empty_subtitle),
                            style = MiuixTheme.textStyles.body2,
                            color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                            textAlign = TextAlign.Center,
                        )
                    }
                }
            }
        } else {
            grouped.forEach { (date, daySessions) ->
                item(key = "day_$date") {
                    SmallTitle(formatDayHeader(resources, date, today))
                    Card(modifier = Modifier.nextCard().fillMaxWidth()) {
                        daySessions.forEachIndexed { index, session ->
                            SessionHistoryRow(
                                session = session,
                                zone = zone,
                                onDelete = { pendingDelete = session },
                            )
                            if (index < daySessions.lastIndex) {
                                HorizontalDivider(
                                    modifier = Modifier.padding(horizontal = 20.dp),
                                )
                            }
                        }
                    }
                }
            }
        }
    }

    pendingDelete?.let { target ->
        SessionDeleteDialog(
            session = target,
            onDismiss = { pendingDelete = null },
            onConfirm = {
                pendingDelete = null
                scope.launch {
                    withContext(Dispatchers.IO) {
                        app.sessionRepository.deleteSessionAndSyncTask(
                            session = target,
                            database = app.database,
                            taskDao = app.database.taskDao(),
                        )
                    }
                }
            },
        )
    }
}

@Composable
private fun FilterChipButton(
    text: String,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    TextButton(
        text = text,
        onClick = onClick,
        modifier = modifier,
        colors = if (selected) {
            ButtonDefaults.textButtonColorsPrimary()
        } else {
            ButtonDefaults.textButtonColors()
        },
    )
}

@Composable
private fun SessionHistoryRow(
    session: SessionWithTask,
    zone: ZoneId,
    onDelete: () -> Unit,
) {
    val colors = MiuixTheme.colorScheme
    val timeRangeText = remember(session.startTime, session.durationMinutes, zone) {
        formatTimeRange(session.startTime, session.durationMinutes, zone)
    }
    val phaseLabel = when (session.phase) {
        SessionPhase.WORK -> stringResource(R.string.stats_focus)
        SessionPhase.BREAK -> stringResource(R.string.stats_break)
    }
    val statusLabel = when (session.status) {
        SessionStatus.COMPLETED -> stringResource(R.string.session_history_status_completed)
        SessionStatus.CANCELLED -> stringResource(R.string.session_history_status_cancelled)
    }
    val isCompletedWork = session.phase == SessionPhase.WORK && session.status == SessionStatus.COMPLETED
    val badgeBg = when {
        isCompletedWork -> colors.primary.copy(alpha = 0.12f)
        session.status == SessionStatus.CANCELLED -> colors.onSurfaceVariantSummary.copy(alpha = 0.12f)
        else -> colors.primary.copy(alpha = 0.08f)
    }
    val badgeFg = when {
        isCompletedWork -> colors.primary
        session.status == SessionStatus.CANCELLED -> colors.onSurfaceVariantSummary
        else -> colors.onSurfaceContainerVariant
    }

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 64.dp)
            .padding(start = 20.dp, end = 8.dp, top = 12.dp, bottom = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Text(
                    text = session.taskTitle ?: stringResource(R.string.timer_no_task),
                    style = MiuixTheme.textStyles.main,
                    color = colors.onSurfaceContainer,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f, fill = false),
                )
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(50))
                        .background(badgeBg)
                        .padding(horizontal = 8.dp, vertical = 2.dp),
                ) {
                    Text(
                        text = "$phaseLabel · $statusLabel",
                        style = MiuixTheme.textStyles.footnote2,
                        color = badgeFg,
                        maxLines = 1,
                    )
                }
            }
            Spacer(Modifier.height(4.dp))
            Text(
                text = "$timeRangeText · ${formatMinutesText(session.durationMinutes)}",
                style = MiuixTheme.textStyles.footnote1,
                color = colors.onSurfaceVariantSummary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }

        IconButton(
            onClick = onDelete,
            modifier = Modifier.size(48.dp),
        ) {
            Icon(
                imageVector = MiuixIcons.Delete,
                contentDescription = stringResource(R.string.session_history_delete_action),
                modifier = Modifier.size(18.dp),
                tint = colors.onSurfaceVariantActions,
            )
        }
    }
}

@Composable
private fun SessionDeleteDialog(
    session: SessionWithTask,
    onDismiss: () -> Unit,
    onConfirm: () -> Unit,
) {
    val willDecrementTask = SessionRepository.shouldDecrementTaskOnDelete(session)
    val summary = if (willDecrementTask) {
        stringResource(
            R.string.session_history_delete_summary_with_task,
            session.taskTitle ?: stringResource(R.string.timer_no_task),
        )
    } else {
        stringResource(R.string.session_history_delete_summary)
    }

    OverlayDialog(
        show = true,
        title = stringResource(R.string.session_history_delete_title),
        summary = summary,
        onDismissRequest = onDismiss,
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            TextButton(
                text = stringResource(R.string.action_cancel),
                onClick = onDismiss,
                modifier = Modifier.weight(1f),
            )
            Button(
                onClick = onConfirm,
                colors = ButtonDefaults.buttonColorsPrimary(),
                modifier = Modifier.weight(1f),
            ) {
                Text(
                    text = stringResource(R.string.action_delete),
                    style = MiuixTheme.textStyles.button,
                    color = MiuixTheme.colorScheme.onPrimary,
                )
            }
        }
    }
}

private val TIME_FORMATTER: DateTimeFormatter = DateTimeFormatter.ofPattern("HH:mm")

private fun formatTimeRange(startTime: Long, durationMinutes: Int, zone: ZoneId): String {
    val start = Instant.ofEpochMilli(startTime).atZone(zone)
    val end = Instant.ofEpochMilli(startTime + durationMinutes.coerceAtLeast(0) * 60_000L).atZone(zone)
    return "${TIME_FORMATTER.format(start)}–${TIME_FORMATTER.format(end)}"
}

private fun formatDayHeader(resources: Resources, date: LocalDate, today: LocalDate): String = when (date) {
    today -> resources.getString(R.string.stats_axis_today)
    today.minusDays(1) -> resources.getString(R.string.stats_axis_yesterday)
    else -> {
        val locale = resources.configuration.locales[0]
        DateTimeFormatter.ofLocalizedDate(FormatStyle.MEDIUM).withLocale(locale).format(date)
    }
}
