package de.sirseagull.pixelisland.media

import android.content.ComponentName
import android.graphics.Bitmap
import android.media.MediaMetadata
import android.media.session.MediaController
import android.media.session.MediaSessionManager
import android.media.session.PlaybackState
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.service.notification.NotificationListenerService
import de.sirseagull.pixelisland.island.IslandBus
import de.sirseagull.pixelisland.island.MediaInfo

/**
 * Benachrichtigungszugriff: nur nötig, damit Android uns die laufenden
 * Mediensitzungen (Spotify, YouTube Music, …) verrät.
 */
class MediaListenerService : NotificationListenerService() {

    private var sessionManager: MediaSessionManager? = null
    private var current: MediaController? = null
    private val main = Handler(Looper.getMainLooper())

    private val callback = object : MediaController.Callback() {
        override fun onPlaybackStateChanged(state: PlaybackState?) = refresh()
        override fun onMetadataChanged(metadata: MediaMetadata?) = publish()
        override fun onSessionDestroyed() = refresh()
    }

    private val sessionsListener =
        MediaSessionManager.OnActiveSessionsChangedListener { list -> pick(list) }

    override fun onListenerConnected() {
        val msm = getSystemService(MediaSessionManager::class.java) ?: return
        sessionManager = msm
        val me = ComponentName(this, MediaListenerService::class.java)
        try {
            msm.addOnActiveSessionsChangedListener(sessionsListener, me, main)
            pick(msm.getActiveSessions(me))
        } catch (e: SecurityException) {
            IslandBus.media.value = null
        }
    }

    override fun onListenerDisconnected() {
        sessionManager?.removeOnActiveSessionsChangedListener(sessionsListener)
        current?.unregisterCallback(callback)
        current = null
        IslandBus.media.value = null
    }

    private fun refresh() {
        val msm = sessionManager ?: return publish()
        try {
            pick(msm.getActiveSessions(ComponentName(this, MediaListenerService::class.java)))
        } catch (e: SecurityException) {
            publish()
        }
    }

    private fun pick(list: List<MediaController>?) {
        val next = list?.firstOrNull { it.playbackState?.state == PlaybackState.STATE_PLAYING }
            ?: list?.firstOrNull { it.sessionToken == current?.sessionToken }
            ?: list?.firstOrNull()
        if (next?.sessionToken != current?.sessionToken) {
            current?.unregisterCallback(callback)
            current = next
            next?.registerCallback(callback, main)
        }
        publish()
    }

    private fun publish() {
        val c = current
        val md = c?.metadata
        val ps = c?.playbackState
        if (c == null || md == null || ps == null ||
            ps.state == PlaybackState.STATE_NONE ||
            ps.state == PlaybackState.STATE_STOPPED ||
            ps.state == PlaybackState.STATE_ERROR
        ) {
            IslandBus.media.value = null
            return
        }
        val title = md.getString(MediaMetadata.METADATA_KEY_TITLE)
            ?: md.getString(MediaMetadata.METADATA_KEY_DISPLAY_TITLE) ?: ""
        val artist = md.getString(MediaMetadata.METADATA_KEY_ARTIST)
            ?: md.getString(MediaMetadata.METADATA_KEY_ALBUM_ARTIST)
            ?: md.getString(MediaMetadata.METADATA_KEY_DISPLAY_SUBTITLE) ?: ""
        val art: Bitmap? = md.getBitmap(MediaMetadata.METADATA_KEY_ALBUM_ART)
            ?: md.getBitmap(MediaMetadata.METADATA_KEY_ART)
            ?: md.getBitmap(MediaMetadata.METADATA_KEY_DISPLAY_ICON)
        val label = try {
            packageManager.getApplicationLabel(
                packageManager.getApplicationInfo(c.packageName, 0)
            ).toString()
        } catch (e: Exception) {
            c.packageName
        }
        IslandBus.media.value = MediaInfo(
            title = title,
            artist = artist,
            appLabel = label,
            art = art,
            playing = ps.state == PlaybackState.STATE_PLAYING ||
                ps.state == PlaybackState.STATE_BUFFERING,
            position = ps.position,
            positionTime = if (ps.lastPositionUpdateTime > 0) ps.lastPositionUpdateTime else SystemClock.elapsedRealtime(),
            speed = if (ps.playbackSpeed == 0f) 1f else ps.playbackSpeed,
            duration = md.getLong(MediaMetadata.METADATA_KEY_DURATION),
            controller = c,
        )
    }
}
