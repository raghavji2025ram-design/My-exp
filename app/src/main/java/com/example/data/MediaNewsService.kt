package com.example.data

import com.example.model.MediaCategory
import com.example.model.MediaNewsArticle
import com.example.model.MediaNewsInfo
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import org.json.JSONArray
import org.json.JSONObject
import org.xmlpull.v1.XmlPullParser
import org.xmlpull.v1.XmlPullParserFactory
import java.io.BufferedReader
import java.io.InputStreamReader
import java.io.OutputStreamWriter
import java.io.StringReader
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone
import kotlin.math.abs

/**
 * Fetches live release status, upcoming episode / sequel air dates, schedule info,
 * and latest news articles for Anime, Series, Movie, and Animated cards using public HTTPS APIs.
 */
class MediaNewsService {

    private data class CachedNews(
        val info: MediaNewsInfo,
        val storedAtMs: Long
    )

    internal data class ReleaseDetails(
        val statusLabel: String,
        val releaseDateLabel: String,
        val nextEpisodeLabel: String? = null,
        val nextEpisodeCountdown: String? = null,
        val scheduleOrRuntimeLabel: String? = null,
        val overview: String? = null,
        val extraArticles: List<MediaNewsArticle> = emptyList(),
        val resolvedPosterUrl: String? = null
    )

    private val networkPoolScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val cacheLock = Any()

    private val newsCache = object : LinkedHashMap<String, CachedNews>(24, 0.75f, true) {
        override fun removeEldestEntry(
            eldest: MutableMap.MutableEntry<String, CachedNews>
        ): Boolean = size > MAX_CACHE_ENTRIES
    }

    suspend fun fetchMediaNews(
        title: String,
        category: MediaCategory,
        sourceResultId: String? = null,
        releaseYear: String? = null,
        posterUrl: String? = null
    ): Result<MediaNewsInfo> = withContext(Dispatchers.IO) {
        val cleanTitle = title.trim()
        if (cleanTitle.isEmpty()) {
            return@withContext Result.failure(IllegalArgumentException("Blank title"))
        }

        val cacheKey = "${category.name}|${cleanTitle.lowercase()}|${releaseYear.orEmpty()}"
        val now = System.currentTimeMillis()
        synchronized(cacheLock) {
            val cached = newsCache[cacheKey]
            if (cached != null && now - cached.storedAtMs < NEWS_CACHE_TTL_MS) {
                val updated = if (posterUrl != null && cached.info.posterUrl == null) {
                    cached.info.copy(posterUrl = posterUrl)
                } else {
                    cached.info
                }
                return@withContext Result.success(updated)
            }
        }

        try {
            val info = coroutineScope {
                val detailsDeferred = async {
                    withBoundedIo<Result<ReleaseDetails?>>(4_500L, Result.failure(IllegalStateException("Timeout"))) {
                        runCatching {
                            when (category) {
                                MediaCategory.ANIME -> fetchAnimeDetails(cleanTitle, sourceResultId)
                                MediaCategory.SERIES -> fetchSeriesDetails(cleanTitle, sourceResultId)
                                MediaCategory.MOVIE -> fetchMovieDetails(cleanTitle, releaseYear)
                                MediaCategory.ANIMATED -> fetchAnimatedDetails(cleanTitle, sourceResultId, releaseYear)
                                MediaCategory.MUSIC -> fetchMusicDetails(cleanTitle, releaseYear)
                            }
                        }
                    }
                }
                val rssDeferred = async {
                    withBoundedIo<Result<List<MediaNewsArticle>>>(4_000L, Result.failure(IllegalStateException("Timeout"))) {
                        runCatching { fetchGoogleNewsRss(cleanTitle, category) }
                    }
                }

                val detailsAttempt = detailsDeferred.await()
                val rssAttempt = rssDeferred.await()
                val details = detailsAttempt.getOrNull()
                val rssArticles = rssAttempt.getOrNull().orEmpty()

                if (details == null && rssAttempt.isFailure) {
                    throw (rssAttempt.exceptionOrNull()
                        ?: detailsAttempt.exceptionOrNull()
                        ?: IllegalStateException("News fetch failed"))
                }

                val mergedArticles = ((details?.extraArticles.orEmpty()) + rssArticles)
                    .distinctBy { it.title.lowercase().trim() }
                    .take(8)

                val fallbackRelease = releaseYear?.takeIf { it.isNotBlank() } ?: "Latest Check"
                MediaNewsInfo(
                    title = cleanTitle,
                    category = category,
                    posterUrl = posterUrl ?: details?.resolvedPosterUrl,
                    statusLabel = details?.statusLabel?.takeIf { it.isNotBlank() }
                        ?: categoryDefaultStatus(category),
                    releaseDateLabel = details?.releaseDateLabel?.takeIf { it.isNotBlank() }
                        ?: fallbackRelease,
                    nextEpisodeLabel = details?.nextEpisodeLabel,
                    nextEpisodeCountdown = details?.nextEpisodeCountdown,
                    scheduleOrRuntimeLabel = details?.scheduleOrRuntimeLabel,
                    overview = details?.overview?.takeIf { it.isNotBlank() },
                    articles = mergedArticles
                )
            }

            synchronized(cacheLock) {
                newsCache[cacheKey] = CachedNews(info, System.currentTimeMillis())
            }
            Result.success(info)
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    private suspend fun <T> withBoundedIo(
        timeoutMs: Long,
        fallback: T,
        block: suspend () -> T
    ): T {
        val deferred = networkPoolScope.async {
            runCatching { block() }.getOrDefault(fallback)
        }
        return withTimeoutOrNull(timeoutMs) { deferred.await() } ?: fallback
    }

    private suspend fun fetchAnimeDetails(
        title: String,
        sourceResultId: String?
    ): ReleaseDetails? = coroutineScope {
        val aniListId = sourceResultId?.removePrefix("anilist_")
            ?.takeIf { sourceResultId.startsWith("anilist_") }
            ?.toIntOrNull()
        val directMalId = sourceResultId?.removePrefix("jikan_")
            ?.takeIf { sourceResultId.startsWith("jikan_") }
            ?.toIntOrNull()

        val graphqlQuery = if (aniListId != null) {
            """
            query (${'$'}id: Int) {
              Media(id: ${'$'}id, type: ANIME) {
                idMal
                format
                status
                episodes
                season
                seasonYear
                description(asHtml: false)
                coverImage { extraLarge large }
                startDate { year month day }
                endDate { year month day }
                nextAiringEpisode { episode airingAt timeUntilAiring }
                relations {
                  edges {
                    relationType
                    node {
                      type
                      format
                      status
                      startDate { year month day }
                      title { english romaji }
                    }
                  }
                }
              }
            }
            """.trimIndent()
        } else {
            """
            query (${'$'}search: String) {
              Media(search: ${'$'}search, type: ANIME, sort: [SEARCH_MATCH, POPULARITY_DESC]) {
                idMal
                format
                status
                episodes
                season
                seasonYear
                description(asHtml: false)
                coverImage { extraLarge large }
                startDate { year month day }
                endDate { year month day }
                nextAiringEpisode { episode airingAt timeUntilAiring }
                relations {
                  edges {
                    relationType
                    node {
                      type
                      format
                      status
                      startDate { year month day }
                      title { english romaji }
                    }
                  }
                }
              }
            }
            """.trimIndent()
        }

        val payload = JSONObject().apply {
            put("query", graphqlQuery)
            put(
                "variables",
                JSONObject().apply {
                    if (aniListId != null) put("id", aniListId) else put("search", title)
                }
            )
        }

        val responseText = httpPostJson("https://graphql.anilist.co", payload.toString())
        val media = JSONObject(responseText)
            .optJSONObject("data")
            ?.optJSONObject("Media") ?: return@coroutineScope null

        val resolvedMalId = directMalId ?: media.optInt("idMal", 0).takeIf { it > 0 }
        val jikanNewsDeferred = if (resolvedMalId != null) {
            async {
                withBoundedIo(2_400L, emptyList()) {
                    parseJikanAnimeNews(httpGet("https://api.jikan.moe/v4/anime/$resolvedMalId/news"))
                }
            }
        } else {
            null
        }

        val statusRaw = media.optString("status")
        val statusLabel = when (statusRaw) {
            "RELEASING" -> "Currently Airing"
            "NOT_YET_RELEASED" -> "Upcoming"
            "FINISHED" -> "Completed"
            "HIATUS" -> "On Hiatus"
            "CANCELLED" -> "Cancelled"
            else -> "Anime"
        }

        val startDateStr = formatFuzzyDate(media.optJSONObject("startDate"))
        val endDateStr = formatFuzzyDate(media.optJSONObject("endDate"))
        val seasonYear = media.optInt("seasonYear", 0).takeIf { it > 0 }
        val releaseDateLabel = when {
            startDateStr != null && endDateStr != null && statusRaw == "FINISHED" -> "$startDateStr – $endDateStr"
            startDateStr != null -> startDateStr
            seasonYear != null -> seasonYear.toString()
            else -> "TBA"
        }

        val nextEpObj = media.optJSONObject("nextAiringEpisode")
        var nextEpisodeLabel: String? = null
        var nextEpisodeCountdown: String? = null

        if (nextEpObj != null) {
            val epNum = nextEpObj.optInt("episode", 0)
            val airingAtSec = nextEpObj.optLong("airingAt", 0L)
            val remainingSec = nextEpObj.optLong("timeUntilAiring", 0L)
            if (epNum > 0) {
                val datePart = if (airingAtSec > 0L) formatEpochDate(airingAtSec) else "Upcoming"
                nextEpisodeLabel = "Episode $epNum • $datePart"
                if (remainingSec > 0L) {
                    nextEpisodeCountdown = formatCountdown(remainingSec)
                }
            }
        } else {
            // Look for upcoming sequel / next season announcement
            val relEdges = media.optJSONObject("relations")?.optJSONArray("edges")
            if (relEdges != null) {
                for (i in 0 until relEdges.length()) {
                    val edge = relEdges.optJSONObject(i) ?: continue
                    if (edge.optString("relationType") != "SEQUEL") continue
                    val node = edge.optJSONObject("node") ?: continue
                    if (!node.optString("type").equals("ANIME", ignoreCase = true)) continue
                    val nodeStatus = node.optString("status")
                    if (nodeStatus == "NOT_YET_RELEASED" || nodeStatus == "RELEASING") {
                        val seqTitleObj = node.optJSONObject("title")
                        val seqTitle = seqTitleObj?.optString("english")
                            ?.takeIf { it.isNotBlank() && it != "null" }
                            ?: seqTitleObj?.optString("romaji")?.takeIf { it.isNotBlank() && it != "null" }
                            ?: "Sequel"
                        val seqDate = formatFuzzyDate(node.optJSONObject("startDate")) ?: "Date TBA"
                        nextEpisodeLabel = "Sequel: $seqTitle ($seqDate)"
                        nextEpisodeCountdown = if (nodeStatus == "RELEASING") "Airing Now" else "Announced"
                        break
                    }
                }
            }
        }

        val episodesCount = media.optInt("episodes", 0).takeIf { it > 0 }
        val seasonName = media.optString("season").takeIf { it.isNotBlank() && it != "null" }
            ?.lowercase()
            ?.replaceFirstChar { it.uppercaseChar() }
        val formatLabel = media.optString("format").takeIf { it.isNotBlank() && it != "null" }
        val scheduleParts = buildList {
            formatLabel?.let(::add)
            episodesCount?.let { add("$it Episodes") }
            if (seasonName != null && seasonYear != null) add("$seasonName $seasonYear")
        }

        val coverObj = media.optJSONObject("coverImage")
        val resolvedPoster = coverObj?.optString("extraLarge")?.takeIf { it.startsWith("https://") }
            ?: coverObj?.optString("large")?.takeIf { it.startsWith("https://") }
        val cleanOverview = cleanPlainText(media.optString("description")).take(320).takeIf { it.isNotBlank() }

        ReleaseDetails(
            statusLabel = statusLabel,
            releaseDateLabel = releaseDateLabel,
            nextEpisodeLabel = nextEpisodeLabel,
            nextEpisodeCountdown = nextEpisodeCountdown,
            scheduleOrRuntimeLabel = scheduleParts.joinToString(" • ").ifBlank { null },
            overview = cleanOverview,
            extraArticles = jikanNewsDeferred?.await().orEmpty(),
            resolvedPosterUrl = resolvedPoster
        )
    }

    private fun fetchSeriesDetails(
        title: String,
        sourceResultId: String?
    ): ReleaseDetails? {
        val directShowId = sourceResultId?.removePrefix("tvmaze_anim_")
            ?.removePrefix("tvmaze_")
            ?.takeIf { sourceResultId.startsWith("tvmaze_") }
            ?.toIntOrNull()

        val jsonText = if (directShowId != null) {
            httpGet("https://api.tvmaze.com/shows/$directShowId?embed[]=nextepisode&embed[]=previousepisode")
        } else {
            val encoded = URLEncoder.encode(title, "UTF-8")
            httpGet("https://api.tvmaze.com/singlesearch/shows?q=$encoded&embed[]=nextepisode&embed[]=previousepisode")
        }
        return parseTvMazeShowDetails(jsonText)
    }

    internal fun parseTvMazeShowDetails(responseText: String): ReleaseDetails? {
        val show = JSONObject(responseText)
        val statusRaw = show.optString("status").takeIf { it.isNotBlank() && it != "null" } ?: "Series"
        val premieredRaw = show.optString("premiered").takeIf { it.isNotBlank() && it != "null" }
        val endedRaw = show.optString("ended").takeIf { it.isNotBlank() && it != "null" }
        val premieredFormatted = premieredRaw?.let(::formatIsoDate)
        val endedFormatted = endedRaw?.let(::formatIsoDate)

        val releaseDateLabel = when {
            premieredFormatted != null && endedFormatted != null -> "$premieredFormatted – $endedFormatted"
            premieredFormatted != null -> premieredFormatted
            else -> "TBA"
        }

        val embedded = show.optJSONObject("_embedded")
        val nextEp = embedded?.optJSONObject("nextepisode")
        val prevEp = embedded?.optJSONObject("previousepisode")

        var nextEpisodeLabel: String? = null
        var nextEpisodeCountdown: String? = null

        if (nextEp != null) {
            val season = nextEp.optInt("season", 0)
            val number = nextEp.optInt("number", 0)
            val epName = nextEp.optString("name").takeIf { it.isNotBlank() && it != "null" }
            val airdate = nextEp.optString("airdate").takeIf { it.isNotBlank() && it != "null" }
            val airstamp = nextEp.optString("airstamp").takeIf { it.isNotBlank() && it != "null" }

            val epTag = if (season > 0 && number > 0) "S${season}E${number}" else "Next Episode"
            val namePart = if (epName != null) " \"$epName\"" else ""
            val datePart = airdate?.let(::formatIsoDate) ?: "TBA"
            nextEpisodeLabel = "$epTag$namePart • $datePart"

            val remainingSec = computeSecondsUntilIso(airstamp ?: airdate)
            if (remainingSec != null && remainingSec >= 0L) {
                nextEpisodeCountdown = formatCountdown(remainingSec)
            }
        } else if (prevEp != null) {
            val season = prevEp.optInt("season", 0)
            val number = prevEp.optInt("number", 0)
            val airdate = prevEp.optString("airdate").takeIf { it.isNotBlank() && it != "null" }
            val epTag = if (season > 0 && number > 0) "S${season}E${number}" else "Last Episode"
            val datePart = airdate?.let(::formatIsoDate) ?: ""
            nextEpisodeLabel = if (datePart.isNotBlank()) "Last Aired: $epTag • $datePart" else "Last Aired: $epTag"
            if (statusRaw.equals("Running", ignoreCase = true)) {
                nextEpisodeCountdown = "Between Seasons"
            }
        }

        val networkName = show.optJSONObject("network")?.optString("name")?.takeIf { it.isNotBlank() && it != "null" }
            ?: show.optJSONObject("webChannel")?.optString("name")?.takeIf { it.isNotBlank() && it != "null" }
        val schedObj = show.optJSONObject("schedule")
        val schedTime = schedObj?.optString("time")?.takeIf { it.isNotBlank() }
        val daysArr = schedObj?.optJSONArray("days")
        val daysList = buildList {
            if (daysArr != null) {
                for (i in 0 until daysArr.length()) {
                    daysArr.optString(i).takeIf { it.isNotBlank() }?.let(::add)
                }
            }
        }
        val schedText = buildString {
            if (daysList.isNotEmpty()) append(daysList.joinToString(", "))
            if (schedTime != null) {
                if (isNotEmpty()) append(" at ")
                append(schedTime)
            }
        }.ifBlank { null }

        val scheduleOrRuntimeLabel = listOfNotNull(networkName, schedText).joinToString(" • ").ifBlank { null }
        val overview = cleanPlainText(show.optString("summary")).take(320).takeIf { it.isNotBlank() }
        val resolvedPoster = show.optJSONObject("image")?.optString("original")
            ?.replace("http://", "https://")
            ?.takeIf { it.startsWith("https://") }

        return ReleaseDetails(
            statusLabel = statusRaw,
            releaseDateLabel = releaseDateLabel,
            nextEpisodeLabel = nextEpisodeLabel,
            nextEpisodeCountdown = nextEpisodeCountdown,
            scheduleOrRuntimeLabel = scheduleOrRuntimeLabel,
            overview = overview,
            resolvedPosterUrl = resolvedPoster
        )
    }

    private suspend fun fetchMovieDetails(
        title: String,
        releaseYear: String?
    ): ReleaseDetails? = coroutineScope {
        val itunesDef = async {
            withBoundedIo<JSONObject?>(2_600L, null) {
                val encoded = URLEncoder.encode(title, "UTF-8")
                val body = httpGet("https://itunes.apple.com/search?term=$encoded&country=US&media=movie&entity=movie&limit=8")
                val arr = JSONObject(body).optJSONArray("results") ?: return@withBoundedIo null
                val targetNorm = normalizeTitle(title)
                val targetYearInt = releaseYear?.toIntOrNull()
                var best: JSONObject? = null
                var bestScore = -1
                for (i in 0 until arr.length()) {
                    val obj = arr.optJSONObject(i) ?: continue
                    val name = obj.optString("trackName")
                    val norm = normalizeTitle(name)
                    if (norm.isEmpty()) continue
                    var score = when {
                        norm == targetNorm -> 10
                        norm.startsWith(targetNorm) || targetNorm.startsWith(norm) -> 5
                        else -> 0
                    }
                    if (score == 0) continue
                    val yr = obj.optString("releaseDate").take(4).toIntOrNull()
                    if (targetYearInt != null && yr != null && abs(targetYearInt - yr) <= 1) {
                        score += 6
                    }
                    if (score > bestScore) {
                        bestScore = score
                        best = obj
                    }
                }
                best
            }
        }
        val wikiDef = async {
            withBoundedIo<String?>(2_400L, null) {
                fetchWikipediaOverview("$title ${releaseYear.orEmpty()} film".trim())
            }
        }

        val itunesObj = itunesDef.await()
        val wikiOverview = wikiDef.await()
        if (itunesObj == null && wikiOverview == null) return@coroutineScope null

        val rawRelease = itunesObj?.optString("releaseDate")?.takeIf { it.length >= 10 }?.substring(0, 10)
        val releaseDateLabel = rawRelease?.let(::formatIsoDate)
            ?: releaseYear?.takeIf { it.isNotBlank() }
            ?: "TBA"

        val releaseSec = computeSecondsUntilIso(rawRelease)
        val statusLabel = when {
            releaseSec != null && releaseSec > 0L -> "Upcoming Release"
            rawRelease != null -> "Released"
            !releaseYear.isNullOrBlank() -> "Feature Movie"
            else -> "Movie"
        }
        val nextEpisodeLabel = if (releaseSec != null && releaseSec > 0L && rawRelease != null) {
            "Theatrical / Digital • ${formatIsoDate(rawRelease)}"
        } else {
            null
        }
        val nextEpisodeCountdown = if (releaseSec != null && releaseSec > 0L) {
            formatCountdown(releaseSec)
        } else {
            null
        }

        val runtimeMs = itunesObj?.optLong("trackTimeMillis", 0L) ?: 0L
        val runtimeLabel = if (runtimeMs > 60_000L) {
            val mins = (runtimeMs / 60_000L).toInt()
            val h = mins / 60
            val m = mins % 60
            if (h > 0) "${h}h ${m}m" else "${m}m"
        } else {
            null
        }
        val genre = itunesObj?.optString("primaryGenreName")?.takeIf { it.isNotBlank() }
        val director = itunesObj?.optString("artistName")?.takeIf { it.isNotBlank() }
        val scheduleOrRuntimeLabel = listOfNotNull(genre, runtimeLabel, director).joinToString(" • ").ifBlank { null }

        val itunesDesc = itunesObj?.optString("longDescription")
            ?.takeIf { it.isNotBlank() }
            ?: itunesObj?.optString("shortDescription")?.takeIf { it.isNotBlank() }
        val overview = cleanPlainText(itunesDesc ?: wikiOverview.orEmpty()).take(340).takeIf { it.isNotBlank() }
        val poster = itunesObj?.optString("artworkUrl100")
            ?.replace("http://", "https://")
            ?.replace(Regex("\\d+x\\d+bb"), "600x900bb")
            ?.takeIf { it.startsWith("https://") }

        ReleaseDetails(
            statusLabel = statusLabel,
            releaseDateLabel = releaseDateLabel,
            nextEpisodeLabel = nextEpisodeLabel,
            nextEpisodeCountdown = nextEpisodeCountdown,
            scheduleOrRuntimeLabel = scheduleOrRuntimeLabel,
            overview = overview,
            resolvedPosterUrl = poster
        )
    }

    private suspend fun fetchAnimatedDetails(
        title: String,
        sourceResultId: String?,
        releaseYear: String?
    ): ReleaseDetails? = coroutineScope {
        if (sourceResultId?.startsWith("tvmaze_anim_") == true) {
            return@coroutineScope fetchSeriesDetails(title, sourceResultId)
        }
        val movieDef = async {
            withBoundedIo<ReleaseDetails?>(3_200L, null) {
                runCatching { fetchMovieDetails(title, releaseYear) }.getOrNull()
            }
        }
        val showDef = async {
            withBoundedIo<ReleaseDetails?>(2_600L, null) {
                runCatching { fetchSeriesDetails(title, sourceResultId) }.getOrNull()
            }
        }
        val movieDetails = movieDef.await()
        val showDetails = showDef.await()
        when {
            showDetails?.nextEpisodeLabel != null -> showDetails
            movieDetails != null -> movieDetails
            else -> showDetails
        }
    }

    private suspend fun fetchMusicDetails(
        title: String,
        releaseYear: String?
    ): ReleaseDetails? = coroutineScope {
        val itunesDef = async {
            withBoundedIo<JSONObject?>(2_600L, null) {
                val encoded = URLEncoder.encode(title, "UTF-8")
                val body = httpGet("https://itunes.apple.com/search?term=$encoded&media=music&entity=song&limit=6")
                val arr = JSONObject(body).optJSONArray("results") ?: return@withBoundedIo null
                val targetNorm = normalizeTitle(title)
                var best: JSONObject? = arr.optJSONObject(0)
                for (i in 0 until arr.length()) {
                    val obj = arr.optJSONObject(i) ?: continue
                    val norm = normalizeTitle(obj.optString("trackName"))
                    if (norm == targetNorm) {
                        best = obj
                        break
                    }
                }
                best
            }
        }
        val wikiDef = async {
            withBoundedIo<String?>(2_400L, null) {
                fetchWikipediaOverview("$title song artist".trim())
            }
        }

        val trackObj = itunesDef.await()
        val wikiOverview = wikiDef.await()
        if (trackObj == null && wikiOverview == null) return@coroutineScope null

        val rawRelease = trackObj?.optString("releaseDate")?.takeIf { it.length >= 10 }?.substring(0, 10)
        val releaseDateLabel = rawRelease?.let(::formatIsoDate)
            ?: releaseYear?.takeIf { it.isNotBlank() }
            ?: "Single / Track"
        val artist = trackObj?.optString("artistName")?.takeIf { it.isNotBlank() }
        val album = trackObj?.optString("collectionName")?.takeIf { it.isNotBlank() }
        val genre = trackObj?.optString("primaryGenreName")?.takeIf { it.isNotBlank() }
        val durationMs = trackObj?.optLong("trackTimeMillis", 0L) ?: 0L
        val durationLabel = if (durationMs > 1_000L) {
            val totalSec = (durationMs / 1000L).toInt()
            val m = totalSec / 60
            val s = totalSec % 60
            String.format(Locale.US, "%d:%02d", m, s)
        } else {
            null
        }
        val scheduleOrRuntimeLabel = listOfNotNull(artist, album, genre, durationLabel)
            .joinToString(" • ")
            .ifBlank { null }
        val squareArtwork = trackObj?.optString("artworkUrl100")
            ?.replace("http://", "https://")
            ?.replace(Regex("\\d+x\\d+bb"), "600x600bb")
            ?.takeIf { it.startsWith("https://") }

        ReleaseDetails(
            statusLabel = "Music Track",
            releaseDateLabel = releaseDateLabel,
            nextEpisodeLabel = album?.let { "Album: $it" },
            nextEpisodeCountdown = durationLabel,
            scheduleOrRuntimeLabel = scheduleOrRuntimeLabel,
            overview = wikiOverview?.let(::cleanPlainText)?.take(320)?.takeIf { it.isNotBlank() },
            resolvedPosterUrl = squareArtwork
        )
    }

    private fun fetchWikipediaOverview(searchTerm: String): String? {
        val encSearch = URLEncoder.encode(searchTerm, "UTF-8")
        val searchJson = httpGet(
            "https://en.wikipedia.org/w/api.php?action=query&list=search&srsearch=$encSearch&srlimit=1&format=json&utf8=1",
            userAgent = WIKIMEDIA_USER_AGENT
        )
        val pageTitle = JSONObject(searchJson)
            .optJSONObject("query")
            ?.optJSONArray("search")
            ?.optJSONObject(0)
            ?.optString("title")
            ?.takeIf { it.isNotBlank() } ?: return null

        val encTitle = URLEncoder.encode(pageTitle, "UTF-8")
        val pageJson = httpGet(
            "https://en.wikipedia.org/w/api.php?action=query&titles=$encTitle&prop=extracts&exintro=1&explaintext=1&exsentences=3&format=json",
            userAgent = WIKIMEDIA_USER_AGENT
        )
        val pages = JSONObject(pageJson).optJSONObject("query")?.optJSONObject("pages") ?: return null
        val key = pages.keys().asSequence().firstOrNull() ?: return null
        return pages.optJSONObject(key)?.optString("extract")?.takeIf { it.isNotBlank() }
    }

    internal fun parseJikanAnimeNews(responseText: String): List<MediaNewsArticle> {
        val data = JSONObject(responseText).optJSONArray("data") ?: return emptyList()
        val list = ArrayList<MediaNewsArticle>(minOf(data.length(), 6))
        for (i in 0 until data.length()) {
            val item = data.optJSONObject(i) ?: continue
            val newsTitle = item.optString("title").takeIf { it.isNotBlank() } ?: continue
            val url = item.optString("url").takeIf { it.startsWith("https://") || it.startsWith("http://") } ?: continue
            val dateRaw = item.optString("date").takeIf { it.length >= 10 }?.substring(0, 10)
            val publishedAt = dateRaw?.let(::formatIsoDate) ?: "Recent"
            val author = item.optString("author_username").takeIf { it.isNotBlank() }
            val source = if (author != null) "MyAnimeList • $author" else "MyAnimeList"
            val excerpt = cleanPlainText(item.optString("excerpt")).take(160)
            list.add(
                MediaNewsArticle(
                    title = newsTitle,
                    source = source,
                    publishedAt = publishedAt,
                    summary = excerpt,
                    url = url
                )
            )
            if (list.size >= 5) break
        }
        return list
    }

    private fun fetchGoogleNewsRss(
        title: String,
        category: MediaCategory
    ): List<MediaNewsArticle> {
        val querySuffix = when (category) {
            MediaCategory.ANIME -> "anime news OR episode OR season release date"
            MediaCategory.SERIES -> "series news OR season OR episode release date"
            MediaCategory.MOVIE -> "movie news OR release date OR update"
            MediaCategory.ANIMATED -> "animated news OR release date"
            MediaCategory.MUSIC -> "song OR album OR music release OR tour"
        }
        val fullQuery = "\"$title\" $querySuffix"
        val encoded = URLEncoder.encode(fullQuery, "UTF-8")
        val url = "https://news.google.com/rss/search?q=$encoded&hl=en-IN&gl=IN&ceid=IN:en"
        val xmlText = httpGet(url, accept = "application/rss+xml, application/xml, text/xml")
        return parseGoogleNewsRss(xmlText)
    }

    internal fun parseGoogleNewsRss(xmlText: String): List<MediaNewsArticle> {
        val factory = XmlPullParserFactory.newInstance().apply {
            isNamespaceAware = false
        }
        val parser = factory.newPullParser()
        parser.setInput(StringReader(xmlText))

        val articles = ArrayList<MediaNewsArticle>(8)
        var insideItem = false
        var currentTag = ""
        var itemTitle = ""
        var itemLink = ""
        var itemPubDate = ""
        var itemSource = ""
        var itemDesc = ""

        var eventType = parser.eventType
        while (eventType != XmlPullParser.END_DOCUMENT) {
            when (eventType) {
                XmlPullParser.START_TAG -> {
                    currentTag = parser.name.orEmpty().lowercase(Locale.US)
                    if (currentTag == "item") {
                        insideItem = true
                        itemTitle = ""
                        itemLink = ""
                        itemPubDate = ""
                        itemSource = ""
                        itemDesc = ""
                    }
                }

                XmlPullParser.TEXT -> {
                    if (insideItem) {
                        val text = parser.text.orEmpty()
                        when (currentTag) {
                            "title" -> itemTitle += text
                            "link" -> itemLink += text
                            "pubdate" -> itemPubDate += text
                            "source" -> itemSource += text
                            "description" -> itemDesc += text
                        }
                    }
                }

                XmlPullParser.END_TAG -> {
                    val endName = parser.name.orEmpty().lowercase(Locale.US)
                    if (endName == "item" && insideItem) {
                        insideItem = false
                        val cleanLink = itemLink.trim()
                        val rawTitle = cleanPlainText(itemTitle)
                        if (rawTitle.isNotBlank() &&
                            (cleanLink.startsWith("https://") || cleanLink.startsWith("http://"))
                        ) {
                            val splitIdx = rawTitle.lastIndexOf(" - ")
                            val finalTitle: String
                            val finalSource: String
                            if (splitIdx > 12) {
                                finalTitle = rawTitle.substring(0, splitIdx).trim()
                                finalSource = itemSource.trim().ifBlank {
                                    rawTitle.substring(splitIdx + 3).trim()
                                }
                            } else {
                                finalTitle = rawTitle
                                finalSource = itemSource.trim().ifBlank { "Google News" }
                            }
                            val formattedDate = formatRssDate(itemPubDate.trim())
                            val cleanDesc = cleanPlainText(itemDesc)
                                .takeIf { it.isNotBlank() && !it.equals(finalTitle, ignoreCase = true) }
                                ?.take(160)
                                .orEmpty()
                            articles.add(
                                MediaNewsArticle(
                                    title = finalTitle,
                                    source = finalSource,
                                    publishedAt = formattedDate,
                                    summary = cleanDesc,
                                    url = cleanLink
                                )
                            )
                        }
                        if (articles.size >= 8) break
                    }
                    currentTag = ""
                }
            }
            eventType = parser.next()
        }
        return articles
    }

    private fun categoryDefaultStatus(category: MediaCategory): String = when (category) {
        MediaCategory.ANIME -> "Anime"
        MediaCategory.SERIES -> "Series"
        MediaCategory.MOVIE -> "Movie"
        MediaCategory.ANIMATED -> "Animated"
        MediaCategory.MUSIC -> "Music"
    }

    private fun formatFuzzyDate(dateObj: JSONObject?): String? {
        if (dateObj == null) return null
        val y = dateObj.optInt("year", 0)
        if (y <= 0) return null
        val m = dateObj.optInt("month", 0)
        val d = dateObj.optInt("day", 0)
        return if (m in 1..12 && d in 1..31) {
            formatIsoDate(String.format(Locale.US, "%04d-%02d-%02d", y, m, d))
        } else if (m in 1..12) {
            val monthNames = arrayOf(
                "Jan", "Feb", "Mar", "Apr", "May", "Jun",
                "Jul", "Aug", "Sep", "Oct", "Nov", "Dec"
            )
            "${monthNames[m - 1]} $y"
        } else {
            y.toString()
        }
    }

    private fun formatIsoDate(isoDate: String): String {
        val clean = isoDate.trim().take(10)
        val parser = SimpleDateFormat("yyyy-MM-dd", Locale.US)
        val parsed = runCatching { parser.parse(clean) }.getOrNull() ?: return isoDate
        return SimpleDateFormat("d MMM yyyy", Locale.US).format(parsed)
    }

    private fun formatEpochDate(epochSeconds: Long): String {
        val date = Date(epochSeconds * 1000L)
        return SimpleDateFormat("d MMM yyyy, h:mm a", Locale.US).format(date)
    }

    private fun formatRssDate(pubDate: String): String {
        if (pubDate.isBlank()) return "Recent"
        val parser = SimpleDateFormat("EEE, dd MMM yyyy HH:mm:ss z", Locale.US)
        val parsed = runCatching { parser.parse(pubDate) }.getOrNull()
        if (parsed != null) {
            return SimpleDateFormat("d MMM yyyy", Locale.US).format(parsed)
        }
        return pubDate.substringBefore(":").trim().take(16).ifBlank { "Recent" }
    }

    private fun computeSecondsUntilIso(isoDateTime: String?): Long? {
        if (isoDateTime.isNullOrBlank()) return null
        val clean = isoDateTime.trim()
        val formats = listOf(
            "yyyy-MM-dd'T'HH:mm:ssXXX",
            "yyyy-MM-dd'T'HH:mm:ss'Z'",
            "yyyy-MM-dd"
        )
        for (pattern in formats) {
            val sdf = SimpleDateFormat(pattern, Locale.US).apply {
                if (pattern.endsWith("'Z'")) {
                    timeZone = TimeZone.getTimeZone("UTC")
                }
            }
            val date = runCatching { sdf.parse(clean) }.getOrNull()
            if (date != null) {
                return (date.time - System.currentTimeMillis()) / 1000L
            }
        }
        return null
    }

    private fun formatCountdown(secondsRemaining: Long): String {
        if (secondsRemaining <= 0L) return "Today"
        val days = secondsRemaining / 86_400L
        val hours = (secondsRemaining % 86_400L) / 3_600L
        val mins = (secondsRemaining % 3_600L) / 60L
        return when {
            days > 0L -> "In ${days}d ${hours}h"
            hours > 0L -> "In ${hours}h ${mins}m"
            else -> "In ${mins.coerceAtLeast(1L)}m"
        }
    }

    internal fun cleanPlainText(raw: String): String {
        val noTags = raw.replace(HTML_TAG_REGEX, " ")
        val decoded = HTML_ENTITY_REGEX.replace(noTags) { match ->
            val token = match.groupValues[1]
            when {
                token.startsWith("#x", ignoreCase = true) -> {
                    val cp = token.substring(2).toIntOrNull(16)
                    decodeCodePoint(cp) ?: match.value
                }
                token.startsWith("#") -> {
                    val cp = token.substring(1).toIntOrNull(10)
                    decodeCodePoint(cp) ?: match.value
                }
                else -> NAMED_HTML_ENTITIES[token.lowercase(Locale.US)] ?: match.value
            }
        }
        return decoded.replace(WHITESPACE_REGEX, " ").trim()
    }

    private fun decodeCodePoint(codePoint: Int?): String? {
        if (codePoint == null || codePoint <= 0 || !Character.isValidCodePoint(codePoint)) return null
        return String(Character.toChars(codePoint))
    }

    private fun normalizeTitle(value: String): String {
        return value.lowercase(Locale.US).replace(Regex("[^a-z0-9]"), "")
    }

    private fun httpGet(
        urlString: String,
        userAgent: String = USER_AGENT,
        accept: String = "application/json"
    ): String {
        val connection = (URL(urlString).openConnection() as HttpURLConnection).apply {
            requestMethod = "GET"
            connectTimeout = 4_200
            readTimeout = 5_200
            setRequestProperty("Accept", accept)
            setRequestProperty("Accept-Language", "en-US,en;q=0.9")
            setRequestProperty("User-Agent", userAgent)
        }
        return try {
            val code = connection.responseCode
            val stream = if (code in 200..299) connection.inputStream else connection.errorStream
            val body = stream?.let {
                BufferedReader(InputStreamReader(it, Charsets.UTF_8)).use { reader -> reader.readText() }
            } ?: ""
            if (code !in 200..299) {
                throw IllegalStateException("HTTP $code")
            }
            body
        } finally {
            connection.disconnect()
        }
    }

    private fun httpPostJson(urlString: String, jsonBody: String): String {
        val connection = (URL(urlString).openConnection() as HttpURLConnection).apply {
            requestMethod = "POST"
            doOutput = true
            connectTimeout = 4_200
            readTimeout = 5_200
            setRequestProperty("Content-Type", "application/json; charset=utf-8")
            setRequestProperty("Accept", "application/json")
            setRequestProperty("User-Agent", USER_AGENT)
        }
        return try {
            OutputStreamWriter(connection.outputStream, Charsets.UTF_8).use { writer ->
                writer.write(jsonBody)
                writer.flush()
            }
            val code = connection.responseCode
            val stream = if (code in 200..299) connection.inputStream else connection.errorStream
            val body = stream?.let {
                BufferedReader(InputStreamReader(it, Charsets.UTF_8)).use { reader -> reader.readText() }
            } ?: ""
            if (code !in 200..299) {
                throw IllegalStateException("HTTP $code")
            }
            body
        } finally {
            connection.disconnect()
        }
    }

    companion object {
        private const val NEWS_CACHE_TTL_MS = 10 * 60_000L
        private const val MAX_CACHE_ENTRIES = 32
        private const val USER_AGENT =
            "Mozilla/5.0 (Linux; Android 14; Pixel 8) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/126.0.0.0 Mobile Safari/537.36"
        private const val WIKIMEDIA_USER_AGENT =
            "MyExpAndroid/1.1 (https://github.com/raghavji2025ram-design/Cardley)"
        private val HTML_TAG_REGEX = Regex("<[^>]+>")
        private val HTML_ENTITY_REGEX = Regex("&(#\\d+|#x[0-9a-fA-F]+|[a-zA-Z]+);")
        private val NAMED_HTML_ENTITIES = mapOf(
            "amp" to "&",
            "quot" to "\"",
            "apos" to "'",
            "lt" to "<",
            "gt" to ">",
            "nbsp" to " ",
            "rsquo" to "’",
            "lsquo" to "‘",
            "rdquo" to "”",
            "ldquo" to "“",
            "mdash" to "—",
            "ndash" to "–",
            "hellip" to "…"
        )
        private val WHITESPACE_REGEX = Regex("\\s+")
    }
}
