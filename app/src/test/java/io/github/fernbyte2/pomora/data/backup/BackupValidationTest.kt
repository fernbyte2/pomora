package io.github.fernbyte2.pomora.data.backup

import io.github.fernbyte2.pomora.data.model.PomoraSession
import io.github.fernbyte2.pomora.data.model.SessionPhase
import io.github.fernbyte2.pomora.data.model.SessionStatus
import io.github.fernbyte2.pomora.data.model.Task
import io.github.fernbyte2.pomora.data.model.TimerPlan
import io.github.fernbyte2.pomora.settings.AppLanguage
import io.github.fernbyte2.pomora.settings.AppSettings
import io.github.fernbyte2.pomora.theme.ThemeMode
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test
import java.io.ByteArrayInputStream

class BackupValidationTest {

    private fun sampleSettings() = BackupSettingsSnapshot(
        themeMode = ThemeMode.Dark.name,
        workMinutes = 40,
        shortBreakMinutes = 8,
        longBreakMinutes = 20,
        longBreakInterval = 3,
        dailyGoalMinutes = 240,
        ringEnabled = false,
        vibrateEnabled = true,
        ringtoneUri = "content://media/internal/audio/media/42",
        ringVolume = 85,
        languageTag = AppLanguage.English.tag,
        autoStartNext = true,
        headphoneMode = true,
        dndEnabled = true,
        simplifiedProgress = true,
        vibrationOnMillis = 800L,
        vibrationOffMillis = 400L,
        vibrationAmplitude = 180,
        keepScreenOn = true,
        blurEffectsEnabled = false,
        activePlanId = 2L,
    )

    private fun samplePlans() = listOf(
        TimerPlan(
            id = 1L,
            name = "标准番茄",
            workMinutes = 25,
            shortBreakMinutes = 5,
            longBreakMinutes = 15,
            longBreakInterval = 4,
            createdAt = 1_700_000_000_000L,
        ),
        TimerPlan(
            id = 2L,
            name = "深度工作",
            workMinutes = 50,
            shortBreakMinutes = 10,
            longBreakMinutes = 25,
            longBreakInterval = 3,
            createdAt = 1_700_000_001_000L,
        ),
    )

    private fun validPayload() = BackupPayload(
        schemaVersion = BackupCodec.SCHEMA_VERSION,
        appVersion = "1.5.0",
        createdAt = 1_700_000_000_000L,
        tasks = listOf(
            Task(
                id = 1L,
                title = "写文档",
                description = "v1.5.0",
                completedPomodoros = 2,
                targetPomodoros = 4,
                isArchived = true,
            ),
        ),
        sessions = listOf(
            PomoraSession(
                id = 10L,
                taskId = 1L,
                startTime = 1_700_000_000_000L,
                durationMinutes = 25,
                status = SessionStatus.COMPLETED,
                completedAt = 1_700_001_500_000L,
                phase = SessionPhase.WORK,
            ),
            PomoraSession(
                id = 11L,
                taskId = null,
                startTime = 1_700_001_600_000L,
                durationMinutes = 5,
                status = SessionStatus.COMPLETED,
                completedAt = 1_700_001_900_000L,
                phase = SessionPhase.BREAK,
            ),
        ),
        settings = sampleSettings(),
        timerPlans = samplePlans(),
    )

    @Test
    fun encodeAndDecode_validSchema3Payload_roundTripsCleanly() {
        val original = validPayload()
        val encoded = BackupCodec.encodePayload(original)
        val decoded = BackupCodec.decodeAndValidate(encoded).getOrThrow()

        assertEquals(original, decoded)

        val preview = BackupCodec.toPreview(decoded)
        assertEquals(3, preview.schemaVersion)
        assertEquals("1.5.0", preview.appVersion)
        assertEquals(1_700_000_000_000L, preview.createdAt)
        assertEquals(1, preview.taskCount)
        assertEquals(2, preview.sessionCount)
        assertEquals(2, preview.timerPlanCount)
        assertTrue(preview.includesSettings)
    }

    /** 固化真实 v2 备份样本（含 settings、不含 timerPlans），守住 schema v2 向下兼容。 */
    @Test
    fun decode_realV2Fixture_deserializesLosslesslyWithSettingsAndNullPlans() {
        val fixtureStream = requireNotNull(
            javaClass.classLoader?.getResourceAsStream("backup_v2_fixture.json")
        ) { "Missing test resource backup_v2_fixture.json" }
        val text = fixtureStream.bufferedReader(Charsets.UTF_8).use { it.readText() }

        val payload = BackupCodec.decodeAndValidate(text).getOrThrow()
        val preview = BackupCodec.toPreview(payload)

        assertEquals(2, payload.schemaVersion)
        assertEquals("1.4.0", payload.appVersion)
        assertNotNull(payload.settings)
        assertNull(payload.timerPlans)
        assertNull(payload.settings?.activePlanId)
        assertEquals(30, payload.settings?.workMinutes)
        assertEquals(6, payload.tasks.first().targetPomodoros)

        assertEquals(2, preview.schemaVersion)
        assertEquals(0, preview.timerPlanCount)
        assertTrue(preview.includesSettings)
    }

    /**
     * 读取固化的真实 v1.0.2 导出样本（无 `settings`、无 `appVersion`、无 `completionKey`），
     * 守住 schema v1 向下兼容性。
     */
    @Test
    fun decode_realV1Fixture_deserializesLosslesslyAndExcludesSettings() {
        val fixtureStream = requireNotNull(
            javaClass.classLoader?.getResourceAsStream("backup_v1_fixture.json")
        ) { "Missing test resource backup_v1_fixture.json" }
        val text = fixtureStream.bufferedReader(Charsets.UTF_8).use { it.readText() }

        val payload = BackupCodec.decodeAndValidate(text).getOrThrow()
        val preview = BackupCodec.toPreview(payload)

        assertEquals(1, payload.schemaVersion)
        assertNull(payload.appVersion)
        assertNull(payload.settings)
        assertEquals(2, payload.tasks.size)
        assertEquals(3, payload.sessions.size)
        assertTrue(payload.sessions.all { it.completionKey == null })
        assertEquals("LegacyTaskA", payload.tasks.first { it.id == 1L }.title)
        assertEquals(3, payload.tasks.first { it.id == 1L }.completedPomodoros)
        // 旧版备份缺少 v1.4.0 新增字段时自动回退默认值 0 / false。
        assertEquals(0, payload.tasks.first { it.id == 1L }.targetPomodoros)
        assertFalse(payload.tasks.first { it.id == 1L }.isArchived)

        assertEquals(1, preview.schemaVersion)
        assertNull(preview.appVersion)
        assertEquals(2, preview.taskCount)
        assertEquals(3, preview.sessionCount)
        assertFalse(preview.includesSettings)
    }

    @Test
    fun decode_schema2WithInvalidNumbersAndUnknownEnums_sanitizesToSafeBounds() {
        val tamperedJson = """
            {
              "schemaVersion": 2,
              "appVersion": " 1.2.0 ",
              "createdAt": 1700000000000,
              "tasks": [],
              "sessions": [],
              "settings": {
                "themeMode": "NEON",
                "workMinutes": -5,
                "shortBreakMinutes": 999,
                "longBreakMinutes": 0,
                "longBreakInterval": 99,
                "dailyGoalMinutes": -100,
                "ringEnabled": true,
                "vibrateEnabled": false,
                "ringtoneUri": "   ",
                "ringVolume": 500,
                "languageTag": "fr-FR",
                "autoStartNext": true,
                "headphoneMode": false,
                "dndEnabled": true,
                "simplifiedProgress": true,
                "vibrationOnMillis": 1,
                "vibrationOffMillis": 999999,
                "vibrationAmplitude": 1
              }
            }
        """.trimIndent()

        val payload = BackupCodec.decodeAndValidate(tamperedJson).getOrThrow()
        val s = payload.settings
        assertNotNull(s)
        s!!

        assertEquals("1.2.0", payload.appVersion)
        assertEquals(ThemeMode.System.name, s.themeMode)
        assertEquals(AppSettings.MIN_WORK_MINUTES, s.workMinutes)
        assertEquals(AppSettings.MAX_SHORT_BREAK_MINUTES, s.shortBreakMinutes)
        assertEquals(AppSettings.MIN_LONG_BREAK_MINUTES, s.longBreakMinutes)
        assertEquals(AppSettings.MAX_LONG_BREAK_INTERVAL, s.longBreakInterval)
        assertEquals(0, s.dailyGoalMinutes)
        assertNull(s.ringtoneUri)
        assertEquals(AppSettings.MAX_RING_VOLUME, s.ringVolume)
        assertEquals(AppLanguage.System.tag, s.languageTag)
        assertEquals(AppSettings.MIN_VIBRATION_MILLIS, s.vibrationOnMillis)
        assertEquals(AppSettings.MAX_VIBRATION_MILLIS, s.vibrationOffMillis)
        assertEquals(AppSettings.MIN_VIBRATION_AMPLITUDE, s.vibrationAmplitude)

        // 哨兵值 -1 保持不变；越界负值与超大值按范围钳位。
        assertEquals(
            AppSettings.VIBRATION_AMPLITUDE_SYSTEM,
            AppSettings.clampVibrationAmplitude(AppSettings.VIBRATION_AMPLITUDE_SYSTEM),
        )
        assertEquals(AppSettings.MIN_VIBRATION_AMPLITUDE, AppSettings.clampVibrationAmplitude(-50))
        assertEquals(AppSettings.MAX_VIBRATION_AMPLITUDE, AppSettings.clampVibrationAmplitude(300))
    }

    @Test
    fun decode_schema2WithUnknownFutureFields_ignoresGracefully() {
        val futureExtraFieldsJson = """
            {
              "schemaVersion": 2,
              "appVersion": "1.2.0",
              "createdAt": 1700000000000,
              "tasks": [],
              "sessions": [],
              "timerPlans": [
                { "name": "Exam", "workMinutes": 50 }
              ],
              "settings": {
                "themeMode": "Light",
                "workMinutes": 30,
                "futureFlag": true
              }
            }
        """.trimIndent()

        val payload = BackupCodec.decodeAndValidate(futureExtraFieldsJson).getOrThrow()
        assertEquals(ThemeMode.Light.name, payload.settings?.themeMode)
        assertEquals(30, payload.settings?.workMinutes)
        assertEquals(AppSettings.DEFAULT_SHORT_BREAK_MINUTES, payload.settings?.shortBreakMinutes)
        // 旧版 v2 备份缺少 v1.3.0 新增可选字段时应自然回退默认值。
        assertEquals(false, payload.settings?.keepScreenOn)
        assertEquals(true, payload.settings?.blurEffectsEnabled)
    }

    @Test
    fun decode_emptyOrTruncatedJson_failsWithInvalidFormat() {
        for (bad in listOf("", "   ", "{", "{\"schemaVersion\": 1")) {
            val result = BackupCodec.decodeAndValidate(bad)
            assertTrue(result.isFailure)
            val err = (result.exceptionOrNull() as BackupValidationException).error
            assertEquals(BackupValidationError.INVALID_FORMAT, err)
        }
    }

    @Test
    fun validate_newerSchemaVersion_failsWithNewerVersion() {
        val error = BackupCodec.validatePayload(
            validPayload().copy(schemaVersion = BackupCodec.SCHEMA_VERSION + 1)
        )
        assertEquals(BackupValidationError.NEWER_VERSION, error)

        val v4Json = """
            {
              "schemaVersion": 4,
              "createdAt": 1700000000000,
              "tasks": [],
              "sessions": []
            }
        """.trimIndent()
        val result = BackupCodec.decodeAndValidate(v4Json)
        assertTrue(result.isFailure)
        assertEquals(
            BackupValidationError.NEWER_VERSION,
            (result.exceptionOrNull() as BackupValidationException).error,
        )
    }

    @Test
    fun validate_schema3TimerPlanConstraints_rejectsEmptyInvalidDuplicateAndBadActiveRef() {
        val emptyPlans = validPayload().copy(timerPlans = emptyList())
        assertEquals(BackupValidationError.EMPTY_TIMER_PLANS, BackupCodec.validatePayload(emptyPlans))

        val nullPlans = validPayload().copy(timerPlans = null)
        assertEquals(BackupValidationError.EMPTY_TIMER_PLANS, BackupCodec.validatePayload(nullPlans))

        val zeroIdPlan = validPayload().copy(
            timerPlans = listOf(TimerPlan(id = 0L, name = "bad")),
        )
        assertEquals(BackupValidationError.INVALID_TIMER_PLAN_ID, BackupCodec.validatePayload(zeroIdPlan))

        val dupPlans = validPayload().copy(
            timerPlans = listOf(
                TimerPlan(id = 1L, name = "A"),
                TimerPlan(id = 1L, name = "B"),
            ),
        )
        assertEquals(BackupValidationError.DUPLICATE_TIMER_PLAN_ID, BackupCodec.validatePayload(dupPlans))

        val badActive = validPayload().copy(
            settings = sampleSettings().copy(activePlanId = 999L),
        )
        assertEquals(BackupValidationError.INVALID_ACTIVE_PLAN_REF, BackupCodec.validatePayload(badActive))

        // activePlanId 为 null 时合法，反序列化后自动回退第一套方案。
        val fallbackEncoded = BackupCodec.encodePayload(
            validPayload().copy(settings = sampleSettings().copy(activePlanId = null))
        )
        val decodedFallback = BackupCodec.decodeAndValidate(fallbackEncoded).getOrThrow()
        assertEquals(1L, decodedFallback.settings?.activePlanId)
    }

    @Test
    fun validate_zeroOrNegativeSchemaVersion_failsWithInvalidFormat() {
        assertEquals(
            BackupValidationError.INVALID_FORMAT,
            BackupCodec.validatePayload(validPayload().copy(schemaVersion = 0)),
        )
        assertEquals(
            BackupValidationError.INVALID_FORMAT,
            BackupCodec.validatePayload(validPayload().copy(schemaVersion = -1)),
        )
    }

    @Test
    fun validate_invalidOrDuplicateIds_areRejected() {
        val zeroTask = validPayload().copy(tasks = listOf(Task(id = 0L, title = "x")), sessions = emptyList())
        assertEquals(BackupValidationError.INVALID_TASK_ID, BackupCodec.validatePayload(zeroTask))

        val dupTasks = validPayload().copy(
            tasks = listOf(Task(id = 1L, title = "a"), Task(id = 1L, title = "b")),
            sessions = emptyList(),
        )
        assertEquals(BackupValidationError.DUPLICATE_TASK_ID, BackupCodec.validatePayload(dupTasks))

        val zeroSession = validPayload().copy(
            sessions = listOf(PomoraSession(id = 0L, taskId = 1L)),
        )
        assertEquals(BackupValidationError.INVALID_SESSION_ID, BackupCodec.validatePayload(zeroSession))

        val dupSessions = validPayload().copy(
            sessions = listOf(PomoraSession(id = 5L, taskId = 1L), PomoraSession(id = 5L, taskId = 1L)),
        )
        assertEquals(BackupValidationError.DUPLICATE_SESSION_ID, BackupCodec.validatePayload(dupSessions))
    }

    @Test
    fun validate_missingTaskReference_isRejected() {
        val dangling = validPayload().copy(
            sessions = listOf(PomoraSession(id = 10L, taskId = 999L)),
        )
        assertEquals(BackupValidationError.MISSING_TASK_REF, BackupCodec.validatePayload(dangling))
    }

    @Test
    fun readBoundedText_rejectsOversizedInput() {
        val bytes = ByteArray(128) { 'a'.code.toByte() }
        assertEquals(128, BackupCodec.readBoundedText(ByteArrayInputStream(bytes), maxBytes = 128).length)

        try {
            BackupCodec.readBoundedText(ByteArrayInputStream(bytes), maxBytes = 64)
            fail("Expected BackupValidationException for oversized input")
        } catch (e: BackupValidationException) {
            assertEquals(BackupValidationError.FILE_TOO_LARGE, e.error)
        }
    }

    /**
     * v1.0.x 导出的备份里根本没有 `completionKey` 这个字段。
     *
     * 这条用例直接喂一段「缺字段」的真实格式 JSON：如果哪天有人给 `PomoraSession.completionKey`
     * 去掉了默认值，老用户导入自己的旧备份就会当场失败 —— 这是升级到 v1.1.0+ 时最该守住的一条兼容性。
     */
    @Test
    fun decode_v1BackupWithoutCompletionKey_stillDeserializesLosslessly() {
        val legacyJson = """
            {
              "schemaVersion": 1,
              "createdAt": 1700000000000,
              "tasks": [
                { "id": 1, "title": "老任务", "description": "v1.0.2", "completedPomodoros": 3, "createdAt": 1700000000000 }
              ],
              "sessions": [
                {
                  "id": 10,
                  "taskId": 1,
                  "startTime": 1700000000000,
                  "durationMinutes": 25,
                  "status": "COMPLETED",
                  "completedAt": 1700001500000,
                  "phase": "WORK"
                }
              ]
            }
        """.trimIndent()

        val payload = BackupCodec.decodeAndValidate(legacyJson).getOrThrow()

        assertEquals(1, payload.sessions.size)
        assertNull(payload.sessions.first().completionKey)
        assertEquals(3, payload.tasks.first().completedPomodoros)
        assertEquals(0, payload.tasks.first().targetPomodoros)
        assertFalse(payload.tasks.first().isArchived)
        assertNull(payload.settings)
    }

    /** 手改过的备份里出现重复幂等键时，必须在导入前拦下，而不是撞唯一索引整笔回滚。 */
    @Test
    fun validate_duplicateCompletionKeys_areRejected() {
        val duplicated = validPayload().copy(
            sessions = listOf(
                PomoraSession(id = 10L, taskId = 1L, completionKey = "instance-a"),
                PomoraSession(id = 11L, taskId = null, completionKey = "instance-a"),
            ),
        )

        assertEquals(
            BackupValidationError.DUPLICATE_COMPLETION_KEY,
            BackupCodec.validatePayload(duplicated),
        )
    }

    /** 多条 `null` 幂等键是合法的：所有 v1.0.x 的历史记录都是这样。 */
    @Test
    fun validate_multipleNullCompletionKeys_areAccepted() {
        val legacy = validPayload().copy(
            sessions = listOf(
                PomoraSession(id = 10L, taskId = 1L),
                PomoraSession(id = 11L, taskId = null),
                PomoraSession(id = 12L, taskId = null, completionKey = "  "),
            ),
        )

        assertNull(BackupCodec.validatePayload(legacy))
    }

    /** 非空且互不相同的幂等键必须放行，否则新版本导出的备份自己都导不回去。 */
    @Test
    fun validate_distinctCompletionKeys_areAccepted() {
        val fresh = validPayload().copy(
            sessions = listOf(
                PomoraSession(id = 10L, taskId = 1L, completionKey = "instance-a"),
                PomoraSession(id = 11L, taskId = null, completionKey = "instance-b"),
            ),
        )

        assertNull(BackupCodec.validatePayload(fresh))
    }
}
