package io.github.fernbyte2.pomora.data.backup

import android.content.Context
import android.media.RingtoneManager
import android.net.Uri
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import io.github.fernbyte2.pomora.PomoraApplication
import io.github.fernbyte2.pomora.data.db.AppDatabase
import io.github.fernbyte2.pomora.data.model.PomoraSession
import io.github.fernbyte2.pomora.data.model.SessionPhase
import io.github.fernbyte2.pomora.data.model.SessionStatus
import io.github.fernbyte2.pomora.data.model.Task
import io.github.fernbyte2.pomora.settings.AppLanguage
import io.github.fernbyte2.pomora.settings.AppSettings
import io.github.fernbyte2.pomora.theme.ThemeMode
import io.github.fernbyte2.pomora.util.TimerConfig
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import java.io.IOException

/**
 * 真实 Room + DataStore 下的备份/恢复端到端回归测试。
 */
@RunWith(AndroidJUnit4::class)
class BackupManagerTest {

    private lateinit var context: Context
    private lateinit var database: AppDatabase
    private lateinit var settings: AppSettings
    private val tempFiles = mutableListOf<File>()

    @Before
    fun setUp() = runBlocking {
        context = ApplicationProvider.getApplicationContext()
        database = AppDatabase.get(context)
        settings = (context.applicationContext as? PomoraApplication)?.settings
            ?: AppSettings(context)
        database.clearAllTables()
        resetSettingsToDefaults()
    }

    @After
    fun tearDown() = runBlocking {
        database.clearAllTables()
        resetSettingsToDefaults()
        tempFiles.forEach { runCatching { it.delete() } }
        tempFiles.clear()
    }

    private suspend fun resetSettingsToDefaults() {
        settings.applyBackupSnapshot(BackupSettingsSnapshot())
        settings.setDeveloperMode(false)
        settings.setLoggingEnabled(true)
    }

    private fun newTempFile(name: String): File =
        File(context.cacheDir, "backup-test-$name-${System.nanoTime()}.json")
            .also { tempFiles += it }

    @Test
    fun exportAndImportV2_roundTripsRoomAndAllSettings_withoutOverwritingDebugFlags() = runBlocking {
        // 1. 准备数据库记录与一整套非默认用户设置
        val taskId = database.taskDao().insert(
            Task(title = "发布 1.2.0", description = "验证设置备份", completedPomodoros = 4)
        )
        database.sessionDao().insert(
            PomoraSession(
                taskId = taskId,
                startTime = 1_700_000_000_000L,
                durationMinutes = 35,
                status = SessionStatus.COMPLETED,
                completedAt = 1_700_002_100_000L,
                phase = SessionPhase.WORK,
                completionKey = "key-v2-roundtrip",
            )
        )
        val defaultAlarmUri = RingtoneManager.getDefaultUri(RingtoneManager.TYPE_ALARM)?.toString()
        val exportedSettings = BackupSettingsSnapshot(
            themeMode = ThemeMode.Dark.name,
            workMinutes = 35,
            shortBreakMinutes = 7,
            longBreakMinutes = 20,
            longBreakInterval = 3,
            dailyGoalMinutes = 280,
            ringEnabled = false,
            vibrateEnabled = false,
            ringtoneUri = defaultAlarmUri,
            ringVolume = 45,
            languageTag = AppLanguage.English.tag,
            autoStartNext = true,
            headphoneMode = true,
            dndEnabled = false,
            simplifiedProgress = true,
            vibrationOnMillis = 600L,
            vibrationOffMillis = 300L,
            vibrationAmplitude = 128,
        )
        settings.applyBackupSnapshot(exportedSettings)
        settings.setDeveloperMode(true)
        settings.setLoggingEnabled(false)

        // 2. 导出为 schema v2 JSON
        val backupFile = newTempFile("v2")
        val uri = Uri.fromFile(backupFile)
        val exportSummary = BackupManager.export(context, uri).getOrThrow()
        assertEquals(1, exportSummary.taskCount)
        assertEquals(1, exportSummary.sessionCount)

        // 3. 清空数据库并改乱全部设置（含把调试开关切到不同状态）
        database.clearAllTables()
        settings.applyBackupSnapshot(
            BackupSettingsSnapshot(
                themeMode = ThemeMode.Light.name,
                workMinutes = 15,
                shortBreakMinutes = 3,
                longBreakMinutes = 10,
                longBreakInterval = 5,
                dailyGoalMinutes = 60,
                ringEnabled = true,
                vibrateEnabled = true,
                ringtoneUri = null,
                ringVolume = 90,
                languageTag = AppLanguage.SimplifiedChinese.tag,
                autoStartNext = false,
                headphoneMode = false,
                dndEnabled = false,
                simplifiedProgress = false,
                vibrationOnMillis = 1200L,
                vibrationOffMillis = 900L,
                vibrationAmplitude = AppSettings.VIBRATION_AMPLITUDE_SYSTEM,
            )
        )
        settings.setDeveloperMode(false)
        settings.setLoggingEnabled(true)

        // 4. 先预检，再导入
        val preview = BackupManager.inspect(context, uri).getOrThrow()
        assertEquals(BackupCodec.SCHEMA_VERSION, preview.schemaVersion)
        assertEquals(1, preview.taskCount)
        assertEquals(1, preview.sessionCount)
        assertTrue(preview.timerPlanCount >= 1)
        assertTrue(preview.includesSettings)

        val restoreSummary = BackupManager.import(context, uri).getOrThrow()
        assertEquals(1, restoreSummary.taskCount)
        assertEquals(1, restoreSummary.sessionCount)
        assertTrue(restoreSummary.settingsRestored)
        assertFalse(restoreSummary.settingsFailed)
        assertFalse(restoreSummary.ringtoneFallbackUsed)
        assertFalse(restoreSummary.dndPermissionNeeded)

        // 5. 校验 Room + 全部可备份设置完全还原，本机调试开关保持当前设备值不变
        val restoredTasks = database.taskDao().getAll()
        val restoredSessions = database.sessionDao().getAll()
        assertEquals(1, restoredTasks.size)
        assertEquals("发布 1.2.0", restoredTasks.first().title)
        assertEquals(4, restoredTasks.first().completedPomodoros)
        assertEquals(1, restoredSessions.size)
        assertEquals("key-v2-roundtrip", restoredSessions.first().completionKey)

        val current = settings.snapshot.first()
        assertEquals(ThemeMode.Dark, current.themeMode)
        assertEquals(
            TimerConfig(
                workMillis = 35 * 60_000L,
                shortBreakMillis = 7 * 60_000L,
                longBreakMillis = 20 * 60_000L,
                longBreakInterval = 3,
            ),
            current.timerConfig,
        )
        assertEquals(280, current.dailyGoalMinutes)
        assertFalse(current.ringEnabled)
        assertFalse(current.vibrateEnabled)
        assertEquals(defaultAlarmUri, current.ringtoneUri)
        assertEquals(45, current.ringVolume)
        assertEquals(AppLanguage.English, current.language)
        assertTrue(current.autoStartNext)
        assertTrue(current.headphoneMode)
        assertFalse(current.dndEnabled)
        assertTrue(current.simplifiedProgress)
        assertEquals(600L, current.vibrationOnMillis)
        assertEquals(300L, current.vibrationOffMillis)
        assertEquals(128, current.vibrationAmplitude)

        // 本机调试项不被备份覆盖
        assertFalse(current.developerMode)
        assertTrue(current.loggingEnabled)
    }

    @Test
    fun importCorruptFile_leavesRoomAndSettingsCompletelyUntouched() = runBlocking {
        database.taskDao().insert(Task(title = "原任务", completedPomodoros = 2))
        settings.setThemeMode(ThemeMode.Dark)
        settings.setDailyGoalMinutes(300)

        val badFile = newTempFile("corrupt")
        badFile.writeText("{ \"schemaVersion\": 2, \"tasks\": [ broken json")
        val uri = Uri.fromFile(badFile)

        assertTrue(BackupManager.inspect(context, uri).isFailure)
        assertTrue(BackupManager.import(context, uri).isFailure)

        val tasks = database.taskDao().getAll()
        assertEquals(1, tasks.size)
        assertEquals("原任务", tasks.first().title)

        val current = settings.snapshot.first()
        assertEquals(ThemeMode.Dark, current.themeMode)
        assertEquals(300, current.dailyGoalMinutes)
    }

    @Test
    fun importLegacyV1Backup_restoresRoomAndKeepsExistingSettingsIntact() = runBlocking {
        settings.setThemeMode(ThemeMode.Dark)
        settings.setDailyGoalMinutes(360)
        settings.setLanguage(AppLanguage.English)

        val v1Json = """
            {
              "schemaVersion": 1,
              "createdAt": 1759683600000,
              "tasks": [
                {
                  "id": 1,
                  "title": "LegacyTaskA",
                  "description": "v1.0.2",
                  "createdAt": 1759680000000,
                  "completedPomodoros": 3,
                  "isActive": true
                }
              ],
              "sessions": [
                {
                  "id": 1,
                  "taskId": 1,
                  "startTime": 1759680000000,
                  "durationMinutes": 25,
                  "status": "COMPLETED",
                  "completedAt": 1759681500000,
                  "phase": "WORK"
                }
              ]
            }
        """.trimIndent()
        val v1File = newTempFile("legacy-v1")
        v1File.writeText(v1Json)
        val uri = Uri.fromFile(v1File)

        val preview = BackupManager.inspect(context, uri).getOrThrow()
        assertEquals(1, preview.schemaVersion)
        assertFalse(preview.includesSettings)

        val summary = BackupManager.import(context, uri).getOrThrow()
        assertEquals(1, summary.taskCount)
        assertEquals(1, summary.sessionCount)
        assertFalse(summary.settingsRestored)
        assertFalse(summary.settingsFailed)
        assertFalse(summary.ringtoneFallbackUsed)
        assertFalse(summary.dndPermissionNeeded)

        val restoredTasks = database.taskDao().getAll()
        assertEquals(1, restoredTasks.size)
        assertEquals("LegacyTaskA", restoredTasks.first().title)

        // 现有 DataStore 设置必须原样保留，不能被清零或覆盖
        val current = settings.snapshot.first()
        assertEquals(ThemeMode.Dark, current.themeMode)
        assertEquals(360, current.dailyGoalMinutes)
        assertEquals(AppLanguage.English, current.language)
    }

    @Test
    fun importV2WithUnavailableRingtoneAndDnd_fallsBackRingtoneAndFlagsDndNotice() = runBlocking {
        val payload = BackupPayload(
            schemaVersion = 2,
            appVersion = "1.2.0",
            createdAt = 1_700_000_000_000L,
            tasks = listOf(Task(id = 1L, title = "跨设备迁移")),
            sessions = emptyList(),
            settings = BackupSettingsSnapshot(
                ringtoneUri = "content://com.other.device.nonexistent/ringtone/99999",
                dndEnabled = true,
            ),
        )
        val file = newTempFile("cross-device")
        file.writeText(BackupCodec.encodePayload(payload))

        val summary = BackupManager.importInternal(
            context = context,
            uri = Uri.fromFile(file),
            hasDndAccess = { false },
        ).getOrThrow()

        assertTrue(summary.settingsRestored)
        assertFalse(summary.settingsFailed)
        assertTrue(summary.ringtoneFallbackUsed)
        assertTrue(summary.dndPermissionNeeded)

        val current = settings.snapshot.first()
        assertNull(current.ringtoneUri)
        assertTrue(current.dndEnabled)
    }

    @Test
    fun importV2WhenSettingsWriteFails_reportsPartialSuccessAndPreservesRestoredRoom() = runBlocking {
        val payload = BackupPayload(
            schemaVersion = 2,
            appVersion = "1.2.0",
            createdAt = 1_700_000_000_000L,
            tasks = listOf(Task(id = 1L, title = "Room已落库")),
            sessions = emptyList(),
            settings = BackupSettingsSnapshot(themeMode = ThemeMode.Dark.name),
        )
        val file = newTempFile("partial-failure")
        file.writeText(BackupCodec.encodePayload(payload))

        val summary = BackupManager.importInternal(
            context = context,
            uri = Uri.fromFile(file),
            applySettings = { _, _ -> throw IOException("simulated datastore write failure") },
        ).getOrThrow()

        assertEquals(1, summary.taskCount)
        assertFalse(summary.settingsRestored)
        assertTrue(summary.settingsFailed)
        assertTrue(summary.hasNotices)
        assertEquals("Room已落库", database.taskDao().getAll().single().title)
    }

    @Test
    fun importWhenTimerIsBusy_blocksWithoutModifyingDatabase() = runBlocking {
        database.taskDao().insert(Task(title = "保持不变"))
        val payload = BackupPayload(
            schemaVersion = 2,
            appVersion = "1.2.0",
            createdAt = 1_700_000_000_000L,
            tasks = listOf(Task(id = 99L, title = "不应写入")),
            sessions = emptyList(),
            settings = BackupSettingsSnapshot(),
        )
        val file = newTempFile("timer-busy")
        file.writeText(BackupCodec.encodePayload(payload))

        val result = BackupManager.importInternal(
            context = context,
            uri = Uri.fromFile(file),
            isTimerBusy = { true },
        )

        assertTrue(result.isFailure)
        val tasks = database.taskDao().getAll()
        assertEquals(1, tasks.size)
        assertEquals("保持不变", tasks.first().title)
    }
}
