package com.example.ui.components

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.util.VelocityTracker
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import coil.request.ImageRequest
import com.example.R
import com.example.model.PosterCard
import com.example.model.SecretCards
import com.example.ui.theme.CrispText
import com.example.ui.theme.LocalSectionTheme
import com.example.ui.theme.ObsidianBackground
import java.io.File
import kotlin.math.abs
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

private val FlipEasing = CubicBezierEasing(0.2f, 0.8f, 0.2f, 1.0f)
private val CardShape = RoundedCornerShape(28.dp)

/**
 * 2:3 flippable 3D poster card with distinct Front and Back faces.
 * - Shows uploaded face photo (object-fit cover) if present.
 * - Falls back to [defaultBackgroundResId] if provided.
 * - Otherwise renders the dark glass card with top-edge section glow & soft white light-leak.
 */
@Composable
fun FlipCard(
    card: PosterCard,
    isFlipped: Boolean,
    isCenter: Boolean,
    cardWidth: Dp,
    cardHeight: Dp,
    defaultBackgroundResId: Int? = null,
    reducedMotion: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    onLongPressChange: (Boolean) -> Unit = {},
    frontOverlay: @Composable BoxScope.() -> Unit = {},
    backOverlay: @Composable BoxScope.() -> Unit = {}
) {
    val densityObj = LocalDensity.current
    val density = densityObj.density
    val haptic = LocalHapticFeedback.current
    val scope = rememberCoroutineScope()
    val sectionTheme = LocalSectionTheme.current
    val glowPrimaryState = rememberUpdatedState(sectionTheme.glowPrimary)
    val glowSecondaryState = rememberUpdatedState(sectionTheme.glowSecondary)
    val glowAlphaState = rememberUpdatedState(sectionTheme.glowPrimaryAlpha)
    val isCenterState = rememberUpdatedState(isCenter)
    val latestIsFlipped by rememberUpdatedState(isFlipped)
    val latestReducedMotion by rememberUpdatedState(reducedMotion)
    val latestOnClick by rememberUpdatedState(onClick)
    val latestOnLongPressChange by rememberUpdatedState(onLongPressChange)

    val isSecretCard = card.sourceResultId == SecretCards.RAGHAV_CARD_ID

    var isHolding by remember(card.id) { mutableStateOf(false) }
    var isDraggingFlip by remember(card.id) { mutableStateOf(false) }
    var dragRotationY by remember(card.id) { mutableFloatStateOf(if (isFlipped) 180f else 0f) }
    val rotationYAnimatable = remember(card.id) { Animatable(if (isFlipped) 180f else 0f) }

    DisposableEffect(card.id) {
        onDispose {
            if (isHolding) {
                isHolding = false
                latestOnLongPressChange(false)
            }
            isDraggingFlip = false
        }
    }

    LaunchedEffect(card.id, isFlipped, reducedMotion) {
        if (!isDraggingFlip) {
            val target = if (isFlipped) 180f else 0f
            if (reducedMotion) {
                rotationYAnimatable.snapTo(target)
            } else if (abs(rotationYAnimatable.value - target) > 0.1f) {
                rotationYAnimatable.animateTo(
                    targetValue = target,
                    animationSpec = tween(durationMillis = 380, easing = FlipEasing)
                )
            }
        }
    }

    val holdScale by animateFloatAsState(
        targetValue = if (isHolding) 1.035f else 1f,
        animationSpec = if (reducedMotion) snap() else spring(stiffness = Spring.StiffnessMediumLow),
        label = "hold_scale"
    )

    val showingBack by remember(card.id) {
        derivedStateOf {
            (if (isDraggingFlip) dragRotationY else rotationYAnimatable.value) > 90f
        }
    }
    val borderAlpha = if (isCenter || isHolding) {
        sectionTheme.cardOutlineCenterAlpha
    } else {
        sectionTheme.cardOutlineSideAlpha
    }
    val borderBrush = remember(sectionTheme, borderAlpha, isSecretCard) {
        if (isSecretCard) {
            Brush.linearGradient(
                colors = listOf(
                    Color(0xFFF6D365).copy(alpha = borderAlpha),
                    Color(0xFFD49724).copy(alpha = borderAlpha)
                )
            )
        } else {
            Brush.linearGradient(
                colors = listOf(
                    sectionTheme.cardOutlineSecondary.copy(alpha = borderAlpha),
                    sectionTheme.cardOutline.copy(alpha = borderAlpha)
                )
            )
        }
    }

    val context = LocalContext.current
    androidx.compose.runtime.LaunchedEffect(card.id, card.frontPath, card.backPath) {
        val loader = coil.Coil.imageLoader(context)
        card.frontPath?.let { path ->
            loader.enqueue(
                ImageRequest.Builder(context)
                    .data(File(path))
                    .build()
            )
        }
        card.backPath?.let { path ->
            loader.enqueue(
                ImageRequest.Builder(context)
                    .data(File(path))
                    .build()
            )
        }
    }

    val gestureModifier = if (isSecretCard && isCenter) {
        val commitThresholdPx = with(densityObj) { 32.dp.toPx() }
        val fullFlipDragPx = with(densityObj) { (cardHeight * 0.48f).coerceAtLeast(96.dp).toPx() }
        val velocityThresholdPx = with(densityObj) { 420.dp.toPx() }

        Modifier.pointerInput(card.id, isCenter, fullFlipDragPx) {
            val touchSlop = viewConfiguration.touchSlop
            val longPressTimeoutMs = viewConfiguration.longPressTimeoutMillis

            awaitEachGesture {
                val down = awaitFirstDown(
                    requireUnconsumed = true,
                    pass = PointerEventPass.Main
                )
                val startX = down.position.x
                val startY = down.position.y
                var totalDy = 0f
                var axisLocked = 0 // 0 = undecided, 1 = vertical swipe-up flip, -1 = horizontal (yield)
                var longPressed = false
                var handledRelease = false
                val velocityTracker = VelocityTracker()

                val longPressJob = scope.launch {
                    delay(longPressTimeoutMs)
                    longPressed = true
                    haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                    isHolding = true
                    latestOnLongPressChange(true)
                }

                try {
                    while (true) {
                        val event = awaitPointerEvent(PointerEventPass.Main)
                        val change = event.changes.firstOrNull { it.id == down.id } ?: break
                        if (!change.pressed) {
                            break
                        }

                        if (longPressed) {
                            change.consume()
                            continue
                        }

                        val dxFromStart = change.position.x - startX
                        val dyFromStart = change.position.y - startY

                        if (axisLocked == 0) {
                            if (abs(dxFromStart) > touchSlop || abs(dyFromStart) > touchSlop) {
                                longPressJob.cancel()
                                if (abs(dyFromStart) > abs(dxFromStart)) {
                                    axisLocked = 1
                                    isDraggingFlip = true
                                    dragRotationY = rotationYAnimatable.value
                                    scope.launch { rotationYAnimatable.stop() }
                                    velocityTracker.resetTracking()
                                    velocityTracker.addPosition(change.uptimeMillis, change.position)
                                    change.consume()
                                } else {
                                    axisLocked = -1
                                    break
                                }
                            }
                        }

                        if (axisLocked == 1) {
                            change.consume()
                            velocityTracker.addPosition(change.uptimeMillis, change.position)
                            totalDy = dyFromStart
                            val upDistance = (-totalDy).coerceAtLeast(0f)
                            val progress = (upDistance / fullFlipDragPx).coerceIn(0f, 1f)
                            dragRotationY = if (!latestIsFlipped) {
                                progress * 172f
                            } else {
                                180f - (progress * 172f)
                            }
                        }
                    }

                    longPressJob.cancel()
                    if (longPressed) {
                        handledRelease = true
                        if (isHolding) {
                            isHolding = false
                            latestOnLongPressChange(false)
                        }
                    } else if (axisLocked == 1) {
                        handledRelease = true
                        val upDistance = (-totalDy).coerceAtLeast(0f)
                        val velY = velocityTracker.calculateVelocity().y
                        val shouldFlip = upDistance >= commitThresholdPx ||
                            (upDistance > touchSlop && velY <= -velocityThresholdPx)
                        val releaseAngle = dragRotationY
                        if (shouldFlip) {
                            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            scope.launch {
                                rotationYAnimatable.snapTo(releaseAngle)
                                isDraggingFlip = false
                                latestOnClick()
                            }
                        } else {
                            scope.launch {
                                rotationYAnimatable.snapTo(releaseAngle)
                                isDraggingFlip = false
                                val target = if (latestIsFlipped) 180f else 0f
                                if (latestReducedMotion) {
                                    rotationYAnimatable.snapTo(target)
                                } else {
                                    rotationYAnimatable.animateTo(
                                        targetValue = target,
                                        animationSpec = tween(durationMillis = 220, easing = FlipEasing)
                                    )
                                }
                            }
                        }
                    } else if (axisLocked == 0) {
                        handledRelease = true
                        latestOnClick()
                    }
                } finally {
                    longPressJob.cancel()
                    if (isHolding) {
                        isHolding = false
                        latestOnLongPressChange(false)
                    }
                    if (!handledRelease && isDraggingFlip) {
                        isDraggingFlip = false
                        val target = if (latestIsFlipped) 180f else 0f
                        scope.launch { rotationYAnimatable.snapTo(target) }
                    }
                }
            }
        }
    } else {
        Modifier.pointerInput(card.id) {
            detectTapGestures(
                onPress = {
                    try {
                        tryAwaitRelease()
                    } finally {
                        if (isHolding) {
                            isHolding = false
                            latestOnLongPressChange(false)
                        }
                    }
                },
                onLongPress = {
                    haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                    isHolding = true
                    latestOnLongPressChange(true)
                },
                onTap = {
                    latestOnClick()
                }
            )
        }
    }

    Box(
        modifier = modifier
            .size(width = cardWidth, height = cardHeight)
            // Soft outer section-matched aura cached across frames without heavy blur shadows
            .drawWithCache {
                val centerOffset = Offset(size.width * 0.5f, size.height * 0.5f)
                val auraRadius = size.maxDimension * 0.56f
                val primaryGlow = glowPrimaryState.value
                val secondaryGlow = glowSecondaryState.value
                val baseAlpha = glowAlphaState.value
                val auraBrush = Brush.radialGradient(
                    colorStops = arrayOf(
                        0.00f to primaryGlow.copy(alpha = (baseAlpha * 1.15f).coerceAtMost(0.62f)),
                        0.50f to primaryGlow.copy(alpha = (baseAlpha * 0.58f)),
                        0.80f to secondaryGlow.copy(alpha = (baseAlpha * 0.18f)),
                        1.00f to Color.Transparent
                    ),
                    center = centerOffset,
                    radius = auraRadius
                )
                onDrawBehind {
                    if (isCenterState.value) {
                        drawCircle(
                            brush = auraBrush,
                            radius = auraRadius,
                            center = centerOffset
                        )
                    }
                }
            }
            .graphicsLayer {
                scaleX = holdScale
                scaleY = holdScale
                rotationY = if (isDraggingFlip) dragRotationY else rotationYAnimatable.value
                cameraDistance = 12f * density
            }
            .clip(CardShape)
            .background(sectionTheme.panelBg)
            .border(
                width = if (isCenter || isHolding) 1.7.dp else 1.2.dp,
                brush = borderBrush,
                shape = CardShape
            )
            .then(gestureModifier)
    ) {
        if (!showingBack) {
            // FRONT FACE
            Box(modifier = Modifier.fillMaxSize()) {
                if (isSecretCard) {
                    RawGifMedia(
                        resId = R.raw.secret_raghav_card,
                        reducedMotion = reducedMotion,
                        maxDecodeHeightPx = 640,
                        backgroundColor = Color(0xFF1A1205),
                        modifier = Modifier.fillMaxSize()
                    )
                    SecretBetaBadge(
                        modifier = Modifier
                            .align(Alignment.TopEnd)
                            .padding(10.dp)
                    )
                } else {
                    PosterCardFace(
                        faceImagePath = card.frontPath,
                        defaultBackgroundResId = defaultBackgroundResId,
                        contentDescription = stringResource(R.string.cd_poster_front)
                    )
                }
                frontOverlay()
            }
        } else {
            // BACK FACE (counter-rotated 180deg so contents are not mirrored)
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .graphicsLayer { rotationY = 180f }
            ) {
                if (isSecretCard) {
                    val backImageResId = if (sectionTheme.isLight) {
                        R.drawable.secret_raghav_back_dark
                    } else {
                        R.drawable.secret_raghav_back_white
                    }
                    val backContainerColor = if (sectionTheme.isLight) {
                        Color(0xFF090909)
                    } else {
                        Color.White
                    }
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .background(backContainerColor),
                        contentAlignment = Alignment.Center
                    ) {
                        Image(
                            painter = painterResource(id = backImageResId),
                            contentDescription = stringResource(R.string.cd_poster_back),
                            contentScale = ContentScale.Fit,
                            modifier = Modifier.fillMaxSize()
                        )
                    }
                    SecretBetaBadge(
                        modifier = Modifier
                            .align(Alignment.TopEnd)
                            .padding(10.dp)
                    )
                } else {
                    PosterCardFace(
                        faceImagePath = card.backPath,
                        defaultBackgroundResId = defaultBackgroundResId,
                        contentDescription = stringResource(R.string.cd_poster_back)
                    )
                    backOverlay()
                }
            }
        }
    }
}

@Composable
private fun SecretBetaBadge(modifier: Modifier = Modifier) {
    Box(
        modifier = modifier
            .clip(CircleShape)
            .background(ObsidianBackground.copy(alpha = 0.86f))
            .border(1.dp, Color(0xFFF6D365).copy(alpha = 0.85f), CircleShape)
            .padding(horizontal = 8.dp, vertical = 3.dp)
            .testTag("secret_card_beta_badge")
    ) {
        Text(
            text = stringResource(R.string.secret_card_beta_badge),
            style = MaterialTheme.typography.labelSmall.copy(
                fontSize = 9.5.sp,
                fontWeight = FontWeight.ExtraBold,
                letterSpacing = 0.8.sp
            ),
            color = Color(0xFFF6D365),
            maxLines = 1
        )
    }
}

@Composable
private fun PosterCardFace(
    faceImagePath: String?,
    defaultBackgroundResId: Int?,
    contentDescription: String
) {
    val sectionTheme = LocalSectionTheme.current
    if (faceImagePath != null) {
        val context = LocalContext.current
        val request = remember(faceImagePath, context) {
            ImageRequest.Builder(context)
                .data(File(faceImagePath))
                .crossfade(false)
                .build()
        }
        AsyncImage(
            model = request,
            contentDescription = contentDescription,
            contentScale = ContentScale.Crop,
            modifier = Modifier.fillMaxSize()
        )
    } else if (defaultBackgroundResId != null) {
        Image(
            painter = painterResource(id = defaultBackgroundResId),
            contentDescription = contentDescription,
            contentScale = ContentScale.Crop,
            modifier = Modifier.fillMaxSize()
        )
    } else {
        // Fallback glass card with top-edge section light leak
        Canvas(modifier = Modifier.fillMaxSize()) {
            drawRect(
                brush = Brush.verticalGradient(
                    colors = listOf(
                        sectionTheme.panelBg,
                        sectionTheme.screenBg
                    )
                )
            )
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(
                        sectionTheme.glowPrimary.copy(alpha = 0.36f),
                        sectionTheme.glowSecondary.copy(alpha = 0.14f),
                        Color.Transparent
                    ),
                    center = Offset(size.width * 0.5f, size.height * 0.02f),
                    radius = size.width * 0.95f
                ),
                radius = size.width * 0.95f,
                center = Offset(size.width * 0.5f, size.height * 0.02f)
            )
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(
                        CrispText.copy(alpha = 0.28f),
                        CrispText.copy(alpha = 0.06f),
                        Color.Transparent
                    ),
                    center = Offset(size.width * 0.5f, 0f),
                    radius = size.width * 0.48f
                ),
                radius = size.width * 0.48f,
                center = Offset(size.width * 0.5f, 0f)
            )
        }
    }
}
