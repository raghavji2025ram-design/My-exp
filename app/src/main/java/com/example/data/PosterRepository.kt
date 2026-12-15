package com.example.data

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.ImageDecoder
import android.graphics.Paint
import android.graphics.Rect
import android.net.Uri
import android.os.Build
import android.provider.OpenableColumns
import com.example.model.AppLanguage
import com.example.model.AppThemeMode
import com.example.model.CategoryCollection
import com.example.model.DailyPackFrequency
import com.example.model.MediaCategory
import com.example.model.PackReason
import com.example.model.PosterCard
import com.example.model.PosterSettings
import com.example.model.RotationSpeed
import com.example.model.UserProfile
import com.example.model.WatchingCardSize
import com.example.model.normalizeCardRating
import com.example.model.sanitizeOneLineNote
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.BufferedInputStream
import java.io.BufferedOutputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.net.HttpURLConnection
import java.net.URL
import java.util.UUID
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream
import kotlin.math.roundToInt

/**
 * Local persistence repository backed by SharedPreferences (JSON) and resized JPEG files
 * in internal storage. Every storage read/write is wrapped in try/catch for resilience.
 */
class PosterRepository(private val context: Context) {

    private val prefs by lazy {
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
    }

    private val postersDir: File by lazy {
        File(context.filesDir, "posters").apply { if (!exists()) mkdirs() }
    }

    data class PersistedState(
        val activeCategory: MediaCategory,
        val categories: Map<MediaCategory, CategoryCollection>,
        val favorites: List<PosterCard>,
        val watching: List<PosterCard>,
        val favoritesCenterIndex: Int,
        val watchingCenterIndex: Int,
        val settings: PosterSettings,
        val userProfile: UserProfile = UserProfile(),
        val packedCategories: Set<MediaCategory> = emptySet(),
        val packReason: PackReason = PackReason.DAILY_PACK,
        val lastDailyPackDay: Long = -1L
    )

    fun loadState(): PersistedState {
        return try {
            val raw = prefs.getString(KEY_STATE, null)
            if (raw.isNullOrBlank()) {
                defaultState()
            } else {
                val root = JSONObject(raw)
                val settings = parseSettings(root.optJSONObject("settings"))
                val activeCategory = runCatching {
                    MediaCategory.valueOf(root.optString("activeCategory", MediaCategory.ANIME.name))
                }.getOrDefault(MediaCategory.ANIME)

                val categoriesObj = root.optJSONObject("categories")
                val categoryMap = linkedMapOf<MediaCategory, CategoryCollection>()
                if (categoriesObj != null) {
                    MediaCategory.entries.forEach { category ->
                        val catJson = categoriesObj.optJSONObject(category.name)
                        categoryMap[category] = if (catJson != null) {
                            parseCategoryCollection(catJson)
                        } else {
                            defaultCategoryCollection()
                        }
                    }
                } else {
                    // Migrate legacy single-collection state into Option 1 (Anime) so existing cards are preserved
                    val legacyFavs = parseCards(root.optJSONArray("favorites"))
                        .filterNot { it.isPlaceholder }
                    val legacyWatch = parseCards(root.optJSONArray("watching"))
                    val legacyFavIdx = if (legacyFavs.isEmpty()) 0 else {
                        root.optInt("favoritesCenterIndex", 0).coerceIn(0, legacyFavs.lastIndex)
                    }
                    val legacyWatchIdx = if (legacyWatch.isEmpty()) 0 else {
                        root.optInt("watchingCenterIndex", 0).coerceIn(0, legacyWatch.lastIndex)
                    }
                    categoryMap[MediaCategory.ANIME] = CategoryCollection(
                        favorites = legacyFavs,
                        watching = legacyWatch,
                        favoritesCenterIndex = legacyFavIdx,
                        watchingCenterIndex = legacyWatchIdx
                    )
                    MediaCategory.entries.filter { it != MediaCategory.ANIME }.forEach { category ->
                        categoryMap[category] = defaultCategoryCollection()
                    }
                }

                val activeCollection = categoryMap[activeCategory] ?: defaultCategoryCollection()
                val userProfile = parseUserProfile(root.optJSONObject("userProfile"))
                val packedCategories = parseCategorySet(root.optJSONArray("packedCategories"))
                val packReason = runCatching {
                    PackReason.valueOf(root.optString("packReason", PackReason.DAILY_PACK.name))
                }.getOrDefault(PackReason.DAILY_PACK)
                val lastDailyPackDay = root.optLong("lastDailyPackDay", -1L)
                PersistedState(
                    activeCategory = activeCategory,
                    categories = categoryMap,
                    favorites = activeCollection.favorites,
                    watching = activeCollection.watching,
                    favoritesCenterIndex = activeCollection.favoritesCenterIndex,
                    watchingCenterIndex = activeCollection.watchingCenterIndex,
                    settings = settings,
                    userProfile = userProfile,
                    packedCategories = packedCategories,
                    packReason = packReason,
                    lastDailyPackDay = lastDailyPackDay
                )
            }
        } catch (_: Exception) {
            defaultState()
        }
    }

    fun saveState(
        activeCategory: MediaCategory,
        categories: Map<MediaCategory, CategoryCollection>,
        settings: PosterSettings,
        userProfile: UserProfile = UserProfile(),
        packedCategories: Set<MediaCategory> = emptySet(),
        packReason: PackReason = PackReason.DAILY_PACK,
        lastDailyPackDay: Long = -1L
    ) {
        try {
            val activeCollection = categories[activeCategory] ?: CategoryCollection()
            val categoriesJson = JSONObject().apply {
                MediaCategory.entries.forEach { category ->
                    val col = categories[category] ?: defaultCategoryCollection()
                    put(category.name, serializeCategoryCollection(col))
                }
            }
            val packedArray = JSONArray().apply {
                packedCategories.forEach { put(it.name) }
            }
            val root = JSONObject().apply {
                put("activeCategory", activeCategory.name)
                put("categories", categoriesJson)
                put("favorites", serializeCards(activeCollection.favorites))
                put("watching", serializeCards(activeCollection.watching))
                put("favoritesCenterIndex", activeCollection.favoritesCenterIndex)
                put("watchingCenterIndex", activeCollection.watchingCenterIndex)
                put("settings", serializeSettings(settings))
                put("userProfile", serializeUserProfile(userProfile))
                put("packedCategories", packedArray)
                put("packReason", packReason.name)
                put("lastDailyPackDay", lastDailyPackDay)
            }
            prefs.edit().putString(KEY_STATE, root.toString()).apply()
            com.example.widget.MyExpWidgetProvider.requestUpdate(context)
        } catch (_: Exception) {
            // Gracefully ignore storage quota / serialization errors
        }
    }

    /**
     * Loads an image from a gallery Uri, draws/resizes it via Canvas to max 600px height
     * (or 1:1 square up to 600x600 when [squareCrop] is true), and encodes it as JPEG.
     */
    suspend fun saveResizedImage(
        uri: Uri,
        prefix: String,
        squareCrop: Boolean = false
    ): String? = withContext(Dispatchers.IO) {
        var decoded: Bitmap? = null
        try {
            decoded = decodeBitmapWithOrientation(uri) ?: return@withContext null
            if (squareCrop) {
                compressAndSaveSquareBitmap(decoded, prefix)
            } else {
                compressAndSaveBitmap(decoded, prefix)
            }
        } catch (_: Exception) {
            null
        } finally {
            decoded?.recycle()
        }
    }

    /**
     * Center-crops an in-memory [Bitmap] (such as notification album art) to a crisp 1:1 square
     * up to 600x600 and writes it as a local JPEG without mutating or recycling [bitmap].
     */
    suspend fun saveSquareCardBitmap(
        bitmap: Bitmap,
        prefix: String = "music"
    ): String? = withContext(Dispatchers.IO) {
        try {
            if (bitmap.isRecycled || bitmap.width <= 0 || bitmap.height <= 0) {
                return@withContext null
            }
            compressAndSaveSquareBitmap(bitmap, prefix)
        } catch (_: Exception) {
            null
        }
    }

    /**
     * Decodes a gallery photo, center-crops it to an exact 1:1 square, scales it to 360x360,
     * and saves it as a local JPEG for the user's profile avatar.
     */
    suspend fun saveSquareAvatarImage(uri: Uri): String? = withContext(Dispatchers.IO) {
        var decoded: Bitmap? = null
        var squared: Bitmap? = null
        try {
            decoded = decodeBitmapWithOrientation(uri) ?: return@withContext null
            val srcW = decoded.width.coerceAtLeast(1)
            val srcH = decoded.height.coerceAtLeast(1)
            val side = minOf(srcW, srcH)
            val cropLeft = (srcW - side) / 2
            val cropTop = (srcH - side) / 2
            val targetSize = minOf(side, AVATAR_SQUARE_SIZE)

            squared = Bitmap.createBitmap(targetSize, targetSize, Bitmap.Config.ARGB_8888).also { bmp ->
                val canvas = Canvas(bmp)
                val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
                canvas.drawBitmap(
                    decoded,
                    Rect(cropLeft, cropTop, cropLeft + side, cropTop + side),
                    Rect(0, 0, targetSize, targetSize),
                    paint
                )
            }

            val outFile = File(postersDir, "avatar_${UUID.randomUUID()}.jpg")
            FileOutputStream(outFile).use { stream ->
                squared.compress(Bitmap.CompressFormat.JPEG, AVATAR_JPEG_QUALITY, stream)
                stream.flush()
            }
            outFile.absolutePath
        } catch (_: Exception) {
            null
        } finally {
            squared?.recycle()
            decoded?.recycle()
        }
    }

    /**
     * Resolves a clean human-readable name from a picked photo URI, ignoring generic
     * camera/screenshot numeric filenames so UI can fall back to "Custom Poster".
     */
    suspend fun resolveDisplayName(uri: Uri): String = withContext(Dispatchers.IO) {
        try {
            var rawName: String? = null
            context.contentResolver.query(
                uri,
                arrayOf(OpenableColumns.DISPLAY_NAME),
                null,
                null,
                null
            )?.use { cursor ->
                if (cursor.moveToFirst()) {
                    val idx = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                    if (idx >= 0) {
                        rawName = cursor.getString(idx)
                    }
                }
            }
            val candidate = rawName
                ?.substringBeforeLast('.')
                ?.replace(Regex("[_\\-]+"), " ")
                ?.replace(Regex("\\s+"), " ")
                ?.trim()
                .orEmpty()
            val isGenericDeviceName = candidate.matches(
                Regex("^(img|pxl|dsc|mvimg|vid|screenshot|image|photo|media|download)?[\\s\\d]+$", RegexOption.IGNORE_CASE)
            )
            if (candidate.isNotBlank() && !isGenericDeviceName) candidate else ""
        } catch (_: Exception) {
            ""
        }
    }

    /**
     * Downloads (or reads from Coil's disk cache) a poster image from an HTTPS URL, downsamples
     * large sources cleanly, resizes to max 600px height, and saves a local JPEG in internal storage.
     */
    suspend fun saveResizedImageFromUrl(
        imageUrl: String,
        prefix: String = "search",
        squareCrop: Boolean = false
    ): String? = withContext(Dispatchers.IO) {
        if (!imageUrl.startsWith("https://")) return@withContext null
        var connection: HttpURLConnection? = null
        var decoded: Bitmap? = null
        try {
            val bytes: ByteArray? = readBytesFromCoilDiskCache(imageUrl) ?: run {
                connection = (URL(imageUrl).openConnection() as HttpURLConnection).apply {
                    connectTimeout = 6_000
                    readTimeout = 8_000
                    setRequestProperty(
                        "User-Agent",
                        "Mozilla/5.0 (Linux; Android 14; Pixel 8) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/126.0.0.0 Mobile Safari/537.36"
                    )
                }
                if (connection.responseCode !in 200..299) return@run null
                connection.inputStream.use { input ->
                    val baos = ByteArrayOutputStream(32 * 1024)
                    val buf = ByteArray(16384)
                    while (true) {
                        val read = input.read(buf)
                        if (read <= 0) break
                        baos.write(buf, 0, read)
                    }
                    baos.toByteArray()
                }
            }
            if (bytes == null || bytes.isEmpty()) return@withContext null
            decoded = decodeSampledByteArray(bytes) ?: return@withContext null
            if (squareCrop) {
                compressAndSaveSquareBitmap(decoded, prefix)
            } else {
                compressAndSaveBitmap(decoded, prefix)
            }
        } catch (_: Exception) {
            null
        } finally {
            decoded?.recycle()
            connection?.disconnect()
        }
    }

    /**
     * Decodes a bundled raw image/GIF resource with safe downsampling and saves a JPEG snapshot
     * in internal storage so backup, banner selection, and PNG export work uniformly.
     */
    suspend fun saveRawResourceSnapshot(
        resId: Int,
        prefix: String = "secret"
    ): String? = withContext(Dispatchers.IO) {
        var decoded: Bitmap? = null
        try {
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            context.resources.openRawResource(resId).use { stream ->
                BitmapFactory.decodeStream(stream, null, bounds)
            }
            val sampleSize = calculateInSampleSize(bounds.outHeight, MAX_IMAGE_HEIGHT)
            val opts = BitmapFactory.Options().apply { inSampleSize = sampleSize }
            decoded = context.resources.openRawResource(resId).use { stream ->
                BitmapFactory.decodeStream(stream, null, opts)
            } ?: return@withContext null
            compressAndSaveBitmap(decoded, prefix)
        } catch (_: Exception) {
            null
        } finally {
            decoded?.recycle()
        }
    }

    @OptIn(coil.annotation.ExperimentalCoilApi::class)
    private fun readBytesFromCoilDiskCache(imageUrl: String): ByteArray? {
        return runCatching {
            val snapshot = coil.Coil.imageLoader(context).diskCache?.openSnapshot(imageUrl)
                ?: return null
            snapshot.use { snap ->
                snap.data.toFile().readBytes().takeIf { it.isNotEmpty() }
            }
        }.getOrNull()
    }

    private fun decodeSampledByteArray(bytes: ByteArray): Bitmap? {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
        val sampleSize = calculateInSampleSize(bounds.outHeight, MAX_IMAGE_HEIGHT)
        val opts = BitmapFactory.Options().apply { inSampleSize = sampleSize }
        return BitmapFactory.decodeByteArray(bytes, 0, bytes.size, opts)
    }

    private fun compressAndSaveBitmap(decoded: Bitmap, prefix: String): String? {
        var scaled: Bitmap? = null
        return try {
            val srcW = decoded.width.coerceAtLeast(1)
            val srcH = decoded.height.coerceAtLeast(1)
            val targetH = if (srcH > MAX_IMAGE_HEIGHT) MAX_IMAGE_HEIGHT else srcH
            val targetW = ((srcW.toFloat() / srcH.toFloat()) * targetH).roundToInt().coerceAtLeast(1)

            val outputBitmap = if (targetH != srcH || targetW != srcW) {
                Bitmap.createBitmap(targetW, targetH, Bitmap.Config.ARGB_8888).also { canvasBmp ->
                    val canvas = Canvas(canvasBmp)
                    val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
                    canvas.drawBitmap(
                        decoded,
                        Rect(0, 0, srcW, srcH),
                        Rect(0, 0, targetW, targetH),
                        paint
                    )
                    scaled = canvasBmp
                }
            } else {
                decoded
            }

            val outFile = File(postersDir, "${prefix}_${UUID.randomUUID()}.jpg")
            FileOutputStream(outFile).use { stream ->
                outputBitmap.compress(Bitmap.CompressFormat.JPEG, JPEG_QUALITY, stream)
                stream.flush()
            }
            outFile.absolutePath
        } finally {
            if (scaled != null && scaled !== decoded) {
                scaled.recycle()
            }
        }
    }

    private fun compressAndSaveSquareBitmap(decoded: Bitmap, prefix: String): String? {
        var squared: Bitmap? = null
        return try {
            val srcW = decoded.width.coerceAtLeast(1)
            val srcH = decoded.height.coerceAtLeast(1)
            val side = minOf(srcW, srcH)
            val cropLeft = (srcW - side) / 2
            val cropTop = (srcH - side) / 2
            val targetSize = minOf(side, MAX_IMAGE_HEIGHT)

            squared = Bitmap.createBitmap(targetSize, targetSize, Bitmap.Config.ARGB_8888).also { bmp ->
                val canvas = Canvas(bmp)
                val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
                canvas.drawBitmap(
                    decoded,
                    Rect(cropLeft, cropTop, cropLeft + side, cropTop + side),
                    Rect(0, 0, targetSize, targetSize),
                    paint
                )
            }

            val outFile = File(postersDir, "${prefix}_${UUID.randomUUID()}.jpg")
            FileOutputStream(outFile).use { stream ->
                squared.compress(Bitmap.CompressFormat.JPEG, JPEG_QUALITY, stream)
                stream.flush()
            }
            outFile.absolutePath
        } finally {
            squared?.recycle()
        }
    }

    /**
     * Deletes image files in internal storage that are no longer referenced by any category card.
     */
    suspend fun pruneUnusedImages(
        categories: Map<MediaCategory, CategoryCollection>,
        extraProtectedPaths: Set<String> = emptySet()
    ) = withContext(Dispatchers.IO) {
        try {
            val activePaths = buildSet {
                addAll(extraProtectedPaths)
                categories.values.forEach { collection ->
                    collection.favorites.forEach { card ->
                        card.frontPath?.let(::add)
                        card.backPath?.let(::add)
                    }
                    collection.watching.forEach { card ->
                        card.frontPath?.let(::add)
                        card.backPath?.let(::add)
                    }
                }
            }
            postersDir.listFiles()?.forEach { file ->
                if (file.isFile && file.absolutePath !in activePaths) {
                    file.delete()
                }
            }
        } catch (_: Exception) {
            // Safe ignore
        }
    }

    private fun isRealBackupCard(card: PosterCard): Boolean {
        return !card.isPlaceholder && (
            !card.frontPath.isNullOrBlank() ||
                !card.backPath.isNullOrBlank() ||
                card.title.isNotBlank() ||
                !card.sourceResultId.isNullOrBlank()
            )
    }

    /**
     * Exports all cards (across Anime/Series/Movie/Animated/Music), user profile + avatar/banner,
     * and app settings into an AES-256-GCM encrypted `.myexp` vault (or ZIP archive) at [destinationUri].
     * Writes atomically so failed exports never leave corrupted 0-byte files.
     * Returns the total number of exported real cards, or -1 if export failed.
     */
    suspend fun exportBackup(
        destinationUri: Uri,
        favorites: List<PosterCard>,
        watching: List<PosterCard>,
        settings: PosterSettings,
        activeCategory: MediaCategory = MediaCategory.ANIME,
        categories: Map<MediaCategory, CategoryCollection>? = null,
        userProfile: UserProfile? = null,
        customPassword: String = "",
        encryptVault: Boolean = true
    ): Int = withContext(Dispatchers.IO) {
        try {
            val imageMap = linkedMapOf<String, String>() // localPath -> archiveEntryName
            fun registerImage(path: String?): String {
                if (path.isNullOrBlank()) return ""
                val file = File(path)
                if (!file.exists() || !file.isFile) return ""
                return imageMap.getOrPut(path) {
                    val safeName = file.name.replace(Regex("[^A-Za-z0-9._-]"), "_")
                    "images/img_${imageMap.size + 1}_$safeName"
                }
            }

            fun serializeBackupCards(cards: List<PosterCard>): JSONArray {
                val array = JSONArray()
                cards.filter { isRealBackupCard(it) }.forEach { card ->
                    val obj = JSONObject().apply {
                        put("id", card.id)
                        put("title", card.title)
                        put("frontAsset", registerImage(card.frontPath))
                        put("backAsset", registerImage(card.backPath))
                        put("sourceWatchingId", card.sourceWatchingId ?: "")
                        put("sourceResultId", card.sourceResultId ?: "")
                        put("releaseYear", card.releaseYear)
                        put("activeSeason", card.safeActiveSeason)
                        put("seasonCount", card.safeSeasonCount)
                        put("seasonEpisodes", serializeSeasonEpisodes(card.seasonEpisodes))
                        normalizeCardRating(card.rating)?.let { put("rating", it.toDouble()) }
                        put("oneLineNote", sanitizeOneLineNote(card.oneLineNote))
                    }
                    array.put(obj)
                }
                return array
            }

            val categoriesJson = JSONObject()
            var totalExported = 0
            if (!categories.isNullOrEmpty()) {
                MediaCategory.entries.forEach { cat ->
                    val col = categories[cat] ?: CategoryCollection()
                    val realFavs = col.favorites.filter { isRealBackupCard(it) }
                    val realWatch = col.watching.filter { isRealBackupCard(it) }
                    totalExported += realFavs.size + realWatch.size
                    categoriesJson.put(
                        cat.name,
                        JSONObject().apply {
                            put("favorites", serializeBackupCards(realFavs))
                            put("watching", serializeBackupCards(realWatch))
                        }
                    )
                }
            } else {
                totalExported = favorites.count { isRealBackupCard(it) } +
                    watching.count { isRealBackupCard(it) }
            }

            val profileJson = userProfile?.let { profile ->
                JSONObject().apply {
                    put("firstName", profile.firstName)
                    put("lastName", profile.lastName)
                    put("avatarAsset", registerImage(profile.avatarPath))
                    put("bannerCardId", profile.bannerCardId ?: "")
                    put("bannerImageAsset", registerImage(profile.bannerImagePath))
                    put("isRegistered", profile.isRegistered)
                    put("hasPromptedRegister", profile.hasPromptedRegister)
                }
            }

            val manifest = JSONObject().apply {
                put("format", BACKUP_FORMAT)
                put("schemaVersion", BACKUP_VAULT_SCHEMA_VERSION)
                put("exportedAt", System.currentTimeMillis())
                put("activeCategory", activeCategory.name)
                put("totalCardsCount", totalExported)
                put("favorites", serializeBackupCards(favorites))
                put("watching", serializeBackupCards(watching))
                if (categoriesJson.length() > 0) {
                    put("categories", categoriesJson)
                }
                put("settings", serializeSettings(settings))
                if (profileJson != null) {
                    put("userProfile", profileJson)
                }
            }

            // Build complete ZIP payload into buffer first so SAF destination is only written once valid
            val zipBaos = ByteArrayOutputStream()
            ZipOutputStream(BufferedOutputStream(zipBaos)).use { zip ->
                val manifestBytes = manifest.toString().toByteArray(Charsets.UTF_8)
                zip.putNextEntry(ZipEntry(BACKUP_MANIFEST_NAME))
                zip.write(manifestBytes)
                zip.closeEntry()

                val integrityDigest = BackupCryptoEngine.sha256Hex(manifestBytes)
                    .toByteArray(Charsets.UTF_8)
                zip.putNextEntry(ZipEntry(BACKUP_INTEGRITY_NAME))
                zip.write(integrityDigest)
                zip.closeEntry()

                val buffer = ByteArray(16384)
                imageMap.forEach { (localPath, entryName) ->
                    val sourceFile = File(localPath)
                    if (sourceFile.exists() && sourceFile.isFile) {
                        zip.putNextEntry(ZipEntry(entryName))
                        BufferedInputStream(FileInputStream(sourceFile), buffer.size).use { input ->
                            while (true) {
                                val read = input.read(buffer)
                                if (read <= 0) break
                                zip.write(buffer, 0, read)
                            }
                        }
                        zip.closeEntry()
                    }
                }
                zip.finish()
            }

            val rawArchiveBytes = zipBaos.toByteArray()
            val finalBytes = if (encryptVault) {
                BackupCryptoEngine.encrypt(rawArchiveBytes, customPassword)
            } else {
                rawArchiveBytes
            }

            val outputStream = context.contentResolver.openOutputStream(destinationUri, "w")
                ?: context.contentResolver.openOutputStream(destinationUri)
                ?: return@withContext -1

            outputStream.use { stream ->
                stream.write(finalBytes)
                stream.flush()
            }

            totalExported
        } catch (_: Exception) {
            runCatching {
                android.provider.DocumentsContract.deleteDocument(context.contentResolver, destinationUri)
            }
            -1
        }
    }

    data class ImportedBackup(
        val favorites: List<PosterCard>,
        val watching: List<PosterCard>,
        val categories: Map<MediaCategory, CategoryCollection>? = null,
        val userProfile: UserProfile? = null,
        val settings: PosterSettings? = null,
        val envelopeType: BackupEnvelopeType = BackupEnvelopeType.LEGACY_ZIP
    )

    data class BackupFileInspection(
        val envelopeType: BackupEnvelopeType,
        val sizeBytes: Long
    )

    sealed interface BackupImportOutcome {
        data class Success(val backup: ImportedBackup) : BackupImportOutcome
        data object WrongPassword : BackupImportOutcome
        data object InvalidFile : BackupImportOutcome
    }

    suspend fun inspectBackupFile(sourceUri: Uri): BackupFileInspection = withContext(Dispatchers.IO) {
        try {
            val bytes = readUriBytes(sourceUri)
                ?: return@withContext BackupFileInspection(BackupEnvelopeType.INVALID, 0L)
            BackupFileInspection(
                envelopeType = BackupCryptoEngine.inspectEnvelope(bytes),
                sizeBytes = bytes.size.toLong()
            )
        } catch (_: Exception) {
            BackupFileInspection(BackupEnvelopeType.INVALID, 0L)
        }
    }

    /**
     * Imports either an AES-256-GCM encrypted `.myexp` vault or a legacy unencrypted `.zip` backup.
     * Supports optional user passphrase, validates SHA-256 manifest integrity when present,
     * extracts images cleanly, and rolls back temp files on any error.
     */
    suspend fun importBackupWithOutcome(
        sourceUri: Uri,
        customPassword: String = ""
    ): BackupImportOutcome = withContext(Dispatchers.IO) {
        val extractedImages = mutableMapOf<String, String>() // normalized zipEntryName -> newLocalPath
        var manifestBytes: ByteArray? = null
        var recordedSha256: String? = null
        try {
            val rawBytes = readUriBytes(sourceUri) ?: return@withContext BackupImportOutcome.InvalidFile
            val decryptResult = BackupCryptoEngine.decrypt(rawBytes, customPassword)
            val plainZipBytes: ByteArray
            val envelopeType: BackupEnvelopeType
            when (decryptResult) {
                is BackupDecryptResult.WrongPassword -> return@withContext BackupImportOutcome.WrongPassword
                is BackupDecryptResult.InvalidOrCorrupted -> return@withContext BackupImportOutcome.InvalidFile
                is BackupDecryptResult.Success -> {
                    plainZipBytes = decryptResult.plainZipBytes
                    envelopeType = decryptResult.envelopeType
                }
            }

            java.io.ByteArrayInputStream(plainZipBytes).use { bais ->
                ZipInputStream(BufferedInputStream(bais)).use { zip ->
                    val buffer = ByteArray(16384)
                    while (true) {
                        val entry = zip.nextEntry ?: break
                        val normalizedName = entry.name
                            .replace('\\', '/')
                            .removePrefix("./")
                            .trimStart('/')
                        if (!entry.isDirectory && !normalizedName.contains("..")) {
                            when {
                                normalizedName == BACKUP_MANIFEST_NAME -> {
                                    manifestBytes = readZipEntryBytes(zip, buffer)
                                }
                                normalizedName == BACKUP_INTEGRITY_NAME -> {
                                    recordedSha256 = readZipEntryBytes(zip, buffer)
                                        .toString(Charsets.UTF_8)
                                        .trim()
                                }
                                normalizedName.startsWith("images/") -> {
                                    val safeBase = File(normalizedName).name
                                        .ifBlank { "img.jpg" }
                                        .replace(Regex("[^A-Za-z0-9._-]"), "_")
                                    val outFile = File(postersDir, "imp_${UUID.randomUUID()}_$safeBase")
                                    BufferedOutputStream(FileOutputStream(outFile)).use { out ->
                                        while (true) {
                                            val read = zip.read(buffer)
                                            if (read <= 0) break
                                            out.write(buffer, 0, read)
                                        }
                                    }
                                    if (outFile.length() > 0L) {
                                        extractedImages[normalizedName] = outFile.absolutePath
                                    } else {
                                        outFile.delete()
                                    }
                                }
                            }
                        }
                        zip.closeEntry()
                    }
                }
            }

            val actualManifestBytes = manifestBytes ?: run {
                cleanupExtracted(extractedImages)
                return@withContext BackupImportOutcome.InvalidFile
            }
            if (!recordedSha256.isNullOrBlank()) {
                val actualSha = BackupCryptoEngine.sha256Hex(actualManifestBytes)
                if (!actualSha.equals(recordedSha256, ignoreCase = true)) {
                    cleanupExtracted(extractedImages)
                    return@withContext BackupImportOutcome.InvalidFile
                }
            }

            val root = JSONObject(actualManifestBytes.toString(Charsets.UTF_8))
            if (root.optString("format") != BACKUP_FORMAT) {
                cleanupExtracted(extractedImages)
                return@withContext BackupImportOutcome.InvalidFile
            }

            fun resolveAssetPath(assetName: String): String? {
                if (assetName.isBlank()) return null
                val normalized = assetName.replace('\\', '/').removePrefix("./").trimStart('/')
                return extractedImages[normalized]?.takeIf { File(it).exists() }
            }

            fun parseBackupCards(array: JSONArray?): List<PosterCard> {
                if (array == null) return emptyList()
                val result = ArrayList<PosterCard>(array.length())
                for (i in 0 until array.length()) {
                    val obj = array.optJSONObject(i) ?: continue
                    val frontAsset = obj.optString("frontAsset").ifBlank { obj.optString("frontPath") }
                    val backAsset = obj.optString("backAsset").ifBlank { obj.optString("backPath") }
                    val episodes = parseSeasonEpisodes(obj.optJSONObject("seasonEpisodes"))
                    val parsedActiveSeason = obj.optInt("activeSeason", 1).coerceIn(1, PosterCard.MAX_SEASONS)
                    val parsedSeasonCount = obj.optInt("seasonCount", PosterCard.DEFAULT_SEASONS)
                        .coerceIn(PosterCard.DEFAULT_SEASONS, PosterCard.MAX_SEASONS)
                    val parsedRating = if (obj.has("rating") && !obj.isNull("rating")) {
                        normalizeCardRating(obj.optDouble("rating", -1.0).toFloat())
                    } else {
                        null
                    }
                    val parsedCard = PosterCard(
                        id = obj.optString("id").ifBlank { UUID.randomUUID().toString() },
                        title = obj.optString("title", ""),
                        frontPath = resolveAssetPath(frontAsset),
                        backPath = resolveAssetPath(backAsset),
                        isPlaceholder = false,
                        sourceWatchingId = obj.optString("sourceWatchingId").takeIf { it.isNotBlank() },
                        sourceResultId = obj.optString("sourceResultId").takeIf { it.isNotBlank() },
                        releaseYear = obj.optString("releaseYear", ""),
                        activeSeason = parsedActiveSeason,
                        seasonCount = maxOf(parsedSeasonCount, parsedActiveSeason, episodes.keys.maxOrNull() ?: 1),
                        seasonEpisodes = episodes,
                        rating = parsedRating,
                        oneLineNote = sanitizeOneLineNote(obj.optString("oneLineNote", ""))
                    )
                    if (isRealBackupCard(parsedCard)) {
                        result.add(parsedCard)
                    }
                }
                return result
            }

            val importedFavorites = parseBackupCards(root.optJSONArray("favorites"))
            val importedWatching = parseBackupCards(root.optJSONArray("watching"))
            val categoriesJson = root.optJSONObject("categories")
            val importedCategories = if (categoriesJson != null) {
                linkedMapOf<MediaCategory, CategoryCollection>().apply {
                    MediaCategory.entries.forEach { cat ->
                        val catJson = categoriesJson.optJSONObject(cat.name)
                        this[cat] = if (catJson != null) {
                            CategoryCollection(
                                favorites = parseBackupCards(catJson.optJSONArray("favorites")),
                                watching = parseBackupCards(catJson.optJSONArray("watching"))
                            )
                        } else {
                            CategoryCollection()
                        }
                    }
                }
            } else {
                null
            }

            val profileJson = root.optJSONObject("userProfile")
            val importedProfile = if (profileJson != null) {
                val restoredBannerCardId = profileJson.optString("bannerCardId").takeIf { it.isNotBlank() }
                val remappedBannerPath = resolveAssetPath(profileJson.optString("bannerImageAsset"))
                    ?: restoredBannerCardId?.let { id ->
                        val allFavs = importedCategories?.values?.flatMap { it.favorites } ?: importedFavorites
                        allFavs.firstOrNull { it.id == id }?.let { it.frontPath ?: it.backPath }
                    }
                UserProfile(
                    firstName = profileJson.optString("firstName", ""),
                    lastName = profileJson.optString("lastName", ""),
                    avatarPath = resolveAssetPath(profileJson.optString("avatarAsset")),
                    bannerCardId = restoredBannerCardId,
                    bannerImagePath = remappedBannerPath,
                    isRegistered = profileJson.optBoolean("isRegistered", false),
                    hasPromptedRegister = profileJson.optBoolean("hasPromptedRegister", false)
                )
            } else {
                null
            }

            val importedSettings = root.optJSONObject("settings")?.let { parseSettings(it) }

            BackupImportOutcome.Success(
                ImportedBackup(
                    favorites = importedFavorites,
                    watching = importedWatching,
                    categories = importedCategories,
                    userProfile = importedProfile,
                    settings = importedSettings,
                    envelopeType = envelopeType
                )
            )
        } catch (_: Exception) {
            cleanupExtracted(extractedImages)
            BackupImportOutcome.InvalidFile
        }
    }

    /**
     * Backward-compatible wrapper returning [ImportedBackup] or null on failure.
     */
    suspend fun importBackup(
        sourceUri: Uri,
        customPassword: String = ""
    ): ImportedBackup? {
        return when (val outcome = importBackupWithOutcome(sourceUri, customPassword)) {
            is BackupImportOutcome.Success -> outcome.backup
            else -> null
        }
    }

    private fun readUriBytes(uri: Uri): ByteArray? {
        val stream = context.contentResolver.openInputStream(uri) ?: return null
        return stream.use { input ->
            val baos = ByteArrayOutputStream()
            val buffer = ByteArray(16384)
            while (true) {
                val read = input.read(buffer)
                if (read <= 0) break
                baos.write(buffer, 0, read)
            }
            baos.toByteArray()
        }
    }

    private fun readZipEntryBytes(zip: ZipInputStream, buffer: ByteArray): ByteArray {
        val baos = ByteArrayOutputStream()
        while (true) {
            val read = zip.read(buffer)
            if (read <= 0) break
            baos.write(buffer, 0, read)
        }
        return baos.toByteArray()
    }

    private fun cleanupExtracted(extractedImages: Map<String, String>) {
        extractedImages.values.forEach { runCatching { File(it).delete() } }
    }

    private fun decodeBitmapWithOrientation(uri: Uri): Bitmap? {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            val source = ImageDecoder.createSource(context.contentResolver, uri)
            ImageDecoder.decodeBitmap(source) { decoder, info, _ ->
                decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
                val h = info.size.height
                val w = info.size.width
                if (h > MAX_IMAGE_HEIGHT && h > 0) {
                    val targetW = ((w.toFloat() / h.toFloat()) * MAX_IMAGE_HEIGHT).roundToInt().coerceAtLeast(1)
                    decoder.setTargetSize(targetW, MAX_IMAGE_HEIGHT)
                }
            }
        } else {
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            context.contentResolver.openInputStream(uri)?.use { stream ->
                BitmapFactory.decodeStream(stream, null, bounds)
            }
            val sampleSize = calculateInSampleSize(bounds.outHeight, MAX_IMAGE_HEIGHT)
            val opts = BitmapFactory.Options().apply { inSampleSize = sampleSize }
            context.contentResolver.openInputStream(uri)?.use { stream ->
                BitmapFactory.decodeStream(stream, null, opts)
            }
        }
    }

    private fun calculateInSampleSize(height: Int, reqHeight: Int): Int {
        var inSampleSize = 1
        if (height > reqHeight) {
            val halfHeight = height / 2
            while (halfHeight / inSampleSize >= reqHeight) {
                inSampleSize *= 2
            }
        }
        return inSampleSize
    }

    private fun defaultCategoryCollection(): CategoryCollection {
        return CategoryCollection(
            favorites = emptyList(),
            watching = List(INITIAL_WATCHING_CARDS) { PosterCard(isPlaceholder = false) },
            favoritesCenterIndex = 0,
            watchingCenterIndex = 0
        )
    }

    private fun defaultState(): PersistedState {
        val categoryMap = MediaCategory.entries.associateWith { defaultCategoryCollection() }
        val activeCollection = categoryMap.getValue(MediaCategory.ANIME)
        return PersistedState(
            activeCategory = MediaCategory.ANIME,
            categories = categoryMap,
            favorites = activeCollection.favorites,
            watching = activeCollection.watching,
            favoritesCenterIndex = activeCollection.favoritesCenterIndex,
            watchingCenterIndex = activeCollection.watchingCenterIndex,
            settings = PosterSettings()
        )
    }

    private fun parseCategoryCollection(obj: JSONObject): CategoryCollection {
        val favorites = parseCards(obj.optJSONArray("favorites"))
            .filterNot { it.isPlaceholder }
        val watching = parseCards(obj.optJSONArray("watching"))
        val favIdx = if (favorites.isEmpty()) 0 else {
            obj.optInt("favoritesCenterIndex", 0).coerceIn(0, favorites.lastIndex)
        }
        val watchIdx = if (watching.isEmpty()) 0 else {
            obj.optInt("watchingCenterIndex", 0).coerceIn(0, watching.lastIndex)
        }
        return CategoryCollection(
            favorites = favorites,
            watching = watching,
            favoritesCenterIndex = favIdx,
            watchingCenterIndex = watchIdx
        )
    }

    private fun serializeCategoryCollection(col: CategoryCollection): JSONObject {
        return JSONObject().apply {
            put("favorites", serializeCards(col.favorites))
            put("watching", serializeCards(col.watching))
            put("favoritesCenterIndex", col.favoritesCenterIndex)
            put("watchingCenterIndex", col.watchingCenterIndex)
        }
    }

    private fun parseCards(array: JSONArray?): List<PosterCard> {
        if (array == null) return emptyList()
        val list = ArrayList<PosterCard>(array.length())
        for (i in 0 until array.length()) {
            val obj = array.optJSONObject(i) ?: continue
            val frontPath = obj.optString("frontPath").takeIf { it.isNotBlank() && File(it).exists() }
            val backPath = obj.optString("backPath").takeIf { it.isNotBlank() && File(it).exists() }
            val episodes = parseSeasonEpisodes(obj.optJSONObject("seasonEpisodes"))
            val parsedActiveSeason = obj.optInt("activeSeason", 1).coerceIn(1, PosterCard.MAX_SEASONS)
            val parsedSeasonCount = obj.optInt("seasonCount", PosterCard.DEFAULT_SEASONS)
                .coerceIn(PosterCard.DEFAULT_SEASONS, PosterCard.MAX_SEASONS)
            val parsedRating = if (obj.has("rating") && !obj.isNull("rating")) {
                normalizeCardRating(obj.optDouble("rating", -1.0).toFloat())
            } else {
                null
            }
            list.add(
                PosterCard(
                    id = obj.optString("id").ifBlank { UUID.randomUUID().toString() },
                    title = obj.optString("title", ""),
                    frontPath = frontPath,
                    backPath = backPath,
                    isPlaceholder = obj.optBoolean("isPlaceholder", false),
                    sourceWatchingId = obj.optString("sourceWatchingId").takeIf { it.isNotBlank() },
                    sourceResultId = obj.optString("sourceResultId").takeIf { it.isNotBlank() },
                    releaseYear = obj.optString("releaseYear", ""),
                    activeSeason = parsedActiveSeason,
                    seasonCount = maxOf(parsedSeasonCount, parsedActiveSeason, episodes.keys.maxOrNull() ?: 1),
                    seasonEpisodes = episodes,
                    rating = parsedRating,
                    oneLineNote = sanitizeOneLineNote(obj.optString("oneLineNote", ""))
                )
            )
        }
        return list
    }

    private fun serializeCards(cards: List<PosterCard>): JSONArray {
        val array = JSONArray()
        cards.forEach { card ->
            val obj = JSONObject().apply {
                put("id", card.id)
                put("title", card.title)
                put("frontPath", card.frontPath ?: "")
                put("backPath", card.backPath ?: "")
                put("isPlaceholder", card.isPlaceholder)
                put("sourceWatchingId", card.sourceWatchingId ?: "")
                put("sourceResultId", card.sourceResultId ?: "")
                put("releaseYear", card.releaseYear)
                put("activeSeason", card.safeActiveSeason)
                put("seasonCount", card.safeSeasonCount)
                put("seasonEpisodes", serializeSeasonEpisodes(card.seasonEpisodes))
                normalizeCardRating(card.rating)?.let { put("rating", it.toDouble()) }
                put("oneLineNote", sanitizeOneLineNote(card.oneLineNote))
            }
            array.put(obj)
        }
        return array
    }

    private fun parseSeasonEpisodes(obj: JSONObject?): Map<Int, Int> {
        if (obj == null) return emptyMap()
        val map = linkedMapOf<Int, Int>()
        val keys = obj.keys()
        while (keys.hasNext()) {
            val key = keys.next()
            val season = key.toIntOrNull() ?: continue
            if (season in 1..PosterCard.MAX_SEASONS) {
                val ep = obj.optInt(key, 0).coerceIn(0, PosterCard.MAX_EPISODES)
                if (ep > 0) {
                    map[season] = ep
                }
            }
        }
        return map
    }

    private fun serializeSeasonEpisodes(episodes: Map<Int, Int>): JSONObject {
        return JSONObject().apply {
            episodes.forEach { (season, ep) ->
                if (season in 1..PosterCard.MAX_SEASONS && ep > 0) {
                    put(season.toString(), ep.coerceIn(0, PosterCard.MAX_EPISODES))
                }
            }
        }
    }

    private fun parseCategorySet(array: JSONArray?): Set<MediaCategory> {
        if (array == null) return emptySet()
        val set = LinkedHashSet<MediaCategory>()
        for (i in 0 until array.length()) {
            val name = array.optString(i)
            runCatching { MediaCategory.valueOf(name) }.getOrNull()?.let(set::add)
        }
        return set
    }

    private fun parseSettings(obj: JSONObject?): PosterSettings {
        if (obj == null) return PosterSettings()
        val language = runCatching {
            AppLanguage.valueOf(obj.optString("language", AppLanguage.ENGLISH.name))
        }.getOrDefault(AppLanguage.ENGLISH)
        val themeMode = runCatching {
            AppThemeMode.valueOf(obj.optString("themeMode", AppThemeMode.DARK.name))
        }.getOrDefault(AppThemeMode.DARK)
        val speed = runCatching {
            RotationSpeed.valueOf(obj.optString("rotationSpeed", RotationSpeed.NORMAL.name))
        }.getOrDefault(RotationSpeed.NORMAL)
        val size = runCatching {
            WatchingCardSize.valueOf(obj.optString("watchingCardSize", WatchingCardSize.MEDIUM.name))
        }.getOrDefault(WatchingCardSize.MEDIUM)
        val packFreq = runCatching {
            DailyPackFrequency.valueOf(obj.optString("dailyPackFrequency", DailyPackFrequency.EVERY_DAY.name))
        }.getOrDefault(DailyPackFrequency.EVERY_DAY)
        val widgetAuraStyle = runCatching {
            com.example.widget.WidgetAuraStyle.valueOf(
                obj.optString("widgetAuraStyle", com.example.widget.WidgetAuraStyle.PRESTIGE.name)
            )
        }.getOrDefault(com.example.widget.WidgetAuraStyle.PRESTIGE)
        return PosterSettings(
            language = language,
            themeMode = themeMode,
            favoritesAutoRotate = obj.optBoolean("favoritesAutoRotate", true),
            rotationSpeed = speed,
            sideCardsBlur = obj.optBoolean("sideCardsBlur", true),
            glowRotation = obj.optBoolean("glowRotation", true),
            soundEffects = obj.optBoolean("soundEffects", true),
            watchingCardSize = size,
            packOnEveryOpen = obj.optBoolean("packOnEveryOpen", false),
            dailyPackFrequency = packFreq,
            musicNotificationCapture = obj.optBoolean("musicNotificationCapture", true),
            widgetAuraStyle = widgetAuraStyle,
            widgetUseProfileBanner = obj.optBoolean("widgetUseProfileBanner", true)
        )
    }

    private fun serializeSettings(settings: PosterSettings): JSONObject {
        return JSONObject().apply {
            put("language", settings.language.name)
            put("themeMode", settings.themeMode.name)
            put("favoritesAutoRotate", settings.favoritesAutoRotate)
            put("rotationSpeed", settings.rotationSpeed.name)
            put("sideCardsBlur", settings.sideCardsBlur)
            put("glowRotation", settings.glowRotation)
            put("soundEffects", settings.soundEffects)
            put("watchingCardSize", settings.watchingCardSize.name)
            put("packOnEveryOpen", settings.packOnEveryOpen)
            put("dailyPackFrequency", settings.dailyPackFrequency.name)
            put("musicNotificationCapture", settings.musicNotificationCapture)
            put("widgetAuraStyle", settings.widgetAuraStyle.name)
            put("widgetUseProfileBanner", settings.widgetUseProfileBanner)
        }
    }

    private fun parseUserProfile(obj: JSONObject?): UserProfile {
        if (obj == null) return UserProfile()
        val avatarPath = obj.optString("avatarPath").takeIf { it.isNotBlank() && File(it).exists() }
        val bannerCardId = obj.optString("bannerCardId").takeIf { it.isNotBlank() }
        val bannerImagePath = obj.optString("bannerImagePath").takeIf { it.isNotBlank() && File(it).exists() }
        return UserProfile(
            firstName = obj.optString("firstName", ""),
            lastName = obj.optString("lastName", ""),
            avatarPath = avatarPath,
            bannerCardId = bannerCardId,
            bannerImagePath = bannerImagePath,
            isRegistered = obj.optBoolean("isRegistered", false),
            hasPromptedRegister = obj.optBoolean("hasPromptedRegister", false)
        )
    }

    private fun serializeUserProfile(profile: UserProfile): JSONObject {
        return JSONObject().apply {
            put("firstName", profile.firstName)
            put("lastName", profile.lastName)
            put("avatarPath", profile.avatarPath ?: "")
            put("bannerCardId", profile.bannerCardId ?: "")
            put("bannerImagePath", profile.bannerImagePath ?: "")
            put("isRegistered", profile.isRegistered)
            put("hasPromptedRegister", profile.hasPromptedRegister)
        }
    }

    companion object {
        private const val PREFS_NAME = "poster_box_storage"
        private const val KEY_STATE = "poster_box_state_v1"
        private const val MAX_IMAGE_HEIGHT = 600
        private const val AVATAR_SQUARE_SIZE = 360
        private const val JPEG_QUALITY = 82
        private const val AVATAR_JPEG_QUALITY = 88
        private const val BACKUP_FORMAT = "my_exp_backup"
        private const val BACKUP_SCHEMA_VERSION = 1
        private const val BACKUP_VAULT_SCHEMA_VERSION = 3
        private const val BACKUP_MANIFEST_NAME = "manifest.json"
        private const val BACKUP_INTEGRITY_NAME = "integrity.sha256"
        const val INITIAL_WATCHING_CARDS = 6
    }
}
