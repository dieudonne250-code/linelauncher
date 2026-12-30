package com.example.linelauncher

import androidx.compose.foundation.Image
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.util.VelocityTracker
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

@Composable
fun AppDrawer(
    viewModel: LauncherViewModel,
    modifier: Modifier,
    onDrag: (Float) -> Unit,
    onRelease: (Float) -> Unit,
) {
    val settings = viewModel.settings
    // Catches drags that the grid does not (for example when every app fits on screen).
    val swipeDown = Modifier.pointerInput(Unit) {
        val tracker = VelocityTracker()
        // Summed deltas, because local positions shift while the drawer slides.
        var travelled = 0f
        detectVerticalDragGestures(
            onDragStart = { tracker.resetTracking(); travelled = 0f },
            onDragEnd = { onRelease(tracker.calculateVelocity().y) },
            onDragCancel = { onRelease(0f) },
        ) { change, dy ->
            travelled += dy
            tracker.addPosition(change.uptimeMillis, Offset(0f, travelled))
            onDrag(dy)
        }
    }

    BoxWithConstraints(modifier.then(swipeDown).safeDrawingPadding().padding(horizontal = 8.dp)) {
        val cell = maxWidth / settings.columns
        LazyVerticalGrid(
            columns = GridCells.Fixed(settings.columns),
            contentPadding = PaddingValues(vertical = 24.dp),
            verticalArrangement = Arrangement.spacedBy(20.dp),
        ) {
            items(viewModel.apps, key = { it.key }) { app ->
                AppItem(app.label, viewModel.icons[app.key], cell, settings) { viewModel.launch(app) }
            }
        }
    }
}

/** Icon size for a grid cell; shared with the settings preview so both match. */
fun iconSize(cell: Dp, scale: Float): Dp = minOf(cell * 0.62f * scale, cell - 4.dp)

@Composable
fun AppItem(
    label: String,
    icon: ImageBitmap?,
    cell: Dp,
    settings: LauncherSettings,
    onClick: (() -> Unit)? = null,
) {
    val press = remember { MutableInteractionSource() }
    val click = if (onClick == null) Modifier
    else Modifier.clickable(interactionSource = press, indication = null, onClick = onClick)

    Column(click.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
        LineIcon(icon, iconSize(cell, settings.iconScale), Color(settings.iconColor))
        Text(
            label,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            textAlign = TextAlign.Center,
            style = TextStyle(
                color = Color.White,
                fontSize = if (settings.columns >= 6) 10.sp else 12.sp,
                fontFamily = settings.font.family,
                shadow = WallpaperShadow,
            ),
            modifier = Modifier.padding(start = 2.dp, end = 2.dp, top = 6.dp),
        )
    }
}

@Composable
fun LineIcon(icon: ImageBitmap?, size: Dp, color: Color) {
    Box(Modifier.size(size)) {
        if (icon != null) {
            // A faint offset copy of the strokes themselves, not a tile behind them.
            Image(
                icon, null,
                Modifier.size(size).offset(y = 1.dp).alpha(0.45f),
                colorFilter = ColorFilter.tint(Color.Black),
            )
            Image(icon, null, Modifier.size(size), colorFilter = ColorFilter.tint(color))
        }
    }
}
