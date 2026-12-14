package com.example.widget

import com.example.model.AppLanguage
import com.example.model.CategoryCollection
import com.example.model.MediaCategory
import com.example.model.PosterCard
import com.example.model.UserProfile
import kotlin.math.exp
import kotlin.math.roundToInt

enum class AuraTier {
    INITIATE,
    CURATOR,
    CONNOISSEUR,
    ARCHITECT,
    SOVEREIGN
}

enum class WidgetAuraStyle {
    PRESTIGE,
    CONFIDENT,
    POETIC
}

data class SectionBreakdown(
    val category: MediaCategory,
    val favoritesCount: Int,
    val experienceCount: Int,
    val totalCards: Int,
    val progressCount: Int, // episodes watched or music replays
    val ratedCount: Int,
    val averageRating: Float?,
    val notesCount: Int
)

data class InternetBenchmarkSnapshot(
    val isLiveSynced: Boolean = false,
    val globalMeanScore: Float = 7.1f,
    val sampleReferenceTitle: String = "",
    val sampleReferenceScore: Float? = null,
    val sampleReferenceRankHint: String = "",
    val syncedAtEpochMs: Long = 0L
)

data class TasteAuraProfile(
    val displayName: String,
    val handle: String,
    val initials: String,
    val totalFavorites: Int,
    val totalExperience: Int,
    val totalCards: Int,
    val totalProgressUnits: Int,
    val activeSectionsCount: Int,
    val dominantCategory: MediaCategory,
    val auraScore: Int,
    val topPercent: Float,
    val aheadOfPercent: Float,
    val tier: AuraTier,
    val tierBadge: String,
    val topPercentLabel: String,
    val globalComparisonLine: String,
    val auraHeadline: String,
    val auraSubline: String,
    val sections: List<SectionBreakdown>,
    val isLiveInternetSynced: Boolean
)

/**
 * Computes deterministic, multi-signal per-section stats, internet population percentile
 * rankings, and prestige Aura lines for the MY EXP Home Screen Widget and Preview Studio.
 *
 * Kept free of android.* framework imports so it is 100% unit-testable on JVM.
 */
object TasteAuraCalculator {

    fun calculate(
        categories: Map<MediaCategory, CategoryCollection>,
        userProfile: UserProfile,
        language: AppLanguage,
        auraStyle: WidgetAuraStyle = WidgetAuraStyle.PRESTIGE,
        benchmark: InternetBenchmarkSnapshot = InternetBenchmarkSnapshot()
    ): TasteAuraProfile {
        val isHinglish = language == AppLanguage.HINGLISH

        val sections = MediaCategory.entries.map { category ->
            val col = categories[category] ?: CategoryCollection()
            computeSectionBreakdown(category, col)
        }

        val totalFavorites = sections.sumOf { it.favoritesCount }
        val totalExperience = sections.sumOf { it.experienceCount }
        val totalCards = totalFavorites + totalExperience
        val totalProgressUnits = sections.sumOf { it.progressCount }
        val totalRated = sections.sumOf { it.ratedCount }
        val totalNotes = sections.sumOf { it.notesCount }
        val activeSectionsCount = sections.count { it.totalCards > 0 }

        val dominantCategory = sections
            .maxByOrNull { it.totalCards * 100 + it.favoritesCount * 35 + it.progressCount }
            ?.takeIf { it.totalCards > 0 }
            ?.category
            ?: MediaCategory.ANIME

        val allRatedCards = MediaCategory.entries.flatMap { cat ->
            val col = categories[cat] ?: CategoryCollection()
            (col.favorites + col.watching).filter { !it.isPlaceholder && it.rating != null && it.rating > 0f }
        }
        val userMeanRating = if (allRatedCards.isNotEmpty()) {
            allRatedCards.mapNotNull { it.rating }.average().toFloat()
        } else {
            0f
        }

        // Weighted Taste Aura Score:
        // - Favorites show curated conviction (14 pts)
        // - Experience backlog shows active exploration (9 pts)
        // - Multi-medium breadth across 5 sections is rare on the internet (exponential diversity bonus)
        // - Episodes/replays + ratings + notes show genuine critic depth
        val depthPoints = totalFavorites * 14f + totalExperience * 9f
        val diversityPoints = when (activeSectionsCount) {
            0 -> 0f
            1 -> 12f
            2 -> 42f
            3 -> 95f
            4 -> 170f
            else -> 275f
        }
        val trackingPoints = (totalProgressUnits.coerceAtMost(400) * 0.45f) +
            (totalRated.coerceAtMost(60) * 4.5f) +
            (totalNotes.coerceAtMost(40) * 5.0f)
        val profileSignalPoints = (if (userProfile.isRegistered) 15f else 0f) +
            (if (!userProfile.avatarPath.isNullOrBlank()) 10f else 0f) +
            (if (!userProfile.bannerCardId.isNullOrBlank()) 10f else 0f)

        // Subtle live internet calibration adjustment based on how selective/discerning the user's ratings
        // and archive depth are compared with global public crowd averages (~7.1/10 on AniList/IMDb/etc.)
        val internetCalibrationPoints = if (totalCards == 0) {
            0f
        } else {
            val selectivityDelta = if (userMeanRating > 0f) {
                (10f - kotlin.math.abs(userMeanRating - benchmark.globalMeanScore)).coerceIn(0f, 10f) * 1.6f
            } else {
                0f
            }
            val liveSyncBonus = if (benchmark.isLiveSynced) 8f else 0f
            selectivityDelta + liveSyncBonus
        }

        val auraScore = (depthPoints + diversityPoints + trackingPoints + profileSignalPoints + internetCalibrationPoints)
            .roundToInt()
            .coerceAtLeast(0)

        val topPercent = computeGlobalTopPercent(
            totalCards = totalCards,
            activeSectionsCount = activeSectionsCount,
            auraScore = auraScore
        )
        val aheadOfPercent = (100f - topPercent).coerceIn(0f, 99.7f)

        val tier = when {
            totalCards == 0 || auraScore < 45 -> AuraTier.INITIATE
            auraScore < 165 -> AuraTier.CURATOR
            auraScore < 340 -> AuraTier.CONNOISSEUR
            auraScore < 560 -> AuraTier.ARCHITECT
            else -> AuraTier.SOVEREIGN
        }

        val displayName = userProfile.fullName.ifBlank { "MY EXP" }
        val topPercentFormatted = formatPercent(topPercent)
        val aheadFormatted = formatPercent(aheadOfPercent)

        val tierBadge = resolveTierBadge(tier, isHinglish)
        val topPercentLabel = if (totalCards == 0) {
            if (isHinglish) "Shuru Karo • 0 Cards" else "Unranked • 0 Cards"
        } else {
            if (isHinglish) "Top $topPercentFormatted% Duniya Me" else "Top $topPercentFormatted% Global"
        }

        val globalComparisonLine = buildGlobalComparisonLine(
            totalCards = totalCards,
            activeSectionsCount = activeSectionsCount,
            aheadFormatted = aheadFormatted,
            topPercentFormatted = topPercentFormatted,
            benchmark = benchmark,
            isHinglish = isHinglish
        )

        val (auraHeadline, auraSubline) = buildAuraLines(
            tier = tier,
            style = auraStyle,
            dominantCategory = dominantCategory,
            activeSectionsCount = activeSectionsCount,
            totalCards = totalCards,
            topPercentFormatted = topPercentFormatted,
            aheadFormatted = aheadFormatted,
            isHinglish = isHinglish
        )

        return TasteAuraProfile(
            displayName = displayName,
            handle = userProfile.handle,
            initials = userProfile.initials,
            totalFavorites = totalFavorites,
            totalExperience = totalExperience,
            totalCards = totalCards,
            totalProgressUnits = totalProgressUnits,
            activeSectionsCount = activeSectionsCount,
            dominantCategory = dominantCategory,
            auraScore = auraScore,
            topPercent = topPercent,
            aheadOfPercent = aheadOfPercent,
            tier = tier,
            tierBadge = tierBadge,
            topPercentLabel = topPercentLabel,
            globalComparisonLine = globalComparisonLine,
            auraHeadline = auraHeadline,
            auraSubline = auraSubline,
            sections = sections,
            isLiveInternetSynced = benchmark.isLiveSynced
        )
    }

    internal fun computeSectionBreakdown(
        category: MediaCategory,
        collection: CategoryCollection
    ): SectionBreakdown {
        val realFavorites = collection.favorites.filterNot { it.isPlaceholder }
        val realWatching = collection.watching.filter { it.isRealCard() }
        val allReal = realFavorites + realWatching
        val progressCount = allReal.sumOf { card ->
            card.seasonEpisodes.values.sum().coerceAtLeast(0)
        }
        val rated = allReal.mapNotNull { it.rating?.takeIf { r -> r > 0f } }
        val avgRating = if (rated.isNotEmpty()) {
            rated.average().toFloat()
        } else {
            null
        }
        val notesCount = allReal.count { it.oneLineNote.isNotBlank() }

        return SectionBreakdown(
            category = category,
            favoritesCount = realFavorites.size,
            experienceCount = realWatching.size,
            totalCards = allReal.size,
            progressCount = progressCount,
            ratedCount = rated.size,
            averageRating = avgRating,
            notesCount = notesCount
        )
    }

    /**
     * Smooth, monotonically decreasing top-% curve anchored to internet media consumption norms:
     * - Most casual internet users watch 1 category passively (~0-4 logged items -> Top 60-100%).
     * - Active trackers logging 10-20 favorites/shows across 2-3 mediums beat ~80-90% of casual viewers.
     * - Multi-genre archivists spanning all 5 worlds (Anime, Series, Movie, Animated, Music) enter Top 0.3%-5%.
     */
    internal fun computeGlobalTopPercent(
        totalCards: Int,
        activeSectionsCount: Int,
        auraScore: Int
    ): Float {
        if (totalCards <= 0 || auraScore <= 0) return 100f
        val normalized = auraScore.toDouble() / 138.0
        val diversityBoost = (activeSectionsCount - 1).coerceAtLeast(0) * 0.14
        val rawTop = 94.0 * exp(-(normalized + diversityBoost))
        return rawTop.toFloat().coerceIn(0.3f, 92.0f)
    }

    internal fun formatPercent(value: Float): String {
        val clamped = value.coerceIn(0f, 100f)
        return if (clamped >= 10f || clamped == clamped.roundToInt().toFloat()) {
            clamped.roundToInt().toString()
        } else {
            String.format(java.util.Locale.US, "%.1f", clamped)
        }
    }

    private fun resolveTierBadge(tier: AuraTier, isHinglish: Boolean): String {
        return when (tier) {
            AuraTier.INITIATE -> if (isHinglish) "Signal On" else "Signal On"
            AuraTier.CURATOR -> if (isHinglish) "Taste Curator" else "Taste Curator"
            AuraTier.CONNOISSEUR -> if (isHinglish) "Vault Elite" else "Vault Connoisseur"
            AuraTier.ARCHITECT -> if (isHinglish) "Culture Architect" else "Culture Architect"
            AuraTier.SOVEREIGN -> if (isHinglish) "Taste Sovereign" else "Taste Sovereign"
        }
    }

    private fun buildGlobalComparisonLine(
        totalCards: Int,
        activeSectionsCount: Int,
        aheadFormatted: String,
        topPercentFormatted: String,
        benchmark: InternetBenchmarkSnapshot,
        isHinglish: Boolean
    ): String {
        if (totalCards == 0) {
            return if (isHinglish) {
                "Cards add karo — dekho internet ke kitne % logon se upar ho"
            } else {
                "Add cards across sections to unlock your Global Taste Rank"
            }
        }
        val liveSuffix = if (benchmark.isLiveSynced && benchmark.sampleReferenceTitle.isNotBlank()) {
            if (isHinglish) " • Live Web Sync" else " • Live Global Index"
        } else {
            ""
        }
        return if (isHinglish) {
            "Internet ke $aheadFormatted% logon se aage • Top $topPercentFormatted% ($activeSectionsCount/5 worlds)$liveSuffix"
        } else {
            "Ahead of $aheadFormatted% online • Top $topPercentFormatted% ($activeSectionsCount/5 worlds)$liveSuffix"
        }
    }

    private fun buildAuraLines(
        tier: AuraTier,
        style: WidgetAuraStyle,
        dominantCategory: MediaCategory,
        activeSectionsCount: Int,
        totalCards: Int,
        topPercentFormatted: String,
        aheadFormatted: String,
        isHinglish: Boolean
    ): Pair<String, String> {
        if (totalCards == 0) {
            return if (isHinglish) {
                "Apna taste vault build karo — har card aura badhayega." to
                    "5 duniya. Ek jagah. Zero noise."
            } else {
                "Every masterpiece you archive shapes an undeniable legacy." to
                    "5 worlds. 1 signature vault. Zero filler."
            }
        }

        val worldFlavorEn = when (dominantCategory) {
            MediaCategory.ANIME -> "Anime discipline"
            MediaCategory.SERIES -> "Prestige series taste"
            MediaCategory.MOVIE -> "Cinema-grade eye"
            MediaCategory.ANIMATED -> "Timeless animation craft"
            MediaCategory.MUSIC -> "Rare sonic frequency"
        }
        val worldFlavorHi = when (dominantCategory) {
            MediaCategory.ANIME -> "Anime mastery"
            MediaCategory.SERIES -> "Series ka classic taste"
            MediaCategory.MOVIE -> "Cinema-level nazar"
            MediaCategory.ANIMATED -> "Animation ka asli pyaar"
            MediaCategory.MUSIC -> "Music ki rare frequency"
        }

        if (isHinglish) {
            return when (style) {
                WidgetAuraStyle.PRESTIGE -> when (tier) {
                    AuraTier.SOVEREIGN ->
                        "Log algorithms follow karte hain — tum khud ek standard ho." to
                            "Top $topPercentFormatted% worldwide • $worldFlavorHi • $activeSectionsCount/5 worlds."
                    AuraTier.ARCHITECT ->
                        "Bheed trends ke peeche bhaagti hai, asli aura yahan archive hota hai." to
                            "$aheadFormatted% duniya se aage • $worldFlavorHi."
                    AuraTier.CONNOISSEUR ->
                        "Har frame aur har beat par pakki nazar — zero filler taste." to
                            "Top $topPercentFormatted% global vault • Verified curation."
                    AuraTier.CURATOR ->
                        "Jo dekha ya suna, sirf wahi rakha jo yaad reh jaaye." to
                            "$aheadFormatted% logon se aage • $worldFlavorHi."
                    AuraTier.INITIATE ->
                        "Kam shor, pakka taste — ek iconic collection ki shuruwat." to
                            "Top $topPercentFormatted% • Pehla nishaan set hai."
                }
                WidgetAuraStyle.CONFIDENT ->
                    "$aheadFormatted% internet se aage. Taste explain nahi, mehsoos hota hai." to
                        "Top $topPercentFormatted% • $worldFlavorHi ($totalCards Cards)."
                WidgetAuraStyle.POETIC ->
                    "Har card ek yaad, har duniya ek pehchaan — shor kam, respect zyada." to
                        "Top $topPercentFormatted% Global • $activeSectionsCount worlds alive."
            }
        }

        return when (style) {
            WidgetAuraStyle.PRESTIGE -> when (tier) {
                AuraTier.SOVEREIGN ->
                    "Others scroll feeds. You curate eras." to
                        "Top $topPercentFormatted% worldwide • $worldFlavorEn • $activeSectionsCount/5 worlds."
                AuraTier.ARCHITECT ->
                    "Trends fade overnight — real taste commands quiet respect." to
                        "Ahead of $aheadFormatted% online • $worldFlavorEn."
                AuraTier.CONNOISSEUR ->
                    "Zero filler. Verified taste across every frame and frequency." to
                        "Top $topPercentFormatted% global archive • $totalCards logged."
                AuraTier.CURATOR ->
                    "Only what leaves a mark earns a spot in this vault." to
                        "Ahead of $aheadFormatted% of listeners & viewers • $worldFlavorEn."
                AuraTier.INITIATE ->
                    "Quiet confidence, sharp standards — a signature vault in motion." to
                        "Top $topPercentFormatted% worldwide • Foundation locked."
            }
            WidgetAuraStyle.CONFIDENT ->
                "Ahead of $aheadFormatted% on the internet. Taste this sharp speaks for itself." to
                    "Top $topPercentFormatted% • $worldFlavorEn • $totalCards Cards."
            WidgetAuraStyle.POETIC ->
                "Every card is a chapter remembered, never background noise." to
                    "Top $topPercentFormatted% worldwide • $activeSectionsCount worlds mastered."
        }
    }

    private fun PosterCard.isRealCard(): Boolean {
        return !isPlaceholder && (frontPath != null || backPath != null || title.isNotBlank())
    }
}
