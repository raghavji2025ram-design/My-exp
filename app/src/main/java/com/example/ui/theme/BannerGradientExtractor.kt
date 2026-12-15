package com.example.ui.theme

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Matrix
import android.media.ExifInterface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import com.example.R
import com.example.model.MediaCategory
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.roundToInt

/**
 * Multi-stop gradient palette extracted from the user's selected Profile Banner.
 * Shared identically across the in-app Profile Card, exported PNG Profile Card,
 * Widget Studio Live Preview, and the Home Screen AppWidget.
 */
data class BannerGradientPalette(
    val primaryColorInt: Int,
    val secondaryColorInt: Int,
    val tertiaryColorInt: Int,
    val darkAccentColorInt: Int,
    val brightAccentColorInt: Int,
    val isFromBanner: Boolean
) {
    val primaryColor: Color get() = Color(primaryColorInt)
    val secondaryColor: Color get() = Color(secondaryColorInt)
    val tertiaryColor: Color get() = Color(tertiaryColorInt)
    val darkAccentColor: Color get() = Color(darkAccentColorInt)
    val brightAccentColor: Color get() = Color(brightAccentColorInt)
}

object BannerGradientExtractor {

    private val paletteCache = object : LinkedHashMap<String, BannerGradientPalette>(24, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, BannerGradientPalette>?): Boolean {
            return size > 32
        }
    }

    /**
     * Composable helper returning the current [BannerGradientPalette] on a background thread,
     * updating immediately whenever the user picks/clears a Profile Banner or changes section.
     */
    @Composable
    fun rememberBannerGradientPalette(
        bannerPath: String?,
        isSecretBanner: Boolean,
        fallbackCategory: MediaCategory
    ): BannerGradientPalette {
        val context = LocalContext.current
        val appContext = context.applicationContext
        val fileModifiedStamp = bannerPath?.let { path ->
            val file = File(path)
            if (file.exists()) file.lastModified() else 0L
        } ?: 0L

        val initialFallback = fallbackPaletteForCategory(fallbackCategory, isFromBanner = false)
        val palette by produceState(
            initialValue = initialFallback,
            key1 = bannerPath,
            key2 = fileModifiedStamp,
            key3 = "$isSecretBanner|${fallbackCategory.name}"
        ) {
            value = withContext(Dispatchers.IO) {
                extractForBannerBlocking(
                    context = appContext,
                    bannerPath = bannerPath,
                    isSecretBanner = isSecretBanner,
                    fallbackCategory = fallbackCategory
                )
            }
        }
        return palette
    }

    /**
     * Synchronous / IO-thread extraction entry point used by AppWidgetProvider, ProfileCardExporter,
     * and Compose async loader. Results are cached by file path + lastModified timestamp.
     */
    fun extractForBannerBlocking(
        context: Context,
        bannerPath: String?,
        isSecretBanner: Boolean,
        fallbackCategory: MediaCategory
    ): BannerGradientPalette {
        val validFile = bannerPath?.takeIf { it.isNotBlank() }?.let(::File)?.takeIf { it.exists() && it.isFile }
        val modStamp = validFile?.lastModified() ?: 0L
        val cacheKey = "${validFile?.absolutePath.orEmpty()}|$modStamp|$isSecretBanner|${fallbackCategory.name}"

        synchronized(paletteCache) {
            paletteCache[cacheKey]?.let { return it }
        }

        val decoded: Bitmap? = when {
            isSecretBanner -> decodeRawSampledBitmap(context, R.raw.secret_raghav_card, 96, 96)
            validFile != null -> decodeNormalizedBitmapFromFile(validFile.absolutePath, 96, 96)
            else -> decodeRawSampledBitmap(context, R.raw.default_profile_banner, 96, 96)
        }

        val extracted = if (decoded != null) {
            try {
                val w = decoded.width.coerceAtLeast(1)
                val h = decoded.height.coerceAtLeast(1)
                val pixels = IntArray(w * h)
                decoded.getPixels(pixels, 0, w, 0, 0, w, h)
                extractPaletteFromPixels(
                    pixels = pixels,
                    fallbackCategory = fallbackCategory,
                    isFromBanner = validFile != null || isSecretBanner
                )
            } finally {
                decoded.recycle()
            }
        } else {
            fallbackPaletteForCategory(fallbackCategory, isFromBanner = false)
        }

        synchronized(paletteCache) {
            paletteCache[cacheKey] = extracted
        }
        return extracted
    }

    /**
     * Pure-Kotlin pixel gradient extractor (JVM unit-test safe, no android.graphics.Color dependency).
     */
    fun extractPaletteFromPixels(
        pixels: IntArray,
        fallbackCategory: MediaCategory,
        isFromBanner: Boolean
    ): BannerGradientPalette {
        if (pixels.isEmpty()) return fallbackPaletteForCategory(fallbackCategory, isFromBanner = false)
        val fallback = fallbackPaletteForCategory(fallbackCategory, isFromBanner)

        val bucketCount = 18 // 20-degree hue bins
        val bucketWeight = DoubleArray(bucketCount)
        val bucketSumR = DoubleArray(bucketCount)
        val bucketSumG = DoubleArray(bucketCount)
        val bucketSumB = DoubleArray(bucketCount)
        val bucketMaxSat = FloatArray(bucketCount)

        var totalValid = 0
        var totalColorful = 0
        var sumR = 0L
        var sumG = 0L
        var sumB = 0L

        val step = (pixels.size / 3600).coerceAtLeast(1)
        var i = 0
        while (i < pixels.size) {
            val argb = pixels[i]
            val a = (argb ushr 24) and 0xFF
            if (a >= 128) {
                val r = (argb ushr 16) and 0xFF
                val g = (argb ushr 8) and 0xFF
                val b = argb and 0xFF
                totalValid++
                sumR += r
                sumG += g
                sumB += b

                val hsl = rgbToHsl(r, g, b)
                val hue = hsl[0]
                val sat = hsl[1]
                val light = hsl[2]

                if (sat >= 0.14f && light in 0.08f..0.92f) {
                    totalColorful++
                    val bucket = ((hue / 20f).toInt()).coerceIn(0, bucketCount - 1)
                    val balanceBonus = 1f - abs(light - 0.52f) * 0.85f
                    val weight = (0.35f + sat * 1.95f) * balanceBonus.coerceIn(0.35f, 1.15f)
                    bucketWeight[bucket] += weight.toDouble()
                    bucketSumR[bucket] += r * weight.toDouble()
                    bucketSumG[bucket] += g * weight.toDouble()
                    bucketSumB[bucket] += b * weight.toDouble()
                    if (sat > bucketMaxSat[bucket]) {
                        bucketMaxSat[bucket] = sat
                    }
                }
            }
            i += step
        }

        if (totalValid == 0) return fallback

        // Monochrome / near-grayscale banner (e.g., default warp card or B&W manga poster):
        // Preserve its tonal mood while blending with the active section accent so the gradient feels rich.
        val colorfulRatio = totalColorful.toFloat() / totalValid.toFloat()
        if (colorfulRatio < 0.055f) {
            val avgR = (sumR / totalValid).toInt().coerceIn(0, 255)
            val avgG = (sumG / totalValid).toInt().coerceIn(0, 255)
            val avgB = (sumB / totalValid).toInt().coerceIn(0, 255)
            val avgLuma = (0.299f * avgR + 0.587f * avgG + 0.114f * avgB) / 255f
            val baseTone = if (avgLuma < 0.35f) 0xFF3E4C63.toInt() else 0xFFAEC0D6.toInt()
            return BannerGradientPalette(
                primaryColorInt = blendArgb(fallback.primaryColorInt, baseTone, 0.38f),
                secondaryColorInt = blendArgb(fallback.secondaryColorInt, 0xFFE5C4B6.toInt(), 0.30f),
                tertiaryColorInt = blendArgb(fallback.tertiaryColorInt, 0xFFC7D7EA.toInt(), 0.45f),
                darkAccentColorInt = fallback.darkAccentColorInt,
                brightAccentColorInt = fallback.brightAccentColorInt,
                isFromBanner = isFromBanner
            )
        }

        // Ranked buckets
        val rankedBuckets = (0 until bucketCount)
            .filter { bucketWeight[it] > 0.0 }
            .sortedByDescending { bucketWeight[it] }

        if (rankedBuckets.isEmpty()) return fallback

        fun bucketMeanArgb(idx: Int): Int {
            val w = bucketWeight[idx].coerceAtLeast(0.001)
            val r = (bucketSumR[idx] / w).roundToInt().coerceIn(0, 255)
            val g = (bucketSumG[idx] / w).roundToInt().coerceIn(0, 255)
            val b = (bucketSumB[idx] / w).roundToInt().coerceIn(0, 255)
            return argbOf(255, r, g, b)
        }

        val primaryIdx = rankedBuckets.first()
        val rawPrimary = bucketMeanArgb(primaryIdx)
        val primaryHsl = argbToHsl(rawPrimary)

        val secondaryIdx = rankedBuckets.firstOrNull { idx ->
            idx != primaryIdx &&
                hueDistanceDeg(primaryHsl[0], idx * 20f + 10f) >= 28f &&
                bucketWeight[idx] >= bucketWeight[primaryIdx] * 0.12
        }
        val rawSecondary = if (secondaryIdx != null) {
            bucketMeanArgb(secondaryIdx)
        } else {
            hslToArgb(
                h = (primaryHsl[0] + 38f) % 360f,
                s = (primaryHsl[1] * 0.84f).coerceIn(0.32f, 0.78f),
                l = (primaryHsl[2] + 0.12f).coerceIn(0.48f, 0.76f)
            )
        }
        val secondaryHsl = argbToHsl(rawSecondary)

        val tertiaryIdx = rankedBuckets.firstOrNull { idx ->
            idx != primaryIdx &&
                idx != secondaryIdx &&
                hueDistanceDeg(primaryHsl[0], idx * 20f + 10f) >= 48f &&
                hueDistanceDeg(secondaryHsl[0], idx * 20f + 10f) >= 24f &&
                bucketWeight[idx] >= bucketWeight[primaryIdx] * 0.08
        }
        val rawTertiary = if (tertiaryIdx != null) {
            bucketMeanArgb(tertiaryIdx)
        } else {
            hslToArgb(
                h = (secondaryHsl[0] + 52f) % 360f,
                s = (secondaryHsl[1] * 0.72f).coerceIn(0.28f, 0.65f),
                l = 0.76f
            )
        }

        // Normalize into lush, harmonious gradient stops that keep both dark profile sheets and bright pastel widgets crisp
        val normalizedPrimary = normalizeGradientStop(
            argb = rawPrimary,
            minSat = 0.42f,
            maxSat = 0.88f,
            minLight = 0.44f,
            maxLight = 0.64f
        )
        val normalizedSecondary = normalizeGradientStop(
            argb = rawSecondary,
            minSat = 0.36f,
            maxSat = 0.82f,
            minLight = 0.56f,
            maxLight = 0.75f
        )
        val normalizedTertiary = normalizeGradientStop(
            argb = rawTertiary,
            minSat = 0.28f,
            maxSat = 0.68f,
            minLight = 0.70f,
            maxLight = 0.86f
        )

        val darkAccent = ensureDarkContrastOnWhite(rawPrimary)
        val brightAccent = normalizeGradientStop(
            argb = rawPrimary,
            minSat = 0.56f,
            maxSat = 0.94f,
            minLight = 0.60f,
            maxLight = 0.76f
        )

        return BannerGradientPalette(
            primaryColorInt = normalizedPrimary,
            secondaryColorInt = normalizedSecondary,
            tertiaryColorInt = normalizedTertiary,
            darkAccentColorInt = darkAccent,
            brightAccentColorInt = brightAccent,
            isFromBanner = isFromBanner
        )
    }

    fun fallbackPaletteForCategory(
        category: MediaCategory,
        isFromBanner: Boolean = false
    ): BannerGradientPalette {
        return when (category) {
            MediaCategory.ANIME -> BannerGradientPalette(
                primaryColorInt = 0xFFF4A236.toInt(),
                secondaryColorInt = 0xFFA6C0D8.toInt(),
                tertiaryColorInt = 0xFFDFB8AC.toInt(),
                darkAccentColorInt = 0xFF026AA7.toInt(),
                brightAccentColorInt = 0xFF38BDF8.toInt(),
                isFromBanner = isFromBanner
            )
            MediaCategory.SERIES -> BannerGradientPalette(
                primaryColorInt = 0xFFA855F7.toInt(),
                secondaryColorInt = 0xFFD99BF8.toInt(),
                tertiaryColorInt = 0xFFC5CEEC.toInt(),
                darkAccentColorInt = 0xFF6B21A8.toInt(),
                brightAccentColorInt = 0xFFC084FC.toInt(),
                isFromBanner = isFromBanner
            )
            MediaCategory.MOVIE -> BannerGradientPalette(
                primaryColorInt = 0xFFF4A236.toInt(),
                secondaryColorInt = 0xFFB8C7DB.toInt(),
                tertiaryColorInt = 0xFFE5C4B6.toInt(),
                darkAccentColorInt = 0xFF1F2430.toInt(),
                brightAccentColorInt = 0xFFE4E4EC.toInt(),
                isFromBanner = isFromBanner
            )
            MediaCategory.ANIMATED -> BannerGradientPalette(
                primaryColorInt = 0xFFFF7A1A.toInt(),
                secondaryColorInt = 0xFFFFBA68.toInt(),
                tertiaryColorInt = 0xFFF3D1B8.toInt(),
                darkAccentColorInt = 0xFFB83B08.toInt(),
                brightAccentColorInt = 0xFFFF9638.toInt(),
                isFromBanner = isFromBanner
            )
            MediaCategory.MUSIC -> BannerGradientPalette(
                primaryColorInt = 0xFF9AC92B.toInt(),
                secondaryColorInt = 0xFFCBE872.toInt(),
                tertiaryColorInt = 0xFFD9E6B8.toInt(),
                darkAccentColorInt = 0xFF3F5E0D.toInt(),
                brightAccentColorInt = 0xFFBFE645.toInt(),
                isFromBanner = isFromBanner
            )
        }
    }

    /**
     * Decodes a file bitmap safely using power-of-2 downsampling AND applies EXIF rotation/flip
     * so portraits/posters selected as banners or avatars always render upright.
     */
    fun decodeNormalizedBitmapFromFile(path: String, reqWidth: Int, reqHeight: Int): Bitmap? {
        return runCatching {
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeFile(path, bounds)
            if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null

            var inSampleSize = 1
            if (bounds.outHeight > reqHeight || bounds.outWidth > reqWidth) {
                val halfH = bounds.outHeight / 2
                val halfW = bounds.outWidth / 2
                while ((halfH / inSampleSize) >= reqHeight && (halfW / inSampleSize) >= reqWidth) {
                    inSampleSize *= 2
                }
            }
            val opts = BitmapFactory.Options().apply { this.inSampleSize = inSampleSize }
            val raw = BitmapFactory.decodeFile(path, opts) ?: return null
            applyExifOrientation(path, raw)
        }.getOrNull()
    }

    fun decodeRawSampledBitmap(context: Context, resId: Int, reqWidth: Int, reqHeight: Int): Bitmap? {
        return runCatching {
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            context.resources.openRawResource(resId).use { stream ->
                BitmapFactory.decodeStream(stream, null, bounds)
            }
            var inSampleSize = 1
            if (bounds.outHeight > reqHeight || bounds.outWidth > reqWidth) {
                val halfH = bounds.outHeight / 2
                val halfW = bounds.outWidth / 2
                while ((halfH / inSampleSize) >= reqHeight && (halfW / inSampleSize) >= reqWidth) {
                    inSampleSize *= 2
                }
            }
            val opts = BitmapFactory.Options().apply { this.inSampleSize = inSampleSize }
            context.resources.openRawResource(resId).use { stream ->
                BitmapFactory.decodeStream(stream, null, opts)
            }
        }.getOrNull()
    }

    private fun applyExifOrientation(path: String, bitmap: Bitmap): Bitmap {
        val orientation = runCatching {
            ExifInterface(path).getAttributeInt(
                ExifInterface.TAG_ORIENTATION,
                ExifInterface.ORIENTATION_NORMAL
            )
        }.getOrDefault(ExifInterface.ORIENTATION_NORMAL)

        val matrix = Matrix()
        when (orientation) {
            ExifInterface.ORIENTATION_ROTATE_90 -> matrix.postRotate(90f)
            ExifInterface.ORIENTATION_ROTATE_180 -> matrix.postRotate(180f)
            ExifInterface.ORIENTATION_ROTATE_270 -> matrix.postRotate(270f)
            ExifInterface.ORIENTATION_FLIP_HORIZONTAL -> matrix.postScale(-1f, 1f)
            ExifInterface.ORIENTATION_FLIP_VERTICAL -> matrix.postScale(1f, -1f)
            ExifInterface.ORIENTATION_TRANSPOSE -> {
                matrix.postRotate(90f)
                matrix.postScale(-1f, 1f)
            }
            ExifInterface.ORIENTATION_TRANSVERSE -> {
                matrix.postRotate(270f)
                matrix.postScale(-1f, 1f)
            }
            else -> return bitmap
        }

        val rotated = Bitmap.createBitmap(bitmap, 0, 0, bitmap.width, bitmap.height, matrix, true)
        if (rotated !== bitmap) {
            bitmap.recycle()
        }
        return rotated
    }

    fun withAlpha(argb: Int, alpha: Int): Int {
        return (alpha.coerceIn(0, 255) shl 24) or (argb and 0x00FFFFFF)
    }

    fun blendArgb(fromArgb: Int, toArgb: Int, ratio: Float): Int {
        val t = ratio.coerceIn(0f, 1f)
        val inv = 1f - t
        val a = (((fromArgb ushr 24) and 0xFF) * inv + ((toArgb ushr 24) and 0xFF) * t).roundToInt().coerceIn(0, 255)
        val r = (((fromArgb ushr 16) and 0xFF) * inv + ((toArgb ushr 16) and 0xFF) * t).roundToInt().coerceIn(0, 255)
        val g = (((fromArgb ushr 8) and 0xFF) * inv + ((toArgb ushr 8) and 0xFF) * t).roundToInt().coerceIn(0, 255)
        val b = ((fromArgb and 0xFF) * inv + (toArgb and 0xFF) * t).roundToInt().coerceIn(0, 255)
        return argbOf(a, r, g, b)
    }

    fun relativeLuminance(argb: Int): Float {
        fun linear(c: Int): Float {
            val v = c / 255f
            return if (v <= 0.03928f) v / 12.92f else ((v + 0.055f) / 1.055f).pow(2.4f)
        }
        val r = linear((argb ushr 16) and 0xFF)
        val g = linear((argb ushr 8) and 0xFF)
        val b = linear(argb and 0xFF)
        return 0.2126f * r + 0.7152f * g + 0.0722f * b
    }

    private fun ensureDarkContrastOnWhite(argb: Int): Int {
        val hsl = argbToHsl(argb)
        val hue = hsl[0]
        val sat = hsl[1].coerceIn(0.42f, 0.88f)
        var light = hsl[2].coerceAtMost(0.36f)
        var candidate = hslToArgb(hue, sat, light)
        // Step lightness down until WCAG contrast on white (#FFFFFF) >= 4.5:1 (luminance <= 0.183)
        while (relativeLuminance(candidate) > 0.175f && light > 0.12f) {
            light -= 0.03f
            candidate = hslToArgb(hue, sat, light)
        }
        return candidate
    }

    private fun normalizeGradientStop(
        argb: Int,
        minSat: Float,
        maxSat: Float,
        minLight: Float,
        maxLight: Float
    ): Int {
        val hsl = argbToHsl(argb)
        return hslToArgb(
            h = hsl[0],
            s = hsl[1].coerceIn(minSat, maxSat),
            l = hsl[2].coerceIn(minLight, maxLight)
        )
    }

    private fun hueDistanceDeg(a: Float, b: Float): Float {
        val diff = abs(a - b) % 360f
        return if (diff > 180f) 360f - diff else diff
    }

    private fun argbOf(a: Int, r: Int, g: Int, b: Int): Int {
        return ((a and 0xFF) shl 24) or ((r and 0xFF) shl 16) or ((g and 0xFF) shl 8) or (b and 0xFF)
    }

    private fun argbToHsl(argb: Int): FloatArray {
        return rgbToHsl((argb ushr 16) and 0xFF, (argb ushr 8) and 0xFF, argb and 0xFF)
    }

    private fun rgbToHsl(rInt: Int, gInt: Int, bInt: Int): FloatArray {
        val r = rInt / 255f
        val g = gInt / 255f
        val b = bInt / 255f
        val maxVal = max(r, max(g, b))
        val minVal = min(r, min(g, b))
        val delta = maxVal - minVal
        val l = (maxVal + minVal) * 0.5f

        val s = if (delta == 0f) {
            0f
        } else {
            delta / (1f - abs(2f * l - 1f)).coerceAtLeast(0.0001f)
        }

        val h = if (delta == 0f) {
            0f
        } else {
            val raw = when (maxVal) {
                r -> ((g - b) / delta) % 6f
                g -> ((b - r) / delta) + 2f
                else -> ((r - g) / delta) + 4f
            } * 60f
            if (raw < 0f) raw + 360f else raw
        }
        return floatArrayOf(h, s.coerceIn(0f, 1f), l.coerceIn(0f, 1f))
    }

    private fun hslToArgb(h: Float, s: Float, l: Float): Int {
        val hue = ((h % 360f) + 360f) % 360f
        val sat = s.coerceIn(0f, 1f)
        val light = l.coerceIn(0f, 1f)

        val c = (1f - abs(2f * light - 1f)) * sat
        val x = c * (1f - abs((hue / 60f) % 2f - 1f))
        val m = light - c * 0.5f

        val (r1, g1, b1) = when {
            hue < 60f -> Triple(c, x, 0f)
            hue < 120f -> Triple(x, c, 0f)
            hue < 180f -> Triple(0f, c, x)
            hue < 240f -> Triple(0f, x, c)
            hue < 300f -> Triple(x, 0f, c)
            else -> Triple(c, 0f, x)
        }

        val r = ((r1 + m) * 255f).roundToInt().coerceIn(0, 255)
        val g = ((g1 + m) * 255f).roundToInt().coerceIn(0, 255)
        val b = ((b1 + m) * 255f).roundToInt().coerceIn(0, 255)
        return argbOf(255, r, g, b)
    }
}
