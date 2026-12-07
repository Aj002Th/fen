package app.fen.data.sync

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SyncMergeTest {

    private fun tx(
        id: String,
        amount: Long = 100,
        note: String = "",
        at: Long,
        dev: String = "a",
    ) = SyncedTx(
        id = id,
        type = "EXPENSE",
        amount = amount,
        categoryId = null,
        note = note,
        occurredAt = 0L,
        importBatch = null,
        updatedAt = at,
        updatedBy = dev,
    )

    @Test
    fun additionsFromBothSidesSurvive() {
        val local = SyncPayload(transactions = listOf(tx("a1", at = 10)))
        val remote = SyncPayload(transactions = listOf(tx("b1", at = 20)))
        val merged = SyncMerge.merge(local, remote, now = 100).payload
        assertEquals(setOf("a1", "b1"), merged.transactions.map { it.id }.toSet())
    }

    @Test
    fun laterEditReplacesWholeRecord() {
        val local = SyncPayload(transactions = listOf(tx("t", amount = 200, note = "a", at = 10)))
        val remote = SyncPayload(transactions = listOf(tx("t", amount = 100, note = "b", at = 20)))
        val only = SyncMerge.merge(local, remote, now = 100).payload.transactions.single()
        assertEquals(100L, only.amount)
        assertEquals("b", only.note)
    }

    @Test
    fun laterDeleteWins() {
        val local = SyncPayload(
            tombstones = listOf(SyncTombstone(SyncEntityType.TRANSACTION, "t", 30, "a"))
        )
        val remote = SyncPayload(transactions = listOf(tx("t", at = 20)))
        val merged = SyncMerge.merge(local, remote, now = 100).payload
        assertTrue(merged.transactions.isEmpty())
        assertEquals(1, merged.tombstones.size)
    }

    @Test
    fun laterEditBeatsDelete() {
        val local = SyncPayload(transactions = listOf(tx("t", amount = 300, at = 40)))
        val remote = SyncPayload(
            tombstones = listOf(SyncTombstone(SyncEntityType.TRANSACTION, "t", 30, "b"))
        )
        val only = SyncMerge.merge(local, remote, now = 100).payload.transactions.single()
        assertEquals(300L, only.amount)
    }

    @Test
    fun tieBreaksOnDeviceIdTheSameWayForBothSides() {
        val a = SyncPayload(transactions = listOf(tx("t", amount = 1, at = 10, dev = "a")))
        val b = SyncPayload(transactions = listOf(tx("t", amount = 2, at = 10, dev = "b")))
        val ab = SyncMerge.merge(a, b, now = 100).payload.transactions.single()
        val ba = SyncMerge.merge(b, a, now = 100).payload.transactions.single()
        assertEquals(ab, ba)
        assertEquals(2L, ab.amount)
    }

    @Test
    fun tombstoneBeatsStaleRecordWithoutBase() {
        val local = SyncPayload(
            tombstones = listOf(SyncTombstone(SyncEntityType.TRANSACTION, "t", 30, "b"))
        )
        val remote = SyncPayload(transactions = listOf(tx("t", at = 0)))
        assertTrue(SyncMerge.merge(local, remote, now = 100).payload.transactions.isEmpty())
    }

    @Test
    fun clearingAllTransactionsBlocksWhenRemoteHasAny() {
        val tombstones = (1..5).map { SyncTombstone(SyncEntityType.TRANSACTION, "t$it", 30, "a") }
        val local = SyncPayload(tombstones = tombstones)
        val remote = SyncPayload(transactions = (1..5).map { tx("t$it", at = 10) })
        assertTrue(SyncMerge.merge(local, remote, now = 100).shrink.blocked)
    }

    @Test
    fun bulkTombstonedPartialDeleteDoesNotBlock() {
        val tombstones = (1..5).map { SyncTombstone(SyncEntityType.TRANSACTION, "t$it", 30, "a") }
        val local = SyncPayload(
            tombstones = tombstones,
            transactions = (6..100).map { tx("t$it", at = 1) },
        )
        val remote = SyncPayload(transactions = (1..100).map { tx("t$it", at = 10) })
        assertFalse(SyncMerge.merge(local, remote, now = 100).shrink.blocked)
    }

    @Test
    fun unexplainedMissingTwentiesCounts() {
        val local = SyncPayload(transactions = (1..80).map { tx("t$it", at = 1) })
        val remote = SyncPayload(transactions = (1..100).map { tx("t$it", at = 1) })
        val shrink = SyncMerge.shrink(local, remote)
        assertEquals(20, shrink.removedTransactions)
        assertFalse(shrink.blocked)
    }

    @Test
    fun unexplainedMissingMajorityBlocks() {
        val local = SyncPayload(transactions = (1..40).map { tx("t$it", at = 1) })
        val remote = SyncPayload(transactions = (1..100).map { tx("t$it", at = 1) })
        assertTrue(SyncMerge.shrink(local, remote).blocked)
    }

    @Test
    fun clearingAllCategoriesBlocksEvenThoughFewerThanTwenty() {
        val tombstones = (1..12).map { SyncTombstone(SyncEntityType.CATEGORY, "c$it", 30, "a") }
        val local = SyncPayload(tombstones = tombstones)
        val remote = SyncPayload(
            categories = (1..12).map {
                SyncedCategory("c$it", "分类$it", "EXPENSE", "other", 0L, it, 10, "a")
            }
        )
        assertTrue(SyncMerge.merge(local, remote, now = 100).shrink.blocked)
    }

    @Test
    fun strictCheckBlocksWhenRestoreDropsMostEvenWithTombstones() {
        val tombstones = (1..60).map {
            SyncTombstone(SyncEntityType.TRANSACTION, "t$it", 30, "a")
        }
        val local = SyncPayload(
            tombstones = tombstones,
            transactions = (61..100).map { tx("t$it", at = 1) },
        )
        val remote = SyncPayload(transactions = (1..100).map { tx("t$it", at = 10) })
        assertFalse(SyncMerge.shrink(local, remote).blocked)
        assertTrue(SyncMerge.shrink(local, remote, countTombstones = true).blocked)
    }

    @Test
    fun strictCheckBlocksOnAnyMissingRecord() {
        val tombstones = listOf(SyncTombstone(SyncEntityType.TRANSACTION, "t1", 30, "a"))
        val local = SyncPayload(
            tombstones = tombstones,
            transactions = (2..10).map { tx("t$it", at = 1) },
        )
        val remote = SyncPayload(transactions = (1..10).map { tx("t$it", at = 10) })
        assertFalse(SyncMerge.shrink(local, remote).blocked)
        assertTrue(SyncMerge.shrink(local, remote, countTombstones = true).blocked)
    }

    @Test
    fun settingsZeroTimestampsKeepLocal() {
        val local = SyncPayload(settings = listOf(SyncedSetting("themeMode", "2", 0, "")))
        val remote = SyncPayload(settings = listOf(SyncedSetting("themeMode", "0", 0, "")))
        assertEquals("2", SyncMerge.merge(local, remote, now = 1).payload.settings.single().value)
    }

    @Test
    fun settingsLaterWins() {
        val local = SyncPayload(settings = listOf(SyncedSetting("themeMode", "2", 0, "")))
        val remote = SyncPayload(settings = listOf(SyncedSetting("themeMode", "1", 5, "b")))
        assertEquals("1", SyncMerge.merge(local, remote, now = 1).payload.settings.single().value)
    }

    @Test
    fun perCategoryHiddenEntriesAreIndependent() {
        val local = SyncPayload(settings = listOf(SyncedSetting("hiddenSuggestion:c1", "true", 5, "a")))
        val remote = SyncPayload(settings = listOf(SyncedSetting("hiddenSuggestion:c2", "true", 5, "b")))
        val keys = SyncMerge.merge(local, remote, now = 1).payload.settings.map { it.key }.toSet()
        assertEquals(setOf("hiddenSuggestion:c1", "hiddenSuggestion:c2"), keys)
    }

    @Test
    fun dropsTombstonesOlderThanCutoff() {
        val local = SyncPayload(
            tombstones = listOf(
                SyncTombstone(SyncEntityType.TRANSACTION, "old", deletedAt = 1, deletedBy = "a"),
                SyncTombstone(SyncEntityType.TRANSACTION, "new", deletedAt = 100, deletedBy = "a"),
            )
        )
        val merged = SyncMerge.merge(
            local,
            SyncPayload(),
            now = 200,
            tombstoneCutoff = 50,
        ).payload
        assertEquals(listOf("new"), merged.tombstones.map { it.id })
    }
}
