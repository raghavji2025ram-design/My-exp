package com.example.ui.components

import androidx.activity.compose.BackHandler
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
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.material3.ripple
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.zIndex
import com.example.R
import com.example.model.PosterCard
import com.example.model.formatCardRating
import com.example.model.sanitizeOneLineNote
import com.example.ui.theme.CrispText
import com.example.ui.theme.LocalSectionTheme
import com.example.ui.theme.ObsidianBackground

/**
 * Minimal, clean back-face tracker overlay shown on non-secret center cards:
 * - Top-Left: titled season pill ("Season 1", "Season 2", "Season 3"...) — tap to switch season
 * - Top-Right: compact rating pill ("★ 9" or "★ --") — tap to edit
 * - Bottom: sleek subtle fade with Episode counter ("EP 12" + quick "+1") and single-line note
 * Leaves the center artwork/glass completely uncluttered and tappable to flip back to front.
 */
@Composable
fun CardBackTrackerOverlay(
    card: PosterCard,
    isHinglish: Boolean,
    testTagPrefix: String,
    isMusicCategory: Boolean = false,
    onCycleSeason: () -> Unit,
    onIncrementEpisode: () -> Unit,
    onOpenEditor: () -> Unit,
    modifier: Modifier = Modifier
) {
    val sectionTheme = LocalSectionTheme.current
    val seasonLabel = if (isMusicCategory) {
        stringResource(R.string.card_back_music_badge)
    } else {
        stringResource(R.string.card_back_season_format, card.safeActiveSeason)
    }
    val episodeLabel = if (isMusicCategory) {
        stringResource(R.string.card_back_music_plays_format, card.currentEpisode)
    } else {
        stringResource(R.string.card_back_episode_format, card.currentEpisode)
    }
    val ratingFormatted = card.formattedRating
    val ratingLabel = if (ratingFormatted != null) {
        stringResource(R.string.card_back_rating_format, ratingFormatted)
    } else {
        stringResource(R.string.card_back_rating_empty)
    }
    val noteDisplay = card.oneLineNote.ifBlank {
        stringResource(if (isHinglish) R.string.card_back_add_note_hi else R.string.card_back_add_note)
    }
    val hasNote = card.oneLineNote.isNotBlank()

    val cycleSeasonCd = stringResource(R.string.cd_cycle_season)
    val incrementEpCd = stringResource(R.string.cd_increment_episode)
    val editBackCd = stringResource(R.string.cd_edit_card_back)

    val glassBg = ObsidianBackground.copy(alpha = 0.64f)
    val glassBorder = CrispText.copy(alpha = 0.24f)

    Box(modifier = modifier.fillMaxSize()) {
        // Subtle bottom-only readability fade so middle artwork stays untouched
        Box(
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth()
                .height(82.dp)
                .background(
                    Brush.verticalGradient(
                        colors = listOf(
                            Color.Transparent,
                            ObsidianBackground.copy(alpha = 0.56f),
                            ObsidianBackground.copy(alpha = 0.84f)
                        )
                    )
                )
        )

        // Top Row: Season title pill (left) + Rating pill (right)
        Row(
            modifier = Modifier
                .align(Alignment.TopCenter)
                .fillMaxWidth()
                .padding(horizontal = 6.dp, vertical = 4.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                modifier = Modifier
                    .weight(1f, fill = false)
                    .minimumInteractiveComponentSize()
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = ripple(bounded = false, radius = 22.dp),
                        onClick = if (isMusicCategory) onOpenEditor else onCycleSeason
                    )
                    .semantics { contentDescription = if (isMusicCategory) editBackCd else cycleSeasonCd }
                    .testTag("${testTagPrefix}_back_season_pill"),
                contentAlignment = Alignment.CenterStart
            ) {
                Box(
                    modifier = Modifier
                        .padding(start = 6.dp)
                        .clip(CircleShape)
                        .background(glassBg)
                        .border(0.8.dp, sectionTheme.accentTint.copy(alpha = 0.55f), CircleShape)
                        .padding(horizontal = 8.dp, vertical = 3.dp)
                ) {
                    Text(
                        text = seasonLabel,
                        style = MaterialTheme.typography.labelSmall.copy(
                            fontSize = 10.sp,
                            fontWeight = FontWeight.SemiBold,
                            letterSpacing = 0.2.sp
                        ),
                        color = CrispText,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }

            Box(
                modifier = Modifier
                    .minimumInteractiveComponentSize()
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = ripple(bounded = false, radius = 22.dp),
                        onClick = onOpenEditor
                    )
                    .semantics { contentDescription = editBackCd }
                    .testTag("${testTagPrefix}_back_rating_pill"),
                contentAlignment = Alignment.CenterEnd
            ) {
                Box(
                    modifier = Modifier
                        .padding(end = 6.dp)
                        .clip(CircleShape)
                        .background(glassBg)
                        .border(
                            0.8.dp,
                            if (ratingFormatted != null) {
                                Color(0xFFF6D365).copy(alpha = 0.65f)
                            } else {
                                glassBorder
                            },
                            CircleShape
                        )
                        .padding(horizontal = 7.dp, vertical = 3.dp)
                ) {
                    Text(
                        text = ratingLabel,
                        style = MaterialTheme.typography.labelSmall.copy(
                            fontSize = 10.sp,
                            fontWeight = FontWeight.Bold
                        ),
                        color = if (ratingFormatted != null) Color(0xFFF6D365) else CrispText.copy(alpha = 0.78f),
                        maxLines = 1
                    )
                }
            }
        }

        // Bottom Footer: Episode counter + 1-line note (left) & +1 button (right)
        Row(
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth()
                .padding(start = 10.dp, end = 6.dp, bottom = 6.dp),
            verticalAlignment = Alignment.Bottom,
            horizontalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            Column(
                modifier = Modifier
                    .weight(1f)
                    .minimumInteractiveComponentSize()
                    .clip(RoundedCornerShape(18.dp))
                    .clickable(onClick = onOpenEditor)
                    .padding(horizontal = 4.dp, vertical = 4.dp)
                    .semantics { contentDescription = editBackCd }
                    .testTag("${testTagPrefix}_back_edit_area"),
                verticalArrangement = Arrangement.Bottom
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(5.dp)
                ) {
                    Text(
                        text = episodeLabel,
                        style = MaterialTheme.typography.labelMedium.copy(
                            fontSize = 12.sp,
                            fontWeight = FontWeight.ExtraBold,
                            letterSpacing = 0.3.sp
                        ),
                        color = CrispText,
                        maxLines = 1
                    )
                    Icon(
                        imageVector = Icons.Rounded.Edit,
                        contentDescription = null,
                        tint = CrispText.copy(alpha = 0.65f),
                        modifier = Modifier.size(11.dp)
                    )
                }
                Spacer(modifier = Modifier.height(1.dp))
                Text(
                    text = noteDisplay,
                    style = MaterialTheme.typography.bodySmall.copy(
                        fontSize = 10.5.sp,
                        fontWeight = if (hasNote) FontWeight.Medium else FontWeight.Normal
                    ),
                    color = if (hasNote) CrispText.copy(alpha = 0.92f) else CrispText.copy(alpha = 0.58f),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }

            Box(
                modifier = Modifier
                    .defaultMinSize(minWidth = 42.dp, minHeight = 48.dp)
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = ripple(bounded = false, radius = 22.dp),
                        onClick = onIncrementEpisode
                    )
                    .semantics { contentDescription = incrementEpCd }
                    .testTag("${testTagPrefix}_back_ep_plus_button"),
                contentAlignment = Alignment.BottomEnd
            ) {
                Box(
                    modifier = Modifier
                        .padding(end = 6.dp, bottom = 6.dp)
                        .clip(CircleShape)
                        .background(sectionTheme.accentFill)
                        .padding(horizontal = 9.dp, vertical = 4.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = stringResource(R.string.card_back_ep_plus_one),
                        style = MaterialTheme.typography.labelSmall.copy(
                            fontSize = 10.5.sp,
                            fontWeight = FontWeight.ExtraBold
                        ),
                        color = sectionTheme.onAccentFill,
                        maxLines = 1
                    )
                }
            }
        }
    }
}

/**
 * Clean, spacious modal sheet/dialog for editing a card's Seasons (Season 1, Season 2, Season 3...),
 * per-season watched episodes, 1-10 rating, and single-line note without crowding the card back.
 */
@Composable
fun CardBackEditorModal(
    card: PosterCard?,
    isHinglish: Boolean,
    isMusicCategory: Boolean = false,
    onSave: (
        activeSeason: Int,
        seasonCount: Int,
        seasonEpisodes: Map<Int, Int>,
        rating: Float?,
        oneLineNote: String
    ) -> Unit,
    onDismiss: () -> Unit
) {
    if (card == null) return

    BackHandler(enabled = true) { onDismiss() }

    val sectionTheme = LocalSectionTheme.current
    val focusManager = LocalFocusManager.current
    val dialogShape = RoundedCornerShape(36.dp)

    var selectedSeason by remember(card.id) { mutableIntStateOf(card.safeActiveSeason) }
    var seasonCount by remember(card.id) { mutableIntStateOf(card.safeSeasonCount) }
    var episodesMap by remember(card.id) { mutableStateOf(card.seasonEpisodes) }
    var selectedRating by remember(card.id) { mutableStateOf(card.rating) }
    var noteText by remember(card.id) { mutableStateOf(card.oneLineNote) }

    val activeEpisodeCount = (episodesMap[selectedSeason] ?: 0).coerceIn(0, PosterCard.MAX_EPISODES)
    val selectedSeasonTitle = stringResource(R.string.card_back_season_format, selectedSeason)
    val ratingText = formatCardRating(selectedRating)

    fun adjustEpisodes(delta: Int) {
        val next = (activeEpisodeCount + delta).coerceIn(0, PosterCard.MAX_EPISODES)
        episodesMap = episodesMap.toMutableMap().apply {
            if (next == 0) remove(selectedSeason) else put(selectedSeason, next)
        }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .zIndex(28f)
            .background(ObsidianBackground.copy(alpha = 0.72f))
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = onDismiss
            )
            .statusBarsPadding()
            .navigationBarsPadding()
            .imePadding()
            .padding(horizontal = 16.dp, vertical = 16.dp),
        contentAlignment = Alignment.Center
    ) {
        Column(
            modifier = Modifier
                .widthIn(max = 420.dp)
                .fillMaxWidth()
                .clip(dialogShape)
                .background(sectionTheme.panelBg)
                .border(
                    width = 1.4.dp,
                    brush = Brush.linearGradient(
                        colors = listOf(sectionTheme.cardOutlineSecondary, sectionTheme.cardOutline)
                    ),
                    shape = dialogShape
                )
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null,
                    onClick = {}
                )
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 18.dp, vertical = 16.dp)
                .testTag("card_back_editor_modal"),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            // Header
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = card.title.ifBlank { stringResource(R.string.card_back_editor_title) },
                        style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                        color = sectionTheme.primaryText,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = stringResource(
                            when {
                                isMusicCategory && isHinglish -> R.string.card_back_music_editor_subtitle_hi
                                isMusicCategory -> R.string.card_back_music_editor_subtitle
                                isHinglish -> R.string.card_back_editor_subtitle_hi
                                else -> R.string.card_back_editor_subtitle
                            }
                        ),
                        style = MaterialTheme.typography.bodySmall,
                        color = sectionTheme.secondaryText,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }

                val closeCd = stringResource(R.string.cd_close_back_editor)
                Box(
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .clip(CircleShape)
                        .clickable(onClick = onDismiss)
                        .semantics { contentDescription = closeCd }
                        .testTag("card_back_editor_close"),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Close,
                        contentDescription = null,
                        tint = sectionTheme.secondaryText,
                        modifier = Modifier.size(20.dp)
                    )
                }
            }

            // 1. Seasons (Season 1, Season 2, Season 3...) — hidden for Music cards
            if (!isMusicCategory) {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    text = stringResource(R.string.card_back_editor_seasons),
                    style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
                    color = sectionTheme.primaryText
                )
                LazyRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    contentPadding = PaddingValues(end = 4.dp)
                ) {
                    items((1..seasonCount).toList()) { seasonNum ->
                        val isSelected = seasonNum == selectedSeason
                        val epCount = episodesMap[seasonNum] ?: 0
                        val seasonText = stringResource(R.string.card_back_season_format, seasonNum)
                        val label = if (epCount > 0) "$seasonText • $epCount" else seasonText

                        Box(
                            modifier = Modifier
                                .height(40.dp)
                                .clip(CircleShape)
                                .background(
                                    if (isSelected) sectionTheme.accentFill else sectionTheme.deepContainer
                                )
                                .border(
                                    width = 1.dp,
                                    color = if (isSelected) {
                                        sectionTheme.accentFill
                                    } else {
                                        sectionTheme.accentTint.copy(alpha = 0.35f)
                                    },
                                    shape = CircleShape
                                )
                                .clickable { selectedSeason = seasonNum }
                                .padding(horizontal = 14.dp)
                                .testTag("card_back_season_chip_$seasonNum"),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = label,
                                style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                                color = if (isSelected) sectionTheme.onAccentFill else sectionTheme.onDeepContainer,
                                maxLines = 1
                            )
                        }
                    }

                    if (seasonCount < PosterCard.MAX_SEASONS) {
                        item {
                            Box(
                                modifier = Modifier
                                    .height(40.dp)
                                    .clip(CircleShape)
                                    .background(sectionTheme.deepContainer.copy(alpha = 0.55f))
                                    .border(
                                        width = 1.dp,
                                        color = sectionTheme.accentTint.copy(alpha = 0.45f),
                                        shape = CircleShape
                                    )
                                    .clickable {
                                        val nextCount = (seasonCount + 1).coerceAtMost(PosterCard.MAX_SEASONS)
                                        seasonCount = nextCount
                                        selectedSeason = nextCount
                                    }
                                    .padding(horizontal = 12.dp)
                                    .testTag("card_back_add_season_chip"),
                                contentAlignment = Alignment.Center
                            ) {
                                Text(
                                    text = stringResource(R.string.card_back_editor_add_season),
                                    style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Medium),
                                    color = sectionTheme.accentTint,
                                    maxLines = 1
                                )
                            }
                        }
                    }
                }
            }
            }

            // 2. Episode / Replay Counter for Selected Season (or Track)
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    text = if (isMusicCategory) {
                        stringResource(
                            if (isHinglish) R.string.card_back_music_editor_plays_hi else R.string.card_back_music_editor_plays
                        )
                    } else {
                        stringResource(
                            if (isHinglish) R.string.card_back_editor_episodes_hi else R.string.card_back_editor_episodes,
                            selectedSeasonTitle
                        )
                    },
                    style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
                    color = sectionTheme.primaryText
                )
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(CircleShape)
                        .background(sectionTheme.deepContainer.copy(alpha = 0.72f))
                        .border(1.dp, sectionTheme.accentTint.copy(alpha = 0.25f), CircleShape)
                        .padding(horizontal = 8.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    EpisodeStepButton(
                        label = "-5",
                        enabled = activeEpisodeCount > 0,
                        testTag = "card_back_ep_minus_5",
                        onClick = { adjustEpisodes(-5) }
                    )
                    EpisodeStepButton(
                        label = "-1",
                        enabled = activeEpisodeCount > 0,
                        testTag = "card_back_ep_minus_1",
                        onClick = { adjustEpisodes(-1) }
                    )
                    Text(
                        text = if (isMusicCategory) {
                            stringResource(R.string.card_back_music_plays_format, activeEpisodeCount)
                        } else {
                            stringResource(R.string.card_back_episode_format, activeEpisodeCount)
                        },
                        style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.ExtraBold),
                        color = sectionTheme.primaryText,
                        textAlign = TextAlign.Center,
                        modifier = Modifier
                            .weight(1f)
                            .testTag("card_back_ep_value")
                    )
                    EpisodeStepButton(
                        label = "+1",
                        enabled = activeEpisodeCount < PosterCard.MAX_EPISODES,
                        accented = true,
                        testTag = "card_back_ep_plus_1",
                        onClick = { adjustEpisodes(1) }
                    )
                    EpisodeStepButton(
                        label = "+5",
                        enabled = activeEpisodeCount < PosterCard.MAX_EPISODES,
                        testTag = "card_back_ep_plus_5",
                        onClick = { adjustEpisodes(5) }
                    )
                }
            }

            // 3. Rating Selector (1 to 10)
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(
                        text = stringResource(R.string.card_back_editor_rating),
                        style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
                        color = sectionTheme.primaryText
                    )
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        if (ratingText != null) {
                            Text(
                                text = "★ ${stringResource(R.string.card_back_editor_rating_value, ratingText)}",
                                style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold),
                                color = Color(0xFFF6D365)
                            )
                            Text(
                                text = stringResource(
                                    if (isHinglish) R.string.card_back_editor_clear_rating_hi else R.string.card_back_editor_clear_rating
                                ),
                                style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                                color = sectionTheme.accentTint,
                                modifier = Modifier
                                    .clip(CircleShape)
                                    .clickable { selectedRating = null }
                                    .padding(horizontal = 8.dp, vertical = 4.dp)
                                    .testTag("card_back_rating_clear")
                            )
                        }
                    }
                }

                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    listOf(1..5, 6..10).forEach { range ->
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            range.forEach { score ->
                                val isSelected = selectedRating?.toInt() == score
                                Box(
                                    modifier = Modifier
                                        .weight(1f)
                                        .height(40.dp)
                                        .clip(CircleShape)
                                        .background(
                                            if (isSelected) sectionTheme.accentFill else sectionTheme.deepContainer
                                        )
                                        .border(
                                            width = 1.dp,
                                            color = if (isSelected) {
                                                sectionTheme.accentFill
                                            } else {
                                                sectionTheme.accentTint.copy(alpha = 0.25f)
                                            },
                                            shape = CircleShape
                                        )
                                        .clickable {
                                            selectedRating = if (isSelected) null else score.toFloat()
                                        }
                                        .testTag("card_back_rating_chip_$score"),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Text(
                                        text = score.toString(),
                                        style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold),
                                        color = if (isSelected) sectionTheme.onAccentFill else sectionTheme.onDeepContainer
                                    )
                                }
                            }
                        }
                    }
                }
            }

            // 4. One-Line Note
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = stringResource(R.string.card_back_editor_note),
                        style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
                        color = sectionTheme.primaryText
                    )
                    Text(
                        text = "${noteText.length}/${PosterCard.MAX_NOTE_LENGTH}",
                        style = MaterialTheme.typography.labelSmall,
                        color = sectionTheme.secondaryText
                    )
                }
                OutlinedTextField(
                    value = noteText,
                    onValueChange = { raw ->
                        val cleaned = raw.replace("\n", " ").replace("\r", " ")
                        if (cleaned.length <= PosterCard.MAX_NOTE_LENGTH) {
                            noteText = cleaned
                        } else {
                            noteText = cleaned.take(PosterCard.MAX_NOTE_LENGTH)
                        }
                    },
                    singleLine = true,
                    placeholder = {
                        Text(
                            text = stringResource(
                                when {
                                    isMusicCategory && isHinglish -> R.string.card_back_music_editor_note_hint_hi
                                    isMusicCategory -> R.string.card_back_music_editor_note_hint
                                    isHinglish -> R.string.card_back_editor_note_hint_hi
                                    else -> R.string.card_back_editor_note_hint
                                }
                            ),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    },
                    keyboardOptions = KeyboardOptions(
                        capitalization = KeyboardCapitalization.Sentences,
                        imeAction = ImeAction.Done
                    ),
                    keyboardActions = KeyboardActions(
                        onDone = { focusManager.clearFocus() }
                    ),
                    shape = RoundedCornerShape(26.dp),
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedTextColor = sectionTheme.primaryText,
                        unfocusedTextColor = sectionTheme.primaryText,
                        focusedBorderColor = sectionTheme.accentTint,
                        unfocusedBorderColor = sectionTheme.accentTint.copy(alpha = 0.35f),
                        focusedContainerColor = sectionTheme.deepContainer.copy(alpha = 0.45f),
                        unfocusedContainerColor = sectionTheme.deepContainer.copy(alpha = 0.35f)
                    ),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("card_back_note_input")
                )
            }

            // Save Button
            Button(
                onClick = {
                    onSave(
                        selectedSeason,
                        seasonCount,
                        episodesMap,
                        selectedRating,
                        sanitizeOneLineNote(noteText)
                    )
                },
                shape = CircleShape,
                colors = ButtonDefaults.buttonColors(
                    containerColor = sectionTheme.accentFill,
                    contentColor = sectionTheme.onAccentFill
                ),
                modifier = Modifier
                    .fillMaxWidth()
                    .height(48.dp)
                    .testTag("card_back_editor_save")
            ) {
                Text(
                    text = stringResource(
                        if (isHinglish) R.string.card_back_editor_save_hi else R.string.card_back_editor_save
                    ),
                    style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold)
                )
            }
        }
    }
}

@Composable
private fun EpisodeStepButton(
    label: String,
    enabled: Boolean,
    testTag: String,
    accented: Boolean = false,
    onClick: () -> Unit
) {
    val sectionTheme = LocalSectionTheme.current
    Box(
        modifier = Modifier
            .minimumInteractiveComponentSize()
            .clip(CircleShape)
            .background(
                when {
                    accented && enabled -> sectionTheme.accentFill
                    else -> sectionTheme.panelBg.copy(alpha = if (enabled) 0.9f else 0.4f)
                }
            )
            .clickable(enabled = enabled, onClick = onClick)
            .padding(horizontal = 10.dp, vertical = 8.dp)
            .testTag(testTag),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold),
            color = when {
                accented && enabled -> sectionTheme.onAccentFill
                enabled -> sectionTheme.primaryText
                else -> sectionTheme.secondaryText.copy(alpha = 0.45f)
            }
        )
    }
}
