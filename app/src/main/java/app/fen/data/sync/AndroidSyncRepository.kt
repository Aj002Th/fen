package app.fen.data.sync

import app.fen.data.FenRepository

class AndroidSyncRepository(
    private val repository: FenRepository,
    private val prefs: SyncedPrefs,
    private val deviceId: String,
) : SyncRepository {

    override fun snapshot(): SyncPayload =
        repository.syncSnapshot().copy(settings = prefs.snapshot())

    override fun apply(payload: SyncPayload): SyncPayload {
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
