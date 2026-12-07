package app.fen.autobook.trigger

import android.accessibilityservice.AccessibilityServiceInfo
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.Settings
import android.util.Log
import android.view.accessibility.AccessibilityManager
import androidx.core.content.ContextCompat
import app.fen.autobook.overlay.BookkeepingOverlayService
import app.fen.data.AppPrefs

object AutoPopupSettings {

    fun isEnabled(context: Context): Boolean = AppPrefs(context).autoPopupEnabled

    fun setEnabled(context: Context, enabled: Boolean) {
        AppPrefs(context).autoPopupEnabled = enabled
        if (!enabled) BookkeepingOverlayService.dismiss(context)
    }

    fun isAccessibilityEnabled(context: Context): Boolean {
        val manager = context.getSystemService(AccessibilityManager::class.java) ?: return false
        val expected = ComponentName(context, PaymentAccessibilityService::class.java)
        return manager
            .getEnabledAccessibilityServiceList(AccessibilityServiceInfo.FEEDBACK_ALL_MASK)
            .any { info ->
                val serviceInfo = info.resolveInfo?.serviceInfo ?: return@any false
                serviceInfo.packageName == expected.packageName &&
                    serviceInfo.name == expected.className
            }
    }

    fun canDrawOverlays(context: Context): Boolean = Settings.canDrawOverlays(context)

    fun openAccessibilitySettings(context: Context) {
        val details = Intent("android.settings.ACCESSIBILITY_DETAILS_SETTINGS")
            .putExtra(
                Intent.EXTRA_COMPONENT_NAME,
                ComponentName(context, PaymentAccessibilityService::class.java),
            )
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        if (runCatching { context.startActivity(details) }.isSuccess) return
        runCatching {
            context.startActivity(
                Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            )
        }
    }

    fun openOverlaySettings(context: Context) {
        runCatching {
            context.startActivity(
                Intent(
                    Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
                    Uri.parse("package:${context.packageName}"),
                ).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            )
        }
    }

    fun startOverlay(
        context: Context,
        sourceLabel: String,
        pagePackage: String = "",
        pageKey: String = "",
        windowId: Int = -1,
        amountTokens: List<String> = emptyList(),
        force: Boolean = false,
    ): Boolean {
        if (!canDrawOverlays(context)) return false
        if (!force && !isEnabled(context)) return false
        val intent = Intent(context, BookkeepingOverlayService::class.java)
            .putExtra(BookkeepingOverlayService.EXTRA_SOURCE_LABEL, sourceLabel)
            .putExtra(BookkeepingOverlayService.EXTRA_PAGE_PACKAGE, pagePackage)
            .putExtra(BookkeepingOverlayService.EXTRA_PAGE_KEY, pageKey)
            .putExtra(BookkeepingOverlayService.EXTRA_WINDOW_ID, windowId)
            .putStringArrayListExtra(
                BookkeepingOverlayService.EXTRA_AMOUNT_TOKENS,
                ArrayList(amountTokens),
            )
        return runCatching {
            ContextCompat.startForegroundService(context, intent)
        }.onFailure {
            Log.w("FenAutoPopup", "start overlay failed", it)
        }.isSuccess
    }
}
