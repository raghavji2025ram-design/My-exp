package com.example.music

import android.app.Notification
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.drawable.BitmapDrawable
import android.graphics.drawable.Drawable
import android.media.MediaMetadata
import android.media.session.MediaController
import android.media.session.MediaSession
import android.media.session.MediaSessionManager
import android.media.session.PlaybackState
import android.os.Build
import android.provider.Settings
import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification
import kotlinx.coroutines.channels.BufferOverflow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow

data class CapturedMediaTrack(
    val trackKey: String,
    val title: String,
    val artist: String,
    val album: String,
    val sourcePackage: String,
    val artworkBitmap: Bitmap?,
    val timestampMs: Long = System.currentTimeMillis()
) {
    val displayArtistLabel: String
        get() = listOf(artist.trim(), album.trim())
            .filter { it.isNotBlank() && !it.equals("unknown", ignoreCase = true) }
            .distinct()
            .joinToString(" • ")
}

object MusicNotificationMonitor {

    private val _capturedTracks = MutableSharedFlow<CapturedMediaTrack>(
        replay = 1,
        extraBufferCapacity = 24,
        onBufferOverflow = BufferOverflow.DROP_OLDEST
    )
    val capturedTracks: SharedFlow<CapturedMediaTrack> = _capturedTracks.asSharedFlow()

    private val _nowPlaying = MutableStateFlow<CapturedMediaTrack?>(null)
    val nowPlaying: StateFlow<CapturedMediaTrack?> = _nowPlaying.asStateFlow()

    fun isNotificationListenerEnabled(context: Context): Boolean {
        val component = ComponentName(context, MusicNotificationListenerService::class.java)
        val enabledListeners = runCatching {
            Settings.Secure.getString(
                context.contentResolver,
                "enabled_notification_listeners"
            )
        }.getOrNull().orEmpty()
        if (enabledListeners.isBlank()) return false
        val flatName = component.flattenToString()
        val shortName = component.flattenToShortString()
        return enabledListeners.split(':').any { entry ->
            val trimmed = entry.trim()
            trimmed.equals(flatName, ignoreCase = true) ||
                trimmed.equals(shortName, ignoreCase = true)
        }
    }

    fun openNotificationListenerSettings(context: Context) {
        val component = ComponentName(context, MusicNotificationListenerService::class.java)
        val specificIntent = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            Intent(Settings.ACTION_NOTIFICATION_LISTENER_DETAIL_SETTINGS).apply {
                putExtra(
                    Settings.EXTRA_NOTIFICATION_LISTENER_COMPONENT_NAME,
                    component.flattenToString()
                )
            }
        } else {
            null
        }
        val fallbackIntent = Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS)
        listOfNotNull(specificIntent, fallbackIntent).forEach { intent ->
            intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            val started = runCatching {
                context.startActivity(intent)
                true
            }.getOrDefault(false)
            if (started) return
        }
    }

    fun requestListenerRebindIfNeeded(context: Context) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N && isNotificationListenerEnabled(context)) {
            runCatching {
                NotificationListenerService.requestRebind(
                    ComponentName(context, MusicNotificationListenerService::class.java)
                )
            }
        }
    }

    fun syncFromActiveMediaSessions(context: Context): CapturedMediaTrack? {
        if (!isNotificationListenerEnabled(context)) {
            _nowPlaying.value = null
            return null
        }
        val sessionManager = context.getSystemService(Context.MEDIA_SESSION_SERVICE) as? MediaSessionManager
            ?: return null
        val component = ComponentName(context, MusicNotificationListenerService::class.java)
        val controllers = runCatching {
            sessionManager.getActiveSessions(component)
        }.getOrElse { emptyList() }
        return ingestControllers(controllers)
    }

    internal fun ingestControllers(controllers: List<MediaController>): CapturedMediaTrack? {
        var latestPlaying: CapturedMediaTrack? = null
        controllers.forEach { controller ->
            val pkg = controller.packageName.orEmpty()
            if (!isMusicSourceAllowed(pkg)) return@forEach
            val playbackState = controller.playbackState?.state
            if (!isActivelyPlayingState(playbackState)) return@forEach
            val metadata = controller.metadata ?: return@forEach
            val captured = extractTrackFromMetadata(
                packageName = pkg,
                metadata = metadata
            ) ?: return@forEach
            publishCapturedTrack(captured)
            if (latestPlaying == null) {
                latestPlaying = captured
            }
        }
        return latestPlaying
    }

    internal fun ingestMediaControllerUpdate(controller: MediaController): CapturedMediaTrack? {
        val pkg = controller.packageName.orEmpty()
        if (!isMusicSourceAllowed(pkg)) return null
        val playbackState = controller.playbackState?.state
        if (!isActivelyPlayingState(playbackState)) return null
        val metadata = controller.metadata ?: return null
        val captured = extractTrackFromMetadata(pkg, metadata) ?: return null
        publishCapturedTrack(captured)
        return captured
    }

    internal fun ingestStatusBarNotification(context: Context, sbn: StatusBarNotification): CapturedMediaTrack? {
        val pkg = sbn.packageName.orEmpty()
        if (!isMusicSourceAllowed(pkg)) return null
        val notification = sbn.notification ?: return null
        val extras = notification.extras ?: return null

        @Suppress("DEPRECATION")
        val mediaToken: MediaSession.Token? = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            extras.getParcelable(Notification.EXTRA_MEDIA_SESSION, MediaSession.Token::class.java)
        } else {
            extras.getParcelable(Notification.EXTRA_MEDIA_SESSION)
        }

        if (mediaToken != null) {
            val controller = runCatching { MediaController(context, mediaToken) }.getOrNull()
            if (controller != null) {
                val fromSession = ingestMediaControllerUpdate(controller)
                if (fromSession != null) return fromSession
                // Some players attach session + metadata without immediate STATE_PLAYING update on post
                val state = controller.playbackState?.state
                val metadata = controller.metadata
                if (metadata != null && (state == null || state == PlaybackState.STATE_BUFFERING || state == PlaybackState.STATE_PLAYING)) {
                    extractTrackFromMetadata(pkg, metadata)?.let { captured ->
                        publishCapturedTrack(captured)
                        return captured
                    }
                }
            }
        }

        val isMediaStyleNotification = mediaToken != null ||
            notification.category == Notification.CATEGORY_TRANSPORT ||
            extras.containsKey(Notification.EXTRA_TEMPLATE) &&
            extras.getString(Notification.EXTRA_TEMPLATE)?.contains("MediaStyle", ignoreCase = true) == true
        if (!isMediaStyleNotification) return null

        val rawTitle = extras.getCharSequence(Notification.EXTRA_TITLE)?.toString()?.trim().orEmpty()
        val rawArtist = extras.getCharSequence(Notification.EXTRA_TEXT)?.toString()?.trim().orEmpty()
        val rawAlbum = extras.getCharSequence(Notification.EXTRA_SUB_TEXT)?.toString()?.trim().orEmpty()
        val cleanTitle = cleanTrackField(rawTitle)
        if (cleanTitle.isBlank()) return null
        val cleanArtist = cleanTrackField(rawArtist)
        val cleanAlbum = cleanTrackField(rawAlbum)
        val artwork = runCatching {
            notification.getLargeIcon()?.loadDrawable(context)?.toSafeBitmap()
        }.getOrNull()

        val captured = CapturedMediaTrack(
            trackKey = buildMusicTrackKey(cleanTitle, cleanArtist),
            title = cleanTitle,
            artist = cleanArtist,
            album = cleanAlbum,
            sourcePackage = pkg,
            artworkBitmap = artwork
        )
        publishCapturedTrack(captured)
        return captured
    }

    internal fun publishCapturedTrack(track: CapturedMediaTrack) {
        _nowPlaying.value = track
        _capturedTracks.tryEmit(track)
    }

    internal fun extractTrackFromMetadata(
        packageName: String,
        metadata: MediaMetadata
    ): CapturedMediaTrack? {
        val rawTitle = metadata.getString(MediaMetadata.METADATA_KEY_TITLE)
            ?: metadata.getString(MediaMetadata.METADATA_KEY_DISPLAY_TITLE)
            ?: return null
        val cleanTitle = cleanTrackField(rawTitle)
        if (cleanTitle.isBlank()) return null

        val rawArtist = metadata.getString(MediaMetadata.METADATA_KEY_ARTIST)
            ?: metadata.getString(MediaMetadata.METADATA_KEY_ALBUM_ARTIST)
            ?: metadata.getString(MediaMetadata.METADATA_KEY_DISPLAY_SUBTITLE)
            ?: ""
        val rawAlbum = metadata.getString(MediaMetadata.METADATA_KEY_ALBUM)
            ?: metadata.getString(MediaMetadata.METADATA_KEY_DISPLAY_DESCRIPTION)
            ?: ""

        val cleanArtist = cleanTrackField(rawArtist)
        val cleanAlbum = cleanTrackField(rawAlbum)

        val artBitmap = metadata.getBitmap(MediaMetadata.METADATA_KEY_ALBUM_ART)
            ?: metadata.getBitmap(MediaMetadata.METADATA_KEY_ART)
            ?: metadata.getBitmap(MediaMetadata.METADATA_KEY_DISPLAY_ICON)

        return CapturedMediaTrack(
            trackKey = buildMusicTrackKey(cleanTitle, cleanArtist),
            title = cleanTitle,
            artist = cleanArtist,
            album = cleanAlbum,
            sourcePackage = packageName,
            artworkBitmap = artBitmap
        )
    }

    internal fun isActivelyPlayingState(state: Int?): Boolean {
        return state == PlaybackState.STATE_PLAYING || state == PlaybackState.STATE_BUFFERING
    }

    internal fun buildMusicTrackKey(title: String, artist: String): String {
        val normTitle = normalizeSegment(title)
        val normArtist = normalizeSegment(artist)
        return if (normArtist.isNotEmpty()) {
            "music_notif_${normTitle}_${normArtist}"
        } else {
            "music_notif_$normTitle"
        }
    }

    internal fun isMusicSourceAllowed(packageName: String): Boolean {
        val pkg = packageName.trim().lowercase()
        if (pkg.isBlank()) return false
        if (pkg in EXCLUDED_NON_MUSIC_PACKAGES) return false
        if (EXCLUDED_PACKAGE_PREFIXES.any { pkg.startsWith(it) }) return false
        return true
    }

    internal fun cleanTrackField(value: String): String {
        val trimmed = value.trim().replace(Regex("\\s+"), " ")
        if (trimmed.equals("null", ignoreCase = true) ||
            trimmed.equals("<unknown>", ignoreCase = true) ||
            trimmed.equals("unknown", ignoreCase = true)
        ) {
            return ""
        }
        return trimmed
    }

    private fun normalizeSegment(value: String): String {
        return value.lowercase().replace(Regex("[^a-z0-9]"), "")
    }

    private fun Drawable.toSafeBitmap(): Bitmap? {
        if (this is BitmapDrawable && bitmap != null && !bitmap.isRecycled) {
            return bitmap
        }
        val w = intrinsicWidth.coerceIn(64, 1024)
        val h = intrinsicHeight.coerceIn(64, 1024)
        val out = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(out)
        setBounds(0, 0, canvas.width, canvas.height)
        draw(canvas)
        return out
    }

    // Explicitly block non-music video/OTT/call/browser apps (YouTube Music IS allowed)
    private val EXCLUDED_NON_MUSIC_PACKAGES = setOf(
        "com.google.android.youtube",
        "com.google.android.youtube.tv",
        "com.netflix.mediaclient",
        "com.amazon.avod.thirdpartyclient",
        "in.startv.hotstar",
        "com.jio.media.ondemand",
        "com.crunchyroll.crunchyroid",
        "com.disney.disneyplus",
        "com.mxtech.videoplayer.ad",
        "com.mxtech.videoplayer.pro",
        "org.videolan.vlc",
        "com.whatsapp",
        "com.whatsapp.w4b",
        "com.google.android.dialer",
        "com.android.dialer",
        "com.samsung.android.dialer",
        "com.android.chrome",
        "org.mozilla.firefox",
        "com.microsoft.emmx",
        "com.instagram.android",
        "com.zhiliaoapp.musically"
    )

    private val EXCLUDED_PACKAGE_PREFIXES = listOf(
        "com.example" // Ignore MY EXP itself
    )
}
