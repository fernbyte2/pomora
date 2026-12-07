package io.github.fernbyte2.pomora.ui.settings

import android.net.Uri
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import io.github.fernbyte2.pomora.R
import io.github.fernbyte2.pomora.data.backup.BackupManager
import io.github.fernbyte2.pomora.ui.util.PageScaffold
import io.github.fernbyte2.pomora.ui.util.nextCard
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
 * 页面只负责「选文件 + 显示进度 + 报告结果」，真正的读写与事务在
 * [BackupManager] 里，UI 层拿到的永远是一个 Result，不会抛出异常。
 *
 * 进度用一个 [busy] 布尔量而不是页面级遮罩：导出/恢复通常一两秒就完成，
 * 期间把两行入口置灰并显示转圈，用户仍能返回上一页，比锁住整页更轻。
 */
@Composable
fun BackupScreen(onBack: () -> Unit) {
    val context = LocalContext.current
    val resources = LocalResources.current
    val scope = rememberCoroutineScope()

    // 正在导出 / 恢复。置灰入口 + 行尾转圈，避免重复点击同一个动作。
    var busy by remember { mutableStateOf(false) }

    // 用户选好文件后先存下来，等二次确认点「继续」才真正执行。
    var pendingImportUri by remember { mutableStateOf<Uri?>(null) }

    fun toast(message: String) {
        Toast.makeText(context, message, Toast.LENGTH_LONG).show()
    }

    fun runExport(uri: Uri) {
        if (busy) return
        busy = true
        scope.launch {
            try {
                BackupManager.export(context, uri).fold(
                    onSuccess = {
                        val tasksText = resources.getQuantityString(
                            R.plurals.backup_task_count,
                            it.taskCount,
                            it.taskCount,
                        )
                        val sessionsText = resources.getQuantityString(
                            R.plurals.backup_session_count,
                            it.sessionCount,
                            it.sessionCount,
                        )
                        toast(
                            resources.getString(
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
                busy = false
            }
        }
    }

    fun runImport(uri: Uri) {
        if (busy) return
        busy = true
        scope.launch {
            try {
                BackupManager.import(context, uri).fold(
                    onSuccess = {
                        val tasksText = resources.getQuantityString(
                            R.plurals.backup_task_count,
                            it.taskCount,
                            it.taskCount,
                        )
                        val sessionsText = resources.getQuantityString(
                            R.plurals.backup_session_count,
                            it.sessionCount,
                            it.sessionCount,
                        )
                        toast(
                            resources.getString(
                                R.string.backup_restore_success,
                                tasksText,
                                sessionsText,
                            )
                        )
                    },
                    onFailure = {
                        toast(it.message ?: resources.getString(R.string.backup_restore_failed))
                    },
                )
            } finally {
                busy = false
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
        if (uri != null) pendingImportUri = uri
    }

    PageScaffold(title = stringResource(R.string.backup_title), onBack = onBack) {
        item(key = "backup") {
            SmallTitle(stringResource(R.string.backup_section_backup))
            Card(modifier = Modifier.nextCard().fillMaxWidth()) {
                ArrowPreference(
                    title = stringResource(R.string.backup_export_title),
                    summary = if (busy) {
                        stringResource(R.string.backup_export_busy)
                    } else {
                        stringResource(R.string.backup_export_summary)
                    },
                    enabled = !busy,
                    endActions = if (busy) {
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
                ArrowPreference(
                    title = stringResource(R.string.backup_restore_title),
                    summary = if (busy) {
                        stringResource(R.string.backup_restore_busy)
                    } else {
                        stringResource(R.string.backup_restore_summary)
                    },
                    enabled = !busy,
                    endActions = if (busy) {
                        { BusyIndicator() }
                    } else {
                        {}
                    },
                    onClick = {
                        if (!busy) importLauncher.launch(IMPORT_MIME_TYPES)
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
                }
            }
        }
    }

    val importUri = pendingImportUri
    if (importUri != null) {
        ImportConfirmDialog(
            onDismiss = { pendingImportUri = null },
            onConfirm = {
                pendingImportUri = null
                runImport(importUri)
            },
        )
    }
}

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
 * 恢复前的二次确认。
 *
 * 复用任务页里 `TaskDeleteDialog` 的写法：`OverlayDialog` 由根 Scaffold 托管
 * （`PageScaffold` 的 `popupHost = {}`），所以这一页不需要自己挂弹窗宿主。
 */
@Composable
private fun ImportConfirmDialog(
    onDismiss: () -> Unit,
    onConfirm: () -> Unit,
) {
    OverlayDialog(
        show = true,
        title = stringResource(R.string.backup_confirm_title),
        summary = stringResource(R.string.backup_confirm_summary),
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
                    text = stringResource(R.string.action_continue),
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
