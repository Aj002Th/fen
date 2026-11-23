package app.fen

import android.app.Application
import app.fen.data.AppPrefs
import app.fen.data.FenDb
import app.fen.data.FenRepository
import app.fen.data.sync.AndroidSyncRepository
import app.fen.data.sync.SyncEngine
import app.fen.data.sync.SyncLocalState
import app.fen.data.sync.SyncSecrets
import app.fen.data.sync.SyncedPrefs
import app.fen.data.sync.WebDavSyncStore
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob

class FenApp : Application() {

    lateinit var repository: FenRepository
        private set

    lateinit var prefs: AppPrefs
        private set

    lateinit var syncLocal: SyncLocalState
        private set

    lateinit var syncedPrefs: SyncedPrefs
        private set

    lateinit var syncEngine: SyncEngine
        private set

    override fun onCreate() {
        super.onCreate()
        prefs = AppPrefs(this)
        syncLocal = SyncLocalState(this)
        syncedPrefs = SyncedPrefs(this, prefs).also { it.deviceId = syncLocal.deviceId }
        repository = FenRepository(
            db = FenDb(this, syncLocal.deviceId),
            onLocalChange = { if (::syncEngine.isInitialized) syncEngine.onLocalChange() },
        )
        syncEngine = SyncEngine(
            repo = AndroidSyncRepository(repository, syncedPrefs, syncLocal.deviceId),
            local = syncLocal,
            keys = SyncSecrets(this),
            storeFactory = { WebDavSyncStore(it) },
            appVersion = BuildConfig.VERSION_NAME,
            scope = CoroutineScope(SupervisorJob() + Dispatchers.IO),
        )
        if (syncLocal.enabled) {
            repository.stampLegacy(System.currentTimeMillis())
        }
    }
}
