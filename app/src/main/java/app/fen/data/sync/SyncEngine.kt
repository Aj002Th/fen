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

    /** 落库并返回实际写入本机的快照（可能包含同步期间用户新记的账）。 */
    fun apply(payload: SyncPayload): SyncPayload

    /** 精确替换成本机这份，不再合并。用于用户明确选择「改用云端」。 */
    fun replace(payload: SyncPayload)

    fun stampLegacy(now: Long)

    /** 成功同步后清理过期的墓碑和 MCP 历史，避免本地/Sync 文件无限增长。 */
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

/** 检查 WebDAV 目录的结果。 */
data class CloudProbeInfo(
    val hasRemote: Boolean,
    /** 用户填的目录还不存在：可以让他点一下，现场逐级建出来。 */
    val directoryMissing: Boolean = false,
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
    private var retryJob: Job? = null
    private var retryDelayMs = INITIAL_RETRY_MS
    private var pendingOverride: SyncOverride? = null

    /** 本地写入了多少次。用来判断这一轮同步期间用户有没有又记账。 */
    private val localChanges = AtomicLong(0)

    /** 本轮开始时的写入次数。 */
    private var cycleMark = 0L

    /** 本轮实际写入云端时使用的代际号；只在上传成功后推进本机记录。 */
    private var uploadGeneration = 0

    /** 本轮开始时是否要求强制确认；只有这一轮用上了才在成功时清掉标记。 */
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

    /** 手动恢复备份之后调用：下一轮把「含墓碑的缩减」也当作大幅删除来确认。 */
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

    /** 开启前先检查目录：存在、可写、云端有没有账本。 */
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
                // 不在这里替用户建：先让界面问一句，免得拼错的地址被静默建成新目录。
                Writability.MISSING ->
                    return Result.success(CloudProbeInfo(hasRemote = false, directoryMissing = true))
                Writability.WRITABLE, Writability.UNKNOWN -> Unit
            }
            Result.success(CloudProbeInfo(hasRemote = store.stat().exists))
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    /** 用户在「目录不存在」上点了创建：逐级 MKCOL 建出来，再让界面重新检查。 */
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
                // 密码不对就到此为止，什么都不保存，也不上传。
                SyncCrypto.decrypt(existing, key)
            } else {
                salt = SyncCrypto.newSalt()
                iterations = SyncCrypto.DEFAULT_ITERATIONS
                key = SyncCrypto.deriveKey(syncPassword, salt, iterations)
            }

            // 很多网盘的根目录只读（坚果云的 /dav/ 就是）。先问清楚，
            // 否则会「开启成功、第一次同步 404」。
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
            // 不要清 requireShrinkCheck：用户可能刚恢复完旧备份再来开同步。
            if (existing == null) repo.stampLegacy(clock())
            // 先不把 enabled 发布给界面：等第一次同步真正有结果再切。
            // 这样失败时配置弹窗还开着，错误能就地显示、允许改。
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

    /** 用户在大幅删除确认里选了其中一边。等正在跑的同步结束再执行。 */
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

    /** 网络类失败：应用还活着时按 30s → 1m → 2m → 5m 退避重试。 */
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
            // 基准坏了就不能用它判断「少得可疑」，退回完整流程。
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
        // 有的服务器会忽略 If-None-Match，上传前再看一眼，别把另一台刚建的文件盖掉。
        if (store.stat().exists) return fullCycle(store, key, salt, now)
        val uploaded = store.upload(encrypt(payload, key, salt, now), null, createOnly = true)
        return when (uploaded) {
            is UploadResult.Success ->
                success(payload, resolveEtag(store, key, payload, uploaded.etag))
            // 另一台刚好先把文件建出来了：转完整流程，按它的盐和内容来。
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

    /**
     * 跳过「会不会少掉很多」的确认，直接把本机推上去。
     * 如果这期间另一台也写了，先合并再推，免得把对方的并发改动抹掉。
     */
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
                    // 冲突后云端已经变了，必须用新的标记重试。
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
        // 用户选的是「改用云端」：精确替换，不再把本机内容合回去。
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
        // 有的服务器（坚果云）PUT 不返回 ETag。回读一次确认云端就是我们刚传的那份，
        // 再采用它的 ETag；否则留给下一轮合并，避免把别人的版本记成自己的。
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
        // 同步期间用户又记了账：这一笔还没上传，留着脏标记，马上再推一轮。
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

    /** 上传前丢弃过期墓碑，避免同步文件无限增长。 */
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
