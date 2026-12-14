package com.example.widget

import android.content.Context
import com.example.model.CategoryCollection
import com.example.model.MediaCategory
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import org.json.JSONObject
import java.io.BufferedReader
import java.io.InputStreamReader
import java.io.OutputStreamWriter
import java.net.HttpURLConnection
import java.net.URL

/**
 * Fetches live global community popularity/rating benchmarks from public internet endpoints
 * (AniList GraphQL & TVMaze) and caches them locally so Home Screen Widgets and the
 * Widget Preview Studio display real internet-grounded comparisons without blocking offline use.
 */
object InternetTasteBenchmarkService {

    private const val PREFS_NAME = "my_exp_widget_benchmark"
    private const val KEY_IS_LIVE = "is_live_synced"
    private const val KEY_MEAN_SCORE = "global_mean_score"
    private const val KEY_REF_TITLE = "sample_ref_title"
    private const val KEY_REF_SCORE = "sample_ref_score"
    private const val KEY_REF_HINT = "sample_ref_hint"
    private const val KEY_SYNCED_AT = "synced_at_ms"
    private const val CACHE_TTL_MS = 6L * 60L * 60L * 1000L // 6 hours

    fun loadCachedBenchmark(context: Context): InternetBenchmarkSnapshot {
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val hasRefScore = prefs.contains(KEY_REF_SCORE)
        return InternetBenchmarkSnapshot(
            isLiveSynced = prefs.getBoolean(KEY_IS_LIVE, false),
            globalMeanScore = prefs.getFloat(KEY_MEAN_SCORE, 7.1f).coerceIn(5.0f, 9.5f),
            sampleReferenceTitle = prefs.getString(KEY_REF_TITLE, "") ?: "",
            sampleReferenceScore = if (hasRefScore) prefs.getFloat(KEY_REF_SCORE, 0f) else null,
            sampleReferenceRankHint = prefs.getString(KEY_REF_HINT, "") ?: "",
            syncedAtEpochMs = prefs.getLong(KEY_SYNCED_AT, 0L)
        )
    }

    suspend fun syncIfStaleOrForced(
        context: Context,
        categories: Map<MediaCategory, CategoryCollection>,
        forceRefresh: Boolean = false
    ): InternetBenchmarkSnapshot = withContext(Dispatchers.IO) {
        val cached = loadCachedBenchmark(context)
        val ageMs = System.currentTimeMillis() - cached.syncedAtEpochMs
        if (!forceRefresh && cached.isLiveSynced && ageMs in 0L..CACHE_TTL_MS) {
            return@withContext cached
        }

        val sampleTitle = pickReferenceTitle(categories)
        val liveResult = withTimeoutOrNull(3800L) {
            fetchAniListBenchmark(sampleTitle)
                ?: fetchTvMazeBenchmark()
        }

        if (liveResult != null) {
            persistBenchmark(context, liveResult)
            liveResult
        } else {
            cached
        }
    }

    private fun pickReferenceTitle(categories: Map<MediaCategory, CategoryCollection>): String {
        val anime = categories[MediaCategory.ANIME]
        val favTitle = anime?.favorites?.firstOrNull { !it.isPlaceholder && it.title.isNotBlank() }?.title
        if (!favTitle.isNullOrBlank()) return favTitle
        val anyWatch = anime?.watching?.firstOrNull { !it.isPlaceholder && it.title.isNotBlank() }?.title
        if (!anyWatch.isNullOrBlank()) return anyWatch
        MediaCategory.entries.forEach { cat ->
            val col = categories[cat] ?: return@forEach
            val candidate = (col.favorites + col.watching)
                .firstOrNull { !it.isPlaceholder && it.title.isNotBlank() }
                ?.title
            if (!candidate.isNullOrBlank()) return candidate
        }
        return ""
    }

    private fun fetchAniListBenchmark(referenceTitle: String): InternetBenchmarkSnapshot? {
        var conn: HttpURLConnection? = null
        return try {
            val url = URL("https://graphql.anilist.co")
            conn = (url.openConnection() as HttpURLConnection).apply {
                requestMethod = "POST"
                connectTimeout = 2600
                readTimeout = 2600
                doOutput = true
                setRequestProperty("Content-Type", "application/json")
                setRequestProperty("Accept", "application/json")
            }

            val query = if (referenceTitle.isNotBlank()) {
                """
                query (${"$"}search: String) {
                  top: Page(page: 1, perPage: 8) {
                    media(type: ANIME, sort: POPULARITY_DESC) {
                      meanScore
                      popularity
                    }
                  }
                  match: Media(search: ${"$"}search, type: ANIME) {
                    title { english romaji }
                    meanScore
                    popularity
                  }
                }
                """.trimIndent()
            } else {
                """
                query {
                  top: Page(page: 1, perPage: 8) {
                    media(type: ANIME, sort: POPULARITY_DESC) {
                      meanScore
                      popularity
                    }
                  }
                }
                """.trimIndent()
            }

            val payload = JSONObject().apply {
                put("query", query)
                if (referenceTitle.isNotBlank()) {
                    put("variables", JSONObject().put("search", referenceTitle.take(60)))
                }
            }

            OutputStreamWriter(conn.outputStream, Charsets.UTF_8).use { writer ->
                writer.write(payload.toString())
                writer.flush()
            }

            if (conn.responseCode !in 200..299) return null
            val body = BufferedReader(InputStreamReader(conn.inputStream, Charsets.UTF_8)).use {
                it.readText()
            }
            val data = JSONObject(body).optJSONObject("data") ?: return null
            val mediaArr = data.optJSONObject("top")?.optJSONArray("media") ?: return null
            val scores = ArrayList<Float>()
            for (i in 0 until mediaArr.length()) {
                val item = mediaArr.optJSONObject(i) ?: continue
                val ms = item.optInt("meanScore", 0)
                if (ms > 0) scores.add(ms / 10f)
            }
            val globalMean = if (scores.isNotEmpty()) {
                scores.average().toFloat().coerceIn(5.5f, 9.2f)
            } else {
                7.2f
            }

            val matchObj = data.optJSONObject("match")
            val matchTitle = matchObj?.optJSONObject("title")?.let { t ->
                t.optString("english").ifBlank { t.optString("romaji") }
            }.orEmpty().ifBlank { referenceTitle }
            val matchScore = matchObj?.optInt("meanScore", 0)?.takeIf { it > 0 }?.div(10f)
            val matchPopularity = matchObj?.optInt("popularity", 0) ?: 0
            val hint = if (matchPopularity > 0) {
                "${matchPopularity / 1000}K+ global logs"
            } else {
                "AniList Global Index"
            }

            InternetBenchmarkSnapshot(
                isLiveSynced = true,
                globalMeanScore = globalMean,
                sampleReferenceTitle = matchTitle,
                sampleReferenceScore = matchScore,
                sampleReferenceRankHint = hint,
                syncedAtEpochMs = System.currentTimeMillis()
            )
        } catch (_: Exception) {
            null
        } finally {
            conn?.disconnect()
        }
    }

    private fun fetchTvMazeBenchmark(): InternetBenchmarkSnapshot? {
        var conn: HttpURLConnection? = null
        return try {
            val url = URL("https://api.tvmaze.com/shows?page=0")
            conn = (url.openConnection() as HttpURLConnection).apply {
                requestMethod = "GET"
                connectTimeout = 2400
                readTimeout = 2400
            }
            if (conn.responseCode !in 200..299) return null
            val text = BufferedReader(InputStreamReader(conn.inputStream, Charsets.UTF_8)).use {
                it.readText()
            }
            val arr = org.json.JSONArray(text)
            val scores = ArrayList<Float>()
            val limit = minOf(arr.length(), 25)
            for (i in 0 until limit) {
                val item = arr.optJSONObject(i) ?: continue
                val rating = item.optJSONObject("rating")?.optDouble("average", 0.0) ?: 0.0
                if (rating > 0.0) scores.add(rating.toFloat())
            }
            val mean = if (scores.isNotEmpty()) scores.average().toFloat().coerceIn(5.5f, 9.2f) else 7.1f
            InternetBenchmarkSnapshot(
                isLiveSynced = true,
                globalMeanScore = mean,
                sampleReferenceTitle = "TVMaze Global Index",
                sampleReferenceScore = mean,
                sampleReferenceRankHint = "Live Catalog Sync",
                syncedAtEpochMs = System.currentTimeMillis()
            )
        } catch (_: Exception) {
            null
        } finally {
            conn?.disconnect()
        }
    }

    private fun persistBenchmark(context: Context, snapshot: InternetBenchmarkSnapshot) {
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        prefs.edit().apply {
            putBoolean(KEY_IS_LIVE, snapshot.isLiveSynced)
            putFloat(KEY_MEAN_SCORE, snapshot.globalMeanScore)
            putString(KEY_REF_TITLE, snapshot.sampleReferenceTitle)
            if (snapshot.sampleReferenceScore != null) {
                putFloat(KEY_REF_SCORE, snapshot.sampleReferenceScore)
            } else {
                remove(KEY_REF_SCORE)
            }
            putString(KEY_REF_HINT, snapshot.sampleReferenceRankHint)
            putLong(KEY_SYNCED_AT, snapshot.syncedAtEpochMs)
            apply()
        }
    }
}
