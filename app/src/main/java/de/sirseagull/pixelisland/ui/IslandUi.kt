package de.sirseagull.pixelisland.ui

import android.graphics.Rect
import android.os.SystemClock
import android.content.res.Configuration
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Bolt
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.KeyboardArrowUp
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.SkipNext
import androidx.compose.material.icons.rounded.SkipPrevious
import androidx.compose.material.icons.rounded.Timer
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.coerceAtLeast
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.min
import androidx.compose.ui.unit.sp
import de.sirseagull.pixelisland.island.AssistantInfo
import de.sirseagull.pixelisland.island.IslandBus
import de.sirseagull.pixelisland.island.MediaInfo
import de.sirseagull.pixelisland.island.Phase
import de.sirseagull.pixelisland.island.TimerInfo
import de.sirseagull.pixelisland.island.TimerController
import kotlinx.coroutines.delay

private val TimerColor = Color(0xFFFFB77C)
private val TimerContainer = Color(0xFF6B3B00)
private val TimerCard = Color(0xFF3A2410)

@Composable
fun IslandTheme(content: @Composable () -> Unit) {
    MaterialTheme(colorScheme = dynamicDarkColorScheme(LocalContext.current), content = content)
}

private enum class Mode { HIDDEN, IDLE, MEDIA_COMPACT, MEDIA_EXPANDED, CHARGING, TIMER, TIMER_EXPANDED, RINGING, ASSISTANT }

@Composable
fun IslandRoot(
    onMic: () -> Unit,
    onCloseAssistant: () -> Unit,
    onIdleTap: () -> Unit,
    onFullscreen: (Boolean) -> Unit,
) = IslandTheme {
    val media by IslandBus.media.collectAsState()
    val charging by IslandBus.charging.collectAsState()
    val timer by IslandBus.timer.collectAsState()
    val assistant by IslandBus.assistant.collectAsState()
    val ringing by IslandBus.timerRinging.collectAsState()
    val offset by IslandBus.offsetDp.collectAsState()
    val cutout by IslandBus.cutout.collectAsState()
    val isLandscape by IslandBus.landscape.collectAsState()
    val barsVisible by IslandBus.barsVisible.collectAsState()

    var expanded by remember { mutableStateOf(false) }
    var timerOpen by remember { mutableStateOf(false) }
    var now by remember { mutableLongStateOf(System.currentTimeMillis()) }
    var elapsed by remember { mutableLongStateOf(SystemClock.elapsedRealtime()) }
    LaunchedEffect(Unit) {
        while (true) {
            now = System.currentTimeMillis()
            elapsed = SystemClock.elapsedRealtime()
            delay(250)
        }
    }

    val chargingVisible = charging?.let { it.until > now } == true
    val timerActive = timer?.let { it.end > now } == true
    LaunchedEffect(timerActive) { if (!timerActive) IslandBus.timer.value = null }
    LaunchedEffect(media == null) { if (media == null) expanded = false }
    LaunchedEffect(expanded) { if (expanded) { delay(12_000); expanded = false } }
    LaunchedEffect(timerOpen) { if (timerOpen) { delay(10_000); timerOpen = false } }
    LaunchedEffect(timerActive) { if (!timerActive) timerOpen = false }

    val mode = when {
        assistant != null -> Mode.ASSISTANT
        ringing -> Mode.RINGING
        chargingVisible -> Mode.CHARGING
        media != null && expanded -> Mode.MEDIA_EXPANDED
        timerActive && timerOpen -> Mode.TIMER_EXPANDED
        timerActive -> Mode.TIMER
        media != null -> Mode.MEDIA_COMPACT
        else -> Mode.IDLE
    }
    // Querformat oder Vollbild-App (Video, Spiel, Kamera): Pille ausblenden.
    val landscape = isLandscape || !barsVisible

    val density = LocalDensity.current
    val pillH = 36.dp
    val holeW = with(density) { (cutout?.width() ?: 0).toDp() }.coerceAtLeast(14.dp)
    val holeCenter = with(density) { cutout?.centerY()?.toDp() } ?: 26.dp
    val top = (holeCenter - pillH / 2 + offset.dp).coerceAtLeast(0.dp)
    val wideW = min(LocalConfiguration.current.screenWidthDp.dp - 20.dp, 400.dp)
    val wide = (mode == Mode.MEDIA_EXPANDED || mode == Mode.ASSISTANT || mode == Mode.TIMER_EXPANDED || mode == Mode.RINGING) && !landscape

    // Ausgeklappt: Fenster bildschirmfüllend (ruckelfrei, Tippen daneben schließt).
    // Eingeklappt: Fenster nur so groß wie die Pille, damit der Rest bedienbar bleibt.
    var full by remember { mutableStateOf(false) }
    LaunchedEffect(wide) {
        if (wide) { full = true; onFullscreen(true) }
        else { delay(450); full = false; onFullscreen(false) }
    }
    val outer = if (full) {
        Modifier.fillMaxSize().pointerInput(mode) {
            detectTapGestures {
                when (mode) {
                    Mode.ASSISTANT -> onCloseAssistant()
                    Mode.RINGING -> TimerController.stopRinging()
                    else -> { expanded = false; timerOpen = false }
                }
            }
        }
    } else Modifier

    if (landscape) return@IslandTheme

    Box(outer, contentAlignment = Alignment.TopCenter) {
        Box(Modifier.padding(top = top)) {
            val corner by animateDpAsState(if (wide) 36.dp else pillH / 2, spring(0.75f, Spring.StiffnessMediumLow), label = "corner")
            Surface(
                color = Color.Black,
                shape = RoundedCornerShape(corner),
                modifier = Modifier.pointerInput(Unit) { detectTapGestures { } },
            ) {
                AnimatedContent(
                    targetState = mode,
                    transitionSpec = {
                        (fadeIn(tween(220, delayMillis = 90)) togetherWith fadeOut(tween(90)))
                            .using(SizeTransform(clip = true) { _, _ -> spring(0.8f, Spring.StiffnessMediumLow) })
                    },
                    label = "island",
                ) { m ->
                    when (m) {
                        Mode.ASSISTANT -> assistant?.let {
                            AssistantExpanded(it, timer.takeIf { timerActive }, now, wideW, onMic, onCloseAssistant)
                        } ?: IdlePill(holeW, onIdleTap)
                        Mode.CHARGING -> charging?.let { ChargingCompact(it.level, holeW) } ?: IdlePill(holeW, onIdleTap)
                        Mode.MEDIA_EXPANDED -> media?.let { MediaExpanded(it, elapsed, wideW) { expanded = false } }
                            ?: IdlePill(holeW, onIdleTap)
                        Mode.TIMER -> timer?.let { TimerCompact(it, now, holeW) { timerOpen = true } } ?: IdlePill(holeW, onIdleTap)
                        Mode.TIMER_EXPANDED -> timer?.let { TimerExpanded(it, now, wideW, onClose = { timerOpen = false }) }
                            ?: IdlePill(holeW, onIdleTap)
                        Mode.MEDIA_COMPACT -> media?.let { MediaCompact(it, holeW) { expanded = true } }
                            ?: IdlePill(holeW, onIdleTap)
                        Mode.RINGING -> RingingCard(wideW)
                        Mode.IDLE, Mode.HIDDEN -> IdlePill(holeW, onIdleTap)
                    }
                }
            }
        }
    }
}

/* ---------- Kompakt ---------- */

@Composable
private fun CompactPill(
    holeW: Dp,
    onClick: (() -> Unit)? = null,
    left: @Composable () -> Unit,
    right: @Composable () -> Unit,
) {
    val click = if (onClick != null) Modifier.clickable(role = Role.Button, onClick = onClick) else Modifier
    Row(
        click.height(36.dp).padding(horizontal = 5.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.width(62.dp), contentAlignment = Alignment.CenterStart) { left() }
        Spacer(Modifier.width(holeW + 12.dp))
        Box(Modifier.width(62.dp), contentAlignment = Alignment.CenterEnd) { right() }
    }
}

/** Ruhe: schmale Pille ums Kamera-Loch. Antippen startet den Assistenten. */
@Composable
private fun IdlePill(holeW: Dp, onClick: () -> Unit) {
    Box(
        Modifier.width(holeW + 44.dp).height(36.dp)
            .clickable(role = Role.Button, onClickLabel = "Assistent starten", onClick = onClick)
    )
}

@Composable
private fun TonalDot(icon: ImageVector, container: Color, onContainer: Color) {
    Box(
        Modifier.size(26.dp).clip(CircleShape).background(container),
        contentAlignment = Alignment.Center,
    ) { Icon(icon, null, tint = onContainer, modifier = Modifier.size(16.dp)) }
}

@Composable
private fun Ring(fraction: Float, color: Color, size: Dp = 20.dp, stroke: Dp = 3.dp) {
    val track = MaterialTheme.colorScheme.surfaceContainerHighest
    Canvas(Modifier.size(size)) {
        val s = stroke.toPx()
        val st = Stroke(s, cap = StrokeCap.Round)
        val inset = s / 2
        val arcSize = androidx.compose.ui.geometry.Size(this.size.width - s, this.size.height - s)
        drawArc(track, 0f, 360f, false, Offset(inset, inset), arcSize, style = st)
        drawArc(color, -90f, 360f * fraction.coerceIn(0f, 1f), false, Offset(inset, inset), arcSize, style = st)
    }
}

@Composable
private fun ValueText(text: String, color: Color) {
    Text(text, color = color, fontSize = 13.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, softWrap = false)
}

@Composable
private fun MediaCompact(m: MediaInfo, holeW: Dp, onClick: () -> Unit) {
    val cs = MaterialTheme.colorScheme
    CompactPill(holeW, onClick, left = { ArtCookie(m, 28.dp) }, right = {
        Box(Modifier.padding(end = 6.dp)) { EqBars(m.playing, cs.primary) }
    })
}

@Composable
private fun ChargingCompact(level: Int, holeW: Dp) {
    val cs = MaterialTheme.colorScheme
    CompactPill(holeW, left = { TonalDot(Icons.Rounded.Bolt, cs.tertiaryContainer, cs.onTertiaryContainer) }, right = {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            ValueText("$level%", cs.tertiary)
            Ring(level / 100f, cs.tertiary, 18.dp, 3.dp)
        }
    })
}

@Composable
private fun TimerCompact(t: TimerInfo, now: Long, holeW: Dp, onClick: () -> Unit) {
    val left = (t.end - now).coerceAtLeast(0)
    CompactPill(holeW, onClick, left = { TonalDot(Icons.Rounded.Timer, TimerContainer, Color(0xFFFFDCC2)) }, right = {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(5.dp)) {
            ValueText(fmt(left + 999), TimerColor)
            Ring(left.toFloat() / t.totalMs, TimerColor, 18.dp, 3.dp)
        }
    })
}

@Composable
private fun EqBars(playing: Boolean, color: Color) {
    val tr = rememberInfiniteTransition(label = "eq")
    Row(
        Modifier.height(16.dp),
        horizontalArrangement = Arrangement.spacedBy(2.dp),
        verticalAlignment = Alignment.Bottom,
    ) {
        listOf(520, 690, 430, 770).forEach { d ->
            val f by tr.animateFloat(0.3f, 1f, infiniteRepeatable(tween(d), RepeatMode.Reverse), label = "bar")
            Box(
                Modifier.width(3.dp).fillMaxHeight(if (playing) f else 0.3f)
                    .clip(RoundedCornerShape(2.dp)).background(color)
            )
        }
    }
}

@Composable
private fun ArtCookie(m: MediaInfo, size: Dp) {
    val cs = MaterialTheme.colorScheme
    val rot by rememberInfiniteTransition(label = "rot").animateFloat(
        0f, 360f, infiniteRepeatable(tween(14_000, easing = LinearEasing)), label = "r",
    )
    Box(Modifier.size(size), contentAlignment = Alignment.Center) {
        Box(
            Modifier.size(size)
                .graphicsLayer { rotationZ = if (m.playing) rot else 0f }
                .clip(Cookie12).background(cs.primaryContainer)
        )
        val art = m.art
        if (art != null) {
            Image(
                art.asImageBitmap(), null,
                contentScale = ContentScale.Crop,
                modifier = Modifier.size(size * 0.78f).clip(CircleShape),
            )
        } else {
            Icon(Icons.Rounded.MusicNote, null, tint = cs.onPrimaryContainer, modifier = Modifier.size(size * 0.45f))
        }
    }
}

/* ---------- Musik ausgeklappt ---------- */

@Composable
private fun MediaExpanded(m: MediaInfo, elapsed: Long, width: Dp, onCollapse: () -> Unit) {
    val cs = MaterialTheme.colorScheme
    val pos = m.currentPosition(elapsed)
    val tc = m.controller.transportControls
    Column(
        Modifier.width(width).padding(start = 16.dp, end = 16.dp, top = 10.dp, bottom = 18.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        Row(Modifier.fillMaxWidth().height(32.dp), verticalAlignment = Alignment.CenterVertically) {
            Box(
                Modifier.height(28.dp).clip(RoundedCornerShape(14.dp)).background(cs.surfaceContainer)
                    .padding(horizontal = 12.dp),
                contentAlignment = Alignment.Center,
            ) { Text(m.appLabel, color = cs.onSurfaceVariant, fontSize = 12.sp, fontWeight = FontWeight.Medium, maxLines = 1) }
            Spacer(Modifier.weight(1f))
            Box(
                Modifier.size(48.dp, 32.dp).clip(RoundedCornerShape(16.dp)).background(cs.surfaceContainer)
                    .clickable(role = Role.Button, onClickLabel = "Einklappen", onClick = onCollapse),
                contentAlignment = Alignment.Center,
            ) { Icon(Icons.Rounded.KeyboardArrowUp, "Einklappen", tint = cs.onSurfaceVariant) }
        }
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
            ArtCookie(m, 76.dp)
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    m.title, color = cs.onSurface, fontSize = 20.sp, fontWeight = FontWeight.SemiBold,
                    maxLines = 1, overflow = TextOverflow.Ellipsis,
                )
                Text(m.artist, color = cs.onSurfaceVariant, fontSize = 14.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
            val progress = if (m.duration > 0) pos.toFloat() / m.duration else 0f
            WavyProgress(progress, m.playing, cs.primary, cs.outlineVariant)
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                Text(fmt(pos), color = cs.onSurfaceVariant, fontSize = 12.sp)
                if (m.duration > 0) Text("−" + fmt(m.duration - pos), color = cs.onSurfaceVariant, fontSize = 12.sp)
            }
        }
        Row(
            Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            ShapeButton(
                Icons.Rounded.SkipPrevious, "Zurück", RoundedCornerShape(20.dp, 10.dp, 10.dp, 20.dp),
                cs.surfaceContainerHigh, cs.onSurface, Modifier.weight(1f),
            ) { tc.skipToPrevious() }
            val playCorner by animateDpAsState(if (m.playing) 18.dp else 28.dp, spring(0.5f), label = "play")
            ShapeButton(
                if (m.playing) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                if (m.playing) "Pause" else "Abspielen",
                RoundedCornerShape(playCorner), cs.primary, cs.onPrimary, Modifier.width(104.dp),
            ) { if (m.playing) tc.pause() else tc.play() }
            ShapeButton(
                Icons.Rounded.SkipNext, "Weiter", RoundedCornerShape(10.dp, 20.dp, 20.dp, 10.dp),
                cs.surfaceContainerHigh, cs.onSurface, Modifier.weight(1f),
            ) { tc.skipToNext() }
        }
    }
}

@Composable
private fun ShapeButton(
    icon: ImageVector,
    label: String,
    shape: Shape,
    bg: Color,
    fg: Color,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
) {
    Box(
        modifier.height(56.dp)
            .clip(shape).background(bg)
            .clickable(role = Role.Button, onClickLabel = label, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) { Icon(icon, label, tint = fg, modifier = Modifier.size(28.dp)) }
}

/* ---------- Assistent ---------- */

@Composable
private fun AssistantExpanded(
    a: AssistantInfo,
    timer: TimerInfo?,
    now: Long,
    width: Dp,
    onMic: () -> Unit,
    onClose: () -> Unit,
) {
    val cs = MaterialTheme.colorScheme
    val (accent, status) = when (a.phase) {
        Phase.LISTENING -> cs.primary to "Hört zu"
        Phase.THINKING -> cs.tertiary to "Denkt nach"
        Phase.ANSWER -> cs.secondary to "Erledigt"
        Phase.ERROR -> cs.error to "Hoppla"
    }
    Column(
        Modifier.width(width).padding(start = 16.dp, end = 16.dp, top = 10.dp, bottom = 16.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        Row(Modifier.fillMaxWidth().height(32.dp), verticalAlignment = Alignment.CenterVertically) {
            Row(
                Modifier.height(32.dp).clip(RoundedCornerShape(16.dp)).background(cs.surfaceContainer)
                    .padding(start = 6.dp, end = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Orb(a.phase, accent)
                Text(status, color = accent, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
            }
            Spacer(Modifier.weight(1f))
            Text("Assistent", color = cs.onSurfaceVariant, fontSize = 12.sp)
        }

        when (a.phase) {
            Phase.LISTENING -> {
                Text(
                    a.transcript.ifBlank { "Ich höre…" },
                    color = if (a.transcript.isBlank()) cs.onSurfaceVariant else cs.onSurface,
                    fontSize = 24.sp, lineHeight = 30.sp, fontWeight = FontWeight.Medium,
                    modifier = Modifier.padding(horizontal = 4.dp),
                )
                MicBars()
            }
            Phase.THINKING -> {
                Text("„${a.transcript}“", color = cs.onSurfaceVariant, fontSize = 15.sp, modifier = Modifier.padding(horizontal = 4.dp))
                ThinkingLines()
            }
            Phase.ANSWER -> {
                Text("„${a.transcript}“", color = cs.outline, fontSize = 13.sp, modifier = Modifier.padding(horizontal = 4.dp))
                if (timer != null) TimerCardView(timer, now)
                Text(a.answer, color = cs.onSurface, fontSize = 16.sp, lineHeight = 23.sp, modifier = Modifier.padding(horizontal = 4.dp))
            }
            Phase.ERROR -> {
                Text(a.answer, color = cs.error, fontSize = 16.sp, lineHeight = 23.sp, modifier = Modifier.padding(horizontal = 4.dp))
            }
        }

        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
            Box(
                Modifier.weight(1f).height(56.dp).clip(RoundedCornerShape(28.dp)).background(cs.surfaceContainer)
                    .clickable(role = Role.Button, onClickLabel = "Schließen", onClick = onClose),
                contentAlignment = Alignment.Center,
            ) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Icon(Icons.Rounded.Close, null, tint = cs.onSurfaceVariant)
                    Text("Schließen", color = cs.onSurfaceVariant, fontSize = 14.sp, fontWeight = FontWeight.Medium)
                }
            }
            val micCorner by animateDpAsState(if (a.phase == Phase.LISTENING) 18.dp else 28.dp, spring(0.5f), label = "mic")
            val micLabel = when (a.phase) {
                Phase.LISTENING -> "Fertig gesprochen"
                Phase.THINKING -> "Denkt nach"
                else -> "Nochmal fragen"
            }
            ShapeButton(Icons.Rounded.Mic, micLabel, RoundedCornerShape(micCorner), cs.primary, cs.onPrimary, Modifier.width(80.dp), onMic)
        }
    }
}

@Composable
private fun Orb(phase: Phase, color: Color) {
    val tr = rememberInfiniteTransition(label = "orb")
    val slow by tr.animateFloat(0f, 360f, infiniteRepeatable(tween(9000, easing = LinearEasing)), label = "slow")
    val fast by tr.animateFloat(0f, 360f, infiniteRepeatable(tween(1500)), label = "fast")
    val level by IslandBus.micLevel.collectAsState()
    val lv by animateFloatAsState(level, label = "lv")
    val shape: Shape = when (phase) {
        Phase.LISTENING -> Cookie12
        Phase.THINKING -> Sunny8
        else -> Flower5
    }
    Box(
        Modifier.size(24.dp).graphicsLayer {
            rotationZ = when (phase) { Phase.LISTENING -> slow; Phase.THINKING -> fast; else -> 0f }
            val s = if (phase == Phase.LISTENING) 0.85f + 0.3f * lv else 1f
            scaleX = s; scaleY = s
        }.clip(shape).background(color)
    )
}

@Composable
private fun MicBars() {
    val cs = MaterialTheme.colorScheme
    val level by IslandBus.micLevel.collectAsState()
    val lv by animateFloatAsState(level, spring(0.6f), label = "lvl")
    val tr = rememberInfiniteTransition(label = "bars")
    val pattern = listOf(.4f, .7f, 1f, .8f, .55f, .95f, .65f, 1f, .5f, .75f, .45f, .6f)
    val colors = listOf(cs.primary, cs.tertiary, cs.secondary)
    Row(
        Modifier.fillMaxWidth().height(48.dp),
        horizontalArrangement = Arrangement.spacedBy(5.dp, Alignment.CenterHorizontally),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        pattern.forEachIndexed { i, p ->
            val wob by tr.animateFloat(0.6f, 1f, infiniteRepeatable(tween(380 + i * 47), RepeatMode.Reverse), label = "w")
            val h = (0.18f + 0.82f * lv * p * wob).coerceIn(0.12f, 1f)
            Box(
                Modifier.width(5.dp).fillMaxHeight(h).clip(RoundedCornerShape(3.dp))
                    .background(colors[(i / 4) % colors.size])
            )
        }
    }
}

@Composable
private fun ThinkingLines() {
    val cs = MaterialTheme.colorScheme
    val a by rememberInfiniteTransition(label = "think").animateFloat(
        0.35f, 1f, infiniteRepeatable(tween(700), RepeatMode.Reverse), label = "a",
    )
    Column(Modifier.padding(horizontal = 4.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        listOf(0.88f, 0.64f, 0.4f).forEach { w ->
            Box(
                Modifier.fillMaxWidth(w).height(12.dp).graphicsLayer { alpha = a }
                    .clip(RoundedCornerShape(6.dp)).background(cs.surfaceContainerHigh)
            )
        }
    }
}

@Composable
private fun TimerExpanded(t: TimerInfo, now: Long, width: Dp, onClose: () -> Unit) {
    val cs = MaterialTheme.colorScheme
    val ctx = LocalContext.current
    Column(
        Modifier.width(width).padding(start = 16.dp, end = 16.dp, top = 10.dp, bottom = 16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        Row(Modifier.fillMaxWidth().height(32.dp), verticalAlignment = Alignment.CenterVertically) {
            Box(
                Modifier.height(28.dp).clip(RoundedCornerShape(14.dp)).background(cs.surfaceContainer)
                    .padding(horizontal = 12.dp),
                contentAlignment = Alignment.Center,
            ) { Text("Timer", color = TimerColor, fontSize = 12.sp, fontWeight = FontWeight.SemiBold) }
            Spacer(Modifier.weight(1f))
            Box(
                Modifier.size(48.dp, 32.dp).clip(RoundedCornerShape(16.dp)).background(cs.surfaceContainer)
                    .clickable(role = Role.Button, onClickLabel = "Einklappen", onClick = onClose),
                contentAlignment = Alignment.Center,
            ) { Icon(Icons.Rounded.KeyboardArrowUp, "Einklappen", tint = cs.onSurfaceVariant) }
        }
        TimerCardView(t, now)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Box(
                Modifier.weight(1f).height(52.dp).clip(RoundedCornerShape(26.dp)).background(cs.surfaceContainerHigh)
                    .clickable(role = Role.Button) { TimerController.add(ctx, 60_000) },
                contentAlignment = Alignment.Center,
            ) { Text("+1 Minute", color = cs.onSurface, fontSize = 14.sp, fontWeight = FontWeight.Medium) }
            Box(
                Modifier.weight(1f).height(52.dp).clip(RoundedCornerShape(26.dp)).background(TimerContainer)
                    .clickable(role = Role.Button) { TimerController.cancel(ctx); onClose() },
                contentAlignment = Alignment.Center,
            ) { Text("Stoppen", color = Color(0xFFFFDCC2), fontSize = 14.sp, fontWeight = FontWeight.Medium) }
        }
    }
}

@Composable
private fun RingingCard(width: Dp) {
    val pulse by rememberInfiniteTransition(label = "ring").animateFloat(
        0.9f, 1.1f, infiniteRepeatable(tween(450), RepeatMode.Reverse), label = "p",
    )
    Row(
        Modifier.width(width).padding(start = 16.dp, end = 12.dp, top = 12.dp, bottom = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        Box(
            Modifier.size(52.dp).graphicsLayer { scaleX = pulse; scaleY = pulse }
                .clip(Sunny8).background(TimerColor),
            contentAlignment = Alignment.Center,
        ) { Icon(Icons.Rounded.Timer, null, tint = Color(0xFF4A2800), modifier = Modifier.size(26.dp)) }
        Column(Modifier.weight(1f)) {
            Text("Timer ist um!", color = Color(0xFFFFDCC2), fontSize = 20.sp, fontWeight = FontWeight.SemiBold)
            Text("Antippen zum Stoppen", color = Color(0xFFE9C3A6), fontSize = 13.sp)
        }
        Box(
            Modifier.height(52.dp).clip(RoundedCornerShape(18.dp)).background(TimerColor)
                .clickable(role = Role.Button) { TimerController.stopRinging() }
                .padding(horizontal = 20.dp),
            contentAlignment = Alignment.Center,
        ) { Text("Stopp", color = Color(0xFF4A2800), fontSize = 16.sp, fontWeight = FontWeight.SemiBold) }
    }
}

@Composable
private fun TimerCardView(t: TimerInfo, now: Long) {
    val left = (t.end - now).coerceAtLeast(0)
    Row(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(28.dp)).background(TimerCard).padding(16.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        Box(contentAlignment = Alignment.Center) {
            Ring(left.toFloat() / t.totalMs, TimerColor, 60.dp, 6.dp)
            Icon(Icons.Rounded.Timer, null, tint = Color(0xFFFFDCC2), modifier = Modifier.size(24.dp))
        }
        Column {
            Text(fmt(left + 999), color = Color(0xFFFFDCC2), fontSize = 34.sp, fontWeight = FontWeight.SemiBold)
            Text("Läuft", color = Color(0xFFE9C3A6), fontSize = 13.sp)
        }
    }
}

private fun fmt(ms: Long): String {
    val total = (ms / 1000).coerceAtLeast(0)
    val h = total / 3600
    val m = (total % 3600) / 60
    val s = total % 60
    return if (h > 0) "%d:%02d:%02d".format(h, m, s) else "%d:%02d".format(m, s)
}
