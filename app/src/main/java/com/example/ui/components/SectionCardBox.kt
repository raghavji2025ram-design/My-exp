package com.example.ui.components

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.KeyboardArrowUp
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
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
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.R
import com.example.model.CategoryCollection
import com.example.model.MediaCategory
import com.example.model.PackReason
import com.example.ui.theme.CrispText
import com.example.ui.theme.LocalSectionTheme
import com.example.ui.theme.ObsidianBackground
import kotlin.math.abs
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

private val UnboxEasing = CubicBezierEasing(0.22f, 1f, 0.36f, 1f)

/**
 * Sealed themed deck box ("डब्बा") representing packed cards for the active section.
 * Users can tap the box, swipe up on the box, or switch between any other packed sections below.
 */
@Composable
fun SectionCardBox(
    activeCategory: MediaCategory,
    categories: Map<MediaCategory, CategoryCollection>,
    packedCategories: Set<MediaCategory>,
    packReason: PackReason,
    isHinglish: Boolean,
    reducedMotion: Boolean,
    onSelectCategory: (MediaCategory) -> Unit,
    onOpenBox: (MediaCategory) -> Unit,
    onOpenAllBoxes: () -> Unit,
    modifier: Modifier = Modifier
) {
    val sectionTheme = LocalSectionTheme.current
    val haptic = LocalHapticFeedback.current
    val scope = rememberCoroutineScope()
    val density = LocalDensity.current
    val latestOnOpenBox by rememberUpdatedState(onOpenBox)

    val activeCol = categories[activeCategory] ?: CategoryCollection()
    val favCount = activeCol.favorites.count { !it.isPlaceholder }
    val realExpCount = activeCol.watching.count {
        !it.isPlaceholder && (it.frontPath != null || it.backPath != null || it.title.isNotBlank())
    }
    val expCount = if (realExpCount > 0 || favCount > 0) realExpCount else activeCol.watching.size
    val totalCount = favCount + expCount

    var isUnboxing by remember(activeCategory) { mutableStateOf(false) }
    val unboxProgress = remember(activeCategory) { Animatable(0f) }
    var dragUpPx by remember(activeCategory) { mutableFloatStateOf(0f) }

    LaunchedEffect(activeCategory) {
        isUnboxing = false
        dragUpPx = 0f
        unboxProgress.snapTo(0f)
    }

    fun triggerOpen() {
        if (isUnboxing) return
        isUnboxing = true
        haptic.performHapticFeedback(HapticFeedbackType.LongPress)
        scope.launch {
            if (!reducedMotion) {
                unboxProgress.animateTo(
                    targetValue = 1f,
                    animationSpec = tween(durationMillis = 360, easing = UnboxEasing)
                )
                delay(40L)
            }
            latestOnOpenBox(activeCategory)
        }
    }

    val breatheScale = if (!reducedMotion && !isUnboxing) {
        val transition = rememberInfiniteTransition(label = "box_breathe")
        val value by transition.animateFloat(
            initialValue = 0.985f,
            targetValue = 1.015f,
            animationSpec = infiniteRepeatable(
                animation = tween(durationMillis = 2000, easing = FastOutSlowInEasing),
                repeatMode = RepeatMode.Reverse
            ),
            label = "box_scale"
        )
        value
    } else {
        1f
    }

    val categoryLabel = when (activeCategory) {
        MediaCategory.ANIME -> stringResource(R.string.category_anime)
        MediaCategory.SERIES -> stringResource(R.string.category_series)
        MediaCategory.MOVIE -> stringResource(R.string.category_movie)
        MediaCategory.ANIMATED -> stringResource(R.string.category_animated)
        MediaCategory.MUSIC -> stringResource(R.string.category_music)
    }

    val reasonBadge = when (packReason) {
        PackReason.IMPORTED -> stringResource(
            if (isHinglish) R.string.pack_badge_imported_hi else R.string.pack_badge_imported
        )
        PackReason.DAILY_PACK -> stringResource(
            if (isHinglish) R.string.pack_badge_daily_hi else R.string.pack_badge_daily
        )
        PackReason.EVERY_OPEN -> stringResource(
            if (isHinglish) R.string.pack_badge_every_open_hi else R.string.pack_badge_every_open
        )
    }

    val boxTitle = stringResource(
        if (isHinglish) R.string.pack_box_title_format_hi else R.string.pack_box_title_format,
        categoryLabel
    )
    val openCd = stringResource(R.string.cd_open_section_box, categoryLabel)

    val glowPrimaryState = rememberUpdatedState(sectionTheme.glowPrimary)
    val glowSecondaryState = rememberUpdatedState(sectionTheme.glowSecondary)
    val glowAlphaState = rememberUpdatedState(sectionTheme.glowPrimaryAlpha)

    BoxWithConstraints(
        modifier = modifier
            .fillMaxSize()
            .testTag("section_card_box_root"),
        contentAlignment = Alignment.Center
    ) {
        val boxWidth = (maxWidth * 0.62f).coerceIn(190.dp, 250.dp)
        val boxHeight = (boxWidth * 1.16f).coerceAtMost(maxHeight * 0.56f)
        val glowSize = minOf(maxWidth, maxHeight) * 0.95f
        val swipeThresholdPx = with(density) { 46.dp.toPx() }

        // Ambient radial section glow behind the sealed box
        Spacer(
            modifier = Modifier
                .requiredSize(glowSize)
                .drawWithCache {
                    val centerOffset = Offset(size.width * 0.5f, size.height * 0.45f)
                    val radius = size.minDimension * 0.48f
                    val primary = glowPrimaryState.value
                    val secondary = glowSecondaryState.value
                    val alpha = glowAlphaState.value
                    val brush = Brush.radialGradient(
                        colorStops = arrayOf(
                            0.0f to primary.copy(alpha = (alpha * 1.15f).coerceAtMost(0.68f)),
                            0.48f to primary.copy(alpha = alpha * 0.68f),
                            0.78f to secondary.copy(alpha = alpha * 0.25f),
                            1.0f to Color.Transparent
                        ),
                        center = centerOffset,
                        radius = radius
                    )
                    onDrawBehind {
                        drawCircle(brush = brush, radius = radius, center = centerOffset)
                    }
                }
        )

        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 20.dp, vertical = 10.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.SpaceBetween
        ) {
            // Top Pack Reason Pill
            Row(
                modifier = Modifier
                    .clip(CircleShape)
                    .background(
                        if (sectionTheme.isLight) sectionTheme.deepContainer
                        else sectionTheme.deepContainer.copy(alpha = 0.62f)
                    )
                    .border(1.dp, sectionTheme.accentTint.copy(alpha = 0.65f), CircleShape)
                    .padding(horizontal = 14.dp, vertical = 6.dp)
                    .testTag("section_box_reason_badge"),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Icon(
                    imageVector = Icons.Rounded.Lock,
                    contentDescription = null,
                    tint = sectionTheme.accentTint,
                    modifier = Modifier.size(14.dp)
                )
                Text(
                    text = reasonBadge,
                    style = MaterialTheme.typography.labelMedium.copy(
                        fontWeight = FontWeight.ExtraBold,
                        letterSpacing = 0.9.sp
                    ),
                    color = sectionTheme.onDeepContainer
                )
            }

            // Hero 3D Collectible Box ("डब्बा") with lid-pop animation & swipe/tap trigger
            val progress = unboxProgress.value
            val dragLiftRatio = (abs(dragUpPx) / swipeThresholdPx).coerceIn(0f, 1f) * 0.32f
            val effectiveProgress = maxOf(progress, dragLiftRatio)
            val boxScale = breatheScale * (1f + effectiveProgress * 0.08f)

            Box(
                modifier = Modifier
                    .size(width = boxWidth, height = boxHeight)
                    .graphicsLayer {
                        scaleX = boxScale
                        scaleY = boxScale
                        alpha = (1f - progress * 0.65f).coerceIn(0.25f, 1f)
                    }
                    .pointerInput(activeCategory, isUnboxing) {
                        detectTapGestures(onTap = { triggerOpen() })
                    }
                    .pointerInput(activeCategory, isUnboxing, swipeThresholdPx) {
                        detectVerticalDragGestures(
                            onDragStart = { dragUpPx = 0f },
                            onDragEnd = {
                                if (dragUpPx <= -swipeThresholdPx) {
                                    triggerOpen()
                                } else {
                                    dragUpPx = 0f
                                }
                            },
                            onDragCancel = { dragUpPx = 0f },
                            onVerticalDrag = { change, dragAmount ->
                                change.consume()
                                if (!isUnboxing) {
                                    dragUpPx = (dragUpPx + dragAmount).coerceAtMost(0f)
                                    if (dragUpPx <= -swipeThresholdPx * 1.15f) {
                                        triggerOpen()
                                    }
                                }
                            }
                        )
                    }
                    .semantics { contentDescription = openCd }
                    .testTag("section_box_hero"),
                contentAlignment = Alignment.Center
            ) {
                val panelBg = sectionTheme.panelBg
                val deepBg = sectionTheme.deepContainer
                val accent = sectionTheme.accentFill
                val accentTint = sectionTheme.accentTint
                val outlineA = sectionTheme.cardOutlineSecondary
                val outlineB = sectionTheme.cardOutline

                // Peeking card stack inside box as lid lifts
                if (effectiveProgress > 0.04f) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth(0.68f)
                            .height(boxHeight * 0.54f)
                            .align(Alignment.TopCenter)
                            .graphicsLayer {
                                translationY = (1f - effectiveProgress) * 26.dp.toPx() - effectiveProgress * 18.dp.toPx()
                                alpha = effectiveProgress.coerceIn(0f, 1f)
                            }
                            .clip(RoundedCornerShape(24.dp))
                            .background(
                                Brush.linearGradient(listOf(outlineA, outlineB))
                            )
                            .border(1.2.dp, CrispText.copy(alpha = 0.7f), RoundedCornerShape(24.dp)),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = "MY EXP",
                            style = MaterialTheme.typography.labelLarge.copy(
                                fontWeight = FontWeight.ExtraBold,
                                letterSpacing = 1.4.sp
                            ),
                            color = ObsidianBackground
                        )
                    }
                }

                // Main Box Body
                Canvas(modifier = Modifier.fillMaxSize()) {
                    val w = size.width
                    val h = size.height
                    val corner = 34.dp.toPx()
                    val bodyTop = h * 0.19f
                    val bodyHeight = h - bodyTop

                    // Outer dark/tinted box shell
                    drawRoundRect(
                        brush = Brush.verticalGradient(
                            colors = listOf(deepBg, panelBg)
                        ),
                        topLeft = Offset(0f, bodyTop),
                        size = Size(w, bodyHeight),
                        cornerRadius = CornerRadius(corner, corner)
                    )

                    // Vertical foil ribbon accent down center
                    val ribbonWidth = w * 0.16f
                    drawRoundRect(
                        brush = Brush.verticalGradient(
                            colors = listOf(outlineA.copy(alpha = 0.28f), outlineB.copy(alpha = 0.14f))
                        ),
                        topLeft = Offset((w - ribbonWidth) * 0.5f, bodyTop),
                        size = Size(ribbonWidth, bodyHeight),
                        cornerRadius = CornerRadius(10.dp.toPx(), 10.dp.toPx())
                    )

                    // Box rim border
                    drawRoundRect(
                        brush = Brush.linearGradient(listOf(outlineA, outlineB)),
                        topLeft = Offset(1.dp.toPx(), bodyTop),
                        size = Size(w - 2.dp.toPx(), bodyHeight - 1.dp.toPx()),
                        cornerRadius = CornerRadius(corner, corner),
                        style = Stroke(width = 1.8.dp.toPx())
                    )

                    // Animated Box Lid (lifts upward & tilts back when swiped/tapped)
                    val lidLift = effectiveProgress * (h * 0.24f)
                    val lidHeight = h * 0.27f
                    drawRoundRect(
                        brush = Brush.linearGradient(
                            colors = listOf(
                                deepBg,
                                accentTint.copy(alpha = 0.34f),
                                panelBg
                            )
                        ),
                        topLeft = Offset(-2.dp.toPx(), (h * 0.04f) - lidLift),
                        size = Size(w + 4.dp.toPx(), lidHeight),
                        cornerRadius = CornerRadius(28.dp.toPx(), 28.dp.toPx())
                    )
                    drawRoundRect(
                        brush = Brush.linearGradient(listOf(outlineA, outlineB)),
                        topLeft = Offset(-1.dp.toPx(), (h * 0.04f) - lidLift),
                        size = Size(w + 2.dp.toPx(), lidHeight),
                        cornerRadius = CornerRadius(28.dp.toPx(), 28.dp.toPx()),
                        style = Stroke(width = 1.9.dp.toPx())
                    )

                    // Horizontal metallic clasp across lid bottom
                    val claspW = w * 0.30f
                    val claspH = 10.dp.toPx()
                    drawRoundRect(
                        color = accent,
                        topLeft = Offset((w - claspW) * 0.5f, (h * 0.28f) - lidLift),
                        size = Size(claspW, claspH),
                        cornerRadius = CornerRadius(5.dp.toPx(), 5.dp.toPx())
                    )
                }

                // Box Front Label & Card Count Details
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .align(Alignment.BottomCenter)
                        .padding(horizontal = 14.dp, vertical = 14.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Text(
                        text = boxTitle,
                        style = MaterialTheme.typography.titleLarge.copy(
                            fontWeight = FontWeight.ExtraBold
                        ),
                        color = sectionTheme.primaryText,
                        textAlign = TextAlign.Center,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )

                    Box(
                        modifier = Modifier
                            .clip(CircleShape)
                            .background(sectionTheme.accentFill)
                            .border(
                                width = 1.dp,
                                color = sectionTheme.accentFillBorder,
                                shape = CircleShape
                            )
                            .padding(horizontal = 14.dp, vertical = 5.dp)
                    ) {
                        Text(
                            text = stringResource(
                                if (isHinglish) R.string.pack_box_total_cards_hi else R.string.pack_box_total_cards,
                                totalCount
                            ),
                            style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold),
                            color = sectionTheme.onAccentFill,
                            maxLines = 1
                        )
                    }

                    Text(
                        text = stringResource(R.string.pack_box_breakdown, favCount, expCount),
                        style = MaterialTheme.typography.labelSmall,
                        color = sectionTheme.secondaryText,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }

            // Bottom CTA + Multi-section box switcher strip
            Column(
                modifier = Modifier.fillMaxWidth(),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Row(
                    modifier = Modifier
                        .height(48.dp)
                        .clip(CircleShape)
                        .background(sectionTheme.accentFill)
                        .then(
                            if (sectionTheme.accentFillBorder.alpha > 0f) {
                                Modifier.border(1.dp, sectionTheme.accentFillBorder, CircleShape)
                            } else {
                                Modifier
                            }
                        )
                        .clickable { triggerOpen() }
                        .padding(horizontal = 22.dp)
                        .testTag("section_box_open_button"),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Icon(
                        imageVector = Icons.Rounded.KeyboardArrowUp,
                        contentDescription = null,
                        tint = sectionTheme.onAccentFill,
                        modifier = Modifier.size(20.dp)
                    )
                    Text(
                        text = stringResource(
                            if (isHinglish) R.string.pack_box_open_cta_hi else R.string.pack_box_open_cta
                        ),
                        style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold),
                        color = sectionTheme.onAccentFill,
                        maxLines = 1
                    )
                }

                if (packedCategories.size > 1) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.Center,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(
                            modifier = Modifier
                                .weight(1f, fill = false)
                                .horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            MediaCategory.entries.filter { it in packedCategories }.forEach { cat ->
                                val isCurrent = cat == activeCategory
                                val label = when (cat) {
                                    MediaCategory.ANIME -> stringResource(R.string.category_anime)
                                    MediaCategory.SERIES -> stringResource(R.string.category_series)
                                    MediaCategory.MOVIE -> stringResource(R.string.category_movie)
                                    MediaCategory.ANIMATED -> stringResource(R.string.category_animated)
                                    MediaCategory.MUSIC -> stringResource(R.string.category_music)
                                }
                                Box(
                                    modifier = Modifier
                                        .height(32.dp)
                                        .clip(CircleShape)
                                        .background(
                                            if (isCurrent) sectionTheme.deepContainer
                                            else sectionTheme.surfaceElevated
                                        )
                                        .border(
                                            1.dp,
                                            if (isCurrent) sectionTheme.accentTint else sectionTheme.subtleBorder,
                                            CircleShape
                                        )
                                        .clickable { onSelectCategory(cat) }
                                        .padding(horizontal = 10.dp)
                                        .testTag("packed_section_chip_${cat.name.lowercase()}"),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Text(
                                        text = label,
                                        style = MaterialTheme.typography.labelSmall.copy(
                                            fontWeight = if (isCurrent) FontWeight.Bold else FontWeight.Medium
                                        ),
                                        color = if (isCurrent) sectionTheme.accentTint else sectionTheme.secondaryText,
                                        maxLines = 1
                                    )
                                }
                            }
                        }

                        Spacer(modifier = Modifier.width(8.dp))

                        Text(
                            text = stringResource(
                                if (isHinglish) R.string.pack_box_open_all_hi else R.string.pack_box_open_all,
                                packedCategories.size
                            ),
                            style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                            color = sectionTheme.accentTint,
                            modifier = Modifier
                                .clip(CircleShape)
                                .clickable(onClick = onOpenAllBoxes)
                                .padding(horizontal = 8.dp, vertical = 6.dp)
                                .testTag("section_box_open_all_button")
                        )
                    }
                }
            }
        }
    }
}
