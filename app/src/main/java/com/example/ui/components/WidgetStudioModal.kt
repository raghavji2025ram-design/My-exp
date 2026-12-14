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
private val WidgetPreviewCardShape = RoundedCornerShape(26.dp)
private val WidgetBottomBarShape = RoundedCornerShape(18.dp)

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
    val sectionTheme = LocalSectionTheme.current
    val context = LocalContext.current
    val dominantAccent = categoryWidgetAccentColor(
        category = auraProfile.dominantCategory,
        isLight = sectionTheme.isLight
    )

    Box(
        modifier = Modifier
            .fillMaxWidth()
            .clip(WidgetPreviewCardShape)
            .background(if (sectionTheme.isLight) Color(0xFFF6F8FC) else Color(0xFF13151D))
            .border(
                width = 1.2.dp,
                color = if (sectionTheme.isLight) dominantAccent.copy(alpha = 0.25f) else CrispText.copy(alpha = 0.24f),
                shape = WidgetPreviewCardShape
            )
            .testTag("widget_studio_preview_card")
    ) {
        // Optional Profile-Card-inspired banner backdrop with scrim
        if (useBanner) {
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
                    modifier = Modifier.matchParentSize()
                )
            } else {
                RawGifMedia(
                    resId = if (resolvedBannerIsSecret) R.raw.secret_raghav_card else R.raw.default_profile_banner,
                    reducedMotion = reducedMotion,
                    maxDecodeHeightPx = 360,
                    backgroundColor = Color(0xFF0A0C12),
                    modifier = Modifier.matchParentSize()
                )
            }

            Box(
                modifier = Modifier
                    .matchParentSize()
                    .background(
                        Brush.verticalGradient(
                            if (sectionTheme.isLight) {
                                listOf(Color(0xE0F8FAFC), Color(0xF0EEF2F8))
                            } else {
                                listOf(Color(0xD80D0F16), Color(0xEC090A0F))
                            }
                        )
                    )
            )
        }

        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            // Top Row: Circular PFP (top-left) + NAME & Top-% Pill (top-right)
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                val avatarFile = userProfile.avatarPath?.let(::File)?.takeIf { it.exists() }
                Box(
                    modifier = Modifier
                        .size(60.dp)
                        .aspectRatio(1f)
                        .clip(CircleShape)
                        .background(dominantAccent)
                        .padding(2.5.dp)
                        .clip(CircleShape)
                        .background(sectionTheme.panelBg)
                        .padding(2.dp)
                        .clip(CircleShape)
                        .background(sectionTheme.surfaceElevated),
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
                            color = dominantAccent
                        )
                    } else {
                        Icon(
                            imageVector = Icons.Rounded.Person,
                            contentDescription = null,
                            tint = dominantAccent,
                            modifier = Modifier.size(28.dp)
                        )
                    }
                }

                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(3.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text(
                            text = auraProfile.displayName,
                            style = MaterialTheme.typography.titleMedium.copy(
                                fontWeight = FontWeight.ExtraBold,
                                fontSize = 18.sp
                            ),
                            color = if (sectionTheme.isLight) LightInk else CrispText,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier
                                .weight(1f)
                                .padding(end = 6.dp)
                        )
                        Box(
                            modifier = Modifier
                                .clip(CircleShape)
                                .background(
                                    if (sectionTheme.isLight) dominantAccent.copy(alpha = 0.14f)
                                    else CrispText.copy(alpha = 0.16f)
                                )
                                .border(
                                    1.dp,
                                    dominantAccent.copy(alpha = 0.45f),
                                    CircleShape
                                )
                                .padding(horizontal = 8.dp, vertical = 3.dp)
                        ) {
                            Text(
                                text = auraProfile.topPercentLabel,
                                style = MaterialTheme.typography.labelSmall.copy(
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 10.sp
                                ),
                                color = if (sectionTheme.isLight) LightInk else CrispText,
                                maxLines = 1
                            )
                        }
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "${auraProfile.handle} • ${auraProfile.tierBadge}",
                            style = MaterialTheme.typography.labelSmall.copy(
                                fontWeight = FontWeight.SemiBold,
                                fontSize = 11.sp
                            ),
                            color = if (sectionTheme.isLight) Color(0xFF475063) else Color(0xFFD6E4EEF8),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f)
                        )
                        Text(
                            text = if (auraProfile.totalCards == 1) {
                                stringResource(R.string.profile_cards_single)
                            } else {
                                stringResource(R.string.profile_cards_plural, auraProfile.totalCards)
                            },
                            style = MaterialTheme.typography.labelSmall.copy(
                                fontWeight = FontWeight.Bold,
                                fontSize = 10.5.sp
                            ),
                            color = if (sectionTheme.isLight) Color(0xFF5F6677) else Color(0xFFB5C4D6),
                            maxLines = 1
                        )
                    }
                }
            }

            // Middle: EXPERIENCE + Global Internet Comparison + High-Aura Line
            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(
                        text = "EXPERIENCE",
                        style = MaterialTheme.typography.labelLarge.copy(
                            fontWeight = FontWeight.ExtraBold,
                            letterSpacing = 0.7.sp,
                            fontSize = 12.5.sp
                        ),
                        color = if (sectionTheme.isLight) LightInk else CrispText
                    )
                    Text(
                        text = auraProfile.globalComparisonLine,
                        style = MaterialTheme.typography.labelSmall.copy(
                            fontWeight = FontWeight.Bold,
                            fontSize = 10.sp
                        ),
                        color = dominantAccent,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.padding(start = 8.dp)
                    )
                }

                Text(
                    text = auraProfile.auraHeadline,
                    style = MaterialTheme.typography.bodySmall.copy(
                        fontWeight = FontWeight.Medium,
                        fontSize = 11.sp
                    ),
                    color = if (sectionTheme.isLight) Color(0xFF333B4B) else Color(0xFFEAF1FA),
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
            }

            // Bottom Full-Width Contrasting Strip with ALL 5 Sections (Reference Layout)
            val stripBg = if (sectionTheme.isLight) Color(0xFF15171E) else Color(0xF5FFFFFF)
            val stripCountInk = if (sectionTheme.isLight) CrispText else LightInk
            val stripSubInk = if (sectionTheme.isLight) Color(0xFFB6C0D0) else Color(0xFF525866)
            val breakdownMap = auraProfile.sections.associateBy { it.category }

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(WidgetBottomBarShape)
                    .background(stripBg)
                    .padding(horizontal = 6.dp, vertical = 7.dp),
                horizontalArrangement = Arrangement.spacedBy(2.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                MediaCategory.entries.forEach { category ->
                    val breakdown = breakdownMap[category]
                    val labelColor = categoryWidgetAccentColor(category, isLight = !sectionTheme.isLight)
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
                            .defaultMinSize(minHeight = 48.dp)
                            .clip(RoundedCornerShape(12.dp))
                            .clickable { onSectionTap(category) }
                            .padding(vertical = 4.dp, horizontal = 2.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.Center
                    ) {
                        Text(
                            text = label,
                            style = MaterialTheme.typography.labelSmall.copy(
                                fontWeight = FontWeight.ExtraBold,
                                fontSize = 9.sp
                            ),
                            color = labelColor,
                            maxLines = 1
                        )
                        Text(
                            text = total.toString(),
                            style = MaterialTheme.typography.titleSmall.copy(
                                fontWeight = FontWeight.ExtraBold,
                                fontSize = 14.sp
                            ),
                            color = stripCountInk,
                            maxLines = 1
                        )
                        Text(
                            text = sub,
                            style = MaterialTheme.typography.labelSmall.copy(
                                fontSize = 8.5.sp
                            ),
                            color = stripSubInk,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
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
