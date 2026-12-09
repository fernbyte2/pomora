package io.github.fernbyte2.pomora.data.backup

import io.github.fernbyte2.pomora.data.model.PomoraSession
import io.github.fernbyte2.pomora.data.model.SessionPhase
import io.github.fernbyte2.pomora.data.model.SessionStatus
import io.github.fernbyte2.pomora.data.model.Task
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test
import java.io.ByteArrayInputStream

class BackupValidationTest {

    private fun validPayload() = BackupPayload(
        schemaVersion = BackupManager.SCHEMA_VERSION,
        createdAt = 1_700_000_000_000L,
        tasks = listOf(
            Task(id = 1L, title = "写文档", description = "v1.0.2", completedPomodoros = 2),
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
    )

    @Test
    fun encodeAndDecode_validSchema1Payload_roundTripsCleanly() {
        val original = validPayload()
        val encoded = BackupManager.encodePayload(original)
        val decoded = BackupManager.decodeAndValidate(encoded).getOrThrow()

        assertEquals(original, decoded)
    }

    @Test
    fun decode_emptyOrTruncatedJson_failsWithInvalidFormat() {
        for (bad in listOf("", "   ", "{", "{\"schemaVersion\": 1")) {
            val result = BackupManager.decodeAndValidate(bad)
            assertTrue(result.isFailure)
            val err = (result.exceptionOrNull() as BackupValidationException).error
            assertEquals(BackupManager.ValidationError.INVALID_FORMAT, err)
        }
    }

    @Test
    fun validate_newerSchemaVersion_failsWithNewerVersion() {
        val error = BackupManager.validatePayload(
            validPayload().copy(schemaVersion = BackupManager.SCHEMA_VERSION + 1)
        )
        assertEquals(BackupManager.ValidationError.NEWER_VERSION, error)
    }

    @Test
    fun validate_invalidOrDuplicateIds_areRejected() {
        val zeroTask = validPayload().copy(tasks = listOf(Task(id = 0L, title = "x")), sessions = emptyList())
        assertEquals(BackupManager.ValidationError.INVALID_TASK_ID, BackupManager.validatePayload(zeroTask))

        val dupTasks = validPayload().copy(
            tasks = listOf(Task(id = 1L, title = "a"), Task(id = 1L, title = "b")),
            sessions = emptyList(),
        )
        assertEquals(BackupManager.ValidationError.DUPLICATE_TASK_ID, BackupManager.validatePayload(dupTasks))

        val zeroSession = validPayload().copy(
            sessions = listOf(PomoraSession(id = 0L, taskId = 1L)),
        )
        assertEquals(BackupManager.ValidationError.INVALID_SESSION_ID, BackupManager.validatePayload(zeroSession))

        val dupSessions = validPayload().copy(
            sessions = listOf(PomoraSession(id = 5L, taskId = 1L), PomoraSession(id = 5L, taskId = 1L)),
        )
        assertEquals(BackupManager.ValidationError.DUPLICATE_SESSION_ID, BackupManager.validatePayload(dupSessions))
    }

    @Test
    fun validate_missingTaskReference_isRejected() {
        val dangling = validPayload().copy(
            sessions = listOf(PomoraSession(id = 10L, taskId = 999L)),
        )
        assertEquals(BackupManager.ValidationError.MISSING_TASK_REF, BackupManager.validatePayload(dangling))
    }

    @Test
    fun readBoundedText_rejectsOversizedInput() {
        val bytes = ByteArray(128) { 'a'.code.toByte() }
        assertEquals(128, BackupManager.readBoundedText(ByteArrayInputStream(bytes), maxBytes = 128).length)

        try {
            BackupManager.readBoundedText(ByteArrayInputStream(bytes), maxBytes = 64)
            fail("Expected BackupValidationException for oversized input")
        } catch (e: BackupValidationException) {
            assertEquals(BackupManager.ValidationError.FILE_TOO_LARGE, e.error)
        }
    }

    /**
     * v1.0.x 导出的备份里根本没有 `completionKey` 这个字段。
     *
     * 这条用例直接喂一段「缺字段」的真实格式 JSON：如果哪天有人给 `PomoraSession.completionKey`
     * 去掉了默认值，老用户导入自己的旧备份就会当场失败 —— 这是升级到 v1.1.0 时最该守住的一条兼容性。
     */
    @Test
    fun decode_v1BackupWithoutCompletionKey_stillDeserializesLosslessly() {
        // 键名与 BackupManager 的 kotlinx 序列化一致（属性名，而非 Room 列名），
        // 唯一区别就是整份文件里没有 completionKey。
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

        val payload = BackupManager.decodeAndValidate(legacyJson).getOrThrow()

        assertEquals(1, payload.sessions.size)
        assertNull(payload.sessions.first().completionKey)
        assertEquals(3, payload.tasks.first().completedPomodoros)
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
            BackupManager.ValidationError.DUPLICATE_COMPLETION_KEY,
            BackupManager.validatePayload(duplicated),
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

        assertNull(BackupManager.validatePayload(legacy))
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

        assertNull(BackupManager.validatePayload(fresh))
    }
}
