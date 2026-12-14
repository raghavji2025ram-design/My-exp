package com.example.music

import android.app.Notification
import android.content.BroadcastReceiver
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.drawable.BitmapDrawable
import android.graphics.drawable.Drawable
import android.media.AudioManager
import android.media.MediaMetadata
import android.media.session.MediaController
import android.media.session.MediaSession
import android.media.session.MediaSessionManager
import android.media.session.PlaybackState
import android.os.Build
import android.provider.Settings
import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification
import androidx.core.content.ContextCompat
import java.io.BufferedReader
import java.io.InputStreamReader
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.channels.BufferOverflow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext
import org.json.JSONObject

data class CapturedMediaTrack(
    val trackKey: String,
    val title: String,
    val artist: String,
    val album: String,
    val sourcePackage: String,
    val artworkBitmap: Bitmap? = null,
    val artworkUrl: String? = null,
    val timestampMs: Long = System.currentTimeMillis()
) {
    val displayArtistLabel: String
        get() = listOf(artist.trim(), album.trim())
            .filter { it.isNotBlank() && !it.equals("unknown", ignoreCase = true) }
            .distinct()
            .joinToString(" • ")
}

/**
 * Unified music capture engine supporting ALL 3 capture paths simultaneously:
 * 1) Notification Panel / MediaSession reader via [MusicNotificationListenerService]
 * 2) Standard Android & Spotify "Device Broadcast Status" metadata broadcasts
 * 3) Direct "Share -> MY EXP" (ACTION_SEND text/plain) links & titles from Spotify, YT Music, Apple Music, etc.
 */
object MusicPlaybackMonitor {

    private val _capturedTracks = MutableSharedFlow<CapturedMediaTrack>(
        replay = 1,
        extraBufferCapacity = 24,
        onBufferOverflow = BufferOverflow.DROP_OLDEST
    )
    val capturedTracks: SharedFlow<CapturedMediaTrack> = _capturedTracks.asSharedFlow()

    private val _nowPlaying = MutableStateFlow<CapturedMediaTrack?>(null)
    val nowPlaying: StateFlow<CapturedMediaTrack?> = _nowPlaying.asStateFlow()

    @Volatile
    private var receiverRegistered = false
    private val registrationLock = Any()

    private val musicReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            if (intent == null) return
            parseBroadcastIntent(intent)?.let { track ->
                publishCapturedTrack(track)
            }
        }
    }

    fun ensureRegistered(context: Context) {
        if (receiverRegistered) return
        synchronized(registrationLock) {
            if (receiverRegistered) return
            val filter = IntentFilter().apply {
                MUSIC_BROADCAST_ACTIONS.forEach { addAction(it) }
            }
            runCatching {
                ContextCompat.registerReceiver(
                    context.applicationContext,
                    musicReceiver,
                    filter,
                    ContextCompat.RECEIVER_EXPORTED
                )
                receiverRegistered = true
            }
        }
    }

    fun isSystemMusicActive(context: Context): Boolean {
        val audioManager = context.getSystemService(Context.AUDIO_SERVICE) as? AudioManager
            ?: return false
        return runCatching { audioManager.isMusicActive }.getOrDefault(false)
    }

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
            return _nowPlaying.value
        }
        val sessionManager = context.getSystemService(Context.MEDIA_SESSION_SERVICE) as? MediaSessionManager
            ?: return _nowPlaying.value
        val component = ComponentName(context, MusicNotificationListenerService::class.java)
        val controllers = runCatching {
            sessionManager.getActiveSessions(component)
        }.getOrElse { emptyList() }
        return ingestControllers(controllers) ?: _nowPlaying.value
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

    internal fun isMusicSourceAllowed(packageName: String): Boolean {
        val pkg = packageName.trim().lowercase()
        if (pkg.isBlank()) return false
        if (pkg in EXCLUDED_NON_MUSIC_PACKAGES) return false
        if (EXCLUDED_PACKAGE_PREFIXES.any { pkg.startsWith(it) }) return false
        return true
    }

    internal fun parseBroadcastIntent(intent: Intent): CapturedMediaTrack? {
        val action = intent.action.orEmpty()
        if (action.isBlank()) return null

        val isPlayingExtraPresent = intent.hasExtra("playing") || intent.hasExtra("isplaying")
        val isPlaying = when {
            intent.hasExtra("playing") -> intent.getBooleanExtra("playing", true)
            intent.hasExtra("isplaying") -> intent.getBooleanExtra("isplaying", true)
            else -> true
        }
        if (isPlayingExtraPresent && !isPlaying) return null

        val rawTrack = intent.getStringExtra("track")
            ?: intent.getStringExtra("trackName")
            ?: intent.getStringExtra("title")
            ?: return null
        val cleanTitle = cleanTrackField(rawTrack)
        if (cleanTitle.isBlank()) return null

        val rawArtist = intent.getStringExtra("artist")
            ?: intent.getStringExtra("artistName")
            ?: ""
        val rawAlbum = intent.getStringExtra("album")
            ?: intent.getStringExtra("albumName")
            ?: ""

        val cleanArtist = cleanTrackField(rawArtist)
        val cleanAlbum = cleanTrackField(rawAlbum)
        val sourcePkg = action.substringBeforeLast('.', "broadcast")

        return CapturedMediaTrack(
            trackKey = buildMusicTrackKey(cleanTitle, cleanArtist),
            title = cleanTitle,
            artist = cleanArtist,
            album = cleanAlbum,
            sourcePackage = sourcePkg
        )
    }

    suspend fun resolveSharedMusicText(rawText: String): CapturedMediaTrack? = withContext(Dispatchers.IO) {
        val trimmed = rawText.trim()
        if (trimmed.isBlank()) return@withContext null

        val extractedUrl = extractFirstUrl(trimmed)
        if (extractedUrl != null) {
            val fromOembed = when {
                extractedUrl.contains("spotify.com", ignoreCase = true) ||
                    extractedUrl.contains("spotify.link", ignoreCase = true) -> {
                    fetchSpotifyTrackMetadata(extractedUrl)
                }
                extractedUrl.contains("youtube.com", ignoreCase = true) ||
                    extractedUrl.contains("youtu.be", ignoreCase = true) -> {
                    fetchYoutubeMusicMetadata(extractedUrl)
                }
                else -> fetchOpenGraphTrackMetadata(extractedUrl)
            }
            if (fromOembed != null) return@withContext fromOembed
        }

        parsePlainSharedText(trimmed, extractedUrl)
    }

    internal fun parsePlainSharedText(
        rawText: String,
        extractedUrl: String? = extractFirstUrl(rawText)
    ): CapturedMediaTrack? {
        var textWithoutUrl = rawText
        if (!extractedUrl.isNullOrBlank()) {
            textWithoutUrl = textWithoutUrl.replace(extractedUrl, " ")
        }
        textWithoutUrl = textWithoutUrl
            .replace(Regex("(?i)\\b(listen to|check out|now playing|shared from|on spotify|on youtube music|on apple music|watch)\\b"), " ")
            .replace(Regex("\\s+"), " ")
            .trim(' ', '-', '|', ':', '"', '“', '”', '\'')

        if (textWithoutUrl.isBlank()) return null

        val (title, artist) = splitSongAndArtist(textWithoutUrl)
        val cleanTitle = cleanTrackField(title)
        if (cleanTitle.isBlank()) return null
        val cleanArtist = cleanTrackField(artist)

        return CapturedMediaTrack(
            trackKey = buildMusicTrackKey(cleanTitle, cleanArtist),
            title = cleanTitle,
            artist = cleanArtist,
            album = "",
            sourcePackage = "share_intent"
        )
    }

    internal fun splitSongAndArtist(input: String): Pair<String, String> {
        val byMatch = Regex("^(.+?)\\s+by\\s+(.+)$", RegexOption.IGNORE_CASE).find(input)
        if (byMatch != null) {
            return byMatch.groupValues[1].trim() to byMatch.groupValues[2].trim()
        }
        val separators = listOf(" - ", " – ", " — ", " • ", " | ")
        for (sep in separators) {
            val idx = input.indexOf(sep)
            if (idx > 0 && idx + sep.length < input.length) {
                return input.substring(0, idx).trim() to input.substring(idx + sep.length).trim()
            }
        }
        return input.trim() to ""
    }

    internal fun extractFirstUrl(text: String): String? {
        return Regex("https?://\\S+").find(text)?.value?.trimEnd('.', ',', ';', ')')
    }

    private fun fetchSpotifyTrackMetadata(spotifyUrl: String): CapturedMediaTrack? {
        val encoded = URLEncoder.encode(spotifyUrl, "UTF-8")
        val oembedJson = runCatching {
            httpGet("https://open.spotify.com/oembed?url=$encoded")
        }.getOrNull()
        if (!oembedJson.isNullOrBlank()) {
            val parsed = parseSpotifyOembed(oembedJson)
            if (parsed != null) return parsed
        }
        return fetchOpenGraphTrackMetadata(spotifyUrl)
    }

    internal fun parseSpotifyOembed(jsonText: String): CapturedMediaTrack? {
        return runCatching {
            val obj = JSONObject(jsonText)
            val rawTitle = obj.optString("title").trim()
            val cleanTitle = cleanTrackField(rawTitle)
            if (cleanTitle.isBlank()) return null
            val rawAuthor = cleanTrackField(obj.optString("author_name"))
            val thumb = obj.optString("thumbnail_url").trim().takeIf { it.startsWith("http") }
            CapturedMediaTrack(
                trackKey = buildMusicTrackKey(cleanTitle, rawAuthor),
                title = cleanTitle,
                artist = rawAuthor,
                album = "",
                sourcePackage = "com.spotify.music",
                artworkUrl = thumb?.replace("http://", "https://")
            )
        }.getOrNull()
    }

    private fun fetchYoutubeMusicMetadata(ytUrl: String): CapturedMediaTrack? {
        val normalizedUrl = ytUrl.replace("music.youtube.com", "www.youtube.com")
        val encoded = URLEncoder.encode(normalizedUrl, "UTF-8")
        val oembedJson = runCatching {
            httpGet("https://www.youtube.com/oembed?url=$encoded&format=json")
        }.getOrNull() ?: return null
        return parseYoutubeOembed(oembedJson)
    }

    internal fun parseYoutubeOembed(jsonText: String): CapturedMediaTrack? {
        return runCatching {
            val obj = JSONObject(jsonText)
            val rawTitle = obj.optString("title")
                .replace(Regex("\\s*\\((Official\\s+(Music\\s+)?Video|Audio|Lyric\\s+Video|Lyrics)\\)", RegexOption.IGNORE_CASE), "")
                .trim()
            val rawArtist = obj.optString("author_name")
                .replace(Regex("\\s*-\\s*Topic$", RegexOption.IGNORE_CASE), "")
                .replace(Regex("\\s*VEVO$", RegexOption.IGNORE_CASE), "")
                .trim()
            val (parsedTitle, parsedArtist) = if (rawArtist.isBlank()) {
                splitSongAndArtist(rawTitle)
            } else {
                rawTitle to rawArtist
            }
            val cleanTitle = cleanTrackField(parsedTitle)
            if (cleanTitle.isBlank()) return null
            val cleanArtist = cleanTrackField(parsedArtist)
            val thumb = obj.optString("thumbnail_url").trim().takeIf { it.startsWith("http") }
            CapturedMediaTrack(
                trackKey = buildMusicTrackKey(cleanTitle, cleanArtist),
                title = cleanTitle,
                artist = cleanArtist,
                album = "",
                sourcePackage = "com.google.android.apps.youtube.music",
                artworkUrl = thumb?.replace("http://", "https://")
            )
        }.getOrNull()
    }

    private fun fetchOpenGraphTrackMetadata(pageUrl: String): CapturedMediaTrack? {
        val html = runCatching { httpGet(pageUrl) }.getOrNull() ?: return null
        return parseOpenGraphHtml(html)
    }

    internal fun parseOpenGraphHtml(html: String): CapturedMediaTrack? {
        val ogTitle = extractMetaContent(html, "og:title")
            ?: extractMetaContent(html, "twitter:title")
            ?: return null
        val cleaned = ogTitle
            .replace(Regex("\\s*[-|]\\s*(Spotify|Apple Music|YouTube Music|JioSaavn|Gaana|Shazam).*$", RegexOption.IGNORE_CASE), "")
            .trim()
        val (title, splitArtist) = splitSongAndArtist(cleaned)
        val cleanTitle = cleanTrackField(title)
        if (cleanTitle.isBlank()) return null

        val descArtist = extractMetaContent(html, "og:description").orEmpty()
            .substringBefore("·")
            .substringBefore("•")
            .trim()
        val cleanArtist = cleanTrackField(splitArtist.ifBlank { descArtist })
        val ogImage = (extractMetaContent(html, "og:image") ?: extractMetaContent(html, "twitter:image"))
            ?.trim()
            ?.takeIf { it.startsWith("http") }
            ?.replace("http://", "https://")

        return CapturedMediaTrack(
            trackKey = buildMusicTrackKey(cleanTitle, cleanArtist),
            title = cleanTitle,
            artist = cleanArtist,
            album = "",
            sourcePackage = "share_web",
            artworkUrl = ogImage
        )
    }

    private fun extractMetaContent(html: String, propertyName: String): String? {
        val escaped = Regex.escape(propertyName)
        val patternA = Regex(
            "<meta[^>]+(?:property|name)=[\"']$escaped[\"'][^>]+content=[\"']([^\"']+)[\"']",
            RegexOption.IGNORE_CASE
        )
        val patternB = Regex(
            "<meta[^>]+content=[\"']([^\"']+)[\"'][^>]+(?:property|name)=[\"']$escaped[\"']",
            RegexOption.IGNORE_CASE
        )
        return (patternA.find(html)?.groupValues?.getOrNull(1)
            ?: patternB.find(html)?.groupValues?.getOrNull(1))
            ?.replace("&amp;", "&")
            ?.replace("&#39;", "'")
            ?.replace("&quot;", "\"")
    }

    private fun httpGet(urlString: String): String {
        val connection = (URL(urlString).openConnection() as HttpURLConnection).apply {
            requestMethod = "GET"
            connectTimeout = 6_000
            readTimeout = 7_000
            setRequestProperty(
                "User-Agent",
                "Mozilla/5.0 (Linux; Android 14; Pixel 8) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/126.0.0.0 Mobile Safari/537.36"
            )
        }
        return try {
            val code = connection.responseCode
            if (code !in 200..299) ""
            else BufferedReader(InputStreamReader(connection.inputStream)).use { reader ->
                val sb = StringBuilder()
                val buf = CharArray(4096)
                var total = 0
                while (total < 120_000) {
                    val read = reader.read(buf)
                    if (read <= 0) break
                    sb.append(buf, 0, read)
                    total += read
                }
                sb.toString()
            }
        } finally {
            connection.disconnect()
        }
    }

    internal fun publishCapturedTrack(track: CapturedMediaTrack) {
        _nowPlaying.value = track
        _capturedTracks.tryEmit(track)
    }

    internal fun buildMusicTrackKey(title: String, artist: String): String {
        val normTitle = normalizeSegment(title)
        val normArtist = normalizeSegment(artist)
        return if (normArtist.isNotEmpty()) {
            "music_track_${normTitle}_${normArtist}"
        } else {
            "music_track_$normTitle"
        }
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

    private val MUSIC_BROADCAST_ACTIONS = listOf(
        "com.spotify.music.metadatachanged",
        "com.spotify.music.playbackstatechanged",
        "com.android.music.metadatachanged",
        "com.android.music.playstatechanged",
        "com.sec.android.app.music.metadatachanged",
        "com.sec.android.app.music.playstatechanged",
        "com.miui.player.metadatachanged",
        "com.htc.music.metadatachanged",
        "com.amazon.mp3.metadatachanged",
        "com.apple.android.music.metadatachanged",
        "fm.last.android.metadatachanged",
        "com.rdio.android.metadatachanged"
    )
}
