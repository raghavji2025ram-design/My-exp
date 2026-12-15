package com.example.widget

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Color
import android.os.Bundle
import android.widget.RemoteViews
import com.example.MainActivity
import com.example.R
import com.example.data.PosterRepository
import com.example.model.AppThemeMode
import com.example.model.MediaCategory
import com.example.model.SecretCards
import com.example.ui.theme.BannerGradientExtractor
import com.example.ui.theme.BannerGradientPalette
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import java.io.File
import kotlin.math.roundToInt

/**
 * MY EXP Home Screen AppWidgetProvider.
 * Renders the squircle banner-gradient aura mesh frame, overlapping circular PFP, Name,
 * jet-black 5-slot Experience/Favorites capsule strip, and bottom prestige bio & internet percentile lines.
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

    private data class BannerResolution(
        val path: String?,
        val isSecret: Boolean
    )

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
            val banner = resolveBanner(state)
            val bannerGradient = BannerGradientExtractor.extractForBannerBlocking(
                context = context,
                bannerPath = banner.path,
                isSecretBanner = banner.isSecret,
                fallbackCategory = aura.dominantCategory
            )
            val avatarBitmap = WidgetBitmapRenderer.renderCircularAvatarBitmap(
                userProfile = state.userProfile,
                dominantCategory = aura.dominantCategory,
                isLightTheme = isLight,
                bannerGradient = bannerGradient
            )

            val backdropBySize = mutableMapOf<Pair<Int, Int>, Bitmap?>()
            appWidgetIds.forEach { widgetId ->
                val options = runCatching { appWidgetManager.getAppWidgetOptions(widgetId) }.getOrNull()
                val targetSize = resolveTargetBackdropSize(options)
                val backdropBitmap = backdropBySize.getOrPut(targetSize) {
                    WidgetBitmapRenderer.renderBackdropBitmap(
                        context = context,
                        bannerPath = banner.path,
                        isSecretBanner = banner.isSecret,
                        useBanner = state.settings.widgetUseProfileBanner,
                        dominantCategory = aura.dominantCategory,
                        isLightTheme = isLight,
                        bannerGradient = bannerGradient,
                        targetWidth = targetSize.first,
                        targetHeight = targetSize.second
                    )
                }
                val views = buildRemoteViews(
                    context = context,
                    aura = aura,
                    bannerGradient = bannerGradient,
                    backdropBitmap = backdropBitmap,
                    avatarBitmap = avatarBitmap
                )
                appWidgetManager.updateAppWidget(widgetId, views)
            }
        }

        private fun resolveTargetBackdropSize(options: Bundle?): Pair<Int, Int> {
            val minW = options?.getInt(AppWidgetManager.OPTION_APPWIDGET_MIN_WIDTH, 0) ?: 0
            val minH = options?.getInt(AppWidgetManager.OPTION_APPWIDGET_MIN_HEIGHT, 0) ?: 0
            if (minW <= 0 || minH <= 0) {
                return 380 to 276
            }
            val ratio = (minW.toFloat() / minH.toFloat()).coerceIn(1.1f, 2.0f)
            val targetH = 276
            val targetW = (targetH * ratio).roundToInt().coerceIn(320, 480)
            return targetW to targetH
        }

        private fun resolveBanner(state: PosterRepository.PersistedState): BannerResolution {
            val selectedId = state.userProfile.bannerCardId
            if (!selectedId.isNullOrBlank()) {
                MediaCategory.entries.forEach { cat ->
                    val col = state.categories[cat] ?: return@forEach
                    val card = col.favorites.firstOrNull { !it.isPlaceholder && it.id == selectedId }
                    if (card != null) {
                        val isSecret = card.sourceResultId == SecretCards.RAGHAV_CARD_ID
                        val path = (card.frontPath ?: card.backPath)?.takeIf { File(it).exists() }
                        return BannerResolution(path = path, isSecret = isSecret)
                    }
                }
            }
            val fallbackPath = state.userProfile.bannerImagePath?.takeIf { File(it).exists() }
            return BannerResolution(path = fallbackPath, isSecret = false)
        }

        private fun buildRemoteViews(
            context: Context,
            aura: TasteAuraProfile,
            bannerGradient: BannerGradientPalette,
            backdropBitmap: Bitmap?,
            avatarBitmap: Bitmap?
        ): RemoteViews {
            val views = RemoteViews(context.packageName, R.layout.widget_my_exp)

            if (backdropBitmap != null) {
                views.setImageViewBitmap(R.id.widget_backdrop_image, backdropBitmap)
            }
            if (avatarBitmap != null) {
                views.setImageViewBitmap(R.id.widget_avatar_image, avatarBitmap)
            }

            val darkAccentColor = if (bannerGradient.isFromBanner) {
                bannerGradient.darkAccentColorInt
            } else {
                WidgetBitmapRenderer.categoryAccentColorInt(
                    category = aura.dominantCategory,
                    isLightTheme = true
                )
            }

            views.setTextViewText(R.id.widget_user_name, aura.displayName)
            views.setTextColor(R.id.widget_user_name, Color.parseColor("#FF111318"))

            views.setTextViewText(R.id.widget_top_percent_pill, aura.topPercentLabel)
            views.setTextColor(R.id.widget_top_percent_pill, darkAccentColor)

            views.setTextViewText(R.id.widget_handle_tier, "• ${aura.tierBadge}")
            views.setTextColor(R.id.widget_handle_tier, Color.parseColor("#FF5F6677"))

            views.setTextViewText(R.id.widget_aura_line, aura.auraHeadline)
            views.setTextColor(R.id.widget_aura_line, Color.parseColor("#FF525866"))

            views.setTextViewText(R.id.widget_internet_compare, aura.globalComparisonLine)
            views.setTextColor(R.id.widget_internet_compare, Color.parseColor("#FF151822"))

            val breakdownByCat = aura.sections.associateBy { it.category }
            bindCategorySlot(
                context = context,
                views = views,
                category = MediaCategory.ANIME,
                breakdown = breakdownByCat[MediaCategory.ANIME],
                containerId = R.id.widget_sec_anime,
                labelId = R.id.widget_sec_anime_label,
                countId = R.id.widget_sec_anime_count,
                subId = R.id.widget_sec_anime_sub
            )
            bindCategorySlot(
                context = context,
                views = views,
                category = MediaCategory.SERIES,
                breakdown = breakdownByCat[MediaCategory.SERIES],
                containerId = R.id.widget_sec_series,
                labelId = R.id.widget_sec_series_label,
                countId = R.id.widget_sec_series_count,
                subId = R.id.widget_sec_series_sub
            )
            bindCategorySlot(
                context = context,
                views = views,
                category = MediaCategory.MOVIE,
                breakdown = breakdownByCat[MediaCategory.MOVIE],
                containerId = R.id.widget_sec_movie,
                labelId = R.id.widget_sec_movie_label,
                countId = R.id.widget_sec_movie_count,
                subId = R.id.widget_sec_movie_sub
            )
            bindCategorySlot(
                context = context,
                views = views,
                category = MediaCategory.ANIMATED,
                breakdown = breakdownByCat[MediaCategory.ANIMATED],
                containerId = R.id.widget_sec_animated,
                labelId = R.id.widget_sec_animated_label,
                countId = R.id.widget_sec_animated_count,
                subId = R.id.widget_sec_animated_sub
            )
            bindCategorySlot(
                context = context,
                views = views,
                category = MediaCategory.MUSIC,
                breakdown = breakdownByCat[MediaCategory.MUSIC],
                containerId = R.id.widget_sec_music,
                labelId = R.id.widget_sec_music_label,
                countId = R.id.widget_sec_music_count,
                subId = R.id.widget_sec_music_sub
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

        private fun bindCategorySlot(
            context: Context,
            views: RemoteViews,
            category: MediaCategory,
            breakdown: SectionBreakdown?,
            containerId: Int,
            labelId: Int,
            countId: Int,
            subId: Int
        ) {
            val total = breakdown?.totalCards ?: 0
            val favs = breakdown?.favoritesCount ?: 0
            val exp = breakdown?.experienceCount ?: 0
            val progress = breakdown?.progressCount ?: 0

            val labelColor = when (category) {
                MediaCategory.ANIME -> Color.parseColor("#FF60D5FF")
                MediaCategory.SERIES -> Color.parseColor("#FFC084FC")
                MediaCategory.MOVIE -> Color.parseColor("#FFF1F4F9")
                MediaCategory.ANIMATED -> Color.parseColor("#FFFF9638")
                MediaCategory.MUSIC -> Color.parseColor("#FFBFE645")
            }

            val subLabel = when {
                progress > 0 && category == MediaCategory.MUSIC -> "${favs}★ ${progress}p"
                progress > 0 -> "${favs}★ ${progress}ep"
                else -> "${favs}★ ${exp}e"
            }

            views.setTextColor(labelId, labelColor)
            views.setTextViewText(countId, total.toString())
            views.setTextColor(countId, Color.WHITE)
            views.setTextViewText(subId, subLabel)
            views.setTextColor(subId, Color.parseColor("#FFB4BED0"))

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
