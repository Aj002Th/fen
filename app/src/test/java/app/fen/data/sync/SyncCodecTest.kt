package app.fen.data.sync

import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Test

class SyncCodecTest {

    @Test
    fun roundTripKeepsEverything() {
        val payload = SyncPayload(
            schemaVersion = 1,
            syncedAt = 1000L,
            categories = listOf(
                SyncedCategory(
                    id = "builtin:EXPENSE:food",
                    name = "餐饮",
                    type = "EXPENSE",
                    icon = "food",
                    color = 0xFFF2583E,
                    sortOrder = 0,
                    updatedAt = 10L,
                    updatedBy = "dev-a",
                )
            ),
            transactions = listOf(
                SyncedTx(
                    id = "t1",
                    type = "EXPENSE",
                    amount = 1234L,
                    categoryId = "builtin:EXPENSE:food",
                    note = "午饭",
                    occurredAt = 500L,
                    importBatch = null,
                    updatedAt = 11L,
                    updatedBy = "dev-a",
                )
            ),
            importBatches = listOf(
                SyncedImportBatch(
                    id = "b1",
                    source = "FEN_JSON",
                    label = "a.json",
                    createdAt = 600L,
                    rows = 2,
                    fileHash = "hash",
                    updatedAt = 12L,
                    updatedBy = "dev-a",
                )
            ),
            settings = listOf(SyncedSetting("themeMode", "2", 13L, "dev-a")),
            tombstones = listOf(
                SyncTombstone(SyncEntityType.TRANSACTION, "gone", 14L, "dev-a")
            ),
        )

        assertEquals(payload, SyncCodec.decode(SyncCodec.encode(payload)))
    }

    @Test
    fun newerSchemaIsRejected() {
        val text = SyncCodec.encode(SyncPayload(schemaVersion = 99))
        assertThrows(IllegalArgumentException::class.java) { SyncCodec.decode(text) }
    }

    @Test
    fun emptyPayloadRoundTrips() {
        assertEquals(SyncPayload(schemaVersion = 1), SyncCodec.decode(SyncCodec.encode(SyncPayload())))
    }
}
