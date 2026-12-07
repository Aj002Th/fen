package app.fen.ui

import androidx.compose.runtime.saveable.Saver
import androidx.compose.runtime.saveable.SaverScope
import app.fen.autobook.capture.BatchItem
import app.fen.autobook.model.ExtractorMode
import app.fen.autobook.model.ParsedBill
import app.fen.data.TxType
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class DraftSaversTest {

    private val scope = SaverScope { true }

    private fun <T, S : Any> Saver<T, S>.roundTrip(value: T): T? {
        val saved = with(scope) { save(value) } ?: return null
        return restore(saved)
    }

    @Test
    fun `parsed bill survives saveable round trip`() {
        val bill = ParsedBill(
            amountMinor = 12345,
            type = TxType.EXPENSE,
            categoryId = "cat-1",
            merchant = "测试商户",
            occurredAt = 1_700_000_000_000,
            rawText = "支付成功 123.45",
            sourceId = "wechat",
            sourcePage = "payment_done",
            extractor = ExtractorMode.IMAGE,
            confidence = 0.86f,
            evidence = listOf("金额 123.45", "支付成功"),
            timeGuessed = true,
        )

        assertEquals(bill, ParsedBillSaver.roundTrip(bill))
        assertNull(ParsedBillSaver.roundTrip(null))
    }

    @Test
    fun `batch items survive saveable round trip`() {
        val bill = ParsedBill(
            amountMinor = 999,
            type = TxType.INCOME,
            categoryId = null,
            merchant = "",
            occurredAt = 1,
            rawText = "",
            sourceId = null,
            sourcePage = null,
            extractor = ExtractorMode.NODE,
            confidence = 0f,
            evidence = emptyList(),
        )
        val items = listOf(BatchItem(bill, null), BatchItem(null, "未识别到金额"))

        assertEquals(items, BatchItemsSaver.roundTrip(items))
    }

    @Test
    fun `selected indexes survive saveable round trip`() {
        assertEquals(setOf(1, 3, 7), BatchSelectedSaver.roundTrip(setOf(1, 3, 7)))
        assertEquals(emptySet<Int>(), BatchSelectedSaver.roundTrip(emptySet()))
    }
}
