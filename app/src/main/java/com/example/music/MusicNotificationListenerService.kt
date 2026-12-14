package com.example.music

import android.content.ComponentName
import android.content.Context
import android.media.MediaMetadata
import android.media.session.MediaController
import android.media.session.MediaSessionManager
import android.media.session.PlaybackState
import android.os.Handler
import android.os.Looper
import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification

/**
 * Listens to active music media notifications & MediaSession controllers in real time
 * so songs playing in Spotify, YT Music, Apple Music, JioSaavn, Samsung Music, etc.
 * are automatically captured for MY EXP's 1:1 Music Experience carousel.
 */
class MusicNotificationListenerService : NotificationListenerService() {

    private var mediaSessionManager: MediaSessionManager? = null
    private val mainHandler by lazy { Handler(Looper.getMainLooper()) }
    private val activeCallbacks = mutableListOf<Pair<MediaController, MediaController.Callback>>()

    private val sessionsChangedListener = MediaSessionManager.OnActiveSessionsChangedListener { controllers ->
        attachCallbacks(controllers.orEmpty())
        MusicNotificationMonitor.ingestControllers(controllers.orEmpty())
    }

    override fun onListenerConnected() {
        super.onListenerConnected()
        val manager = getSystemService(Context.MEDIA_SESSION_SERVICE) as? MediaSessionManager ?: return
        mediaSessionManager = manager
        val component = ComponentName(this, MusicNotificationListenerService::class.java)
        runCatching {
            manager.addOnActiveSessionsChangedListener(sessionsChangedListener, component, mainHandler)
        }
        val initialControllers = runCatching {
            manager.getActiveSessions(component)
        }.getOrElse { emptyList() }
        attachCallbacks(initialControllers)
        MusicNotificationMonitor.ingestControllers(initialControllers)
    }

    override fun onListenerDisconnected() {
        clearCallbacks()
        mediaSessionManager?.let { manager ->
            runCatching { manager.removeOnActiveSessionsChangedListener(sessionsChangedListener) }
        }
        mediaSessionManager = null
        super.onListenerDisconnected()
    }

    override fun onDestroy() {
        clearCallbacks()
        mediaSessionManager?.let { manager ->
            runCatching { manager.removeOnActiveSessionsChangedListener(sessionsChangedListener) }
        }
        mediaSessionManager = null
        super.onDestroy()
    }

    override fun onNotificationPosted(sbn: StatusBarNotification?) {
        if (sbn == null) return
        MusicNotificationMonitor.ingestStatusBarNotification(applicationContext, sbn)
    }

    private fun attachCallbacks(controllers: List<MediaController>) {
        clearCallbacks()
        controllers.forEach { controller ->
            if (!MusicNotificationMonitor.isMusicSourceAllowed(controller.packageName.orEmpty())) {
                return@forEach
            }
            val callback = object : MediaController.Callback() {
                override fun onMetadataChanged(metadata: MediaMetadata?) {
                    MusicNotificationMonitor.ingestMediaControllerUpdate(controller)
                }

                override fun onPlaybackStateChanged(state: PlaybackState?) {
                    MusicNotificationMonitor.ingestMediaControllerUpdate(controller)
                }

                override fun onSessionDestroyed() {
                    runCatching { controller.unregisterCallback(this) }
                }
            }
            runCatching {
                controller.registerCallback(callback, mainHandler)
                activeCallbacks.add(controller to callback)
            }
        }
    }

    private fun clearCallbacks() {
        activeCallbacks.forEach { (controller, callback) ->
            runCatching { controller.unregisterCallback(callback) }
        }
        activeCallbacks.clear()
    }
}
