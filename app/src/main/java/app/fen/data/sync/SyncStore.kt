package app.fen.data.sync

/** 用户填的 WebDAV 目录。密码单独放在 Keystore 里，不跟着这个对象落盘。 */
data class WebDavConfig(
    val endpoint: String,
    val username: String,
    val password: String = "",
    val allowInsecure: Boolean = false,
)

/** 云端文件存在不存在，以及服务器给的版本标记。 */
data class RemoteStat(
    val exists: Boolean,
    val etag: String?,
)

sealed interface UploadResult {
    /** 上传成功，并带上服务器返回的新版本标记（没有则为 null）。 */
    data class Success(val etag: String?) : UploadResult
    data object Conflict : UploadResult
}

/** 目录能不能写。UNKNOWN 表示服务器没告诉我们，交给第一次上传去试。 */
enum class Writability {
    WRITABLE,
    READ_ONLY,
    /** 目录不存在。要求用户先建好，避免把账同步到一个拼错的新目录里。 */
    MISSING,
    UNKNOWN,
}

/**
 * 备份源只做三件事：看看云端有没有、下载整份、条件上传。
 * 合并和加密都不知道对方是 WebDAV 还是别的。
 */
interface SyncStore {
    suspend fun stat(): RemoteStat

    /** 没有文件时返回 null。 */
    suspend fun download(): String?

    /**
     * [ifMatch] 非空时要求云端标记仍是它；对不上返回 [UploadResult.Conflict]。
     * [createOnly] 为真时要求云端还没有文件（用于两台手机同时开启同步）。
     */
    suspend fun upload(
        text: String,
        ifMatch: String?,
        createOnly: Boolean = false,
    ): UploadResult

    /** 开启同步前先问一次目录能不能写，避免「开启成功、同步 404」。 */
    suspend fun checkWritable(): Writability = Writability.UNKNOWN
}
