package app.fen.data.sync

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import java.security.GeneralSecurityException

interface SyncRepository {
    fun snapshot(): SyncPayload
    fun apply(payload: SyncPayload)
    fun stampLegacy(now: Long)
}

data class BlockedDeletion(
    val transactions: Int,
    val categories: Int,
)

data class CloudSyncState(
    val enabled: Boolean = false,
    val configured: Boolean = false,
    val syncing: Boolean = false,
    val lastSyncAt: Long = 0L,
    val lastMessage: String? = null,
    val error: String? = null,
    val blocked: BlockedDeletion? = null,
)

enum class SyncOverride {
    UPLOAD_LOCAL,
    USE_REMOTE,
}

/**
 * 一次同步：先看云端版本标记，没变就只推本地；变了就下载、按条合并、整份推上去。
 *
 * 什么时候会少掉一大截，先停下来等用户确认，不直接覆盖云端。
 */
class SyncEngine(
    private val repo: SyncRepository,
    private val local: SyncStateStore,
    private val keys: SyncKeyStore,
    private val storeFactory: (WebDavConfig) -> SyncStore,
    private val appVersion: String,
    private val scope: CoroutineScope,
    private val clock: () -> Long = System::currentTimeMillis,
) {

    private val mutex = Mutex()

    private val _state = MutableStateFlow(
        CloudSyncState(
            enabled = local.enabled,
            configured = local.config() != null,
            lastSyncAt = local.lastSyncAt,
        )
    )
    val state: StateFlow<CloudSyncState> = _state.asStateFlow()

    private var debounceJob: Job? = null
    private var pendingOverride: SyncOverride? = null

    fun onLocalChange() {
        local.dirty = true
        if (!local.enabled) return
        debounceJob?.cancel()
        debounceJob = scope.launch {
            delay(DEBOUNCE_MS)
            syncNow()
        }
    }

    fun onForeground() {
        if (!local.enabled) return
        scope.launch { syncNow() }
    }

    fun disable() {
        local.enabled = false
        local.dirty = false
        local.clearConfig()
        local.clearBase()
        local.salt = null
        keys.clear()
        _state.value = current(blocked = null)
    }

    suspend fun enable(
        config: WebDavConfig,
        webDavPassword: String,
        syncPassword: CharArray,
    ): Result<Unit> {
        return try {
            val store = storeFactory(config.copy(password = webDavPassword))
            val existing = store.download()
            val salt: ByteArray
            val key: ByteArray
            val iterations: Int
            if (existing != null) {
                val meta = SyncCrypto.readMeta(existing)
                salt = meta.salt
                iterations = meta.iterations
                key = SyncCrypto.deriveKey(syncPassword, salt, iterations)
                // 密码不对就到此为止，什么都不保存，也不上传。
                SyncCrypto.decrypt(existing, key)
            } else {
                salt = SyncCrypto.newSalt()
                iterations = SyncCrypto.DEFAULT_ITERATIONS
                key = SyncCrypto.deriveKey(syncPassword, salt, iterations)
            }

            local.saveConfig(config)
            keys.saveWebDavPassword(webDavPassword)
            keys.save(key)
            local.salt = salt
            local.iterations = iterations
            local.enabled = true
            repo.stampLegacy(clock())
            _state.value = current(enabled = true, configured = true)
            syncNow()
            Result.success(Unit)
        } catch (e: GeneralSecurityException) {
            Result.failure(IllegalArgumentException("同步密码不对"))
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    /** 用户在大幅删除确认里选了其中一边。 */
    suspend fun grant(override: SyncOverride): CloudSyncState {
        pendingOverride = override
        return try {
            syncNow()
        } finally {
            pendingOverride = null
        }
    }

    suspend fun syncNow(): CloudSyncState {
        if (!mutex.tryLock()) return _state.value
        _state.value = _state.value.copy(syncing = true, error = null)
        var result = _state.value
        try {
            result = runCycle()
        } catch (e: GeneralSecurityException) {
            result = current(error = "同步密码不对")
        } catch (e: Exception) {
            result = current(error = e.message ?: "同步失败")
        } finally {
            _state.value = result.copy(syncing = false)
            mutex.unlock()
        }
        return _state.value
    }

    private suspend fun runCycle(): CloudSyncState {
        if (!local.enabled) return current()
        val config = local.config() ?: return current(error = "还没配置 WebDAV")
        val key = keys.load() ?: return current(error = "同步密钥丢失，请重新开启同步")
        val salt = local.salt ?: return current(error = "同步还没初始化")
        val store = storeFactory(config.copy(password = keys.loadWebDavPassword().orEmpty()))
        val now = clock()

        // 用户已经确认过要覆盖云端：只上传本机这一份，不再下载合并。
        if (pendingOverride == SyncOverride.UPLOAD_LOCAL) {
            return forceUpload(store, key, salt, now)
        }
        if (pendingOverride == SyncOverride.USE_REMOTE) {
            return useRemote(store, key)
        }

        val stat = store.stat()
        if (!stat.exists) return uploadFresh(store, key, salt, now)

        if (stat.etag != null && stat.etag == local.lastEtag && local.hasCompletedSync) {
            if (!local.dirty) return current(lastMessage = "已是最新")
            val payload = repo.snapshot()
            val base = local.base()
            if (base != null) {
                val finding = SyncMerge.shrink(payload, base)
                if (finding.blocked) return blocked(finding)
            }
            val uploaded = store.upload(encrypt(payload, key, salt, now), stat.etag)
            return when (uploaded) {
                UploadResult.Success -> success(payload, store.stat().etag)
                UploadResult.Conflict -> fullCycle(store, key, salt, now)
            }
        }

        return fullCycle(store, key, salt, now)
    }

    private suspend fun uploadFresh(
        store: SyncStore,
        key: ByteArray,
        salt: ByteArray,
        now: Long,
    ): CloudSyncState {
        val payload = repo.snapshot()
        if (payload.isEmpty() && !local.hasCompletedSync) {
            return current(lastMessage = "云端还没有账")
        }
        val uploaded = store.upload(encrypt(payload, key, salt, now), null)
        return when (uploaded) {
            UploadResult.Success -> success(payload, store.stat().etag)
            UploadResult.Conflict -> current(error = "云端一直在变，稍后再试")
        }
    }

    private suspend fun fullCycle(
        store: SyncStore,
        key: ByteArray,
        salt: ByteArray,
        now: Long,
    ): CloudSyncState {
        repeat(MAX_ATTEMPTS) {
            val stat = store.stat()
            if (!stat.exists) {
                val payload = repo.snapshot()
                return when (store.upload(encrypt(payload, key, salt, now), null)) {
                    UploadResult.Success -> success(payload, store.stat().etag)
                    UploadResult.Conflict -> current(error = "云端一直在变，稍后再试")
                }
            }

            val remoteText = store.download()
                ?: return current(error = "云端一直在变，稍后再试")
            val remote = SyncCrypto.decrypt(remoteText, key).payload
            val localPayload = repo.snapshot()
            val outcome = SyncMerge.merge(localPayload, remote, now)
            if (outcome.shrink.blocked) {
                return blocked(outcome.shrink)
            }

            repo.apply(outcome.payload)
            val uploaded = store.upload(encrypt(outcome.payload, key, salt, now), stat.etag)
            if (uploaded == UploadResult.Success) {
                return success(outcome.payload, store.stat().etag)
            }
        }
        return current(error = "云端一直在变，稍后再试")
    }

    /** 跳过合并，直接把本机的整份快照推上去。冲突就重读标记再推，最多三次。 */
    private suspend fun forceUpload(
        store: SyncStore,
        key: ByteArray,
        salt: ByteArray,
        now: Long,
    ): CloudSyncState {
        repeat(MAX_ATTEMPTS) {
            val stat = store.stat()
            val payload = repo.snapshot()
            val uploaded = store.upload(encrypt(payload, key, salt, now), stat.etag)
            if (uploaded == UploadResult.Success) {
                return success(payload, store.stat().etag)
            }
        }
        return current(error = "云端一直在变，稍后再试")
    }

    private suspend fun useRemote(store: SyncStore, key: ByteArray): CloudSyncState {
        val text = store.download() ?: return current(lastMessage = "云端还没有账")
        val remote = SyncCrypto.decrypt(text, key).payload
        repo.apply(remote)
        return success(remote, store.stat().etag)
    }

    private fun success(payload: SyncPayload, etag: String?): CloudSyncState {
        local.saveBase(payload, etag)
        local.dirty = false
        local.lastSyncAt = clock()
        return current(lastMessage = "已同步", error = null)
    }

    private fun blocked(finding: ShrinkFinding): CloudSyncState = current(
        error = "这次会少掉很多账，先确认",
        blocked = BlockedDeletion(finding.removedTransactions, finding.removedCategories),
    )

    private fun encrypt(
        payload: SyncPayload,
        key: ByteArray,
        salt: ByteArray,
        now: Long,
    ): String = SyncCrypto.encrypt(
        payload = payload,
        key = key,
        meta = SyncMetaInput(
            schema = SyncCodec.CURRENT_SCHEMA,
            updatedAt = now,
            deviceId = local.deviceId,
            deviceName = local.deviceName,
            appVersion = appVersion,
            salt = salt,
            iterations = local.iterations,
        ),
    )

    private fun current(
        enabled: Boolean = local.enabled,
        configured: Boolean = local.config() != null,
        lastMessage: String? = _state.value.lastMessage,
        error: String? = null,
        blocked: BlockedDeletion? = _state.value.blocked,
    ): CloudSyncState = CloudSyncState(
        enabled = enabled,
        configured = configured,
        syncing = false,
        lastSyncAt = local.lastSyncAt,
        lastMessage = lastMessage,
        error = error,
        blocked = blocked,
    )

    private companion object {
        const val DEBOUNCE_MS = 5_000L
        const val MAX_ATTEMPTS = 3
    }
}
