package com.example.ui

import android.app.Activity
import android.content.ClipData
import android.content.Intent
import android.provider.Settings
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.indication
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.Star
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.material3.ripple
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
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
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.PointerId
import androidx.compose.ui.input.pointer.changedToDownIgnoreConsumed
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.onLongClick
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.zIndex
import coil.compose.AsyncImage
import coil.request.ImageRequest
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import androidx.core.view.WindowCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.example.R
import com.example.model.AppLanguage
import com.example.model.MediaCategory
import com.example.model.SecretCards
import com.example.model.UserProfile
import com.example.ui.components.BackupVaultModal
import com.example.ui.components.CardBackEditorModal
import com.example.ui.components.CardBackTrackerOverlay
import com.example.ui.components.CardNewsIconButton
import com.example.ui.components.Carousel
import com.example.ui.components.CarouselStyle
import com.example.ui.components.PosterNewsModal
import com.example.ui.components.PosterSearchSheet
import com.example.ui.components.ProfileCardModal
import com.example.ui.components.RegisterProfileModal
import com.example.ui.components.SectionCardBox
import com.example.ui.components.SettingsSheet
import com.example.ui.components.SwipeToFavorite
import com.example.ui.components.WidgetStudioModal
import com.example.ui.theme.CrispText
import com.example.ui.theme.LocalSectionTheme
import com.example.ui.theme.ObsidianBackground
import com.example.ui.theme.PosterBoxTheme
import com.example.ui.theme.SilkLime
import com.example.ui.theme.SilkPurple
import com.example.widget.TasteAuraCalculator
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

private val EmptyStateShape = RoundedCornerShape(32.dp)

/**
 * Single-screen mobile-first viewport for MY EXP.
 * Fits edge-to-edge within the device viewport (max-width 440.dp centered) with zero page scroll.
 */
@Composable
fun PosterBoxScreen(
    viewModel: PosterViewModel = viewModel()
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val isHinglish = uiState.settings.language == AppLanguage.HINGLISH

    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                viewModel.refreshMusicPlaybackStatus()
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
        }
    }

    val reducedMotion = remember(context) {
        try {
            Settings.Global.getFloat(
                context.contentResolver,
                Settings.Global.ANIMATOR_DURATION_SCALE,
                1f
            ) == 0f
        } catch (_: Exception) {
            false
        }
    }

    val photoPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia()
    ) { uri ->
        if (uri != null) {
            viewModel.addPhotoToCurrentWatching(uri)
            viewModel.closeSearch()
        }
    }

    val exportBackupLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("application/octet-stream")
    ) { uri ->
        if (uri != null) {
            viewModel.exportCardsBackup(uri)
        } else {
            viewModel.cancelBackupPickerLaunch()
        }
    }

    val importBackupLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) {
            viewModel.onBackupFileSelectedForImport(uri)
        }
    }

    val avatarPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia()
    ) { uri ->
        if (uri != null) {
            viewModel.pickRegisterAvatarPhoto(uri)
        }
    }

    var lastHeaderPointerDownId by remember { mutableStateOf<PointerId?>(null) }

    BackHandler(
        enabled = uiState.isCategoryMenuOpen &&
            !uiState.isSettingsOpen &&
            !uiState.isSearchOpen &&
            !uiState.isNewsSheetOpen &&
            !uiState.isRegisterDialogOpen &&
            !uiState.isProfileCardOpen &&
            !uiState.isWidgetStudioOpen &&
            uiState.backupVaultDialogMode == null &&
            uiState.editingBackCard == null
    ) {
        viewModel.closeCategoryMenu()
    }

    PosterBoxTheme(
        activeCategory = uiState.activeCategory,
        themeMode = uiState.settings.themeMode,
        reducedMotion = reducedMotion
    ) {
    val sectionTheme = LocalSectionTheme.current
    val view = LocalView.current
    if (!view.isInEditMode) {
        SideEffect {
            val window = (view.context as? Activity)?.window
            if (window != null) {
                val controller = WindowCompat.getInsetsController(window, view)
                controller.isAppearanceLightStatusBars = sectionTheme.isLight
                controller.isAppearanceLightNavigationBars = sectionTheme.isLight
            }
        }
    }
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(sectionTheme.screenBg)
            .pointerInput(uiState.isCategoryMenuOpen, uiState.isSettingsOpen, uiState.isSearchOpen) {
                if (uiState.isCategoryMenuOpen && !uiState.isSettingsOpen && !uiState.isSearchOpen) {
                    awaitPointerEventScope {
                        while (true) {
                            val event = awaitPointerEvent(PointerEventPass.Final)
                            val downChange = event.changes.firstOrNull { it.changedToDownIgnoreConsumed() }
                            if (downChange != null) {
                                if (downChange.id == lastHeaderPointerDownId) {
                                    lastHeaderPointerDownId = null
                                } else {
                                    lastHeaderPointerDownId = null
                                    viewModel.closeCategoryMenu(fromOutsideTouch = true)
                                }
                            }
                        }
                    }
                }
            },
        contentAlignment = Alignment.Center
    ) {
        // Phone-sized centered container (max-width 440.dp)
        Column(
            modifier = Modifier
                .widthIn(max = 440.dp)
                .fillMaxSize()
                .statusBarsPadding()
                .navigationBarsPadding()
                .padding(vertical = 10.dp),
            verticalArrangement = Arrangement.SpaceBetween
        ) {
            // 1. HEADER
            Box(
                modifier = Modifier
                    .padding(horizontal = 16.dp)
                    .zIndex(2f)
            ) {
                PosterBoxHeader(
                    activeCategory = uiState.activeCategory,
                    isMenuOpen = uiState.isCategoryMenuOpen,
                    packedCategories = uiState.packedCategories,
                    userProfile = uiState.userProfile,
                    reducedMotion = reducedMotion,
                    onHeaderPointerDown = { pointerId -> lastHeaderPointerDownId = pointerId },
                    onToggleMenu = viewModel::toggleCategoryMenu,
                    onSelectCategory = viewModel::selectCategory,
                    onOpenProfile = viewModel::openProfileOrRegister
                )
            }

            Spacer(modifier = Modifier.height(6.dp))

            val isActiveCategoryPacked = uiState.activeCategory in uiState.packedCategories
            if (isActiveCategoryPacked) {
                SectionCardBox(
                    activeCategory = uiState.activeCategory,
                    categories = uiState.categories,
                    packedCategories = uiState.packedCategories,
                    packReason = uiState.packReason,
                    isHinglish = isHinglish,
                    reducedMotion = reducedMotion,
                    onSelectCategory = viewModel::selectCategory,
                    onOpenBox = viewModel::openSectionBox,
                    onOpenAllBoxes = viewModel::openAllBoxes,
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(2.06f)
                )
            } else {
            // 2. FAVORITES SECTION (slightly larger)
            val centerFavorite = uiState.favorites.getOrNull(uiState.favoritesCenterIndex)
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1.06f)
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp)
                        .height(42.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = stringResource(R.string.section_favorites),
                        style = MaterialTheme.typography.titleMedium,
                        color = sectionTheme.primaryText
                    )

                    if (centerFavorite != null && !centerFavorite.isPlaceholder) {
                        val removeFavCd = stringResource(R.string.cd_remove_favorite)
                        Box(
                            modifier = Modifier
                                .minimumInteractiveComponentSize()
                                .clip(CircleShape)
                                .clickable(onClick = viewModel::removeCenterFavoriteCard)
                                .semantics { contentDescription = removeFavCd }
                                .testTag("favorites_remove_button"),
                            contentAlignment = Alignment.CenterEnd
                        ) {
                            Row(
                                modifier = Modifier
                                    .height(30.dp)
                                    .clip(CircleShape)
                                    .background(sectionTheme.panelBg)
                                    .border(1.dp, sectionTheme.accentTint.copy(alpha = 0.42f), CircleShape)
                                    .padding(horizontal = 10.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                Icon(
                                    painter = painterResource(R.drawable.ic_delete_outline),
                                    contentDescription = null,
                                    tint = sectionTheme.accentTint,
                                    modifier = Modifier.size(14.dp)
                                )
                                Text(
                                    text = stringResource(
                                        if (isHinglish) R.string.action_remove_bg_hi else R.string.action_remove_bg
                                    ),
                                    style = MaterialTheme.typography.labelMedium,
                                    color = sectionTheme.primaryText
                                )
                            }
                        }
                    }
                }

                Spacer(modifier = Modifier.height(2.dp))

                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f),
                    contentAlignment = Alignment.Center
                ) {
                    if (uiState.favorites.isEmpty()) {
                        FavoritesEmptyState(
                            message = stringResource(
                                if (isHinglish) R.string.empty_favorites_message_hi else R.string.empty_favorites_message
                            )
                        )
                    } else {
                        // Cached soft section-themed glow behind center card sized to fade cleanly before edges
                        val favGlowPrimaryState = rememberUpdatedState(sectionTheme.glowPrimary)
                        val favGlowSecondaryState = rememberUpdatedState(sectionTheme.glowSecondary)
                        val favGlowAlphaState = rememberUpdatedState(sectionTheme.glowPrimaryAlpha)
                        BoxWithConstraints(
                            modifier = Modifier.fillMaxSize(),
                            contentAlignment = Alignment.Center
                        ) {
                            val glowSquareSize = minOf(maxWidth, maxHeight) * 1.04f
                            Spacer(
                                modifier = Modifier
                                    .requiredSize(glowSquareSize)
                                    .drawWithCache {
                                        val centerOffset = Offset(size.width * 0.5f, size.height * 0.5f)
                                        val glowRadius = size.minDimension * 0.485f
                                        val primaryAlpha = favGlowAlphaState.value
                                        val glowBrush = Brush.radialGradient(
                                            colorStops = arrayOf(
                                                0.00f to favGlowPrimaryState.value.copy(alpha = primaryAlpha),
                                                0.45f to favGlowPrimaryState.value.copy(alpha = primaryAlpha * 0.78f),
                                                0.74f to favGlowSecondaryState.value.copy(alpha = primaryAlpha * 0.34f),
                                                0.90f to favGlowSecondaryState.value.copy(alpha = primaryAlpha * 0.08f),
                                                1.00f to Color.Transparent
                                            ),
                                            center = centerOffset,
                                            radius = glowRadius
                                        )
                                        onDrawBehind {
                                            drawCircle(
                                                brush = glowBrush,
                                                radius = glowRadius,
                                                center = centerOffset
                                            )
                                        }
                                    }
                            )
                        }

                        val favoritesDefaultBgResId = when (uiState.activeCategory) {
                            MediaCategory.ANIME -> R.drawable.favorite_card_default_bg
                            MediaCategory.SERIES -> R.drawable.series_favorite_card_default_bg
                            MediaCategory.MOVIE -> R.drawable.movie_favorite_card_default_bg
                            MediaCategory.ANIMATED -> R.drawable.animated_favorite_card_default_bg
                            MediaCategory.MUSIC -> R.drawable.music_card_default_bg
                        }

                        Carousel(
                            cards = uiState.favorites,
                            centerIndex = uiState.favoritesCenterIndex,
                            isCenterFlipped = uiState.isFavoritesCenterFlipped,
                            style = CarouselStyle.FANNED,
                            heightFraction = 0.80f,
                            aspectRatio = uiState.activeCategory.cardAspectRatio,
                            enableSideBlur = uiState.settings.sideCardsBlur,
                            defaultBackgroundResId = favoritesDefaultBgResId,
                            reducedMotion = reducedMotion,
                            testTagPrefix = "favorites",
                            onSelectIndex = { viewModel.selectFavoritesIndex(it) },
                            onSwipeSelectIndex = { viewModel.selectFavoritesIndex(it, fromSwipe = true) },
                            onFlipCenter = viewModel::toggleFavoritesCenterFlip,
                            onInteractionChange = viewModel::setFavoritesUserTouching,
                            centerFrontOverlay = { card, _ ->
                                if (!card.isPlaceholder &&
                                    card.title.isNotBlank() &&
                                    card.sourceResultId != SecretCards.RAGHAV_CARD_ID
                                ) {
                                    CardNewsIconButton(
                                        title = card.title,
                                        onClick = { viewModel.openNewsForCard(card) },
                                        testTag = "favorites_center_news_button",
                                        compact = true,
                                        modifier = Modifier.align(Alignment.TopStart)
                                    )
                                }
                                if (uiState.activeCategory == MediaCategory.MUSIC &&
                                    card.frontPath == null &&
                                    !card.isPlaceholder &&
                                    card.title.isNotBlank() &&
                                    card.sourceResultId != SecretCards.RAGHAV_CARD_ID
                                ) {
                                    MusicDefaultArtTitlePill(
                                        title = card.title,
                                        subtitle = card.oneLineNote,
                                        modifier = Modifier
                                            .align(Alignment.BottomCenter)
                                            .padding(horizontal = 10.dp, vertical = 10.dp)
                                    )
                                }
                            },
                            centerBackOverlay = { card, _ ->
                                if (!card.isPlaceholder && card.sourceResultId != SecretCards.RAGHAV_CARD_ID) {
                                    CardBackTrackerOverlay(
                                        card = card,
                                        isHinglish = isHinglish,
                                        testTagPrefix = "favorites",
                                        isMusicCategory = uiState.activeCategory == MediaCategory.MUSIC,
                                        onCycleSeason = { viewModel.cycleCardSeason(card.id, isFavorite = true) },
                                        onIncrementEpisode = { viewModel.incrementCardEpisode(card.id, isFavorite = true) },
                                        onOpenEditor = { viewModel.openCardBackEditor(card, isFavorite = true) }
                                    )
                                }
                            }
                        )
                    }
                }

                Spacer(modifier = Modifier.height(8.dp))

                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(10.dp),
                    contentAlignment = Alignment.Center
                ) {
                    if (uiState.favorites.isNotEmpty()) {
                        FavoritesDotsIndicator(
                            count = uiState.favorites.size,
                            activeIndex = uiState.favoritesCenterIndex,
                            reducedMotion = reducedMotion,
                            onDotClick = { viewModel.selectFavoritesIndex(it) }
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.height(10.dp))

            // 3. WATCHING SECTION (medium size)
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1.0f)
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp)
                        .height(42.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = stringResource(R.string.section_watching),
                        style = MaterialTheme.typography.titleMedium,
                        color = sectionTheme.primaryText
                    )

                    if (uiState.activeCategory == MediaCategory.MUSIC) {
                        val syncPillLabel = when {
                            !uiState.hasMusicNotificationAccess -> stringResource(
                                if (isHinglish) R.string.music_allow_access_hi else R.string.music_allow_access
                            )
                            uiState.settings.musicNotificationCapture -> stringResource(
                                if (isHinglish) R.string.music_sync_ready_hi else R.string.music_sync_ready
                            )
                            else -> stringResource(
                                if (isHinglish) R.string.music_sync_paused_hi else R.string.music_sync_paused
                            )
                        }
                        val syncBg = if (!uiState.hasMusicNotificationAccess) {
                            sectionTheme.accentTint.copy(alpha = 0.22f)
                        } else {
                            sectionTheme.panelBg
                        }
                        val syncCd = stringResource(R.string.cd_music_sync_pill)
                        Box(
                            modifier = Modifier
                                .minimumInteractiveComponentSize()
                                .clip(CircleShape)
                                .clickable {
                                    if (!uiState.hasMusicNotificationAccess) {
                                        viewModel.openMusicNotificationSettings()
                                    } else {
                                        viewModel.syncCurrentPlayingMusicNow()
                                    }
                                }
                                .semantics { contentDescription = syncCd }
                                .testTag("music_sync_status_button"),
                            contentAlignment = Alignment.CenterEnd
                        ) {
                            Row(
                                modifier = Modifier
                                    .height(28.dp)
                                    .clip(CircleShape)
                                    .background(syncBg)
                                    .border(
                                        1.dp,
                                        sectionTheme.accentTint.copy(
                                            alpha = if (!uiState.hasMusicNotificationAccess || uiState.settings.musicNotificationCapture) 0.65f else 0.25f
                                        ),
                                        CircleShape
                                    )
                                    .padding(horizontal = 10.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(5.dp)
                            ) {
                                Icon(
                                    painter = painterResource(R.drawable.ic_music_note),
                                    contentDescription = null,
                                    tint = sectionTheme.accentTint,
                                    modifier = Modifier.size(13.dp)
                                )
                                Text(
                                    text = syncPillLabel,
                                    style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                                    color = sectionTheme.primaryText,
                                    maxLines = 1
                                )
                            }
                        }
                    }
                }

                Spacer(modifier = Modifier.height(2.dp))

                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f),
                    contentAlignment = Alignment.Center
                ) {
                    if (uiState.watching.isEmpty()) {
                        WatchingEmptyState(
                            iconResId = if (uiState.activeCategory == MediaCategory.MUSIC) {
                                R.drawable.ic_music_note
                            } else {
                                R.drawable.ic_local_movies
                            },
                            message = stringResource(
                                when {
                                    uiState.activeCategory == MediaCategory.MUSIC && isHinglish -> R.string.empty_watching_music_message_hi
                                    uiState.activeCategory == MediaCategory.MUSIC -> R.string.empty_watching_music_message
                                    isHinglish -> R.string.empty_watching_message_hi
                                    else -> R.string.empty_watching_message
                                }
                            )
                        )
                    } else {
                        // GPU-rotated conic-gradient green glow with cached Brushes (zero per-frame redraws)
                        WatchingConicGlow(
                            animateRotation = uiState.settings.glowRotation && !reducedMotion
                        )

                        val swipePromptText = stringResource(
                            if (isHinglish) R.string.swipe_favorite_prompt_hi else R.string.swipe_favorite_prompt
                        )
                        val swipeDoneText = stringResource(
                            if (isHinglish) R.string.swipe_favorite_done_hi else R.string.swipe_favorite_done
                        )

                        val watchingDefaultBgResId = when (uiState.activeCategory) {
                            MediaCategory.ANIME -> R.drawable.watching_card_default_bg
                            MediaCategory.SERIES -> R.drawable.series_watching_card_default_bg
                            MediaCategory.MOVIE -> R.drawable.movie_watching_card_default_bg
                            MediaCategory.ANIMATED -> R.drawable.animated_watching_card_default_bg
                            MediaCategory.MUSIC -> R.drawable.music_watching_card_default_bg
                        }

                        Carousel(
                            cards = uiState.watching,
                            centerIndex = uiState.watchingCenterIndex,
                            isCenterFlipped = uiState.isWatchingCenterFlipped,
                            style = CarouselStyle.STANDARD,
                            heightFraction = uiState.settings.watchingCardSize.heightFraction,
                            aspectRatio = uiState.activeCategory.cardAspectRatio,
                            enableSideBlur = uiState.settings.sideCardsBlur,
                            defaultBackgroundResId = watchingDefaultBgResId,
                            reducedMotion = reducedMotion,
                            testTagPrefix = "watching",
                            onSelectIndex = { viewModel.selectWatchingIndex(it) },
                            onSwipeSelectIndex = { viewModel.selectWatchingIndex(it, fromSwipe = true) },
                            onFlipCenter = viewModel::toggleWatchingCenterFlip,
                            centerFrontOverlay = { card, cardWidth ->
                                if (!card.isPlaceholder &&
                                    card.title.isNotBlank() &&
                                    card.sourceResultId != SecretCards.RAGHAV_CARD_ID
                                ) {
                                    CardNewsIconButton(
                                        title = card.title,
                                        onClick = { viewModel.openNewsForCard(card) },
                                        testTag = "watching_center_news_button",
                                        compact = true,
                                        modifier = Modifier.align(Alignment.TopStart)
                                    )
                                }
                                Column(
                                    modifier = Modifier
                                        .align(Alignment.BottomCenter)
                                        .fillMaxWidth()
                                        .padding(horizontal = 8.dp, vertical = 6.dp),
                                    verticalArrangement = Arrangement.spacedBy(4.dp)
                                ) {
                                    if (uiState.activeCategory == MediaCategory.MUSIC &&
                                        card.frontPath == null &&
                                        !card.isPlaceholder &&
                                        card.title.isNotBlank() &&
                                        card.sourceResultId != SecretCards.RAGHAV_CARD_ID
                                    ) {
                                        MusicDefaultArtTitlePill(
                                            title = card.title,
                                            subtitle = card.oneLineNote
                                        )
                                    }
                                    SwipeToFavorite(
                                        cardId = card.id,
                                        cardWidth = cardWidth,
                                        promptText = swipePromptText,
                                        doneText = swipeDoneText,
                                        reducedMotion = reducedMotion,
                                        onSwipedToFavorite = { viewModel.favoriteWatchingCard(card.id) }
                                    )
                                }
                            },
                            centerBackOverlay = { card, _ ->
                                if (!card.isPlaceholder && card.sourceResultId != SecretCards.RAGHAV_CARD_ID) {
                                    CardBackTrackerOverlay(
                                        card = card,
                                        isHinglish = isHinglish,
                                        testTagPrefix = "watching",
                                        isMusicCategory = uiState.activeCategory == MediaCategory.MUSIC,
                                        onCycleSeason = { viewModel.cycleCardSeason(card.id, isFavorite = false) },
                                        onIncrementEpisode = { viewModel.incrementCardEpisode(card.id, isFavorite = false) },
                                        onOpenEditor = { viewModel.openCardBackEditor(card, isFavorite = false) }
                                    )
                                }
                            }
                        )
                    }
                }
            }

            }

            Spacer(modifier = Modifier.height(10.dp))

            // 4. BOTTOM PILL BAR (always visible)
            Box(
                modifier = Modifier
                    .padding(horizontal = 16.dp)
                    .zIndex(2f)
            ) {
                BottomPillBar(
                    hasWatchingCards = uiState.watching.isNotEmpty() && !isActiveCategoryPacked,
                    reducedMotion = reducedMotion,
                    onRemoveHold = viewModel::removeCenterWatchingCard,
                    onRemoveShortTap = viewModel::showHoldToRemoveHint,
                    onPlusSearchClick = viewModel::openSearch,
                    onSettingsClick = viewModel::openSettings
                )
            }
        }

        // Top green toast notification
        TopGreenToast(
            message = uiState.activeToast?.message,
            modifier = Modifier
                .align(Alignment.TopCenter)
                .statusBarsPadding()
                .padding(top = 10.dp, start = 20.dp, end = 20.dp)
                .zIndex(30f)
        )

        // Settings bottom sheet
        SettingsSheet(
            isOpen = uiState.isSettingsOpen,
            settings = uiState.settings,
            onDismiss = viewModel::closeSettings,
            onThemeModeChange = viewModel::setThemeMode,
            onLanguageChange = viewModel::setLanguage,
            onAutoRotateChange = viewModel::setAutoRotate,
            onRotationSpeedChange = viewModel::setRotationSpeed,
            onSideCardsBlurChange = viewModel::setSideCardsBlur,
            onGlowRotationChange = viewModel::setGlowRotation,
            onSoundEffectsChange = viewModel::setSoundEffects,
            onWatchingCardSizeChange = viewModel::setWatchingCardSize,
            onPackOnEveryOpenChange = viewModel::setPackOnEveryOpen,
            onDailyPackFrequencyChange = viewModel::setDailyPackFrequency,
            hasMusicNotificationAccess = uiState.hasMusicNotificationAccess,
            onMusicNotificationCaptureChange = viewModel::setMusicNotificationCapture,
            onOpenMusicNotificationAccess = viewModel::openMusicNotificationSettings,
            onOpenWidgetStudio = viewModel::openWidgetStudio,
            onExportCards = {
                viewModel.openExportVaultDialog()
            },
            onImportCards = {
                importBackupLauncher.launch(
                    arrayOf(
                        "application/octet-stream",
                        "application/zip",
                        "application/x-zip-compressed",
                        "*/*"
                    )
                )
            }
        )

        // Poster search prototype sheet
        PosterSearchSheet(
            isOpen = uiState.isSearchOpen,
            isHinglish = isHinglish,
            searchCategory = uiState.searchCategory,
            searchQuery = uiState.searchQuery,
            resultsState = uiState.searchResultsState,
            addedIds = uiState.addedSearchIds,
            addingIds = uiState.addingSearchIds,
            selectedVariantTarget = uiState.selectedVariantTarget,
            posterVariants = uiState.posterVariants,
            selectedVariantUrl = uiState.selectedPosterVariantUrl,
            isLoadingVariants = uiState.isLoadingPosterVariants,
            reducedMotion = reducedMotion,
            onDismiss = viewModel::closeSearch,
            onCategoryChange = viewModel::setSearchCategory,
            onQueryChange = viewModel::onSearchQueryChange,
            onSubmitSearch = viewModel::submitSearch,
            onAddPosterToWatching = viewModel::addSearchPosterToWatching,
            onOpenVariants = viewModel::openPosterVariants,
            onSelectVariant = viewModel::selectPosterVariant,
            onCloseVariants = viewModel::closePosterVariants,
            onAddSelectedVariant = viewModel::addSelectedPosterVariant,
            onOpenNews = viewModel::openNewsForSearchResult,
            isNewsOpen = uiState.isNewsSheetOpen,
            onPickGalleryPhoto = {
                photoPickerLauncher.launch(
                    PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                )
            }
        )

        val syncedCategoriesForAura = remember(
            uiState.activeCategory,
            uiState.categories,
            uiState.favorites,
            uiState.watching,
            uiState.favoritesCenterIndex,
            uiState.watchingCenterIndex
        ) {
            uiState.categories.toMutableMap().apply {
                this[uiState.activeCategory] = com.example.model.CategoryCollection(
                    favorites = uiState.favorites,
                    watching = uiState.watching,
                    favoritesCenterIndex = uiState.favoritesCenterIndex,
                    watchingCenterIndex = uiState.watchingCenterIndex
                )
            }
        }
        val auraProfile = remember(
            syncedCategoriesForAura,
            uiState.userProfile,
            uiState.settings.language,
            uiState.settings.widgetAuraStyle,
            uiState.widgetBenchmark
        ) {
            TasteAuraCalculator.calculate(
                categories = syncedCategoriesForAura,
                userProfile = uiState.userProfile,
                language = uiState.settings.language,
                auraStyle = uiState.settings.widgetAuraStyle,
                benchmark = uiState.widgetBenchmark
            )
        }
        val resolvedWidgetBannerIsSecret = remember(uiState.userProfile.bannerCardId, uiState.favoriteBannerOptions) {
            uiState.userProfile.bannerCardId?.let { id ->
                uiState.favoriteBannerOptions.firstOrNull { it.card.id == id }?.card?.sourceResultId ==
                    com.example.model.SecretCards.RAGHAV_CARD_ID
            } == true
        }
        val resolvedWidgetBannerPath = remember(
            uiState.userProfile.bannerCardId,
            uiState.userProfile.bannerImagePath,
            uiState.favoriteBannerOptions
        ) {
            val fromFav = uiState.userProfile.bannerCardId?.let { id ->
                uiState.favoriteBannerOptions.firstOrNull { it.card.id == id }?.imagePath
            }
            val candidate = fromFav ?: uiState.userProfile.bannerImagePath
            candidate?.takeIf { File(it).exists() }
        }

        // Registered user Profile Card with Favorites banner & Swipe to Save & Share
        val shareChooserTitle = stringResource(R.string.share_profile_card_chooser)
        val shareLinkText = stringResource(R.string.share_profile_card_text)
        ProfileCardModal(
            isOpen = uiState.isProfileCardOpen,
            userProfile = uiState.userProfile,
            totalCardsCount = uiState.totalSavedCardsCount,
            favoriteBannerOptions = uiState.favoriteBannerOptions,
            isSavingCard = uiState.isSavingProfileCard,
            isHinglish = isHinglish,
            reducedMotion = reducedMotion,
            onSelectBanner = viewModel::selectProfileBanner,
            onClearBanner = viewModel::clearProfileBanner,
            onEditProfile = viewModel::editProfileFromCard,
            onSwipeSaveAndShare = {
                viewModel.saveAndShareProfileCard(
                    isLightTheme = sectionTheme.isLight,
                    accentColorInt = sectionTheme.accentTint.toArgb()
                ) { shareUri ->
                    runCatching {
                        val shareIntent = Intent(Intent.ACTION_SEND).apply {
                            type = "image/png"
                            putExtra(Intent.EXTRA_STREAM, shareUri)
                            putExtra(Intent.EXTRA_TEXT, shareLinkText)
                            clipData = ClipData.newRawUri(null, shareUri)
                            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                        }
                        val chooser = Intent.createChooser(shareIntent, shareChooserTitle).apply {
                            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                        }
                        context.startActivity(chooser)
                    }
                }
            },
            auraSummaryPill = "${auraProfile.topPercentLabel} • ${auraProfile.tierBadge}",
            dominantCategory = auraProfile.dominantCategory,
            onOpenWidgetStudio = viewModel::openWidgetStudio,
            onDismiss = viewModel::closeProfileCard
        )

        // Interactive Home Screen Widget Preview & Pin Studio
        WidgetStudioModal(
            isOpen = uiState.isWidgetStudioOpen,
            userProfile = uiState.userProfile,
            auraProfile = auraProfile,
            benchmark = uiState.widgetBenchmark,
            resolvedBannerPath = resolvedWidgetBannerPath,
            resolvedBannerIsSecret = resolvedWidgetBannerIsSecret,
            settings = uiState.settings,
            isSyncingBenchmark = uiState.isSyncingWidgetBenchmark,
            isHinglish = isHinglish,
            reducedMotion = reducedMotion,
            onSelectAuraStyle = viewModel::setWidgetAuraStyle,
            onToggleUseBanner = viewModel::setWidgetUseProfileBanner,
            onSyncLiveBenchmark = viewModel::syncWidgetBenchmarkNow,
            onPinHomeWidget = viewModel::pinHomeWidget,
            onSelectCategory = viewModel::openCategoryFromWidget,
            onDismiss = viewModel::closeWidgetStudio
        )

        // AES-256 Encrypted Vault Export & Password/Merge Import Modal
        BackupVaultModal(
            dialogMode = uiState.backupVaultDialogMode,
            envelopeType = uiState.pendingImportEnvelopeType,
            fileSizeBytes = uiState.pendingImportSizeBytes,
            importMode = uiState.backupImportMode,
            wrongPassword = uiState.backupWrongPassword,
            isProcessing = uiState.isProcessingBackup,
            totalCardsCount = uiState.totalSavedCardsCount,
            isHinglish = isHinglish,
            onSelectImportMode = viewModel::setBackupImportMode,
            onConfirmExport = { password ->
                viewModel.prepareExportVaultAndLaunch(password) {
                    val timestamp = SimpleDateFormat("yyyyMMdd_HHmm", Locale.US).format(Date())
                    exportBackupLauncher.launch("my_exp_vault_$timestamp.myexp")
                }
            },
            onConfirmImport = viewModel::confirmImportBackupVault,
            onPasswordChanged = viewModel::clearBackupWrongPassword,
            onDismiss = viewModel::dismissBackupVaultDialog
        )

        // First-launch / editable profile registration modal
        RegisterProfileModal(
            isOpen = uiState.isRegisterDialogOpen,
            userProfile = uiState.userProfile,
            pendingAvatarPath = uiState.pendingRegisterAvatarPath,
            isProcessingAvatar = uiState.isProcessingRegisterAvatar,
            isHinglish = isHinglish,
            reducedMotion = reducedMotion,
            onPickSquarePhoto = {
                avatarPickerLauncher.launch(
                    PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                )
            },
            onClearPendingPhoto = viewModel::clearPendingRegisterAvatar,
            onSubmit = viewModel::completeRegistration,
            onDismiss = viewModel::dismissRegisterDialog
        )

        // Card latest news, next episode & release date modal
        PosterNewsModal(
            isOpen = uiState.isNewsSheetOpen,
            targetTitle = uiState.newsTargetTitle,
            targetCategory = uiState.newsTargetCategory,
            targetPosterUrl = uiState.newsTargetPosterUrl,
            newsState = uiState.mediaNewsState,
            isHinglish = isHinglish,
            onDismiss = viewModel::closeNewsSheet,
            onRetry = viewModel::retryNews
        )

        // Clean card-back tracker editor (Seasons, Episodes, Rating & One-Line Note)
        CardBackEditorModal(
            card = uiState.editingBackCard,
            isHinglish = isHinglish,
            isMusicCategory = uiState.activeCategory == MediaCategory.MUSIC,
            onSave = { activeSeason, seasonCount, seasonEpisodes, rating, oneLineNote ->
                val target = uiState.editingBackCard ?: return@CardBackEditorModal
                viewModel.saveCardBackTracker(
                    cardId = target.id,
                    isFavorite = uiState.editingBackIsFavorite,
                    activeSeason = activeSeason,
                    seasonCount = seasonCount,
                    seasonEpisodes = seasonEpisodes,
                    rating = rating,
                    oneLineNote = oneLineNote
                )
            },
            onDismiss = viewModel::closeCardBackEditor
        )
    }
    }
}

@Composable
private fun PosterBoxHeader(
    activeCategory: MediaCategory,
    isMenuOpen: Boolean,
    packedCategories: Set<MediaCategory>,
    userProfile: UserProfile,
    reducedMotion: Boolean,
    onHeaderPointerDown: (PointerId) -> Unit,
    onToggleMenu: () -> Unit,
    onSelectCategory: (MediaCategory) -> Unit,
    onOpenProfile: () -> Unit
) {
    val menuToggleCd = stringResource(R.string.cd_toggle_category_menu)
    val myExpInteractionSource = remember { MutableInteractionSource() }
    val myExpBorderBrush = remember(isMenuOpen) {
        Brush.horizontalGradient(
            colors = if (isMenuOpen) {
                listOf(SilkPurple, SilkLime)
            } else {
                listOf(SilkPurple.copy(alpha = 0.85f), SilkLime.copy(alpha = 0.85f))
            }
        )
    }

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .pointerInput(Unit) {
                awaitPointerEventScope {
                    while (true) {
                        val event = awaitPointerEvent(PointerEventPass.Initial)
                        val down = event.changes.firstOrNull { it.changedToDownIgnoreConsumed() }
                        if (down != null) {
                            onHeaderPointerDown(down.id)
                        }
                    }
                }
            },
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        Box(
            modifier = Modifier
                .minimumInteractiveComponentSize()
                .clickable(
                    interactionSource = myExpInteractionSource,
                    indication = null,
                    onClick = onToggleMenu
                )
                .semantics { contentDescription = menuToggleCd }
                .testTag("my_exp_menu_button"),
            contentAlignment = Alignment.CenterStart
        ) {
            Box(
                modifier = Modifier
                    .height(38.dp)
                    .clip(CircleShape)
                    .border(
                        width = if (isMenuOpen) 1.6.dp else 1.2.dp,
                        brush = myExpBorderBrush,
                        shape = CircleShape
                    )
                    .indication(myExpInteractionSource, ripple()),
                contentAlignment = Alignment.Center
            ) {
                Image(
                    painter = painterResource(R.drawable.my_exp_button_texture),
                    contentDescription = null,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.matchParentSize()
                )
                Box(
                    modifier = Modifier
                        .matchParentSize()
                        .background(
                            Brush.horizontalGradient(
                                0f to ObsidianBackground.copy(alpha = if (isMenuOpen) 0.34f else 0.14f),
                                0.55f to ObsidianBackground.copy(alpha = if (isMenuOpen) 0.40f else 0.26f),
                                1f to ObsidianBackground.copy(alpha = if (isMenuOpen) 0.46f else 0.36f)
                            )
                        )
                )
                Text(
                    text = stringResource(R.string.app_name),
                    style = MaterialTheme.typography.titleMedium.copy(
                        fontWeight = FontWeight.Bold,
                        shadow = Shadow(
                            color = ObsidianBackground.copy(alpha = 0.96f),
                            offset = Offset(0f, 1.5f),
                            blurRadius = 8f
                        )
                    ),
                    color = CrispText,
                    maxLines = 1,
                    softWrap = false,
                    modifier = Modifier.padding(horizontal = 12.dp)
                )
            }
        }

        Box(
            modifier = Modifier.weight(1f),
            contentAlignment = Alignment.CenterStart
        ) {
            androidx.compose.animation.AnimatedVisibility(
                visible = isMenuOpen,
                enter = if (reducedMotion) fadeIn(snap()) else fadeIn(tween(160)),
                exit = if (reducedMotion) fadeOut(snap()) else fadeOut(tween(140))
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(5.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    CategoryOptionButton(
                        label = stringResource(R.string.category_anime),
                        isSelected = activeCategory == MediaCategory.ANIME,
                        hasPackedBox = MediaCategory.ANIME in packedCategories,
                        enabled = isMenuOpen,
                        testTag = "category_button_anime",
                        onClick = { onSelectCategory(MediaCategory.ANIME) }
                    )
                    CategoryOptionButton(
                        label = stringResource(R.string.category_series),
                        isSelected = activeCategory == MediaCategory.SERIES,
                        hasPackedBox = MediaCategory.SERIES in packedCategories,
                        enabled = isMenuOpen,
                        testTag = "category_button_series",
                        onClick = { onSelectCategory(MediaCategory.SERIES) }
                    )
                    CategoryOptionButton(
                        label = stringResource(R.string.category_movie),
                        isSelected = activeCategory == MediaCategory.MOVIE,
                        hasPackedBox = MediaCategory.MOVIE in packedCategories,
                        enabled = isMenuOpen,
                        testTag = "category_button_movie",
                        onClick = { onSelectCategory(MediaCategory.MOVIE) }
                    )
                    CategoryOptionButton(
                        label = stringResource(R.string.category_animated),
                        isSelected = activeCategory == MediaCategory.ANIMATED,
                        hasPackedBox = MediaCategory.ANIMATED in packedCategories,
                        enabled = isMenuOpen,
                        testTag = "category_button_animated",
                        onClick = { onSelectCategory(MediaCategory.ANIMATED) }
                    )
                    CategoryOptionButton(
                        label = stringResource(R.string.category_music),
                        isSelected = activeCategory == MediaCategory.MUSIC,
                        hasPackedBox = MediaCategory.MUSIC in packedCategories,
                        enabled = isMenuOpen,
                        testTag = "category_button_music",
                        onClick = { onSelectCategory(MediaCategory.MUSIC) }
                    )
                }
            }

            androidx.compose.animation.AnimatedVisibility(
                visible = !isMenuOpen,
                enter = if (reducedMotion) fadeIn(snap()) else fadeIn(tween(160)),
                exit = if (reducedMotion) fadeOut(snap()) else fadeOut(tween(120)),
                modifier = Modifier.align(Alignment.CenterEnd)
            ) {
                TopRightProfileLogo(
                    userProfile = userProfile,
                    onClick = onOpenProfile
                )
            }
        }
    }
}

@Composable
private fun TopRightProfileLogo(
    userProfile: UserProfile,
    onClick: () -> Unit
) {
    val sectionTheme = LocalSectionTheme.current
    val context = LocalContext.current
    val profileCd = stringResource(R.string.cd_open_profile)
    val avatarFile = userProfile.avatarPath?.let(::File)?.takeIf { it.exists() }
    val ringBrush = remember(sectionTheme) {
        Brush.linearGradient(
            colors = listOf(
                sectionTheme.cardOutlineSecondary,
                sectionTheme.cardOutline
            )
        )
    }

    Box(
        modifier = Modifier
            .minimumInteractiveComponentSize()
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = ripple(bounded = false, radius = 24.dp),
                onClick = onClick
            )
            .semantics { contentDescription = profileCd }
            .testTag("top_right_profile_button"),
        contentAlignment = Alignment.CenterEnd
    ) {
        Box(
            modifier = Modifier
                .size(38.dp)
                .clip(CircleShape)
                .background(sectionTheme.panelBg)
                .border(1.6.dp, ringBrush, CircleShape),
            contentAlignment = Alignment.Center
        ) {
            if (avatarFile != null) {
                val request = remember(avatarFile.absolutePath, context) {
                    ImageRequest.Builder(context)
                        .data(avatarFile)
                        .crossfade(false)
                        .build()
                }
                AsyncImage(
                    model = request,
                    contentDescription = stringResource(R.string.cd_user_profile_avatar),
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize()
                )
            } else if (userProfile.isRegistered) {
                Text(
                    text = userProfile.initials,
                    style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold),
                    color = sectionTheme.accentTint,
                    maxLines = 1
                )
            } else {
                Icon(
                    imageVector = Icons.Rounded.Person,
                    contentDescription = profileCd,
                    tint = sectionTheme.accentTint,
                    modifier = Modifier.size(20.dp)
                )
            }
        }
    }
}

@Composable
private fun CategoryOptionButton(
    label: String,
    isSelected: Boolean,
    hasPackedBox: Boolean,
    enabled: Boolean,
    testTag: String,
    modifier: Modifier = Modifier,
    onClick: () -> Unit
) {
    val sectionTheme = LocalSectionTheme.current
    val optionInteractionSource = remember { MutableInteractionSource() }
    val containerColor by animateColorAsState(
        targetValue = if (isSelected) {
            sectionTheme.accentFill
        } else {
            if (sectionTheme.isLight) sectionTheme.deepContainer
            else sectionTheme.deepContainer.copy(alpha = 0.50f)
        },
        label = "cat_bg_$testTag"
    )
    val textColor by animateColorAsState(
        targetValue = if (isSelected) sectionTheme.onAccentFill else sectionTheme.onDeepContainer,
        label = "cat_text_$testTag"
    )
    val borderColor by animateColorAsState(
        targetValue = if (isSelected) {
            if (sectionTheme.accentFillBorder.alpha > 0f) sectionTheme.accentFillBorder else sectionTheme.accentFill
        } else {
            sectionTheme.accentTint.copy(alpha = 0.45f)
        },
        label = "cat_border_$testTag"
    )

    Box(
        modifier = modifier
            .minimumInteractiveComponentSize()
            .clickable(
                enabled = enabled,
                interactionSource = optionInteractionSource,
                indication = null,
                onClick = onClick
            )
            .testTag(testTag),
        contentAlignment = Alignment.Center
    ) {
        Box(
            modifier = Modifier
                .widthIn(min = 54.dp)
                .height(38.dp)
                .clip(CircleShape)
                .background(containerColor)
                .border(1.dp, borderColor, CircleShape)
                .indication(optionInteractionSource, ripple())
                .padding(horizontal = 10.dp),
            contentAlignment = Alignment.Center
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(3.dp)
            ) {
                if (hasPackedBox) {
                    Box(
                        modifier = Modifier
                            .size(6.dp)
                            .clip(CircleShape)
                            .background(if (isSelected) sectionTheme.onAccentFill else sectionTheme.accentTint)
                    )
                }
                Text(
                    text = label,
                    style = MaterialTheme.typography.labelMedium.copy(
                        fontSize = 11.5.sp,
                        fontWeight = FontWeight.Bold
                    ),
                    color = textColor,
                    maxLines = 1,
                    softWrap = false,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}

@Composable
private fun FavoritesDotsIndicator(
    count: Int,
    activeIndex: Int,
    reducedMotion: Boolean,
    onDotClick: (Int) -> Unit
) {
    val sectionTheme = LocalSectionTheme.current
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.Center,
        verticalAlignment = Alignment.CenterVertically
    ) {
        repeat(count) { index ->
            val isActive = index == activeIndex
            val dotWidth by animateDpAsState(
                targetValue = if (isActive) 18.dp else 6.dp,
                animationSpec = if (reducedMotion) snap() else tween(260),
                label = "dot_width"
            )
            val dotColor by animateColorAsState(
                targetValue = if (isActive) sectionTheme.accentTint else sectionTheme.secondaryText.copy(alpha = 0.35f),
                animationSpec = if (reducedMotion) snap() else tween(260),
                label = "dot_color"
            )

            Box(
                modifier = Modifier
                    .padding(horizontal = 3.dp)
                    .size(width = dotWidth, height = 6.dp)
                    .clip(CircleShape)
                    .background(dotColor)
                    .clickable { onDotClick(index) }
                    .testTag("favorites_dot_$index")
            )
        }
    }
}

@Composable
private fun WatchingConicGlow(
    animateRotation: Boolean
) {
    val sectionTheme = LocalSectionTheme.current
    val glowPrimaryState = rememberUpdatedState(sectionTheme.glowPrimary)
    val glowSecondaryState = rememberUpdatedState(sectionTheme.glowSecondary)
    val glowAlphaState = rememberUpdatedState(sectionTheme.glowPrimaryAlpha)

    val angleState = if (animateRotation) {
        val transition = rememberInfiniteTransition(label = "conic_glow")
        transition.animateFloat(
            initialValue = 0f,
            targetValue = 360f,
            animationSpec = infiniteRepeatable(
                animation = tween(durationMillis = 12000, easing = LinearEasing),
                repeatMode = RepeatMode.Restart
            ),
            label = "conic_angle"
        )
    } else {
        null
    }

    BoxWithConstraints(
        modifier = Modifier.fillMaxSize(),
        contentAlignment = Alignment.Center
    ) {
        val glowSquareSize = minOf(maxWidth, maxHeight) * 1.02f
        Spacer(
            modifier = Modifier
                .requiredSize(glowSquareSize)
                .graphicsLayer {
                    compositingStrategy = CompositingStrategy.Offscreen
                    rotationZ = angleState?.value ?: 0f
                }
                .drawWithCache {
                    val centerOffset = Offset(size.width * 0.5f, size.height * 0.5f)
                    val glowRadius = size.minDimension * 0.485f
                    val primaryGlow = glowPrimaryState.value
                    val secondaryGlow = glowSecondaryState.value
                    val primaryAlpha = glowAlphaState.value
                    val sweepBrush = Brush.sweepGradient(
                        colors = listOf(
                            primaryGlow.copy(alpha = (primaryAlpha + 0.08f).coerceAtMost(0.68f)),
                            secondaryGlow.copy(alpha = primaryAlpha * 0.62f),
                            primaryGlow.copy(alpha = primaryAlpha * 0.28f),
                            primaryGlow.copy(alpha = primaryAlpha),
                            secondaryGlow.copy(alpha = primaryAlpha * 0.68f),
                            primaryGlow.copy(alpha = (primaryAlpha + 0.08f).coerceAtMost(0.68f))
                        ),
                        center = centerOffset
                    )
                    val maskBrush = Brush.radialGradient(
                        colorStops = arrayOf(
                            0.00f to Color.Black,
                            0.52f to Color.Black.copy(alpha = 0.88f),
                            0.78f to Color.Black.copy(alpha = 0.38f),
                            0.92f to Color.Black.copy(alpha = 0.08f),
                            1.00f to Color.Transparent
                        ),
                        center = centerOffset,
                        radius = glowRadius
                    )
                    onDrawBehind {
                        drawCircle(
                            brush = sweepBrush,
                            radius = glowRadius,
                            center = centerOffset
                        )
                        drawCircle(
                            brush = maskBrush,
                            radius = glowRadius,
                            center = centerOffset,
                            blendMode = BlendMode.DstIn
                        )
                    }
                }
        )
    }
}

@Composable
private fun FavoritesEmptyState(message: String) {
    val sectionTheme = LocalSectionTheme.current
    Column(
        modifier = Modifier
            .padding(horizontal = 24.dp)
            .widthIn(min = 210.dp, max = 270.dp)
            .clip(EmptyStateShape)
            .background(sectionTheme.panelBg.copy(alpha = 0.92f))
            .border(1.dp, sectionTheme.accentTint.copy(alpha = 0.28f), EmptyStateShape)
            .padding(horizontal = 20.dp, vertical = 20.dp)
            .testTag("favorites_empty_state"),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Icon(
            imageVector = Icons.Rounded.Star,
            contentDescription = null,
            tint = sectionTheme.accentTint,
            modifier = Modifier.size(32.dp)
        )
        Text(
            text = message,
            style = MaterialTheme.typography.bodyMedium,
            color = sectionTheme.primaryText,
            textAlign = TextAlign.Center
        )
    }
}

@Composable
private fun WatchingEmptyState(
    message: String,
    iconResId: Int = R.drawable.ic_local_movies
) {
    val sectionTheme = LocalSectionTheme.current
    Column(
        modifier = Modifier
            .padding(horizontal = 24.dp)
            .widthIn(min = 210.dp, max = 270.dp)
            .clip(EmptyStateShape)
            .background(sectionTheme.panelBg.copy(alpha = 0.92f))
            .border(1.dp, sectionTheme.accentTint.copy(alpha = 0.28f), EmptyStateShape)
            .padding(horizontal = 20.dp, vertical = 20.dp)
            .testTag("watching_empty_state"),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Icon(
            painter = painterResource(iconResId),
            contentDescription = null,
            tint = sectionTheme.accentTint,
            modifier = Modifier.size(32.dp)
        )
        Text(
            text = message,
            style = MaterialTheme.typography.bodyMedium,
            color = sectionTheme.primaryText,
            textAlign = TextAlign.Center
        )
    }
}

@Composable
private fun BottomPillBar(
    hasWatchingCards: Boolean,
    reducedMotion: Boolean,
    onRemoveHold: () -> Unit,
    onRemoveShortTap: () -> Unit,
    onPlusSearchClick: () -> Unit,
    onSettingsClick: () -> Unit
) {
    val sectionTheme = LocalSectionTheme.current
    val haptic = LocalHapticFeedback.current
    val coroutineScope = rememberCoroutineScope()
    val currentHasWatchingCards by rememberUpdatedState(hasWatchingCards)
    val currentOnRemoveHold by rememberUpdatedState(onRemoveHold)
    val currentOnRemoveShortTap by rememberUpdatedState(onRemoveShortTap)
    val holdProgress = remember { Animatable(0f) }
    var isHoldingRemove by remember { mutableStateOf(false) }

    DisposableEffect(Unit) {
        onDispose {
            isHoldingRemove = false
        }
    }

    val removePressScale by animateFloatAsState(
        targetValue = if (isHoldingRemove) 0.95f else 1f,
        animationSpec = if (reducedMotion) snap() else tween(120),
        label = "remove_hold_scale"
    )
    val removeHoldContentColor by animateColorAsState(
        targetValue = if (isHoldingRemove) {
            MaterialTheme.colorScheme.error
        } else {
            sectionTheme.primaryText
        },
        animationSpec = if (reducedMotion) snap() else tween(160),
        label = "remove_hold_color"
    )
    val removeHoldCd = stringResource(R.string.cd_remove_experience_hold)

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(CircleShape)
            .background(sectionTheme.panelBg)
            .border(1.dp, sectionTheme.subtleBorder, CircleShape)
            .padding(horizontal = 6.dp, vertical = 6.dp),
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        // Experience Remove button: requires press-and-hold when Experience has cards
        Box(
            modifier = Modifier
                .weight(1f)
                .height(48.dp)
                .graphicsLayer {
                    scaleX = removePressScale
                    scaleY = removePressScale
                }
                .clip(CircleShape)
                .then(
                    if (isHoldingRemove) {
                        Modifier.border(
                            1.dp,
                            MaterialTheme.colorScheme.error.copy(alpha = 0.52f),
                            CircleShape
                        )
                    } else {
                        Modifier
                    }
                )
                .semantics {
                    contentDescription = removeHoldCd
                    onLongClick(label = removeHoldCd) {
                        if (currentHasWatchingCards) {
                            currentOnRemoveHold()
                        } else {
                            currentOnRemoveShortTap()
                        }
                        true
                    }
                }
                .pointerInput(Unit) {
                    detectTapGestures(
                        onPress = {
                            if (!currentHasWatchingCards) {
                                val released = tryAwaitRelease()
                                if (released) {
                                    currentOnRemoveShortTap()
                                }
                                return@detectTapGestures
                            }
                            isHoldingRemove = true
                            var completedHold = false
                            val holdJob = coroutineScope.launch {
                                try {
                                    if (reducedMotion) {
                                        holdProgress.snapTo(1f)
                                        delay(1100L)
                                    } else {
                                        holdProgress.snapTo(0f)
                                        holdProgress.animateTo(
                                            targetValue = 1f,
                                            animationSpec = tween(
                                                durationMillis = 1100,
                                                easing = LinearEasing
                                            )
                                        )
                                    }
                                    completedHold = true
                                    haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                    currentOnRemoveHold()
                                    isHoldingRemove = false
                                    holdProgress.snapTo(0f)
                                } catch (_: CancellationException) {
                                    // Released early or gesture cancelled
                                }
                            }
                            val released = tryAwaitRelease()
                            holdJob.cancel()
                            isHoldingRemove = false
                            if (!completedHold) {
                                coroutineScope.launch {
                                    if (reducedMotion) {
                                        holdProgress.snapTo(0f)
                                    } else {
                                        holdProgress.animateTo(0f, tween(150))
                                    }
                                }
                                if (released) {
                                    currentOnRemoveShortTap()
                                }
                            }
                        }
                    )
                }
                .testTag("bottom_remove_button"),
            contentAlignment = Alignment.Center
        ) {
            if (holdProgress.value > 0f) {
                Box(
                    modifier = Modifier
                        .align(Alignment.CenterStart)
                        .fillMaxHeight()
                        .fillMaxWidth(holdProgress.value.coerceIn(0f, 1f))
                        .background(
                            MaterialTheme.colorScheme.error.copy(
                                alpha = if (sectionTheme.isLight) 0.20f else 0.34f
                            )
                        )
                )
            }
            Row(
                modifier = Modifier.padding(horizontal = 8.dp),
                horizontalArrangement = Arrangement.Center,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(
                    painter = painterResource(R.drawable.ic_delete_outline),
                    contentDescription = null,
                    tint = removeHoldContentColor,
                    modifier = Modifier.size(18.dp)
                )
                Spacer(modifier = Modifier.width(5.dp))
                Text(
                    text = stringResource(R.string.action_remove),
                    style = MaterialTheme.typography.labelLarge,
                    color = removeHoldContentColor,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }

        // Middle "+" button (themed accent pill opening Search)
        Box(
            modifier = Modifier
                .weight(0.88f)
                .height(48.dp)
                .clip(CircleShape)
                .background(sectionTheme.accentFill)
                .then(
                    if (sectionTheme.accentFillBorder.alpha > 0f) {
                        Modifier.border(1.2.dp, sectionTheme.accentFillBorder, CircleShape)
                    } else {
                        Modifier
                    }
                )
                .clickable(onClick = onPlusSearchClick)
                .testTag("bottom_add_search_button"),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = Icons.Rounded.Add,
                contentDescription = stringResource(R.string.cd_open_search),
                tint = sectionTheme.onAccentFill,
                modifier = Modifier.size(28.dp)
            )
        }

        // Settings button (transparent on glass pill)
        Row(
            modifier = Modifier
                .weight(1f)
                .height(48.dp)
                .clip(CircleShape)
                .clickable(onClick = onSettingsClick)
                .padding(horizontal = 8.dp)
                .testTag("bottom_settings_button"),
            horizontalArrangement = Arrangement.Center,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(
                imageVector = Icons.Rounded.Settings,
                contentDescription = null,
                tint = sectionTheme.primaryText,
                modifier = Modifier.size(18.dp)
            )
            Spacer(modifier = Modifier.width(5.dp))
            Text(
                text = stringResource(R.string.action_settings),
                style = MaterialTheme.typography.labelLarge,
                color = sectionTheme.primaryText,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
private fun MusicDefaultArtTitlePill(
    title: String,
    subtitle: String,
    modifier: Modifier = Modifier
) {
    val sectionTheme = LocalSectionTheme.current
    Column(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .background(ObsidianBackground.copy(alpha = 0.78f))
            .border(0.8.dp, sectionTheme.cardOutline.copy(alpha = 0.45f), RoundedCornerShape(16.dp))
            .padding(horizontal = 10.dp, vertical = 5.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Text(
            text = title,
            style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold),
            color = CrispText,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            textAlign = TextAlign.Center
        )
        if (subtitle.isNotBlank()) {
            Text(
                text = subtitle,
                style = MaterialTheme.typography.labelSmall.copy(fontSize = 9.5.sp),
                color = CrispText.copy(alpha = 0.76f),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                textAlign = TextAlign.Center
            )
        }
    }
}

@Composable
private fun TopGreenToast(
    message: String?,
    modifier: Modifier = Modifier
) {
    val sectionTheme = LocalSectionTheme.current
    val toastShape = RoundedCornerShape(24.dp)
    AnimatedVisibility(
        visible = message != null,
        enter = slideInVertically { -it } + fadeIn(),
        exit = slideOutVertically { -it } + fadeOut(),
        modifier = modifier
    ) {
        if (message != null) {
            Box(
                modifier = Modifier
                    .clip(toastShape)
                    .background(sectionTheme.accentFill)
                    .then(
                        if (sectionTheme.accentFillBorder.alpha > 0f) {
                            Modifier.border(1.dp, sectionTheme.accentFillBorder, toastShape)
                        } else {
                            Modifier
                        }
                    )
                    .padding(horizontal = 18.dp, vertical = 10.dp)
                    .testTag("top_toast")
            ) {
                Text(
                    text = message,
                    style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold),
                    color = sectionTheme.onAccentFill,
                    textAlign = TextAlign.Center,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}
