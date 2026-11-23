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

    override fun apply(payload: SyncPayload) {
        repository.applySync(payload)
        prefs.apply(payload.settings)
    }

    override fun stampLegacy(now: Long) {
        repository.stampLegacy(now)
    }
}
