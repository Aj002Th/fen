package app.fen.data.sync

data class WebDavConfig(
    val endpoint: String,
    val username: String,
    val password: String = "",
    val allowInsecure: Boolean = false,
)

data class RemoteStat(
    val exists: Boolean,
    val etag: String?,
)

sealed interface UploadResult {
    data class Success(val etag: String?) : UploadResult
    data object Conflict : UploadResult
}

enum class Writability {
    WRITABLE,
    READ_ONLY,

    MISSING,
    UNKNOWN,
}

interface SyncStore {
    suspend fun stat(): RemoteStat

    suspend fun download(): String?

    suspend fun upload(
        text: String,
        ifMatch: String?,
        createOnly: Boolean = false,
    ): UploadResult

    suspend fun checkWritable(): Writability = Writability.UNKNOWN

    suspend fun ensureDirectory(): Boolean = false
}
