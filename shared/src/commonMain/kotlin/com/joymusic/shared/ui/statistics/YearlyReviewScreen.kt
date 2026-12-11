/*
 * JoyMusic Project (C) 2026
 * Licensed under GPL-3.0 | See git history for contributors
 */

@file:OptIn(ExperimentalMaterial3ExpressiveApi::class)

package com.joymusic.shared.ui.statistics

import androidx.compose.animation.core.animateIntAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.joymusic.shared.ui.components.images.AsyncImage
import com.joymusic.shared.ui.icons.JoyMusicIcons
import com.joymusic.shared.ui.navigation.NavigationBackHandler
import com.joymusic.shared.ui.screens.StatisticsItem
import com.joymusic.shared.ui.screens.StatisticsUiState
import kotlinx.coroutines.launch

@Composable
fun YearlyReviewDialog(
    state: StatisticsUiState,
    onDismiss: () -> Unit,
) {
    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false),
    ) {
        NavigationBackHandler(enabled = true, onBack = onDismiss)
        YearlyReviewContent(state = state, onClose = onDismiss)
    }
}

@Composable
private fun YearlyReviewContent(
    state: StatisticsUiState,
    onClose: () -> Unit,
) {
    val pages = buildList {
        add(ReviewPage.Intro)
        add(ReviewPage.Minutes)
        if (state.tracks.isNotEmpty()) {
            add(ReviewPage.TopSong)
            if (state.tracks.size > 1) add(ReviewPage.Top5Songs)
        }
        if (state.artists.isNotEmpty()) {
            add(ReviewPage.TopArtist)
            if (state.artists.size > 1) add(ReviewPage.Top5Artists)
        }
        add(ReviewPage.Summary)
    }

    val pagerState = rememberPagerState(pageCount = { pages.size })
    val scope = rememberCoroutineScope()

    val gradientColors = when (pages[pagerState.currentPage]) {
        ReviewPage.Intro -> listOf(Color(0xFF1A103D), Color(0xFF3E1F6D), Color(0xFF121218))
        ReviewPage.Minutes -> listOf(Color(0xFF0D283B), Color(0xFF13547A), Color(0xFF101820))
        ReviewPage.TopSong -> listOf(Color(0xFF3B122A), Color(0xFF7D2448), Color(0xFF150E14))
        ReviewPage.Top5Songs -> listOf(Color(0xFF1D2B1F), Color(0xFF2D5A3C), Color(0xFF0F1611))
        ReviewPage.TopArtist -> listOf(Color(0xFF2D1B4E), Color(0xFF5C2D91), Color(0xFF120F1D))
        ReviewPage.Top5Artists -> listOf(Color(0xFF332211), Color(0xFF7A4B1E), Color(0xFF16110C))
        ReviewPage.Summary -> listOf(Color(0xFF0E2936), Color(0xFF283593), Color(0xFF11131C))
    }

    Surface(
        modifier = Modifier.fillMaxSize(),
        color = Color(0xFF101218),
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(Brush.verticalGradient(gradientColors))
                .windowInsetsPadding(WindowInsets.statusBars)
                .padding(horizontal = 20.dp, vertical = 16.dp),
        ) {
            Column(modifier = Modifier.fillMaxSize()) {
                // Top progress bars + close button
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    pages.indices.forEach { idx ->
                        val active = idx <= pagerState.currentPage
                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .height(4.dp)
                                .clip(CircleShape)
                                .background(
                                    if (active) Color.White else Color.White.copy(alpha = 0.25f),
                                ),
                        )
                    }
                    Spacer(Modifier.width(8.dp))
                    IconButton(onClick = onClose) {
                        Icon(
                            JoyMusicIcons.Filled.Close,
                            contentDescription = "Close",
                            tint = Color.White,
                        )
                    }
                }

                // Pager
                HorizontalPager(
                    state = pagerState,
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth(),
                ) { pageIndex ->
                    when (pages[pageIndex]) {
                        ReviewPage.Intro -> IntroPage()
                        ReviewPage.Minutes -> MinutesPage(state)
                        ReviewPage.TopSong -> TopHighlightPage(
                            badge = "#1 TOP SONG",
                            item = state.tracks.first(),
                            isArtist = false,
                        )
                        ReviewPage.Top5Songs -> Top5ListPage(
                            title = "Your Top Songs",
                            items = state.tracks.take(5),
                            isArtist = false,
                        )
                        ReviewPage.TopArtist -> TopHighlightPage(
                            badge = "#1 TOP ARTIST",
                            item = state.artists.first(),
                            isArtist = true,
                        )
                        ReviewPage.Top5Artists -> Top5ListPage(
                            title = "Your Top Artists",
                            items = state.artists.take(5),
                            isArtist = true,
                        )
                        ReviewPage.Summary -> SummaryPage(state, onDone = onClose)
                    }
                }

                // Bottom navigation controls
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 12.dp, bottom = 8.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    if (pagerState.currentPage > 0) {
                        FilledTonalButton(
                            onClick = {
                                scope.launch {
                                    pagerState.animateScrollToPage(pagerState.currentPage - 1)
                                }
                            },
                        ) {
                            Icon(JoyMusicIcons.AutoMirrored.Filled.ArrowBack, null)
                            Spacer(Modifier.width(6.dp))
                            Text("Back")
                        }
                    } else {
                        Spacer(Modifier.width(1.dp))
                    }

                    if (pagerState.currentPage < pages.lastIndex) {
                        Button(
                            onClick = {
                                scope.launch {
                                    pagerState.animateScrollToPage(pagerState.currentPage + 1)
                                }
                            },
                            colors = ButtonDefaults.buttonColors(
                                containerColor = Color.White,
                                contentColor = Color(0xFF101218),
                            ),
                        ) {
                            Text("Next", fontWeight = FontWeight.Bold)
                            Spacer(Modifier.width(6.dp))
                            Icon(JoyMusicIcons.AutoMirrored.Filled.ArrowForward, null)
                        }
                    } else {
                        Button(
                            onClick = onClose,
                            colors = ButtonDefaults.buttonColors(
                                containerColor = Color.White,
                                contentColor = Color(0xFF101218),
                            ),
                        ) {
                            Text("Done", fontWeight = FontWeight.Bold)
                        }
                    }
                }
            }
        }
    }
}

private enum class ReviewPage {
    Intro,
    Minutes,
    TopSong,
    Top5Songs,
    TopArtist,
    Top5Artists,
    Summary,
}

@Composable
private fun IntroPage() {
    Column(
        modifier = Modifier.fillMaxSize().padding(horizontal = 16.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        Box(
            modifier = Modifier
                .size(96.dp)
                .clip(CircleShape)
                .background(Color.White.copy(alpha = 0.14f)),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                JoyMusicIcons.Outlined.AutoAwesome,
                contentDescription = null,
                tint = Color(0xFFFFD54F),
                modifier = Modifier.size(48.dp),
            )
        }
        Spacer(Modifier.height(28.dp))
        Text(
            text = "JOY MUSIC",
            style = MaterialTheme.typography.labelLarge,
            color = Color.White.copy(alpha = 0.75f),
            fontWeight = FontWeight.Bold,
        )
        Spacer(Modifier.height(8.dp))
        Text(
            text = "Your Yearly Review",
            style = MaterialTheme.typography.displaySmall,
            color = Color.White,
            fontWeight = FontWeight.Black,
            textAlign = TextAlign.Center,
        )
        Spacer(Modifier.height(14.dp))
        Text(
            text = "Relive the songs, artists, and moments that defined your listening this year.",
            style = MaterialTheme.typography.bodyLarge,
            color = Color.White.copy(alpha = 0.8f),
            textAlign = TextAlign.Center,
        )
    }
}

@Composable
private fun MinutesPage(state: StatisticsUiState) {
    val totalMinutes = (state.totalTimeMs / 60_000L).toInt()
    val animatedMinutes by animateIntAsState(
        targetValue = totalMinutes,
        animationSpec = tween(durationMillis = 900),
    )
    val animatedPlays by animateIntAsState(
        targetValue = state.totalPlays,
        animationSpec = tween(durationMillis = 900),
    )
    Column(
        modifier = Modifier.fillMaxSize().padding(horizontal = 16.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        Text(
            text = "TOTAL LISTENING",
            style = MaterialTheme.typography.labelLarge,
            color = Color(0xFF80DEEA),
            fontWeight = FontWeight.Bold,
        )
        Spacer(Modifier.height(16.dp))
        Text(
            text = if (totalMinutes > 0) "$animatedMinutes" else "$animatedPlays",
            style = MaterialTheme.typography.displayLarge,
            color = Color.White,
            fontWeight = FontWeight.Black,
        )
        Text(
            text = if (totalMinutes > 0) "minutes listened" else "total plays",
            style = MaterialTheme.typography.headlineSmall,
            color = Color.White.copy(alpha = 0.9f),
            fontWeight = FontWeight.Bold,
        )
        if (totalMinutes > 0) {
            Spacer(Modifier.height(18.dp))
            Text(
                text = "Across $animatedPlays plays (${totalMinutes / 60} hrs ${totalMinutes % 60} min)",
                style = MaterialTheme.typography.bodyLarge,
                color = Color.White.copy(alpha = 0.78f),
                textAlign = TextAlign.Center,
            )
        }
    }
}

@Composable
private fun TopHighlightPage(
    badge: String,
    item: StatisticsItem,
    isArtist: Boolean,
) {
    val shape = if (isArtist) CircleShape else RoundedCornerShape(24.dp)
    Column(
        modifier = Modifier.fillMaxSize().padding(horizontal = 16.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        Text(
            text = badge,
            style = MaterialTheme.typography.labelLarge,
            color = Color(0xFFFFD54F),
            fontWeight = FontWeight.Bold,
        )
        Spacer(Modifier.height(24.dp))
        Box(
            modifier = Modifier
                .size(210.dp)
                .clip(shape)
                .background(Color.White.copy(alpha = 0.1f)),
            contentAlignment = Alignment.Center,
        ) {
            if (!item.thumbnailUrl.isNullOrBlank()) {
                AsyncImage(
                    url = item.thumbnailUrl,
                    contentDescription = item.title,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize().clip(shape),
                )
            } else {
                Icon(
                    JoyMusicIcons.Filled.Star,
                    contentDescription = null,
                    tint = Color.White.copy(alpha = 0.6f),
                    modifier = Modifier.size(64.dp),
                )
            }
        }
        Spacer(Modifier.height(24.dp))
        Text(
            text = item.title,
            style = MaterialTheme.typography.headlineMedium,
            color = Color.White,
            fontWeight = FontWeight.Black,
            textAlign = TextAlign.Center,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
        )
        if (item.subtitle.isNotBlank()) {
            Spacer(Modifier.height(8.dp))
            Text(
                text = item.subtitle,
                style = MaterialTheme.typography.bodyLarge,
                color = Color.White.copy(alpha = 0.8f),
                textAlign = TextAlign.Center,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

@Composable
private fun Top5ListPage(
    title: String,
    items: List<StatisticsItem>,
    isArtist: Boolean,
) {
    val thumbShape = if (isArtist) CircleShape else RoundedCornerShape(12.dp)
    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(vertical = 16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Text(
            text = title,
            style = MaterialTheme.typography.headlineMedium,
            color = Color.White,
            fontWeight = FontWeight.Black,
        )
        Spacer(Modifier.height(4.dp))
        items.forEachIndexed { index, item ->
            Card(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(16.dp),
                colors = CardDefaults.cardColors(containerColor = Color.White.copy(alpha = 0.1f)),
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth().padding(12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Text(
                        text = "#${index + 1}",
                        style = MaterialTheme.typography.titleLarge,
                        color = Color(0xFFFFD54F),
                        fontWeight = FontWeight.Black,
                        modifier = Modifier.width(34.dp),
                    )
                    Box(
                        modifier = Modifier
                            .size(52.dp)
                            .clip(thumbShape)
                            .background(Color.White.copy(alpha = 0.12f)),
                        contentAlignment = Alignment.Center,
                    ) {
                        if (!item.thumbnailUrl.isNullOrBlank()) {
                            AsyncImage(
                                url = item.thumbnailUrl,
                                contentDescription = item.title,
                                contentScale = ContentScale.Crop,
                                modifier = Modifier.fillMaxSize().clip(thumbShape),
                            )
                        }
                    }
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = item.title,
                            style = MaterialTheme.typography.titleMedium,
                            color = Color.White,
                            fontWeight = FontWeight.Bold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        if (item.subtitle.isNotBlank()) {
                            Text(
                                text = item.subtitle,
                                style = MaterialTheme.typography.bodySmall,
                                color = Color.White.copy(alpha = 0.75f),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun SummaryPage(
    state: StatisticsUiState,
    onDone: () -> Unit,
) {
    val totalMinutes = state.totalTimeMs / 60_000L
    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(vertical = 16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(
            text = "YEAR IN REVIEW",
            style = MaterialTheme.typography.labelLarge,
            color = Color(0xFF80DEEA),
            fontWeight = FontWeight.Bold,
        )
        Text(
            text = "Your JoyMusic Snapshot",
            style = MaterialTheme.typography.headlineMedium,
            color = Color.White,
            fontWeight = FontWeight.Black,
            textAlign = TextAlign.Center,
        )
        Spacer(Modifier.height(4.dp))
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            ReviewStatTile(
                label = "Total Plays",
                value = state.totalPlays.toString(),
                modifier = Modifier.weight(1f),
            )
            ReviewStatTile(
                label = "Minutes",
                value = if (totalMinutes > 0) "$totalMinutes" else "—",
                modifier = Modifier.weight(1f),
            )
        }
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            ReviewStatTile(
                label = "Artists",
                value = state.artistCount.toString(),
                modifier = Modifier.weight(1f),
            )
            ReviewStatTile(
                label = "Albums",
                value = state.albumCount.toString(),
                modifier = Modifier.weight(1f),
            )
        }
        state.tracks.firstOrNull()?.let { topSong ->
            ReviewStatTile(
                label = "Top Song",
                value = topSong.title,
                modifier = Modifier.fillMaxWidth(),
            )
        }
        state.artists.firstOrNull()?.let { topArtist ->
            ReviewStatTile(
                label = "Top Artist",
                value = topArtist.title,
                modifier = Modifier.fillMaxWidth(),
            )
        }
        state.albums.firstOrNull()?.let { topAlbum ->
            ReviewStatTile(
                label = "Top Album",
                value = topAlbum.title,
                modifier = Modifier.fillMaxWidth(),
            )
        }
    }
}

@Composable
private fun ReviewStatTile(
    label: String,
    value: String,
    modifier: Modifier = Modifier,
) {
    Card(
        modifier = modifier,
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(containerColor = Color.White.copy(alpha = 0.12f)),
    ) {
        Column(modifier = Modifier.padding(14.dp)) {
            Text(
                text = label,
                style = MaterialTheme.typography.labelMedium,
                color = Color.White.copy(alpha = 0.72f),
            )
            Spacer(Modifier.height(4.dp))
            Text(
                text = value,
                style = MaterialTheme.typography.titleLarge,
                color = Color.White,
                fontWeight = FontWeight.Black,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}
