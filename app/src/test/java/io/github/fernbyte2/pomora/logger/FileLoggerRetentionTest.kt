package io.github.fernbyte2.pomora.logger

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.nio.file.Files

class FileLoggerRetentionTest {

    @Test
    fun pruneOldLogs_keepsNewestFilesAndDeletesOlderOnes() {
        val dir = Files.createTempDirectory("pomora-log-retention-test").toFile()
        try {
            val names = (1..10).map { day -> "2026-12-%02d.log".format(day) }
            names.forEach { File(dir, it).writeText("line") }
            val unrelated = File(dir, "readme.txt").apply { writeText("keep") }

            val deleted = FileLogger.pruneOldLogs(dir, maxFiles = 7)

            assertEquals(3, deleted)
            val remainingLogs = dir.listFiles { f -> f.extension == "log" }
                ?.map { it.name }
                ?.sorted()
                ?: emptyList()
            assertEquals(
                listOf(
                    "2026-12-04.log",
                    "2026-12-05.log",
                    "2026-12-06.log",
                    "2026-12-07.log",
                    "2026-12-08.log",
                    "2026-12-09.log",
                    "2026-12-10.log",
                ),
                remainingLogs,
            )
            assertTrue(unrelated.exists())
        } finally {
            dir.deleteRecursively()
        }
    }

    @Test
    fun pruneOldLogs_withinLimit_deletesNothing() {
        val dir = Files.createTempDirectory("pomora-log-retention-small").toFile()
        try {
            listOf("2026-12-01.log", "2026-12-02.log").forEach { File(dir, it).writeText("x") }

            assertEquals(0, FileLogger.pruneOldLogs(dir, maxFiles = 7))
            assertEquals(2, dir.listFiles()?.size)
        } finally {
            dir.deleteRecursively()
        }
    }
}
