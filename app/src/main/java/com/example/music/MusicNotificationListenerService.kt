package com.example.music

import android.content.ComponentName
import android.content.Context
import android.media.MediaMetadata
import android.media.session.MediaController
import android.media.session.MediaSessionManager
import android.media.session.PlaybackState
import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification
import java.util.concurrent.ConcurrentHashMap

/**
 * Listens to active media notifications and MediaSessions so currently playing songs
 * (Spotify, YouTube Music, Apple Music, JioSaavn, local players, etc.) are automatically
 * added as 1:1 square cards inside MY EXP's Music Experience section.
 *
 * Works alongside Share -> MY EXP and player broadcasts inside MusicPlaybackMonitor.
 */
class MusicNotificationListenerService : NotificationListenerService() {

    private var mediaSessionManager: MediaSessionManager? = null
    private val trackedControllers = ConcurrentHashMap<String, ControllerBinding>()

    private val sessionsChangedListener =
        MediaSessionManager.OnActiveSessionsChangedListener { controllers ->
            bindControllers(controllers.orEmpty())
            MusicPlaybackMonitor.ingestControllers(controllers.orEmpty())
        }

    override fun onListenerConnected() {
        super.onListenerConnected()
        val manager = getSystemService(Context.MEDIA_SESSION_SERVICE) as? MediaSessionManager ?: return
        mediaSessionManager = manager
        val component = ComponentName(this, MusicNotificationListenerService::class.java)
        runCatching {
            manager.addOnActiveSessionsChangedListener(sessionsChangedListener, component)
            val current = manager.getActiveSessions(component)
            bindControllers(current)
            MusicPlaybackMonitor.ingestControllers(current)
        }
    }

    override fun onListenerDisconnected() {
        clearControllerCallbacks()
        mediaSessionManager?.let { manager ->
            runCatching { manager.removeOnActiveSessionsChangedListener(sessionsChangedListener) }
        }
        mediaSessionManager = null
        super.onListenerDisconnected()
    }

    override fun onDestroy() {
        clearControllerCallbacks()
        mediaSessionManager?.let { manager ->
            runCatching { manager.removeOnActiveSessionsChangedListener(sessionsChangedListener) }
        }
        mediaSessionManager = null
        super.onDestroy()
    }

    override fun onNotificationPosted(sbn: StatusBarNotification?) {
        if (sbn == null) return
        MusicPlaybackMonitor.ingestStatusBarNotification(applicationContext, sbn)
    }

    private fun bindControllers(controllers: List<MediaController>) {
        val activeKeys = HashSet<String>(controllers.size)
        controllers.forEach { controller ->
            val pkg = controller.packageName.orEmpty()
            if (!MusicPlaybackMonitor.isMusicSourceAllowed(pkg)) return@forEach
            val key = "${pkg}_${controller.sessionToken.hashCode()}"
            activeKeys.add(key)
            if (!trackedControllers.containsKey(key)) {
                val callback = object : MediaController.Callback() {
                    override fun onMetadataChanged(metadata: MediaMetadata?) {
                        MusicPlaybackMonitor.ingestMediaControllerUpdate(controller)
                    }

                    override fun onPlaybackStateChanged(state: PlaybackState?) {
                        MusicPlaybackMonitor.ingestMediaControllerUpdate(controller)
                    }
                }
                runCatching {
                    controller.registerCallback(callback)
                    trackedControllers[key] = ControllerBinding(controller, callback)
                }
            }
        }
        val staleKeys = trackedControllers.keys.filter { it !in activeKeys }
        staleKeys.forEach { staleKey ->
            trackedControllers.remove(staleKey)?.let { binding ->
                runCatching { binding.controller.unregisterCallback(binding.callback) }
            }
        }
    }

    private fun clearControllerCallbacks() {
        trackedControllers.values.forEach { binding ->
            runCatching { binding.controller.unregisterCallback(binding.callback) }
        }
        trackedControllers.clear()
    }

    private data class ControllerBinding(
        val controller: MediaController,
        val callback: MediaController.Callback
    )
}
