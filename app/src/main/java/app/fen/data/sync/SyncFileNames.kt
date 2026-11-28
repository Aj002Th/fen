package app.fen.data.sync

/**
 * 同步文件名。
 *
 * 正式版用 `fen-sync.json`；开发版带上包名里的分支后缀，
 * 这样即使和正式版填了同一个目录，也不会互相覆盖或抢同一份文件。
 */
object SyncFileNames {

    private const val DEV_PREFIX = "app.fen.dev."

    fun forApplicationId(applicationId: String): String {
        val suffix = applicationId.substringAfter(DEV_PREFIX, "").trim()
        return if (suffix.isEmpty()) {
            "fen-sync.json"
        } else {
            "fen-sync-dev-$suffix.json"
        }
    }
}
