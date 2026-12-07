package de.sirseagull.pixelisland

import android.Manifest
import android.app.role.RoleManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Bundle
import android.provider.Settings
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material3.Button
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import de.sirseagull.pixelisland.island.IslandAccessibilityService
import de.sirseagull.pixelisland.island.IslandBus
import de.sirseagull.pixelisland.ui.IslandTheme

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        IslandBus.offsetDp.value = Prefs.offset(this)
        setContent { IslandTheme { SetupScreen() } }
    }
}

@Composable
private fun SetupScreen() {
    val ctx = LocalContext.current
    val cs = MaterialTheme.colorScheme
    var tick by remember { mutableIntStateOf(0) }
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { tick++ }
    val overlayRunning by IslandBus.overlayRunning.collectAsState()
    val offset by IslandBus.offsetDp.collectAsState()

    val a11y = remember(tick, overlayRunning) { overlayRunning || isA11yEnabled(ctx) }
    val notif = remember(tick) { NotificationManagerCompat.getEnabledListenerPackages(ctx).contains(ctx.packageName) }
    val mic = remember(tick) {
        ContextCompat.checkSelfPermission(ctx, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED
    }
    val assistant = remember(tick) {
        ctx.getSystemService(RoleManager::class.java)?.isRoleHeld(RoleManager.ROLE_ASSISTANT) == true
    }

    val micLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { tick++ }

    Column(
        Modifier.fillMaxSize().background(cs.surface).safeDrawingPadding()
            .verticalScroll(rememberScrollState()).padding(horizontal = 20.dp, vertical = 24.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        Text("Pixel Island", fontSize = 40.sp, fontWeight = FontWeight.SemiBold, color = cs.primary)
        Text(
            "Deine eigene Island ums Kamera-Loch. Vier Schritte, dann läuft sie.",
            color = cs.onSurfaceVariant, fontSize = 15.sp,
        )

        StepCard(
            n = 1, done = a11y, title = "Bedienungshilfe einschalten",
            text = "Damit darf die Pille über allem liegen. Steht dort „Eingeschränkte Einstellung“: " +
                "App-Info öffnen → ⋮ oben rechts → „Eingeschränkte Einstellungen zulassen“, dann nochmal.",
            primary = "Bedienungshilfen öffnen" to { ctx.startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)) },
            secondary = "App-Info" to { openAppInfo(ctx) },
        )
        StepCard(
            n = 2, done = notif, title = "Benachrichtigungszugriff",
            text = "Nur damit Android verrät, welche Musik gerade läuft (Spotify, YouTube Music …).",
            primary = "Zugriff erlauben" to { ctx.startActivity(Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS)) },
        )
        StepCard(
            n = 3, done = mic, title = "Mikrofon",
            text = "Für den Assistenten in der Pille.",
            primary = "Erlauben" to { micLauncher.launch(Manifest.permission.RECORD_AUDIO) },
        )
        StepCard(
            n = 4, done = assistant, title = "Als Assistent festlegen",
            text = "Standard-Apps → Digitaler Assistent → Pixel Island. Danach unter Einstellungen → System → " +
                "Gesten → „Ein/Aus-Taste gedrückt halten“ den Assistenten wählen. Gemini ist dann nicht mehr auf dem Knopf.",
            primary = "Standard-Apps öffnen" to { ctx.startActivity(Intent(Settings.ACTION_MANAGE_DEFAULT_APPS_SETTINGS)) },
        )

        Column(
            Modifier.fillMaxWidth().clip(RoundedCornerShape(28.dp)).background(cs.surfaceContainer).padding(20.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Text("Höhe der Pille", fontSize = 18.sp, fontWeight = FontWeight.SemiBold, color = cs.onSurface)
            Text(
                "Normalerweise sitzt sie genau ums Kamera-Loch. Falls nicht, hier nachschieben: ${"%+.0f".format(offset)} dp",
                color = cs.onSurfaceVariant, fontSize = 14.sp,
            )
            Slider(
                value = offset,
                onValueChange = { IslandBus.offsetDp.value = it },
                onValueChangeFinished = { Prefs.setOffset(ctx, IslandBus.offsetDp.value) },
                valueRange = -16f..16f,
                steps = 31,
            )
        }

        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Button(onClick = { IslandBus.assistantRequests.tryEmit(Unit) }, enabled = a11y) {
                Text("Assistent testen")
            }
        }
        Text(
            "So bedienst du sie: Die kleine Pille ums Kamera-Loch antippen → Assistent. " +
                "Läuft Musik, zeigt die Pille Cover und Balken – antippen klappt sie auf. " +
                "Power-Knopf lang drücken startet den Assistenten auch (Schritt 4). " +
                "„Stell einen Timer auf 5 Minuten“ und „Wie spät ist es?“ gehen schon, der Rest kommt mit Origami.",
            color = cs.outline, fontSize = 13.sp,
        )
    }
}

@Composable
private fun StepCard(
    n: Int,
    done: Boolean,
    title: String,
    text: String,
    primary: Pair<String, () -> Unit>,
    secondary: Pair<String, () -> Unit>? = null,
) {
    val cs = MaterialTheme.colorScheme
    Column(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(28.dp))
            .background(if (done) cs.primaryContainer.copy(alpha = 0.45f) else cs.surfaceContainer)
            .padding(20.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Box(
                Modifier.size(32.dp).clip(if (done) CircleShape else RoundedCornerShape(10.dp))
                    .background(if (done) cs.primary else cs.surfaceContainerHighest),
                contentAlignment = Alignment.Center,
            ) {
                if (done) Icon(Icons.Rounded.Check, "Erledigt", tint = cs.onPrimary, modifier = Modifier.size(20.dp))
                else Text("$n", color = cs.onSurface, fontWeight = FontWeight.SemiBold)
            }
            Text(title, fontSize = 18.sp, fontWeight = FontWeight.SemiBold, color = cs.onSurface)
        }
        Text(text, color = cs.onSurfaceVariant, fontSize = 14.sp, lineHeight = 20.sp)
        if (!done) {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                FilledTonalButton(onClick = primary.second) { Text(primary.first) }
                if (secondary != null) {
                    androidx.compose.material3.TextButton(onClick = secondary.second) { Text(secondary.first) }
                }
            }
        }
    }
}

private fun isA11yEnabled(ctx: Context): Boolean {
    val me = ComponentName(ctx, IslandAccessibilityService::class.java).flattenToString()
    val list = Settings.Secure.getString(ctx.contentResolver, Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES) ?: return false
    return list.split(':').any { it.equals(me, ignoreCase = true) }
}

private fun openAppInfo(ctx: Context) {
    ctx.startActivity(
        Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", ctx.packageName, null))
    )
}
