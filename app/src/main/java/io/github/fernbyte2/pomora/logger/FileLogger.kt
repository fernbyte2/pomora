package io.github.fernbyte2.pomora.logger

import android.content.Context
import android.os.Build
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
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

    @Volatile
    private var appContext: Context? = null

    @Volatile
    private var logDir: File? = null

    // 单线程串行 IO 调度器：既避免 SimpleDateFormat 并发竞争，也保证日志行写入顺序。
    @OptIn(ExperimentalCoroutinesApi::class)
    private val ioDispatcher = Dispatchers.IO.limitedParallelism(1)
    private val scope = CoroutineScope(SupervisorJob() + ioDispatcher)

    private val fileDateFormat = SimpleDateFormat("yyyy-MM-dd", Locale.getDefault())
    private val lineDateFormat = SimpleDateFormat("yyyy-MM-dd HH:mm:ss.SSS", Locale.getDefault())

    /**
     * 仅保存应用上下文并把目录初始化异步丢到 IO 线程，不在 `Application.onCreate` 主线程触发
     * `getExternalFilesDir` / `mkdirs` 的 Binder 与磁盘开销。
     */
    fun init(context: Context) {
        appContext = context.applicationContext
        scope.launch { ensureLogDir() }
    }

    private fun ensureLogDir(): File? {
        logDir?.let { return it }
        val ctx = appContext ?: return null
        val dir = runCatching {
            File(ctx.getExternalFilesDir(null), "logs").apply { mkdirs() }
        }.getOrNull()
        if (dir != null) {
            logDir = dir
        }
        return dir
    }

    fun write(level: String, tag: String, msg: String, throwable: Throwable? = null) {
        if (appContext == null || !enabled) return
        val timestamp = System.currentTimeMillis()
        scope.launch {
            val dir = ensureLogDir() ?: return@launch
            val date = Date(timestamp)
            val file = File(dir, "${fileDateFormat.format(date)}.log")
            val time = lineDateFormat.format(date)
            val stack = throwable?.stackTraceToString()?.let { "\n$it" } ?: ""
            val line = "$time [$level] $tag: $msg$stack\n"
            runCatching {
                file.appendText(line, Charsets.UTF_8)
            }
        }
    }

    fun listLogFiles(): List<File> {
        val dir = ensureLogDir() ?: return emptyList()
        return dir.listFiles { f -> f.isFile && f.extension == "log" }?.sortedDescending() ?: emptyList()
    }

    fun readLog(file: File): String {
        return runCatching { file.readText(Charsets.UTF_8) }.getOrDefault("")
    }

    fun deleteAll() {
        if (appContext == null) return
        scope.launch {
            ensureLogDir()?.listFiles()?.forEach { it.deleteRecursively() }
        }
    }

    fun getDeviceInfo(): String = buildString {
        appendLine("Device: ${Build.MANUFACTURER} ${Build.MODEL}")
        appendLine("Android: ${Build.VERSION.RELEASE} (API ${Build.VERSION.SDK_INT})")
    }
}
