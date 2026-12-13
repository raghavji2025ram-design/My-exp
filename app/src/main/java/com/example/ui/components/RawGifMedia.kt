package com.example.ui.components

import android.graphics.BitmapFactory
import android.graphics.ImageDecoder
import android.graphics.drawable.AnimatedImageDrawable
import android.graphics.drawable.Drawable
import android.os.Build
import android.widget.ImageView
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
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

/**
 * Renders a bundled raw GIF resource (`res/raw/` GIF) with hardware-accelerated
 * [AnimatedImageDrawable] on Android 9+ and sampled [BitmapFactory] fallback on older APIs.
 */
@Composable
fun RawGifMedia(
    resId: Int,
    reducedMotion: Boolean,
    modifier: Modifier = Modifier,
    maxDecodeHeightPx: Int = 640,
    backgroundColor: Color = Color(0xFF06070A)
) {
    val context = LocalContext.current
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
        val decodedDrawable by produceState<Drawable?>(initialValue = null, context, resId, maxDecodeHeightPx) {
            value = withContext(Dispatchers.IO) {
                runCatching {
                    val source = ImageDecoder.createSource(context.resources, resId)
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
            DisposableEffect(activeDrawable, reducedMotion) {
                val anim = activeDrawable as? AnimatedImageDrawable
                if (anim != null) {
                    anim.repeatCount = AnimatedImageDrawable.REPEAT_INFINITE
                    if (reducedMotion) anim.stop() else anim.start()
                }
                onDispose {
                    anim?.stop()
                }
            }
            AndroidView(
                factory = { ctx ->
                    ImageView(ctx).apply {
                        scaleType = ImageView.ScaleType.CENTER_CROP
                        isClickable = false
                        isFocusable = false
                        setBackgroundColor(backgroundColor.toArgb())
                        setImageDrawable(activeDrawable)
                    }
                },
                update = { view ->
                    if (view.drawable !== activeDrawable) {
                        view.setImageDrawable(activeDrawable)
                    }
                    val anim = activeDrawable as? AnimatedImageDrawable
                    if (anim != null) {
                        if (reducedMotion) {
                            anim.stop()
                        } else if (!anim.isRunning) {
                            anim.start()
                        }
                    }
                },
                modifier = modifier.background(backgroundColor)
            )
            return
        }
    }

    val fallbackBitmap by produceState<ImageBitmap?>(initialValue = null, context, resId, maxDecodeHeightPx) {
        value = withContext(Dispatchers.IO) {
            runCatching {
                val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
                context.resources.openRawResource(resId).use { stream ->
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
                context.resources.openRawResource(resId).use { stream ->
                    BitmapFactory.decodeStream(stream, null, opts)?.asImageBitmap()
                }
            }.getOrNull()
        }
    }
    val bmp = fallbackBitmap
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
