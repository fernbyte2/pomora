package io.github.fernbyte2.pomora.logger

import android.content.Context
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** 日志级别。 */
enum class LogLevel(val label: String) {
    ALL("全部"),
    DEBUG("DEBUG"),
    INFO("INFO"),
    WARN("WARN"),
    ERROR("ERROR")
}

/** 一条解析后的日志。 */
data class LogEntry(
    val timestamp: String,
    val level: String,
    val tag: String,
    val message: String,
    val raw: String
)

/**
 * 日志读取/过滤/导出：从 FileLogger 写出的日志文件里解析出 [LogEntry] 列表。
 */
object LogViewer {

    private val lineRegex = Regex("""^(\d{4}-\d{2}-\d{2} \d{2}:\d{2}:\d{2}\.\d{3}) \[(\w+)] ([^:]+): (.*)$""")

    /** 读取所有日志文件（倒序，新文件在前），合并成日志行。应在后台 IO 线程调用。 */
    fun readAll(level: LogLevel, query: String): List<LogEntry> {
        val files = FileLogger.listLogFiles()
        val entries = mutableListOf<LogEntry>()
        for (file in files) {
            entries += parseFile(file)
        }
        // 倒序：最新在前
        return entries
            .asReversed()
            .filter { matchesLevel(it, level) }
            .filter { matchesQuery(it, query) }
    }

    fun clearAll() = FileLogger.deleteAll()

    suspend fun clearAllAndWait() = FileLogger.deleteAllAndWait()

    fun exportAll(): String {
        val files = FileLogger.listLogFiles()
        return buildString {
            appendLine(FileLogger.getDeviceInfo())
            appendLine()
            for (file in files) {
                appendLine("===== ${file.name} =====")
                append(FileLogger.readLog(file))
                appendLine()
            }
        }
    }

    /**
     * 将全部日志写入 `cacheDir/shared_logs/` 下的临时 `.txt` 文件供 `FileProvider` 分享，
     * 避免通过 `Intent.EXTRA_TEXT` 传递大段文本触发 `TransactionTooLargeException`。
     */
    fun exportToFile(context: Context): File {
        val dir = File(context.cacheDir, SHARED_LOGS_DIR).apply { mkdirs() }
        // 清理历史临时导出文件，只留本次这份。
        dir.listFiles()?.forEach { runCatching { it.delete() } }
        val stamp = SimpleDateFormat("yyyyMMdd-HHmm", Locale.US).format(Date())
        val outFile = File(dir, "pomora-logs-$stamp.txt")
        outFile.writeText(exportAll(), Charsets.UTF_8)
        return outFile
    }

    private fun parseFile(file: File): List<LogEntry> {
        val text = FileLogger.readLog(file)
        val entries = mutableListOf<LogEntry>()
        for (line in text.lineSequence()) {
            if (line.isBlank()) continue
            val match = lineRegex.find(line)
            if (match != null) {
                entries += LogEntry(
                    timestamp = match.groupValues[1],
                    level = match.groupValues[2],
                    tag = match.groupValues[3],
                    message = match.groupValues[4],
                    raw = line
                )
            } else if (entries.isNotEmpty()) {
                // 非标准行（异常堆栈等）作为上一行的续行，避免被拆成独立条目导致变形。
                val prev = entries.last()
                entries[entries.lastIndex] = prev.copy(
                    message = prev.message + "\n" + line,
                    raw = prev.raw + "\n" + line
                )
            } else {
                // 文件开头的孤立非标准行：仍作为 raw 展示。
                entries += LogEntry(
                    timestamp = "",
                    level = "",
                    tag = "",
                    message = line,
                    raw = line
                )
            }
        }
        return entries
    }

    private fun matchesLevel(entry: LogEntry, level: LogLevel): Boolean {
        if (level == LogLevel.ALL) return true
        return entry.level == level.label
    }

    private fun matchesQuery(entry: LogEntry, query: String): Boolean {
        if (query.isBlank()) return true
        return entry.raw.contains(query, ignoreCase = true)
    }

    private const val SHARED_LOGS_DIR = "shared_logs"
}
