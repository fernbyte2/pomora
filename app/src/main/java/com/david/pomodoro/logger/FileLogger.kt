package com.david.pomodoro.logger

import android.content.Context
import android.os.Build
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

object FileLogger {

    /** 日志总开关：关闭后不再写文件（由「开发者选项 → 日志记录」控制）。 */
    @Volatile
    var enabled: Boolean = true

    private lateinit var logDir: File
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    private val fileDateFormat = SimpleDateFormat("yyyy-MM-dd", Locale.getDefault())
    private val lineDateFormat = SimpleDateFormat("yyyy-MM-dd HH:mm:ss.SSS", Locale.getDefault())

    fun init(context: Context) {
        logDir = File(context.getExternalFilesDir(null), "logs").apply { mkdirs() }
    }

    fun write(level: String, tag: String, msg: String, throwable: Throwable? = null) {
        if (!::logDir.isInitialized || !enabled) return
        val file = File(logDir, "${fileDateFormat.format(Date())}.log")
        val time = lineDateFormat.format(Date())
        val stack = throwable?.stackTraceToString()?.let { "\n$it" } ?: ""
        val line = "$time [$level] $tag: $msg$stack\n"
        scope.launch {
            runCatching {
                file.appendText(line, Charsets.UTF_8)
            }
        }
    }

    fun listLogFiles(): List<File> {
        if (!::logDir.isInitialized) return emptyList()
        return logDir.listFiles { f -> f.isFile && f.extension == "log" }?.sortedDescending() ?: emptyList()
    }

    fun readLog(file: File): String {
        return runCatching { file.readText(Charsets.UTF_8) }.getOrDefault("")
    }

    fun deleteAll() {
        if (!::logDir.isInitialized) return
        scope.launch {
            logDir.listFiles()?.forEach { it.deleteRecursively() }
        }
    }

    fun getDeviceInfo(): String = buildString {
        appendLine("Device: ${Build.MANUFACTURER} ${Build.MODEL}")
        appendLine("Android: ${Build.VERSION.RELEASE} (API ${Build.VERSION.SDK_INT})")
    }
}
