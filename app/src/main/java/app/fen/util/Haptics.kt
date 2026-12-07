package app.fen.util

import android.os.Build
import android.view.HapticFeedbackConstants
import android.view.View

fun View.fenConfirmHaptic() {
    if (Build.VERSION.SDK_INT >= 30) {
        performHapticFeedback(HapticFeedbackConstants.CONFIRM)
    } else {
        performHapticFeedback(HapticFeedbackConstants.LONG_PRESS)
    }
}

fun View.fenTapHaptic() {
    performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP)
}
