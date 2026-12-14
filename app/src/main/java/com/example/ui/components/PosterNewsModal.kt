package com.example.ui.components

import android.content.Intent
import android.net.Uri
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.zIndex
import coil.compose.AsyncImage
import coil.request.ImageRequest
import com.example.R
import com.example.model.MediaCategory
import com.example.model.MediaNewsArticle
import com.example.model.MediaNewsState
import com.example.ui.theme.LocalSectionTheme
import com.example.ui.theme.ObsidianBackground
import java.io.File

private val NewsSheetShape = RoundedCornerShape(topStart = 38.dp, topEnd = 38.dp)
private val NewsCardShape = RoundedCornerShape(26.dp)

/**
 * Top-left clickable news icon badge overlaid directly on poster cards.
 * Keeps a 48dp accessible hit area while staying visually compact in the top-left corner.
 */
@Composable
fun CardNewsIconButton(
    title: String,
    onClick: () -> Unit,
    testTag: String,
    modifier: Modifier = Modifier,
    compact: Boolean = false
) {
    val sectionTheme = LocalSectionTheme.current
    val badgeSize = if (compact) 26.dp else 28.dp
    val iconSize = if (compact) 14.dp else 15.dp
    val insetPadding = if (compact) 8.dp else 9.dp

    Box(
        modifier = modifier
            .size(48.dp)
            .clickable(onClick = onClick)
            .padding(start = insetPadding, top = insetPadding)
            .testTag(testTag),
        contentAlignment = Alignment.TopStart
    ) {
        Box(
            modifier = Modifier
                .size(badgeSize)
                .clip(CircleShape)
                .background(ObsidianBackground.copy(alpha = 0.84f))
                .border(0.95.dp, sectionTheme.accentTint.copy(alpha = 0.78f), CircleShape),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                painter = painterResource(R.drawable.ic_newspaper),
                contentDescription = stringResource(R.string.cd_open_card_news, title),
                tint = sectionTheme.accentTint,
                modifier = Modifier.size(iconSize)
            )
        }
    }
}

@Composable
fun PosterNewsModal(
    isOpen: Boolean,
    targetTitle: String,
    targetCategory: MediaCategory,
    targetPosterUrl: String?,
    newsState: MediaNewsState,
    isHinglish: Boolean,
    onDismiss: () -> Unit,
    onRetry: () -> Unit
) {
    BackHandler(enabled = isOpen) {
        onDismiss()
    }

    val sectionTheme = LocalSectionTheme.current
    val context = LocalContext.current

    Box(
        modifier = Modifier
            .fillMaxSize()
            .zIndex(28f),
        contentAlignment = Alignment.BottomCenter
    ) {
        AnimatedVisibility(
            visible = isOpen,
            enter = fadeIn(),
            exit = fadeOut()
        ) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(ObsidianBackground.copy(alpha = sectionTheme.backdropScrimAlpha))
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null,
                        onClick = onDismiss
                    )
                    .testTag("news_modal_backdrop")
            )
        }

        AnimatedVisibility(
            visible = isOpen,
            enter = slideInVertically { it } + fadeIn(),
            exit = slideOutVertically { it } + fadeOut()
        ) {
            val resolvedPoster = (newsState as? MediaNewsState.Success)?.info?.posterUrl ?: targetPosterUrl

            Column(
                modifier = Modifier
                    .widthIn(max = 440.dp)
                    .fillMaxWidth()
                    .fillMaxHeight(0.84f)
                    .statusBarsPadding()
                    .clip(NewsSheetShape)
                    .background(sectionTheme.panelBg)
                    .border(1.dp, sectionTheme.accentTint.copy(alpha = 0.25f), NewsSheetShape)
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null,
                        onClick = {}
                    )
                    .navigationBarsPadding()
                    .padding(horizontal = 16.dp)
                    .testTag("news_modal_sheet")
            ) {
                Spacer(modifier = Modifier.height(10.dp))

                Box(
                    modifier = Modifier
                        .align(Alignment.CenterHorizontally)
                        .size(width = 44.dp, height = 5.dp)
                        .clip(CircleShape)
                        .background(sectionTheme.secondaryText.copy(alpha = 0.45f))
                )

                Spacer(modifier = Modifier.height(12.dp))

                // Header with card poster thumbnail + title + close button
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    if (!resolvedPoster.isNullOrBlank()) {
                        val imageData: Any = remember(resolvedPoster) {
                            if (resolvedPoster.startsWith("http")) resolvedPoster else File(resolvedPoster)
                        }
                        val thumbRequest = remember(imageData, context) {
                            ImageRequest.Builder(context)
                                .data(imageData)
                                .crossfade(120)
                                .build()
                        }
                        AsyncImage(
                            model = thumbRequest,
                            contentDescription = targetTitle,
                            contentScale = ContentScale.Crop,
                            modifier = Modifier
                                .width(50.dp)
                                .aspectRatio(targetCategory.cardAspectRatio)
                                .clip(RoundedCornerShape(16.dp))
                                .border(1.dp, sectionTheme.accentTint.copy(alpha = 0.4f), RoundedCornerShape(16.dp))
                        )
                    } else {
                        Box(
                            modifier = Modifier
                                .width(50.dp)
                                .aspectRatio(targetCategory.cardAspectRatio)
                                .clip(RoundedCornerShape(16.dp))
                                .background(sectionTheme.surfaceElevated)
                                .border(1.dp, sectionTheme.accentTint.copy(alpha = 0.4f), RoundedCornerShape(16.dp)),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                painter = painterResource(R.drawable.ic_newspaper),
                                contentDescription = null,
                                tint = sectionTheme.accentTint,
                                modifier = Modifier.size(20.dp)
                            )
                        }
                    }

                    Column(
                        modifier = Modifier.weight(1f),
                        verticalArrangement = Arrangement.spacedBy(2.dp)
                    ) {
                        Text(
                            text = stringResource(
                                if (isHinglish) R.string.news_sheet_kicker_hi else R.string.news_sheet_kicker
                            ),
                            style = MaterialTheme.typography.labelSmall.copy(
                                fontWeight = FontWeight.Bold,
                                letterSpacing = 0.5.sp
                            ),
                            color = sectionTheme.accentTint,
                            maxLines = 1
                        )
                        Text(
                            text = targetTitle,
                            style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                            color = sectionTheme.primaryText,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = stringResource(
                                when (targetCategory) {
                                    MediaCategory.ANIME -> R.string.category_anime
                                    MediaCategory.SERIES -> R.string.category_series
                                    MediaCategory.MOVIE -> R.string.category_movie
                                    MediaCategory.ANIMATED -> R.string.category_animated
                                    MediaCategory.MUSIC -> R.string.category_music
                                }
                            ),
                            style = MaterialTheme.typography.labelSmall,
                            color = sectionTheme.secondaryText,
                            maxLines = 1
                        )
                    }

                    IconButton(
                        onClick = onDismiss,
                        modifier = Modifier
                            .size(48.dp)
                            .clip(CircleShape)
                            .background(sectionTheme.surfaceElevated)
                            .border(1.dp, sectionTheme.subtleBorder, CircleShape)
                            .testTag("news_close_button")
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Close,
                            contentDescription = stringResource(R.string.cd_close_news_sheet),
                            tint = sectionTheme.primaryText
                        )
                    }
                }

                Spacer(modifier = Modifier.height(14.dp))

                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f),
                    contentAlignment = Alignment.Center
                ) {
                    when (newsState) {
                        MediaNewsState.Idle,
                        MediaNewsState.Loading -> {
                            Column(
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.spacedBy(12.dp),
                                modifier = Modifier
                                    .padding(horizontal = 24.dp)
                                    .testTag("news_loading_state")
                            ) {
                                CircularProgressIndicator(
                                    color = sectionTheme.accentTint,
                                    trackColor = sectionTheme.deepContainer.copy(alpha = 0.35f),
                                    modifier = Modifier.size(38.dp)
                                )
                                Text(
                                    text = stringResource(
                                        if (isHinglish) R.string.news_loading_hi else R.string.news_loading
                                    ),
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = sectionTheme.secondaryText,
                                    textAlign = TextAlign.Center
                                )
                            }
                        }

                        MediaNewsState.Error -> {
                            Column(
                                modifier = Modifier
                                    .widthIn(min = 220.dp, max = 300.dp)
                                    .clip(NewsCardShape)
                                    .background(sectionTheme.surfaceElevated)
                                    .border(1.dp, sectionTheme.accentTint.copy(alpha = 0.3f), NewsCardShape)
                                    .padding(20.dp)
                                    .testTag("news_error_state"),
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.spacedBy(12.dp)
                            ) {
                                Icon(
                                    painter = painterResource(R.drawable.ic_newspaper),
                                    contentDescription = null,
                                    tint = sectionTheme.accentTint,
                                    modifier = Modifier.size(28.dp)
                                )
                                Text(
                                    text = stringResource(
                                        if (isHinglish) R.string.news_error_hi else R.string.news_error
                                    ),
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = sectionTheme.primaryText,
                                    textAlign = TextAlign.Center
                                )
                                Box(
                                    modifier = Modifier
                                        .height(42.dp)
                                        .clip(CircleShape)
                                        .background(sectionTheme.accentFill)
                                        .clickable(onClick = onRetry)
                                        .padding(horizontal = 22.dp)
                                        .testTag("news_retry_button"),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Text(
                                        text = stringResource(R.string.search_retry),
                                        style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold),
                                        color = sectionTheme.onAccentFill
                                    )
                                }
                            }
                        }

                        is MediaNewsState.Success -> {
                            val info = newsState.info
                            LazyColumn(
                                modifier = Modifier
                                    .fillMaxSize()
                                    .testTag("news_content_list"),
                                contentPadding = PaddingValues(bottom = 22.dp),
                                verticalArrangement = Arrangement.spacedBy(12.dp)
                            ) {
                                if (!info.nextEpisodeLabel.isNullOrBlank()) {
                                    item(key = "next_episode_card") {
                                        Column(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .clip(NewsCardShape)
                                                .background(
                                                    if (sectionTheme.isLight) sectionTheme.deepContainer
                                                    else sectionTheme.deepContainer.copy(alpha = 0.42f)
                                                )
                                                .border(
                                                    1.2.dp,
                                                    sectionTheme.accentTint.copy(alpha = 0.6f),
                                                    NewsCardShape
                                                )
                                                .padding(14.dp)
                                                .testTag("news_next_episode_card"),
                                            verticalArrangement = Arrangement.spacedBy(6.dp)
                                        ) {
                                            Row(
                                                modifier = Modifier.fillMaxWidth(),
                                                horizontalArrangement = Arrangement.SpaceBetween,
                                                verticalAlignment = Alignment.CenterVertically
                                            ) {
                                                Text(
                                                    text = stringResource(
                                                        if (isHinglish) R.string.news_label_next_episode_hi
                                                        else R.string.news_label_next_episode
                                                    ),
                                                    style = MaterialTheme.typography.labelMedium.copy(
                                                        fontWeight = FontWeight.Bold
                                                    ),
                                                    color = sectionTheme.accentTint
                                                )
                                                if (!info.nextEpisodeCountdown.isNullOrBlank()) {
                                                    Box(
                                                        modifier = Modifier
                                                            .clip(CircleShape)
                                                            .background(sectionTheme.accentFill)
                                                            .padding(horizontal = 10.dp, vertical = 3.dp)
                                                    ) {
                                                        Text(
                                                            text = info.nextEpisodeCountdown,
                                                            style = MaterialTheme.typography.labelSmall.copy(
                                                                fontWeight = FontWeight.ExtraBold
                                                            ),
                                                            color = sectionTheme.onAccentFill,
                                                            maxLines = 1
                                                        )
                                                    }
                                                }
                                            }
                                            Text(
                                                text = info.nextEpisodeLabel,
                                                style = MaterialTheme.typography.titleSmall.copy(
                                                    fontWeight = FontWeight.Bold
                                                ),
                                                color = sectionTheme.onDeepContainer
                                            )
                                        }
                                    }
                                }

                                // Status & Release Date grid row
                                item(key = "status_release_row") {
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                                    ) {
                                        NewsInfoBox(
                                            label = stringResource(R.string.news_label_status),
                                            value = info.statusLabel,
                                            modifier = Modifier.weight(1f)
                                        )
                                        NewsInfoBox(
                                            label = stringResource(
                                                if (isHinglish) R.string.news_label_release_hi
                                                else R.string.news_label_release
                                            ),
                                            value = info.releaseDateLabel,
                                            modifier = Modifier.weight(1f)
                                        )
                                    }
                                }

                                if (!info.scheduleOrRuntimeLabel.isNullOrBlank()) {
                                    item(key = "schedule_details_box") {
                                        NewsInfoBox(
                                            label = stringResource(
                                                if (isHinglish) R.string.news_label_schedule_hi
                                                else R.string.news_label_schedule
                                            ),
                                            value = info.scheduleOrRuntimeLabel,
                                            modifier = Modifier.fillMaxWidth()
                                        )
                                    }
                                }

                                if (!info.overview.isNullOrBlank()) {
                                    item(key = "overview_box") {
                                        Column(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .clip(NewsCardShape)
                                                .background(sectionTheme.surfaceElevated)
                                                .border(1.dp, sectionTheme.subtleBorder, NewsCardShape)
                                                .padding(14.dp),
                                            verticalArrangement = Arrangement.spacedBy(5.dp)
                                        ) {
                                            Text(
                                                text = stringResource(
                                                    if (isHinglish) R.string.news_label_overview_hi
                                                    else R.string.news_label_overview
                                                ),
                                                style = MaterialTheme.typography.labelMedium.copy(
                                                    fontWeight = FontWeight.Bold
                                                ),
                                                color = sectionTheme.accentTint
                                            )
                                            Text(
                                                text = info.overview,
                                                style = MaterialTheme.typography.bodySmall.copy(lineHeight = 18.sp),
                                                color = sectionTheme.primaryText
                                            )
                                        }
                                    }
                                }

                                item(key = "latest_news_header") {
                                    Text(
                                        text = stringResource(
                                            if (isHinglish) R.string.news_section_latest_hi
                                            else R.string.news_section_latest
                                        ),
                                        style = MaterialTheme.typography.titleSmall.copy(
                                            fontWeight = FontWeight.Bold
                                        ),
                                        color = sectionTheme.primaryText,
                                        modifier = Modifier.padding(top = 4.dp)
                                    )
                                }

                                if (info.articles.isEmpty()) {
                                    item(key = "articles_empty") {
                                        Box(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .clip(NewsCardShape)
                                                .background(sectionTheme.surfaceElevated)
                                                .border(1.dp, sectionTheme.subtleBorder, NewsCardShape)
                                                .padding(16.dp),
                                            contentAlignment = Alignment.Center
                                        ) {
                                            Text(
                                                text = stringResource(
                                                    if (isHinglish) R.string.news_articles_empty_hi
                                                    else R.string.news_articles_empty
                                                ),
                                                style = MaterialTheme.typography.bodySmall,
                                                color = sectionTheme.secondaryText,
                                                textAlign = TextAlign.Center
                                            )
                                        }
                                    }
                                } else {
                                    itemsIndexed(
                                        items = info.articles,
                                        key = { idx, article -> "${idx}_${article.title}" }
                                    ) { index, article ->
                                        NewsArticleCard(
                                            article = article,
                                            testTag = "news_article_card_$index",
                                            onClick = {
                                                if (article.url.startsWith("https://") || article.url.startsWith("http://")) {
                                                    runCatching {
                                                        context.startActivity(
                                                            Intent(Intent.ACTION_VIEW, Uri.parse(article.url))
                                                        )
                                                    }
                                                }
                                            }
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun NewsInfoBox(
    label: String,
    value: String,
    modifier: Modifier = Modifier
) {
    val sectionTheme = LocalSectionTheme.current
    Column(
        modifier = modifier
            .clip(NewsCardShape)
            .background(sectionTheme.surfaceElevated)
            .border(1.dp, sectionTheme.subtleBorder, NewsCardShape)
            .padding(horizontal = 13.dp, vertical = 11.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
            color = sectionTheme.accentTint,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
        Text(
            text = value,
            style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.SemiBold),
            color = sectionTheme.primaryText,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis
        )
    }
}

@Composable
private fun NewsArticleCard(
    article: MediaNewsArticle,
    testTag: String,
    onClick: () -> Unit
) {
    val sectionTheme = LocalSectionTheme.current
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(NewsCardShape)
            .background(sectionTheme.surfaceElevated)
            .border(1.dp, sectionTheme.subtleBorder, NewsCardShape)
            .clickable(onClick = onClick)
            .padding(14.dp)
            .testTag(testTag),
        verticalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = "${article.source} • ${article.publishedAt}",
                style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                color = sectionTheme.accentTint,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f)
            )
            Spacer(modifier = Modifier.width(8.dp))
            Icon(
                painter = painterResource(R.drawable.ic_open_in_new),
                contentDescription = null,
                tint = sectionTheme.secondaryText,
                modifier = Modifier.size(15.dp)
            )
        }
        Text(
            text = article.title,
            style = MaterialTheme.typography.bodyMedium.copy(
                fontWeight = FontWeight.Bold,
                lineHeight = 19.sp
            ),
            color = sectionTheme.primaryText,
            maxLines = 3,
            overflow = TextOverflow.Ellipsis
        )
        if (article.summary.isNotBlank()) {
            Text(
                text = article.summary,
                style = MaterialTheme.typography.bodySmall.copy(lineHeight = 17.sp),
                color = sectionTheme.secondaryText,
                maxLines = 3,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}
