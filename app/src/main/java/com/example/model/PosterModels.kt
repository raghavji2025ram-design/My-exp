package com.example.model

import java.util.UUID

/**
 * Represents a single 2:3 poster card in either Favorites or Watching.
 *
 * @property id Unique identifier for stable Compose keys and linked removal.
 * @property title Display name of the poster shown on press-and-hold.
 * @property frontPath Local JPEG file path for the front face (null = use default/bg).
 * @property backPath Local JPEG file path for the back face (null = use default/bg).
 * @property isPlaceholder True only for initial/refill empty slots in Favorites.
 * @property sourceWatchingId Original Watching card ID if copied into Favorites via swipe.
 * @property sourceResultId Online search result ID if added via Poster Search.
 * @property releaseYear Release year string for remake-safe duplicate detection.
 */
data class PosterCard(
    val id: String = UUID.randomUUID().toString(),
    val title: String = "",
    val frontPath: String? = null,
    val backPath: String? = null,
    val isPlaceholder: Boolean = false,
    val sourceWatchingId: String? = null,
    val sourceResultId: String? = null,
    val releaseYear: String = "",
    val activeSeason: Int = 1,
    val seasonCount: Int = 3,
    val seasonEpisodes: Map<Int, Int> = emptyMap(),
    val rating: Float? = null,
    val oneLineNote: String = ""
) {
    val safeActiveSeason: Int
        get() = activeSeason.coerceIn(1, MAX_SEASONS)

    val safeSeasonCount: Int
        get() = maxOf(
            DEFAULT_SEASONS,
            seasonCount,
            safeActiveSeason,
            seasonEpisodes.keys.maxOrNull() ?: 1
        ).coerceAtMost(MAX_SEASONS)

    val currentEpisode: Int
        get() = (seasonEpisodes[safeActiveSeason] ?: 0).coerceIn(0, MAX_EPISODES)

    val seasonTitle: String
        get() = "Season $safeActiveSeason"

    val formattedRating: String?
        get() = formatCardRating(rating)

    companion object {
        const val DEFAULT_SEASONS = 3
        const val MAX_SEASONS = 12
        const val MAX_EPISODES = 9999
        const val MAX_NOTE_LENGTH = 80
    }
}

fun sanitizeOneLineNote(raw: String): String {
    return raw.replace(Regex("[\\r\\n\\t]+"), " ")
        .replace(Regex(" {2,}"), " ")
        .trim()
        .take(PosterCard.MAX_NOTE_LENGTH)
}

fun normalizeCardRating(value: Float?): Float? {
    if (value == null || value.isNaN() || value <= 0f) return null
    val clamped = value.coerceIn(0.5f, 10f)
    return kotlin.math.round(clamped * 2f) / 2f
}

fun formatCardRating(value: Float?): String? {
    val normalized = normalizeCardRating(value) ?: return null
    val asInt = normalized.toInt()
    return if (normalized == asInt.toFloat()) {
        asInt.toString()
    } else {
        String.format(java.util.Locale.US, "%.1f", normalized)
    }
}

enum class RotationSpeed(val intervalMs: Long) {
    SLOW(5000L),
    NORMAL(3200L),
    FAST(1800L)
}

enum class WatchingCardSize(val heightFraction: Float) {
    SMALL(0.72f),
    MEDIUM(0.84f),
    LARGE(0.95f)
}

enum class AppLanguage {
    ENGLISH,
    HINGLISH
}

enum class AppThemeMode {
    DARK,
    LIGHT
}

enum class DailyPackFrequency(val days: Int) {
    OFF(0),
    EVERY_DAY(1),
    EVERY_2_DAYS(2),
    EVERY_3_DAYS(3)
}

enum class PackReason {
    EVERY_OPEN,
    DAILY_PACK,
    IMPORTED
}

data class PosterSettings(
    val language: AppLanguage = AppLanguage.ENGLISH,
    val themeMode: AppThemeMode = AppThemeMode.DARK,
    val favoritesAutoRotate: Boolean = true,
    val rotationSpeed: RotationSpeed = RotationSpeed.NORMAL,
    val sideCardsBlur: Boolean = true,
    val glowRotation: Boolean = true,
    val soundEffects: Boolean = true,
    val watchingCardSize: WatchingCardSize = WatchingCardSize.MEDIUM,
    val packOnEveryOpen: Boolean = false,
    val dailyPackFrequency: DailyPackFrequency = DailyPackFrequency.EVERY_DAY,
    val musicNotificationCapture: Boolean = true,
    val widgetAuraStyle: com.example.widget.WidgetAuraStyle = com.example.widget.WidgetAuraStyle.PRESTIGE,
    val widgetUseProfileBanner: Boolean = true
)

data class ToastData(
    val id: Long,
    val message: String
)

enum class MediaCategory {
    ANIME,
    SERIES,
    MOVIE,
    ANIMATED,
    MUSIC;

    val cardAspectRatio: Float
        get() = if (this == MUSIC) 1f else 2f / 3f
}

data class CategoryCollection(
    val favorites: List<PosterCard> = emptyList(),
    val watching: List<PosterCard> = emptyList(),
    val favoritesCenterIndex: Int = 0,
    val watchingCenterIndex: Int = 0
)

data class PosterSearchResult(
    val id: String,
    val title: String,
    val subtitle: String,
    val posterUrl: String,
    val category: MediaCategory
)

data class PosterVariant(
    val id: String,
    val label: String,
    val posterUrl: String
)

sealed interface SearchResultsState {
    data object Idle : SearchResultsState
    data object Loading : SearchResultsState
    data class Success(
        val items: List<PosterSearchResult>,
        val isTrending: Boolean = false
    ) : SearchResultsState
    data object Empty : SearchResultsState
    data object Error : SearchResultsState
}

data class MediaNewsArticle(
    val title: String,
    val source: String,
    val publishedAt: String,
    val summary: String,
    val url: String
)

data class MediaNewsInfo(
    val title: String,
    val category: MediaCategory,
    val posterUrl: String?,
    val statusLabel: String,
    val releaseDateLabel: String,
    val nextEpisodeLabel: String?,
    val nextEpisodeCountdown: String?,
    val scheduleOrRuntimeLabel: String?,
    val overview: String?,
    val articles: List<MediaNewsArticle>
)

sealed interface MediaNewsState {
    data object Idle : MediaNewsState
    data object Loading : MediaNewsState
    data class Success(val info: MediaNewsInfo) : MediaNewsState
    data object Error : MediaNewsState
}

object SecretCards {
    const val RAGHAV_TRIGGER = "#raghav#"
    const val RAGHAV_CARD_ID = "secret_raghav_card"
    const val RAGHAV_POSTER_URI = "app://secret/raghav_card"
    const val RAGHAV_TITLE = "Secret Card"
    const val RAGHAV_SUBTITLE = "MY EXP • Special Edition"
}

data class UserProfile(
    val firstName: String = "",
    val lastName: String = "",
    val avatarPath: String? = null,
    val bannerCardId: String? = null,
    val bannerImagePath: String? = null,
    val isRegistered: Boolean = false,
    val hasPromptedRegister: Boolean = false
) {
    val fullName: String
        get() = listOf(firstName.trim(), lastName.trim())
            .filter { it.isNotBlank() }
            .joinToString(" ")

    val handle: String
        get() {
            val cleanFirst = firstName.trim().lowercase().replace(Regex("[^a-z0-9]"), "")
            val cleanLast = lastName.trim().lowercase().replace(Regex("[^a-z0-9]"), "")
            val combined = when {
                cleanFirst.isNotEmpty() && cleanLast.isNotEmpty() -> "${cleanFirst}_${cleanLast.first()}"
                cleanFirst.isNotEmpty() -> cleanFirst
                cleanLast.isNotEmpty() -> cleanLast
                else -> "myexp"
            }
            return "@$combined"
        }

    val initials: String
        get() = buildString {
            firstName.trim().firstOrNull()?.uppercaseChar()?.let(::append)
            lastName.trim().firstOrNull()?.uppercaseChar()?.let(::append)
        }.ifBlank { "ME" }
}

data class FavoriteBannerOption(
    val category: MediaCategory,
    val card: PosterCard,
    val imagePath: String
)

enum class BackupVaultDialogMode {
    EXPORT,
    IMPORT
}

data class PosterBoxUiState(
    val activeCategory: MediaCategory = MediaCategory.ANIME,
    val isCategoryMenuOpen: Boolean = false,
    val isSearchOpen: Boolean = false,
    val searchCategory: MediaCategory = MediaCategory.ANIME,
    val searchQuery: String = "",
    val searchResultsState: SearchResultsState = SearchResultsState.Idle,
    val addedSearchIds: Set<String> = emptySet(),
    val addingSearchIds: Set<String> = emptySet(),
    val selectedVariantTarget: PosterSearchResult? = null,
    val posterVariants: List<PosterVariant> = emptyList(),
    val selectedPosterVariantUrl: String = "",
    val isLoadingPosterVariants: Boolean = false,
    val isNewsSheetOpen: Boolean = false,
    val newsTargetTitle: String = "",
    val newsTargetCategory: MediaCategory = MediaCategory.ANIME,
    val newsTargetPosterUrl: String? = null,
    val mediaNewsState: MediaNewsState = MediaNewsState.Idle,
    val editingBackCard: PosterCard? = null,
    val editingBackIsFavorite: Boolean = false,
    val categories: Map<MediaCategory, CategoryCollection> = emptyMap(),
    val favorites: List<PosterCard> = emptyList(),
    val watching: List<PosterCard> = emptyList(),
    val favoritesCenterIndex: Int = 0,
    val watchingCenterIndex: Int = 0,
    val isFavoritesCenterFlipped: Boolean = false,
    val isWatchingCenterFlipped: Boolean = false,
    val isFavoritesUserTouching: Boolean = false,
    val settings: PosterSettings = PosterSettings(),
    val isSettingsOpen: Boolean = false,
    val packedCategories: Set<MediaCategory> = emptySet(),
    val packReason: PackReason = PackReason.DAILY_PACK,
    val lastDailyPackDay: Long = -1L,
    val userProfile: UserProfile = UserProfile(),
    val isRegisterDialogOpen: Boolean = false,
    val isProfileCardOpen: Boolean = false,
    val isWidgetStudioOpen: Boolean = false,
    val isSavingProfileCard: Boolean = false,
    val pendingRegisterAvatarPath: String? = null,
    val isProcessingRegisterAvatar: Boolean = false,
    val hasMusicNotificationAccess: Boolean = false,
    val isMusicStreamActive: Boolean = false,
    val detectedNowPlayingLabel: String? = null,
    val widgetBenchmark: com.example.widget.InternetBenchmarkSnapshot = com.example.widget.InternetBenchmarkSnapshot(),
    val isSyncingWidgetBenchmark: Boolean = false,
    val backupVaultDialogMode: BackupVaultDialogMode? = null,
    val pendingImportUriString: String? = null,
    val pendingImportEnvelopeType: com.example.data.BackupEnvelopeType = com.example.data.BackupEnvelopeType.ENCRYPTED_APP_KEY,
    val pendingImportSizeBytes: Long = 0L,
    val backupImportMode: com.example.data.BackupImportMode = com.example.data.BackupImportMode.MERGE,
    val backupWrongPassword: Boolean = false,
    val isProcessingBackup: Boolean = false,
    val activeToast: ToastData? = null
) {
    /** Count only real user favorites, never empty placeholder slots. */
    val realFavoritesCount: Int
        get() = favorites.count { !it.isPlaceholder }

    val totalSavedCardsCount: Int
        get() {
            val synced = categories.toMutableMap().apply {
                this[activeCategory] = CategoryCollection(
                    favorites = favorites,
                    watching = watching,
                    favoritesCenterIndex = favoritesCenterIndex,
                    watchingCenterIndex = watchingCenterIndex
                )
            }
            return synced.values.sumOf { col ->
                col.favorites.count { !it.isPlaceholder } +
                    col.watching.count {
                        !it.isPlaceholder && (it.frontPath != null || it.backPath != null || it.title.isNotBlank())
                    }
            }
        }

    val favoriteBannerOptions: List<FavoriteBannerOption>
        get() {
            val synced = categories.toMutableMap().apply {
                this[activeCategory] = CategoryCollection(
                    favorites = favorites,
                    watching = watching,
                    favoritesCenterIndex = favoritesCenterIndex,
                    watchingCenterIndex = watchingCenterIndex
                )
            }
            val options = ArrayList<FavoriteBannerOption>()
            MediaCategory.entries.forEach { category ->
                val col = synced[category] ?: return@forEach
                col.favorites.forEach { card ->
                    if (!card.isPlaceholder) {
                        val imgPath = card.frontPath ?: card.backPath
                        if (!imgPath.isNullOrBlank()) {
                            options.add(
                                FavoriteBannerOption(
                                    category = category,
                                    card = card,
                                    imagePath = imgPath
                                )
                            )
                        }
                    }
                }
            }
            return options
        }
}
