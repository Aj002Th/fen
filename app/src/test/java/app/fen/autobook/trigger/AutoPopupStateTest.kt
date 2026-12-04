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
    fun `same recorded page is suppressed for two minutes`() {
        AutoPopupState.markRecorded("com.tencent.mm", windowId = 11, pageKey = "page-a", now = 1_000L)
        assertTrue(AutoPopupState.isSuppressed("com.tencent.mm", 11, "page-a", now = 2_000L))
        assertTrue(AutoPopupState.isSuppressed("com.tencent.mm", 11, "page-a", now = 100_000L))
        assertFalse(AutoPopupState.isSuppressed("com.tencent.mm", 11, "page-a", now = 121_001L))
    }

    @Test
    fun `same window is suppressed for ten seconds even if page text changed`() {
        AutoPopupState.markRecorded("com.tencent.mm", windowId = 11, pageKey = "page-a", now = 1_000L)
        assertTrue(AutoPopupState.isSuppressed("com.tencent.mm", 11, "page-b", now = 5_000L))
        assertFalse(AutoPopupState.isSuppressed("com.tencent.mm", 11, "page-b", now = 11_001L))
    }

    @Test
    fun `a different window is not suppressed`() {
        AutoPopupState.markRecorded("com.tencent.mm", windowId = 11, pageKey = "page-a", now = 1_000L)
        assertFalse(AutoPopupState.isSuppressed("com.tencent.mm", 12, "page-b", now = 2_000L))
    }

    @Test
    fun `manual dismiss is suppressed for five seconds`() {
        AutoPopupState.markDismissed("page-a", now = 1_000L)
        assertTrue(AutoPopupState.isSuppressed("com.tencent.mm", 11, "page-a", now = 2_000L))
        assertFalse(AutoPopupState.isSuppressed("com.tencent.mm", 11, "page-a", now = 6_001L))
    }
}
