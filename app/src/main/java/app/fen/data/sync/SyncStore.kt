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
    data object Success : UploadResult
    data object Conflict : UploadResult
}

/**
 * 备份源只做三件事：看看云端有没有、下载整份、条件上传。
 * 合并和加密都不知道对方是 WebDAV 还是别的。
 */
interface SyncStore {
    suspend fun stat(): RemoteStat

    /** 没有文件时返回 null。 */
    suspend fun download(): String?

    /** [ifMatch] 非空时要求云端标记仍是它；对不上返回 [UploadResult.Conflict]。 */
    suspend fun upload(text: String, ifMatch: String?): UploadResult
}
