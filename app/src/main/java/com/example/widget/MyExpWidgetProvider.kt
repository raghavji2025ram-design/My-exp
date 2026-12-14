package com.example.widget

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.graphics.Color
import android.os.Bundle
import android.widget.RemoteViews
import com.example.MainActivity
import com.example.R
import com.example.data.PosterRepository
import com.example.model.AppLanguage
import com.example.model.AppThemeMode
import com.example.model.MediaCategory
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import java.io.File

/**
 * MY EXP Home Screen AppWidgetProvider.
 * Displays the user's Profile Picture, Name, Global Internet Percentile, Prestige Aura Line,
 * and separate live Experience/Favorites stats for all 5 categories (Anime, Series, Movie, Animated, Music).
 */
class MyExpWidgetProvider : AppWidgetProvider() {

    override fun onUpdate(
        context: Context,
        appWidgetManager: AppWidgetManager,
        appWidgetIds: IntArray
    ) {
        updateWidgets(context, appWidgetManager, appWidgetIds)
        triggerAsyncBenchmarkRefresh(context.applicationContext)
    }

    override fun onAppWidgetOptionsChanged(
        context: Context,
        appWidgetManager: AppWidgetManager,
        appWidgetId: Int,
        newOptions: Bundle?
    ) {
        super.onAppWidgetOptionsChanged(context, appWidgetManager, appWidgetId, newOptions)
        updateWidgets(context, appWidgetManager, intArrayOf(appWidgetId))
    }

    private fun triggerAsyncBenchmarkRefresh(appContext: Context) {
        val pendingResult = goAsync()
        CoroutineScope(SupervisorJob() + Dispatchers.IO).launch {
            try {
                val repo = PosterRepository(appContext)
                val state = repo.loadState()
                val prev = InternetTasteBenchmarkService.loadCachedBenchmark(appContext)
                val updated = InternetTasteBenchmarkService.syncIfStaleOrForced(
                    context = appContext,
                    categories = state.categories,
                    forceRefresh = false
                )
                if (updated != prev) {
                    val manager = AppWidgetManager.getInstance(appContext)
                    val ids = manager.getAppWidgetIds(ComponentName(appContext, MyExpWidgetProvider::class.java))
                    if (ids.isNotEmpty()) {
                        updateWidgets(appContext, manager, ids)
                    }
                }
            } catch (_: Exception) {
                // Keep cached widget state silently if offline
            } finally {
                runCatching { pendingResult.finish() }
            }
        }
    }

    companion object {
        const val EXTRA_OPEN_CATEGORY = "extra_open_category"

        fun requestUpdate(context: Context) {
            runCatching {
                val appContext = context.applicationContext
                val manager = AppWidgetManager.getInstance(appContext)
                val ids = manager.getAppWidgetIds(
                    ComponentName(appContext, MyExpWidgetProvider::class.java)
                )
                if (ids.isNotEmpty()) {
                    updateWidgets(appContext, manager, ids)
                }
            }
        }

        fun updateWidgets(
            context: Context,
            appWidgetManager: AppWidgetManager,
            appWidgetIds: IntArray
        ) {
            if (appWidgetIds.isEmpty()) return
            val repo = PosterRepository(context)
            val state = repo.loadState()
            val benchmark = InternetTasteBenchmarkService.loadCachedBenchmark(context)
            val aura = TasteAuraCalculator.calculate(
                categories = state.categories,
                userProfile = state.userProfile,
                language = state.settings.language,
                auraStyle = state.settings.widgetAuraStyle,
                benchmark = benchmark
            )
            val isLight = state.settings.themeMode == AppThemeMode.LIGHT
            val isHinglish = state.settings.language == AppLanguage.HINGLISH

            val bannerPath = resolveBannerPath(state)
            val backdropBitmap = WidgetBitmapRenderer.renderBackdropBitmap(
                context = context,
                bannerPath = bannerPath,
                useBanner = state.settings.widgetUseProfileBanner,
                dominantCategory = aura.dominantCategory,
                isLightTheme = isLight
            )
            val avatarBitmap = WidgetBitmapRenderer.renderCircularAvatarBitmap(
                userProfile = state.userProfile,
                dominantCategory = aura.dominantCategory,
                isLightTheme = isLight
            )

            appWidgetIds.forEach { widgetId ->
                val views = buildRemoteViews(
                    context = context,
                    aura = aura,
                    isLight = isLight,
                    isHinglish = isHinglish,
                    backdropBitmap = backdropBitmap,
                    avatarBitmap = avatarBitmap
                )
                appWidgetManager.updateAppWidget(widgetId, views)
            }
        }

        private fun resolveBannerPath(state: PosterRepository.PersistedState): String? {
            val selectedId = state.userProfile.bannerCardId
            if (!selectedId.isNullOrBlank()) {
                MediaCategory.entries.forEach { cat ->
                    val col = state.categories[cat] ?: return@forEach
                    val card = col.favorites.firstOrNull { !it.isPlaceholder && it.id == selectedId }
                    if (card != null) {
                        val path = card.frontPath ?: card.backPath
                        if (!path.isNullOrBlank() && File(path).exists()) return path
                    }
                }
            }
            return state.userProfile.bannerImagePath?.takeIf { File(it).exists() }
        }

        private fun buildRemoteViews(
            context: Context,
            aura: TasteAuraProfile,
            isLight: Boolean,
            isHinglish: Boolean,
            backdropBitmap: android.graphics.Bitmap?,
            avatarBitmap: android.graphics.Bitmap?
        ): RemoteViews {
            val views = RemoteViews(context.packageName, R.layout.widget_my_exp)

            if (backdropBitmap != null) {
                views.setImageViewBitmap(R.id.widget_backdrop_image, backdropBitmap)
            }
            if (avatarBitmap != null) {
                views.setImageViewBitmap(R.id.widget_avatar_image, avatarBitmap)
            }

            val primaryTextColor = if (isLight) Color.parseColor("#FF111215") else Color.parseColor("#FFF8F8F8")
            val secondaryTextColor = if (isLight) Color.parseColor("#FF4A5162") else Color.parseColor("#D6E4EEF8")
            val mutedTextColor = if (isLight) Color.parseColor("#FF5F6677") else Color.parseColor("#FFB5C4D6")
            val accentColor = WidgetBitmapRenderer.categoryAccentColorInt(aura.dominantCategory, isLight)

            views.setTextViewText(R.id.widget_user_name, aura.displayName)
            views.setTextColor(R.id.widget_user_name, primaryTextColor)

            views.setTextViewText(R.id.widget_top_percent_pill, aura.topPercentLabel)
            views.setTextColor(
                R.id.widget_top_percent_pill,
                if (isLight) primaryTextColor else Color.parseColor("#FFF8F8F8")
            )

            views.setTextViewText(R.id.widget_handle_tier, "${aura.handle} • ${aura.tierBadge}")
            views.setTextColor(R.id.widget_handle_tier, secondaryTextColor)

            val cardsText = if (aura.totalCards == 1) {
                context.getString(R.string.profile_cards_single)
            } else {
                context.getString(R.string.profile_cards_plural, aura.totalCards)
            }
            views.setTextViewText(R.id.widget_total_cards, cardsText)
            views.setTextColor(R.id.widget_total_cards, mutedTextColor)

            val expLabel = if (isHinglish) "EXPERIENCE" else "EXPERIENCE"
            views.setTextViewText(R.id.widget_experience_label, expLabel)
            views.setTextColor(R.id.widget_experience_label, primaryTextColor)

            views.setTextViewText(R.id.widget_internet_compare, aura.globalComparisonLine)
            views.setTextColor(R.id.widget_internet_compare, accentColor)

            views.setTextViewText(R.id.widget_aura_line, aura.auraHeadline)
            views.setTextColor(R.id.widget_aura_line, secondaryTextColor)

            // Contrasting bottom strip matching reference image wireframe
            val stripCountColor: Int
            val stripSubColor: Int
            if (isLight) {
                views.setInt(R.id.widget_sections_strip, "setBackgroundResource", R.drawable.widget_bottom_strip_dark)
                stripCountColor = Color.parseColor("#FFF8F8F8")
                stripSubColor = Color.parseColor("#FFB6C0D0")
            } else {
                views.setInt(R.id.widget_sections_strip, "setBackgroundResource", R.drawable.widget_bottom_strip_light)
                stripCountColor = Color.parseColor("#FF111215")
                stripSubColor = Color.parseColor("#FF525866")
            }

            val breakdownByCat = aura.sections.associateBy { it.category }
            bindCategoryColumn(
                context = context,
                views = views,
                category = MediaCategory.ANIME,
                breakdown = breakdownByCat[MediaCategory.ANIME],
                containerId = R.id.widget_sec_anime,
                labelId = R.id.widget_sec_anime_label,
                countId = R.id.widget_sec_anime_count,
                subId = R.id.widget_sec_anime_sub,
                isLightStrip = !isLight,
                countColor = stripCountColor,
                subColor = stripSubColor
            )
            bindCategoryColumn(
                context = context,
                views = views,
                category = MediaCategory.SERIES,
                breakdown = breakdownByCat[MediaCategory.SERIES],
                containerId = R.id.widget_sec_series,
                labelId = R.id.widget_sec_series_label,
                countId = R.id.widget_sec_series_count,
                subId = R.id.widget_sec_series_sub,
                isLightStrip = !isLight,
                countColor = stripCountColor,
                subColor = stripSubColor
            )
            bindCategoryColumn(
                context = context,
                views = views,
                category = MediaCategory.MOVIE,
                breakdown = breakdownByCat[MediaCategory.MOVIE],
                containerId = R.id.widget_sec_movie,
                labelId = R.id.widget_sec_movie_label,
                countId = R.id.widget_sec_movie_count,
                subId = R.id.widget_sec_movie_sub,
                isLightStrip = !isLight,
                countColor = stripCountColor,
                subColor = stripSubColor
            )
            bindCategoryColumn(
                context = context,
                views = views,
                category = MediaCategory.ANIMATED,
                breakdown = breakdownByCat[MediaCategory.ANIMATED],
                containerId = R.id.widget_sec_animated,
                labelId = R.id.widget_sec_animated_label,
                countId = R.id.widget_sec_animated_count,
                subId = R.id.widget_sec_animated_sub,
                isLightStrip = !isLight,
                countColor = stripCountColor,
                subColor = stripSubColor
            )
            bindCategoryColumn(
                context = context,
                views = views,
                category = MediaCategory.MUSIC,
                breakdown = breakdownByCat[MediaCategory.MUSIC],
                containerId = R.id.widget_sec_music,
                labelId = R.id.widget_sec_music_label,
                countId = R.id.widget_sec_music_count,
                subId = R.id.widget_sec_music_sub,
                isLightStrip = !isLight,
                countColor = stripCountColor,
                subColor = stripSubColor
            )

            // Root click launches app normally
            val launchIntent = Intent(context, MainActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
            }
            val rootPendingIntent = PendingIntent.getActivity(
                context,
                900,
                launchIntent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
            views.setOnClickPendingIntent(R.id.widget_root, rootPendingIntent)

            return views
        }

        private fun bindCategoryColumn(
            context: Context,
            views: RemoteViews,
            category: MediaCategory,
            breakdown: SectionBreakdown?,
            containerId: Int,
            labelId: Int,
            countId: Int,
            subId: Int,
            isLightStrip: Boolean,
            countColor: Int,
            subColor: Int
        ) {
            val total = breakdown?.totalCards ?: 0
            val favs = breakdown?.favoritesCount ?: 0
            val exp = breakdown?.experienceCount ?: 0
            val progress = breakdown?.progressCount ?: 0

            val labelColor = when (category) {
                MediaCategory.ANIME -> Color.parseColor(if (isLightStrip) "#FF0284C7" else "#FF60D5FF")
                MediaCategory.SERIES -> Color.parseColor(if (isLightStrip) "#FF7B2FF7" else "#FFC084FC")
                MediaCategory.MOVIE -> Color.parseColor(if (isLightStrip) "#FF111215" else "#FFE4E4EC")
                MediaCategory.ANIMATED -> Color.parseColor(if (isLightStrip) "#FFD9480F" else "#FFFF9638")
                MediaCategory.MUSIC -> Color.parseColor(if (isLightStrip) "#FF4A6B11" else "#FFBFE645")
            }

            val subLabel = when {
                progress > 0 && category == MediaCategory.MUSIC -> "${favs}★ ${progress}p"
                progress > 0 -> "${favs}★ ${progress}ep"
                else -> "${favs}★ ${exp}e"
            }

            views.setTextColor(labelId, labelColor)
            views.setTextViewText(countId, total.toString())
            views.setTextColor(countId, countColor)
            views.setTextViewText(subId, subLabel)
            views.setTextColor(subId, subColor)

            val catIntent = Intent(context, MainActivity::class.java).apply {
                action = "com.example.ACTION_OPEN_CATEGORY_${category.name}"
                putExtra(EXTRA_OPEN_CATEGORY, category.name)
                flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
            }
            val pendingIntent = PendingIntent.getActivity(
                context,
                901 + category.ordinal,
                catIntent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
            views.setOnClickPendingIntent(containerId, pendingIntent)
        }
    }
}
