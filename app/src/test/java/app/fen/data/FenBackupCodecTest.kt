package app.fen.data

import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class FenBackupCodecTest {

    @Test
    fun `round trip keeps categories and transactions`() {
        val text = FenBackupCodec.encode(
            categories = listOf(
                Category("c1", "餐饮", TxType.EXPENSE, "meal", 0xFF000000, 0)
            ),
            transactions = listOf(
                Tx("t1", TxType.EXPENSE, 1234, "c1", "午饭", 1_700_000_000_000)
            ),
            exportedAt = 1,
        )

        val backup = FenBackupCodec.decode(text)

        assertEquals(1, backup?.categories?.size)
        assertEquals(1, backup?.transactions?.size)
        assertEquals("午饭", backup?.transactions?.single()?.note)
    }

    @Test
    fun `zero amount and missing category transactions are rejected or normalized`() {
        val text = JSONObject().apply {
            put("app", "fen")
            put("kind", "backup")
            put("version", 1)
            put("categories", org.json.JSONArray().put(JSONObject().apply {
                put("id", "c1")
                put("name", "餐饮")
                put("type", "EXPENSE")
            }))
            put("transactions", org.json.JSONArray().apply {
                put(JSONObject().apply {
                    put("id", "zero")
                    put("type", "EXPENSE")
                    put("amount", 0)
                    put("occurredAt", 1)
                })
                put(JSONObject().apply {
                    put("id", "missing")
                    put("type", "EXPENSE")
                    put("amount", 100)
                    put("categoryId", "missing")
                    put("occurredAt", 1)
                })
            })
        }.toString()

        val backup = FenBackupCodec.decode(text)

        assertEquals(1, backup?.transactions?.size)
        assertEquals("missing", backup?.transactions?.single()?.id)
        assertNull(backup?.transactions?.single()?.categoryId)
    }

    @Test
    fun `rejects wrong app kind or future version`() {
        val base = JSONObject().apply {
            put("app", "fen")
            put("kind", "backup")
            put("version", 1)
        }.toString()
        assertTrue(FenBackupCodec.decode(base) != null)
        assertNull(FenBackupCodec.decode(base.replace("\"fen\"", "\"other\"")))
        assertNull(
            FenBackupCodec.decode(
                JSONObject(base).put("kind", "other").toString()
            )
        )
        assertNull(
            FenBackupCodec.decode(
                JSONObject(base).put("version", 99).toString()
            )
        )
    }
}
