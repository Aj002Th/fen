package app.fen.autobook.overlay

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.graphics.PixelFormat
import android.os.Build
import android.os.IBinder
import android.provider.Settings
import android.util.Log
import android.view.Gravity
import android.view.KeyEvent
import android.view.WindowManager
import android.widget.Toast
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.platform.ComposeView
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import androidx.lifecycle.setViewTreeLifecycleOwner
import kotlinx.coroutines.flow.MutableStateFlow
import androidx.lifecycle.setViewTreeViewModelStoreOwner
import androidx.savedstate.setViewTreeSavedStateRegistryOwner
import app.fen.BuildConfig
import app.fen.FenApp
import app.fen.MainActivity
import app.fen.autobook.trigger.AutoPopupState
import app.fen.data.AppPrefs
import app.fen.ui.overlay.QuickBookkeepingOverlay
import app.fen.ui.theme.FenTheme
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

/**
 * 用系统悬浮窗承载 Compose 记账表单，不打开 Fen 的 Activity。
 */
class BookkeepingOverlayService : Service() {

    private var windowManager: WindowManager? = null
    private var overlayView: ComposeView? = null
    private var lifecycleOwner: OverlayLifecycleOwner? = null

    private var pagePackage: String = ""
    private var pageKey: String = ""
    private var pageWindowId: Int = -1
    private var pageAmountTokens: Set<String> = emptySet()
    private val closeRequest = MutableStateFlow(0)
    private val saveScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    override fun onCreate() {
        super.onCreate()
        instance = this
        createChannel()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        ServiceCompat.startForeground(
            this,
            NOTIFICATION_ID,
            notification(),
            ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE,
        )
        if (intent?.action == ACTION_DISMISS) {
            dismissOverlay()
            return START_NOT_STICKY
        }
        if (!Settings.canDrawOverlays(this)) {
            Toast.makeText(this, "请先允许 Fen 显示在其他应用上层", Toast.LENGTH_LONG).show()
            dismissOverlay()
            return START_NOT_STICKY
        }
        if (overlayView == null) {
            pagePackage = intent?.getStringExtra(EXTRA_PAGE_PACKAGE).orEmpty()
            pageKey = intent?.getStringExtra(EXTRA_PAGE_KEY).orEmpty()
            pageWindowId = intent?.getIntExtra(EXTRA_WINDOW_ID, -1) ?: -1
            pageAmountTokens = intent
                ?.getStringArrayListExtra(EXTRA_AMOUNT_TOKENS)
                ?.toSet()
                .orEmpty()
            showOverlay(intent?.getStringExtra(EXTRA_SOURCE_LABEL).orEmpty())
        }
        return START_NOT_STICKY
    }

    override fun onBind(intent: Intent?): IBinder? = null

    private fun showOverlay(sourceLabel: String) {
        closeRequest.value = 0
        val lifecycle = OverlayLifecycleOwner().also {
            it.onCreate()
            it.onResume()
        }
        val repository = (application as FenApp).repository
        val prefs = AppPrefs(this)
        val darkTheme = when (prefs.themeMode) {
            1 -> false
            2 -> true
            else -> (resources.configuration.uiMode and
                android.content.res.Configuration.UI_MODE_NIGHT_MASK) ==
                android.content.res.Configuration.UI_MODE_NIGHT_YES
        }

        val view = ComposeView(this).apply {
            setViewTreeLifecycleOwner(lifecycle)
            setViewTreeViewModelStoreOwner(lifecycle)
            setViewTreeSavedStateRegistryOwner(lifecycle)
            isFocusable = true
            isFocusableInTouchMode = true
            setOnKeyListener { _, keyCode, event ->
                if (keyCode == KeyEvent.KEYCODE_BACK && event.action == KeyEvent.ACTION_UP) {
                    closeRequest.value += 1
                    true
                } else {
                    false
                }
            }
            setContent {
                FenTheme(darkTheme = darkTheme) {
                    val snapshot by repository.snapshot.collectAsState()
                    val close by closeRequest.collectAsState()
                    QuickBookkeepingOverlay(
                        snapshot = snapshot,
                        sourceLabel = sourceLabel,
                        closeRequest = close,
                        onDismiss = {
                            if (BuildConfig.DEBUG) {
                                Log.i(
                                    "FenAutoPopup",
                                    "overlay dismissed pkg=$pagePackage win=$pageWindowId",
                                )
                            }
                            dismissOverlay()
                        },
                        onSave = { type, amountMinor, categoryId, note, occurredAt ->
                            saveScope.launch {
                                repository.addTransaction(
                                    type = type,
                                    amountMinor = amountMinor,
                                    categoryId = categoryId,
                                    note = note,
                                    occurredAt = occurredAt,
                                )
                            }
                            AutoPopupState.markSaved(
                                packageName = pagePackage,
                                windowId = pageWindowId,
                                pageKey = pageKey,
                                amountTokens = pageAmountTokens,
                            )
                            if (BuildConfig.DEBUG) {
                                Log.i(
                                    "FenAutoPopup",
                                    "overlay saved pkg=$pagePackage win=$pageWindowId " +
                                        "amounts=$pageAmountTokens",
                                )
                            }
                            Toast.makeText(this@BookkeepingOverlayService, "已记一笔", Toast.LENGTH_SHORT).show()
                            dismissOverlay()
                        },
                    )
                }
            }
        }

        val manager = getSystemService(WindowManager::class.java)
        if (manager == null) {
            lifecycle.onDestroy()
            dismissOverlay()
            return
        }
        val params = WindowManager.LayoutParams(
            WindowManager.LayoutParams.MATCH_PARENT,
            WindowManager.LayoutParams.MATCH_PARENT,
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
            PixelFormat.TRANSLUCENT,
        ).apply {
            gravity = Gravity.TOP or Gravity.START
            softInputMode = WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                layoutInDisplayCutoutMode =
                    WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES
            }
        }

        val added = runCatching { manager.addView(view, params) }.isSuccess
        if (!added) {
            view.disposeComposition()
            lifecycle.onDestroy()
            Toast.makeText(this, "悬浮窗打开失败，请重新授权", Toast.LENGTH_LONG).show()
            dismissOverlay()
            return
        }

        windowManager = manager
        overlayView = view
        lifecycleOwner = lifecycle
        isVisible = true
        AutoPopupState.markShown(
            packageName = pagePackage,
            windowId = pageWindowId,
            pageKey = pageKey,
            amountTokens = pageAmountTokens,
        )
        view.requestFocus()
    }

    private fun dismissOverlay() {
        val view = overlayView
        val manager = windowManager
        if (view != null && manager != null) {
            runCatching { manager.removeView(view) }
            runCatching { view.disposeComposition() }
        }
        overlayView = null
        windowManager = null
        lifecycleOwner?.onDestroy()
        lifecycleOwner = null
        isVisible = false
        ServiceCompat.stopForeground(this, ServiceCompat.STOP_FOREGROUND_REMOVE)
        stopSelf()
    }

    override fun onDestroy() {
        val view = overlayView
        val manager = windowManager
        if (view != null && manager != null) {
            runCatching { manager.removeView(view) }
            runCatching { view.disposeComposition() }
        }
        overlayView = null
        windowManager = null
        lifecycleOwner?.onDestroy()
        lifecycleOwner = null
        isVisible = false
        if (instance === this) instance = null
        super.onDestroy()
    }

    private fun createChannel() {
        val manager = getSystemService(NotificationManager::class.java)
        val channel = NotificationChannel(
            CHANNEL_ID,
            "记账浮窗",
            NotificationManager.IMPORTANCE_LOW,
        ).apply {
            description = "支付完成后显示记账浮层时的常驻通知"
            setShowBadge(false)
        }
        manager.createNotificationChannel(channel)
    }

    private fun notification(): Notification {
        val open = PendingIntent.getActivity(
            this,
            0,
            Intent(this, MainActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
            },
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(android.R.drawable.stat_notify_sync)
            .setContentTitle("Fen 记账浮窗")
            .setContentText("等待你填写这一笔")
            .setContentIntent(open)
            .setOngoing(true)
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .build()
    }

    companion object {
        const val EXTRA_SOURCE_LABEL = "source_label"
        const val EXTRA_PAGE_PACKAGE = "page_package"
        const val EXTRA_PAGE_KEY = "page_key"
        const val EXTRA_WINDOW_ID = "window_id"
        const val EXTRA_AMOUNT_TOKENS = "amount_tokens"
        const val ACTION_DISMISS = "app.fen.action.DISMISS_OVERLAY"
        private const val CHANNEL_ID = "bookkeeping_overlay"
        private const val NOTIFICATION_ID = 4202

        @Volatile
        var isVisible: Boolean = false
            private set

        @Volatile
        private var instance: BookkeepingOverlayService? = null

        fun dismiss(context: Context) {
            instance?.dismissOverlay()
        }
    }
}
