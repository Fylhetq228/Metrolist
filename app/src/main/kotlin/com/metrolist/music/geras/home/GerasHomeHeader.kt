package com.metrolist.music.geras.home

import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.layout
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil3.compose.AsyncImage
import com.metrolist.music.LocalDatabase
import com.metrolist.music.LocalNavController
import com.metrolist.music.LocalPlayerConnection
import com.metrolist.music.R
import com.metrolist.music.constants.AppBarHeight
import com.metrolist.music.geras.ui.gerasAppear
import com.metrolist.music.geras.ui.gerasBounce
import com.metrolist.music.geras.ui.gerasPanelFill
import com.metrolist.music.models.toMediaMetadata
import com.metrolist.music.ui.utils.resize
import com.metrolist.music.viewmodels.HomeViewModel

private enum class WaveMode { USUAL, DISCOVER }

@Composable
fun GerasHomeHeader(viewModel: HomeViewModel) {
    val navController = LocalNavController.current
    val playerConnection = LocalPlayerConnection.current ?: return
    val database = LocalDatabase.current
    val quickPicks by viewModel.quickPicks.collectAsStateWithLifecycle()
    val discover by viewModel.dailyDiscover.collectAsStateWithLifecycle()
    val latest by database.latestEvent().collectAsStateWithLifecycle(initialValue = null)
    val eventCount by database.eventCount().collectAsStateWithLifecycle(initialValue = 0)
    var mode by rememberSaveable { mutableStateOf(WaveMode.USUAL) }
    val scheme = MaterialTheme.colorScheme

    val recentTop by remember { database.mostPlayedSongs(java.time.LocalDateTime.now().minusDays(60), limit = 12) }
        .collectAsStateWithLifecycle(initialValue = emptyList())
    val covers = remember(quickPicks, discover, mode, recentTop) {
        val list = if (mode == WaveMode.DISCOVER) {
            discover.orEmpty().mapNotNull { it.recommendation.thumbnail }
        } else {
            quickPicks.orEmpty().mapNotNull { it.song.thumbnailUrl }
        }
        (list + recentTop.mapNotNull { it.song.thumbnailUrl }).distinct().take(4).map { it.resize(700, 700) }
    }

    val waveTitle = stringResource(R.string.geras_my_wave)
    val startWave: () -> Unit = {
        val fallback = quickPicks?.randomOrNull()?.toMediaMetadata() ?: discover?.randomOrNull()?.seed?.toMediaMetadata()
            ?: latest?.song?.toMediaMetadata()
        playerConnection.playQueue(
            com.metrolist.music.geras.wave.GerasWave.queue(
                null,
                if (mode == WaveMode.DISCOVER) com.metrolist.music.geras.wave.WaveMode.DISCOVER else com.metrolist.music.geras.wave.WaveMode.USUAL,
                waveTitle,
                fallbackSeed = fallback,
            ),
        )
    }

    Column(
        Modifier
            .layout { measurable, constraints ->
                val shift = AppBarHeight.roundToPx()
                val placeable = measurable.measure(constraints)
                layout(placeable.width, (placeable.height - shift).coerceAtLeast(0)) {
                    placeable.place(0, -shift)
                }
            }
            .fillMaxWidth()
            .padding(horizontal = 14.dp),
    ) {
        Box(
            Modifier
                .gerasAppear(0)
                .fillMaxWidth()
                .height(342.dp)
                .clip(RoundedCornerShape(34.dp))
                .background(scheme.surfaceContainerLow),
        ) {
            AsyncImage(
                model = covers.firstOrNull(),
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize(),
                alpha = 0.72f,
            )
            Box(
                Modifier
                    .fillMaxSize()
                    .background(
                        Brush.verticalGradient(
                            0f to Color.Black.copy(alpha = 0.18f),
                            0.38f to Color.Black.copy(alpha = 0.12f),
                            1f to Color.Black.copy(alpha = 0.94f),
                        ),
                    ),
            )
            Box(
                Modifier
                    .fillMaxSize()
                    .background(
                        Brush.horizontalGradient(
                            0f to scheme.primary.copy(alpha = 0.24f),
                            0.65f to Color.Transparent,
                        ),
                    ),
            )

            Row(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(14.dp),
            ) {
                Row(
                    horizontalArrangement = Arrangement.spacedBy(3.dp),
                    modifier = Modifier
                        .clip(RoundedCornerShape(50))
                        .background(Color.Black.copy(alpha = 0.34f))
                        .padding(4.dp),
                ) {
                    ModeChip(stringResource(R.string.geras_wave_usual), mode == WaveMode.USUAL) { mode = WaveMode.USUAL }
                    ModeChip(stringResource(R.string.geras_wave_discover), mode == WaveMode.DISCOVER) { mode = WaveMode.DISCOVER }
                }
                Spacer(Modifier.weight(1f))
                HeaderIcon(R.drawable.history) { navController.navigate("history") }
                Spacer(Modifier.width(48.dp))
            }

            Column(
                Modifier
                    .align(Alignment.BottomStart)
                    .fillMaxWidth()
                    .padding(22.dp),
            ) {
                Text(
                    text = "GERAS",
                    color = Color.White.copy(alpha = 0.68f),
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Bold,
                    letterSpacing = 3.sp,
                )
                Spacer(Modifier.height(5.dp))
                Text(
                    text = waveTitle,
                    style = MaterialTheme.typography.displayLarge.copy(fontSize = 48.sp, lineHeight = 46.sp),
                    color = Color.White,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Spacer(Modifier.height(20.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(
                        contentAlignment = Alignment.Center,
                        modifier = Modifier
                            .gerasBounce(0.9f)
                            .size(64.dp)
                            .clip(RoundedCornerShape(22.dp))
                            .background(Color.White)
                            .clickable(onClick = startWave),
                    ) {
                        Icon(
                            painterResource(R.drawable.play),
                            contentDescription = waveTitle,
                            tint = Color.Black,
                            modifier = Modifier.size(32.dp),
                        )
                    }
                    Spacer(Modifier.width(14.dp))
                    if (covers.size > 1) {
                        Row(horizontalArrangement = Arrangement.spacedBy((-12).dp)) {
                            covers.drop(1).take(3).forEach { cover ->
                                AsyncImage(
                                    model = cover,
                                    contentDescription = null,
                                    contentScale = ContentScale.Crop,
                                    modifier = Modifier
                                        .size(42.dp)
                                        .clip(RoundedCornerShape(14.dp))
                                        .background(scheme.surfaceVariant),
                                )
                            }
                        }
                    }
                }
            }
        }

        val recent = latest?.song
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier
                .gerasAppear(1)
                .gerasBounce(0.96f)
                .padding(top = 12.dp)
                .fillMaxWidth()
                .clip(RoundedCornerShape(24.dp))
                .gerasPanelFill(scheme.surfaceContainerHigh.copy(alpha = 0.82f))
                .clickable { navController.navigate("history") }
                .padding(10.dp),
        ) {
            Box(
                Modifier
                    .size(52.dp)
                    .clip(RoundedCornerShape(16.dp))
                    .background(scheme.surfaceVariant),
            ) {
                AsyncImage(
                    model = recent?.song?.thumbnailUrl,
                    contentDescription = null,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize(),
                )
            }
            Spacer(Modifier.width(13.dp))
            Column(Modifier.weight(1f)) {
                Text(
                    stringResource(R.string.geras_recent),
                    fontWeight = FontWeight.Bold,
                    fontSize = 16.sp,
                    color = scheme.onSurface,
                )
                Text(
                    text = pluralStringResource(R.plurals.geras_tracks, eventCount, eventCount),
                    fontSize = 12.sp,
                    color = scheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            Icon(
                painterResource(R.drawable.navigate_next),
                contentDescription = null,
                tint = scheme.onSurfaceVariant,
                modifier = Modifier.size(24.dp),
            )
        }
        Spacer(Modifier.height(12.dp))
    }
}

@Composable
private fun HeaderIcon(icon: Int, onClick: () -> Unit) {
    Box(
        contentAlignment = Alignment.Center,
        modifier = Modifier
            .gerasBounce(0.9f)
            .size(42.dp)
            .clip(RoundedCornerShape(50))
            .background(Color.Black.copy(alpha = 0.34f))
            .clickable(onClick = onClick),
    ) {
        Icon(painterResource(icon), null, tint = Color.White, modifier = Modifier.size(21.dp))
    }
}

@Composable
private fun ModeChip(text: String, selected: Boolean, onClick: () -> Unit) {
    val background by animateColorAsState(if (selected) Color.White else Color.Transparent, label = "mode")
    Box(
        contentAlignment = Alignment.Center,
        modifier = Modifier
            .gerasBounce(0.92f)
            .height(34.dp)
            .clip(RoundedCornerShape(50))
            .background(background)
            .clickable(onClick = onClick)
            .padding(horizontal = 13.dp),
    ) {
        Text(
            text,
            fontSize = 12.sp,
            fontWeight = FontWeight.Bold,
            color = if (selected) Color.Black else Color.White.copy(alpha = 0.76f),
        )
    }
}
