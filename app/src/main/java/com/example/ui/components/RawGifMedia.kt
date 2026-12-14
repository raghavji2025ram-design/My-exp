package com.example.ui.components

import android.content.Context
import android.graphics.BitmapFactory
import android.graphics.ImageDecoder
import android.graphics.drawable.AnimatedImageDrawable
import android.graphics.drawable.Drawable
import android.os.Build
import android.util.LruCache
import android.widget.ImageView
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.viewinterop.AndroidView
import kotlin.math.roundToInt
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

private object RawGifPreviewCache {
    private val cache = LruCache<String, ImageBitmap>(8)

    fun get(resId: Int, maxHeightPx: Int): ImageBitmap? = cache.get("$resId:$maxHeightPx")

    fun put(resId: Int, maxHeightPx: Int, bitmap: ImageBitmap) {
        cache.put("$resId:$maxHeightPx", bitmap)
    }
}

private fun decodeSampledPreviewBitmap(
    appContext: Context,
    resId: Int,
    maxDecodeHeightPx: Int
): ImageBitmap? {
    RawGifPreviewCache.get(resId, maxDecodeHeightPx)?.let { return it }
    return runCatching {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        appContext.resources.openRawResource(resId).use { stream ->
            BitmapFactory.decodeStream(stream, null, bounds)
        }
        var sampleSize = 1
        if (bounds.outHeight > maxDecodeHeightPx && maxDecodeHeightPx > 0) {
            val half = bounds.outHeight / 2
            while (half / sampleSize >= maxDecodeHeightPx) {
                sampleSize *= 2
            }
        }
        val opts = BitmapFactory.Options().apply { inSampleSize = sampleSize }
        appContext.resources.openRawResource(resId).use { stream ->
            BitmapFactory.decodeStream(stream, null, opts)?.asImageBitmap()
        }?.also { bmp ->
            RawGifPreviewCache.put(resId, maxDecodeHeightPx, bmp)
        }
    }.getOrNull()
}

/**
 * Renders a bundled raw GIF resource (`res/raw/` GIF) with hardware-accelerated
 * [AnimatedImageDrawable] on Android 9+ and sampled [BitmapFactory] fallback on older APIs.
 * Keeps a lightweight first-frame preview cached in memory to prevent dark flashes when cards flip.
 */
@Composable
fun RawGifMedia(
    resId: Int,
    reducedMotion: Boolean,
    modifier: Modifier = Modifier,
    maxDecodeHeightPx: Int = 640,
    backgroundColor: Color = Color(0xFF06070A)
) {
    val appContext = LocalContext.current.applicationContext
    val previewBitmap by produceState<ImageBitmap?>(
        initialValue = RawGifPreviewCache.get(resId, maxDecodeHeightPx),
        appContext,
        resId,
        maxDecodeHeightPx
    ) {
        if (value == null) {
            value = withContext(Dispatchers.IO) {
                decodeSampledPreviewBitmap(appContext, resId, maxDecodeHeightPx)
            }
        }
    }

    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P && !reducedMotion) {
        val decodedDrawable by produceState<Drawable?>(
            initialValue = null,
            appContext,
            resId,
            maxDecodeHeightPx
        ) {
            value = withContext(Dispatchers.IO) {
                runCatching {
                    val source = ImageDecoder.createSource(appContext.resources, resId)
                    ImageDecoder.decodeDrawable(source) { decoder, info, _ ->
                        val h = info.size.height
                        val w = info.size.width
                        if (h > maxDecodeHeightPx && h > 0 && w > 0) {
                            val targetW = ((w.toFloat() / h.toFloat()) * maxDecodeHeightPx)
                                .roundToInt()
                                .coerceAtLeast(1)
                            decoder.setTargetSize(targetW, maxDecodeHeightPx)
                        }
                    }
                }.getOrNull()
            }
        }
        val activeDrawable = decodedDrawable
        if (activeDrawable != null) {
            DisposableEffect(activeDrawable) {
                val anim = activeDrawable as? AnimatedImageDrawable
                if (anim != null) {
                    anim.repeatCount = AnimatedImageDrawable.REPEAT_INFINITE
                    anim.start()
                }
                onDispose {
                    anim?.stop()
                }
            }
            Box(modifier = modifier.background(backgroundColor)) {
                previewBitmap?.let { bmp ->
                    Image(
                        bitmap = bmp,
                        contentDescription = null,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxSize()
                    )
                }
                AndroidView(
                    factory = { ctx ->
                        ImageView(ctx).apply {
                            scaleType = ImageView.ScaleType.CENTER_CROP
                            clipToOutline = true
                            isClickable = false
                            isFocusable = false
                            setBackgroundColor(backgroundColor.toArgb())
                            setImageDrawable(activeDrawable)
                        }
                    },
                    update = { view ->
                        view.setBackgroundColor(backgroundColor.toArgb())
                        if (view.drawable !== activeDrawable) {
                            view.setImageDrawable(activeDrawable)
                        }
                        val anim = activeDrawable as? AnimatedImageDrawable
                        if (anim != null && !anim.isRunning) {
                            anim.start()
                        }
                    },
                    modifier = Modifier.fillMaxSize()
                )
            }
            return
        }
    }

    val bmp = previewBitmap
    if (bmp != null) {
        Image(
            bitmap = bmp,
            contentDescription = null,
            contentScale = ContentScale.Crop,
            modifier = modifier.background(backgroundColor)
        )
    } else {
        Box(modifier = modifier.background(backgroundColor))
    }
}
