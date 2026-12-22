package com.metrolist.music.geras.ui

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.combinedClickable
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.selected
import androidx.compose.foundation.interaction.MutableInteractionSource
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
import androidx.compose.runtime.MutableLongState
import androidx.compose.runtime.collectAsState
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.ui.graphics.drawOutline
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.layout
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil3.compose.AsyncImage
import com.metrolist.music.LocalPlayerConnection
import com.metrolist.music.R
import com.metrolist.music.geras.GerasGlassBlurKey
import com.metrolist.music.geras.GerasGlassEnabledKey
import com.metrolist.music.geras.GerasGlassOpacityKey
import com.metrolist.music.ui.screens.Screens
import com.metrolist.music.utils.rememberPreference
import dev.chrisbanes.haze.HazeState
import dev.chrisbanes.haze.HazeStyle
import dev.chrisbanes.haze.HazeTint
import dev.chrisbanes.haze.hazeEffect
import dev.chrisbanes.haze.hazeSource
import com.kyant.backdrop.backdrops.LayerBackdrop
import com.kyant.backdrop.backdrops.layerBackdrop
import com.kyant.backdrop.highlight.Highlight
import com.kyant.backdrop.drawBackdrop
import com.kyant.backdrop.effects.blur
import com.kyant.backdrop.effects.lens
import com.kyant.backdrop.effects.vibrancy
import kotlinx.coroutines.launch
import kotlin.math.abs

/** Shared backdrop for every glass surface in the activity. */
object GerasGlass {
    val state = HazeState()

    /**
     * Picture of the app content for real liquid glass (refraction through a lens). Provided
     * at the activity root; null in previews and tests, where the blur fallback is used.
     */
    val LocalBackdrop = androidx.compose.runtime.staticCompositionLocalOf<com.kyant.backdrop.backdrops.LayerBackdrop?> { null }

    /** The full player's own background (blurred cover, dust), for the player's glass controls. */
    val LocalPlayerBackdrop = androidx.compose.runtime.staticCompositionLocalOf<com.kyant.backdrop.backdrops.LayerBackdrop?> { null }

    /** Lens refraction needs RuntimeShader (Android 13+); older phones get the blurred glass. */
    val lensSupported: Boolean get() = android.os.Build.VERSION.SDK_INT >= 33


}

/**
 * Liquid glass over a local backdrop (the player's own background, for example): bends what is
 * behind at the edges, lifts colour, lit rim. Falls back to see-through raised glass where the
 * lens cannot be drawn (Android 12 and older, previews).
 */
@Composable
fun Modifier.gerasLensGlass(
    backdrop: com.kyant.backdrop.backdrops.LayerBackdrop?,
    shape: Shape,
    tint: Color,
    tintAlpha: Float = 0.07f,
    refraction: Dp = 14.dp,
    depth: Dp = 24.dp,
): Modifier {
    val enabled by rememberPreference(GerasGlassEnabledKey, true)
    if (!enabled) return gerasRaised(shape, tint.copy(alpha = .16f), elevation = 0.dp)
    if (backdrop == null || !GerasGlass.lensSupported) return gerasRaised(shape, tint.copy(alpha = tintAlpha + 0.03f), elevation = 0.dp)
    return refractiveGlass(backdrop, shape, tint.copy(alpha = tintAlpha), 1.4.dp, refraction, depth)
}

/** Marks the content that glass surfaces see through. Applied to the main content in MainActivity. */
@Composable
fun Modifier.gerasGlassSource(): Modifier {
    val backdrop = GerasGlass.LocalBackdrop.current
    return hazeSource(GerasGlass.state).then(if (backdrop != null) Modifier.layerBackdrop(backdrop) else Modifier)
}

@Composable
private fun Modifier.refractiveGlass(
    backdrop: LayerBackdrop,
    shape: Shape,
    tint: Color,
    blurRadius: Dp,
    bevel: Dp,
    depth: Dp,
): Modifier {
    var touching by remember { mutableStateOf(false) }
    var lastPoint by remember { mutableStateOf(Offset.Zero) }
    val intensity by animateFloatAsState(
        if (!touching) 0f else 1f,
        spring(dampingRatio = .86f, stiffness = if (!touching) 260f else 1300f),
        label = "glassReflection",
    )
    return pointerInput(Unit) {
        awaitEachGesture {
            val down = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
            touching = true
            lastPoint = down.position
            try {
                while (true) {
                    val point = awaitPointerEvent(PointerEventPass.Initial).changes.firstOrNull { it.id == down.id }
                    if (point == null || !point.pressed) break
                    lastPoint = point.position
                }
            } finally {
                touching = false
            }
        }
    }.drawWithCache {
        val outline = shape.createOutline(size, layoutDirection, this)
        val rim = androidx.compose.ui.graphics.drawscope.Stroke(.85.dp.toPx())
        val glints = Brush.linearGradient(
            0f to Color(0xB5FFFFFF), .18f to Color(0x21D8EDFF),
            .4f to Color(0x06FFFFFF), .75f to Color(0x12FFFFFF), 1f to Color(0x81DAEFFF),
        )
        val radius = size.height.coerceIn(36.dp.toPx(), 90.dp.toPx()) * 1.4f
        onDrawWithContent {
            drawContent()
            drawOutline(outline, glints, style = rim)
            if (intensity > .002f) {
                val point = lastPoint
                val glow = Brush.radialGradient(listOf(Color.White, Color.Transparent), point, radius)
                drawOutline(outline, glow, alpha = .12f * intensity)
                drawOutline(outline, glow, alpha = .78f * intensity, style = rim)
            }
        }
    }.drawBackdrop(
        backdrop = backdrop,
        shape = { shape },
        effects = {
            vibrancy()
            if (blurRadius > 0.dp) blur(blurRadius.toPx())
            // Keep a clear centre even on compact transport buttons.
            val thickness = size.minDimension
            lens(
                refractionHeight = (bevel.toPx() * (1f + .16f * intensity)).coerceAtMost(thickness * .46f),
                refractionAmount = (depth.toPx() * (1f + .22f * intensity)).coerceAtMost(thickness * .84f),
                depthEffect = true,
                chromaticAberration = thickness >= 48.dp.toPx(),
            )
        },
        highlight = { Highlight(width = 1.15.dp, blurRadius = .65.dp) },
        onDrawSurface = {
            drawRect(tint)
            drawRect(glassSheen)
        },
    )
}

private val glassSheen = Brush.verticalGradient(
    0f to Color(0x38FFFFFF),
    .085f to Color(0x0FFFFFFF),
    .42f to Color.Transparent,
    .83f to Color(0x10000814),
    .96f to Color(0x125DBFFF),
    1f to Color(0x32DFF4FF),
)

val GerasLensOpacity = if (GerasGlass.lensSupported) 0.32f else 0.44f
val GerasLensBlur = if (GerasGlass.lensSupported) 2.5f else 6f

/**
 * "Liquid glass", lens variant: the backdrop is only slightly blurred and lightly tinted, so
 * the cover and colors under the bar stay visible and get brighter, like through a thick lens.
 * A bright rim runs around the edge, strongest at the top, with a specular bloom top-left.
 */
@Composable
fun Modifier.gerasGlass(
    shape: Shape,
    tint: Color = MaterialTheme.colorScheme.surfaceContainerLow,
    /** False for glass inside the screen content itself: it cannot bend a picture it is part of. */
    lens: Boolean = true,
    protectText: Boolean = false,
): Modifier {
    val enabled by rememberPreference(GerasGlassEnabledKey, true)
    val opacity by rememberPreference(GerasGlassOpacityKey, GerasLensOpacity)
    val blur by rememberPreference(GerasGlassBlurKey, GerasLensBlur)
    val radius = if (protectText) (blur * 2.2f).coerceAtMost(40f) else blur
    val backdrop = GerasGlass.LocalBackdrop.current
    if (lens && enabled && GerasGlass.lensSupported && backdrop != null) {
        val glass = refractiveGlass(backdrop, shape, tint.copy(alpha = opacity), radius.dp, 23.dp, 34.dp)
        if (!protectText) return glass
        return glass.background(
            Brush.verticalGradient(
                0f to Color.Transparent,
                .24f to tint.copy(alpha = .32f),
                .76f to tint.copy(alpha = .32f),
                1f to Color.Transparent,
            ),
            shape,
        )
    }
    return this
        .shadow(elevation = 18.dp, shape = shape, ambientColor = Color.Black.copy(alpha = 0.45f), spotColor = Color.Black.copy(alpha = 0.55f))
        .clip(shape)
        .then(
            if (enabled) {
                Modifier.hazeEffect(
                    state = GerasGlass.state,
                    style = HazeStyle(
                        backgroundColor = tint,
                        tints = listOf(HazeTint(tint.copy(alpha = opacity))),
                        blurRadius = radius.dp,
                        noiseFactor = 0.02f,
                    ),
                )
            } else {
                Modifier.background(tint.copy(alpha = 0.96f))
            },
        )
        .glassLighting(shape, lens = true)
}

/** Opaque raised surface with the same lighting, for cards and buttons that sit on a background. */
@Composable
fun Modifier.gerasRaised(shape: Shape, color: Color, elevation: Dp = 10.dp): Modifier =
    this
        .shadow(elevation = elevation, shape = shape, ambientColor = Color.Black.copy(alpha = 0.35f), spotColor = Color.Black.copy(alpha = 0.45f))
        .clip(shape)
        .background(color)
        .glassLighting(shape, strength = 0.7f)

private fun Modifier.glassLighting(shape: Shape, strength: Float = 1f, lens: Boolean = false): Modifier =
    this
        .drawWithContent {
            drawContent()
            // Specular bloom near the top-left corner.
            drawRect(
                Brush.radialGradient(
                    0f to Color.White.copy(alpha = (if (lens) 0.1f else 0.13f) * strength),
                    1f to Color.Transparent,
                    center = Offset(size.width * 0.18f, 0f),
                    radius = size.maxDimension * 0.55f,
                ),
            )
            // Top sheen and a slightly darker belly give the surface thickness.
            drawRect(
                Brush.verticalGradient(
                    0f to Color.White.copy(alpha = (if (lens) 0.06f else 0.09f) * strength),
                    0.42f to Color.Transparent,
                    0.7f to Color.Transparent,
                    1f to Color.Black.copy(alpha = (if (lens) 0.08f else 0.16f) * strength),
                ),
            )
        }
        .border(
            width = if (lens) 1.2.dp else 1.dp,
            brush = Brush.verticalGradient(
                0f to Color.White.copy(alpha = (if (lens) 0.55f else 0.32f) * strength),
                0.35f to Color.White.copy(alpha = (if (lens) 0.14f else 0.06f) * strength),
                0.75f to Color.White.copy(alpha = (if (lens) 0.08f else 0.03f) * strength),
                1f to Color.White.copy(alpha = (if (lens) 0.22f else 0.14f) * strength),
            ),
            shape = shape,
        )

class GerasNavTab(
    val label: String,
    val icon: Int,
    val iconActive: Int,
    val selected: Boolean,
    val onClick: () -> Unit,
    val onLongClick: () -> Unit = {},
)

@Composable
fun GerasNavBar(tabs: List<GerasNavTab>, modifier: Modifier = Modifier) {
    if (tabs.isEmpty()) return
    val scheme = MaterialTheme.colorScheme
    val density = androidx.compose.ui.platform.LocalDensity.current
    val selectedIndex = tabs.indexOfFirst { it.selected }
    // Gesture handlers live across recompositions: read the current tabs and selection through
    // these, or they act on a stale screen (taps that "did nothing", drop left on the wrong tab).
    val currentTabs by androidx.compose.runtime.rememberUpdatedState(tabs)
    val currentSelected by androidx.compose.runtime.rememberUpdatedState(selectedIndex)
    val scope = rememberCoroutineScope()
    Box(modifier.fillMaxWidth(), contentAlignment = Alignment.TopCenter) {
        androidx.compose.foundation.layout.BoxWithConstraints(
            Modifier
                .padding(horizontal = 22.dp, vertical = 8.dp)
                .fillMaxWidth()
                .height(62.dp)
                .gerasGlass(RoundedCornerShape(50), protectText = true)
                .padding(4.dp),
        ) {
            val widthPx = with(density) { maxWidth.toPx() }
            val tabW = widthPx / tabs.size
            if (tabW <= 0f) return@BoxWithConstraints
            // Two edges on different springs: the leading edge runs ahead, the trailing one
            // catches up, so the drop stretches while it travels and settles with a wobble.
            val left = remember { Animatable(tabW * selectedIndex.coerceAtLeast(0)) }
            val right = remember { Animatable(tabW * (selectedIndex.coerceAtLeast(0) + 1)) }
            val visible by animateFloatAsState(if (selectedIndex >= 0) 1f else 0f, label = "dropVisible")
            var dragging by remember(tabW) { mutableStateOf(false) }
            var dragTarget by remember(tabW) { androidx.compose.runtime.mutableIntStateOf(-1) }
            val lift by animateFloatAsState(if (dragging) 1f else 0f, spring(dampingRatio = 0.6f, stiffness = 500f), label = "dropLift")

            fun moveTo(index: Int) {
                if (index < 0) return
                val l = tabW * index
                val r = l + tabW
                val goingRight = l > left.value
                val fast = spring<Float>(dampingRatio = 0.72f, stiffness = 900f)
                val slow = spring<Float>(dampingRatio = 0.68f, stiffness = 320f)
                scope.launch { left.animateTo(l, if (goingRight) slow else fast) }
                scope.launch { right.animateTo(r, if (goingRight) fast else slow) }
            }
            // Tab the drop was dragged to while navigation catches up; without it the drop jumped
            // back to the old tab for a moment after letting go.
            var pending by remember { mutableStateOf(-1) }
            // Follow the real selection; with no tab selected (settings) the drop fades where it is,
            // and from there it slides to whichever tab comes back.
            androidx.compose.runtime.LaunchedEffect(selectedIndex, tabW, dragging) {
                if (dragging) return@LaunchedEffect
                if (pending >= 0 && pending != selectedIndex) {
                    moveTo(pending)
                    kotlinx.coroutines.delay(700)
                    // Navigation did not happen (or went elsewhere): settle on the real tab.
                    pending = -1
                    moveTo(currentSelected)
                } else {
                    pending = -1
                    moveTo(selectedIndex)
                }
            }

            val glassEnabled by rememberPreference(GerasGlassEnabledKey, true)
            val source = GerasGlass.LocalBackdrop.current
            val rtl = androidx.compose.ui.platform.LocalLayoutDirection.current == androidx.compose.ui.unit.LayoutDirection.Rtl
            val pill = RoundedCornerShape(50)
            val dropModifier = Modifier
                .layout { measurable, constraints ->
                    val w = (right.value - left.value).toInt().coerceAtLeast(1).coerceAtMost(constraints.maxWidth)
                    val placeable = measurable.measure(constraints.copy(minWidth = w, maxWidth = w))
                    // Place the lens at the sampled content, with its pivot at the tab centre.
                    layout(constraints.maxWidth, placeable.height) { placeable.placeRelative(left.value.toInt(), 0) }
                }
                .graphicsLayer {
                    val w = (right.value - left.value).coerceAtLeast(1f)
                    val stretch = ((w - tabW) / tabW).coerceIn(0f, 1.5f)
                    alpha = visible
                    scaleY = (1f - stretch * 0.12f) * (1f + lift * 0.1f)
                    scaleX = 1f + lift * 0.1f
                    transformOrigin = androidx.compose.ui.graphics.TransformOrigin(0.5f, 0.5f)
                }
            val drop = dropModifier.fillMaxSize()
            Box(
                if (glassEnabled && GerasGlass.lensSupported && source != null) {
                    drop.refractiveGlass(source, pill, scheme.surface.copy(alpha = .48f), 5.dp, 17.dp, 23.dp)
                        .background(scheme.onSurface.copy(alpha = .14f + .06f * lift), pill)
                } else {
                    drop.clip(pill).background(scheme.onSurface.copy(alpha = .15f + .08f * lift))
                        .glassLighting(pill, strength = .58f + lift * .42f)
                },
            )
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier
                    .fillMaxSize()
                    .pointerInput(tabs.size, tabW, rtl) {
                        detectHorizontalDragGestures(
                            onDragStart = { dragTarget = currentSelected; dragging = true },
                            onDragEnd = {
                                dragging = false
                                val index = dragTarget
                                if (index in currentTabs.indices && index != currentSelected) {
                                    pending = index
                                    currentTabs[index].onClick()
                                }
                            },
                            onDragCancel = {
                                dragging = false
                                moveTo(currentSelected)
                            },
                        ) { change, _ ->
                            change.consume()
                            val x = if (rtl) widthPx - change.position.x else change.position.x
                            val center = x.coerceIn(tabW / 2f, widthPx - tabW / 2f)
                            dragTarget = (center / tabW).toInt().coerceIn(0, currentTabs.lastIndex)
                            scope.launch { left.animateTo(center - tabW / 2f, spring(dampingRatio = 0.8f, stiffness = 1200f)) }
                            scope.launch { right.animateTo(center + tabW / 2f, spring(dampingRatio = 0.8f, stiffness = 900f)) }
                        }
                    },
            ) {
                tabs.forEachIndexed { tabIndex, tab ->
                    val sel by animateFloatAsState(if (tab.selected) 1f else 0f, spring(), label = "navSel")
                    val pop = remember { Animatable(1f) }
                    androidx.compose.runtime.LaunchedEffect(tab.selected) {
                        if (tab.selected) {
                            pop.snapTo(0.78f)
                            pop.animateTo(1f, spring(dampingRatio = 0.38f, stiffness = 520f))
                        }
                    }
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.Center,
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxSize()
                            .gerasBounce(0.86f, dim = false)
                            .semantics { selected = tab.selected }
                            .combinedClickable(
                                interactionSource = remember { MutableInteractionSource() },
                                indication = null,
                                role = androidx.compose.ui.semantics.Role.Tab,
                                onClick = { currentTabs.getOrNull(tabIndex)?.onClick?.invoke() },
                                onLongClick = { currentTabs.getOrNull(tabIndex)?.onLongClick?.invoke() },
                            ),
                    ) {
                        Icon(
                            painter = painterResource(if (tab.selected) tab.iconActive else tab.icon),
                            contentDescription = null,
                            tint = scheme.onSurface.copy(alpha = 0.68f + 0.32f * sel.coerceIn(0f, 1f)),
                            modifier = Modifier
                                .size(22.dp)
                                .graphicsLayer {
                                    scaleX = pop.value * (1f + .08f * sel)
                                    scaleY = scaleX
                                    translationY = -1.dp.toPx() * sel
                                },
                        )
                        Text(
                            text = tab.label,
                            fontSize = 11.sp,
                            fontWeight = if (tab.selected) FontWeight.Bold else FontWeight.Medium,
                            color = scheme.onSurface.copy(alpha = 0.68f + 0.32f * sel.coerceIn(0f, 1f)),
                            maxLines = 1,
                        )
                    }
                }
            }
        }
    }
}

@Composable
fun GerasMiniPlayer(
    positionState: MutableLongState,
    durationState: MutableLongState,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val playerConnection = LocalPlayerConnection.current ?: return
    val metadata by playerConnection.mediaMetadata.collectAsStateWithLifecycle()
    val playback by playerConnection.playbackState.collectAsStateWithLifecycle()
    val isPlaying by playerConnection.isEffectivelyPlaying.collectAsStateWithLifecycle()
    val currentSong by playerConnection.currentSong.collectAsStateWithLifecycle(initialValue = null)
    val haptic = androidx.compose.ui.platform.LocalHapticFeedback.current
    val canNext by playerConnection.canSkipNext.collectAsStateWithLifecycle()
    val canPrev by playerConnection.canSkipPrevious.collectAsStateWithLifecycle()
    val liked = currentSong?.song?.liked == true
    val scope = rememberCoroutineScope()
    val offset = remember { Animatable(0f) }
    val scheme = MaterialTheme.colorScheme

    Box(modifier.fillMaxWidth(), contentAlignment = Alignment.TopCenter) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.gerasBounce(0.96f)
                .padding(horizontal = 12.dp)
                .padding(top = 4.dp)
                .fillMaxWidth()
                .height(58.dp)
                .gerasGlass(RoundedCornerShape(50), protectText = true)
                .background(
                    Brush.horizontalGradient(
                        0f to Color.Transparent,
                        .16f to scheme.surface.copy(alpha = .26f),
                        .71f to scheme.surface.copy(alpha = .20f),
                        1f to Color.Transparent,
                    ),
                    RoundedCornerShape(50),
                )
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null,
                    onClick = onClick,
                )
                .pointerInput(canNext, canPrev) {
                    detectHorizontalDragGestures(
                        onHorizontalDrag = { change, amount ->
                            change.consume()
                            scope.launch { offset.snapTo(offset.value + amount * 0.6f) }
                        },
                        onDragEnd = {
                            val v = offset.value
                            when {
                                v < -size.width * 0.18f && canNext -> {
                                    haptic.performHapticFeedback(androidx.compose.ui.hapticfeedback.HapticFeedbackType.TextHandleMove)
                                    playerConnection.seekToNext()
                                }
                                v > size.width * 0.18f && canPrev -> {
                                    haptic.performHapticFeedback(androidx.compose.ui.hapticfeedback.HapticFeedbackType.TextHandleMove)
                                    playerConnection.seekToPrevious()
                                }
                            }
                            scope.launch { offset.animateTo(0f, spring()) }
                        },
                        onDragCancel = { scope.launch { offset.animateTo(0f, spring()) } },
                    )
                }
                .padding(start = 7.dp, end = 6.dp),
        ) {
            Box(
                modifier = Modifier
                    .size(44.dp)
                    .graphicsLayer { translationX = offset.value * 0.4f }
                    .clip(RoundedCornerShape(14.dp))
                    .background(scheme.surfaceVariant),
            ) {
                androidx.compose.animation.Crossfade(targetState = metadata?.thumbnailUrl, animationSpec = androidx.compose.animation.core.tween(350), label = "miniCover") { url ->
                    if (url.isNullOrBlank()) {
                        com.metrolist.music.geras.player.RecordArtwork(metadata?.title.orEmpty())
                    } else AsyncImage(
                        model = url,
                        contentDescription = null,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxSize(),
                    )
                }

            }
            Spacer(Modifier.width(12.dp))
            Column(
                Modifier
                    .weight(1f)
                    .graphicsLayer {
                        translationX = offset.value.coerceIn(-size.width, size.width)
                        alpha = 1f - (abs(offset.value) / size.width.coerceAtLeast(1f)).coerceIn(0f, 0.7f)
                    },
            ) {
              androidx.compose.animation.AnimatedContent(
                targetState = metadata,
                contentKey = { it?.id },
                transitionSpec = { GerasTextSwap },
                label = "miniText",
              ) { metadata ->
               Column {
                Text(
                    text = metadata?.title.orEmpty(),
                    fontSize = 15.sp,
                    fontWeight = FontWeight.Bold,
                    color = scheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = metadata?.artists?.joinToString { it.name }.orEmpty(),
                    fontSize = 13.sp,
                    color = scheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
               }
              }
            }
            Box(Modifier.gerasPop(liked)) {
                MiniButton(if (liked) R.drawable.favorite else R.drawable.favorite_border, if (liked) scheme.error else scheme.onSurface) {
                    playerConnection.toggleLike()
                }
            }
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier.gerasBounce(0.96f)
                    .size(44.dp)
                    .gerasPanel(scheme.onSurface, RoundedCornerShape(50))
                    .clickable { playerConnection.togglePlayPause() },
            ) {
                if (playback == androidx.media3.common.Player.STATE_BUFFERING) {
                    androidx.compose.material3.CircularProgressIndicator(
                        modifier = Modifier.size(40.dp),
                        color = scheme.surface,
                        strokeWidth = 2.dp,
                    )
                } else {
                    ProgressRing(positionState, durationState, scheme.surface)
                }
                AnimatedContent(
                    targetState = isPlaying,
                    transitionSpec = { (scaleIn(initialScale = 0.6f) + fadeIn()) togetherWith (scaleOut(targetScale = 0.6f) + fadeOut()) },
                    label = "miniPlay",
                ) { playing ->
                    Icon(
                        painter = painterResource(if (playing) R.drawable.pause else R.drawable.play),
                        contentDescription = androidx.compose.ui.res.stringResource(if (playing) R.string.pause else R.string.play),
                        tint = scheme.surface,
                        modifier = Modifier.size(23.dp),
                    )
                }
            }
        }
    }
}

@Composable
private fun ProgressRing(position: MutableLongState, duration: MutableLongState, color: Color) {
    Canvas(Modifier.fillMaxSize().padding(2.dp)) {
        val d = duration.longValue
        val p = if (d > 0) (position.longValue.toFloat() / d).coerceIn(0f, 1f) else 0f
        val stroke = 2.5.dp.toPx()
        drawArc(color.copy(alpha = 0.15f), 0f, 360f, false, style = androidx.compose.ui.graphics.drawscope.Stroke(stroke), topLeft = Offset(stroke / 2, stroke / 2), size = androidx.compose.ui.geometry.Size(size.width - stroke, size.height - stroke))
        drawArc(color, -90f, 360f * p, false, style = androidx.compose.ui.graphics.drawscope.Stroke(stroke, cap = StrokeCap.Round), topLeft = Offset(stroke / 2, stroke / 2), size = androidx.compose.ui.geometry.Size(size.width - stroke, size.height - stroke))
    }
}

@Composable
private fun MiniButton(icon: Int, tint: Color, size: Dp = 44.dp, onClick: () -> Unit) {
    Box(
        contentAlignment = Alignment.Center,
        modifier = Modifier.gerasBounce(0.96f)
            .size(size)
            .clip(RoundedCornerShape(50))
            .clickable(onClick = onClick),
    ) {
        Icon(painterResource(icon), null, tint = tint, modifier = Modifier.size(22.dp))
    }
}

/** In-content surfaces cannot sample their own backdrop. Cache their lighting per size. */
fun Modifier.gerasPanel(color: Color, shape: Shape): Modifier =
    clip(shape)
        .gerasPanelFill(color)
        .border(
            0.8.dp,
            Brush.linearGradient(
                0f to Color(0x42EFF7FF),
                0.36f to Color(0x11D9ECFF),
                0.68f to Color(0x08FFFFFF),
                1f to Color(0x23A8C4FF),
            ),
            shape,
        )

fun Modifier.gerasPanelFill(color: Color): Modifier = drawWithCache {
    val light = Brush.radialGradient(
        colors = listOf(Color(0x13C4E9FF), Color.Transparent),
        center = Offset(size.width * 0.12f, 0f),
        radius = (size.width * 0.76f).coerceAtLeast(1f),
    )
    val sheen = Brush.verticalGradient(
        0f to Color(0x0BFFFFFF),
        0.55f to Color.Transparent,
        1f to Color(0x06000000),
    )
    onDrawBehind {
        drawRect(color)
        drawRect(light)
        drawRect(sheen)
    }
}

@Composable
fun Modifier.gerasCanvas(): Modifier {
    val scheme = MaterialTheme.colorScheme
    if (scheme.background == Color.Black || scheme.background.red > 0.5f) return this
    return drawWithCache {
        val glow = Brush.radialGradient(
            colors = listOf(Color(0x54325077), Color.Transparent),
            center = Offset(size.width * 0.88f, 0f),
            radius = size.width.coerceAtLeast(1f),
        )
        val reflection = Brush.radialGradient(
            colors = listOf(Color(0x38483570), Color.Transparent),
            center = Offset(0f, size.height * 0.82f),
            radius = (size.width * 0.85f).coerceAtLeast(1f),
        )
        onDrawBehind {
            drawRect(glow)
            drawRect(reflection)
        }
    }
}

@Composable
fun Modifier.gerasFloatingAction(): Modifier =
    gerasPanel(MaterialTheme.colorScheme.surfaceContainerHigh, RoundedCornerShape(50))
