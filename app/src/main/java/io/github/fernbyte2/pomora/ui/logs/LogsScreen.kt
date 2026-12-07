package io.github.fernbyte2.pomora.ui.logs

import android.content.Intent
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.FileProvider
import io.github.fernbyte2.pomora.R
import io.github.fernbyte2.pomora.logger.LogEntry
import io.github.fernbyte2.pomora.logger.LogLevel
import io.github.fernbyte2.pomora.logger.LogViewer
import io.github.fernbyte2.pomora.logger.Logger
import io.github.fernbyte2.pomora.ui.util.PageScaffold
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import top.yukonga.miuix.kmp.basic.ButtonDefaults
import top.yukonga.miuix.kmp.basic.HorizontalDivider
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.basic.TextButton
import top.yukonga.miuix.kmp.basic.TextField
import top.yukonga.miuix.kmp.theme.MiuixTheme

/** 日志查看页（设置 → 日志）。级别过滤 + 搜索 + 清空 + 文件导出，全链路后台 IO。 */
@Composable
fun LogsScreen(onBack: () -> Unit) {
    val context = LocalContext.current
    val resources = LocalResources.current
    val colors = MiuixTheme.colorScheme
    val scope = rememberCoroutineScope()

    var level by remember { mutableStateOf(LogLevel.ALL) }
    var query by remember { mutableStateOf("") }
    var reloadTrigger by remember { mutableIntStateOf(0) }
    var entries by remember { mutableStateOf<List<LogEntry>>(emptyList()) }
    var exporting by remember { mutableStateOf(false) }

    LaunchedEffect(level, query, reloadTrigger) {
        if (query.isNotEmpty()) {
            delay(150L)
        }
        entries = withContext(Dispatchers.IO) {
            LogViewer.readAll(level, query)
        }
    }

    PageScaffold(
        title = stringResource(R.string.logs_title),
        onBack = onBack,
        actions = {
            TextButton(
                text = stringResource(R.string.logs_action_clear),
                onClick = {
                    scope.launch {
                        LogViewer.clearAllAndWait()
                        entries = emptyList()
                        reloadTrigger++
                    }
                },
            )
            TextButton(
                text = stringResource(R.string.logs_action_export),
                enabled = !exporting,
                onClick = {
                    if (exporting) return@TextButton
                    exporting = true
                    scope.launch {
                        try {
                            val file = withContext(Dispatchers.IO) {
                                LogViewer.exportToFile(context)
                            }
                            val uri = FileProvider.getUriForFile(
                                context,
                                "${context.packageName}.fileprovider",
                                file,
                            )
                            val intent = Intent(Intent.ACTION_SEND).apply {
                                type = "text/plain"
                                putExtra(Intent.EXTRA_STREAM, uri)
                                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                            }
                            runCatching {
                                context.startActivity(
                                    Intent.createChooser(
                                        intent,
                                        resources.getString(R.string.logs_export_chooser),
                                    )
                                )
                            }.onFailure {
                                Logger.w("Logs", "打不开日志分享面板：${it.message}")
                            }
                        } catch (e: Exception) {
                            Logger.e("Logs", "导出日志失败", e)
                        } finally {
                            exporting = false
                        }
                    }
                },
            )
        }
    ) {
        item(key = "search") {
            TextField(
                value = query,
                onValueChange = { query = it },
                label = stringResource(R.string.logs_search_placeholder),
                useLabelAsPlaceholder = true,
                singleLine = true,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = 12.dp, end = 12.dp, top = 12.dp, bottom = 8.dp)
            )
        }

        item(key = "levels") {
            // 5 个级别等分整行宽度。
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = 12.dp, end = 12.dp, bottom = 8.dp),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                LogLevel.entries.forEach { lvl ->
                    val selected = level == lvl
                    val levelText = if (lvl == LogLevel.ALL) {
                        stringResource(R.string.logs_level_all)
                    } else {
                        lvl.label
                    }
                    TextButton(
                        text = levelText,
                        onClick = { level = lvl },
                        modifier = Modifier.weight(1f),
                        colors = if (selected) {
                            ButtonDefaults.textButtonColorsPrimary()
                        } else {
                            ButtonDefaults.textButtonColors()
                        },
                        minWidth = 0.dp,
                        minHeight = 40.dp,
                        cornerRadius = 12.dp,
                        insideMargin = PaddingValues(horizontal = 2.dp, vertical = 8.dp),
                        textStyle = MiuixTheme.textStyles.footnote1
                    )
                }
            }
        }

        if (entries.isEmpty()) {
            item(key = "empty") {
                Box(modifier = Modifier.fillParentMaxSize(), contentAlignment = Alignment.Center) {
                    Text(
                        text = stringResource(R.string.logs_empty),
                        style = MiuixTheme.textStyles.body2,
                        color = colors.onBackgroundVariant
                    )
                }
            }
        } else {
            itemsIndexed(entries) { index, entry ->
                SelectionContainer {
                    LogRow(entry, showDivider = index > 0)
                }
            }
        }
    }
}

@Composable
private fun LogRow(entry: LogEntry, showDivider: Boolean) {
    val colors = MiuixTheme.colorScheme
    val levelColor = when (entry.level) {
        "DEBUG" -> colors.onBackgroundVariant
        "INFO" -> Color(0xFF2F9E44)
        "WARN" -> Color(0xFFF08C00)
        "ERROR" -> Color(0xFFE03131)
        else -> colors.onBackgroundVariant
    }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 12.dp, vertical = 6.dp)
    ) {
        if (showDivider) {
            HorizontalDivider(
                modifier = Modifier.padding(bottom = 6.dp)
            )
        }
        Row(verticalAlignment = Alignment.CenterVertically) {
            if (entry.timestamp.isNotEmpty()) {
                Text(
                    text = entry.timestamp,
                    fontSize = 10.sp,
                    color = colors.onBackgroundVariant
                )
                Spacer(Modifier.padding(start = 8.dp))
            }
            if (entry.level.isNotEmpty()) {
                Text(
                    text = entry.level,
                    fontSize = 11.sp,
                    color = levelColor
                )
                Spacer(Modifier.padding(start = 8.dp))
            }
            if (entry.tag.isNotEmpty()) {
                Text(
                    text = entry.tag,
                    fontSize = 11.sp,
                    color = colors.primary
                )
            }
        }
        Text(
            text = entry.message,
            fontSize = 12.sp,
            fontFamily = FontFamily.Monospace,
            color = if (entry.level == "ERROR") levelColor else colors.onBackground,
            lineHeight = 16.sp
        )
    }
}
