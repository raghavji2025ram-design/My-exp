package com.example.widget

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RadialGradient
import android.graphics.Rect
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.Typeface
import com.example.R
import com.example.model.MediaCategory
import com.example.model.UserProfile
import java.io.File

/**
 * Renders lightweight, binder-safe Bitmaps for the MY EXP Home Screen Widget:
 * 1) Rounded Profile-Card-inspired backdrop (optional user banner + scrim + section glow).
 * 2) Circular cropped 1:1 Profile Picture with Profile Card accent ring or crisp monogram.
 */
object WidgetBitmapRenderer {

    private const val BACKDROP_WIDTH = 440
    private const val BACKDROP_HEIGHT = 220
    private const val AVATAR_SIZE = 144

    fun renderBackdropBitmap(
        context: Context,
        bannerPath: String?,
        useBanner: Boolean,
        dominantCategory: MediaCategory,
        isLightTheme: Boolean
    ): Bitmap? {
        return try {
            val bmp = Bitmap.createBitmap(BACKDROP_WIDTH, BACKDROP_HEIGHT, Bitmap.Config.ARGB_8888)
            val canvas = Canvas(bmp)
            val rect = RectF(0f, 0f, BACKDROP_WIDTH.toFloat(), BACKDROP_HEIGHT.toFloat())
            val radius = 38f

            val clipPath = Path().apply {
                addRoundRect(rect, radius, radius, Path.Direction.CW)
            }
            canvas.save()
            canvas.clipPath(clipPath)

            val accentInt = categoryAccentColorInt(dominantCategory, isLightTheme)
            val secondaryAccentInt = categoryGlowColorInt(dominantCategory)

            // Base surface gradient
            val baseColors = if (isLightTheme) {
                intArrayOf(Color.parseColor("#FFFDFEFF"), Color.parseColor("#FFEDF2F8"))
            } else {
                intArrayOf(Color.parseColor("#FF181A22"), Color.parseColor("#FF0B0D12"))
            }
            val basePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                shader = LinearGradient(
                    0f, 0f, rect.width(), rect.height(),
                    baseColors[0], baseColors[1], Shader.TileMode.CLAMP
                )
            }
            canvas.drawRect(rect, basePaint)

            // Optional Profile Card banner artwork blended softly behind UI text
            var drewBanner = false
            if (useBanner && !bannerPath.isNullOrBlank() && File(bannerPath).exists()) {
                val decoded = decodeSampledBitmapFromFile(bannerPath, BACKDROP_WIDTH, BACKDROP_HEIGHT)
                if (decoded != null) {
                    drawCenterCropBitmap(canvas, decoded, rect)
                    decoded.recycle()
                    drewBanner = true
                }
            } else if (useBanner) {
                val defaultRaw = runCatching {
                    context.resources.openRawResource(R.raw.default_profile_banner).use { stream ->
                        BitmapFactory.decodeStream(stream)
                    }
                }.getOrNull()
                if (defaultRaw != null) {
                    drawCenterCropBitmap(canvas, defaultRaw, rect)
                    defaultRaw.recycle()
                    drewBanner = true
                }
            }

            if (drewBanner) {
                val scrimPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    shader = if (isLightTheme) {
                        LinearGradient(
                            0f, 0f, rect.width() * 0.7f, rect.height(),
                            Color.parseColor("#DDF8FAFC"),
                            Color.parseColor("#ECF1F5F9"),
                            Shader.TileMode.CLAMP
                        )
                    } else {
                        LinearGradient(
                            0f, 0f, rect.width() * 0.75f, rect.height(),
                            Color.parseColor("#D60D0F16"),
                            Color.parseColor("#EB090A0F"),
                            Shader.TileMode.CLAMP
                        )
                    }
                }
                canvas.drawRect(rect, scrimPaint)
            }

            // Subtle signature section glow top-right & behind avatar top-left
            val glowAlpha = if (isLightTheme) 36 else 64
            val primaryGlow = Color.argb(
                glowAlpha,
                Color.red(accentInt),
                Color.green(accentInt),
                Color.blue(accentInt)
            )
            val secondaryGlow = Color.argb(
                (glowAlpha * 0.75f).toInt(),
                Color.red(secondaryAccentInt),
                Color.green(secondaryAccentInt),
                Color.blue(secondaryAccentInt)
            )

            val topLeftGlowPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                shader = RadialGradient(
                    76f, 64f, 150f,
                    primaryGlow, Color.TRANSPARENT, Shader.TileMode.CLAMP
                )
            }
            canvas.drawRect(rect, topLeftGlowPaint)

            val rightGlowPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                shader = RadialGradient(
                    rect.width() - 56f, 44f, 190f,
                    secondaryGlow, Color.TRANSPARENT, Shader.TileMode.CLAMP
                )
            }
            canvas.drawRect(rect, rightGlowPaint)

            canvas.restore()

            // Crisp Profile-Card border hairline
            val borderPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                style = Paint.Style.STROKE
                strokeWidth = 2.2f
                color = if (isLightTheme) {
                    Color.argb(38, Color.red(accentInt), Color.green(accentInt), Color.blue(accentInt))
                } else {
                    Color.argb(72, 255, 255, 255)
                }
            }
            val inset = 1.2f
            canvas.drawRoundRect(
                RectF(inset, inset, rect.width() - inset, rect.height() - inset),
                radius,
                radius,
                borderPaint
            )
            bmp
        } catch (_: Exception) {
            null
        }
    }

    fun renderCircularAvatarBitmap(
        userProfile: UserProfile,
        dominantCategory: MediaCategory,
        isLightTheme: Boolean
    ): Bitmap? {
        return try {
            val bmp = Bitmap.createBitmap(AVATAR_SIZE, AVATAR_SIZE, Bitmap.Config.ARGB_8888)
            val canvas = Canvas(bmp)
            val cx = AVATAR_SIZE * 0.5f
            val cy = AVATAR_SIZE * 0.5f
            val outerRadius = AVATAR_SIZE * 0.5f - 2f
            val innerRadius = outerRadius - 6f

            val accentInt = categoryAccentColorInt(dominantCategory, isLightTheme)

            // Outer Profile-Card ring
            val ringPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = accentInt
            }
            canvas.drawCircle(cx, cy, outerRadius, ringPaint)

            // Subtle dark/white gap between ring and avatar like ProfileCardModal
            val gapPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = if (isLightTheme) Color.WHITE else Color.parseColor("#FF14161D")
            }
            canvas.drawCircle(cx, cy, outerRadius - 3f, gapPaint)

            val avatarClip = Path().apply {
                addCircle(cx, cy, innerRadius, Path.Direction.CW)
            }
            canvas.save()
            canvas.clipPath(avatarClip)

            val avatarPath = userProfile.avatarPath?.takeIf { File(it).exists() }
            val decoded = avatarPath?.let { decodeSampledBitmapFromFile(it, AVATAR_SIZE, AVATAR_SIZE) }
            if (decoded != null) {
                val targetRect = RectF(
                    cx - innerRadius,
                    cy - innerRadius,
                    cx + innerRadius,
                    cy + innerRadius
                )
                drawCenterCropBitmap(canvas, decoded, targetRect)
                decoded.recycle()
            } else {
                val bgPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    color = if (isLightTheme) Color.parseColor("#FFE8EEF5") else Color.parseColor("#FF212430")
                }
                canvas.drawCircle(cx, cy, innerRadius, bgPaint)

                val textPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    color = accentInt
                    textSize = 48f
                    typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
                    textAlign = Paint.Align.CENTER
                }
                val fm = textPaint.fontMetrics
                val textY = cy - (fm.ascent + fm.descent) * 0.5f
                canvas.drawText(userProfile.initials, cx, textY, textPaint)
            }
            canvas.restore()
            bmp
        } catch (_: Exception) {
            null
        }
    }

    fun categoryAccentColorInt(category: MediaCategory, isLightTheme: Boolean): Int {
        return when (category) {
            MediaCategory.ANIME -> Color.parseColor(if (isLightTheme) "#FF0277BD" else "#FF38BDF8")
            MediaCategory.SERIES -> Color.parseColor(if (isLightTheme) "#FF7B2FF7" else "#FFA855F7")
            MediaCategory.MOVIE -> Color.parseColor(if (isLightTheme) "#FF111215" else "#FFE4E4EC")
            MediaCategory.ANIMATED -> Color.parseColor(if (isLightTheme) "#FFD9480F" else "#FFFF7A1A")
            MediaCategory.MUSIC -> Color.parseColor(if (isLightTheme) "#FF4A6B11" else "#FFBFE645")
        }
    }

    private fun categoryGlowColorInt(category: MediaCategory): Int {
        return when (category) {
            MediaCategory.ANIME -> Color.parseColor("#FF0284C7")
            MediaCategory.SERIES -> Color.parseColor("#FF8B3DFF")
            MediaCategory.MOVIE -> Color.parseColor("#FF6E7185")
            MediaCategory.ANIMATED -> Color.parseColor("#FFEA580C")
            MediaCategory.MUSIC -> Color.parseColor("#FF7CA329")
        }
    }

    private fun decodeSampledBitmapFromFile(path: String, reqWidth: Int, reqHeight: Int): Bitmap? {
        return runCatching {
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeFile(path, bounds)
            var inSampleSize = 1
            if (bounds.outHeight > reqHeight || bounds.outWidth > reqWidth) {
                val halfH = bounds.outHeight / 2
                val halfW = bounds.outWidth / 2
                while ((halfH / inSampleSize) >= reqHeight && (halfW / inSampleSize) >= reqWidth) {
                    inSampleSize *= 2
                }
            }
            val opts = BitmapFactory.Options().apply { this.inSampleSize = inSampleSize }
            BitmapFactory.decodeFile(path, opts)
        }.getOrNull()
    }

    private fun drawCenterCropBitmap(canvas: Canvas, bitmap: Bitmap, dest: RectF) {
        val srcW = bitmap.width.toFloat().coerceAtLeast(1f)
        val srcH = bitmap.height.toFloat().coerceAtLeast(1f)
        val destRatio = dest.width() / dest.height()
        val srcRatio = srcW / srcH

        val srcRect = if (srcRatio > destRatio) {
            val newW = srcH * destRatio
            val left = ((srcW - newW) * 0.5f).toInt()
            Rect(left, 0, (left + newW).toInt().coerceAtMost(bitmap.width), bitmap.height)
        } else {
            val newH = srcW / destRatio
            val top = ((srcH - newH) * 0.5f).toInt()
            Rect(0, top, bitmap.width, (top + newH).toInt().coerceAtMost(bitmap.height))
        }
        val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
        canvas.drawBitmap(bitmap, srcRect, dest, paint)
    }
}
