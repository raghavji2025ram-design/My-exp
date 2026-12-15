package com.example

import com.example.data.PosterSearchService
import com.example.model.CategoryCollection
import com.example.model.DailyPackFrequency
import com.example.model.MediaCategory
import com.example.model.PackReason
import com.example.model.PosterCard
import com.example.model.PosterSettings
import com.example.music.MusicPlaybackMonitor
import com.example.ui.resolveStartupPackState
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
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

    @Test
    fun searchResultsState_tracksTrendingFlagAndCategoryFiltersRemainStrict() {
        val service = PosterSearchService()
        val item = com.example.model.PosterSearchResult(
            id = "anilist_1",
            title = "Solo Leveling",
            subtitle = "Anime Series • 2024",
            posterUrl = "https://example.com/solo.jpg",
            category = MediaCategory.ANIME
        )
        val trendingSuccess = com.example.model.SearchResultsState.Success(
            items = listOf(item),
            isTrending = true
        )
        val regularSuccess = com.example.model.SearchResultsState.Success(
            items = listOf(item)
        )

        assertTrue(trendingSuccess.isTrending)
        assertTrue(!regularSuccess.isTrending)
        assertTrue(
            !service.isAllowedSeriesShow(
                type = "Animation",
                language = "Japanese",
                genres = listOf("Action", "Anime"),
                title = "Solo Leveling",
                premieredYear = 2024,
                aniListAnimeSeries = emptyList()
            )
        )
        assertTrue(
            service.isAllowedMovieItem(
                kind = "feature-movie",
                primaryGenreName = "Sci-Fi & Fantasy",
                artistName = "Denis Villeneuve",
                title = "Dune: Part Two",
                releaseYear = 2024,
                description = "Paul Atreides unites with the Fremen.",
                aniListAnimeMovies = emptyList()
            )
        )
    }

    @Test
    fun mediaNewsModels_storeReleaseAndArticleMetadataCleanly() {
        val article = com.example.model.MediaNewsArticle(
            title = "Solo Leveling Season 3 Update",
            source = "AnimeNewsNetwork",
            publishedAt = "13 Dec 2026",
            summary = "Production committee teaser.",
            url = "https://www.animenewsnetwork.com/news/solo-leveling-s3"
        )
        val info = com.example.model.MediaNewsInfo(
            title = "Solo Leveling",
            category = MediaCategory.ANIME,
            posterUrl = "https://example.com/solo.jpg",
            statusLabel = "Currently Airing",
            releaseDateLabel = "6 Jan 2024",
            nextEpisodeLabel = "Episode 13 • 20 Dec 2026",
            nextEpisodeCountdown = "In 6d 4h",
            scheduleOrRuntimeLabel = "TV • 13 Episodes",
            overview = "Sung Jinwoo levels up.",
            articles = listOf(article)
        )
        val state = com.example.model.MediaNewsState.Success(info)
        assertEquals("Solo Leveling", state.info.title)
        assertEquals("In 6d 4h", state.info.nextEpisodeCountdown)
        assertEquals(1, state.info.articles.size)
    }

    @Test
    fun posterCardBackTracker_defaultsToThreeSeasonsAndFormatsValuesCleanly() {
        val freshCard = PosterCard(id = "c1", title = "Attack on Titan")
        assertEquals(1, freshCard.safeActiveSeason)
        assertEquals(3, freshCard.safeSeasonCount)
        assertEquals("Season 1", freshCard.seasonTitle)
        assertEquals(0, freshCard.currentEpisode)
        assertEquals(null, freshCard.formattedRating)

        val trackedCard = freshCard.copy(
            activeSeason = 2,
            seasonEpisodes = mapOf(1 to 25, 2 to 12, 3 to 22),
            rating = 9.5f,
            oneLineNote = "Season 2 betrayal reveal is legendary"
        )
        assertEquals("Season 2", trackedCard.seasonTitle)
        assertEquals(12, trackedCard.currentEpisode)
        assertEquals("9.5", trackedCard.formattedRating)
        assertEquals("8", com.example.model.formatCardRating(8.0f))
        assertEquals(null, com.example.model.formatCardRating(0f))
        assertEquals(
            "Line one Line two",
            com.example.model.sanitizeOneLineNote("  Line one\n\nLine\ttwo  ")
        )
    }

    @Test
    fun mediaNewsService_cleanPlainTextDecodesNamedAndNumericEntities() {
        val newsService = com.example.data.MediaNewsService()
        val raw = "<p>Don&#8217;t miss &ldquo;Season 2&rdquo; &mdash; Ep&#x2019;s finale &amp; recap&hellip;</p>"
        assertEquals(
            "Don’t miss “Season 2” — Ep’s finale & recap…",
            newsService.cleanPlainText(raw)
        )
    }

    @Test
    fun mediaCategory_musicUsesOneToOneRatioAndOthersUseTwoThreeRatio() {
        assertEquals(1f, MediaCategory.MUSIC.cardAspectRatio, 0.0001f)
        assertEquals(2f / 3f, MediaCategory.ANIME.cardAspectRatio, 0.0001f)
        assertEquals(2f / 3f, MediaCategory.SERIES.cardAspectRatio, 0.0001f)
        assertEquals(2f / 3f, MediaCategory.MOVIE.cardAspectRatio, 0.0001f)
        assertEquals(2f / 3f, MediaCategory.ANIMATED.cardAspectRatio, 0.0001f)
    }

    @Test
    fun musicPlaybackMonitor_parsesSharedTextFiltersSourcesAndBuildsStableTrackKeys() {
        assertTrue(MusicPlaybackMonitor.isMusicSourceAllowed("com.spotify.music"))
        assertTrue(MusicPlaybackMonitor.isMusicSourceAllowed("com.google.android.apps.youtube.music"))
        assertTrue(MusicPlaybackMonitor.isMusicSourceAllowed("com.jio.media.jiobeats"))
        assertFalse(MusicPlaybackMonitor.isMusicSourceAllowed("com.google.android.youtube"))
        assertFalse(MusicPlaybackMonitor.isMusicSourceAllowed("com.netflix.mediaclient"))
        assertFalse(MusicPlaybackMonitor.isMusicSourceAllowed("com.whatsapp"))
        assertFalse(MusicPlaybackMonitor.isMusicSourceAllowed("com.example"))

        assertEquals("", MusicPlaybackMonitor.cleanTrackField("<unknown>"))
        assertEquals("", MusicPlaybackMonitor.cleanTrackField("null"))
        assertEquals("Blinding Lights", MusicPlaybackMonitor.cleanTrackField("  Blinding   Lights "))

        assertEquals(
            "music_track_blindinglights_theweeknd",
            MusicPlaybackMonitor.buildMusicTrackKey("Blinding Lights", "The Weeknd")
        )
        assertEquals(
            "music_track_blindinglights",
            MusicPlaybackMonitor.buildMusicTrackKey("Blinding Lights", "")
        )

        val sharedTrack = MusicPlaybackMonitor.parsePlainSharedText(
            "Listen to Kesariya - Arijit Singh https://open.spotify.com/track/123abc"
        )
        assertTrue(sharedTrack != null)
        assertEquals("Kesariya", sharedTrack!!.title)
        assertEquals("Arijit Singh", sharedTrack.artist)

        val ogTrack = MusicPlaybackMonitor.parseOpenGraphHtml(
            """
                <html><head>
                  <meta property="og:title" content="Starboy - The Weeknd | Spotify" />
                  <meta property="og:image" content="https://i.scdn.co/image/starboy640.jpg" />
                </head></html>
            """.trimIndent()
        )
        assertTrue(ogTrack != null)
        assertEquals("Starboy", ogTrack!!.title)
        assertEquals("The Weeknd", ogTrack.artist)
        assertEquals("https://i.scdn.co/image/starboy640.jpg", ogTrack.artworkUrl)
    }

    @Test
    fun musicSearchService_enforcesOneToOneSquareArtworkUrls() {
        val service = PosterSearchService()
        assertEquals(
            "https://is1-ssl.mzstatic.com/image/thumb/Music/600x600bb.jpg",
            service.formatSquareMusicArtworkUrl("http://is1-ssl.mzstatic.com/image/thumb/Music/100x100bb.jpg")
        )
        assertEquals(
            "https://is1-ssl.mzstatic.com/image/thumb/Music115/600x600bb.jpg",
            service.formatSquareMusicArtworkUrl("https://is1-ssl.mzstatic.com/image/thumb/Music115/300x300bb.jpg")
        )
        assertEquals("", service.formatSquareMusicArtworkUrl("ftp://example.com/art.jpg"))
    }

    @Test
    fun musicSectionTheme_matchesChartreuseLimeSilkPalette() {
        val darkMusic = com.example.ui.theme.sectionThemeFor(
            MediaCategory.MUSIC,
            com.example.model.AppThemeMode.DARK
        )
        val lightMusic = com.example.ui.theme.sectionThemeFor(
            MediaCategory.MUSIC,
            com.example.model.AppThemeMode.LIGHT
        )
        assertEquals(com.example.ui.theme.MusicLime, darkMusic.accentFill)
        assertEquals(com.example.ui.theme.MusicLimeOutline, darkMusic.cardOutline)
        assertEquals(com.example.ui.theme.MusicOliveGlow, darkMusic.cardOutlineSecondary)
        assertEquals(com.example.ui.theme.MusicOliveDeep, darkMusic.deepContainer)

        assertEquals(com.example.ui.theme.MusicLime, lightMusic.accentFill)
        assertEquals(com.example.ui.theme.MusicLimeOutline, lightMusic.cardOutline)
        assertEquals(com.example.ui.theme.LightMusicScreenBg, lightMusic.screenBg)
        assertEquals(com.example.ui.theme.LightMusicTint, lightMusic.accentTint)
    }

    @Test
    fun tasteAuraCalculator_computesAllFiveSectionsGlobalPercentileAndAuraLines() {
        val emptyAura = com.example.widget.TasteAuraCalculator.calculate(
            categories = emptyMap(),
            userProfile = com.example.model.UserProfile(firstName = "Raghav", lastName = "Sharma", isRegistered = true),
            language = com.example.model.AppLanguage.ENGLISH
        )
        assertEquals(0, emptyAura.totalCards)
        assertEquals(100f, emptyAura.topPercent, 0.01f)
        assertEquals(com.example.widget.AuraTier.INITIATE, emptyAura.tier)
        assertEquals(5, emptyAura.sections.size)

        val richCategories = mapOf(
            MediaCategory.ANIME to CategoryCollection(
                favorites = listOf(
                    PosterCard(id = "a1", title = "Attack on Titan", frontPath = "/tmp/a1.jpg", seasonEpisodes = mapOf(1 to 25), rating = 9.5f),
                    PosterCard(id = "a2", title = "Death Note", frontPath = "/tmp/a2.jpg", seasonEpisodes = mapOf(1 to 37), rating = 9.0f)
                ),
                watching = listOf(
                    PosterCard(id = "a3", title = "Solo Leveling", frontPath = "/tmp/a3.jpg", seasonEpisodes = mapOf(1 to 12))
                )
            ),
            MediaCategory.SERIES to CategoryCollection(
                favorites = listOf(PosterCard(id = "s1", title = "Dark", frontPath = "/tmp/s1.jpg", seasonEpisodes = mapOf(1 to 26), rating = 9.5f)),
                watching = listOf(PosterCard(id = "s2", title = "Severance", frontPath = "/tmp/s2.jpg", seasonEpisodes = mapOf(1 to 9)))
            ),
            MediaCategory.MOVIE to CategoryCollection(
                favorites = listOf(PosterCard(id = "m1", title = "Interstellar", frontPath = "/tmp/m1.jpg", rating = 10f)),
                watching = listOf(PosterCard(id = "m2", title = "Dune: Part Two", frontPath = "/tmp/m2.jpg"))
            ),
            MediaCategory.ANIMATED to CategoryCollection(
                favorites = listOf(PosterCard(id = "an1", title = "Spider-Verse", frontPath = "/tmp/an1.jpg", rating = 9.5f))
            ),
            MediaCategory.MUSIC to CategoryCollection(
                favorites = listOf(PosterCard(id = "mu1", title = "Starboy", frontPath = "/tmp/mu1.jpg", seasonEpisodes = mapOf(1 to 42), rating = 9.0f)),
                watching = listOf(PosterCard(id = "mu2", title = "Kesariya", frontPath = "/tmp/mu2.jpg", seasonEpisodes = mapOf(1 to 18)))
            )
        )

        val richEn = com.example.widget.TasteAuraCalculator.calculate(
            categories = richCategories,
            userProfile = com.example.model.UserProfile(firstName = "Raghav", lastName = "Sharma", isRegistered = true),
            language = com.example.model.AppLanguage.ENGLISH,
            benchmark = com.example.widget.InternetBenchmarkSnapshot(isLiveSynced = true, globalMeanScore = 7.4f, sampleReferenceTitle = "Attack on Titan")
        )
        assertEquals("Raghav Sharma", richEn.displayName)
        assertEquals(6, richEn.totalFavorites)
        assertEquals(4, richEn.totalExperience)
        assertEquals(10, richEn.totalCards)
        assertEquals(5, richEn.activeSectionsCount)
        assertTrue(richEn.topPercent in 0.3f..10.0f)
        assertTrue(richEn.aheadOfPercent > 89f)
        assertTrue(richEn.auraHeadline.isNotBlank())
        assertTrue(richEn.isLiveInternetSynced)

        val musicSec = richEn.sections.first { it.category == MediaCategory.MUSIC }
        assertEquals(1, musicSec.favoritesCount)
        assertEquals(1, musicSec.experienceCount)
        assertEquals(60, musicSec.progressCount)

        val richHi = com.example.widget.TasteAuraCalculator.calculate(
            categories = richCategories,
            userProfile = com.example.model.UserProfile(firstName = "Raghav", lastName = "Sharma", isRegistered = true),
            language = com.example.model.AppLanguage.HINGLISH,
            auraStyle = com.example.widget.WidgetAuraStyle.CONFIDENT
        )
        assertTrue(richHi.topPercentLabel.contains("Top"))
        assertTrue(richHi.globalComparisonLine.contains("internet", ignoreCase = true))
    }

    @Test
    fun backupCryptoEngine_encryptsWithAppKeyAndCustomPasswordAndRejectsTampering() {
        val samplePayload = """{"format":"my_exp_backup","schemaVersion":3,"totalCardsCount":4}"""
            .toByteArray(Charsets.UTF_8)

        // 1. Auto app-key AES-256-GCM round-trip
        val appEncrypted = com.example.data.BackupCryptoEngine.encrypt(samplePayload)
        assertEquals(
            com.example.data.BackupEnvelopeType.ENCRYPTED_APP_KEY,
            com.example.data.BackupCryptoEngine.inspectEnvelope(appEncrypted)
        )
        val appDecrypted = com.example.data.BackupCryptoEngine.decrypt(appEncrypted)
        assertTrue(appDecrypted is com.example.data.BackupDecryptResult.Success)
        assertTrue(
            (appDecrypted as com.example.data.BackupDecryptResult.Success)
                .plainZipBytes
                .contentEquals(samplePayload)
        )

        // 2. Custom passphrase AES-256-GCM round-trip + wrong-password detection
        val passEncrypted = com.example.data.BackupCryptoEngine.encrypt(samplePayload, "RaghavVault@2026")
        assertEquals(
            com.example.data.BackupEnvelopeType.ENCRYPTED_PASSWORD,
            com.example.data.BackupCryptoEngine.inspectEnvelope(passEncrypted)
        )
        assertTrue(
            com.example.data.BackupCryptoEngine.decrypt(passEncrypted, "")
                is com.example.data.BackupDecryptResult.WrongPassword
        )
        assertTrue(
            com.example.data.BackupCryptoEngine.decrypt(passEncrypted, "wrong_pass")
                is com.example.data.BackupDecryptResult.WrongPassword
        )
        val passSuccess = com.example.data.BackupCryptoEngine.decrypt(passEncrypted, "RaghavVault@2026")
        assertTrue(passSuccess is com.example.data.BackupDecryptResult.Success)
        assertTrue(
            (passSuccess as com.example.data.BackupDecryptResult.Success)
                .plainZipBytes
                .contentEquals(samplePayload)
        )

        // 3. Ciphertext bit-flip or header flag tampering is rejected by GCM authentication tag / AAD
        val tamperedCipher = passEncrypted.copyOf()
        tamperedCipher[tamperedCipher.lastIndex] = (tamperedCipher[tamperedCipher.lastIndex].toInt() xor 0xFF).toByte()
        assertFalse(
            com.example.data.BackupCryptoEngine.decrypt(tamperedCipher, "RaghavVault@2026")
                is com.example.data.BackupDecryptResult.Success
        )

        val tamperedHeader = passEncrypted.copyOf()
        tamperedHeader[12] = 0x00 // Attempt to downgrade custom-password flag to app-key flag
        assertTrue(
            com.example.data.BackupCryptoEngine.decrypt(tamperedHeader)
                is com.example.data.BackupDecryptResult.InvalidOrCorrupted
        )

        // 4. Legacy PK ZIP header detection passes bytes through unchanged
        val legacyZipStub = byteArrayOf(0x50, 0x4B, 0x03, 0x04, 0x14, 0x00)
        assertEquals(
            com.example.data.BackupEnvelopeType.LEGACY_ZIP,
            com.example.data.BackupCryptoEngine.inspectEnvelope(legacyZipStub)
        )
        val legacyOut = com.example.data.BackupCryptoEngine.decrypt(legacyZipStub)
        assertTrue(legacyOut is com.example.data.BackupDecryptResult.Success)
        assertEquals(
            com.example.data.BackupEnvelopeType.LEGACY_ZIP,
            (legacyOut as com.example.data.BackupDecryptResult.Success).envelopeType
        )

        // 5. SHA-256 digest consistency
        val digestA = com.example.data.BackupCryptoEngine.sha256Hex(samplePayload)
        val digestB = com.example.data.BackupCryptoEngine.sha256Hex(samplePayload)
        assertEquals(64, digestA.length)
        assertEquals(digestA, digestB)
    }

    @Test
    fun bannerGradientExtractor_extractsMultiStopPaletteAndMaintainsContrast() {
        // 1. Vibrant dual-tone banner (warm crimson-orange + deep cyan-blue accents)
        val dualPixels = IntArray(400) { idx ->
            if (idx < 260) 0xFFE63946.toInt() else 0xFF1D84B5.toInt()
        }
        val dualPalette = com.example.ui.theme.BannerGradientExtractor.extractPaletteFromPixels(
            pixels = dualPixels,
            fallbackCategory = MediaCategory.ANIME,
            isFromBanner = true
        )
        assertTrue(dualPalette.isFromBanner)
        assertTrue(dualPalette.primaryColorInt != dualPalette.secondaryColorInt)
        assertTrue(dualPalette.secondaryColorInt != dualPalette.tertiaryColorInt)
        // darkAccent must be legible on white widget surface (WCAG ~4.5:1 -> relative luminance <= 0.185)
        val darkLuma = com.example.ui.theme.BannerGradientExtractor.relativeLuminance(dualPalette.darkAccentColorInt)
        assertTrue("Expected darkAccent luminance <= 0.185, got $darkLuma", darkLuma <= 0.185f)

        // 2. Monochrome / noir banner safely blends with category aura
        val monoPixels = IntArray(200) { 0xFF1A1A1A.toInt() }
        val monoPalette = com.example.ui.theme.BannerGradientExtractor.extractPaletteFromPixels(
            pixels = monoPixels,
            fallbackCategory = MediaCategory.SERIES,
            isFromBanner = true
        )
        assertTrue(monoPalette.isFromBanner)
        assertTrue(monoPalette.primaryColorInt != monoPalette.tertiaryColorInt)

        // 3. Empty pixel fallback uses category palette cleanly
        val emptyPalette = com.example.ui.theme.BannerGradientExtractor.extractPaletteFromPixels(
            pixels = IntArray(0),
            fallbackCategory = MediaCategory.MUSIC,
            isFromBanner = true
        )
        assertFalse(emptyPalette.isFromBanner)
        assertEquals(
            com.example.ui.theme.BannerGradientExtractor.fallbackPaletteForCategory(MediaCategory.MUSIC).primaryColorInt,
            emptyPalette.primaryColorInt
        )
    }
}
