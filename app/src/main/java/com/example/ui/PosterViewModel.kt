package com.example.ui

import android.app.Application
import android.net.Uri
import android.os.SystemClock
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.R
import com.example.audio.CardSoundPlayer
import com.example.data.BackupEnvelopeType
import com.example.data.BackupImportMode
import com.example.data.MediaNewsService
import com.example.data.PosterRepository
import com.example.data.PosterSearchService
import com.example.data.ProfileCardExporter
import com.example.model.AppLanguage
import com.example.model.AppThemeMode
import com.example.model.BackupVaultDialogMode
import com.example.model.CategoryCollection
import com.example.model.DailyPackFrequency
import com.example.model.MediaCategory
import com.example.model.MediaNewsState
import com.example.model.PackReason
import com.example.model.PosterBoxUiState
import com.example.model.PosterCard
import com.example.model.PosterSearchResult
import com.example.model.PosterSettings
import com.example.model.PosterVariant
import com.example.model.RotationSpeed
import com.example.model.SearchResultsState
import com.example.model.SecretCards
import com.example.model.ToastData
import com.example.model.UserProfile
import com.example.model.WatchingCardSize
import com.example.model.normalizeCardRating
import com.example.model.sanitizeOneLineNote
import com.example.music.CapturedMediaTrack
import com.example.music.MusicPlaybackMonitor
import java.util.Calendar
import java.util.TimeZone
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * ViewModel coordinating Anime/Series/Movie category shelves, Favorites/Watching carousels,
 * 3D flip states, auto-rotation timer, gallery photo resizing, and persistent settings.
 */
class PosterViewModel(application: Application) : AndroidViewModel(application) {

    private val repository = PosterRepository(application.applicationContext)
    private val searchService = PosterSearchService()
    private val newsService = MediaNewsService()
    private val soundPlayer = CardSoundPlayer(application.applicationContext)

    private val _uiState = MutableStateFlow(PosterBoxUiState())
    val uiState: StateFlow<PosterBoxUiState> = _uiState.asStateFlow()

    private var toastJob: Job? = null
    private var searchJob: Job? = null
    private var variantsJob: Job? = null
    private var newsJob: Job? = null
    private var pendingExportPassword: String = ""
    private var persistIndexJob: Job? = null

    init {
        val loaded = repository.loadState()
        val shouldPromptFirstRegister = !loaded.userProfile.isRegistered &&
            !loaded.userProfile.hasPromptedRegister
        val todayKey = currentLocalDayKey()
        val packDecision = resolveStartupPackState(
            activeCategory = loaded.activeCategory,
            categories = loaded.categories,
            settings = loaded.settings,
            existingPacked = loaded.packedCategories,
            existingReason = loaded.packReason,
            lastDailyPackDay = loaded.lastDailyPackDay,
            todayDayKey = todayKey
        )
        val startCategory = packDecision.recommendedActiveCategory
        val startCollection = loaded.categories[startCategory] ?: CategoryCollection(
            favorites = loaded.favorites,
            watching = loaded.watching,
            favoritesCenterIndex = loaded.favoritesCenterIndex,
            watchingCenterIndex = loaded.watchingCenterIndex
        )
        val appContext = application.applicationContext
        MusicPlaybackMonitor.ensureRegistered(appContext)
        val musicAccess = MusicPlaybackMonitor.isNotificationListenerEnabled(appContext)
        val musicActive = MusicPlaybackMonitor.isSystemMusicActive(appContext)
        if (musicAccess && loaded.settings.musicNotificationCapture) {
            MusicPlaybackMonitor.requestListenerRebindIfNeeded(appContext)
            MusicPlaybackMonitor.syncFromActiveMediaSessions(appContext)
        }
        val loadedBenchmark = com.example.widget.InternetTasteBenchmarkService.loadCachedBenchmark(appContext)
        _uiState.value = PosterBoxUiState(
            activeCategory = startCategory,
            categories = loaded.categories,
            favorites = startCollection.favorites,
            watching = startCollection.watching,
            favoritesCenterIndex = startCollection.favoritesCenterIndex,
            watchingCenterIndex = startCollection.watchingCenterIndex,
            settings = loaded.settings,
            packedCategories = packDecision.packedCategories,
            packReason = packDecision.packReason,
            lastDailyPackDay = packDecision.lastDailyPackDay,
            userProfile = loaded.userProfile,
            isRegisterDialogOpen = shouldPromptFirstRegister,
            pendingRegisterAvatarPath = loaded.userProfile.avatarPath,
            hasMusicNotificationAccess = musicAccess,
            isMusicStreamActive = musicActive,
            widgetBenchmark = loadedBenchmark
        )
        if (packDecision.packedCategories != loaded.packedCategories ||
            packDecision.packReason != loaded.packReason ||
            packDecision.lastDailyPackDay != loaded.lastDailyPackDay ||
            startCategory != loaded.activeCategory
        ) {
            persistCurrentState()
        }
        pruneUnusedFiles()
        startAutoRotateLoop()
        startMusicPlaybackObserver()
        refreshWidgetBenchmark(force = false)
    }

    private fun startMusicPlaybackObserver() {
        viewModelScope.launch {
            MusicPlaybackMonitor.capturedTracks.collect { track ->
                handleCapturedMusicTrack(track)
            }
        }
    }

    fun refreshMusicPlaybackStatus() {
        val appContext = getApplication<Application>().applicationContext
        MusicPlaybackMonitor.ensureRegistered(appContext)
        val hasAccess = MusicPlaybackMonitor.isNotificationListenerEnabled(appContext)
        val musicActive = MusicPlaybackMonitor.isSystemMusicActive(appContext)
        val syncedTrack = if (hasAccess && _uiState.value.settings.musicNotificationCapture) {
            MusicPlaybackMonitor.requestListenerRebindIfNeeded(appContext)
            MusicPlaybackMonitor.syncFromActiveMediaSessions(appContext)
        } else {
            MusicPlaybackMonitor.nowPlaying.value
        }
        _uiState.update { state ->
            state.copy(
                hasMusicNotificationAccess = hasAccess,
                isMusicStreamActive = musicActive,
                detectedNowPlayingLabel = syncedTrack?.let {
                    if (it.artist.isNotBlank()) "${it.title} • ${it.artist}" else it.title
                }
            )
        }
        if (syncedTrack != null && _uiState.value.settings.musicNotificationCapture) {
            handleCapturedMusicTrack(syncedTrack)
        }
    }

    fun openMusicNotificationSettings() {
        MusicPlaybackMonitor.openNotificationListenerSettings(
            getApplication<Application>().applicationContext
        )
    }

    fun syncCurrentPlayingMusicNow() {
        val appContext = getApplication<Application>().applicationContext
        val hasAccess = MusicPlaybackMonitor.isNotificationListenerEnabled(appContext)
        if (!hasAccess) {
            openMusicNotificationSettings()
            return
        }
        MusicPlaybackMonitor.requestListenerRebindIfNeeded(appContext)
        val captured = MusicPlaybackMonitor.syncFromActiveMediaSessions(appContext)
            ?: MusicPlaybackMonitor.nowPlaying.value
        _uiState.update { it.copy(hasMusicNotificationAccess = true) }
        if (captured != null) {
            handleCapturedMusicTrack(captured, forceCapture = true)
            showToast(
                getLocalizedString(
                    R.string.toast_music_synced_now,
                    R.string.toast_music_synced_now_hi
                )
            )
        } else {
            selectCategory(MediaCategory.MUSIC)
            openSearch()
            showToast(
                getLocalizedString(
                    R.string.toast_music_share_tip,
                    R.string.toast_music_share_tip_hi
                )
            )
        }
    }

    fun syncOrOpenMusicAdd() {
        syncCurrentPlayingMusicNow()
    }

    fun handleSharedMusicText(rawText: String) {
        val trimmed = rawText.trim()
        if (trimmed.isBlank()) return
        viewModelScope.launch {
            val resolved = MusicPlaybackMonitor.resolveSharedMusicText(trimmed)
            if (resolved != null) {
                selectCategory(MediaCategory.MUSIC)
                openSectionBox(MediaCategory.MUSIC)
                handleCapturedMusicTrack(resolved, forceCapture = true)
            } else {
                selectCategory(MediaCategory.MUSIC)
                openSectionBox(MediaCategory.MUSIC)
                openSearch()
                onSearchQueryChange(trimmed.take(80))
            }
        }
    }

    private val pendingMusicTrackKeys = HashSet<String>()

    private fun handleCapturedMusicTrack(
        track: CapturedMediaTrack,
        forceCapture: Boolean = false
    ) {
        val snapshot = _uiState.value
        val label = if (track.artist.isNotBlank()) "${track.title} • ${track.artist}" else track.title
        _uiState.update { it.copy(detectedNowPlayingLabel = label) }

        if (!forceCapture && !snapshot.settings.musicNotificationCapture) return

        val musicCollection = snapshot.collectionFor(MediaCategory.MUSIC)
        val allMusicCards = (musicCollection.watching + musicCollection.favorites).filterNot { it.isPlaceholder }
        val normTitle = normalizeDuplicateTitle(track.title)
        val normArtist = normalizeDuplicateTitle(track.artist)
        val existingMatch = allMusicCards.firstOrNull { card ->
            card.sourceResultId == track.trackKey ||
                (normTitle.isNotBlank() &&
                    normalizeDuplicateTitle(card.title) == normTitle &&
                    (normArtist.isBlank() ||
                        card.oneLineNote.isBlank() ||
                        normalizeDuplicateTitle(card.oneLineNote).contains(normArtist)))
        }

        if (existingMatch != null) {
            val needsArtBackfill = existingMatch.frontPath == null &&
                musicCollection.watching.any { it.id == existingMatch.id }
            if (!needsArtBackfill) return
            if (!pendingMusicTrackKeys.add(track.trackKey)) return

            viewModelScope.launch {
                try {
                    val savedArtPath = resolveTrackSquareArtworkPath(track) ?: return@launch
                    var updated = false
                    _uiState.update { state ->
                        val latestCol = state.collectionFor(MediaCategory.MUSIC)
                        val idx = latestCol.watching.indexOfFirst { it.id == existingMatch.id && it.frontPath == null }
                        if (idx == -1) return@update state
                        updated = true
                        val updatedList = latestCol.watching.toMutableList().apply {
                            this[idx] = this[idx].copy(frontPath = savedArtPath)
                        }
                        state.withCollectionReplaced(
                            category = MediaCategory.MUSIC,
                            collection = latestCol.copy(watching = updatedList)
                        )
                    }
                    if (updated) {
                        persistCurrentState()
                    }
                } finally {
                    pendingMusicTrackKeys.remove(track.trackKey)
                }
            }
            return
        }

        if (!pendingMusicTrackKeys.add(track.trackKey)) return

        viewModelScope.launch {
            try {
                val savedArtPath = resolveTrackSquareArtworkPath(track)
            val artistNote = sanitizeOneLineNote(
                when {
                    track.artist.isNotBlank() && track.album.isNotBlank() ->
                        "${track.artist} • ${track.album}"
                    track.artist.isNotBlank() -> track.artist
                    else -> track.album
                }
            )
            var inserted = false
            _uiState.update { state ->
                val latestCol = state.collectionFor(MediaCategory.MUSIC)
                val latestAll = (latestCol.watching + latestCol.favorites).filterNot { it.isPlaceholder }
                val duplicate = latestAll.any { card ->
                    card.sourceResultId == track.trackKey ||
                        (normTitle.isNotBlank() &&
                            normalizeDuplicateTitle(card.title) == normTitle &&
                            (normArtist.isBlank() ||
                                card.oneLineNote.isBlank() ||
                                normalizeDuplicateTitle(card.oneLineNote).contains(normArtist)))
                }
                if (duplicate) return@update state

                inserted = true
                val firstBlankIdx = latestCol.watching.indexOfFirst {
                    !it.isPlaceholder && it.frontPath == null && it.backPath == null && it.title.isBlank()
                }
                val newCard = PosterCard(
                    title = track.title,
                    frontPath = savedArtPath,
                    isPlaceholder = false,
                    sourceResultId = track.trackKey,
                    oneLineNote = artistNote
                )
                val (updatedWatching, nextCenterIdx) = if (firstBlankIdx >= 0) {
                    latestCol.watching.toMutableList().apply {
                        this[firstBlankIdx] = newCard.copy(id = this[firstBlankIdx].id)
                    } to firstBlankIdx
                } else {
                    val appended = latestCol.watching + newCard
                    appended to appended.lastIndex
                }
                state.withCollectionReplaced(
                    category = MediaCategory.MUSIC,
                    collection = latestCol.copy(
                        watching = updatedWatching,
                        watchingCenterIndex = nextCenterIdx
                    ),
                    resetWatchFlip = state.activeCategory == MediaCategory.MUSIC
                )
            }
            if (inserted) {
                persistCurrentState()
                if (_uiState.value.activeCategory == MediaCategory.MUSIC) {
                    playSwipeToExperienceIfEnabled()
                    showToast(
                        getLocalizedFormattedString(
                            R.string.toast_music_captured,
                            R.string.toast_music_captured_hi,
                            track.title
                        )
                    )
                }
            }
            } finally {
                pendingMusicTrackKeys.remove(track.trackKey)
            }
        }
    }

    private suspend fun resolveTrackSquareArtworkPath(track: CapturedMediaTrack): String? {
        track.artworkBitmap?.let { bmp ->
            repository.saveSquareCardBitmap(bmp, "music")?.let { return it }
        }
        track.artworkUrl?.takeIf { it.startsWith("http") }?.let { directUrl ->
            repository.saveResizedImageFromUrl(
                imageUrl = directUrl,
                prefix = "music",
                squareCrop = true
            )?.let { return it }
        }
        val query = listOf(track.title, track.artist)
            .filter { it.isNotBlank() }
            .joinToString(" ")
        if (query.isBlank()) return null
        val onlineMatch = runCatching {
            searchService.searchPosters(query, MediaCategory.MUSIC).getOrNull()?.firstOrNull()
        }.getOrNull() ?: return null
        return repository.saveResizedImageFromUrl(
            imageUrl = onlineMatch.posterUrl,
            prefix = "music",
            squareCrop = true
        )
    }

    private fun startAutoRotateLoop() {
        viewModelScope.launch {
            while (true) {
                val state = _uiState.value
                delay(state.settings.rotationSpeed.intervalMs)
                val latest = _uiState.value
                val shouldRotate = latest.settings.favoritesAutoRotate &&
                    latest.activeCategory !in latest.packedCategories &&
                    !latest.isFavoritesUserTouching &&
                    !latest.isSettingsOpen &&
                    !latest.isSearchOpen &&
                    !latest.isRegisterDialogOpen &&
                    !latest.isProfileCardOpen &&
                    !latest.isWidgetStudioOpen &&
                    !latest.isNewsSheetOpen &&
                    latest.backupVaultDialogMode == null &&
                    latest.editingBackCard == null &&
                    !latest.isFavoritesCenterFlipped &&
                    latest.favorites.size > 1
                if (shouldRotate) {
                    selectFavoritesIndex(
                        index = (latest.favoritesCenterIndex + 1) % latest.favorites.size,
                        playSound = false
                    )
                }
            }
        }
    }

    private var lastCategoryMenuOpenUptimeMs: Long = -1000L

    fun toggleCategoryMenu() {
        _uiState.update { state ->
            val opening = !state.isCategoryMenuOpen
            if (opening) {
                lastCategoryMenuOpenUptimeMs = SystemClock.uptimeMillis()
            }
            state.copy(isCategoryMenuOpen = opening)
        }
    }

    fun closeCategoryMenu(fromOutsideTouch: Boolean = false) {
        if (fromOutsideTouch && SystemClock.uptimeMillis() - lastCategoryMenuOpenUptimeMs < 300L) {
            return
        }
        _uiState.update { it.copy(isCategoryMenuOpen = false) }
    }

    fun selectCategory(category: MediaCategory) {
        var didChange = false
        _uiState.update { state ->
            if (state.activeCategory == category) return@update state
            didChange = true
            val syncedCategories = state.categories.toMutableMap().apply {
                this[state.activeCategory] = CategoryCollection(
                    favorites = state.favorites,
                    watching = state.watching,
                    favoritesCenterIndex = state.favoritesCenterIndex,
                    watchingCenterIndex = state.watchingCenterIndex
                )
            }
            val nextCollection = syncedCategories[category] ?: CategoryCollection()
            state.copy(
                activeCategory = category,
                categories = syncedCategories,
                favorites = nextCollection.favorites,
                watching = nextCollection.watching,
                favoritesCenterIndex = nextCollection.favoritesCenterIndex,
                watchingCenterIndex = nextCollection.watchingCenterIndex,
                isFavoritesCenterFlipped = false,
                isWatchingCenterFlipped = false,
                editingBackCard = null
            ).withRecomputedAddedIds()
        }
        if (didChange) {
            playSectionChangeIfEnabled()
            persistCurrentState()
        }
    }

    /**
     * Deep-links straight to [category] when a category pill is tapped from the Home Screen Widget,
     * closing any open modal sheets and unpacking that category box if needed.
     */
    fun openCategoryFromWidget(category: MediaCategory) {
        var didChange = false
        _uiState.update { state ->
            val wasPacked = category in state.packedCategories
            val needsSwitch = state.activeCategory != category
            val hadModalOpen = state.isSettingsOpen ||
                state.isProfileCardOpen ||
                state.isWidgetStudioOpen ||
                state.isSearchOpen ||
                state.isCategoryMenuOpen ||
                state.isNewsSheetOpen ||
                state.isRegisterDialogOpen ||
                state.backupVaultDialogMode != null ||
                state.editingBackCard != null
            if (!needsSwitch && !wasPacked && !hadModalOpen) return@update state
            didChange = needsSwitch || wasPacked

            val syncedCategories = if (needsSwitch) {
                state.categories.toMutableMap().apply {
                    this[state.activeCategory] = CategoryCollection(
                        favorites = state.favorites,
                        watching = state.watching,
                        favoritesCenterIndex = state.favoritesCenterIndex,
                        watchingCenterIndex = state.watchingCenterIndex
                    )
                }
            } else {
                state.categories
            }
            val nextCollection = syncedCategories[category] ?: CategoryCollection()
            state.copy(
                activeCategory = category,
                categories = syncedCategories,
                favorites = if (needsSwitch) nextCollection.favorites else state.favorites,
                watching = if (needsSwitch) nextCollection.watching else state.watching,
                favoritesCenterIndex = if (needsSwitch) nextCollection.favoritesCenterIndex else state.favoritesCenterIndex,
                watchingCenterIndex = if (needsSwitch) nextCollection.watchingCenterIndex else state.watchingCenterIndex,
                packedCategories = state.packedCategories - category,
                isFavoritesCenterFlipped = false,
                isWatchingCenterFlipped = false,
                isCategoryMenuOpen = false,
                isSettingsOpen = false,
                isProfileCardOpen = false,
                isWidgetStudioOpen = false,
                isSearchOpen = false,
                isNewsSheetOpen = false,
                isRegisterDialogOpen = false,
                backupVaultDialogMode = null,
                editingBackCard = null
            ).withRecomputedAddedIds()
        }
        if (didChange) {
            playSectionChangeIfEnabled()
            persistCurrentState()
        }
    }

    fun selectFavoritesIndex(
        index: Int,
        playSound: Boolean = true,
        fromSwipe: Boolean = false
    ) {
        var didChange = false
        _uiState.update { state ->
            if (state.favorites.isEmpty()) return@update state
            val safeIndex = ((index % state.favorites.size) + state.favorites.size) % state.favorites.size
            if (safeIndex == state.favoritesCenterIndex) return@update state
            didChange = true
            state.withActiveCollectionUpdated(
                favoritesCenterIndex = safeIndex,
                isFavoritesCenterFlipped = false
            )
        }
        if (didChange) {
            if (playSound) {
                playCardScrollIfEnabled()
            }
            persistIndexDebounced()
        }
    }

    fun selectWatchingIndex(
        index: Int,
        playSound: Boolean = true,
        fromSwipe: Boolean = false
    ) {
        var didChange = false
        _uiState.update { state ->
            if (state.watching.isEmpty()) return@update state
            val safeIndex = ((index % state.watching.size) + state.watching.size) % state.watching.size
            if (safeIndex == state.watchingCenterIndex) return@update state
            didChange = true
            state.withActiveCollectionUpdated(
                watchingCenterIndex = safeIndex,
                isWatchingCenterFlipped = false
            )
        }
        if (didChange) {
            if (playSound) {
                playCardScrollIfEnabled()
            }
            persistIndexDebounced()
        }
    }

    fun toggleFavoritesCenterFlip() {
        var flipped = false
        _uiState.update { state ->
            if (state.favorites.isEmpty()) {
                state
            } else {
                flipped = true
                state.copy(isFavoritesCenterFlipped = !state.isFavoritesCenterFlipped)
            }
        }
        if (flipped) playFlipIfEnabled()
    }

    fun toggleWatchingCenterFlip() {
        var flipped = false
        _uiState.update { state ->
            if (state.watching.isEmpty()) {
                state
            } else {
                flipped = true
                state.copy(isWatchingCenterFlipped = !state.isWatchingCenterFlipped)
            }
        }
        if (flipped) playFlipIfEnabled()
    }

    fun setFavoritesUserTouching(touching: Boolean) {
        _uiState.update { it.copy(isFavoritesUserTouching = touching) }
    }

    /**
     * Copies the Watching card into Favorites and jumps Favorites to that card.
     * Then after ~0.6s removes the card from Watching in the same category.
     */
    fun favoriteWatchingCard(cardId: String) {
        val currentState = _uiState.value
        val targetCategory = currentState.activeCategory
        val sourceCard = currentState.watching.find { it.id == cardId } ?: return
        if (currentState.favorites.any { it.sourceWatchingId == cardId }) return
        playSwipeToFavoriteIfEnabled()

        val favoriteCopy = PosterCard(
            title = sourceCard.title,
            frontPath = sourceCard.frontPath,
            backPath = sourceCard.backPath,
            isPlaceholder = false,
            sourceWatchingId = sourceCard.id,
            sourceResultId = sourceCard.sourceResultId,
            releaseYear = sourceCard.releaseYear,
            activeSeason = sourceCard.safeActiveSeason,
            seasonCount = sourceCard.safeSeasonCount,
            seasonEpisodes = sourceCard.seasonEpisodes,
            rating = normalizeCardRating(sourceCard.rating),
            oneLineNote = sanitizeOneLineNote(sourceCard.oneLineNote)
        )

        var added = false
        _uiState.update { state ->
            val currentCol = state.collectionFor(targetCategory)
            if (currentCol.favorites.any { it.sourceWatchingId == cardId }) return@update state
            added = true
            val updatedFavs = currentCol.favorites + favoriteCopy
            state.withCollectionReplaced(
                category = targetCategory,
                collection = currentCol.copy(
                    favorites = updatedFavs,
                    favoritesCenterIndex = updatedFavs.lastIndex
                ),
                resetFavFlip = true
            )
        }
        if (!added) return
        persistCurrentState()

        viewModelScope.launch {
            delay(600L)
            var removed = false
            _uiState.update { state ->
                val currentCol = state.collectionFor(targetCategory)
                val idx = currentCol.watching.indexOfFirst { it.id == cardId }
                if (idx == -1) return@update state
                removed = true
                val remaining = currentCol.watching.toMutableList().apply { removeAt(idx) }
                val nextIndex = when {
                    remaining.isEmpty() -> 0
                    currentCol.watchingCenterIndex >= remaining.size -> remaining.lastIndex
                    idx < currentCol.watchingCenterIndex -> (currentCol.watchingCenterIndex - 1).coerceAtLeast(0)
                    else -> currentCol.watchingCenterIndex
                }
                state.withCollectionReplaced(
                    category = targetCategory,
                    collection = currentCol.copy(
                        watching = remaining,
                        watchingCenterIndex = nextIndex
                    ),
                    resetWatchFlip = true
                )
            }
            persistCurrentState()
            pruneUnusedFiles()
        }
    }

    /**
     * Removes the current center card from Watching (and its linked copy from Favorites, if any).
     */
    fun removeCenterWatchingCard() {
        val state = _uiState.value
        if (state.watching.isEmpty()) {
            showToast(
                if (state.activeCategory == MediaCategory.MUSIC) {
                    getLocalizedString(R.string.toast_empty_watching_music, R.string.toast_empty_watching_music_hi)
                } else {
                    getLocalizedString(R.string.empty_watching_message, R.string.empty_watching_message_hi)
                }
            )
            return
        }
        val safeWatchIndex = state.watchingCenterIndex.coerceIn(0, state.watching.lastIndex)
        val removedCard = state.watching[safeWatchIndex]

        _uiState.update { current ->
            val updatedWatching = current.watching.toMutableList().apply {
                if (safeWatchIndex in indices) removeAt(safeWatchIndex)
            }
            val nextWatchIdx = if (updatedWatching.isEmpty()) 0 else {
                safeWatchIndex.coerceAtMost(updatedWatching.lastIndex)
            }

            val removedFavoriteIds = current.favorites
                .filter { it.sourceWatchingId == removedCard.id || it.id == removedCard.id }
                .mapTo(mutableSetOf()) { it.id }
            val updatedFavs = current.favorites.filterNot { it.id in removedFavoriteIds }
            val nextFavIdx = if (updatedFavs.isEmpty()) 0 else {
                current.favoritesCenterIndex.coerceIn(0, updatedFavs.lastIndex)
            }
            val bannerWasDeleted = current.userProfile.bannerCardId != null &&
                current.userProfile.bannerCardId in removedFavoriteIds
            val updatedProfile = if (bannerWasDeleted) {
                current.userProfile.copy(bannerCardId = null, bannerImagePath = null)
            } else {
                current.userProfile
            }

            current.withActiveCollectionUpdated(
                watching = updatedWatching,
                watchingCenterIndex = nextWatchIdx,
                isWatchingCenterFlipped = false,
                favorites = updatedFavs,
                favoritesCenterIndex = nextFavIdx,
                isFavoritesCenterFlipped = false
            ).copy(userProfile = updatedProfile)
        }
        playShuffleIfEnabled()
        showToast(getLocalizedString(R.string.toast_card_removed, R.string.toast_card_removed_hi))
        persistCurrentState()
        pruneUnusedFiles()
    }

    /**
     * Nudges the user to press and hold the Experience Remove button when tapped briefly.
     */
    fun showHoldToRemoveHint() {
        val state = _uiState.value
        if (state.watching.isEmpty()) {
            showToast(
                if (state.activeCategory == MediaCategory.MUSIC) {
                    getLocalizedString(R.string.toast_empty_watching_music, R.string.toast_empty_watching_music_hi)
                } else {
                    getLocalizedString(R.string.empty_watching_message, R.string.empty_watching_message_hi)
                }
            )
        } else {
            showToast(getLocalizedString(R.string.toast_hold_to_remove, R.string.toast_hold_to_remove_hi))
        }
    }

    /**
     * Removes the current center card from Favorites.
     */
    fun removeCenterFavoriteCard() {
        val state = _uiState.value
        if (state.favorites.isEmpty()) return
        val safeFavIndex = state.favoritesCenterIndex.coerceIn(0, state.favorites.lastIndex)

        _uiState.update { current ->
            val removedCard = current.favorites.getOrNull(safeFavIndex)
            val updatedFavs = current.favorites.toMutableList().apply {
                if (safeFavIndex in indices) removeAt(safeFavIndex)
            }
            val nextFavIdx = if (updatedFavs.isEmpty()) 0 else {
                safeFavIndex.coerceIn(0, updatedFavs.lastIndex)
            }
            val bannerWasDeleted = removedCard != null &&
                current.userProfile.bannerCardId == removedCard.id
            val updatedProfile = if (bannerWasDeleted) {
                current.userProfile.copy(bannerCardId = null, bannerImagePath = null)
            } else {
                current.userProfile
            }
            current.withActiveCollectionUpdated(
                favorites = updatedFavs,
                favoritesCenterIndex = nextFavIdx,
                isFavoritesCenterFlipped = false
            ).copy(userProfile = updatedProfile)
        }
        playShuffleIfEnabled()
        showToast(getLocalizedString(R.string.toast_card_removed, R.string.toast_card_removed_hi))
        persistCurrentState()
        pruneUnusedFiles()
    }

    /**
     * Handles a gallery photo picked via the bottom Photo button for the active category:
     * - If Watching is empty: creates a new card with this photo on its front.
     * - If center card is showing front: sets frontPath.
     * - If center card is flipped: sets backPath.
     */
    fun addPhotoToCurrentWatching(uri: Uri) {
        val targetCategory = _uiState.value.activeCategory
        viewModelScope.launch {
            val savedPath = repository.saveResizedImage(
                uri = uri,
                prefix = "card",
                squareCrop = targetCategory == MediaCategory.MUSIC
            ) ?: return@launch
            val displayTitle = repository.resolveDisplayName(uri)
            _uiState.update { state ->
                val targetCol = state.collectionFor(targetCategory)
                val updatedCol = if (targetCol.watching.isEmpty()) {
                    val newCard = PosterCard(
                        title = displayTitle,
                        frontPath = savedPath,
                        isPlaceholder = false
                    )
                    targetCol.copy(
                        watching = listOf(newCard),
                        watchingCenterIndex = 0
                    )
                } else {
                    val safeIdx = targetCol.watchingCenterIndex.coerceIn(0, targetCol.watching.lastIndex)
                    val updated = targetCol.watching.toMutableList()
                    val target = updated[safeIdx]
                    val updateBack = state.activeCategory == targetCategory && state.isWatchingCenterFlipped
                    val nextTitle = target.title.ifBlank { displayTitle }
                    updated[safeIdx] = if (updateBack) {
                        target.copy(title = nextTitle, backPath = savedPath, isPlaceholder = false)
                    } else {
                        target.copy(
                            title = nextTitle,
                            frontPath = savedPath,
                            isPlaceholder = false,
                            sourceResultId = null,
                            releaseYear = ""
                        )
                    }
                    targetCol.copy(watching = updated)
                }
                state.withCollectionReplaced(
                    category = targetCategory,
                    collection = updatedCol,
                    resetWatchFlip = targetCol.watching.isEmpty()
                ).copy(packedCategories = state.packedCategories - targetCategory)
            }
            showToast(getLocalizedString(R.string.toast_photo_updated, R.string.toast_photo_updated_hi))
            persistCurrentState()
            pruneUnusedFiles()
        }
    }

    fun openCardBackEditor(card: PosterCard, isFavorite: Boolean) {
        if (card.isPlaceholder || card.sourceResultId == SecretCards.RAGHAV_CARD_ID) return
        _uiState.update {
            it.copy(
                editingBackCard = card,
                editingBackIsFavorite = isFavorite,
                isCategoryMenuOpen = false
            )
        }
    }

    fun closeCardBackEditor() {
        _uiState.update { it.copy(editingBackCard = null) }
    }

    fun cycleCardSeason(cardId: String, isFavorite: Boolean) {
        var updated = false
        _uiState.update { state ->
            mutateCardInActiveCategory(
                state = state,
                cardId = cardId,
                isFavorite = isFavorite
            ) { card ->
                updated = true
                val count = card.safeSeasonCount
                val nextSeason = if (card.safeActiveSeason >= count) 1 else card.safeActiveSeason + 1
                card.copy(activeSeason = nextSeason, seasonCount = count)
            }
        }
        if (updated) {
            playCardScrollIfEnabled()
            persistCurrentState()
        }
    }

    fun incrementCardEpisode(cardId: String, isFavorite: Boolean) {
        var updated = false
        _uiState.update { state ->
            mutateCardInActiveCategory(
                state = state,
                cardId = cardId,
                isFavorite = isFavorite
            ) { card ->
                updated = true
                val season = card.safeActiveSeason
                val nextEp = (card.currentEpisode + 1).coerceIn(0, PosterCard.MAX_EPISODES)
                val nextMap = card.seasonEpisodes.toMutableMap().apply {
                    this[season] = nextEp
                }
                card.copy(
                    activeSeason = season,
                    seasonCount = card.safeSeasonCount,
                    seasonEpisodes = nextMap
                )
            }
        }
        if (updated) {
            playCardScrollIfEnabled()
            persistCurrentState()
        }
    }

    fun saveCardBackTracker(
        cardId: String,
        isFavorite: Boolean,
        activeSeason: Int,
        seasonCount: Int,
        seasonEpisodes: Map<Int, Int>,
        rating: Float?,
        oneLineNote: String
    ) {
        val cleanActiveSeason = activeSeason.coerceIn(1, PosterCard.MAX_SEASONS)
        val sanitizedEpisodes = buildMap {
            seasonEpisodes.forEach { (season, ep) ->
                if (season in 1..PosterCard.MAX_SEASONS) {
                    val cleanEp = ep.coerceIn(0, PosterCard.MAX_EPISODES)
                    if (cleanEp > 0) {
                        put(season, cleanEp)
                    }
                }
            }
        }
        val cleanSeasonCount = maxOf(
            PosterCard.DEFAULT_SEASONS,
            seasonCount,
            cleanActiveSeason,
            sanitizedEpisodes.keys.maxOrNull() ?: 1
        ).coerceAtMost(PosterCard.MAX_SEASONS)
        val cleanRating = normalizeCardRating(rating)
        val cleanNote = sanitizeOneLineNote(oneLineNote)

        var didSave = false
        _uiState.update { state ->
            mutateCardInActiveCategory(
                state = state,
                cardId = cardId,
                isFavorite = isFavorite
            ) { card ->
                didSave = true
                card.copy(
                    activeSeason = cleanActiveSeason,
                    seasonCount = cleanSeasonCount,
                    seasonEpisodes = sanitizedEpisodes,
                    rating = cleanRating,
                    oneLineNote = cleanNote
                )
            }.copy(editingBackCard = null)
        }
        if (didSave) {
            playCardScrollIfEnabled()
            persistCurrentState()
            showToast(getLocalizedString(R.string.toast_tracker_saved, R.string.toast_tracker_saved_hi))
        }
    }

    private fun mutateCardInActiveCategory(
        state: PosterBoxUiState,
        cardId: String,
        isFavorite: Boolean,
        transform: (PosterCard) -> PosterCard
    ): PosterBoxUiState {
        if (isFavorite) {
            val idx = state.favorites.indexOfFirst { it.id == cardId }
            if (idx == -1) return state
            val updatedList = state.favorites.toMutableList().apply {
                this[idx] = transform(this[idx])
            }
            return state.withActiveCollectionUpdated(favorites = updatedList)
        } else {
            val idx = state.watching.indexOfFirst { it.id == cardId }
            if (idx == -1) return state
            val updatedList = state.watching.toMutableList().apply {
                this[idx] = transform(this[idx])
            }
            return state.withActiveCollectionUpdated(watching = updatedList)
        }
    }

    fun openSettings() {
        _uiState.update { it.copy(isSettingsOpen = true, isCategoryMenuOpen = false) }
    }

    fun closeSettings() {
        _uiState.update { it.copy(isSettingsOpen = false) }
    }

    fun openProfileOrRegister() {
        val profile = _uiState.value.userProfile
        if (profile.isRegistered) {
            _uiState.update {
                it.copy(
                    isProfileCardOpen = true,
                    isCategoryMenuOpen = false
                )
            }
        } else {
            openRegisterDialog()
        }
    }

    fun closeProfileCard() {
        _uiState.update { it.copy(isProfileCardOpen = false) }
    }

    fun editProfileFromCard() {
        _uiState.update { state ->
            state.copy(
                isProfileCardOpen = false,
                isRegisterDialogOpen = true,
                isCategoryMenuOpen = false,
                pendingRegisterAvatarPath = state.userProfile.avatarPath,
                isProcessingRegisterAvatar = false
            )
        }
    }

    fun openWidgetStudio() {
        _uiState.update { state ->
            state.copy(
                isWidgetStudioOpen = true,
                isProfileCardOpen = false,
                isSettingsOpen = false,
                isCategoryMenuOpen = false
            )
        }
        refreshWidgetBenchmark(force = false)
    }

    fun closeWidgetStudio() {
        _uiState.update { it.copy(isWidgetStudioOpen = false) }
    }

    fun setWidgetAuraStyle(style: com.example.widget.WidgetAuraStyle) {
        updateSettings { it.copy(widgetAuraStyle = style) }
        playCardScrollIfEnabled()
    }

    fun setWidgetUseProfileBanner(useBanner: Boolean) {
        updateSettings { it.copy(widgetUseProfileBanner = useBanner) }
    }

    fun syncWidgetBenchmarkNow() {
        refreshWidgetBenchmark(force = true, notifyUser = true)
    }

    fun pinHomeWidget() {
        val appContext = getApplication<Application>().applicationContext
        val manager = android.appwidget.AppWidgetManager.getInstance(appContext)
        val provider = android.content.ComponentName(
            appContext,
            com.example.widget.MyExpWidgetProvider::class.java
        )
        val supported = android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.O &&
            manager.isRequestPinAppWidgetSupported
        if (supported && android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.O) {
            val callbackIntent = android.content.Intent(appContext, com.example.MainActivity::class.java)
            val successCallback = android.app.PendingIntent.getActivity(
                appContext,
                950,
                callbackIntent,
                android.app.PendingIntent.FLAG_UPDATE_CURRENT or android.app.PendingIntent.FLAG_IMMUTABLE
            )
            val requested = runCatching {
                manager.requestPinAppWidget(provider, null, successCallback)
            }.getOrDefault(false)
            if (requested) {
                com.example.widget.MyExpWidgetProvider.requestUpdate(appContext)
                playSwipeToFavoriteIfEnabled()
                showToast(
                    getLocalizedString(
                        R.string.toast_widget_pinned,
                        R.string.toast_widget_pinned_hi
                    )
                )
                return
            }
        }
        showToast(
            getLocalizedString(
                R.string.toast_widget_manual_hint,
                R.string.toast_widget_manual_hint_hi
            )
        )
    }

    private fun refreshWidgetBenchmark(force: Boolean, notifyUser: Boolean = false) {
        if (_uiState.value.isSyncingWidgetBenchmark) return
        val appContext = getApplication<Application>().applicationContext
        val syncedCategories = buildSyncedCategories(_uiState.value)
        viewModelScope.launch {
            if (notifyUser) {
                _uiState.update { it.copy(isSyncingWidgetBenchmark = true) }
            }
            val updated = com.example.widget.InternetTasteBenchmarkService.syncIfStaleOrForced(
                context = appContext,
                categories = syncedCategories,
                forceRefresh = force
            )
            _uiState.update {
                it.copy(
                    widgetBenchmark = updated,
                    isSyncingWidgetBenchmark = false
                )
            }
            com.example.widget.MyExpWidgetProvider.requestUpdate(appContext)
            if (notifyUser) {
                playCardScrollIfEnabled()
                showToast(
                    getLocalizedString(
                        R.string.toast_widget_synced,
                        R.string.toast_widget_synced_hi
                    )
                )
            }
        }
    }

    fun selectProfileBanner(cardId: String, imagePath: String) {
        _uiState.update { state ->
            state.copy(
                userProfile = state.userProfile.copy(
                    bannerCardId = cardId,
                    bannerImagePath = imagePath
                )
            )
        }
        playCardScrollIfEnabled()
        persistCurrentState()
    }

    fun clearProfileBanner() {
        _uiState.update { state ->
            state.copy(
                userProfile = state.userProfile.copy(
                    bannerCardId = null,
                    bannerImagePath = null
                )
            )
        }
        persistCurrentState()
        pruneUnusedFiles()
    }

    fun saveAndShareProfileCard(
        isLightTheme: Boolean,
        accentColorInt: Int,
        onShareUriReady: (Uri) -> Unit
    ) {
        val snapshot = _uiState.value
        if (snapshot.isSavingProfileCard) return

        val resolvedBannerOption = snapshot.userProfile.bannerCardId?.let { id ->
            snapshot.favoriteBannerOptions.firstOrNull { it.card.id == id }
        }
        val resolvedBannerPath = resolvedBannerOption?.imagePath ?: snapshot.userProfile.bannerImagePath
        val resolvedBannerIsSecret = resolvedBannerOption?.card?.sourceResultId == SecretCards.RAGHAV_CARD_ID
        val syncedCategories = snapshot.categories.toMutableMap().apply {
            this[snapshot.activeCategory] = CategoryCollection(
                favorites = snapshot.favorites,
                watching = snapshot.watching,
                favoritesCenterIndex = snapshot.favoritesCenterIndex,
                watchingCenterIndex = snapshot.watchingCenterIndex
            )
        }
        val dominantCat = com.example.widget.TasteAuraCalculator.calculate(
            categories = syncedCategories,
            userProfile = snapshot.userProfile,
            language = snapshot.settings.language,
            auraStyle = snapshot.settings.widgetAuraStyle,
            benchmark = snapshot.widgetBenchmark
        ).dominantCategory

        _uiState.update { it.copy(isSavingProfileCard = true) }
        persistCurrentState()

        viewModelScope.launch {
            val result = ProfileCardExporter.saveAndPrepareShare(
                context = getApplication<Application>().applicationContext,
                profile = snapshot.userProfile,
                bannerPath = resolvedBannerPath,
                totalCards = snapshot.totalSavedCardsCount,
                isLightTheme = isLightTheme,
                accentColorInt = accentColorInt,
                isSecretBanner = resolvedBannerIsSecret,
                dominantCategory = dominantCat
            )
            _uiState.update { it.copy(isSavingProfileCard = false) }
            if (result != null) {
                playSwipeToFavoriteIfEnabled()
                showToast(
                    getLocalizedString(
                        R.string.toast_profile_card_saved,
                        R.string.toast_profile_card_saved_hi
                    )
                )
                onShareUriReady(result.shareUri)
            } else {
                showToast(
                    getLocalizedString(
                        R.string.toast_profile_card_save_failed,
                        R.string.toast_profile_card_save_failed_hi
                    )
                )
            }
        }
    }

    fun openRegisterDialog() {
        _uiState.update { state ->
            state.copy(
                isRegisterDialogOpen = true,
                isProfileCardOpen = false,
                isCategoryMenuOpen = false,
                pendingRegisterAvatarPath = state.userProfile.avatarPath,
                isProcessingRegisterAvatar = false
            )
        }
    }

    fun dismissRegisterDialog() {
        var didUpdatePromptFlag = false
        _uiState.update { state ->
            val updatedProfile = if (!state.userProfile.hasPromptedRegister) {
                didUpdatePromptFlag = true
                state.userProfile.copy(hasPromptedRegister = true)
            } else {
                state.userProfile
            }
            state.copy(
                userProfile = updatedProfile,
                isRegisterDialogOpen = false,
                pendingRegisterAvatarPath = updatedProfile.avatarPath,
                isProcessingRegisterAvatar = false
            )
        }
        if (didUpdatePromptFlag) {
            persistCurrentState()
        }
        pruneUnusedFiles()
    }

    fun pickRegisterAvatarPhoto(uri: Uri) {
        viewModelScope.launch {
            _uiState.update { it.copy(isProcessingRegisterAvatar = true) }
            val savedPath = repository.saveSquareAvatarImage(uri)
            _uiState.update { state ->
                state.copy(
                    pendingRegisterAvatarPath = savedPath ?: state.pendingRegisterAvatarPath,
                    isProcessingRegisterAvatar = false
                )
            }
            if (savedPath != null) {
                playCardScrollIfEnabled()
            }
        }
    }

    fun clearPendingRegisterAvatar() {
        _uiState.update { it.copy(pendingRegisterAvatarPath = null) }
    }

    fun completeRegistration(firstName: String, lastName: String) {
        val cleanFirst = firstName.trim()
        val cleanLast = lastName.trim()
        if (cleanFirst.isEmpty() || cleanLast.isEmpty()) return

        _uiState.update { state ->
            val newProfile = UserProfile(
                firstName = cleanFirst,
                lastName = cleanLast,
                avatarPath = state.pendingRegisterAvatarPath,
                bannerCardId = state.userProfile.bannerCardId,
                bannerImagePath = state.userProfile.bannerImagePath,
                isRegistered = true,
                hasPromptedRegister = true
            )
            state.copy(
                userProfile = newProfile,
                isRegisterDialogOpen = false,
                pendingRegisterAvatarPath = newProfile.avatarPath,
                isProcessingRegisterAvatar = false
            )
        }
        playSwipeToFavoriteIfEnabled()
        showToast(getLocalizedString(R.string.toast_profile_saved, R.string.toast_profile_saved_hi))
        persistCurrentState()
        pruneUnusedFiles()
    }

    fun openSearch() {
        searchJob?.cancel()
        var shouldLoadTrending = false
        var shouldRetryQuery = false
        var retryQuery = ""
        var targetCategory = MediaCategory.ANIME
        _uiState.update { state ->
            val categoryChanged = state.searchCategory != state.activeCategory
            val nextQuery = if (categoryChanged) "" else state.searchQuery
            val nextResultsState = if (categoryChanged) SearchResultsState.Idle else state.searchResultsState
            targetCategory = state.activeCategory
            val trimmedNextQuery = nextQuery.trim()
            shouldLoadTrending = trimmedNextQuery.isEmpty() &&
                (categoryChanged ||
                    nextResultsState is SearchResultsState.Idle ||
                    nextResultsState is SearchResultsState.Error ||
                    nextResultsState is SearchResultsState.Empty ||
                    nextResultsState is SearchResultsState.Loading ||
                    (nextResultsState is SearchResultsState.Success && !nextResultsState.isTrending))
            shouldRetryQuery = trimmedNextQuery.isNotEmpty() &&
                (nextResultsState is SearchResultsState.Loading ||
                    nextResultsState is SearchResultsState.Error ||
                    nextResultsState is SearchResultsState.Idle)
            retryQuery = trimmedNextQuery
            state.copy(
                isSearchOpen = true,
                isCategoryMenuOpen = false,
                searchCategory = state.activeCategory,
                searchQuery = nextQuery,
                searchResultsState = nextResultsState
            ).withRecomputedAddedIds()
        }
        if (shouldLoadTrending) {
            loadTrendingPosters(targetCategory)
        } else if (shouldRetryQuery) {
            triggerSearch(query = retryQuery, category = targetCategory, debounceMs = 0L)
        }
    }

    fun closeSearch() {
        searchJob?.cancel()
        variantsJob?.cancel()
        _uiState.update {
            it.copy(
                isSearchOpen = false,
                selectedVariantTarget = null,
                posterVariants = emptyList(),
                selectedPosterVariantUrl = "",
                isLoadingPosterVariants = false
            )
        }
    }

    fun setSearchCategory(category: MediaCategory) {
        variantsJob?.cancel()
        _uiState.update {
            it.copy(
                searchCategory = category,
                selectedVariantTarget = null,
                posterVariants = emptyList(),
                selectedPosterVariantUrl = "",
                isLoadingPosterVariants = false
            ).withRecomputedAddedIds()
        }
        val query = _uiState.value.searchQuery
        if (query.isNotBlank()) {
            triggerSearch(query = query, category = category, debounceMs = 0L)
        } else {
            loadTrendingPosters(category)
        }
    }

    fun onSearchQueryChange(query: String) {
        _uiState.update { it.copy(searchQuery = query) }
        val trimmed = query.trim()
        if (trimmed.isEmpty()) {
            loadTrendingPosters(_uiState.value.searchCategory)
            return
        }
        val debounceMs = if (trimmed.equals(SecretCards.RAGHAV_TRIGGER, ignoreCase = true)) 0L else 260L
        triggerSearch(query = trimmed, category = _uiState.value.searchCategory, debounceMs = debounceMs)
    }

    fun submitSearch() {
        val state = _uiState.value
        val trimmed = state.searchQuery.trim()
        if (trimmed.isEmpty()) {
            loadTrendingPosters(state.searchCategory)
            return
        }
        triggerSearch(query = trimmed, category = state.searchCategory, debounceMs = 0L)
    }

    private fun loadTrendingPosters(category: MediaCategory) {
        searchJob?.cancel()
        _uiState.update {
            it.copy(
                searchResultsState = SearchResultsState.Loading,
                addedSearchIds = emptySet()
            )
        }
        searchJob = viewModelScope.launch {
            val result = searchService.fetchTrendingPosters(category = category)
            _uiState.update { current ->
                if (current.searchQuery.isNotBlank() || current.searchCategory != category) {
                    return@update current
                }
                result.fold(
                    onSuccess = { items ->
                        current.copy(
                            searchResultsState = if (items.isEmpty()) {
                                SearchResultsState.Empty
                            } else {
                                SearchResultsState.Success(items = items, isTrending = true)
                            }
                        ).withRecomputedAddedIds()
                    },
                    onFailure = {
                        current.copy(
                            searchResultsState = SearchResultsState.Error,
                            addedSearchIds = emptySet()
                        )
                    }
                )
            }
        }
    }

    private fun triggerSearch(query: String, category: MediaCategory, debounceMs: Long) {
        searchJob?.cancel()
        searchJob = viewModelScope.launch {
            if (debounceMs > 0L) {
                delay(debounceMs)
            }
            _uiState.update {
                it.copy(
                    searchResultsState = SearchResultsState.Loading,
                    addedSearchIds = emptySet()
                )
            }
            val result = searchService.searchPosters(query = query, category = category)
            _uiState.update { current ->
                if (current.searchQuery.trim() != query || current.searchCategory != category) {
                    return@update current
                }
                result.fold(
                    onSuccess = { items ->
                        current.copy(
                            searchResultsState = if (items.isEmpty()) {
                                SearchResultsState.Empty
                            } else {
                                SearchResultsState.Success(items = items, isTrending = false)
                            }
                        ).withRecomputedAddedIds()
                    },
                    onFailure = {
                        current.copy(
                            searchResultsState = SearchResultsState.Error,
                            addedSearchIds = emptySet()
                        )
                    }
                )
            }
        }
    }

    fun openPosterVariants(result: PosterSearchResult) {
        variantsJob?.cancel()
        if (result.id == SecretCards.RAGHAV_CARD_ID || result.posterUrl == SecretCards.RAGHAV_POSTER_URI) {
            val secretVariant = PosterVariant(
                id = SecretCards.RAGHAV_CARD_ID,
                label = SecretCards.RAGHAV_TITLE,
                posterUrl = SecretCards.RAGHAV_POSTER_URI
            )
            _uiState.update {
                it.copy(
                    selectedVariantTarget = result,
                    posterVariants = listOf(secretVariant),
                    selectedPosterVariantUrl = SecretCards.RAGHAV_POSTER_URI,
                    isLoadingPosterVariants = false
                )
            }
            return
        }
        val initialVariant = PosterVariant(
            id = "default",
            label = "Default",
            posterUrl = result.posterUrl
        )
        _uiState.update {
            it.copy(
                selectedVariantTarget = result,
                posterVariants = listOf(initialVariant),
                selectedPosterVariantUrl = result.posterUrl,
                isLoadingPosterVariants = true
            )
        }
        variantsJob = viewModelScope.launch {
            val loaded = searchService.fetchPosterVariants(result) { partial ->
                _uiState.update { state ->
                    if (state.selectedVariantTarget?.id != result.id) {
                        return@update state
                    }
                    val merged = if (partial.isEmpty()) listOf(initialVariant) else partial
                    val preservedSelection = state.selectedPosterVariantUrl
                        .takeIf { url -> merged.any { it.posterUrl == url } }
                        ?: merged.first().posterUrl
                    state.copy(
                        posterVariants = merged,
                        selectedPosterVariantUrl = preservedSelection
                    )
                }
            }
            _uiState.update { state ->
                if (state.selectedVariantTarget?.id != result.id) {
                    return@update state
                }
                val finalVariants = if (loaded.isEmpty()) listOf(initialVariant) else loaded
                val preservedSelection = state.selectedPosterVariantUrl
                    .takeIf { url -> finalVariants.any { it.posterUrl == url } }
                    ?: finalVariants.first().posterUrl
                state.copy(
                    posterVariants = finalVariants,
                    selectedPosterVariantUrl = preservedSelection,
                    isLoadingPosterVariants = false
                )
            }
        }
    }

    fun selectPosterVariant(posterUrl: String) {
        _uiState.update { state ->
            if (state.selectedVariantTarget == null) return@update state
            state.copy(selectedPosterVariantUrl = posterUrl)
        }
    }

    fun closePosterVariants() {
        variantsJob?.cancel()
        _uiState.update {
            it.copy(
                selectedVariantTarget = null,
                posterVariants = emptyList(),
                selectedPosterVariantUrl = "",
                isLoadingPosterVariants = false
            )
        }
    }

    fun addSelectedPosterVariant() {
        val state = _uiState.value
        val target = state.selectedVariantTarget ?: return
        val chosenUrl = state.selectedPosterVariantUrl.ifBlank { target.posterUrl }
        addSearchPosterToWatching(target.copy(posterUrl = chosenUrl))
    }

    private var activeNewsSourceId: String? = null
    private var activeNewsYear: String? = null

    fun openNewsForSearchResult(result: PosterSearchResult) {
        if (result.id == SecretCards.RAGHAV_CARD_ID || result.posterUrl == SecretCards.RAGHAV_POSTER_URI) return
        val yearMatch = Regex("\\b(19|20)\\d{2}\\b").find(result.subtitle)?.value
        startNewsFetch(
            title = result.title,
            category = result.category,
            sourceResultId = result.id,
            releaseYear = yearMatch,
            posterUrl = result.posterUrl
        )
    }

    fun openNewsForCard(card: PosterCard) {
        if (card.isPlaceholder || card.sourceResultId == SecretCards.RAGHAV_CARD_ID) return
        val cleanTitle = card.title.trim()
        if (cleanTitle.isEmpty()) return
        val activeCat = _uiState.value.activeCategory
        val posterPath = card.frontPath ?: card.backPath
        startNewsFetch(
            title = cleanTitle,
            category = activeCat,
            sourceResultId = card.sourceResultId,
            releaseYear = card.releaseYear.takeIf { it.isNotBlank() },
            posterUrl = posterPath
        )
    }

    fun retryNews() {
        val state = _uiState.value
        if (!state.isNewsSheetOpen || state.newsTargetTitle.isBlank()) return
        startNewsFetch(
            title = state.newsTargetTitle,
            category = state.newsTargetCategory,
            sourceResultId = activeNewsSourceId,
            releaseYear = activeNewsYear,
            posterUrl = state.newsTargetPosterUrl
        )
    }

    fun closeNewsSheet() {
        newsJob?.cancel()
        _uiState.update {
            it.copy(
                isNewsSheetOpen = false,
                mediaNewsState = MediaNewsState.Idle
            )
        }
    }

    private fun startNewsFetch(
        title: String,
        category: MediaCategory,
        sourceResultId: String?,
        releaseYear: String?,
        posterUrl: String?
    ) {
        newsJob?.cancel()
        activeNewsSourceId = sourceResultId
        activeNewsYear = releaseYear
        _uiState.update {
            it.copy(
                isNewsSheetOpen = true,
                newsTargetTitle = title,
                newsTargetCategory = category,
                newsTargetPosterUrl = posterUrl,
                mediaNewsState = MediaNewsState.Loading
            )
        }
        newsJob = viewModelScope.launch {
            val result = newsService.fetchMediaNews(
                title = title,
                category = category,
                sourceResultId = sourceResultId,
                releaseYear = releaseYear,
                posterUrl = posterUrl
            )
            _uiState.update { current ->
                if (!current.isNewsSheetOpen ||
                    current.newsTargetTitle != title ||
                    current.newsTargetCategory != category
                ) {
                    return@update current
                }
                result.fold(
                    onSuccess = { info ->
                        current.copy(mediaNewsState = MediaNewsState.Success(info))
                    },
                    onFailure = {
                        current.copy(mediaNewsState = MediaNewsState.Error)
                    }
                )
            }
        }
    }

    fun addSearchPosterToWatching(result: PosterSearchResult) {
        val current = _uiState.value
        if (result.category != current.activeCategory) return
        if (result.id in current.addingSearchIds) return
        val activeCollection = current.collectionFor(current.activeCategory)
        if (result.id in current.addedSearchIds || isResultAlreadyInCollection(result, activeCollection)) {
            _uiState.update { it.withRecomputedAddedIds() }
            showToast(
                getLocalizedString(
                    R.string.toast_card_already_exists,
                    R.string.toast_card_already_exists_hi
                )
            )
            return
        }
        playSwipeToExperienceIfEnabled()

        _uiState.update { it.copy(addingSearchIds = it.addingSearchIds + result.id) }
        viewModelScope.launch {
            val savedPath = if (result.posterUrl == SecretCards.RAGHAV_POSTER_URI) {
                repository.saveRawResourceSnapshot(R.raw.secret_raghav_card, "secret_card")
            } else {
                repository.saveResizedImageFromUrl(
                    imageUrl = result.posterUrl,
                    prefix = "card",
                    squareCrop = result.category == MediaCategory.MUSIC
                )
            }
            if (savedPath == null) {
                _uiState.update { it.copy(addingSearchIds = it.addingSearchIds - result.id) }
                showToast(
                    getLocalizedString(
                        R.string.toast_poster_download_failed,
                        R.string.toast_poster_download_failed_hi
                    )
                )
                return@launch
            }

            val newCard = PosterCard(
                title = result.title,
                frontPath = savedPath,
                isPlaceholder = false,
                sourceResultId = result.id,
                releaseYear = extractReleaseYear(result.subtitle),
                oneLineNote = if (result.category == MediaCategory.MUSIC) {
                    sanitizeOneLineNote(result.subtitle)
                } else {
                    ""
                }
            )
            var skippedAsDuplicate = false
            _uiState.update { state ->
                val targetCategory = state.activeCategory
                if (result.category != targetCategory) {
                    return@update state.copy(addingSearchIds = state.addingSearchIds - result.id)
                }
                val syncedCategories = state.categories.toMutableMap().apply {
                    this[state.activeCategory] = CategoryCollection(
                        favorites = state.favorites,
                        watching = state.watching,
                        favoritesCenterIndex = state.favoritesCenterIndex,
                        watchingCenterIndex = state.watchingCenterIndex
                    )
                }
                val targetCol = syncedCategories[targetCategory] ?: CategoryCollection()
                if (isResultAlreadyInCollection(result, targetCol)) {
                    skippedAsDuplicate = true
                    return@update state.copy(
                        addingSearchIds = state.addingSearchIds - result.id
                    ).withRecomputedAddedIds()
                }
                val updatedWatching = targetCol.watching + newCard
                val updatedCol = targetCol.copy(
                    watching = updatedWatching,
                    watchingCenterIndex = updatedWatching.lastIndex
                )
                syncedCategories[targetCategory] = updatedCol

                val nextActiveCol = syncedCategories[targetCategory] ?: updatedCol
                val clearVariants = state.selectedVariantTarget?.id == result.id
                state.copy(
                    activeCategory = targetCategory,
                    categories = syncedCategories,
                    favorites = nextActiveCol.favorites,
                    watching = nextActiveCol.watching,
                    favoritesCenterIndex = nextActiveCol.favoritesCenterIndex,
                    watchingCenterIndex = nextActiveCol.watchingCenterIndex,
                    isFavoritesCenterFlipped = false,
                    isWatchingCenterFlipped = false,
                    packedCategories = state.packedCategories - targetCategory,
                    addingSearchIds = state.addingSearchIds - result.id,
                    selectedVariantTarget = if (clearVariants) null else state.selectedVariantTarget,
                    posterVariants = if (clearVariants) emptyList() else state.posterVariants,
                    selectedPosterVariantUrl = if (clearVariants) "" else state.selectedPosterVariantUrl,
                    isLoadingPosterVariants = if (clearVariants) false else state.isLoadingPosterVariants
                ).withRecomputedAddedIds()
            }
            if (skippedAsDuplicate) {
                pruneUnusedFiles()
                showToast(
                    getLocalizedString(
                        R.string.toast_card_already_exists,
                        R.string.toast_card_already_exists_hi
                    )
                )
                return@launch
            }
            persistCurrentState()
            pruneUnusedFiles()
            showToast(
                getLocalizedString(
                    R.string.toast_added_to_watching,
                    R.string.toast_added_to_watching_hi
                )
            )
        }
    }

    fun setLanguage(language: AppLanguage) {
        updateSettings { it.copy(language = language) }
    }

    fun setThemeMode(themeMode: AppThemeMode) {
        updateSettings { it.copy(themeMode = themeMode) }
    }

    fun setAutoRotate(enabled: Boolean) {
        updateSettings { it.copy(favoritesAutoRotate = enabled) }
    }

    fun setRotationSpeed(speed: RotationSpeed) {
        updateSettings { it.copy(rotationSpeed = speed) }
    }

    fun setSideCardsBlur(enabled: Boolean) {
        updateSettings { it.copy(sideCardsBlur = enabled) }
    }

    fun setGlowRotation(enabled: Boolean) {
        updateSettings { it.copy(glowRotation = enabled) }
    }

    fun setSoundEffects(enabled: Boolean) {
        updateSettings { it.copy(soundEffects = enabled) }
        if (enabled) {
            soundPlayer.playCardScroll()
        }
    }

    fun setWatchingCardSize(size: WatchingCardSize) {
        updateSettings { it.copy(watchingCardSize = size) }
    }

    fun setPackOnEveryOpen(enabled: Boolean) {
        updateSettings { it.copy(packOnEveryOpen = enabled) }
    }

    fun setDailyPackFrequency(frequency: DailyPackFrequency) {
        updateSettings { it.copy(dailyPackFrequency = frequency) }
    }

    fun setMusicNotificationCapture(enabled: Boolean) {
        updateSettings { it.copy(musicNotificationCapture = enabled) }
        if (enabled) {
            val appContext = getApplication<Application>().applicationContext
            if (MusicPlaybackMonitor.isNotificationListenerEnabled(appContext)) {
                MusicPlaybackMonitor.requestListenerRebindIfNeeded(appContext)
                MusicPlaybackMonitor.syncFromActiveMediaSessions(appContext)?.let { track ->
                    handleCapturedMusicTrack(track)
                    return
                }
            }
            MusicPlaybackMonitor.nowPlaying.value?.let { current ->
                handleCapturedMusicTrack(current)
            }
        }
    }

    fun openSectionBox(category: MediaCategory) {
        var didOpen = false
        _uiState.update { state ->
            if (category !in state.packedCategories) return@update state
            didOpen = true
            state.copy(
                packedCategories = state.packedCategories - category,
                isFavoritesCenterFlipped = false,
                isWatchingCenterFlipped = false
            )
        }
        if (didOpen) {
            playShuffleIfEnabled()
            persistCurrentState()
        }
    }

    fun openAllBoxes() {
        var didOpen = false
        _uiState.update { state ->
            if (state.packedCategories.isEmpty()) return@update state
            didOpen = true
            state.copy(
                packedCategories = emptySet(),
                isFavoritesCenterFlipped = false,
                isWatchingCenterFlipped = false
            )
        }
        if (didOpen) {
            playShuffleIfEnabled()
            persistCurrentState()
        }
    }

    fun openExportVaultDialog() {
        pendingExportPassword = ""
        _uiState.update {
            it.copy(
                backupVaultDialogMode = BackupVaultDialogMode.EXPORT,
                backupWrongPassword = false,
                isProcessingBackup = false
            )
        }
    }

    fun prepareExportVaultAndLaunch(password: String, onLaunchPicker: () -> Unit) {
        pendingExportPassword = password.trim()
        _uiState.update { it.copy(isProcessingBackup = true) }
        onLaunchPicker()
    }

    fun cancelBackupPickerLaunch() {
        pendingExportPassword = ""
        _uiState.update { it.copy(isProcessingBackup = false) }
    }

    fun setBackupImportMode(mode: BackupImportMode) {
        _uiState.update { it.copy(backupImportMode = mode) }
    }

    fun clearBackupWrongPassword() {
        _uiState.update { state ->
            if (state.backupWrongPassword) state.copy(backupWrongPassword = false) else state
        }
    }

    fun dismissBackupVaultDialog() {
        pendingExportPassword = ""
        _uiState.update {
            it.copy(
                backupVaultDialogMode = null,
                pendingImportUriString = null,
                pendingImportSizeBytes = 0L,
                backupWrongPassword = false,
                isProcessingBackup = false
            )
        }
    }

    fun onBackupFileSelectedForImport(sourceUri: Uri) {
        viewModelScope.launch {
            _uiState.update { it.copy(isProcessingBackup = true) }
            val inspection = repository.inspectBackupFile(sourceUri)
            if (inspection.envelopeType == BackupEnvelopeType.INVALID) {
                _uiState.update { it.copy(isProcessingBackup = false) }
                showToast(getLocalizedString(R.string.toast_import_failed, R.string.toast_import_failed_hi))
                return@launch
            }
            _uiState.update {
                it.copy(
                    backupVaultDialogMode = BackupVaultDialogMode.IMPORT,
                    pendingImportUriString = sourceUri.toString(),
                    pendingImportEnvelopeType = inspection.envelopeType,
                    pendingImportSizeBytes = inspection.sizeBytes,
                    backupImportMode = BackupImportMode.MERGE,
                    backupWrongPassword = false,
                    isProcessingBackup = false
                )
            }
        }
    }

    fun exportCardsBackup(destinationUri: Uri, customPassword: String = pendingExportPassword) {
        viewModelScope.launch {
            _uiState.update { it.copy(isProcessingBackup = true) }
            val state = _uiState.value
            val count = repository.exportBackup(
                destinationUri = destinationUri,
                favorites = state.favorites,
                watching = state.watching,
                settings = state.settings,
                activeCategory = state.activeCategory,
                categories = buildSyncedCategories(state),
                userProfile = state.userProfile,
                customPassword = customPassword,
                encryptVault = true
            )
            pendingExportPassword = ""
            _uiState.update {
                it.copy(
                    backupVaultDialogMode = null,
                    isProcessingBackup = false,
                    isSettingsOpen = if (count >= 0) false else it.isSettingsOpen
                )
            }
            if (count >= 0) {
                showToast(
                    getLocalizedFormattedString(
                        R.string.toast_export_success,
                        R.string.toast_export_success_hi,
                        count
                    )
                )
            } else {
                showToast(getLocalizedString(R.string.toast_export_failed, R.string.toast_export_failed_hi))
            }
        }
    }

    fun confirmImportBackupVault(password: String) {
        val uriString = _uiState.value.pendingImportUriString ?: return
        val mode = _uiState.value.backupImportMode
        importCardsBackupInternal(
            sourceUri = Uri.parse(uriString),
            password = password,
            mode = mode,
            fromDialog = true
        )
    }

    fun importCardsBackup(sourceUri: Uri) {
        importCardsBackupInternal(
            sourceUri = sourceUri,
            password = "",
            mode = BackupImportMode.REPLACE,
            fromDialog = false
        )
    }

    private fun importCardsBackupInternal(
        sourceUri: Uri,
        password: String,
        mode: BackupImportMode,
        fromDialog: Boolean
    ) {
        viewModelScope.launch {
            _uiState.update { it.copy(isProcessingBackup = true, backupWrongPassword = false) }
            when (val outcome = repository.importBackupWithOutcome(sourceUri, password)) {
                is PosterRepository.BackupImportOutcome.WrongPassword -> {
                    _uiState.update {
                        it.copy(
                            isProcessingBackup = false,
                            backupWrongPassword = true
                        )
                    }
                    if (!fromDialog) {
                        showToast(
                            getLocalizedString(
                                R.string.toast_import_wrong_password,
                                R.string.toast_import_wrong_password_hi
                            )
                        )
                    }
                }

                is PosterRepository.BackupImportOutcome.InvalidFile -> {
                    _uiState.update {
                        it.copy(
                            backupVaultDialogMode = null,
                            pendingImportUriString = null,
                            pendingImportSizeBytes = 0L,
                            backupWrongPassword = false,
                            isProcessingBackup = false
                        )
                    }
                    showToast(getLocalizedString(R.string.toast_import_failed, R.string.toast_import_failed_hi))
                }

                is PosterRepository.BackupImportOutcome.Success -> {
                    val imported = outcome.backup
                    var totalRestoredOrAdded = 0
                    var newlyAddedInMerge = 0
                    _uiState.update { state ->
                        val currentSynced = buildSyncedCategories(state)
                        val incomingCategories = imported.categories ?: mapOf(
                            state.activeCategory to CategoryCollection(
                                favorites = imported.favorites,
                                watching = imported.watching
                            )
                        )

                        val nextCategories: Map<MediaCategory, CategoryCollection>
                        val packedAfterImport: Set<MediaCategory>
                        if (mode == BackupImportMode.MERGE) {
                            val mergedMap = linkedMapOf<MediaCategory, CategoryCollection>()
                            MediaCategory.entries.forEach { cat ->
                                val existingCol = currentSynced[cat] ?: CategoryCollection()
                                val incomingCol = incomingCategories[cat] ?: CategoryCollection()
                                val existingFavsReal = existingCol.favorites.filter { !it.isPlaceholder }
                                val existingWatchReal = existingCol.watching.filter { isRealCardForBackupMerge(it) }
                                val addedFavs = filterNonDuplicateCards(existingFavsReal, incomingCol.favorites)
                                val addedWatch = filterNonDuplicateCards(
                                    existingWatchReal + existingFavsReal,
                                    incomingCol.watching.filter { isRealCardForBackupMerge(it) }
                                )
                                newlyAddedInMerge += addedFavs.size + addedWatch.size
                                val combinedFavs = existingFavsReal + addedFavs
                                val combinedWatch = existingCol.watching + addedWatch
                                mergedMap[cat] = CategoryCollection(
                                    favorites = combinedFavs,
                                    watching = combinedWatch,
                                    favoritesCenterIndex = existingCol.favoritesCenterIndex.coerceIn(
                                        0,
                                        (combinedFavs.size - 1).coerceAtLeast(0)
                                    ),
                                    watchingCenterIndex = existingCol.watchingCenterIndex.coerceIn(
                                        0,
                                        (combinedWatch.size - 1).coerceAtLeast(0)
                                    )
                                )
                            }
                            nextCategories = mergedMap
                            packedAfterImport = MediaCategory.entries.filterTo(LinkedHashSet()) { cat ->
                                val incomingCol = incomingCategories[cat] ?: CategoryCollection()
                                collectionHasRealCards(incomingCol) || cat in state.packedCategories
                            }
                            totalRestoredOrAdded = newlyAddedInMerge
                        } else {
                            nextCategories = MediaCategory.entries.associateWith { cat ->
                                incomingCategories[cat] ?: CategoryCollection()
                            }
                            totalRestoredOrAdded = nextCategories.values.sumOf { col ->
                                col.favorites.count { !it.isPlaceholder } +
                                    col.watching.count { isRealCardForBackupMerge(it) }
                            }
                            packedAfterImport = MediaCategory.entries.filterTo(LinkedHashSet()) { cat ->
                                collectionHasRealCards(nextCategories[cat] ?: CategoryCollection())
                            }
                        }

                        val nextActiveCategory = if (
                            state.activeCategory in packedAfterImport || packedAfterImport.isEmpty()
                        ) {
                            state.activeCategory
                        } else {
                            packedAfterImport.first()
                        }
                        val activeCol = nextCategories[nextActiveCategory] ?: CategoryCollection()
                        val mergedProfile = reconcileRestoredProfile(
                            current = state.userProfile,
                            imported = imported.userProfile,
                            allCategories = nextCategories,
                            mode = mode
                        )
                        val nextSettings = if (mode == BackupImportMode.REPLACE && imported.settings != null) {
                            imported.settings
                        } else {
                            state.settings
                        }

                        state.copy(
                            activeCategory = nextActiveCategory,
                            categories = nextCategories,
                            favorites = activeCol.favorites,
                            watching = activeCol.watching,
                            favoritesCenterIndex = activeCol.favoritesCenterIndex,
                            watchingCenterIndex = activeCol.watchingCenterIndex,
                            isFavoritesCenterFlipped = false,
                            isWatchingCenterFlipped = false,
                            packedCategories = packedAfterImport,
                            packReason = if (packedAfterImport.isNotEmpty()) PackReason.IMPORTED else state.packReason,
                            userProfile = mergedProfile,
                            settings = nextSettings,
                            editingBackCard = null,
                            isSettingsOpen = false,
                            backupVaultDialogMode = null,
                            pendingImportUriString = null,
                            pendingImportSizeBytes = 0L,
                            backupWrongPassword = false,
                            isProcessingBackup = false
                        ).withRecomputedAddedIds()
                    }
                    playShuffleIfEnabled()
                    persistCurrentState()
                    pruneUnusedFiles()
                    com.example.widget.MyExpWidgetProvider.requestUpdate(getApplication())

                    if (mode == BackupImportMode.MERGE && totalRestoredOrAdded == 0) {
                        showToast(
                            getLocalizedString(
                                R.string.toast_import_merged_zero,
                                R.string.toast_import_merged_zero_hi
                            )
                        )
                    } else {
                        showToast(
                            getLocalizedFormattedString(
                                R.string.toast_import_success,
                                R.string.toast_import_success_hi,
                                totalRestoredOrAdded
                            )
                        )
                    }
                }
            }
        }
    }

    private fun isRealCardForBackupMerge(card: PosterCard): Boolean {
        return !card.isPlaceholder && (
            !card.frontPath.isNullOrBlank() ||
                !card.backPath.isNullOrBlank() ||
                card.title.isNotBlank() ||
                !card.sourceResultId.isNullOrBlank()
            )
    }

    private fun filterNonDuplicateCards(
        existingCards: List<PosterCard>,
        incomingCards: List<PosterCard>
    ): List<PosterCard> {
        val seenIds = existingCards.mapTo(HashSet()) { it.id }
        val seenResultIds = existingCards.mapNotNullTo(HashSet()) { it.sourceResultId?.takeIf(String::isNotBlank) }
        val seenTitleYears = existingCards.mapNotNullTo(HashSet()) { card ->
            val norm = normalizeDuplicateTitle(card.title)
            if (norm.isBlank()) null else "$norm|${card.releaseYear.trim()}"
        }
        val accepted = ArrayList<PosterCard>()
        incomingCards.forEach { candidate ->
            if (!isRealCardForBackupMerge(candidate)) return@forEach
            val resId = candidate.sourceResultId?.takeIf(String::isNotBlank)
            val normTitle = normalizeDuplicateTitle(candidate.title)
            val titleKey = if (normTitle.isBlank()) null else "$normTitle|${candidate.releaseYear.trim()}"
            val isDuplicate = candidate.id in seenIds ||
                (resId != null && resId in seenResultIds) ||
                (titleKey != null && titleKey in seenTitleYears)
            if (!isDuplicate) {
                seenIds.add(candidate.id)
                if (resId != null) seenResultIds.add(resId)
                if (titleKey != null) seenTitleYears.add(titleKey)
                accepted.add(candidate)
            }
        }
        return accepted
    }

    private fun reconcileRestoredProfile(
        current: UserProfile,
        imported: UserProfile?,
        allCategories: Map<MediaCategory, CategoryCollection>,
        mode: BackupImportMode
    ): UserProfile {
        val base = when {
            imported == null -> current
            mode == BackupImportMode.REPLACE -> imported
            else -> UserProfile(
                firstName = current.firstName.ifBlank { imported.firstName },
                lastName = current.lastName.ifBlank { imported.lastName },
                avatarPath = current.avatarPath?.takeIf { java.io.File(it).exists() }
                    ?: imported.avatarPath?.takeIf { java.io.File(it).exists() },
                bannerCardId = current.bannerCardId ?: imported.bannerCardId,
                bannerImagePath = current.bannerImagePath?.takeIf { java.io.File(it).exists() }
                    ?: imported.bannerImagePath?.takeIf { java.io.File(it).exists() },
                isRegistered = current.isRegistered || imported.isRegistered,
                hasPromptedRegister = current.hasPromptedRegister || imported.hasPromptedRegister
            )
        }
        val matchedBannerCard = base.bannerCardId?.let { id ->
            allCategories.values.asSequence()
                .flatMap { it.favorites.asSequence() }
                .firstOrNull { !it.isPlaceholder && it.id == id }
        }
        val repairedBannerPath = matchedBannerCard?.let { it.frontPath ?: it.backPath }
            ?: base.bannerImagePath?.takeIf { java.io.File(it).exists() }
        val repairedBannerId = if (matchedBannerCard != null) base.bannerCardId else null
        return base.copy(
            avatarPath = base.avatarPath?.takeIf { java.io.File(it).exists() },
            bannerCardId = repairedBannerId,
            bannerImagePath = repairedBannerPath
        )
    }

    private fun PosterBoxUiState.collectionFor(category: MediaCategory): CategoryCollection {
        return if (category == activeCategory) {
            CategoryCollection(
                favorites = favorites,
                watching = watching,
                favoritesCenterIndex = favoritesCenterIndex,
                watchingCenterIndex = watchingCenterIndex
            )
        } else {
            categories[category] ?: CategoryCollection()
        }
    }

    private fun PosterBoxUiState.withActiveCollectionUpdated(
        favorites: List<PosterCard> = this.favorites,
        watching: List<PosterCard> = this.watching,
        favoritesCenterIndex: Int = this.favoritesCenterIndex,
        watchingCenterIndex: Int = this.watchingCenterIndex,
        isFavoritesCenterFlipped: Boolean = this.isFavoritesCenterFlipped,
        isWatchingCenterFlipped: Boolean = this.isWatchingCenterFlipped
    ): PosterBoxUiState {
        val updatedCol = CategoryCollection(
            favorites = favorites,
            watching = watching,
            favoritesCenterIndex = favoritesCenterIndex,
            watchingCenterIndex = watchingCenterIndex
        )
        val updatedMap = categories.toMutableMap().apply {
            this[activeCategory] = updatedCol
        }
        return copy(
            categories = updatedMap,
            favorites = favorites,
            watching = watching,
            favoritesCenterIndex = favoritesCenterIndex,
            watchingCenterIndex = watchingCenterIndex,
            isFavoritesCenterFlipped = isFavoritesCenterFlipped,
            isWatchingCenterFlipped = isWatchingCenterFlipped
        ).withRecomputedAddedIds()
    }

    private fun PosterBoxUiState.withCollectionReplaced(
        category: MediaCategory,
        collection: CategoryCollection,
        resetFavFlip: Boolean = false,
        resetWatchFlip: Boolean = false
    ): PosterBoxUiState {
        val updatedMap = categories.toMutableMap().apply {
            this[category] = collection
        }
        return if (category == activeCategory) {
            copy(
                categories = updatedMap,
                favorites = collection.favorites,
                watching = collection.watching,
                favoritesCenterIndex = collection.favoritesCenterIndex,
                watchingCenterIndex = collection.watchingCenterIndex,
                isFavoritesCenterFlipped = if (resetFavFlip) false else isFavoritesCenterFlipped,
                isWatchingCenterFlipped = if (resetWatchFlip) false else isWatchingCenterFlipped
            )
        } else {
            copy(categories = updatedMap)
        }.withRecomputedAddedIds()
    }

    private fun PosterBoxUiState.withRecomputedAddedIds(): PosterBoxUiState {
        val results = (searchResultsState as? SearchResultsState.Success)?.items
            ?: return if (addedSearchIds.isEmpty()) this else copy(addedSearchIds = emptySet())
        val targetCollection = collectionFor(searchCategory)
        val matchedIds = results
            .filter { isResultAlreadyInCollection(it, targetCollection) }
            .mapTo(HashSet()) { it.id }
        return if (matchedIds == addedSearchIds) this else copy(addedSearchIds = matchedIds)
    }

    internal fun isResultAlreadyInCollection(
        result: PosterSearchResult,
        collection: CategoryCollection
    ): Boolean {
        val existingCards = (collection.watching + collection.favorites).filterNot { it.isPlaceholder }
        if (existingCards.isEmpty()) return false
        val resultNorm = normalizeDuplicateTitle(result.title)
        val resultYear = extractReleaseYear(result.subtitle)

        return existingCards.any { card ->
            if (!card.sourceResultId.isNullOrBlank() && card.sourceResultId == result.id) {
                return@any true
            }
            val cardNorm = normalizeDuplicateTitle(card.title)
            if (resultNorm.isBlank() || cardNorm.isBlank() || cardNorm != resultNorm) {
                return@any false
            }
            card.releaseYear.isBlank() || resultYear.isBlank() || card.releaseYear == resultYear
        }
    }

    private fun normalizeDuplicateTitle(value: String): String {
        return value.lowercase().replace(Regex("[^a-z0-9]"), "")
    }

    private fun extractReleaseYear(subtitle: String): String {
        return YEAR_REGEX.find(subtitle)?.value ?: ""
    }

    private fun updateSettings(transform: (PosterSettings) -> PosterSettings) {
        _uiState.update { it.copy(settings = transform(it.settings)) }
        persistCurrentState()
    }

    private fun buildSyncedCategories(state: PosterBoxUiState): Map<MediaCategory, CategoryCollection> {
        return state.categories.toMutableMap().apply {
            this[state.activeCategory] = CategoryCollection(
                favorites = state.favorites,
                watching = state.watching,
                favoritesCenterIndex = state.favoritesCenterIndex,
                watchingCenterIndex = state.watchingCenterIndex
            )
        }
    }

    private fun persistIndexDebounced() {
        persistIndexJob?.cancel()
        persistIndexJob = viewModelScope.launch {
            delay(250L)
            val state = _uiState.value
            val syncedCategories = buildSyncedCategories(state)
            withContext(Dispatchers.IO) {
                repository.saveState(
                    activeCategory = state.activeCategory,
                    categories = syncedCategories,
                    settings = state.settings,
                    userProfile = state.userProfile,
                    packedCategories = state.packedCategories,
                    packReason = state.packReason,
                    lastDailyPackDay = state.lastDailyPackDay
                )
            }
        }
    }

    private fun persistCurrentState() {
        persistIndexJob?.cancel()
        val state = _uiState.value
        val syncedCategories = buildSyncedCategories(state)
        repository.saveState(
            activeCategory = state.activeCategory,
            categories = syncedCategories,
            settings = state.settings,
            userProfile = state.userProfile,
            packedCategories = state.packedCategories,
            packReason = state.packReason,
            lastDailyPackDay = state.lastDailyPackDay
        )
    }

    private fun pruneUnusedFiles() {
        val state = _uiState.value
        val syncedCategories = buildSyncedCategories(state)
        val protectedPaths = listOfNotNull(
            state.userProfile.avatarPath,
            state.userProfile.bannerImagePath,
            state.pendingRegisterAvatarPath
        ).toSet()
        viewModelScope.launch(Dispatchers.IO) {
            repository.pruneUnusedImages(
                categories = syncedCategories,
                extraProtectedPaths = protectedPaths
            )
        }
    }

    private fun showToast(message: String) {
        toastJob?.cancel()
        val id = System.currentTimeMillis()
        _uiState.update { it.copy(activeToast = ToastData(id = id, message = message)) }
        toastJob = viewModelScope.launch {
            delay(2200L)
            _uiState.update { state ->
                if (state.activeToast?.id == id) state.copy(activeToast = null) else state
            }
        }
    }

    private fun getLocalizedString(enResId: Int, hiResId: Int): String {
        val resId = when (_uiState.value.settings.language) {
            AppLanguage.ENGLISH -> enResId
            AppLanguage.HINGLISH -> hiResId
        }
        return getApplication<Application>().getString(resId)
    }

    private fun playCardScrollIfEnabled() {
        if (_uiState.value.settings.soundEffects) {
            soundPlayer.playCardScroll()
        }
    }

    private fun playSectionChangeIfEnabled() {
        if (_uiState.value.settings.soundEffects) {
            soundPlayer.playSectionChange()
        }
    }

    private fun playSwipeToExperienceIfEnabled() {
        if (_uiState.value.settings.soundEffects) {
            soundPlayer.playSwipeToExperience()
        }
    }

    private fun playSwipeToFavoriteIfEnabled() {
        if (_uiState.value.settings.soundEffects) {
            soundPlayer.playSwipeToFavorite()
        }
    }

    private fun playFlipIfEnabled() {
        if (_uiState.value.settings.soundEffects) {
            soundPlayer.playFlip()
        }
    }

    private fun playShuffleIfEnabled() {
        if (_uiState.value.settings.soundEffects) {
            soundPlayer.playShuffle()
        }
    }

    override fun onCleared() {
        super.onCleared()
        soundPlayer.release()
    }

    private fun getLocalizedFormattedString(enResId: Int, hiResId: Int, arg: Int): String {
        val resId = when (_uiState.value.settings.language) {
            AppLanguage.ENGLISH -> enResId
            AppLanguage.HINGLISH -> hiResId
        }
        return getApplication<Application>().getString(resId, arg)
    }

    private fun getLocalizedFormattedString(enResId: Int, hiResId: Int, arg: String): String {
        val resId = when (_uiState.value.settings.language) {
            AppLanguage.ENGLISH -> enResId
            AppLanguage.HINGLISH -> hiResId
        }
        return getApplication<Application>().getString(resId, arg)
    }

    companion object {
        private val YEAR_REGEX = Regex("\\b(19|20)\\d{2}\\b")
    }
}

internal data class StartupPackDecision(
    val packedCategories: Set<MediaCategory>,
    val packReason: PackReason,
    val lastDailyPackDay: Long,
    val recommendedActiveCategory: MediaCategory
)

internal fun currentLocalDayKey(nowMillis: Long = System.currentTimeMillis()): Long {
    val cal = Calendar.getInstance()
    cal.timeInMillis = nowMillis
    val utcCal = Calendar.getInstance(TimeZone.getTimeZone("UTC"))
    utcCal.clear()
    utcCal.set(cal.get(Calendar.YEAR), cal.get(Calendar.MONTH), cal.get(Calendar.DAY_OF_MONTH))
    return utcCal.timeInMillis / 86_400_000L
}

internal fun collectionHasRealCards(col: CategoryCollection): Boolean {
    return col.favorites.any { !it.isPlaceholder } ||
        col.watching.any {
            !it.isPlaceholder && (it.frontPath != null || it.backPath != null || it.title.isNotBlank())
        }
}

internal fun collectionHasAnyCards(col: CategoryCollection): Boolean {
    return col.favorites.any { !it.isPlaceholder } || col.watching.isNotEmpty()
}

internal fun packableCategories(categories: Map<MediaCategory, CategoryCollection>): Set<MediaCategory> {
    val realSections = MediaCategory.entries.filterTo(LinkedHashSet()) { cat ->
        collectionHasRealCards(categories[cat] ?: CategoryCollection())
    }
    if (realSections.isNotEmpty()) return realSections
    return MediaCategory.entries.filterTo(LinkedHashSet()) { cat ->
        collectionHasAnyCards(categories[cat] ?: CategoryCollection())
    }
}

internal fun resolveStartupPackState(
    activeCategory: MediaCategory,
    categories: Map<MediaCategory, CategoryCollection>,
    settings: PosterSettings,
    existingPacked: Set<MediaCategory>,
    existingReason: PackReason,
    lastDailyPackDay: Long,
    todayDayKey: Long
): StartupPackDecision {
    val validExisting = existingPacked.filterTo(LinkedHashSet()) { cat ->
        collectionHasAnyCards(categories[cat] ?: CategoryCollection())
    }
    val hasAnyReal = MediaCategory.entries.any { cat ->
        collectionHasRealCards(categories[cat] ?: CategoryCollection())
    }

    if (settings.packOnEveryOpen) {
        val toPack = packableCategories(categories)
        val nextActive = if (activeCategory in toPack || toPack.isEmpty()) {
            activeCategory
        } else {
            toPack.first()
        }
        return StartupPackDecision(
            packedCategories = toPack,
            packReason = PackReason.EVERY_OPEN,
            lastDailyPackDay = if (lastDailyPackDay < 0L) todayDayKey else lastDailyPackDay,
            recommendedActiveCategory = nextActive
        )
    }

    val freqDays = settings.dailyPackFrequency.days
    if (freqDays > 0) {
        if (lastDailyPackDay < 0L) {
            if (!hasAnyReal) {
                val nextActive = if (activeCategory in validExisting || validExisting.isEmpty()) {
                    activeCategory
                } else {
                    validExisting.first()
                }
                return StartupPackDecision(
                    packedCategories = validExisting,
                    packReason = existingReason,
                    lastDailyPackDay = todayDayKey,
                    recommendedActiveCategory = nextActive
                )
            }
            val toPack = validExisting + packableCategories(categories)
            val nextActive = if (activeCategory in toPack || toPack.isEmpty()) {
                activeCategory
            } else {
                toPack.first()
            }
            return StartupPackDecision(
                packedCategories = toPack,
                packReason = PackReason.DAILY_PACK,
                lastDailyPackDay = todayDayKey,
                recommendedActiveCategory = nextActive
            )
        }

        val elapsed = todayDayKey - lastDailyPackDay
        if (elapsed >= freqDays) {
            if (!hasAnyReal) {
                val nextActive = if (activeCategory in validExisting || validExisting.isEmpty()) {
                    activeCategory
                } else {
                    validExisting.first()
                }
                return StartupPackDecision(
                    packedCategories = validExisting,
                    packReason = existingReason,
                    lastDailyPackDay = todayDayKey,
                    recommendedActiveCategory = nextActive
                )
            }
            val toPack = validExisting + packableCategories(categories)
            val nextActive = if (activeCategory in toPack || toPack.isEmpty()) {
                activeCategory
            } else {
                toPack.first()
            }
            return StartupPackDecision(
                packedCategories = toPack,
                packReason = PackReason.DAILY_PACK,
                lastDailyPackDay = todayDayKey,
                recommendedActiveCategory = nextActive
            )
        }
    }

    val nextActive = if (activeCategory in validExisting || validExisting.isEmpty()) {
        activeCategory
    } else {
        validExisting.first()
    }
    return StartupPackDecision(
        packedCategories = validExisting,
        packReason = existingReason,
        lastDailyPackDay = lastDailyPackDay,
        recommendedActiveCategory = nextActive
    )
}
