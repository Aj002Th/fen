package app.fen.data.sync

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import java.io.IOException
import java.security.GeneralSecurityException
import java.util.concurrent.atomic.AtomicLong

interface SyncRepository {
    fun snapshot(): SyncPayload

    fun apply(payload: SyncPayload): SyncPayload

    fun replace(payload: SyncPayload)

    fun stampLegacy(now: Long)

    fun prune(now: Long)
}

data class BlockedDeletion(
    val transactions: Int,
    val categories: Int,
)

data class CloudSyncState(
    val enabled: Boolean = false,
    val configured: Boolean = false,
    val syncing: Boolean = false,
    val connecting: Boolean = false,
    val lastSyncAt: Long = 0L,
    val lastMessage: String? = null,
    val error: String? = null,
    val blocked: BlockedDeletion? = null,
)

data class CloudProbeInfo(
    val hasRemote: Boolean,
    val directoryMissing: Boolean = false,
)

enum class SyncOverride {
    UPLOAD_LOCAL,
    USE_REMOTE,
}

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
    private var retryJob: Job? = null
    private var retryDelayMs = INITIAL_RETRY_MS
    private var pendingOverride: SyncOverride? = null

    private val localChanges = AtomicLong(0)

    private var cycleMark = 0L

    // 同一设备的云端代际；只在上传成功后推进，用于识别回滚。
    private var uploadGeneration = 0

    private var cycleShrink = false

    fun onLocalChange() {
        localChanges.incrementAndGet()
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

    fun requireShrinkCheck() {
        local.requireShrinkCheck = true
    }

    fun disable() {
        local.enabled = false
        local.dirty = false
        local.requireShrinkCheck = false
        local.clearConfig()
        local.clearBase()
        local.salt = null
        keys.clear()
        retryJob?.cancel()
        _state.value = current()
    }

    suspend fun probe(
        config: WebDavConfig,
        webDavPassword: String,
    ): Result<CloudProbeInfo> {
        return try {
            val store = storeFactory(config.copy(password = webDavPassword))
            when (store.checkWritable()) {
                Writability.READ_ONLY -> return Result.failure(
                    IllegalArgumentException("这个目录只能读，不能写。请换一个可写的子文件夹。")
                )
                Writability.MISSING ->
                    return Result.success(CloudProbeInfo(hasRemote = false, directoryMissing = true))
                Writability.WRITABLE, Writability.UNKNOWN -> Unit
            }
            Result.success(CloudProbeInfo(hasRemote = store.stat().exists))
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    suspend fun createDirectory(
        config: WebDavConfig,
        webDavPassword: String,
    ): Result<Unit> {
        return try {
            val store = storeFactory(config.copy(password = webDavPassword))
            if (!store.ensureDirectory()) {
                return Result.failure(
                    IllegalArgumentException("这个地址不是目录，没法创建。请填一个以 / 结尾的目录地址。")
                )
            }
            Result.success(Unit)
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    suspend fun enable(
        config: WebDavConfig,
        webDavPassword: String,
        syncPassword: CharArray,
    ): Result<Unit> {
        _state.value = _state.value.copy(connecting = true, error = null)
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
                SyncCrypto.decrypt(existing, key)
            } else {
                salt = SyncCrypto.newSalt()
                iterations = SyncCrypto.DEFAULT_ITERATIONS
                key = SyncCrypto.deriveKey(syncPassword, salt, iterations)
            }

            when (store.checkWritable()) {
                Writability.READ_ONLY -> return Result.failure(
                    IllegalArgumentException("这个目录只能读，不能写。请换一个可写的子文件夹。")
                )
                Writability.MISSING -> return Result.failure(
                    IllegalArgumentException("目录不存在。请先检查目录并创建它。")
                )
                Writability.WRITABLE, Writability.UNKNOWN -> Unit
            }

            local.saveConfig(config)
            keys.saveWebDavPassword(webDavPassword)
            keys.save(key)
            local.salt = salt
            local.iterations = iterations
            local.enabled = true
            if (existing == null) repo.stampLegacy(clock())
            val first = syncNow()
            if (first.error != null) {
                return Result.failure(
                    IllegalStateException("已开启，但第一次同步失败：${first.error}")
                )
            }
            Result.success(Unit)
        } catch (e: GeneralSecurityException) {
            Result.failure(
                IllegalArgumentException(
                    "同步密码不对。如果忘了密码，请换一个空目录重新开启同步"
                )
            )
        } catch (e: Exception) {
            Result.failure(e)
        } finally {
            _state.value = _state.value.copy(connecting = false)
        }
    }

    suspend fun grant(override: SyncOverride): CloudSyncState {
        mutex.lock()
        return try {
            pendingOverride = override
            executeCycle()
        } finally {
            pendingOverride = null
            mutex.unlock()
        }
    }

    suspend fun syncNow(): CloudSyncState {
        if (!mutex.tryLock()) return _state.value
        return try {
            executeCycle()
        } finally {
            mutex.unlock()
        }
    }

    private suspend fun executeCycle(): CloudSyncState {
        _state.value = _state.value.copy(syncing = true, error = null)
        cycleMark = localChanges.get()
        cycleShrink = local.requireShrinkCheck
        uploadGeneration = 0
        var result = _state.value
        var transient = false
        try {
            result = runCycle()
        } catch (e: GeneralSecurityException) {
            result = current(error = "同步密码不对。忘了密码的话，请换一个空目录重新开启同步")
        } catch (e: IOException) {
            transient = true
            result = current(error = "网络连接失败，稍后会自动重试")
        } catch (e: Exception) {
            result = current(error = e.message ?: "同步失败")
        }
        _state.value = result.copy(syncing = false)
        if (transient) {
            scheduleRetry()
        } else {
            retryJob?.cancel()
            if (result.error == null) retryDelayMs = INITIAL_RETRY_MS
        }
        return _state.value
    }

    private fun scheduleRetry() {
        if (!local.enabled) return
        retryJob?.cancel()
        val wait = retryDelayMs
        retryDelayMs = (retryDelayMs * 2).coerceAtMost(MAX_RETRY_MS)
        retryJob = scope.launch {
            delay(wait)
            if (local.enabled) syncNow()
        }
    }

    private suspend fun runCycle(): CloudSyncState {
        if (!local.enabled) return current()
        val config = local.config() ?: return current(error = "还没配置 WebDAV")
        val key = keys.load() ?: return current(error = "同步密钥丢失，请重新开启同步")
        val salt = local.salt ?: return current(error = "同步还没初始化")
        val store = storeFactory(config.copy(password = keys.loadWebDavPassword().orEmpty()))
        val now = clock()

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
            val base = local.base() ?: return fullCycle(store, key, salt, now)
            val payload = uploadSnapshot()
            val finding = SyncMerge.shrink(payload, base, local.requireShrinkCheck)
            if (finding.blocked) return blocked(finding)
            return when (val uploaded = store.upload(encrypt(payload, key, salt, now), stat.etag)) {
                is UploadResult.Success ->
                    success(payload, resolveEtag(store, key, payload, uploaded.etag))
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
        val payload = uploadSnapshot()
        if (payload.isEmpty() && !local.hasCompletedSync) {
            return current(lastMessage = "云端还没有账")
        }
        if (store.stat().exists) return fullCycle(store, key, salt, now)
        val uploaded = store.upload(encrypt(payload, key, salt, now), null, createOnly = true)
        return when (uploaded) {
            is UploadResult.Success ->
                success(payload, resolveEtag(store, key, payload, uploaded.etag))
            UploadResult.Conflict -> fullCycle(store, key, salt, now)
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
                val payload = uploadSnapshot()
                return when (val uploaded = store.upload(encrypt(payload, key, salt, now), null, createOnly = true)) {
                    is UploadResult.Success -> success(payload, uploaded.etag)
                    UploadResult.Conflict -> current(error = "云端一直在变，稍后再试")
                }
            }

            val remoteText = store.download() ?: return@repeat
            val meta = SyncCrypto.readMeta(remoteText)
            if (!meta.salt.contentEquals(salt)) {
                return current(error = "另一台手机先初始化了云端，请关闭同步后重新开启")
            }
            // 同一设备且代际更低，说明云端文件被替换成了旧版本。
            if (local.hasCompletedSync &&
                meta.deviceId == local.deviceId &&
                meta.generation < local.lastGeneration
            ) {
                return current(error = "云端文件比本机旧，可能被回滚；请确认后再同步")
            }
            val remote = SyncCrypto.decrypt(remoteText, key).payload
            val localPayload = repo.snapshot()
            val outcome = SyncMerge.merge(
                localPayload,
                remote,
                now,
                local.requireShrinkCheck,
                tombstoneCutoff = now - SyncMerge.TOMBSTONE_RETENTION_MS,
            )
            if (outcome.shrink.blocked) return blocked(outcome.shrink)

            val applied = repo.apply(outcome.payload)
            val uploaded = store.upload(encrypt(outcome.payload, key, salt, now), stat.etag)
            if (uploaded is UploadResult.Success) {
                val etag = resolveEtag(store, key, outcome.payload, uploaded.etag)
                return success(applied, etag, outcome.payload)
            }
        }
        return current(error = "云端一直在变，稍后再试")
    }

    private suspend fun forceUpload(
        store: SyncStore,
        key: ByteArray,
        salt: ByteArray,
        now: Long,
    ): CloudSyncState {
        repeat(MAX_ATTEMPTS) {
            val stat = store.stat()
            val payload = uploadSnapshot()
            when (val uploaded = store.upload(encrypt(payload, key, salt, now), stat.etag)) {
                is UploadResult.Success ->
                    return success(payload, resolveEtag(store, key, payload, uploaded.etag))
                UploadResult.Conflict -> {
                    val text = store.download() ?: return@repeat
                    val remote = SyncCrypto.decrypt(text, key).payload
                    val merged = SyncMerge.merge(
                        repo.snapshot(),
                        remote,
                        now,
                        tombstoneCutoff = now - SyncMerge.TOMBSTONE_RETENTION_MS,
                    ).payload
                    val applied = repo.apply(merged)
                    val latest = store.stat()
                    val retry = store.upload(encrypt(merged, key, salt, now), latest.etag)
                    if (retry is UploadResult.Success) {
                        return success(
                            applied,
                            resolveEtag(store, key, merged, retry.etag),
                            merged,
                        )
                    }
                }
            }
        }
        return current(error = "云端一直在变，稍后再试")
    }

    private suspend fun useRemote(store: SyncStore, key: ByteArray): CloudSyncState {
        val stat = store.stat()
        val text = store.download() ?: return current(lastMessage = "云端还没有账")
        val remote = SyncCrypto.decrypt(text, key).payload
        local.lastGeneration = maxOf(local.lastGeneration, SyncCrypto.readMeta(text).generation)
        repo.replace(remote)
        return success(remote, stat.etag)
    }

    private suspend fun resolveEtag(
        store: SyncStore,
        key: ByteArray,
        uploaded: SyncPayload,
        reported: String?,
    ): String? {
        if (reported != null) return reported
        return try {
            val etag = store.stat().etag ?: return null
            val text = store.download() ?: return null
            val cloud = SyncCrypto.decrypt(text, key).payload
            if (cloud.copy(syncedAt = 0) == uploaded.copy(syncedAt = 0)) etag else null
        } catch (_: Exception) {
            null
        }
    }

    private fun success(
        applied: SyncPayload,
        etag: String?,
        uploaded: SyncPayload = applied,
    ): CloudSyncState {
        retryJob?.cancel()
        retryDelayMs = INITIAL_RETRY_MS
        local.saveBase(uploaded, etag)
        if (uploadGeneration > 0) {
            local.lastGeneration = maxOf(local.lastGeneration, uploadGeneration)
        }
        runCatching { repo.prune(clock()) }
        if (cycleShrink) local.requireShrinkCheck = false
        local.lastSyncAt = clock()
        val extraLocal = applied.copy(syncedAt = 0) != uploaded.copy(syncedAt = 0)
        val changedDuringSync = localChanges.get() != cycleMark || extraLocal
        local.dirty = changedDuringSync
        if (changedDuringSync) {
            scope.launch {
                delay(RETRY_MS)
                syncNow()
            }
        }
        return current(lastMessage = "已同步", error = null)
    }

    private fun blocked(finding: ShrinkFinding): CloudSyncState = current(
        error = "这次会少掉很多账，先确认",
        blocked = BlockedDeletion(finding.removedTransactions, finding.removedCategories),
    )

    // 上传前丢弃超过保留窗口的墓碑；窗口要长于任何设备离线时间。
    private fun uploadSnapshot(): SyncPayload {
        val cutoff = clock() - SyncMerge.TOMBSTONE_RETENTION_MS
        val payload = repo.snapshot()
        return payload.copy(
            tombstones = payload.tombstones.filter { it.deletedAt >= cutoff },
        )
    }

    private fun encrypt(
        payload: SyncPayload,
        key: ByteArray,
        salt: ByteArray,
        now: Long,
    ): String {
        uploadGeneration = local.lastGeneration + 1
        return SyncCrypto.encrypt(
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
                generation = uploadGeneration,
            ),
        )
    }

    private fun current(
        enabled: Boolean = local.enabled,
        configured: Boolean = local.config() != null,
        lastMessage: String? = _state.value.lastMessage,
        error: String? = null,
        blocked: BlockedDeletion? = null,
        connecting: Boolean = false,
    ): CloudSyncState = CloudSyncState(
        enabled = enabled,
        configured = configured,
        syncing = false,
        connecting = connecting,
        lastSyncAt = local.lastSyncAt,
        lastMessage = lastMessage,
        error = error,
        blocked = blocked,
    )

    private companion object {
        const val DEBOUNCE_MS = 5_000L
        const val RETRY_MS = 1_000L
        const val INITIAL_RETRY_MS = 30_000L
        const val MAX_RETRY_MS = 5 * 60_000L
        const val MAX_ATTEMPTS = 3
    }
}
