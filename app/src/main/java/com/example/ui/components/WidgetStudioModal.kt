package com.example.ui.components

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Star
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.zIndex
import coil.compose.AsyncImage
import coil.request.ImageRequest
import com.example.R
import com.example.model.MediaCategory
import com.example.model.PosterSettings
import com.example.model.SecretCards
import com.example.model.UserProfile
import com.example.ui.theme.AnimatedOrange
import com.example.ui.theme.AnimeSkyBlue
import com.example.ui.theme.BannerGradientExtractor
import com.example.ui.theme.CrispText
import com.example.ui.theme.LightAnimatedTint
import com.example.ui.theme.LightAnimeTint
import com.example.ui.theme.LightInk
import com.example.ui.theme.LightMusicTint
import com.example.ui.theme.LightSeriesTint
import com.example.ui.theme.LocalSectionTheme
import com.example.ui.theme.MovieSilverTint
import com.example.ui.theme.MusicLime
import com.example.ui.theme.ObsidianBackground
import com.example.ui.theme.SeriesPurpleOutline
import com.example.widget.InternetBenchmarkSnapshot
import com.example.widget.SectionBreakdown
import com.example.widget.TasteAuraProfile
import com.example.widget.WidgetAuraStyle
import java.io.File

private val WidgetStudioOuterShape = RoundedCornerShape(34.dp)
private val WidgetPreviewOuterShape = RoundedCornerShape(34.dp)
private val WidgetPreviewSheetShape = RoundedCornerShape(26.dp)
private val WidgetBlackCapsuleShape = RoundedCornerShape(100.dp)

@Composable
fun WidgetStudioModal(
    isOpen: Boolean,
    userProfile: UserProfile,
    auraProfile: TasteAuraProfile,
    benchmark: InternetBenchmarkSnapshot,
    resolvedBannerPath: String?,
    resolvedBannerIsSecret: Boolean,
    settings: PosterSettings,
    isSyncingBenchmark: Boolean,
    isHinglish: Boolean,
    reducedMotion: Boolean,
    onSelectAuraStyle: (WidgetAuraStyle) -> Unit,
    onToggleUseBanner: (Boolean) -> Unit,
    onSyncLiveBenchmark: () -> Unit,
    onPinHomeWidget: () -> Unit,
    onSelectCategory: (MediaCategory) -> Unit,
    onDismiss: () -> Unit
) {
    BackHandler(enabled = isOpen) {
        onDismiss()
    }

    val sectionTheme = LocalSectionTheme.current
    Box(
        modifier = Modifier
            .fillMaxSize()
            .zIndex(34f),
        contentAlignment = Alignment.Center
    ) {
        AnimatedVisibility(
            visible = isOpen,
            enter = fadeIn(),
            exit = fadeOut()
        ) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(
                        ObsidianBackground.copy(alpha = sectionTheme.backdropScrimAlpha.coerceAtLeast(0.78f))
                    )
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null,
                        onClick = onDismiss
                    )
                    .testTag("widget_studio_backdrop")
            )
        }

        AnimatedVisibility(
            visible = isOpen,
            enter = if (reducedMotion) fadeIn() else scaleIn(initialScale = 0.94f) + fadeIn(),
            exit = if (reducedMotion) fadeOut() else scaleOut(targetScale = 0.94f) + fadeOut()
        ) {
            val scrollState = rememberScrollState()
            Column(
                modifier = Modifier
                    .statusBarsPadding()
                    .navigationBarsPadding()
                    .padding(horizontal = 16.dp, vertical = 14.dp)
                    .widthIn(max = 420.dp)
                    .fillMaxWidth()
                    .heightIn(max = 680.dp)
                    .clip(WidgetStudioOuterShape)
                    .background(sectionTheme.panelBg)
                    .border(1.2.dp, sectionTheme.subtleBorder, WidgetStudioOuterShape)
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null,
                        onClick = {}
                    )
                    .verticalScroll(scrollState)
                    .padding(16.dp)
                    .testTag("widget_studio_modal"),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                // Header
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(
                        modifier = Modifier.weight(1f),
                        verticalArrangement = Arrangement.spacedBy(2.dp)
                    ) {
                        Text(
                            text = stringResource(
                                if (isHinglish) R.string.widget_studio_title_hi else R.string.widget_studio_title
                            ),
                            style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold),
                            color = sectionTheme.primaryText
                        )
                        Text(
                            text = stringResource(
                                if (isHinglish) R.string.widget_studio_subtitle_hi else R.string.widget_studio_subtitle
                            ),
                            style = MaterialTheme.typography.bodySmall,
                            color = sectionTheme.secondaryText,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    IconButton(
                        onClick = onDismiss,
                        modifier = Modifier
                            .size(48.dp)
                            .clip(CircleShape)
                            .background(sectionTheme.surfaceElevated)
                            .testTag("widget_studio_close_button")
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Close,
                            contentDescription = stringResource(R.string.cd_close_widget_studio),
                            tint = sectionTheme.primaryText
                        )
                    }
                }

                // Live 4x2 Reference-Matched Widget Replica Preview
                HomeWidgetLivePreviewCard(
                    userProfile = userProfile,
                    auraProfile = auraProfile,
                    resolvedBannerPath = resolvedBannerPath,
                    resolvedBannerIsSecret = resolvedBannerIsSecret,
                    useBanner = settings.widgetUseProfileBanner,
                    reducedMotion = reducedMotion,
                    onSectionTap = { category ->
                        onSelectCategory(category)
                        onDismiss()
                    }
                )

                // Internet Comparison & Global Rank Breakdown Card
                InternetComparisonBreakdownCard(
                    auraProfile = auraProfile,
                    benchmark = benchmark,
                    isSyncing = isSyncingBenchmark,
                    isHinglish = isHinglish,
                    onSyncNow = onSyncLiveBenchmark
                )

                // Customization Controls (Aura Voice + Profile Banner Toggle)
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(22.dp))
                        .background(sectionTheme.surfaceElevated)
                        .padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Text(
                        text = stringResource(
                            if (isHinglish) R.string.widget_style_label_hi else R.string.widget_style_label
                        ),
                        style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold),
                        color = sectionTheme.primaryText
                    )
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(CircleShape)
                            .background(sectionTheme.segmentedTrack)
                            .padding(4.dp),
                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        val styles = listOf(
                            WidgetAuraStyle.PRESTIGE to R.string.widget_style_prestige,
                            WidgetAuraStyle.CONFIDENT to R.string.widget_style_confident,
                            WidgetAuraStyle.POETIC to R.string.widget_style_poetic
                        )
                        styles.forEachIndexed { idx, (style, labelRes) ->
                            val selected = settings.widgetAuraStyle == style
                            Box(
                                modifier = Modifier
                                    .weight(1f)
                                    .height(40.dp)
                                    .clip(CircleShape)
                                    .background(if (selected) sectionTheme.accentFill else Color.Transparent)
                                    .clickable { onSelectAuraStyle(style) }
                                    .testTag("widget_aura_style_$idx"),
                                contentAlignment = Alignment.Center
                            ) {
                                Text(
                                    text = stringResource(labelRes),
                                    style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold),
                                    color = if (selected) sectionTheme.onAccentFill else sectionTheme.primaryText,
                                    maxLines = 1
                                )
                            }
                        }
                    }

                    HorizontalDivider(color = sectionTheme.subtleBorder.copy(alpha = 0.5f))

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = stringResource(
                                if (isHinglish) R.string.widget_banner_toggle_hi else R.string.widget_banner_toggle
                            ),
                            style = MaterialTheme.typography.bodyMedium,
                            color = sectionTheme.primaryText,
                            modifier = Modifier.weight(1f)
                        )
                        Switch(
                            checked = settings.widgetUseProfileBanner,
                            onCheckedChange = onToggleUseBanner,
                            modifier = Modifier.testTag("switch_widget_banner"),
                            colors = SwitchDefaults.colors(
                                checkedThumbColor = sectionTheme.switchCheckedThumb,
                                checkedTrackColor = sectionTheme.switchCheckedTrack,
                                checkedBorderColor = sectionTheme.switchCheckedBorder,
                                uncheckedThumbColor = sectionTheme.secondaryText,
                                uncheckedTrackColor = sectionTheme.switchUncheckedTrack,
                                uncheckedBorderColor = sectionTheme.secondaryText.copy(alpha = 0.45f)
                            )
                        )
                    }
                }

                // Primary Action: Add Widget to Home Screen
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(52.dp)
                        .clip(CircleShape)
                        .background(sectionTheme.accentFill)
                        .then(
                            if (sectionTheme.accentFillBorder.alpha > 0f) {
                                Modifier.border(1.dp, sectionTheme.accentFillBorder, CircleShape)
                            } else {
                                Modifier
                            }
                        )
                        .clickable(onClick = onPinHomeWidget)
                        .padding(horizontal = 18.dp)
                        .testTag("pin_widget_button"),
                    horizontalArrangement = Arrangement.Center,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Add,
                        contentDescription = null,
                        tint = sectionTheme.onAccentFill,
                        modifier = Modifier.size(20.dp)
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = stringResource(
                            if (isHinglish) R.string.widget_pin_button_hi else R.string.widget_pin_button
                        ),
                        style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold),
                        color = sectionTheme.onAccentFill,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        }
    }
}

@Composable
private fun HomeWidgetLivePreviewCard(
    userProfile: UserProfile,
    auraProfile: TasteAuraProfile,
    resolvedBannerPath: String?,
    resolvedBannerIsSecret: Boolean,
    useBanner: Boolean,
    reducedMotion: Boolean,
    onSectionTap: (MediaCategory) -> Unit
) {
    val context = LocalContext.current
    val bannerGradient = BannerGradientExtractor.rememberBannerGradientPalette(
        bannerPath = resolvedBannerPath,
        isSecretBanner = resolvedBannerIsSecret,
        fallbackCategory = auraProfile.dominantCategory
    )
    val darkAccent = if (bannerGradient.isFromBanner) {
        bannerGradient.darkAccentColor
    } else {
        categoryWidgetAccentColor(
            category = auraProfile.dominantCategory,
            isLight = true
        )
    }

    Box(
        modifier = Modifier
            .fillMaxWidth()
            .clip(WidgetPreviewOuterShape)
            .background(
                Brush.linearGradient(
                    colors = listOf(
                        bannerGradient.tertiaryColor,
                        bannerGradient.secondaryColor,
                        bannerGradient.primaryColor
                    )
                )
            )
            .border(
                width = 1.dp,
                color = Color.White.copy(alpha = 0.55f),
                shape = WidgetPreviewOuterShape
            )
            .testTag("widget_studio_preview_card")
    ) {
        // Luminous radial aura focal highlight matching Profile Card gradient
        Box(
            modifier = Modifier
                .matchParentSize()
                .background(
                    Brush.radialGradient(
                        colors = listOf(
                            bannerGradient.primaryColor.copy(alpha = 0.88f),
                            bannerGradient.secondaryColor.copy(alpha = 0.50f),
                            Color.Transparent
                        )
                    )
                )
        )

        // Optional Profile Card Banner softly blended into the aura header shell
        if (useBanner) {
            Box(modifier = Modifier.matchParentSize()) {
                if (resolvedBannerPath != null && !resolvedBannerIsSecret) {
                    val bannerReq = remember(resolvedBannerPath, context) {
                        ImageRequest.Builder(context)
                            .data(File(resolvedBannerPath))
                            .crossfade(false)
                            .build()
                    }
                    AsyncImage(
                        model = bannerReq,
                        contentDescription = null,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxSize(),
                        alpha = 0.52f
                    )
                } else {
                    RawGifMedia(
                        resId = if (resolvedBannerIsSecret) R.raw.secret_raghav_card else R.raw.default_profile_banner,
                        reducedMotion = reducedMotion,
                        maxDecodeHeightPx = 360,
                        backgroundColor = Color.Transparent,
                        modifier = Modifier.fillMaxSize()
                    )
                }
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(
                            Brush.linearGradient(
                                colors = listOf(
                                    bannerGradient.primaryColor.copy(alpha = 0.34f),
                                    bannerGradient.secondaryColor.copy(alpha = 0.38f)
                                )
                            )
                        )
                )
            }
        }

        // Overlapping Inner White Sheet (starting partway down so top aura frame shines through)
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 10.dp, end = 10.dp, top = 56.dp, bottom = 10.dp)
                .clip(WidgetPreviewSheetShape)
                .background(Color.White)
                .border(1.dp, Color(0x14000000), WidgetPreviewSheetShape)
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = 12.dp, end = 12.dp, top = 12.dp, bottom = 14.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                // Space beside overlapping circular avatar -> Name + Rank + Tier
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Spacer(modifier = Modifier.width(80.dp))
                    Column(
                        modifier = Modifier.weight(1f),
                        verticalArrangement = Arrangement.spacedBy(2.dp)
                    ) {
                        Text(
                            text = auraProfile.displayName,
                            style = MaterialTheme.typography.titleMedium.copy(
                                fontWeight = FontWeight.Bold,
                                fontSize = 18.sp
                            ),
                            color = Color(0xFF111318),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = "${auraProfile.topPercentLabel} • ${auraProfile.tierBadge}",
                            style = MaterialTheme.typography.labelSmall.copy(
                                fontWeight = FontWeight.Bold,
                                fontSize = 10.5.sp
                            ),
                            color = darkAccent,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }

                // Jet-Black Full-Width Capsule Bar with 5 Frosted Oval Section Pills
                val breakdownMap = auraProfile.sections.associateBy { it.category }
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(WidgetBlackCapsuleShape)
                        .background(Color(0xFF090A0E))
                        .padding(horizontal = 6.dp, vertical = 5.dp),
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    MediaCategory.entries.forEach { category ->
                        val breakdown = breakdownMap[category]
                        val labelColor = categoryWidgetAccentColor(category, isLight = false)
                        val label = when (category) {
                            MediaCategory.ANIME -> stringResource(R.string.widget_label_anime)
                            MediaCategory.SERIES -> stringResource(R.string.widget_label_series)
                            MediaCategory.MOVIE -> stringResource(R.string.widget_label_movie)
                            MediaCategory.ANIMATED -> stringResource(R.string.widget_label_animated)
                            MediaCategory.MUSIC -> stringResource(R.string.widget_label_music)
                        }
                        val total = breakdown?.totalCards ?: 0
                        val favs = breakdown?.favoritesCount ?: 0
                        val exp = breakdown?.experienceCount ?: 0
                        val prog = breakdown?.progressCount ?: 0
                        val sub = when {
                            prog > 0 && category == MediaCategory.MUSIC -> "${favs}★ ${prog}p"
                            prog > 0 -> "${favs}★ ${prog}ep"
                            else -> "${favs}★ ${exp}e"
                        }

                        Column(
                            modifier = Modifier
                                .weight(1f)
                                .defaultMinSize(minHeight = 46.dp)
                                .clip(WidgetBlackCapsuleShape)
                                .background(Color(0xFF242731))
                                .clickable { onSectionTap(category) }
                                .padding(vertical = 4.dp, horizontal = 2.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.Center
                        ) {
                            Text(
                                text = label,
                                style = MaterialTheme.typography.labelSmall.copy(
                                    fontWeight = FontWeight.ExtraBold,
                                    fontSize = 8.sp
                                ),
                                color = labelColor,
                                maxLines = 1
                            )
                            Text(
                                text = total.toString(),
                                style = MaterialTheme.typography.titleSmall.copy(
                                    fontWeight = FontWeight.ExtraBold,
                                    fontSize = 13.sp
                                ),
                                color = Color.White,
                                maxLines = 1
                            )
                            Text(
                                text = sub,
                                style = MaterialTheme.typography.labelSmall.copy(
                                    fontSize = 7.5.sp
                                ),
                                color = Color(0xFFB4BED0),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }

                // Bottom Editorial Bio Caption: Aura Quote + Internet Rank Line
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 4.dp),
                    verticalArrangement = Arrangement.spacedBy(2.dp)
                ) {
                    Text(
                        text = auraProfile.auraHeadline,
                        style = MaterialTheme.typography.bodySmall.copy(
                            fontSize = 11.5.sp,
                            lineHeight = 15.sp
                        ),
                        color = Color(0xFF525866),
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = auraProfile.globalComparisonLine,
                        style = MaterialTheme.typography.labelSmall.copy(
                            fontWeight = FontWeight.Bold,
                            fontSize = 10.sp
                        ),
                        color = Color(0xFF151822),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        }

        // Overlapping Circular Profile Picture straddling top-left edge of inner white sheet
        val avatarFile = userProfile.avatarPath?.let(::File)?.takeIf { it.exists() }
        Box(
            modifier = Modifier
                .padding(start = 20.dp, top = 22.dp)
                .size(72.dp)
                .aspectRatio(1f)
                .clip(CircleShape)
                .background(Color.White)
                .border(
                    width = 1.6.dp,
                    brush = Brush.linearGradient(
                        colors = listOf(bannerGradient.primaryColor, bannerGradient.secondaryColor)
                    ),
                    shape = CircleShape
                )
                .padding(3.5.dp)
                .clip(CircleShape)
                .background(bannerGradient.tertiaryColor.copy(alpha = 0.28f)),
            contentAlignment = Alignment.Center
        ) {
            if (avatarFile != null) {
                val avatarReq = remember(avatarFile.absolutePath, context) {
                    ImageRequest.Builder(context)
                        .data(avatarFile)
                        .crossfade(false)
                        .build()
                }
                AsyncImage(
                    model = avatarReq,
                    contentDescription = stringResource(R.string.cd_user_profile_avatar),
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize()
                )
            } else if (userProfile.fullName.isNotBlank()) {
                Text(
                    text = auraProfile.initials,
                    style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                    color = darkAccent
                )
            } else {
                Icon(
                    imageVector = Icons.Rounded.Person,
                    contentDescription = null,
                    tint = darkAccent,
                    modifier = Modifier.size(30.dp)
                )
            }
        }
    }
}

@Composable
private fun InternetComparisonBreakdownCard(
    auraProfile: TasteAuraProfile,
    benchmark: InternetBenchmarkSnapshot,
    isSyncing: Boolean,
    isHinglish: Boolean,
    onSyncNow: () -> Unit
) {
    val sectionTheme = LocalSectionTheme.current
    val maxCardsInSection = remember(auraProfile.sections) {
        auraProfile.sections.maxOfOrNull { it.totalCards }.coerceAtLeastOne()
    }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(22.dp))
            .background(sectionTheme.surfaceElevated)
            .padding(14.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(2.dp)
            ) {
                Text(
                    text = stringResource(
                        if (isHinglish) R.string.widget_benchmark_title_hi else R.string.widget_benchmark_title
                    ),
                    style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold),
                    color = sectionTheme.primaryText
                )
                Text(
                    text = auraProfile.auraSubline,
                    style = MaterialTheme.typography.bodySmall,
                    color = sectionTheme.secondaryText,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
            }

            Spacer(modifier = Modifier.width(8.dp))

            Row(
                modifier = Modifier
                    .defaultMinSize(minHeight = 48.dp)
                    .clip(CircleShape)
                    .clickable(enabled = !isSyncing, onClick = onSyncNow)
                    .testTag("sync_widget_benchmark_button"),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    modifier = Modifier
                        .height(34.dp)
                        .clip(CircleShape)
                        .background(sectionTheme.panelBg)
                        .border(1.dp, sectionTheme.accentTint.copy(alpha = 0.55f), CircleShape)
                        .padding(horizontal = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(5.dp)
                ) {
                    if (isSyncing) {
                        CircularProgressIndicator(
                            color = sectionTheme.accentTint,
                            strokeWidth = 2.dp,
                            modifier = Modifier.size(14.dp)
                        )
                    } else {
                        Icon(
                            imageVector = Icons.Rounded.Refresh,
                            contentDescription = null,
                            tint = sectionTheme.accentTint,
                            modifier = Modifier.size(15.dp)
                        )
                    }
                    Text(
                        text = stringResource(
                            if (isHinglish) R.string.widget_sync_now_hi else R.string.widget_sync_now
                        ),
                        style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                        color = sectionTheme.accentTint
                    )
                }
            }
        }

        // Live sync reference line
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(14.dp))
                .background(sectionTheme.panelBg)
                .padding(horizontal = 12.dp, vertical = 8.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                modifier = Modifier.weight(1f)
            ) {
                Icon(
                    imageVector = Icons.Rounded.Star,
                    contentDescription = null,
                    tint = sectionTheme.accentTint,
                    modifier = Modifier.size(16.dp)
                )
                val statusLabel = buildString {
                    append(
                        stringResource(
                            if (benchmark.isLiveSynced) R.string.widget_benchmark_live
                            else R.string.widget_benchmark_cached
                        )
                    )
                    if (benchmark.isLiveSynced && benchmark.sampleReferenceTitle.isNotBlank()) {
                        append(" • ${benchmark.sampleReferenceTitle}")
                        benchmark.sampleReferenceScore?.let { sc ->
                            append(" (${String.format(java.util.Locale.US, "%.1f", sc)})")
                        }
                    }
                }
                Text(
                    text = statusLabel,
                    style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                    color = sectionTheme.primaryText,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            Text(
                text = "Aura ${auraProfile.auraScore}",
                style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold),
                color = sectionTheme.accentTint
            )
        }

        // All 5 sections separate progress breakdown
        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            auraProfile.sections.forEach { sec ->
                SectionDistributionRow(
                    section = sec,
                    maxTotal = maxCardsInSection
                )
            }
        }
    }
}

@Composable
private fun SectionDistributionRow(
    section: SectionBreakdown,
    maxTotal: Int
) {
    val sectionTheme = LocalSectionTheme.current
    val name = when (section.category) {
        MediaCategory.ANIME -> stringResource(R.string.category_anime)
        MediaCategory.SERIES -> stringResource(R.string.category_series)
        MediaCategory.MOVIE -> stringResource(R.string.category_movie)
        MediaCategory.ANIMATED -> stringResource(R.string.category_animated)
        MediaCategory.MUSIC -> stringResource(R.string.category_music)
    }
    val tint = categoryWidgetAccentColor(section.category, isLight = sectionTheme.isLight)
    val fraction = if (section.totalCards == 0) 0.04f else (section.totalCards.toFloat() / maxTotal.toFloat()).coerceIn(0.12f, 1f)
    val progressLabel = when {
        section.progressCount > 0 && section.category == MediaCategory.MUSIC -> "${section.progressCount} plays"
        section.progressCount > 0 -> "${section.progressCount} ep"
        else -> null
    }
    val summary = buildString {
        append("${section.favoritesCount}★  ${section.experienceCount} Exp")
        if (progressLabel != null) append("  •  $progressLabel")
    }

    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Text(
            text = name,
            style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
            color = sectionTheme.primaryText,
            modifier = Modifier.width(66.dp),
            maxLines = 1
        )
        Box(
            modifier = Modifier
                .weight(1f)
                .height(8.dp)
                .clip(CircleShape)
                .background(sectionTheme.panelBg)
        ) {
            Box(
                modifier = Modifier
                    .fillMaxHeight()
                    .fillMaxWidth(fraction)
                    .clip(CircleShape)
                    .background(tint)
            )
        }
        Text(
            text = summary,
            style = MaterialTheme.typography.labelSmall,
            color = sectionTheme.secondaryText,
            maxLines = 1
        )
    }
}

private fun Int?.coerceAtLeastOne(): Int = (this ?: 1).coerceAtLeast(1)

private fun categoryWidgetAccentColor(category: MediaCategory, isLight: Boolean): Color {
    return when (category) {
        MediaCategory.ANIME -> if (isLight) LightAnimeTint else AnimeSkyBlue
        MediaCategory.SERIES -> if (isLight) LightSeriesTint else SeriesPurpleOutline
        MediaCategory.MOVIE -> if (isLight) LightInk else MovieSilverTint
        MediaCategory.ANIMATED -> if (isLight) LightAnimatedTint else AnimatedOrange
        MediaCategory.MUSIC -> if (isLight) LightMusicTint else MusicLime
    }
}
