package app.fen.data.sync

import android.content.Context
import android.os.Build
import androidx.core.content.edit
import java.io.File
import java.util.Base64
import java.util.UUID

/**
 * 引擎需要的本机状态。做成接口，合并与同步过程可以脱离 Android 单测。
 */
interface SyncStateStore {
    val deviceId: String
    val deviceName: String
    var enabled: Boolean
    var dirty: Boolean
    var lastEtag: String?
    var hasCompletedSync: Boolean
    var lastSyncAt: Long
    var salt: ByteArray?
    var iterations: Int
    /** 本机写入云端文件的单调代际；用来识别同一台设备的云端回滚。 */
    var lastGeneration: Int
    /** 手动恢复备份后置位：下一次同步要按「含墓碑的缩减」重新确认，防止静默缩小云端。 */
    var requireShrinkCheck: Boolean
    fun base(): SyncPayload?
    fun saveBase(payload: SyncPayload, etag: String?)
    fun clearBase()
    fun config(): WebDavConfig?
    fun saveConfig(config: WebDavConfig)
    fun clearConfig()
}

/**
 * 本机的同步状态：开关、WebDAV 地址、设备身份、云端版本标记、基准快照。
 * 密码和密钥不在这里，见 [SyncSecrets]。
 */
class SyncLocalState(context: Context) : SyncStateStore {

    private val sp = context.getSharedPreferences("fen_sync", Context.MODE_PRIVATE)
    private val baseFile = File(context.filesDir, "fen_sync_base.json")

    override val deviceId: String = sp.getString(KEY_DEVICE_ID, null)
        ?: UUID.randomUUID().toString().also { sp.edit { putString(KEY_DEVICE_ID, it) } }

    override val deviceName: String = buildString {
        val maker = Build.MANUFACTURER.orEmpty().trim()
        val model = Build.MODEL.orEmpty().trim()
        if (maker.isNotEmpty() && model.isNotEmpty() && !model.startsWith(maker, ignoreCase = true)) {
            append(maker).append(' ')
        }
        if (model.isNotEmpty()) append(model) else append(Build.DEVICE.orEmpty().ifEmpty { "Android" })
    }.trim()

    override var enabled: Boolean
        get() = sp.getBoolean(KEY_ENABLED, false)
        set(value) = sp.edit { putBoolean(KEY_ENABLED, value) }

    override var dirty: Boolean
        get() = sp.getBoolean(KEY_DIRTY, false)
        set(value) = sp.edit { putBoolean(KEY_DIRTY, value) }

    override var lastEtag: String?
        get() = sp.getString(KEY_LAST_ETAG, null)
        set(value) = sp.edit { putString(KEY_LAST_ETAG, value) }

    override var hasCompletedSync: Boolean
        get() = sp.getBoolean(KEY_COMPLETED, false)
        set(value) = sp.edit { putBoolean(KEY_COMPLETED, value) }

    override var lastSyncAt: Long
        get() = sp.getLong(KEY_LAST_SYNC_AT, 0L)
        set(value) = sp.edit { putLong(KEY_LAST_SYNC_AT, value) }

    override var salt: ByteArray?
        get() = sp.getString(KEY_SALT, null)?.let {
            runCatching { Base64.getDecoder().decode(it) }.getOrNull()
        }
        set(value) = sp.edit {
            putString(KEY_SALT, value?.let { Base64.getEncoder().encodeToString(it) })
        }

    override var iterations: Int
        get() = sp.getInt(KEY_ITERATIONS, SyncCrypto.DEFAULT_ITERATIONS)
        set(value) = sp.edit { putInt(KEY_ITERATIONS, value) }

    override var lastGeneration: Int
        get() = sp.getInt(KEY_GENERATION, 0)
        set(value) = sp.edit { putInt(KEY_GENERATION, value) }

    override var requireShrinkCheck: Boolean
        get() = sp.getBoolean(KEY_REQUIRE_SHRINK, false)
        set(value) = sp.edit { putBoolean(KEY_REQUIRE_SHRINK, value) }

    override fun base(): SyncPayload? {
        if (!baseFile.isFile) return null
        return runCatching { SyncCodec.decode(baseFile.readText()) }.getOrNull()
    }

    override fun saveBase(payload: SyncPayload, etag: String?) {
        // 先写临时文件再改名，避免进程被杀时留下半截 JSON。
        val tmp = File(baseFile.parentFile, baseFile.name + ".tmp")
        tmp.writeText(SyncCodec.encode(payload))
        if (!tmp.renameTo(baseFile)) {
            baseFile.delete()
            check(tmp.renameTo(baseFile)) { "无法写入同步基准" }
        }
        lastEtag = etag
        hasCompletedSync = true
    }

    override fun clearBase() {
        baseFile.delete()
        File(baseFile.parentFile, baseFile.name + ".tmp").delete()
        lastEtag = null
        hasCompletedSync = false
    }

    override fun config(): WebDavConfig? {
        val endpoint = sp.getString(KEY_ENDPOINT, null)?.trim().orEmpty()
        if (endpoint.isEmpty()) return null
        return WebDavConfig(
            endpoint = endpoint,
            username = sp.getString(KEY_USERNAME, "").orEmpty(),
            allowInsecure = sp.getBoolean(KEY_ALLOW_INSECURE, false),
        )
    }

    override fun saveConfig(config: WebDavConfig) {
        sp.edit {
            putString(KEY_ENDPOINT, config.endpoint.trim())
            putString(KEY_USERNAME, config.username)
            putBoolean(KEY_ALLOW_INSECURE, config.allowInsecure)
        }
    }

    override fun clearConfig() {
        sp.edit {
            remove(KEY_ENDPOINT)
            remove(KEY_USERNAME)
            remove(KEY_ALLOW_INSECURE)
        }
    }

    private companion object {
        const val KEY_DEVICE_ID = "device_id"
        const val KEY_ENABLED = "enabled"
        const val KEY_DIRTY = "dirty"
        const val KEY_LAST_ETAG = "last_etag"
        const val KEY_COMPLETED = "completed"
        const val KEY_LAST_SYNC_AT = "last_sync_at"
        const val KEY_SALT = "salt"
        const val KEY_ITERATIONS = "iterations"
        const val KEY_GENERATION = "generation"
        const val KEY_REQUIRE_SHRINK = "require_shrink"
        const val KEY_ENDPOINT = "endpoint"
        const val KEY_USERNAME = "username"
        const val KEY_ALLOW_INSECURE = "allow_insecure"
    }
}
