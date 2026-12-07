package de.sirseagull.pixelisland.island

import android.accessibilityservice.AccessibilityService
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.res.Configuration
import android.graphics.PixelFormat
import android.graphics.Rect
import android.os.BatteryManager
import android.view.Gravity
import android.view.WindowManager
import android.view.accessibility.AccessibilityEvent
import androidx.compose.ui.platform.ComposeView
import androidx.core.content.ContextCompat
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.LifecycleRegistry
import androidx.lifecycle.ViewModelStore
import androidx.lifecycle.ViewModelStoreOwner
import androidx.lifecycle.setViewTreeLifecycleOwner
import androidx.lifecycle.setViewTreeViewModelStoreOwner
import androidx.savedstate.SavedStateRegistry
import androidx.savedstate.SavedStateRegistryController
import androidx.savedstate.SavedStateRegistryOwner
import androidx.savedstate.setViewTreeSavedStateRegistryOwner
import de.sirseagull.pixelisland.Prefs
import de.sirseagull.pixelisland.assistant.Assistant
import de.sirseagull.pixelisland.ui.IslandRoot
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch

/**
 * Die Bedienungshilfe darf ein Fenster über allem zeigen – auch über der
 * Statusleiste. Darin zeichnen wir die Pille.
 */
class IslandAccessibilityService : AccessibilityService() {

    private var view: ComposeView? = null
    private var owner: OverlayOwner? = null
    private var params: WindowManager.LayoutParams? = null
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    private val powerReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            if (intent.action == Intent.ACTION_POWER_CONNECTED) {
                val bm = getSystemService(BatteryManager::class.java)
                val level = bm?.getIntProperty(BatteryManager.BATTERY_PROPERTY_CAPACITY) ?: 0
                IslandBus.charging.value = ChargeInfo(level, System.currentTimeMillis() + 4500)
            } else {
                IslandBus.charging.value = null
            }
        }
    }

    override fun onServiceConnected() {
        super.onServiceConnected()
        IslandBus.offsetDp.value = Prefs.offset(this)
        val wm = getSystemService(WindowManager::class.java)
        updateGeometry()

        val lo = OverlayOwner().also { owner = it; it.start() }

        val cv = ComposeView(this).apply {
            setViewTreeLifecycleOwner(lo)
            setViewTreeViewModelStoreOwner(lo)
            setViewTreeSavedStateRegistryOwner(lo)
            setContent {
                IslandRoot(
                    onMic = { Assistant.micTapped(this@IslandAccessibilityService) },
                    onCloseAssistant = { Assistant.dismiss() },
                    onIdleTap = { Assistant.request(this@IslandAccessibilityService) },
                    onFullscreen = { setFullscreen(it) },
                )
            }
        }
        val params = WindowManager.LayoutParams(
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or
                WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
            PixelFormat.TRANSLUCENT,
        ).apply {
            gravity = Gravity.TOP or Gravity.CENTER_HORIZONTAL
            y = 0
            layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_ALWAYS
            setFitInsetsTypes(0)
            title = "PixelIsland"
        }
        ViewCompat.setOnApplyWindowInsetsListener(cv) { _, insets ->
            IslandBus.barsVisible.value = insets.isVisible(WindowInsetsCompat.Type.statusBars())
            insets
        }
        wm.addView(cv, params)
        view = cv
        this.params = params

        val filter = IntentFilter().apply {
            addAction(Intent.ACTION_POWER_CONNECTED)
            addAction(Intent.ACTION_POWER_DISCONNECTED)
        }
        ContextCompat.registerReceiver(this, powerReceiver, filter, ContextCompat.RECEIVER_NOT_EXPORTED)

        scope.launch { IslandBus.assistantRequests.collect { Assistant.request(this@IslandAccessibilityService) } }
        IslandBus.overlayRunning.value = true
    }

    override fun onConfigurationChanged(newConfig: Configuration) {
        super.onConfigurationChanged(newConfig)
        updateGeometry()
    }

    /** Querformat erkennen und im Hochformat die Lage des Kamera-Lochs merken. */
    private fun updateGeometry() {
        val m = getSystemService(WindowManager::class.java).currentWindowMetrics
        val landscape = m.bounds.width() > m.bounds.height()
        IslandBus.landscape.value = landscape
        if (!landscape) {
            m.windowInsets.displayCutout?.boundingRects
                ?.firstOrNull { it.top < m.bounds.height() / 10 }
                ?.let { IslandBus.cutout.value = Rect(it) }
        }
    }

    private fun setFullscreen(full: Boolean) {
        val v = view ?: return
        val p = params ?: return
        val size = if (full) WindowManager.LayoutParams.MATCH_PARENT else WindowManager.LayoutParams.WRAP_CONTENT
        if (p.width == size) return
        p.width = size
        p.height = size
        try { getSystemService(WindowManager::class.java).updateViewLayout(v, p) } catch (_: Exception) { }
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {}
    override fun onInterrupt() {}

    override fun onUnbind(intent: Intent?): Boolean {
        cleanUp()
        return super.onUnbind(intent)
    }

    override fun onDestroy() {
        cleanUp()
        super.onDestroy()
    }

    private fun cleanUp() {
        if (view == null) return
        IslandBus.overlayRunning.value = false
        try { unregisterReceiver(powerReceiver) } catch (_: Exception) { }
        Assistant.dismiss()
        try { getSystemService(WindowManager::class.java).removeView(view) } catch (_: Exception) { }
        view = null
        owner?.stop()
        owner = null
        scope.cancel()
    }
}

/** Compose braucht in einem Dienst einen künstlichen Lebenszyklus. */
private class OverlayOwner : LifecycleOwner, ViewModelStoreOwner, SavedStateRegistryOwner {
    private val registry = LifecycleRegistry(this)
    private val store = ViewModelStore()
    private val saved = SavedStateRegistryController.create(this)

    override val lifecycle: Lifecycle get() = registry
    override val viewModelStore: ViewModelStore get() = store
    override val savedStateRegistry: SavedStateRegistry get() = saved.savedStateRegistry

    fun start() {
        saved.performRestore(null)
        registry.handleLifecycleEvent(Lifecycle.Event.ON_CREATE)
        registry.handleLifecycleEvent(Lifecycle.Event.ON_START)
        registry.handleLifecycleEvent(Lifecycle.Event.ON_RESUME)
    }

    fun stop() {
        registry.handleLifecycleEvent(Lifecycle.Event.ON_DESTROY)
        store.clear()
    }
}
