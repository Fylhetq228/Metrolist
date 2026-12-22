package com.metrolist.music.geras.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.SheetValue
import androidx.compose.material3.rememberBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import com.kyant.backdrop.backdrops.layerBackdrop
import com.kyant.backdrop.backdrops.rememberLayerBackdrop

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun GerasGlassSheet(
    onDismiss: () -> Unit,
    base: Color = MaterialTheme.colorScheme.surfaceContainer,
    ink: Color = MaterialTheme.colorScheme.onSurface,
    accent: Color = MaterialTheme.colorScheme.primary,
    content: @Composable ColumnScope.() -> Unit,
) {
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberBottomSheetState(
            initialValue = SheetValue.Hidden,
            enabledValues = setOf(SheetValue.Hidden, SheetValue.Expanded),
        ),
        containerColor = Color.Transparent,
        contentColor = ink,
        scrimColor = Color.Black.copy(alpha = .38f),
        dragHandle = null,
    ) {
        GerasSheetSurface(base, ink, accent, content)
    }
}

@Composable
internal fun GerasSheetSurface(
    base: Color,
    ink: Color,
    accent: Color,
    content: @Composable ColumnScope.() -> Unit,
) {
    // A modal lives in its own window. Never sample the activity's graphics layer from here.
    val source = rememberLayerBackdrop()
    val shape = RoundedCornerShape(32.dp)
    Box(Modifier.fillMaxWidth().padding(horizontal = 10.dp).padding(bottom = 10.dp)) {
        Box(
            Modifier.matchParentSize().layerBackdrop(source)
                .gerasPanel(base.copy(alpha = .98f), shape)
                .drawWithCache {
                    val glow = Brush.radialGradient(
                        listOf(accent.copy(alpha = .17f), Color.Transparent),
                        Offset(size.width * .15f, 0f), size.width.coerceAtLeast(1f) * .86f,
                    )
                    onDrawBehind { drawRect(glow) }
                },
        )
        CompositionLocalProvider(GerasGlass.LocalBackdrop provides source) {
            Column(Modifier.fillMaxWidth().padding(bottom = 12.dp)) {
                Spacer(
                    Modifier.align(Alignment.CenterHorizontally).padding(vertical = 10.dp)
                        .size(36.dp, 4.dp).background(ink.copy(alpha = .3f), CircleShape),
                )
                content()
            }
        }
    }
}
