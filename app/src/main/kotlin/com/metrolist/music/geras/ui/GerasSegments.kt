package com.metrolist.music.geras.ui

import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

@Composable
fun <T> GerasSegments(
    values: List<T>,
    selection: T,
    label: @Composable (T) -> String,
    modifier: Modifier = Modifier,
    glass: Boolean = false,
    foreground: Color = MaterialTheme.colorScheme.onSurface,
    background: Color = MaterialTheme.colorScheme.background,
    onSelect: (T) -> Unit,
) {
    if (values.isEmpty()) return
    val scheme = MaterialTheme.colorScheme
    BoxWithConstraints(
        modifier.fillMaxWidth()
            .gerasPanel(background.copy(alpha = 0.6f), CircleShape)
            .padding(4.dp),
    ) {
        val width = maxWidth / values.size
        val index = values.indexOf(selection)
        val position by animateDpAsState(
            width * index.coerceAtLeast(0),
            spring(dampingRatio = 0.74f, stiffness = 520f),
            label = "segmentPosition",
        )
        val trailing by animateDpAsState(
            width * index.coerceAtLeast(0),
            spring(dampingRatio = .84f, stiffness = 300f),
            label = "segmentTail",
        )
        if (index >= 0) {
            Box(
                Modifier.offset(x = minOf(position, trailing)).width(width + maxOf(position, trailing) - minOf(position, trailing)).height(40.dp)
                    .then(
                        if (glass) Modifier.gerasLensGlass(GerasGlass.LocalBackdrop.current, CircleShape, foreground, tintAlpha = .12f)
                        else Modifier.gerasPanel(foreground.copy(alpha = .17f), CircleShape),
                    ),
            )
        }
        Row(Modifier.fillMaxWidth().selectableGroup()) {
            values.forEach { value ->
                val selected = value == selection
                Box(
                    Modifier.weight(1f).height(40.dp).gerasBounce()
                        .clip(CircleShape)
                        .selectable(selected, role = Role.Tab) { onSelect(value) },
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        label(value),
                        modifier = Modifier.padding(horizontal = 4.dp),
                        fontSize = if (values.size >= 5) 12.sp else 14.sp,
                        fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
                        color = if (selected) foreground else if (glass) foreground.copy(alpha = .72f) else scheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }
    }
}
