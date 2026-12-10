package io.github.fernbyte2.pomora.data.backup

import io.github.fernbyte2.pomora.settings.AppSettings
import kotlinx.serialization.json.Json
import java.io.ByteArrayOutputStream
import java.io.InputStream

/**
 * 纯 Kotlin 备份编解码与结构校验层，无任何 Android 运行时依赖，供 JVM 单测直接覆盖。
 */
internal object BackupCodec {

    /** 当前导出格式版本；支持读取 [MIN_SUPPORTED_SCHEMA_VERSION]..[SCHEMA_VERSION]。 */
    const val SCHEMA_VERSION = 2

    const val MIN_SUPPORTED_SCHEMA_VERSION = 1

    /** 单个备份文件最大体积上限（20 MB），防止误选超大文件导致 OOM。 */
    const val MAX_BACKUP_BYTES = 20 * 1024 * 1024

    /** 统一序列化配置。 */
    private val json = Json {
        prettyPrint = true
        ignoreUnknownKeys = true
        encodeDefaults = true
    }

    fun encodePayload(payload: BackupPayload): String =
        json.encodeToString(BackupPayload.serializer(), payload)

    /**
     * 反序列化、结构校验并对 v2 设置字段做合法区间钳位。
     *
     * - `schemaVersion == 1`：无视/剥离 `settings`，保持「旧版不含设置」语义；
     * - `schemaVersion == 2`：若存在 `settings`，逐项走 [AppSettings.sanitizeBackupSnapshot] 兜底，
     *   防止手改 JSON 写入越界数值或未知枚举值。
     */
    fun decodeAndValidate(text: String): Result<BackupPayload> {
        val raw = try {
            json.decodeFromString(BackupPayload.serializer(), text)
        } catch (e: IllegalArgumentException) {
            return Result.failure(BackupValidationException(BackupValidationError.INVALID_FORMAT, e))
        }

        val error = validatePayload(raw)
        if (error != null) {
            return Result.failure(BackupValidationException(error))
        }

        val normalized = raw.copy(
            appVersion = raw.appVersion?.trim()?.takeIf(String::isNotEmpty),
            settings = if (raw.schemaVersion >= 2) {
                raw.settings?.let(AppSettings::sanitizeBackupSnapshot)
            } else {
                null
            },
        )
        return Result.success(normalized)
    }

    fun validatePayload(payload: BackupPayload): BackupValidationError? {
        if (payload.schemaVersion > SCHEMA_VERSION) return BackupValidationError.NEWER_VERSION
        if (payload.schemaVersion < MIN_SUPPORTED_SCHEMA_VERSION) {
            return BackupValidationError.INVALID_FORMAT
        }

        val taskIds = payload.tasks.map { it.id }
        if (taskIds.any { it <= 0 }) return BackupValidationError.INVALID_TASK_ID
        val taskIdSet = taskIds.toSet()
        if (taskIdSet.size != taskIds.size) return BackupValidationError.DUPLICATE_TASK_ID

        val sessionIds = payload.sessions.map { it.id }
        if (sessionIds.any { it <= 0 }) return BackupValidationError.INVALID_SESSION_ID
        if (sessionIds.toSet().size != sessionIds.size) return BackupValidationError.DUPLICATE_SESSION_ID

        if (payload.sessions.any { session -> session.taskId?.let { it !in taskIdSet } == true }) {
            return BackupValidationError.MISSING_TASK_REF
        }

        // 空 completionKey 是合法的（v1.0.x 的旧记录全是 null），只拦重复的非空值。
        val completionKeys = payload.sessions.mapNotNull { it.completionKey?.takeIf(String::isNotBlank) }
        if (completionKeys.toSet().size != completionKeys.size) {
            return BackupValidationError.DUPLICATE_COMPLETION_KEY
        }
        return null
    }

    fun toPreview(payload: BackupPayload): BackupPreview = BackupPreview(
        schemaVersion = payload.schemaVersion,
        appVersion = payload.appVersion?.trim()?.takeIf(String::isNotEmpty),
        createdAt = payload.createdAt,
        taskCount = payload.tasks.size,
        sessionCount = payload.sessions.size,
        includesSettings = payload.schemaVersion >= 2 && payload.settings != null,
    )

    /** 限制单文件体积的流式读取；超出 [maxBytes] 时中止并抛 [BackupValidationException]。 */
    fun readBoundedText(input: InputStream, maxBytes: Int = MAX_BACKUP_BYTES): String {
        val out = ByteArrayOutputStream()
        val buffer = ByteArray(8192)
        var total = 0
        while (true) {
            val count = input.read(buffer)
            if (count <= 0) break
            total += count
            if (total > maxBytes) {
                throw BackupValidationException(BackupValidationError.FILE_TOO_LARGE)
            }
            out.write(buffer, 0, count)
        }
        return out.toString(Charsets.UTF_8.name())
    }
}
