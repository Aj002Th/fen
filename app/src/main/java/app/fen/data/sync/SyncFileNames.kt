package app.fen.data.sync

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
