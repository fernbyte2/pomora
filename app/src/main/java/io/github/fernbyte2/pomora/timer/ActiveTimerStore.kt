package io.github.fernbyte2.pomora.timer

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import io.github.fernbyte2.pomora.logger.Logger
import kotlinx.coroutines.flow.first
import kotlinx.serialization.json.Json

/**
 * 进行中计时的持久化层接口。
 *
 * 抽接口只为了一件事：让恢复判定与「写盘时机」能在 JVM 单测里跑（内存实现见测试代码）。
 * 生产实现是 [DataStoreActiveTimerStorage]。
 */
interface ActiveTimerStorage {

    /** 读取上次落盘的快照；没有或读不懂时返回 null（绝不抛异常拖垮冷启动）。 */
    suspend fun load(): ActiveTimerSnapshot?

    suspend fun save(snapshot: ActiveTimerSnapshot)

    /** 会话结束后清空快照，回到「没有任何计时」的干净状态。 */
    suspend fun clear()

    /** 上次进程退出时，系统勿扰是否由我们接管。 */
    suspend fun isDndTakenOver(): Boolean

    suspend fun setDndTakenOver(takenOver: Boolean)
}

private val Context.activeTimerDataStore: DataStore<Preferences> by
    preferencesDataStore(name = "active_timer_snapshot")

/**
 * 独立的 `active_timer_snapshot` DataStore 实现。
 *
 * 为什么不并进 `settings`：设置是用户意图（写一次、长期有效），快照是运行时状态
 * （每次状态跃迁都写）。混在同一个文件里，一次快照写入会连带把设置流重新发一遍，
 * 冷启动与设置页都要跟着重算。
 */
class DataStoreActiveTimerStorage(context: Context) : ActiveTimerStorage {

    private val dataStore = context.applicationContext.activeTimerDataStore

    private val snapshotKey = stringPreferencesKey("snapshot_json")
    private val dndTakenOverKey = booleanPreferencesKey("dnd_taken_over")

    private val json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
    }

    override suspend fun load(): ActiveTimerSnapshot? {
        val prefs = runCatching { dataStore.data.first() }.getOrElse {
            Logger.w(TAG, "读取计时快照失败：${it.message}")
            return null
        }
        val raw = prefs[snapshotKey] ?: return null
        val snapshot = runCatching {
            json.decodeFromString(ActiveTimerSnapshot.serializer(), raw)
        }.getOrElse {
            // 损坏的快照直接丢弃：宁可当没恢复过，也不能让冷启动陷进反复崩溃的循环。
            Logger.w(TAG, "计时快照无法解析，已丢弃：${it.message}")
            return null
        }
        if (snapshot.schemaVersion > ActiveTimerSnapshot.CURRENT_SCHEMA_VERSION ||
            snapshot.schemaVersion < 1
        ) {
            Logger.w(TAG, "计时快照版本不受支持（${snapshot.schemaVersion}），已丢弃")
            return null
        }
        return snapshot
    }

    override suspend fun save(snapshot: ActiveTimerSnapshot) {
        val text = json.encodeToString(ActiveTimerSnapshot.serializer(), snapshot)
        runCatching {
            dataStore.edit { it[snapshotKey] = text }
        }.onFailure { Logger.w(TAG, "写入计时快照失败：${it.message}") }
    }

    override suspend fun clear() {
        runCatching {
            dataStore.edit { it.remove(snapshotKey) }
        }.onFailure { Logger.w(TAG, "清除计时快照失败：${it.message}") }
    }

    override suspend fun isDndTakenOver(): Boolean {
        val prefs = runCatching { dataStore.data.first() }.getOrElse { return false }
        return prefs[dndTakenOverKey] ?: false
    }

    override suspend fun setDndTakenOver(takenOver: Boolean) {
        runCatching {
            dataStore.edit { it[dndTakenOverKey] = takenOver }
        }.onFailure { Logger.w(TAG, "写入勿扰接管标记失败：${it.message}") }
    }

    companion object {
        private const val TAG = "TimerStore"
        const val DATA_STORE_NAME = "active_timer_snapshot"
    }
}
