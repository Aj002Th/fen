package app.fen.util

import android.os.Build
import android.view.HapticFeedbackConstants
import android.view.View

/** 当前 API 上最接近「确认」的触感；低版本回退到长按。 */
fun View.fenConfirmHaptic() {
    if (Build.VERSION.SDK_INT >= 30) {
        performHapticFeedback(HapticFeedbackConstants.CONFIRM)
    } else {
        performHapticFeedback(HapticFeedbackConstants.LONG_PRESS)
    }
}

/** 轻触：FAB、切换等。 */
fun View.fenTapHaptic() {
    performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP)
}
