package app.fen.data.sync

import app.fen.data.FenRepository

/**
 * 把同步过程要的「整份快照」接到数据库和长期设置上。
 * 合并与加密不知道 SQLite 和 SharedPreferences 的存在。
 */
class AndroidSyncRepository(
    private val repository: FenRepository,
    private val prefs: SyncedPrefs,
    private val deviceId: String,
) : SyncRepository {

    override fun snapshot(): SyncPayload =
        repository.syncSnapshot().copy(settings = prefs.snapshot())

    override fun apply(payload: SyncPayload): SyncPayload {
        // 同步期间用户可能又记了一笔。落库前把「当前本机」和合并结果再合一次，
        // 否则 applySync 的整表替换会把那一笔抹掉。这一步在写锁内完成。
        val merged = repository.applySync(payload) { currentLedger ->
            val current = currentLedger.copy(settings = prefs.snapshot())
            SyncMerge.merge(current, payload, System.currentTimeMillis()).payload
        }
        prefs.apply(merged.settings)
        return merged
    }

    override fun replace(payload: SyncPayload) {
        repository.replaceSync(payload)
        prefs.apply(payload.settings)
    }

    override fun stampLegacy(now: Long) {
        repository.stampLegacy(now)
    }

    override fun prune(now: Long) {
        repository.pruneHistory(now)
    }
}
