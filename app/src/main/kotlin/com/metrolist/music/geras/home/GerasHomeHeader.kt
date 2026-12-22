package com.metrolist.music.geras.home


import com.metrolist.music.geras.ui.GerasSegments
import com.metrolist.music.geras.ui.gerasPanel
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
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
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.foundation.Canvas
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
import com.metrolist.music.models.toMediaMetadata
import com.metrolist.music.viewmodels.HomeViewModel
import com.metrolist.music.geras.ui.gerasAppear
import com.metrolist.music.geras.ui.gerasBounce

private enum class WaveMode { USUAL, DISCOVER }

/**
 * "My wave" block at the top of Home: an interactive record with a
 * play button that starts an endless YTM radio seeded from your taste, and recent history.
 */
@Composable
fun GerasHomeHeader(viewModel: HomeViewModel, shuffle: (() -> Unit)?) {
    val navController = LocalNavController.current
    val playerConnection = LocalPlayerConnection.current ?: return
    val database = LocalDatabase.current
    val quickPicks by viewModel.quickPicks.collectAsStateWithLifecycle()
    val discover by viewModel.dailyDiscover.collectAsStateWithLifecycle()
    val latest by database.latestEvent().collectAsStateWithLifecycle(initialValue = null)
    val eventCount by database.eventCount().collectAsStateWithLifecycle(initialValue = 0)
    var mode by rememberSaveable { mutableStateOf(WaveMode.USUAL) }
    val scheme = MaterialTheme.colorScheme

    val waveTitle = stringResource(R.string.geras_my_wave)
    val startWave: () -> Unit = {
        // Seeds come from your listening inside the wave itself; a seed track is only a fallback
        // for a fresh install with no history yet.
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

    // Home hides Metrolist's top bar; pull the header up into the space reserved for it.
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
            .padding(horizontal = 16.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.gerasAppear(0).fillMaxWidth().padding(top = 8.dp)) {
            androidx.compose.foundation.Canvas(Modifier.size(32.dp)) {
                val ink = Brush.verticalGradient(listOf(Color(0xFF54DEDF), Color(0xFF888AFF)))
                listOf(.22f, .52f, .84f, .4f, .62f).forEachIndexed { index, height ->
                    val x = size.width * (.1f + index * .2f)
                    val dy = size.height * height * .5f
                    drawLine(ink, Offset(x, center.y - dy), Offset(x, center.y + dy), size.width * .125f, StrokeCap.Round)
                }
            }
            Text(
                stringResource(R.string.geras_settings_title),
                fontSize = 26.sp,
                maxLines = 1,
                fontWeight = FontWeight.Bold,
                letterSpacing = (-1).sp,
                color = scheme.onSurface,
                modifier = Modifier.weight(1f).padding(start = 10.dp),
            )
            Row(
                Modifier.gerasPanel(scheme.surfaceContainer.copy(alpha = .64f), RoundedCornerShape(50)),
            ) {
                HeaderIcon(R.drawable.mic, R.string.recognize_music) { navController.navigate("recognition") }
                if (shuffle != null) HeaderIcon(R.drawable.shuffle, R.string.shuffle, shuffle)
                HeaderIcon(R.drawable.history, R.string.history) { navController.navigate("history") }
            }
            // Room for the profile button that floats over every tab (top right).
            Spacer(Modifier.width(54.dp))
        }

        Column(
            Modifier.gerasAppear(1)
                .fillMaxWidth()
                .padding(top = 18.dp, bottom = 2.dp)
                .gerasPanel(Color(0xFF101322), RoundedCornerShape(34.dp)),
        ) {
            val discovery by animateFloatAsState(
                if (mode == WaveMode.DISCOVER) 1f else 0f,
                spring(dampingRatio = 0.78f, stiffness = 145f),
                label = "waveShape",
            )
            Row(
                Modifier.fillMaxWidth().height(168.dp).clipToBounds().waveArtwork { discovery },
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    waveTitle,
                    color = Color.White,
                    fontWeight = FontWeight.Bold,
                    fontSize = 36.sp,
                    lineHeight = 38.sp,
                    letterSpacing = (-1.4).sp,
                    modifier = Modifier.weight(1f).padding(start = 24.dp),
                )
                Box(Modifier.weight(1f), contentAlignment = Alignment.Center) {
                    Box(
                        Modifier.gerasBounce(0.84f)
                            .size(82.dp)
                            .gerasPanel(Color(0x66243259), RoundedCornerShape(50))
                            .clickable(onClick = startWave),
                        contentAlignment = Alignment.Center,
                    ) {
                        Box(
                            Modifier.size(62.dp)
                                .graphicsLayer {
                                    scaleX = 1f + discovery * .06f
                                    scaleY = scaleX
                                }
                                .gerasPanel(Color(0xFAF2F9FF), RoundedCornerShape(50)),
                            contentAlignment = Alignment.Center,
                        ) {
                            Icon(painterResource(R.drawable.play), waveTitle, tint = Color(0xFF141931), modifier = Modifier.size(30.dp))
                        }
                    }
                }
            }
            GerasSegments(
                values = WaveMode.entries,
                selection = mode,
                label = { stringResource(if (it == WaveMode.USUAL) R.string.geras_wave_usual else R.string.geras_wave_discover) },
                modifier = Modifier.padding(start = 14.dp, end = 14.dp, bottom = 14.dp),
            ) { mode = it }
        }

        val recent = latest?.song
        if (recent != null) Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.gerasAppear(2).gerasBounce(0.94f)
                .padding(top = 16.dp)
                .fillMaxWidth()
                .gerasPanel(scheme.surfaceContainer.copy(alpha = 0.78f), RoundedCornerShape(18.dp))
                .clickable { navController.navigate("history") }
                .padding(8.dp),
        ) {
            Box(
                Modifier
                    .size(46.dp)
                    .clip(RoundedCornerShape(10.dp))
                    .background(scheme.surfaceVariant),
            ) {
                AsyncImage(model = recent.song.thumbnailUrl, contentDescription = null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
            }
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(painterResource(R.drawable.history), null, tint = scheme.primary, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(6.dp))
                    Text(recent.song.title, fontWeight = FontWeight.SemiBold, fontSize = 15.sp, color = scheme.onSurface, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
                Text(
                    text = pluralStringResource(R.plurals.geras_tracks, eventCount, eventCount),
                    fontSize = 12.sp,
                    color = scheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
        Spacer(Modifier.height(8.dp))
    }
}

@Composable
private fun HeaderIcon(icon: Int, label: Int, onClick: () -> Unit) {
    Box(
        contentAlignment = Alignment.Center,
        modifier = Modifier.gerasBounce(0.94f)
            .size(46.dp)
            .clip(RoundedCornerShape(50))
            .clickable(onClick = onClick),
    ) {
        Icon(painterResource(icon), stringResource(label), tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(22.dp))
    }
}

private fun Modifier.waveArtwork(discovery: () -> Float): Modifier = drawWithCache {
    val pivot = Offset(size.width * .75f, size.height * .5f)
    val radius = size.height * .68f
    val sky = Brush.linearGradient(listOf(Color(0xFF16233B), Color(0xFF35316A), Color(0xFF111827)))
    val vinyl = Brush.sweepGradient(
        listOf(
            Color(0xFF14152F), Color(0xFF9680FC), Color(0xFF342A60), Color(0xFF111933),
            Color(0xFF4F9AC9), Color(0xFFA8FFF3), Color(0xFF325483), Color(0xFF14152F),
        ),
        center = pivot,
    )
    val shade = Brush.verticalGradient(0f to Color.Transparent, .63f to Color.Transparent, 1f to Color(0xFF101322))
    val groove = Stroke(.7.dp.toPx())
    onDrawBehind {
        drawRect(sky)
        rotate(126f * discovery(), pivot) {
            drawCircle(vinyl, radius, pivot)
            repeat(23) { i ->
                drawCircle(if (i % 5 == 0) Color(0x70DBF6FF) else Color(0x40101631), radius * (1f - .027f * i), pivot, style = groove)
            }
        }
        drawRect(shade)
    }
}
