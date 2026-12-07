package app.fen.data.sync

import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SyncEngineTest {

    private val salt = ByteArray(32) { 1 }
    private val key = SyncCrypto.deriveKey("pw".toCharArray(), salt, iterations = 1000)

    private fun tx(id: String) = SyncedTx(
        id = id,
        type = "EXPENSE",
        amount = 100,
        categoryId = null,
        note = "",
        occurredAt = 0,
        importBatch = null,
        updatedAt = 1,
        updatedBy = "a",
    )

    private fun remoteFile(payload: SyncPayload, withKey: ByteArray = key): String =
        SyncCrypto.encrypt(
            payload,
            withKey,
            SyncMetaInput(1, 0, "other", "Other", "1.0", salt, 1000),
        )

    private fun engine(
        repo: SyncRepository,
        state: SyncStateStore,
        store: SyncStore,
        scope: kotlinx.coroutines.CoroutineScope,
    ) = SyncEngine(
        repo = repo,
        local = state,
        keys = FakeKeys(key),
        storeFactory = { store },
        appVersion = "1.0",
        scope = scope,
        clock = { 1000L },
    )

    @Test
    fun probeReportsMissingDirectoryForUserToCreate() = runBlocking {
        val repo = FakeRepo(SyncPayload())
        val state = FakeState()
        val store = FakeStore(file = null, etag = null).apply {
            writability = Writability.MISSING
        }

        val info = engine(repo, state, store, this).probe(config(), "p").getOrThrow()

        assertTrue(info.directoryMissing)
        assertFalse(info.hasRemote)
    }

    @Test
    fun probeReportsReadyDirectory() = runBlocking {
        val repo = FakeRepo(SyncPayload())
        val state = FakeState()
        val store = FakeStore(file = "x", etag = "e1").apply {
            writability = Writability.WRITABLE
        }

        val info = engine(repo, state, store, this).probe(config(), "p").getOrThrow()

        assertFalse(info.directoryMissing)
        assertTrue(info.hasRemote)
    }

    @Test
    fun createDirectoryAsksStoreToCreate() = runBlocking {
        val repo = FakeRepo(SyncPayload())
        val state = FakeState()
        val store = FakeStore(file = null, etag = null)

        engine(repo, state, store, this).createDirectory(config(), "p").getOrThrow()

        assertEquals(1, store.ensured)
    }

    private fun config() = WebDavConfig(
        endpoint = "https://dav.example.com/fen/",
        username = "u",
    )

    @Test
    fun cleanAndSameEtagDoesNothing() = runBlocking {
        val repo = FakeRepo(SyncPayload())
        val state = FakeState().apply {
            this.salt = this@SyncEngineTest.salt
            lastEtag = "e1"
            hasCompletedSync = true
        }
        val store = FakeStore(file = "x", etag = "e1")
        engine(repo, state, store, this).syncNow()

        assertEquals(0, store.downloads)
        assertEquals(0, store.uploads)
    }

    @Test
    fun dirtyAndSameEtagUploadsWithoutDownload() = runBlocking {
        val repo = FakeRepo(SyncPayload(transactions = listOf(tx("t"))))
        val state = FakeState().apply {
            this.salt = this@SyncEngineTest.salt
            saveBase(SyncPayload(), "e1")
            dirty = true
        }
        val store = FakeStore(file = "x", etag = "e1")
        engine(repo, state, store, this).syncNow()

        assertEquals(0, store.downloads)
        assertEquals(1, store.uploads)
        assertFalse(state.dirty)
    }

    @Test
    fun missingBaseFallsBackToFullCycle() = runBlocking {
        val repo = FakeRepo(SyncPayload(transactions = listOf(tx("local"))))
        val state = FakeState().apply {
            this.salt = this@SyncEngineTest.salt
            lastEtag = "e1"
            hasCompletedSync = true
            dirty = true
        }
        val store = FakeStore(file = remoteFile(SyncPayload()), etag = "e1")
        engine(repo, state, store, this).syncNow()

        assertEquals(1, store.downloads)
        assertEquals(1, store.uploads)
    }

    @Test
    fun changedEtagDownloadsMergesAndUploads() = runBlocking {
        val repo = FakeRepo(SyncPayload(transactions = listOf(tx("local"))))
        val remote = SyncPayload(transactions = listOf(tx("remote")))
        val state = FakeState().apply {
            this.salt = this@SyncEngineTest.salt
            lastEtag = "e1"
            hasCompletedSync = true
            dirty = true
        }
        val store = FakeStore(file = remoteFile(remote), etag = "e2")
        engine(repo, state, store, this).syncNow()

        assertEquals(1, store.downloads)
        assertEquals(1, store.uploads)
        assertEquals(
            setOf("local", "remote"),
            repo.payload.transactions.map { it.id }.toSet(),
        )
        assertFalse(state.dirty)
    }

    @Test
    fun conflictRetriesAndSucceeds() = runBlocking {
        val repo = FakeRepo(SyncPayload(transactions = listOf(tx("local"))))
        val remote = SyncPayload(transactions = listOf(tx("remote")))
        val state = FakeState().apply {
            this.salt = this@SyncEngineTest.salt
            lastEtag = "e1"
            hasCompletedSync = true
            dirty = true
        }
        val store = FakeStore(file = remoteFile(remote), etag = "e2").apply {
            conflictsLeft = 1
        }
        engine(repo, state, store, this).syncNow()

        assertEquals(2, store.uploads)
        assertFalse(state.dirty)
    }

    @Test
    fun wrongPasswordDoesNotUpload() = runBlocking {
        val repo = FakeRepo(SyncPayload())
        val remote = SyncPayload(transactions = listOf(tx("remote")))
        val otherKey = SyncCrypto.deriveKey("other".toCharArray(), salt, 1000)
        val state = FakeState().apply {
            this.salt = this@SyncEngineTest.salt
            lastEtag = "e1"
            hasCompletedSync = true
            dirty = true
        }
        val store = FakeStore(file = remoteFile(remote, otherKey), etag = "e2")
        val result = engine(repo, state, store, this).syncNow()

        assertNotNull(result.error)
        assertEquals(0, store.uploads)
    }

    @Test
    fun emptyRemoteAndEmptyLocalDoesNotUpload() = runBlocking {
        val repo = FakeRepo(SyncPayload())
        val state = FakeState().apply {
            this.salt = this@SyncEngineTest.salt
            dirty = true
        }
        val store = FakeStore(file = null, etag = null)
        engine(repo, state, store, this).syncNow()

        assertEquals(0, store.uploads)
    }

    @Test
    fun emptyLocalAgainstNonEmptyBaseBlocksInsteadOfUploading() = runBlocking {
        val base = SyncPayload(transactions = (1..10).map { tx("t$it") })
        val repo = FakeRepo(SyncPayload())
        val state = FakeState().apply {
            this.salt = this@SyncEngineTest.salt
            saveBase(base, "e1")
            dirty = true
        }
        val store = FakeStore(file = "x", etag = "e1")
        val result = engine(repo, state, store, this).syncNow()

        assertNotNull(result.blocked)
        assertEquals(0, store.uploads)
    }

    @Test
    fun userCanForceUploadAfterBlock() = runBlocking {
        val base = SyncPayload(transactions = (1..10).map { tx("t$it") })
        val repo = FakeRepo(SyncPayload())
        val state = FakeState().apply {
            this.salt = this@SyncEngineTest.salt
            saveBase(base, "e1")
            dirty = true
        }
        val store = FakeStore(file = "x", etag = "e1")
        engine(repo, state, store, this).grant(SyncOverride.UPLOAD_LOCAL)

        assertEquals(1, store.uploads)
        assertFalse(state.dirty)
        // 用户选的是「仍要上传」：云端应当变成空的本地账本，不能被合并填回来。
        val uploaded = SyncCrypto.decrypt(store.file!!, key).payload
        assertTrue(uploaded.transactions.isEmpty())
        assertNull(repo.applied)
    }

    @Test
    fun forceUploadOnConflictMergesInsteadOfOverwritingRacer() = runBlocking {
        val base = SyncPayload(transactions = (1..10).map { tx("t$it") })
        val remote = SyncPayload(transactions = (1..10).map { tx("t$it") })
        val repo = FakeRepo(SyncPayload())
        val state = FakeState().apply {
            this.salt = this@SyncEngineTest.salt
            saveBase(base, "e1")
            dirty = true
        }
        val store = FakeStore(file = remoteFile(remote), etag = "e1").apply {
            conflictsLeft = 1
        }
        engine(repo, state, store, this).grant(SyncOverride.UPLOAD_LOCAL)

        val uploaded = SyncCrypto.decrypt(store.file!!, key).payload
        assertEquals(10, uploaded.transactions.size)
    }

    @Test
    fun useRemoteReplacesLocalExactly() = runBlocking {
        val repo = FakeRepo(SyncPayload(transactions = listOf(tx("local"))))
        val remote = SyncPayload(transactions = listOf(tx("remote")))
        val state = FakeState().apply {
            this.salt = this@SyncEngineTest.salt
            dirty = true
        }
        val store = FakeStore(file = remoteFile(remote), etag = "e2")
        engine(repo, state, store, this).grant(SyncOverride.USE_REMOTE)

        assertEquals(setOf("remote"), repo.payload.transactions.map { it.id }.toSet())
        assertEquals(0, store.uploads)
    }

    @Test
    fun restoreShrinkFlagSurvivesBlockedSync() = runBlocking {
        val base = SyncPayload(transactions = (1..10).map { tx("t$it") })
        val repo = FakeRepo(SyncPayload())
        val state = FakeState().apply {
            this.salt = this@SyncEngineTest.salt
            saveBase(base, "e1")
            dirty = true
            requireShrinkCheck = true
        }
        val store = FakeStore(file = "x", etag = "e1")
        val result = engine(repo, state, store, this).syncNow()

        assertNotNull(result.blocked)
        assertTrue(state.requireShrinkCheck)
    }

    @Test
    fun uploadWithoutResponseEtagResolvesItSafely() = runBlocking {
        val repo = FakeRepo(SyncPayload(transactions = listOf(tx("t"))))
        val state = FakeState().apply {
            this.salt = this@SyncEngineTest.salt
            dirty = true
        }
        val store = FakeStore(file = null, etag = null).apply {
            returnNoEtag = true
        }
        engine(repo, state, store, this).syncNow()

        assertEquals(1, store.uploads)
        assertEquals("etag-1", state.lastEtag)
        assertFalse(state.dirty)
    }

    private class FakeRepo(var payload: SyncPayload) : SyncRepository {
        var applied: SyncPayload? = null
        override fun snapshot(): SyncPayload = payload
        override fun apply(payload: SyncPayload): SyncPayload {
            applied = payload
            this.payload = payload
            return payload
        }

        override fun replace(payload: SyncPayload) {
            applied = payload
            this.payload = payload
        }

        override fun stampLegacy(now: Long) = Unit

        override fun prune(now: Long) = Unit
    }

    private class FakeState : SyncStateStore {
        private var cfg: WebDavConfig? = WebDavConfig("https://dav.example/fen", "u", "p")
        override val deviceId = "test-device"
        override val deviceName = "Test"
        override var enabled = true
        override var dirty = false
        override var lastEtag: String? = null
        override var hasCompletedSync = false
        override var lastSyncAt = 0L
        override var salt: ByteArray? = null
        override var iterations = 1000
        override var lastGeneration = 0
        override var requireShrinkCheck = false
        private var basePayload: SyncPayload? = null

        override fun base(): SyncPayload? = basePayload
        override fun saveBase(payload: SyncPayload, etag: String?) {
            basePayload = payload
            lastEtag = etag
            hasCompletedSync = true
        }

        override fun clearBase() {
            basePayload = null
            lastEtag = null
            hasCompletedSync = false
        }

        override fun config(): WebDavConfig? = cfg
        override fun saveConfig(config: WebDavConfig) {
            cfg = config
        }

        override fun clearConfig() {
            cfg = null
        }
    }

    private class FakeKeys(private val key: ByteArray?) : SyncKeyStore {
        override fun hasKey() = key != null
        override fun load(): ByteArray? = key
        override fun save(key: ByteArray) = Unit
        override fun clear() = Unit
        override fun loadWebDavPassword(): String = "p"
        override fun saveWebDavPassword(password: String) = Unit
        override fun clearWebDavPassword() = Unit
    }

    private class FakeStore(var file: String?, var etag: String?) : SyncStore {
        var uploads = 0
        var downloads = 0
        var conflictsLeft = 0
        var returnNoEtag = false
        var writability = Writability.UNKNOWN
        var ensured = 0

        override suspend fun stat(): RemoteStat = RemoteStat(file != null, etag)

        override suspend fun checkWritable(): Writability = writability

        override suspend fun ensureDirectory(): Boolean {
            ensured++
            writability = Writability.WRITABLE
            return true
        }

        override suspend fun download(): String? {
            downloads++
            return file
        }

        override suspend fun upload(
            text: String,
            ifMatch: String?,
            createOnly: Boolean,
        ): UploadResult {
            uploads++
            if (createOnly && file != null) return UploadResult.Conflict
            if (conflictsLeft > 0) {
                conflictsLeft--
                etag = "etag-conflict-$uploads"
                return UploadResult.Conflict
            }
            file = text
            etag = "etag-$uploads"
            return UploadResult.Success(if (returnNoEtag) null else etag)
        }
    }
}
