package io.github.fernbyte2.pomora.ui.settings

import android.net.Uri
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLocale
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import io.github.fernbyte2.pomora.PomoraApplication
import io.github.fernbyte2.pomora.R
import io.github.fernbyte2.pomora.data.backup.BackupManager
import io.github.fernbyte2.pomora.data.backup.BackupPreview
import io.github.fernbyte2.pomora.data.backup.RestoreSummary
import io.github.fernbyte2.pomora.ui.util.PageScaffold
import io.github.fernbyte2.pomora.ui.util.nextCard
import io.github.fernbyte2.pomora.util.appLocalizedContext
import kotlinx.coroutines.launch
import top.yukonga.miuix.kmp.basic.Button
import top.yukonga.miuix.kmp.basic.ButtonDefaults
import top.yukonga.miuix.kmp.basic.Card
import top.yukonga.miuix.kmp.basic.CircularProgressIndicator
import top.yukonga.miuix.kmp.basic.SmallTitle
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.basic.TextButton
import top.yukonga.miuix.kmp.overlay.OverlayDialog
import top.yukonga.miuix.kmp.preference.ArrowPreference
import top.yukonga.miuix.kmp.theme.MiuixTheme
import java.text.DateFormat
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * 备份与恢复页（二级）：设置 → 备份与恢复。
 *
 * 两个动作都走 SAF（系统文件选择器），应用自己不需要任何存储权限，
 * 也不需要处理「Android 10 之后分区存储怎么拿到外部目录」这类问题 ——
 * 用户在哪个位置授权，就只对哪一个 Uri 有一份临时读/写权限。
 *
 * 恢复采用两阶段流程：
 * 1. 先检查计时是否空闲，再调用 [BackupManager.inspect] 解析并校验文件，
 *    损坏、超大或版本过高的文件在确认弹窗前即刻拦截；
 * 2. 通过预检后弹出 [ImportPreviewDialog] 展示备份时间、版本、任务数、记录数与是否含设置，
 *    用户点「继续」后才调用 [BackupManager.import] 执行落盘。
 */
@Composable
fun BackupScreen(onBack: () -> Unit) {
    val context = LocalContext.current
    val app = context.applicationContext as? PomoraApplication
    val resources = LocalResources.current
    val scope = rememberCoroutineScope()

    // 正在导出 / 预检 / 恢复。置灰入口 + 行尾转圈，避免重复点击同一个动作。
    var busyAction by remember { mutableStateOf<BackupBusyAction?>(null) }
    val busy = busyAction != null

    // 预检通过后暂存，等用户在预览弹窗点击「继续」才真正执行落盘。
    var pendingImport by remember { mutableStateOf<PendingImport?>(null) }

    // 恢复成功但携带降级/部分失败提醒时弹窗展示，确保用户不会错过可操作提示。
    var restoreNotice by remember { mutableStateOf<RestoreSummary?>(null) }

    fun toast(message: String) {
        Toast.makeText(context, message, Toast.LENGTH_LONG).show()
    }

    fun isTimerBusy(): Boolean = app?.isTimerBusyForRestore() == true

    fun runExport(uri: Uri) {
        if (busy) return
        busyAction = BackupBusyAction.EXPORTING
        scope.launch {
            try {
                BackupManager.export(context, uri).fold(
                    onSuccess = {
                        val currentRes = context.appLocalizedContext().resources
                        val tasksText = currentRes.getQuantityString(
                            R.plurals.backup_task_count,
                            it.taskCount,
                            it.taskCount,
                        )
                        val sessionsText = currentRes.getQuantityString(
                            R.plurals.backup_session_count,
                            it.sessionCount,
                            it.sessionCount,
                        )
                        toast(
                            currentRes.getString(
                                R.string.backup_export_success,
                                tasksText,
                                sessionsText,
                            )
                        )
                    },
                    onFailure = {
                        toast(it.message ?: resources.getString(R.string.backup_export_failed))
                    },
                )
            } finally {
                // 失败也要复位，否则入口会一直灰着。
                busyAction = null
            }
        }
    }

    fun runInspect(uri: Uri) {
        if (busy) return
        if (isTimerBusy()) {
            toast(resources.getString(R.string.backup_error_timer_active))
            return
        }
        busyAction = BackupBusyAction.INSPECTING
        scope.launch {
            try {
                BackupManager.inspect(context, uri).fold(
                    onSuccess = { preview ->
                        if (isTimerBusy()) {
                            toast(resources.getString(R.string.backup_error_timer_active))
                        } else {
                            pendingImport = PendingImport(uri = uri, preview = preview)
                        }
                    },
                    onFailure = {
                        toast(it.message ?: resources.getString(R.string.backup_restore_failed))
                    },
                )
            } finally {
                busyAction = null
            }
        }
    }

    fun runImport(uri: Uri) {
        if (busy) return
        if (isTimerBusy()) {
            toast(resources.getString(R.string.backup_error_timer_active))
            return
        }
        busyAction = BackupBusyAction.RESTORING
        scope.launch {
            try {
                BackupManager.import(context, uri).fold(
                    onSuccess = { summary ->
                        if (summary.hasNotices) {
                            restoreNotice = summary
                        } else {
                            val currentRes = context.appLocalizedContext().resources
                            val tasksText = currentRes.getQuantityString(
                                R.plurals.backup_task_count,
                                summary.taskCount,
                                summary.taskCount,
                            )
                            val sessionsText = currentRes.getQuantityString(
                                R.plurals.backup_session_count,
                                summary.sessionCount,
                                summary.sessionCount,
                            )
                            val msgRes = if (summary.settingsRestored) {
                                R.string.backup_restore_success_with_settings
                            } else {
                                R.string.backup_restore_success
                            }
                            toast(currentRes.getString(msgRes, tasksText, sessionsText))
                        }
                    },
                    onFailure = {
                        toast(it.message ?: resources.getString(R.string.backup_restore_failed))
                    },
                )
            } finally {
                busyAction = null
            }
        }
    }

    // 建文档：交给系统决定存到下载目录还是网盘，我们只提供建议文件名。
    val exportLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument(BackupManager.MIME_TYPE),
    ) { uri ->
        // 用户取消（uri 为 null）时什么都不做，不要弹「导出失败」。
        if (uri != null) runExport(uri)
    }

    // 打开文档：除了 application/json，再放行 application/octet-stream ——
    // 部分文件管理器 / 第三方网盘会把 .json 报成二进制流，只按 json 过滤会让文件灰掉选不中。
    val importLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument(),
    ) { uri ->
        if (uri != null) runInspect(uri)
    }

    PageScaffold(title = stringResource(R.string.backup_title), onBack = onBack) {
        item(key = "backup") {
            SmallTitle(stringResource(R.string.backup_section_backup))
            Card(modifier = Modifier.nextCard().fillMaxWidth()) {
                ArrowPreference(
                    title = stringResource(R.string.backup_export_title),
                    summary = if (busyAction == BackupBusyAction.EXPORTING) {
                        stringResource(R.string.backup_export_busy)
                    } else {
                        stringResource(R.string.backup_export_summary)
                    },
                    enabled = !busy,
                    endActions = if (busyAction == BackupBusyAction.EXPORTING) {
                        { BusyIndicator() }
                    } else {
                        {}
                    },
                    onClick = {
                        if (!busy) exportLauncher.launch(defaultBackupFileName())
                    },
                )
            }
        }

        item(key = "restore") {
            SmallTitle(stringResource(R.string.backup_section_restore))
            Card(modifier = Modifier.nextCard().fillMaxWidth()) {
                val restoreBusy = busyAction == BackupBusyAction.INSPECTING ||
                    busyAction == BackupBusyAction.RESTORING
                ArrowPreference(
                    title = stringResource(R.string.backup_restore_title),
                    summary = when (busyAction) {
                        BackupBusyAction.INSPECTING -> stringResource(R.string.backup_inspect_busy)
                        BackupBusyAction.RESTORING -> stringResource(R.string.backup_restore_busy)
                        else -> stringResource(R.string.backup_restore_summary)
                    },
                    enabled = !busy,
                    endActions = if (restoreBusy) {
                        { BusyIndicator() }
                    } else {
                        {}
                    },
                    onClick = {
                        if (busy) return@ArrowPreference
                        if (isTimerBusy()) {
                            toast(resources.getString(R.string.backup_error_timer_active))
                        } else {
                            importLauncher.launch(IMPORT_MIME_TYPES)
                        }
                    },
                )
            }
        }

        item(key = "hint") {
            Card(
                // 必须显式 fillMaxWidth：这张卡内部没有自带 fillMaxWidth 的子元素，
                // miuix 的 Card 会收缩到内容宽度 —— 实测右边比上面两张卡窄 118px，
                // 看起来像「少了一截」。同 StatsScreen 的 LifetimeCard。
                modifier = Modifier.nextCard().fillMaxWidth(),
                insideMargin = PaddingValues(horizontal = 20.dp, vertical = 16.dp),
            ) {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    BackupHint(stringResource(R.string.backup_hint_1))
                    BackupHint(stringResource(R.string.backup_hint_2))
                    BackupHint(stringResource(R.string.backup_hint_3))
                    BackupHint(stringResource(R.string.backup_hint_4))
                }
            }
        }
    }

    val pending = pendingImport
    if (pending != null) {
        ImportPreviewDialog(
            preview = pending.preview,
            onDismiss = { pendingImport = null },
            onConfirm = {
                pendingImport = null
                runImport(pending.uri)
            },
        )
    }

    val notice = restoreNotice
    if (notice != null) {
        RestoreResultDialog(
            summary = notice,
            onDismiss = { restoreNotice = null },
        )
    }
}

private enum class BackupBusyAction {
    EXPORTING,
    INSPECTING,
    RESTORING,
}

private data class PendingImport(
    val uri: Uri,
    val preview: BackupPreview,
)

/** 行尾的小转圈，放在 [ArrowPreference] 的 endActions 里。 */
@Composable
private fun BusyIndicator() {
    CircularProgressIndicator(
        size = 18.dp,
        strokeWidth = 2.dp,
    )
}

/** 说明区的一行小字：比正文小一档、用次要色，避免和上面的可点击行抢注意力。 */
@Composable
private fun BackupHint(text: String) {
    Text(
        text = text,
        style = MiuixTheme.textStyles.body2,
        color = MiuixTheme.colorScheme.onBackgroundVariant,
    )
}

/**
 * 恢复前的备份预览与二次确认弹窗。
 *
 * 复用任务页里 `TaskDeleteDialog` 的写法：`OverlayDialog` 由根 Scaffold 托管
 * （`PageScaffold` 的 `popupHost = {}`），所以这一页不需要自己挂弹窗宿主。
 */
@Composable
private fun ImportPreviewDialog(
    preview: BackupPreview,
    onDismiss: () -> Unit,
    onConfirm: () -> Unit,
) {
    val resources = LocalResources.current
    val configuration = LocalConfiguration.current
    val fallbackLocale = LocalLocale.current.platformLocale
    val locale = configuration.locales.get(0) ?: fallbackLocale
    val createdAtText = if (preview.createdAt > 0L) {
        DateFormat.getDateTimeInstance(DateFormat.MEDIUM, DateFormat.SHORT, locale)
            .format(Date(preview.createdAt))
    } else {
        stringResource(R.string.backup_preview_created_at_unknown)
    }
    val versionText = if (preview.appVersion != null) {
        stringResource(
            R.string.backup_preview_version_with_app,
            preview.schemaVersion,
            preview.appVersion,
        )
    } else {
        stringResource(R.string.backup_preview_version_value, preview.schemaVersion)
    }
    val tasksText = resources.getQuantityString(
        R.plurals.backup_task_count,
        preview.taskCount,
        preview.taskCount,
    )
    val sessionsText = resources.getQuantityString(
        R.plurals.backup_session_count,
        preview.sessionCount,
        preview.sessionCount,
    )
    val settingsText = if (preview.includesSettings) {
        stringResource(R.string.backup_preview_settings_included)
    } else {
        stringResource(R.string.backup_preview_settings_excluded)
    }

    OverlayDialog(
        show = true,
        title = stringResource(R.string.backup_confirm_title),
        onDismissRequest = onDismiss,
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                PreviewRow(
                    label = stringResource(R.string.backup_preview_created_at),
                    value = createdAtText,
                )
                PreviewRow(
                    label = stringResource(R.string.backup_preview_version),
                    value = versionText,
                )
                PreviewRow(
                    label = stringResource(R.string.backup_preview_tasks),
                    value = tasksText,
                )
                PreviewRow(
                    label = stringResource(R.string.backup_preview_sessions),
                    value = sessionsText,
                )
                if (preview.timerPlanCount > 0) {
                    PreviewRow(
                        label = stringResource(R.string.backup_preview_timer_plans),
                        value = resources.getQuantityString(
                            R.plurals.backup_plan_count,
                            preview.timerPlanCount,
                            preview.timerPlanCount,
                        ),
                    )
                }
                PreviewRow(
                    label = stringResource(R.string.backup_preview_settings),
                    value = settingsText,
                )
            }

            Spacer(modifier = Modifier.height(14.dp))

            Text(
                text = stringResource(R.string.backup_confirm_summary),
                style = MiuixTheme.textStyles.body2,
                color = MiuixTheme.colorScheme.primary,
                fontWeight = FontWeight.Medium,
            )

            Spacer(modifier = Modifier.height(16.dp))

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
                        text = stringResource(R.string.action_continue),
                        style = MiuixTheme.textStyles.button,
                        color = MiuixTheme.colorScheme.onPrimary,
                    )
                }
            }
        }
    }
}

@Composable
private fun PreviewRow(
    label: String,
    value: String,
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        Text(
            text = label,
            style = MiuixTheme.textStyles.body2,
            color = MiuixTheme.colorScheme.onBackgroundVariant,
        )
        Text(
            text = value,
            style = MiuixTheme.textStyles.body2,
            color = MiuixTheme.colorScheme.onBackground,
            fontWeight = FontWeight.Medium,
        )
    }
}

/**
 * 恢复完成但包含降级或部分失败说明时的结果弹窗。
 */
@Composable
private fun RestoreResultDialog(
    summary: RestoreSummary,
    onDismiss: () -> Unit,
) {
    val resources = LocalResources.current
    val tasksText = resources.getQuantityString(
        R.plurals.backup_task_count,
        summary.taskCount,
        summary.taskCount,
    )
    val sessionsText = resources.getQuantityString(
        R.plurals.backup_session_count,
        summary.sessionCount,
        summary.sessionCount,
    )
    val headline = if (summary.settingsFailed) {
        stringResource(R.string.backup_restore_partial_settings_failed)
    } else if (summary.settingsRestored) {
        stringResource(R.string.backup_restore_success_with_settings, tasksText, sessionsText)
    } else {
        stringResource(R.string.backup_restore_success, tasksText, sessionsText)
    }

    OverlayDialog(
        show = true,
        title = stringResource(R.string.backup_restore_notice_title),
        onDismissRequest = onDismiss,
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            Text(
                text = headline,
                style = MiuixTheme.textStyles.body2,
                color = MiuixTheme.colorScheme.onBackground,
            )
            if (summary.ringtoneFallbackUsed) {
                Spacer(modifier = Modifier.height(8.dp))
                Text(
                    text = stringResource(R.string.backup_restore_notice_ringtone_fallback),
                    style = MiuixTheme.textStyles.body2,
                    color = MiuixTheme.colorScheme.onBackgroundVariant,
                )
            }
            if (summary.dndPermissionNeeded) {
                Spacer(modifier = Modifier.height(8.dp))
                Text(
                    text = stringResource(R.string.backup_restore_notice_dnd_permission),
                    style = MiuixTheme.textStyles.body2,
                    color = MiuixTheme.colorScheme.onBackgroundVariant,
                )
            }
            Spacer(modifier = Modifier.height(16.dp))
            Button(
                onClick = onDismiss,
                colors = ButtonDefaults.buttonColorsPrimary(),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Text(
                    text = stringResource(R.string.action_ok),
                    style = MiuixTheme.textStyles.button,
                    color = MiuixTheme.colorScheme.onPrimary,
                )
            }
        }
    }
}

/**
 * 建议文件名：`pomora-backup-20261030-1335.json`。
 *
 * 时间戳交给 [SimpleDateFormat] 而不是手拼 `Calendar` 字段，省掉补零的样板；
 * 固定 [Locale.US] 是因为文件名要跨设备、跨网盘传，别让某些区域设置
 * 把数字换成非 ASCII 形式（那样文件名在某些系统上会变成乱码）。
 */
private fun defaultBackupFileName(): String {
    val stamp = SimpleDateFormat("yyyyMMdd-HHmm", Locale.US).format(Date())
    // 从默认文件名派生，改 BackupManager.DEFAULT_FILE_NAME 时这里自动跟着变。
    val base = BackupManager.DEFAULT_FILE_NAME.removeSuffix(".json")
    return "$base-$stamp.json"
}

/** 打开备份文件时放行的 MIME 类型，见上方 importLauncher 的注释。 */
private val IMPORT_MIME_TYPES = arrayOf(
    BackupManager.MIME_TYPE,
    "application/octet-stream",
)
