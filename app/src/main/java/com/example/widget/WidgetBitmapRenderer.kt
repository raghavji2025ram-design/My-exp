package com.example.widget

import android.content.Context
import android.graphics.Bitmap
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
import com.example.ui.theme.BannerGradientExtractor
import com.example.ui.theme.BannerGradientPalette
import java.io.File

/**
 * Renders lightweight, binder-safe Bitmaps matching the squircle Banner-Gradient aura outer shell +
 * overlapping inner rounded white card + soft circular profile avatar with banner-tinted rim.
 */
object WidgetBitmapRenderer {

    private const val DEFAULT_BACKDROP_WIDTH = 380
    private const val DEFAULT_BACKDROP_HEIGHT = 276
    private const val AVATAR_SIZE = 136

    fun renderBackdropBitmap(
        context: Context,
        bannerPath: String?,
        isSecretBanner: Boolean = false,
        useBanner: Boolean,
        dominantCategory: MediaCategory,
        isLightTheme: Boolean,
        bannerGradient: BannerGradientPalette = BannerGradientExtractor.extractForBannerBlocking(
            context = context,
            bannerPath = bannerPath,
            isSecretBanner = isSecretBanner,
            fallbackCategory = dominantCategory
        ),
        targetWidth: Int = DEFAULT_BACKDROP_WIDTH,
        targetHeight: Int = DEFAULT_BACKDROP_HEIGHT
    ): Bitmap? {
        return try {
            val safeW = targetWidth.coerceIn(300, 480)
            val safeH = targetHeight.coerceIn(220, 340)
            val bmp = Bitmap.createBitmap(safeW, safeH, Bitmap.Config.ARGB_8888)
            val canvas = Canvas(bmp)
            val outerRect = RectF(0f, 0f, safeW.toFloat(), safeH.toFloat())
            val minSide = minOf(safeW, safeH).toFloat()
            val outerRadius = (minSide * 0.17f).coerceIn(38f, 58f)

            val clipPath = Path().apply {
                addRoundRect(outerRect, outerRadius, outerRadius, Path.Direction.CW)
            }
            canvas.save()
            canvas.clipPath(clipPath)

            // 1. Outer Mesh Gradient Frame powered by extracted Profile Banner Palette
            val meshBasePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                shader = LinearGradient(
                    0f, 0f, outerRect.width(), outerRect.height(),
                    intArrayOf(
                        bannerGradient.tertiaryColorInt,
                        bannerGradient.secondaryColorInt,
                        bannerGradient.primaryColorInt
                    ),
                    floatArrayOf(0f, 0.50f, 1f),
                    Shader.TileMode.CLAMP
                )
            }
            canvas.drawRect(outerRect, meshBasePaint)

            // Luminous top-center focal glow using banner primary & secondary stops
            val warmGlowPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                shader = RadialGradient(
                    outerRect.width() * 0.54f,
                    outerRect.height() * 0.22f,
                    outerRect.width() * 0.62f,
                    intArrayOf(
                        bannerGradient.primaryColorInt,
                        BannerGradientExtractor.withAlpha(bannerGradient.secondaryColorInt, 185),
                        Color.TRANSPARENT
                    ),
                    floatArrayOf(0f, 0.48f, 1f),
                    Shader.TileMode.CLAMP
                )
            }
            canvas.drawRect(outerRect, warmGlowPaint)

            // Soft opposing corner bloom from tertiary stop for multi-dimensional mesh finish
            val cornerGlowPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                shader = RadialGradient(
                    outerRect.width() * 0.14f,
                    outerRect.height() * 0.14f,
                    outerRect.width() * 0.48f,
                    BannerGradientExtractor.withAlpha(bannerGradient.tertiaryColorInt, 210),
                    Color.TRANSPARENT,
                    Shader.TileMode.CLAMP
                )
            }
            canvas.drawRect(outerRect, cornerGlowPaint)

            // Optional Profile Banner photo softly glazed into the outer aura frame
            if (useBanner) {
                val bannerBmp = when {
                    isSecretBanner -> BannerGradientExtractor.decodeRawSampledBitmap(
                        context, R.raw.secret_raghav_card, safeW, safeH
                    )
                    bannerPath?.takeIf { File(it).exists() } != null ->
                        BannerGradientExtractor.decodeNormalizedBitmapFromFile(bannerPath, safeW, safeH)
                    else -> BannerGradientExtractor.decodeRawSampledBitmap(
                        context, R.raw.default_profile_banner, safeW, safeH
                    )
                }

                if (bannerBmp != null) {
                    val imgPaint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG).apply {
                        alpha = 136
                    }
                    drawCenterCropBitmap(canvas, bannerBmp, outerRect, imgPaint)
                    bannerBmp.recycle()

                    val washPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                        shader = LinearGradient(
                            0f, 0f, outerRect.width(), outerRect.height(),
                            BannerGradientExtractor.withAlpha(bannerGradient.primaryColorInt, 86),
                            BannerGradientExtractor.withAlpha(bannerGradient.secondaryColorInt, 98),
                            Shader.TileMode.CLAMP
                        )
                    }
                    canvas.drawRect(outerRect, washPaint)
                }
            }

            // 2. Inner Overlapping White Card Sheet (proportional insets so compact sizes never clip text)
            val inset = (minSide * 0.045f).coerceIn(10f, 16f)
            val sheetTop = (safeH * 0.21f).coerceIn(50f, 76f)
            val sheetRect = RectF(inset, sheetTop, outerRect.width() - inset, outerRect.height() - inset)
            val sheetRadius = (outerRadius * 0.68f).coerceIn(26f, 38f)

            val shadowPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = Color.argb(38, 12, 16, 28)
            }
            canvas.drawRoundRect(
                RectF(sheetRect.left, sheetRect.top + 3f, sheetRect.right, sheetRect.bottom + 4f),
                sheetRadius + 2f,
                sheetRadius + 2f,
                shadowPaint
            )

            val sheetColor = if (isLightTheme) Color.WHITE else Color.parseColor("#FFFCFCFE")
            val sheetPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = sheetColor
            }
            canvas.drawRoundRect(sheetRect, sheetRadius, sheetRadius, sheetPaint)

            // Crisp border rim tinted lightly with the banner palette
            val rimPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                style = Paint.Style.STROKE
                strokeWidth = 1.6f
                color = BannerGradientExtractor.withAlpha(bannerGradient.primaryColorInt, 64)
            }
            canvas.drawRoundRect(sheetRect, sheetRadius, sheetRadius, rimPaint)

            canvas.restore()
            bmp
        } catch (_: Exception) {
            null
        }
    }

    fun renderCircularAvatarBitmap(
        userProfile: UserProfile,
        dominantCategory: MediaCategory,
        isLightTheme: Boolean,
        bannerGradient: BannerGradientPalette = BannerGradientExtractor.fallbackPaletteForCategory(dominantCategory)
    ): Bitmap? {
        return try {
            val bmp = Bitmap.createBitmap(AVATAR_SIZE, AVATAR_SIZE, Bitmap.Config.ARGB_8888)
            val canvas = Canvas(bmp)
            val cx = AVATAR_SIZE * 0.5f
            val cy = AVATAR_SIZE * 0.5f
            val shadowRadius = AVATAR_SIZE * 0.5f - 2f
            val rimRadius = shadowRadius - 4f
            val innerRadius = rimRadius - 5f

            // Soft ambient shadow behind circular PFP
            val shadowPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = Color.argb(42, 14, 18, 30)
            }
            canvas.drawCircle(cx, cy + 2f, shadowRadius, shadowPaint)

            // White cushion rim + extracted banner-gradient ring
            val rimPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = Color.WHITE
            }
            canvas.drawCircle(cx, cy, rimRadius, rimPaint)

            val ringStrokePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                style = Paint.Style.STROKE
                strokeWidth = 3f
                shader = LinearGradient(
                    0f, 0f, AVATAR_SIZE.toFloat(), AVATAR_SIZE.toFloat(),
                    bannerGradient.primaryColorInt,
                    bannerGradient.secondaryColorInt,
                    Shader.TileMode.CLAMP
                )
            }
            canvas.drawCircle(cx, cy, rimRadius - 1.5f, ringStrokePaint)

            val avatarClip = Path().apply {
                addCircle(cx, cy, innerRadius, Path.Direction.CW)
            }
            canvas.save()
            canvas.clipPath(avatarClip)

            val avatarPath = userProfile.avatarPath?.takeIf { File(it).exists() }
            val decoded = avatarPath?.let {
                BannerGradientExtractor.decodeNormalizedBitmapFromFile(it, AVATAR_SIZE, AVATAR_SIZE)
            }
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
                val accentInt = if (bannerGradient.isFromBanner) {
                    bannerGradient.darkAccentColorInt
                } else {
                    categoryAccentColorInt(dominantCategory, isLightTheme = true)
                }
                val bgPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    color = BannerGradientExtractor.blendArgb(
                        Color.parseColor("#FFEDF2F8"),
                        bannerGradient.tertiaryColorInt,
                        0.28f
                    )
                }
                canvas.drawCircle(cx, cy, innerRadius, bgPaint)

                val textPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    color = accentInt
                    textSize = 44f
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

    private fun drawCenterCropBitmap(
        canvas: Canvas,
        bitmap: Bitmap,
        dest: RectF,
        paint: Paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
    ) {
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
        canvas.drawBitmap(bitmap, srcRect, dest, paint)
    }
}
