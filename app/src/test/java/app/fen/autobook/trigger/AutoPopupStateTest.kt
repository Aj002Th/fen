package app.fen.autobook.trigger

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

class AutoPopupStateTest {

    @Before
    fun reset() {
        AutoPopupState.reset()
    }

    private fun isSuppressed(
        packageName: String,
        windowId: Int,
        pageKey: String,
        amountTokens: Set<String> = emptySet(),
        now: Long,
    ): Boolean = AutoPopupState.suppressionReason(
        packageName, windowId, pageKey, amountTokens, now,
    ) != null

    @Test
    fun `same shown page is suppressed until the page changes`() {
        AutoPopupState.markShown("com.tencent.mm", windowId = 11, pageKey = "page-a", now = 1_000L)
        assertTrue(isSuppressed("com.tencent.mm", 11, "page-a", now = 2_000L))
        assertTrue(isSuppressed("com.tencent.mm", 11, "page-a", now = 300_000L))
        assertFalse(isSuppressed("com.tencent.mm", 11, "page-a", now = 601_001L))
    }

    @Test
    fun `same window is suppressed for ten seconds even if page text changed`() {
        AutoPopupState.markShown("com.tencent.mm", windowId = 11, pageKey = "page-a", now = 1_000L)
        assertTrue(isSuppressed("com.tencent.mm", 11, "page-b", now = 5_000L))
        assertFalse(isSuppressed("com.tencent.mm", 11, "page-b", now = 11_001L))
    }

    @Test
    fun `different package is not suppressed`() {
        AutoPopupState.markShown("com.tencent.mm", windowId = 11, pageKey = "page-a", now = 1_000L)
        assertFalse(isSuppressed("com.eg.android.AlipayGphone", 11, "page-a", now = 2_000L))
    }

    @Test
    fun `unknown window falls back to page comparison`() {
        AutoPopupState.markShown("com.tencent.mm", windowId = -1, pageKey = "page-a", now = 1_000L)
        assertTrue(isSuppressed("com.tencent.mm", -1, "page-a", now = 5_000L))
        assertFalse(isSuppressed("com.tencent.mm", -1, "page-b", now = 5_000L))
    }

    @Test
    fun `same saved amount in a new bill page is suppressed as the same transaction`() {
        AutoPopupState.markSaved(
            packageName = "com.tencent.mm",
            windowId = 11,
            pageKey = "payment-page",
            amountTokens = setOf("25.00"),
            now = 1_000L,
        )
        assertTrue(
            isSuppressed(
                "com.tencent.mm", 12, "bill-page", setOf("25.00"), now = 5_000L,
            )
        )
        assertEquals(
            "saved-transaction",
            AutoPopupState.suppressionReason(
                "com.tencent.mm", 12, "bill-page", setOf("25.00"), now = 5_000L,
            ),
        )
        assertFalse(
            isSuppressed(
                "com.tencent.mm", 12, "bill-page", setOf("10.00"), now = 7_000L,
            )
        )
    }

    @Test
    fun `a different amount right after save still gets the short flow guard`() {
        AutoPopupState.markSaved(
            packageName = "com.tencent.mm",
            windowId = 11,
            pageKey = "payment-page",
            amountTokens = setOf("25.00"),
            now = 1_000L,
        )
        assertEquals(
            "saved-flow",
            AutoPopupState.suppressionReason(
                "com.tencent.mm", 12, "bill-page", setOf("10.00"), now = 3_000L,
            ),
        )
    }

    @Test
    fun `saved page without amount only gets a short flow guard`() {
        AutoPopupState.markSaved(
            packageName = "com.tencent.mm",
            windowId = 11,
            pageKey = "payment-page",
            amountTokens = emptySet(),
            now = 1_000L,
        )
        assertTrue(
            isSuppressed(
                "com.tencent.mm", 12, "bill-page", emptySet(), now = 3_000L,
            )
        )
        assertFalse(
            isSuppressed(
                "com.tencent.mm", 12, "bill-page", emptySet(), now = 7_001L,
            )
        )
    }
}
