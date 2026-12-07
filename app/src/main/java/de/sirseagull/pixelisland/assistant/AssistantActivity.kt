package de.sirseagull.pixelisland.assistant

import android.app.Activity
import android.os.Bundle
import android.view.MotionEvent
import android.window.OnBackInvokedDispatcher
import de.sirseagull.pixelisland.island.IslandBus
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch

/**
 * Unsichtbar. Existiert nur, damit die App im Vordergrund ist und
 * das Mikrofon benutzen darf, solange der Assistent zuhört.
 */
class AssistantActivity : Activity() {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        onBackInvokedDispatcher.registerOnBackInvokedCallback(OnBackInvokedDispatcher.PRIORITY_DEFAULT) {
            Assistant.dismiss()
        }
        scope.launch {
            IslandBus.assistant.collect { if (it == null && !isFinishing) finish() }
        }
    }

    override fun onResume() {
        super.onResume()
        Assistant.attach(this)
    }

    override fun onTouchEvent(event: MotionEvent): Boolean {
        if (event.action == MotionEvent.ACTION_DOWN) Assistant.dismiss()
        return true
    }

    override fun onDestroy() {
        Assistant.detach(this)
        scope.cancel()
        super.onDestroy()
    }

    override fun finish() {
        super.finish()
        overridePendingTransition(0, 0)
    }
}
