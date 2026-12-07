package com.metrolist.music.geras.ui

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.dp

/**
 * A heading whose words rise into place one after another, each settling from a slight lift
 * and scale, the first time it is shown (not again when scrolling back or returning). Laid out
 * as one paragraph, so it wraps exactly like a plain Text with the same style.
 */
@Composable
fun GerasRevealText(
    text: String,
    style: TextStyle,
    color: Color,
    modifier: Modifier = Modifier,
) {
    val measurer = rememberTextMeasurer(cacheSize = 8)
    var shown by rememberSaveable(text) { mutableStateOf(false) }
    val progress = remember(text) { Animatable(if (shown) 1f else 0f) }
    val words = remember(text) { Regex("""\S+""").findAll(text).map { it.range }.toList() }
    LaunchedEffect(text) {
        if (!shown) {
            progress.animateTo(1f, tween(durationMillis = 420 + 70 * words.size.coerceAtMost(8), easing = LinearEasing))
            shown = true
        }
    }
    val density = LocalDensity.current
    val lift = with(density) { 12.dp.toPx() }
    BoxWithConstraints(modifier.semantics { contentDescription = text; heading() }) {
        val maxWidth = constraints.maxWidth
        val full = remember(text, style, color, maxWidth) {
            measurer.measure(AnnotatedString(text), style.copy(color = color), constraints = Constraints(maxWidth = maxWidth))
        }
        class Piece(val layout: TextLayoutResult, val at: Offset)
        val pieces = remember(full) {
            words.map { r ->
                val line = full.getLineForOffset(r.first)
                Piece(
                    measurer.measure(AnnotatedString(text.substring(r.first, r.last + 1)), style.copy(color = color), softWrap = false),
                    Offset(full.getHorizontalPosition(r.first, true), full.getLineTop(line)),
                )
            }
        }
        val w = with(density) { full.size.width.toDp() }
        val h = with(density) { full.size.height.toDp() }
        Canvas(Modifier.size(w, h)) {
            val p = progress.value
            if (p >= 1f) {
                drawText(full)
                return@Canvas
            }
            // Each word has its own window inside the whole run; windows overlap so it flows.
            val span = 3f
            val steps = pieces.size + span - 1
            pieces.forEachIndexed { i, pc ->
                val local = ((p * steps - i) / span).coerceIn(0f, 1f)
                if (local <= 0f) return@forEachIndexed
                val e = 1f - (1f - local) * (1f - local) * (1f - local)
                val s = 0.92f + 0.08f * e
                val center = Offset(pc.at.x + pc.layout.size.width / 2f, pc.at.y + pc.layout.size.height / 2f)
                withTransform({
                    translate(0f, (1f - e) * lift)
                    scale(s, s, center)
                }) {
                    drawText(pc.layout, topLeft = pc.at, alpha = e)
                }
            }
        }
    }
}
