package app.fen.data

import app.fen.autobook.classify.InMemoryAutoMapStore
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class FenRepositoryTest {

    private val context = RuntimeEnvironment.getApplication()
    private val databaseName = "fen-repository-test.db"
    private lateinit var db: FenDb
    private lateinit var repository: FenRepository

    @Before
    fun setUp() {
        context.deleteDatabase(databaseName)
        db = FenDb(context, name = databaseName, deviceId = "test-device")
        repository = FenRepository(db, InMemoryAutoMapStore())
    }

    @After
    fun tearDown() {
        db.close()
        context.deleteDatabase(databaseName)
    }

    @Test
    fun `repository can load lazily`() {
        val lazy = FenRepository(db, InMemoryAutoMapStore(), loadOnCreate = false)
        assertFalse(lazy.ready.value)

        lazy.refresh()

        assertTrue(lazy.ready.value)
        assertEquals(repository.snapshot.value.categories, lazy.snapshot.value.categories)
    }

    @Test
    fun `adding a transaction updates snapshot without a full reload`() {
        val before = repository.snapshot.value
        repository.addTransaction(TxType.EXPENSE, 1234, null, "午饭", 1_700_000_000_000)

        val after = repository.snapshot.value
        assertEquals(before.categories, after.categories)
        assertEquals(1, after.transactions.size)
        assertEquals("午饭", after.transactions.single().note)
    }

    @Test
    fun `updating and deleting a transaction updates the same snapshot`() {
        repository.addTransaction(TxType.EXPENSE, 1234, null, "午饭", 1_700_000_000_000)
        val tx = repository.snapshot.value.transactions.single()

        repository.updateTransaction(tx.copy(amount = 2000, note = "晚饭"))
        assertEquals(2000, repository.snapshot.value.transactions.single().amount)
        assertEquals("晚饭", repository.snapshot.value.transactions.single().note)

        repository.deleteTransaction(tx.id)
        assertTrue(repository.snapshot.value.transactions.isEmpty())
    }

    @Test
    fun `category changes are reflected without reloading transactions`() {
        repository.addCategory("咖啡", TxType.EXPENSE, "meal", 0xFF000000)
        val category = repository.snapshot.value.categories.single { it.name == "咖啡" }

        repository.updateCategory(category.copy(name = "咖啡店"))
        assertEquals("咖啡店", repository.snapshot.value.categories.single { it.id == category.id }.name)

        repository.deleteCategory(category.id)
        assertTrue(repository.snapshot.value.categories.none { it.id == category.id })
    }
}
