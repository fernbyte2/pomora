package io.github.fernbyte2.pomora.data.backup

import io.github.fernbyte2.pomora.data.model.PomoraSession
import io.github.fernbyte2.pomora.data.model.SessionPhase
import io.github.fernbyte2.pomora.data.model.SessionStatus
import io.github.fernbyte2.pomora.data.model.Task
import org.junit.Assert.assertEquals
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
}
