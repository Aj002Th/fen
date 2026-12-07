package app.fen.update

data class UpdateAsset(
    val name: String,
    val url: String,
    val size: Long,
    val digestSha256: String?,
)

data class UpdateRelease(
    val tag: String,
    val version: String,
    val notes: String,
    val htmlUrl: String,
    val apk: UpdateAsset,
    val sha256FileUrl: String?,
)
