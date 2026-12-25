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
    const val SCHEMA_VERSION = 3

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
     * 反序列化、结构校验并对 v2/v3 设置与计时方案字段做合法区间钳位。
     *
     * - `schemaVersion == 1`：剥离 `settings` 与 `timerPlans`；
     * - `schemaVersion == 2`：保留并钳位 `settings`，剥离 `timerPlans`；
     * - `schemaVersion == 3`：校验并钳位 `timerPlans` 与 `settings.activePlanId`。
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

        val sanitizedPlans = if (raw.schemaVersion >= 3) {
            raw.timerPlans?.map { plan ->
                plan.sanitized(fallbackName = "Plan ${plan.id}")
            }
        } else {
            null
        }
        val sanitizedSettings = if (raw.schemaVersion >= 2) {
            raw.settings?.let(AppSettings::sanitizeBackupSnapshot)?.let { s ->
                if (raw.schemaVersion >= 3 && sanitizedPlans != null) {
                    val resolvedActive = s.activePlanId ?: sanitizedPlans.first().id
                    s.copy(activePlanId = resolvedActive)
                } else {
                    s.copy(activePlanId = null)
                }
            }
        } else {
            null
        }

        val normalized = raw.copy(
            appVersion = raw.appVersion?.trim()?.takeIf(String::isNotEmpty),
            settings = sanitizedSettings,
            timerPlans = sanitizedPlans,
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

        if (payload.schemaVersion >= 3) {
            val plans = payload.timerPlans
            if (plans.isNullOrEmpty()) return BackupValidationError.EMPTY_TIMER_PLANS
            val planIds = plans.map { it.id }
            if (planIds.any { it <= 0 }) return BackupValidationError.INVALID_TIMER_PLAN_ID
            val planIdSet = planIds.toSet()
            if (planIdSet.size != planIds.size) return BackupValidationError.DUPLICATE_TIMER_PLAN_ID
            val activePlanId = payload.settings?.activePlanId
            if (activePlanId != null && activePlanId !in planIdSet) {
                return BackupValidationError.INVALID_ACTIVE_PLAN_REF
            }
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
        timerPlanCount = if (payload.schemaVersion >= 3) payload.timerPlans?.size ?: 0 else 0,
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
