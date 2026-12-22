package com.metrolist.music.geras.player

import com.metrolist.music.geras.ui.gerasPanel
import android.widget.Toast
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.draw.clip
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.animation.animateContentSize
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.repeatOnLifecycle
import androidx.media3.common.C
import androidx.media3.common.PlaybackParameters
import androidx.media3.common.Player
import androidx.media3.exoplayer.offline.Download
import androidx.media3.exoplayer.offline.DownloadService
import androidx.navigation.NavController
import coil3.compose.AsyncImage
import com.metrolist.innertube.YouTube
import com.metrolist.music.LocalDatabase
import com.metrolist.music.LocalDownloadUtil
import com.metrolist.music.LocalPlayerConnection
import com.metrolist.music.R
import com.metrolist.innertube.models.WatchEndpoint.WatchEndpointMusicSupportedConfigs.WatchEndpointMusicConfig.Companion.MUSIC_VIDEO_TYPE_OMV
import com.metrolist.music.extensions.metadata
import com.metrolist.music.extensions.toMediaItem
import com.metrolist.music.geras.audio.GerasEqualizerSheet
import com.metrolist.music.geras.audio.GerasSpeedSheet
import com.metrolist.music.geras.lyrics.GerasLyricsColors
import com.metrolist.music.geras.ui.gerasRaised
import com.metrolist.music.geras.ui.gerasLensGlass
import com.kyant.backdrop.backdrops.layerBackdrop
import com.metrolist.music.geras.lyrics.LocalGerasLyricsColors
import com.metrolist.music.geras.video.GerasClipView
import com.metrolist.music.geras.video.rememberClipSource
import com.metrolist.music.extensions.toggleRepeatMode
import com.metrolist.music.models.MediaMetadata
import com.metrolist.music.playback.ExoDownloadService
import com.metrolist.music.ui.component.BottomSheetState
import com.metrolist.music.ui.component.LocalBottomSheetPageState
import com.metrolist.music.ui.component.LocalMenuState
import com.metrolist.music.ui.menu.PlayerMenu
import com.metrolist.music.ui.menu.TempoPitchDialog
import com.metrolist.music.ui.player.InlineLyricsView
import com.metrolist.music.ui.screens.Screens
import com.metrolist.music.ui.utils.ShowMediaInfo
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext
import java.util.concurrent.ConcurrentHashMap
import com.metrolist.music.geras.ui.gerasBounce
import com.metrolist.music.geras.ui.gerasPop

enum class GerasDownloadState { NONE, ACTIVE, DONE }

@Immutable
data class GerasPlayerUi(
    val current: MediaMetadata?,
    val previous: MediaMetadata?,
    val next: MediaMetadata?,
    val artistAvatar: String?,
    val isPlaying: Boolean,
    val isBuffering: Boolean,
    val failed: Boolean,
    val repeatMode: Int,
    val shuffle: Boolean,
    val canSkipPrevious: Boolean,
    val canSkipNext: Boolean,
    val queueLeft: Int,
    val liked: Boolean,
    val download: GerasDownloadState,
    /** 0..100, or negative when unknown. */
    val downloadPercent: Float,
    val speed: Float,
    val showLyrics: Boolean,
    val interactive: Boolean,
    val clipAvailable: Boolean = false,
    val showClip: Boolean = false,
    val loopA: Long? = null,
    val loopB: Long? = null,
    /** Null when the sleep timer is off, -1 for "end of track", otherwise ms left. */
    val sleepLeftMs: Long? = null,
)

class GerasPlayerActions(
    val onSearch: () -> Unit = {},
    val onQueue: () -> Unit = {},
    val onMenu: () -> Unit = {},
    val onArtist: (String) -> Unit = {},
    val onSeek: (Long) -> Unit = {},
    val onPlayPause: () -> Unit = {},
    val onPrevious: () -> Unit = {},
    val onNext: () -> Unit = {},
    val onRepeat: () -> Unit = {},
    val onShuffle: () -> Unit = {},
    val onLike: () -> Unit = {},
    val onDownload: () -> Unit = {},
    val onToggleLyrics: () -> Unit = {},
    val onLyricsSettings: () -> Unit = {},
    val onEqualizer: () -> Unit = {},
    val onSpeed: () -> Unit = {},
    val onClip: () -> Unit = {},
    val onSleep: () -> Unit = {},
    val onWave: () -> Unit = {},
    val onClearLoop: () -> Unit = {},
)

/**
 * Portrait full-screen player. Hosted inside Metrolist's BottomSheetPlayer, which still owns
 * the sheet, the queue sheet, casting and position polling; this wires player state into
 * the stateless [GerasPlayerLayout].
 */
@Composable
fun GerasPlayerContent(
    state: BottomSheetState,
    queueState: BottomSheetState,
    navController: NavController,
    positionProvider: () -> Long,
    durationProvider: () -> Long,
    onSeek: (Long) -> Unit,
    themeMode: GerasThemeMode,
    isListenTogetherGuest: Boolean,
    showLyrics: Boolean,
    onToggleLyrics: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val playerConnection = LocalPlayerConnection.current ?: return
    val player = playerConnection.player
    val haptic = androidx.compose.ui.platform.LocalHapticFeedback.current
    val context = LocalContext.current
    val menuState = LocalMenuState.current
    val bottomSheetPageState = LocalBottomSheetPageState.current
    val downloadUtil = LocalDownloadUtil.current

    val mediaMetadata by playerConnection.mediaMetadata.collectAsState()
    val currentSong by playerConnection.currentSong.collectAsStateWithLifecycle(initialValue = null)
    val isPlaying by playerConnection.isEffectivelyPlaying.collectAsStateWithLifecycle()
    val playbackState by playerConnection.playbackState.collectAsStateWithLifecycle()
    val playbackError by playerConnection.error.collectAsStateWithLifecycle()
    val repeatMode by playerConnection.repeatMode.collectAsStateWithLifecycle()
    val shuffle by playerConnection.shuffleModeEnabled.collectAsStateWithLifecycle()
    val canSkipPrevious by playerConnection.canSkipPrevious.collectAsStateWithLifecycle()
    val canSkipNext by playerConnection.canSkipNext.collectAsStateWithLifecycle()
    val queueWindows by playerConnection.queueWindows.collectAsStateWithLifecycle()
    val currentWindowIndex by playerConnection.currentWindowIndex.collectAsStateWithLifecycle()

    val previous = remember(queueWindows, currentWindowIndex) {
        queueWindows.getOrNull(currentWindowIndex - 1)?.mediaItem?.metadata
    }
    val next = remember(queueWindows, currentWindowIndex) {
        queueWindows.getOrNull(currentWindowIndex + 1)?.mediaItem?.metadata
    }

    val avatar = rememberArtistAvatar(mediaMetadata?.artists?.firstOrNull()?.id)
    val speed = rememberPlaybackSpeed(player)
    val (download, downloadPercent) = rememberDownloadProgress(mediaMetadata?.id)
    val (settledColors, colors) = rememberGerasPalette(mediaMetadata?.thumbnailUrl, themeMode)
    val lyricsColors = remember(settledColors) {
        GerasLyricsColors(
            active = settledColors.content,
            inactive = settledColors.content.copy(alpha = 0.3f),
            backing = settledColors.coverAccent,
            accent = settledColors.coverAccent,
        )
    }

    var showSpeedSheet by rememberSaveable { mutableStateOf(false) }
    var showEqSheet by rememberSaveable { mutableStateOf(false) }

    // Clip (music video) mode. For audio-only tracks the current queue item is swapped for its
    // video counterpart so picture and sound share one timeline, like YTM's Song/Video switch.
    var clipMode by rememberSaveable { mutableStateOf(false) }
    var swappedFrom by remember { mutableStateOf<MediaMetadata?>(null) }
    val clipSource = rememberClipSource(mediaMetadata)
    val swapTo: (MediaMetadata) -> Unit = { target ->
        val index = player.currentMediaItemIndex
        val pos = player.currentPosition
        if (index >= 0) {
            player.replaceMediaItem(index, target.toMediaItem())
            player.seekTo(index, pos)
        }
    }
    LaunchedEffect(mediaMetadata?.id) {
        val original = swappedFrom ?: return@LaunchedEffect
        val current = mediaMetadata ?: return@LaunchedEffect
        if (current.id != original.id && !current.isVideoSong) swappedFrom = null
        if (current.isVideoSong && current.title != original.title) swappedFrom = null
    }
    LaunchedEffect(clipMode, clipSource) {
        val source = clipSource ?: return@LaunchedEffect
        val current = mediaMetadata ?: return@LaunchedEffect
        if (clipMode && source.isCounterpart && !isListenTogetherGuest) {
            swappedFrom = current
            swapTo(current.copy(id = source.videoId, musicVideoType = MUSIC_VIDEO_TYPE_OMV, setVideoId = null))
        }
    }

    val downloadedText = stringResource(R.string.geras_already_downloaded)
    val openFromPlayer: (String) -> Unit = { route ->
        state.collapseSoft()
        navController.navigate(route)
    }

    // Geras 2.0: equalizer, speed and sleep timer share one "Sound" sheet; these pick its page.
    var showSleepSheet by remember { mutableStateOf(false) }
    val soundTab = when {
        showEqSheet -> 0
        showSpeedSheet -> 1
        showSleepSheet -> 2
        else -> -1
    }
    if (soundTab >= 0) {
        com.metrolist.music.geras.audio.GerasSoundSheet(
            colors = colors,
            initialTab = soundTab,
            onDismiss = {
                showEqSheet = false
                showSpeedSheet = false
                showSleepSheet = false
            },
            onOpenAutoEq = {
                showEqSheet = false
                showSpeedSheet = false
                showSleepSheet = false
                openFromPlayer("equalizer")
            },
        )
    }
    val loop by com.metrolist.music.geras.audio.GerasLoop.state.collectAsState()
    val sleepTimer = playerConnection.service.sleepTimer
    var sleepNow by remember { mutableStateOf(System.currentTimeMillis()) }
    LaunchedEffect(sleepTimer?.isActive) {
        while (sleepTimer?.isActive == true) {
            sleepNow = System.currentTimeMillis()
            kotlinx.coroutines.delay(1000)
        }
    }
    val sleepLeft = when {
        sleepTimer == null || !sleepTimer.isActive -> null
        sleepTimer.pauseWhenSongEnd -> -1L
        else -> (sleepTimer.triggerTime - sleepNow).coerceAtLeast(0)
    }

    val ui = GerasPlayerUi(
        current = mediaMetadata,
        previous = previous,
        next = next,
        artistAvatar = avatar,
        isPlaying = isPlaying,
        isBuffering = playbackState == Player.STATE_BUFFERING,
        failed = playbackError != null && playbackState == Player.STATE_IDLE,
        repeatMode = repeatMode,
        shuffle = shuffle,
        canSkipPrevious = canSkipPrevious,
        canSkipNext = canSkipNext,
        queueLeft = (queueWindows.size - currentWindowIndex - 1).coerceAtLeast(0),
        liked = if (currentSong?.song?.isEpisode == true) currentSong?.song?.inLibrary != null else currentSong?.song?.liked == true,
        download = download,
        downloadPercent = downloadPercent,
        speed = speed,
        showLyrics = showLyrics,
        interactive = !isListenTogetherGuest,
        clipAvailable = clipSource != null || swappedFrom != null,
        showClip = clipMode && mediaMetadata?.isVideoSong == true,
        loopA = loop.a,
        loopB = loop.b,
        sleepLeftMs = sleepLeft,
    )

    val actions = remember(mediaMetadata, download, playbackState, clipMode, swappedFrom) {
        GerasPlayerActions(
            onSearch = { openFromPlayer(Screens.Search.route) },
            onQueue = { queueState.expandSoft() },
            onMenu = {
                val metadata = mediaMetadata ?: return@GerasPlayerActions
                menuState.show {
                    GerasPlayerMenu(
                        mediaMetadata = metadata,
                        playerBottomSheetState = state,
                        onShowDetails = { bottomSheetPageState.show { ShowMediaInfo(metadata.id) } },
                        onSleep = { showSleepSheet = true },
                        onSpeed = { showSpeedSheet = true },
                        onDismiss = menuState::dismiss,
                    )
                }
            },
            onArtist = { id -> openFromPlayer("artist/$id") },
            onSeek = onSeek,
            onPlayPause = {
                if (playbackState == Player.STATE_ENDED) {
                    player.seekTo(0, 0)
                    player.playWhenReady = true
                } else {
                    playerConnection.togglePlayPause()
                }
            },
            onPrevious = {
                haptic.performHapticFeedback(androidx.compose.ui.hapticfeedback.HapticFeedbackType.TextHandleMove)
                playerConnection.seekToPrevious()
            },
            onNext = {
                haptic.performHapticFeedback(androidx.compose.ui.hapticfeedback.HapticFeedbackType.TextHandleMove)
                playerConnection.seekToNext()
            },
            onRepeat = { player.toggleRepeatMode() },
            onShuffle = { player.shuffleModeEnabled = !player.shuffleModeEnabled },
            onLike = playerConnection::toggleLike,
            onDownload = {
                val metadata = mediaMetadata ?: return@GerasPlayerActions
                if (com.metrolist.music.geras.source.soundcloud.SoundCloudSource.isScId(metadata.id)) {
                    Toast.makeText(context, context.getString(R.string.geras_sc_download_unsupported), Toast.LENGTH_SHORT).show()
                    return@GerasPlayerActions
                }
                when (download) {
                    GerasDownloadState.DONE -> Toast.makeText(context, downloadedText, Toast.LENGTH_SHORT).show()
                    GerasDownloadState.ACTIVE ->
                        DownloadService.sendRemoveDownload(context, ExoDownloadService::class.java, metadata.id, false)
                    GerasDownloadState.NONE -> downloadUtil.download(metadata)
                }
            },
            onToggleLyrics = onToggleLyrics,
            onLyricsSettings = { openFromPlayer(com.metrolist.music.geras.settings.gerasSettingsSection("lyrics")) },
            onEqualizer = { showEqSheet = true },
            onSpeed = { showSpeedSheet = true },
            onSleep = { showSleepSheet = true },
            onWave = {
                playerConnection.startRadioSeamlessly()
                Toast.makeText(context, context.getString(R.string.geras_wave_started), Toast.LENGTH_SHORT).show()
            },
            onClearLoop = { com.metrolist.music.geras.audio.GerasLoop.clear() },
            onClip = {
                if (clipMode) {
                    swappedFrom?.let { original ->
                        if (mediaMetadata?.isVideoSong == true) swapTo(original)
                    }
                    swappedFrom = null
                    clipMode = false
                } else {
                    clipMode = true
                }
            },
        )
    }

    GerasPlayerLayout(
        ui = ui,
        colors = colors,
        actions = actions,
        positionProvider = positionProvider,
        durationProvider = durationProvider,
        sheetProgress = { state.progress },
        clip = {
            mediaMetadata?.let { GerasClipView(videoId = it.id, mainPlayer = player, colors = colors, modifier = Modifier.fillMaxSize()) }
        },
        lyrics = {
            androidx.compose.runtime.CompositionLocalProvider(LocalGerasLyricsColors provides lyricsColors) {
            InlineLyricsView(
                mediaMetadata = mediaMetadata,
                showLyrics = true,
                positionProvider = positionProvider,
            )
            }
        },
        modifier = modifier,
    )
}

@Composable
fun GerasPlayerLayout(
    ui: GerasPlayerUi,
    colors: GerasPlayerColors,
    actions: GerasPlayerActions,
    positionProvider: () -> Long,
    durationProvider: () -> Long,
    sheetProgress: () -> Float,
    lyrics: @Composable () -> Unit,
    modifier: Modifier = Modifier,
    clip: @Composable () -> Unit = {},
) {
    var karaoke by remember(ui.showLyrics) { mutableStateOf(false) }
    androidx.activity.compose.BackHandler(karaoke) { karaoke = false }
    var scrubPosition by remember { mutableStateOf<Long?>(null) }

    // Everything behind the controls is recorded once, so every control can be real liquid glass
    // that bends the drifting cover and the dust behind it.
    val playerBackdrop = com.kyant.backdrop.backdrops.rememberLayerBackdrop()
    Box(modifier = modifier.fillMaxSize()) {
        val sceneBackdrop by com.metrolist.music.utils.rememberPreference(com.metrolist.music.geras.GerasSceneBackdropKey, true)
        val sceneDust by com.metrolist.music.utils.rememberPreference(com.metrolist.music.geras.GerasSceneDustKey, true)
        Box(
            Modifier
                .matchParentSize()
                .layerBackdrop(playerBackdrop)
                .background(Brush.verticalGradient(0f to colors.backgroundTop, 0.55f to colors.background, 1f to colors.background)),
        ) {
            // The blurred, drifting cover is always behind the player (like Apple Music); with
            // lyrics open it gets the dust too.
            androidx.compose.animation.AnimatedVisibility(sceneBackdrop, enter = fadeIn(tween(500)), exit = fadeOut(tween(350))) {
                com.metrolist.music.geras.lyrics.GerasSceneBackdrop(ui.current?.thumbnailUrl, colors.background)
            }
            androidx.compose.animation.AnimatedVisibility(ui.showLyrics && sceneDust, enter = fadeIn(tween(700)), exit = fadeOut(tween(300))) {
                com.metrolist.music.geras.lyrics.GerasSceneDust(colors.accent)
            }
        }
        androidx.compose.runtime.CompositionLocalProvider(com.metrolist.music.geras.ui.GerasGlass.LocalPlayerBackdrop provides playerBackdrop) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            modifier = Modifier
                .fillMaxSize()
                .windowInsetsPadding(WindowInsets.systemBars.only(WindowInsetsSides.Vertical + WindowInsetsSides.Horizontal))
                .padding(horizontal = 20.dp),
        ) {
            if (karaoke) {
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Text(ui.current?.title.orEmpty(), Modifier.weight(1f), color = colors.content,
                        maxLines = 1, overflow = TextOverflow.Ellipsis, fontWeight = FontWeight.Bold)
                    RoundIcon(if (ui.isPlaying) R.drawable.pause else R.drawable.play, colors.content, actions.onPlayPause)
                    RoundIcon(R.drawable.close, colors.content, { karaoke = false })
                }
            } else {
                TopBar(colors, ui, actions)
            }

            Spacer(Modifier.height(16.dp))

            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth(),
            ) {
                val pane = when {
                    ui.showLyrics -> 1
                    ui.showClip -> 2
                    else -> 0
                }
                // Like Apple Music: the artwork sinks back a little while paused.
                val pausedScale by animateFloatAsState(
                    if (ui.isPlaying || ui.isBuffering) 1f else 0.91f,
                    spring(dampingRatio = 0.55f, stiffness = 260f),
                    label = "coverPaused",
                )
                AnimatedContent(
                    targetState = pane,
                    transitionSpec = {
                        (fadeIn(tween(260)) + scaleIn(spring(dampingRatio = 0.8f, stiffness = 320f), initialScale = 0.92f)) togetherWith
                            (fadeOut(tween(180)) + scaleOut(tween(220), targetScale = 1.04f))
                    },
                    label = "coverLyricsClip",
                ) { target ->
                    if (target == 1) {
                        androidx.compose.runtime.CompositionLocalProvider(LocalKaraoke provides karaoke) {
                            lyrics()
                        }
                    } else if (target == 2) {
                        clip()
                    } else {
                        val pulse = rememberCoverPulse(ui.isPlaying && sheetProgress() > .95f)
                        GerasCover(
                            current = ui.current,
                            previous = ui.previous,
                            next = ui.next,
                            canSkipPrevious = ui.canSkipPrevious,
                            canSkipNext = ui.canSkipNext,
                            enabled = ui.interactive,
                            colors = colors,
                            onSkipNext = actions.onNext,
                            onSkipPrevious = actions.onPrevious,
                            onSeekBy = { delta ->
                                val target = (positionProvider() + delta).coerceIn(0L, durationProvider().coerceAtLeast(0L))
                                actions.onSeek(target)
                            },
                            modifier = Modifier
                                .fillMaxSize()
                                .graphicsLayer {
                                    // Grows out of the mini player while the sheet is dragged up.
                                    val eased = FastOutSlowInEasing.transform(sheetProgress().coerceIn(0f, 1f))
                                    val scale = (0.35f + 0.65f * eased) * pausedScale * (1f + .022f * pulse.value)
                                    scaleX = scale
                                    scaleY = scale
                                    transformOrigin = TransformOrigin(0.1f + 0.4f * eased, 1f - 0.5f * eased)
                                },
                        )
                    }
                }
            }

            androidx.compose.animation.AnimatedVisibility(visible = !karaoke) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Spacer(Modifier.height(20.dp))

                    Row(verticalAlignment = Alignment.CenterVertically) {
                        // With lyrics open the big cover is gone: a small one sits by the title.
                        androidx.compose.animation.AnimatedVisibility(ui.showLyrics) {
                            AsyncImage(
                                model = ui.current?.thumbnailUrl,
                                contentDescription = null,
                                contentScale = androidx.compose.ui.layout.ContentScale.Crop,
                                modifier = Modifier.padding(end = 12.dp).size(48.dp).clip(RoundedCornerShape(12.dp)),
                            )
                        }
                        Box(Modifier.weight(1f)) { TitleBlock(ui.current, ui.artistAvatar, colors, actions.onArtist) }
                        Spacer(Modifier.width(10.dp))
                        if (ui.showLyrics) {
                            RoundIcon(R.drawable.fullscreen, colors.content, { karaoke = true })
                        }
                        RoundIcon(
                            icon = if (ui.liked) R.drawable.favorite else R.drawable.favorite_border,
                            tint = if (ui.liked) Color(0xFFFF749D) else colors.content,
                            onClick = actions.onLike,
                            modifier = Modifier.gerasPop(ui.liked)
                                .gerasLensGlass(com.metrolist.music.geras.ui.GerasGlass.LocalPlayerBackdrop.current, RoundedCornerShape(50), colors.content),
                        )
                    }

                    Spacer(Modifier.height(14.dp))

                    GerasSeekBar(
                        positionProvider = positionProvider,
                        durationProvider = durationProvider,
                        onSeek = actions.onSeek,
                        enabled = ui.interactive,
                        colors = colors,
                        onScrub = { scrubPosition = it },
                        loopA = ui.loopA,
                        loopB = ui.loopB,
                    )
                    if (ui.failed) {
                        Row(
                            Modifier.fillMaxWidth()
                                .gerasLensGlass(com.metrolist.music.geras.ui.GerasGlass.LocalPlayerBackdrop.current, RoundedCornerShape(18.dp), colors.content)
                                .padding(start = 14.dp, end = 4.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            PlaybackCheck(ui.current?.id, colors.content, Modifier.weight(1f))
                            Text(
                                stringResource(R.string.retry),
                                Modifier.gerasBounce().clip(RoundedCornerShape(50)).clickable(onClick = actions.onPlayPause)
                                    .padding(horizontal = 12.dp, vertical = 10.dp),
                                fontWeight = FontWeight.Bold, color = colors.accent, fontSize = 13.sp,
                            )
                        }
                    } else {
                        GerasTimeRow(
                            positionProvider = positionProvider,
                            durationProvider = durationProvider,
                            scrubPosition = scrubPosition,
                            next = ui.next,
                            colors = colors,
                            onNextClick = actions.onQueue,
                            loopActive = ui.loopA != null,
                            onClearLoop = actions.onClearLoop,
                        )
                    }

                    Spacer(Modifier.height(16.dp))

                    ControlsCard(ui, colors, actions)

                    Spacer(Modifier.height(14.dp))

                    BottomBar(ui, colors, actions)

                    Spacer(Modifier.height(10.dp))
                }
            }
        }
        }
    }
}

@Composable
private fun Capsule(
    colors: GerasPlayerColors,
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit,
) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = modifier
            .gerasLensGlass(com.metrolist.music.geras.ui.GerasGlass.LocalPlayerBackdrop.current, RoundedCornerShape(50), colors.content)
            .padding(horizontal = 4.dp),
    ) { content() }
}

@Composable
private fun RoundIcon(
    icon: Int,
    tint: Color,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    size: Dp = 44.dp,
    iconSize: Dp = 22.dp,
    enabled: Boolean = true,
) {
    Box(
        contentAlignment = Alignment.Center,
        modifier = modifier.gerasBounce(0.9f)
            .size(size)
            .clip(RoundedCornerShape(50))
            .clickable(enabled = enabled, onClick = onClick),
    ) {
        Icon(
            painter = painterResource(icon),
            contentDescription = when (icon) {
                R.drawable.favorite, R.drawable.favorite_border -> stringResource(R.string.like)
                R.drawable.skip_previous -> stringResource(R.string.previous)
                R.drawable.skip_next -> stringResource(R.string.next)
                R.drawable.shuffle -> stringResource(R.string.shuffle)
                R.drawable.fullscreen -> stringResource(R.string.lyrics_animation_karaoke)
                R.drawable.close -> stringResource(R.string.close)
                R.drawable.play -> stringResource(R.string.play)
                R.drawable.pause -> stringResource(R.string.pause)
                else -> null
            },
            tint = if (enabled) tint else tint.copy(alpha = 0.35f),
            modifier = Modifier.size(iconSize),
        )
    }
}

@Composable
private fun TopBar(colors: GerasPlayerColors, ui: GerasPlayerUi, actions: GerasPlayerActions) {
    val queueLeft = ui.queueLeft
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .height(48.dp),
    ) {
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier
                .align(Alignment.CenterStart)
                .gerasBounce(0.88f)
                .size(40.dp)
                .gerasLensGlass(com.metrolist.music.geras.ui.GerasGlass.LocalPlayerBackdrop.current, RoundedCornerShape(50), colors.content)
                .clickable(enabled = ui.interactive, onClick = actions.onWave),
        ) {
            Icon(
                painter = painterResource(R.drawable.geras_wave),
                contentDescription = stringResource(R.string.geras_wave_by_track),
                tint = colors.content,
                modifier = Modifier.size(21.dp),
            )
        }
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier
                .align(Alignment.Center)
                .height(40.dp)
                .gerasLensGlass(com.metrolist.music.geras.ui.GerasGlass.LocalPlayerBackdrop.current, RoundedCornerShape(50), colors.content),
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.gerasBounce(0.9f)
                    .fillMaxHeight()
                    .clickable(onClick = actions.onSearch)
                    .padding(start = 14.dp, end = 4.dp),
            ) {
                Icon(painterResource(R.drawable.search), stringResource(R.string.search), tint = colors.content, modifier = Modifier.size(19.dp))
                Spacer(Modifier.width(10.dp))
                Box(Modifier.size(1.dp, 16.dp).background(colors.contentMuted.copy(alpha = 0.35f)))
            }
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.gerasBounce(0.9f)
                    .fillMaxHeight()
                    .clickable(onClick = actions.onQueue)
                    .padding(start = 6.dp, end = 10.dp),
            ) {
                Icon(painterResource(R.drawable.list), stringResource(R.string.geras_queue_title),
                    tint = colors.content, modifier = Modifier.size(20.dp))
                Spacer(Modifier.width(6.dp))
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .height(22.dp)
                        .widthIn(min = 22.dp)
                        .clip(RoundedCornerShape(50))
                        .background(colors.accent)
                        .padding(horizontal = 6.dp),
                ) {
                    Text(
                        text = queueLeft.toString(),
                        color = colors.onAccent,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Bold,
                    )
                }
            }
        }
        Row(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.align(Alignment.CenterEnd),
        ) {
            androidx.compose.animation.AnimatedVisibility(
                visible = ui.clipAvailable,
                enter = fadeIn(),
                exit = fadeOut(),
                            ) {
                Box(
                        contentAlignment = Alignment.Center,
                        modifier = Modifier.gerasBounce(0.9f)
                            .size(40.dp)
                            .gerasRaised(RoundedCornerShape(50), if (ui.showClip) colors.accent else colors.surface.copy(alpha = 0.10f), elevation = 0.dp) /* clip on: solid */
                            .clickable(enabled = ui.interactive, onClick = actions.onClip),
                ) {
                        Icon(
                            painter = painterResource(R.drawable.slow_motion_video),
                            contentDescription = stringResource(R.string.geras_clip),
                            tint = if (ui.showClip) colors.onAccent else colors.content,
                            modifier = Modifier.size(20.dp),
                        )
                }
            }
            RoundIcon(
                icon = R.drawable.more_horiz,
                tint = colors.content,
                modifier = Modifier.gerasLensGlass(com.metrolist.music.geras.ui.GerasGlass.LocalPlayerBackdrop.current, RoundedCornerShape(50), colors.content),
                size = 40.dp,
                iconSize = 20.dp,
                onClick = actions.onMenu,
            )
        }
    }
}

@Composable
private fun TitleBlock(
    mediaMetadata: MediaMetadata?,
    avatar: String?,
    colors: GerasPlayerColors,
    onArtistClick: (String) -> Unit,
) {
    val artistId = mediaMetadata?.artists?.firstOrNull()?.id
    Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.Start) {
        AnimatedContent(
            targetState = mediaMetadata?.title.orEmpty(),
            transitionSpec = { com.metrolist.music.geras.ui.GerasTextSwap },
            label = "title",
        ) { title ->
            Text(
                text = title,
                color = colors.content,
                fontSize = 22.sp,
                lineHeight = 25.sp,
                letterSpacing = (-0.55).sp,
                fontWeight = FontWeight.Bold,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.fillMaxWidth(),
            )
        }
        Spacer(Modifier.height(6.dp))
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.gerasBounce(0.9f)
                .clip(RoundedCornerShape(50))
                .clickable(enabled = artistId != null) { artistId?.let(onArtistClick) }
                .padding(end = 8.dp),
        ) {
            if (!avatar.isNullOrBlank()) {
                Box(Modifier.size(24.dp).clip(RoundedCornerShape(50)).background(colors.surface)) {
                    AsyncImage(
                        model = avatar,
                        contentDescription = null,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxSize(),
                    )
                }
                Spacer(Modifier.width(8.dp))
            }
            Text(
                text = mediaMetadata?.artists?.joinToString { it.name }.orEmpty()
                    .ifBlank { stringResource(R.string.widget_recognizer_unknown_artist) },
                color = colors.contentMuted,
                fontSize = 15.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

@Composable
private fun ControlsCard(ui: GerasPlayerUi, colors: GerasPlayerColors, actions: GerasPlayerActions) {
    Row(
        horizontalArrangement = Arrangement.SpaceEvenly,
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .fillMaxWidth()
            .gerasLensGlass(com.metrolist.music.geras.ui.GerasGlass.LocalPlayerBackdrop.current, RoundedCornerShape(50), colors.content, tintAlpha = 0.095f)
            .padding(vertical = 12.dp, horizontal = 8.dp),
    ) {
        RoundIcon(
            icon = if (ui.repeatMode == Player.REPEAT_MODE_ONE) R.drawable.repeat_one else R.drawable.repeat,
            tint = if (ui.repeatMode == Player.REPEAT_MODE_OFF) colors.contentMuted else colors.accent,
            enabled = ui.interactive,
            onClick = actions.onRepeat,
        )
        RoundIcon(
            R.drawable.skip_previous, colors.content, actions.onPrevious,
            size = 52.dp, iconSize = 30.dp, enabled = ui.interactive && ui.canSkipPrevious,
        )

        val playRoundness by animateFloatAsState(
            if (ui.isPlaying) 36f else 50f,
            spring(dampingRatio = 0.68f, stiffness = 440f),
            label = "playRadius",
        )
        val playScale by animateFloatAsState(if (ui.isPlaying) 1f else 0.94f, spring(dampingRatio = 0.45f, stiffness = 420f), label = "playScale")
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier.gerasBounce(0.9f)
                .size(72.dp)
                .graphicsLayer {
                    scaleX = playScale
                    scaleY = playScale
                }
                .gerasRaised(RoundedCornerShape(playRoundness.toInt().coerceIn(30, 50)), colors.content, elevation = 8.dp)
                .clickable(enabled = ui.interactive, onClick = actions.onPlayPause),
        ) {
            AnimatedContent(
                targetState = ui.isPlaying,
                transitionSpec = { (scaleIn(spring(dampingRatio = 0.5f, stiffness = 520f), initialScale = 0.4f) + fadeIn(tween(120))) togetherWith (scaleOut(tween(140), targetScale = 0.4f) + fadeOut(tween(100))) },
                label = "playPause",
            ) { playing ->
                Icon(
                    painter = painterResource(if (playing) R.drawable.pause else R.drawable.play),
                    contentDescription = stringResource(if (playing) R.string.pause else R.string.play),
                    tint = colors.background,
                    modifier = Modifier.size(34.dp),
                )
            }
            if (ui.isBuffering) {
                CircularProgressIndicator(
                    color = colors.background.copy(alpha = 0.5f),
                    strokeWidth = 2.dp,
                    modifier = Modifier.size(66.dp),
                )
            }
        }

        RoundIcon(
            R.drawable.skip_next, colors.content, actions.onNext,
            size = 52.dp, iconSize = 30.dp, enabled = ui.interactive && ui.canSkipNext,
        )
        RoundIcon(
            icon = R.drawable.shuffle,
            tint = if (ui.shuffle) colors.accent else colors.contentMuted,
            enabled = ui.interactive,
            onClick = actions.onShuffle,
        )
    }
}

@Composable
private fun BottomBar(ui: GerasPlayerUi, colors: GerasPlayerColors, actions: GerasPlayerActions) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Capsule(colors) {
            DownloadButton(ui.download, ui.downloadPercent, colors, actions.onDownload)
        }
        Spacer(Modifier.weight(1f))
        Capsule(colors) {
            // Lyrics: tap shows them, long-press opens how they look.
            LabeledButton(
                icon = R.drawable.lyrics,
                label = stringResource(R.string.geras_lyrics_btn),
                active = ui.showLyrics,
                colors = colors,
                onClick = actions.onToggleLyrics,
                onLongClick = actions.onLyricsSettings,
            )
            // Sound: equalizer, speed and effects, sleep timer. Shows what is changed.
            val speedChanged = kotlin.math.abs(ui.speed - 1f) > 0.001f
            LabeledButton(
                icon = R.drawable.tune,
                label = when {
                    speedChanged -> "%.2fx".format(java.util.Locale.US, ui.speed)
                    else -> stringResource(R.string.geras_sound)
                },
                active = speedChanged || ui.sleepLeftMs != null,
                colors = colors,
                onClick = actions.onEqualizer,
                onLongClick = actions.onSpeed,
                badge = ui.sleepLeftMs != null,
            )
        }
    }
}

@OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)
@Composable
private fun LabeledButton(
    icon: Int,
    label: String,
    active: Boolean,
    colors: GerasPlayerColors,
    onClick: () -> Unit,
    onLongClick: () -> Unit,
    badge: Boolean = false,
) {
    // Active = a soft lit glass chip, not a white slab: it should read as "on" without shouting.
    val bg by androidx.compose.animation.animateColorAsState(if (active) colors.content.copy(alpha = 0.14f) else Color.Transparent, label = "labeledBg")
    val rim by androidx.compose.animation.core.animateFloatAsState(if (active) 1f else 0f, label = "labeledRim")
    val fg = colors.content
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier.gerasBounce(0.92f)
            .height(40.dp)
            .clip(RoundedCornerShape(50))
            .background(bg)
            .border(
                1.dp,
                Brush.verticalGradient(listOf(Color.White.copy(alpha = 0.26f * rim), Color.White.copy(alpha = 0.04f * rim), Color.White.copy(alpha = 0.10f * rim))),
                RoundedCornerShape(50),
            )
            .then(Modifier.combinedClickable(onClick = onClick, onLongClick = onLongClick))
            .padding(horizontal = 12.dp),
    ) {
        Box {
            Icon(painterResource(icon), null, tint = fg, modifier = Modifier.size(20.dp))
            if (badge) Box(Modifier.align(Alignment.TopEnd).size(7.dp).clip(RoundedCornerShape(50)).background(colors.content))
        }
        Spacer(Modifier.width(6.dp))
        Text(label, color = fg, fontSize = 13.5.sp, fontWeight = FontWeight.SemiBold, maxLines = 1)
    }
}

@Composable
private fun SpeedChip(speed: Float, colors: GerasPlayerColors, onClick: () -> Unit) {
    val changed = kotlin.math.abs(speed - 1f) > 0.001f
    Box(
        contentAlignment = Alignment.Center,
        modifier = Modifier.gerasBounce(0.9f)
            .padding(start = 2.dp, end = 4.dp)
            .height(32.dp)
            .gerasPanel(if (changed) colors.accent else colors.content.copy(alpha = 0.08f), RoundedCornerShape(50))
            .clickable(onClick = onClick)
            .padding(horizontal = 10.dp),
    ) {
        Text(
            text = "%.2fx".format(java.util.Locale.US, speed),
            color = if (changed) colors.onAccent else colors.content,
            fontSize = 13.sp,
            fontWeight = FontWeight.SemiBold,
        )
    }
}

@Composable
private fun DownloadButton(
    state: GerasDownloadState,
    percent: Float,
    colors: GerasPlayerColors,
    onClick: () -> Unit,
) {
    Box(
        contentAlignment = Alignment.Center,
        modifier = Modifier.gerasBounce(0.9f)
            .size(44.dp)
            .clip(RoundedCornerShape(50))
            .clickable(onClick = onClick),
    ) {
        when (state) {
            GerasDownloadState.ACTIVE -> {
                if (percent < 0f) {
                    CircularProgressIndicator(color = colors.accent, strokeWidth = 2.5.dp, modifier = Modifier.size(24.dp))
                } else {
                    val animated by animateFloatAsState((percent / 100f).coerceIn(0f, 1f), label = "dl")
                    CircularProgressIndicator(
                        progress = { animated },
                        color = colors.accent,
                        trackColor = colors.contentMuted.copy(alpha = 0.2f),
                        strokeWidth = 2.5.dp,
                        modifier = Modifier.size(24.dp),
                    )
                }
                Box(Modifier.size(7.dp).clip(RoundedCornerShape(1.dp)).background(colors.accent))
            }
            GerasDownloadState.DONE ->
                Icon(painterResource(R.drawable.offline), null, tint = colors.accent, modifier = Modifier.size(22.dp))
            GerasDownloadState.NONE ->
                Icon(painterResource(R.drawable.download), null, tint = colors.content, modifier = Modifier.size(22.dp))
        }
    }
}

@Composable
private fun rememberPlaybackSpeed(player: Player): Float {
    var speed by remember(player) { mutableFloatStateOf(player.playbackParameters.speed) }
    DisposableEffect(player) {
        val listener = object : Player.Listener {
            override fun onPlaybackParametersChanged(playbackParameters: PlaybackParameters) {
                speed = playbackParameters.speed
            }
        }
        player.addListener(listener)
        onDispose { player.removeListener(listener) }
    }
    return speed
}

@Composable
private fun rememberDownloadProgress(id: String?): Pair<GerasDownloadState, Float> {
    val downloadUtil = LocalDownloadUtil.current
    val download by downloadUtil.getDownload(id.orEmpty()).collectAsStateWithLifecycle(initialValue = null)
    val state = when (download?.state) {
        Download.STATE_COMPLETED -> GerasDownloadState.DONE
        Download.STATE_DOWNLOADING, Download.STATE_QUEUED -> GerasDownloadState.ACTIVE
        else -> GerasDownloadState.NONE
    }
    var percent by remember(id) { mutableFloatStateOf(-1f) }
    LaunchedEffect(id, state) {
        while (state == GerasDownloadState.ACTIVE) {
            val p = downloadUtil.downloadManager.currentDownloads
                .firstOrNull { it.request.id == id }
                ?.percentDownloaded
            percent = if (p == null || p == C.PERCENTAGE_UNSET.toFloat()) -1f else p
            delay(400)
        }
    }
    return state to percent
}

private val avatarCache = ConcurrentHashMap<String, String>()

@Composable
private fun rememberArtistAvatar(artistId: String?): String? {
    val database = LocalDatabase.current
    val avatar by produceState(initialValue = artistId?.let { avatarCache[it] }, artistId) {
        if (artistId == null) {
            value = null
            return@produceState
        }
        avatarCache[artistId]?.let {
            value = it
            return@produceState
        }
        val url = withContext(Dispatchers.IO) {
            runCatching { database.artist(artistId).first()?.artist?.thumbnailUrl }.getOrNull()
                ?: runCatching { YouTube.artist(artistId).getOrNull()?.artist?.thumbnail }.getOrNull()
        }
        if (url != null) avatarCache[artistId] = url
        value = url
    }
    return avatar
}


@Composable
private fun SleepButton(leftMs: Long?, colors: GerasPlayerColors, onClick: () -> Unit) {
    val active = leftMs != null
    val bg by androidx.compose.animation.animateColorAsState(if (active) colors.accent else Color.Transparent, label = "sleepBg")
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .gerasBounce(0.9f)
            .height(44.dp)
            .gerasPanel(bg, RoundedCornerShape(50))
            .clickable(onClick = onClick)
            .padding(horizontal = 11.dp)
            .animateContentSize(androidx.compose.animation.core.spring(dampingRatio = 0.7f, stiffness = 500f)),
    ) {
        Icon(painterResource(R.drawable.bedtime), null, tint = if (active) colors.onAccent else colors.content, modifier = Modifier.size(22.dp))
        if (leftMs != null && leftMs >= 0) {
            Spacer(Modifier.width(6.dp))
            val min = ((leftMs + 59_999) / 60_000).toInt()
            Text(
                "$min",
                color = colors.onAccent,
                fontSize = 13.sp,
                fontWeight = FontWeight.Bold,
                style = androidx.compose.material3.LocalTextStyle.current.copy(fontFeatureSettings = "tnum"),
            )
        }
    }
}

internal val LocalKaraoke = androidx.compose.runtime.staticCompositionLocalOf { false }

@Composable
private fun rememberCoverPulse(active: Boolean): androidx.compose.animation.core.Animatable<Float, androidx.compose.animation.core.AnimationVector1D> {
    val pulse = remember { androidx.compose.animation.core.Animatable(0f) }
    val lifecycle = androidx.lifecycle.compose.LocalLifecycleOwner.current.lifecycle
    LaunchedEffect(active, lifecycle) {
        pulse.snapTo(0f)
        if (!active) return@LaunchedEffect
        lifecycle.repeatOnLifecycle(androidx.lifecycle.Lifecycle.State.RESUMED) {
            val audio = com.metrolist.music.geras.audio.GerasPulse
            var previous = 0L
            while (true) {
                val kick = audio.kickAtNanos
                if (kick != previous && System.nanoTime() - kick - audio.OUTPUT_LATENCY_NS in 0L..120_000_000L) {
                    previous = kick
                    pulse.snapTo(audio.kickStrength.coerceIn(0f, 1f))
                    pulse.animateTo(0f, tween(170))
                }
                delay(40)
            }
        }
    }
    return pulse
}

@Composable
private fun PlaybackCheck(id: String?, color: Color, modifier: Modifier) {
    var result by remember(id) { mutableStateOf<Map<String, Long?>?>(null) }
    LaunchedEffect(id) { result = com.metrolist.music.geras.net.GerasDpi.check() }
    val ctx = LocalContext.current
    fun latency(ms: Long?) = if (ms == null) ctx.getString(R.string.geras_proxy_dead)
        else ctx.getString(R.string.geras_proxy_ms, ms)
    val status = result?.let {
        ctx.getString(R.string.geras_proxy_result, latency(it["yt"]), latency(it["sc"]))
    } ?: stringResource(R.string.geras_proxy_checking)
    Text(stringResource(R.string.error_no_stream) + "\n" + status, modifier.padding(vertical = 6.dp),
        color = color, fontSize = 12.sp, lineHeight = 16.sp)
}
