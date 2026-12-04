package app.fen.autobook.trigger

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

class AutoPopupStateTest {

    @Before
    fun reset() {
        AutoPopupState.reset()
    }

    @Test
    fun `same shown page is suppressed until the page changes`() {
        AutoPopupState.markShown("com.tencent.mm", windowId = 11, pageKey = "page-a", now = 1_000L)
        assertTrue(AutoPopupState.isSuppressed("com.tencent.mm", 11, "page-a", now = 2_000L))
        assertTrue(AutoPopupState.isSuppressed("com.tencent.mm", 11, "page-a", now = 300_000L))
        assertFalse(AutoPopupState.isSuppressed("com.tencent.mm", 11, "page-a", now = 601_001L))
    }

    @Test
    fun `same window is suppressed for ten seconds even if page text changed`() {
        AutoPopupState.markShown("com.tencent.mm", windowId = 11, pageKey = "page-a", now = 1_000L)
        assertTrue(AutoPopupState.isSuppressed("com.tencent.mm", 11, "page-b", now = 5_000L))
        assertFalse(AutoPopupState.isSuppressed("com.tencent.mm", 11, "page-b", now = 11_001L))
    }

    @Test
    fun `different package is not suppressed`() {
        AutoPopupState.markShown("com.tencent.mm", windowId = 11, pageKey = "page-a", now = 1_000L)
        assertFalse(AutoPopupState.isSuppressed("com.eg.android.AlipayGphone", 11, "page-a", now = 2_000L))
    }

    @Test
    fun `unknown window falls back to page comparison`() {
        AutoPopupState.markShown("com.tencent.mm", windowId = -1, pageKey = "page-a", now = 1_000L)
        assertTrue(AutoPopupState.isSuppressed("com.tencent.mm", -1, "page-a", now = 5_000L))
        assertFalse(AutoPopupState.isSuppressed("com.tencent.mm", -1, "page-b", now = 5_000L))
    }
}
