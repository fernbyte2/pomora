package io.github.fernbyte2.pomora.logger

import android.content.Context
import android.os.Build
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

object FileLogger {

    /** 最多保留最近 7 个按天命名的日志文件，避免长期使用无限堆积。 */
    internal const val MAX_LOG_FILES = 7

    /** 单日日志文件上限（2 MB），防止极端异常日志风暴写满存储。 */
    internal const val MAX_SINGLE_FILE_BYTES = 2 * 1024 * 1024L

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

    // 日志文件名与时间戳固定使用 ASCII / Locale.US，不受应用语言切换影响。
    private val fileDateFormat = SimpleDateFormat("yyyy-MM-dd", Locale.US)
    private val lineDateFormat = SimpleDateFormat("yyyy-MM-dd HH:mm:ss.SSS", Locale.US)

    /**
     * 仅保存应用上下文并把目录初始化与过期日志清理异步丢到 IO 线程，
     * 不在 `Application.onCreate` 主线程触发磁盘与 Binder 开销。
     */
    fun init(context: Context) {
        appContext = context.applicationContext
        scope.launch {
            ensureLogDir()?.let { pruneOldLogs(it) }
        }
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
            if (file.exists() && file.length() >= MAX_SINGLE_FILE_BYTES) return@launch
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
        return dir.listFiles { f -> f.isFile && f.extension == "log" }
            ?.sortedByDescending { it.name }
            ?: emptyList()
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

    /** 挂起直到所有日志文件删除完成，避免 UI 刷新与异步删盘产生竞态。 */
    suspend fun deleteAllAndWait() {
        if (appContext == null) return
        withContext(ioDispatcher) {
            ensureLogDir()?.listFiles()?.forEach { it.deleteRecursively() }
        }
    }

    /** 按文件名倒序仅保留最新 [maxFiles] 个 `.log` 文件，其余删除。 */
    internal fun pruneOldLogs(dir: File, maxFiles: Int = MAX_LOG_FILES): Int {
        val files = dir.listFiles { f -> f.isFile && f.extension == "log" }
            ?.sortedByDescending { it.name }
            ?: return 0
        if (files.size <= maxFiles) return 0
        var deleted = 0
        files.drop(maxFiles).forEach { old ->
            if (runCatching { old.delete() }.getOrDefault(false)) {
                deleted++
            }
        }
        return deleted
    }

    fun getDeviceInfo(): String = buildString {
        appendLine("Device: ${Build.MANUFACTURER} ${Build.MODEL}")
        appendLine("Android: ${Build.VERSION.RELEASE} (API ${Build.VERSION.SDK_INT})")
    }
}
