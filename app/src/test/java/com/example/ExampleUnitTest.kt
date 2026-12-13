package com.example

import com.example.model.CategoryCollection
import com.example.model.DailyPackFrequency
import com.example.model.MediaCategory
import com.example.model.PackReason
import com.example.model.PosterCard
import com.example.model.PosterSettings
import com.example.ui.resolveStartupPackState
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ExampleUnitTest {

    private fun categoriesWithRealCards(): Map<MediaCategory, CategoryCollection> {
        return mapOf(
            MediaCategory.ANIME to CategoryCollection(
                favorites = listOf(PosterCard(id = "a1", title = "Naruto", frontPath = "/tmp/a1.jpg"))
            ),
            MediaCategory.SERIES to CategoryCollection(
                watching = listOf(PosterCard(id = "s1", title = "Dark", frontPath = "/tmp/s1.jpg"))
            ),
            MediaCategory.MOVIE to CategoryCollection(
                watching = listOf(PosterCard(id = "m_blank"))
            ),
            MediaCategory.ANIMATED to CategoryCollection()
        )
    }

    @Test
    fun packOnEveryOpen_packsAllSectionsWithRealCardsEveryLaunch() {
        val cats = categoriesWithRealCards()
        val settings = PosterSettings(packOnEveryOpen = true)

        val decision = resolveStartupPackState(
            activeCategory = MediaCategory.MOVIE,
            categories = cats,
            settings = settings,
            existingPacked = emptySet(),
            existingReason = PackReason.DAILY_PACK,
            lastDailyPackDay = 20000L,
            todayDayKey = 20000L
        )

        assertEquals(setOf(MediaCategory.ANIME, MediaCategory.SERIES), decision.packedCategories)
        assertEquals(PackReason.EVERY_OPEN, decision.packReason)
        assertEquals(MediaCategory.ANIME, decision.recommendedActiveCategory)
    }

    @Test
    fun dailyPack_everyDayPacksOncePerDayAndNotTwiceSameDay() {
        val cats = categoriesWithRealCards()
        val settings = PosterSettings(
            packOnEveryOpen = false,
            dailyPackFrequency = DailyPackFrequency.EVERY_DAY
        )

        // Same day: already packed earlier today and user opened all boxes -> stay open
        val sameDay = resolveStartupPackState(
            activeCategory = MediaCategory.ANIME,
            categories = cats,
            settings = settings,
            existingPacked = emptySet(),
            existingReason = PackReason.DAILY_PACK,
            lastDailyPackDay = 20000L,
            todayDayKey = 20000L
        )
        assertTrue(sameDay.packedCategories.isEmpty())
        assertEquals(20000L, sameDay.lastDailyPackDay)

        // Next day: packs all real-card sections once
        val nextDay = resolveStartupPackState(
            activeCategory = MediaCategory.ANIME,
            categories = cats,
            settings = settings,
            existingPacked = emptySet(),
            existingReason = PackReason.DAILY_PACK,
            lastDailyPackDay = 20000L,
            todayDayKey = 20001L
        )
        assertEquals(setOf(MediaCategory.ANIME, MediaCategory.SERIES), nextDay.packedCategories)
        assertEquals(PackReason.DAILY_PACK, nextDay.packReason)
        assertEquals(20001L, nextDay.lastDailyPackDay)
    }

    @Test
    fun dailyPack_twoAndThreeDayIntervalsRespectElapsedDays() {
        val cats = categoriesWithRealCards()
        val twoDaysSettings = PosterSettings(
            packOnEveryOpen = false,
            dailyPackFrequency = DailyPackFrequency.EVERY_2_DAYS
        )

        val day1Skip = resolveStartupPackState(
            activeCategory = MediaCategory.ANIME,
            categories = cats,
            settings = twoDaysSettings,
            existingPacked = emptySet(),
            existingReason = PackReason.DAILY_PACK,
            lastDailyPackDay = 20000L,
            todayDayKey = 20001L
        )
        assertTrue(day1Skip.packedCategories.isEmpty())

        val day2Pack = resolveStartupPackState(
            activeCategory = MediaCategory.ANIME,
            categories = cats,
            settings = twoDaysSettings,
            existingPacked = emptySet(),
            existingReason = PackReason.DAILY_PACK,
            lastDailyPackDay = 20000L,
            todayDayKey = 20002L
        )
        assertEquals(setOf(MediaCategory.ANIME, MediaCategory.SERIES), day2Pack.packedCategories)

        val threeDaysSettings = PosterSettings(
            packOnEveryOpen = false,
            dailyPackFrequency = DailyPackFrequency.EVERY_3_DAYS
        )
        val day2Skip = resolveStartupPackState(
            activeCategory = MediaCategory.ANIME,
            categories = cats,
            settings = threeDaysSettings,
            existingPacked = emptySet(),
            existingReason = PackReason.DAILY_PACK,
            lastDailyPackDay = 20000L,
            todayDayKey = 20002L
        )
        assertTrue(day2Skip.packedCategories.isEmpty())

        val day3Pack = resolveStartupPackState(
            activeCategory = MediaCategory.ANIME,
            categories = cats,
            settings = threeDaysSettings,
            existingPacked = emptySet(),
            existingReason = PackReason.DAILY_PACK,
            lastDailyPackDay = 20000L,
            todayDayKey = 20003L
        )
        assertEquals(setOf(MediaCategory.ANIME, MediaCategory.SERIES), day3Pack.packedCategories)
    }

    @Test
    fun dailyPack_offPreservesImportedBoxesAndNeverAutoPacks() {
        val cats = categoriesWithRealCards()
        val offSettings = PosterSettings(
            packOnEveryOpen = false,
            dailyPackFrequency = DailyPackFrequency.OFF
        )

        val decision = resolveStartupPackState(
            activeCategory = MediaCategory.ANIME,
            categories = cats,
            settings = offSettings,
            existingPacked = setOf(MediaCategory.SERIES),
            existingReason = PackReason.IMPORTED,
            lastDailyPackDay = 20000L,
            todayDayKey = 20010L
        )

        assertEquals(setOf(MediaCategory.SERIES), decision.packedCategories)
        assertEquals(PackReason.IMPORTED, decision.packReason)
    }
}
