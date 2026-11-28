package app.fen.data.sync

import org.junit.Assert.assertEquals
import org.junit.Test

class SyncFileNamesTest {

    @Test
    fun releaseUsesPlainName() {
        assertEquals("fen-sync.json", SyncFileNames.forApplicationId("app.fen"))
    }

    @Test
    fun devBuildsUseTheirOwnFile() {
        assertEquals(
            "fen-sync-dev-feat_cloud_sync.json",
            SyncFileNames.forApplicationId("app.fen.dev.feat_cloud_sync"),
        )
        assertEquals(
            "fen-sync-dev-feat_other.json",
            SyncFileNames.forApplicationId("app.fen.dev.feat_other"),
        )
    }
}
