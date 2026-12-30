package com.example.linelauncher

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.input.pointer.AwaitPointerEventScope
import androidx.compose.ui.input.pointer.PointerInputChange
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChange
import androidx.compose.ui.input.pointer.util.VelocityTracker
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.unit.Velocity
import kotlin.math.abs
import kotlinx.coroutines.launch

private const val FLING = 900f

@Composable
fun LauncherScreen(viewModel: LauncherViewModel, homePresses: Int) {
    val scope = rememberCoroutineScope()
    val haptics = LocalHapticFeedback.current
    val progress = remember { Animatable(0f) } // 0 = home, 1 = drawer
    var height by remember { mutableStateOf(1f) }
    var settingsOpen by rememberSaveable { mutableStateOf(false) }
    val drawerVisible by remember { derivedStateOf { progress.value > 0.001f } }

    fun drag(dy: Float) {
        // Read inside the coroutine so quick successive events accumulate.
        scope.launch { progress.snapTo((progress.value - dy / height).coerceIn(0f, 1f)) }
    }

    fun settle(velocityY: Float) {
        scope.launch {
            val open = when {
                velocityY < -FLING -> true
                velocityY > FLING -> false
                else -> progress.value > 0.35f
            }
            progress.animateTo(if (open) 1f else 0f, spring(stiffness = Spring.StiffnessMediumLow))
        }
    }

    LaunchedEffect(homePresses) {
        if (homePresses > 0) {
            settingsOpen = false
            progress.animateTo(0f)
        }
    }

    // A launcher must swallow Back on the home screen.
    BackHandler {
        if (settingsOpen) settingsOpen = false else scope.launch { progress.animateTo(0f) }
    }

    // Swiping down past the top of the grid pulls the drawer closed.
    val closeOnOverscroll = remember {
        object : NestedScrollConnection {
            override fun onPreScroll(available: Offset, source: NestedScrollSource): Offset {
                if (source != NestedScrollSource.UserInput || progress.value >= 1f) return Offset.Zero
                drag(available.y)
                return Offset(0f, available.y)
            }

            override fun onPostScroll(consumed: Offset, available: Offset, source: NestedScrollSource): Offset {
                if (source != NestedScrollSource.UserInput || available.y <= 0f) return Offset.Zero
                drag(available.y)
                return Offset(0f, available.y)
            }

            override suspend fun onPreFling(available: Velocity): Velocity {
                if (progress.value >= 1f) return Velocity.Zero
                settle(available.y)
                return available
            }
        }
    }

    Box(Modifier.fillMaxSize()) {
        Box(
            Modifier
                .fillMaxSize()
                .onSizeChanged { height = it.height.coerceAtLeast(1).toFloat() }
                .graphicsLayer {
                    alpha = (1f - progress.value * 2f).coerceIn(0f, 1f)
                }
                .pointerInput(Unit) {
                    awaitEachGesture {
                        homeGesture(
                            onDrag = ::drag,
                            onRelease = ::settle,
                            onSettings = {
                                haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                                settingsOpen = true
                            },
                        )
                    }
                },
        ) {
            HomeClock()
        }

        if (drawerVisible) {
            AppDrawer(
                viewModel = viewModel,
                modifier = Modifier
                    .fillMaxSize()
                    .graphicsLayer {
                        translationY = (1f - progress.value) * size.height * 0.6f
                        alpha = progress.value
                    }
                    .nestedScroll(closeOnOverscroll),
                onDrag = ::drag,
                onRelease = ::settle,
            )
        }

        AnimatedVisibility(settingsOpen, enter = fadeIn(), exit = fadeOut()) {
            SettingsScreen(viewModel, onClose = { settingsOpen = false })
        }
    }
}

/** One recogniser for swipe up, long press and pinch in, so they never fire together. */
private suspend fun AwaitPointerEventScope.homeGesture(
    onDrag: (Float) -> Unit,
    onRelease: (Float) -> Unit,
    onSettings: () -> Unit,
) {
    val down = awaitFirstDown(requireUnconsumed = false)
    val tracker = VelocityTracker()
    tracker.addPosition(down.uptimeMillis, down.position)

    // Wait to learn what this is. A timeout with a still finger is a long press.
    var pressed: List<PointerInputChange> = listOf(down)
    val decided = withTimeoutOrNull(viewConfiguration.longPressTimeoutMillis) {
        while (true) {
            val event = awaitPointerEvent()
            pressed = event.changes.filter { it.pressed }
            if (pressed.isEmpty() || pressed.size > 1) break
            val change = pressed.first()
            tracker.addPosition(change.uptimeMillis, change.position)
            if ((change.position - down.position).getDistance() > viewConfiguration.touchSlop) break
        }
        true
    }

    if (decided == null) {
        onSettings()
        consumeUntilUp()
        return
    }
    if (pressed.isEmpty()) return

    if (pressed.size > 1) {
        val start = span(pressed)
        while (true) {
            val fingers = awaitPointerEvent().changes.filter { it.pressed }
            if (fingers.size < 2) break
            if (span(fingers) < start * 0.75f) {
                onSettings()
                break
            }
        }
        consumeUntilUp()
        return
    }

    val first = pressed.first()
    val delta = first.position - down.position
    if (delta.y >= 0 || abs(delta.x) > abs(delta.y)) return
    onDrag(delta.y)
    while (true) {
        val change = awaitPointerEvent().changes.firstOrNull { it.id == first.id } ?: break
        tracker.addPosition(change.uptimeMillis, change.position)
        if (!change.pressed) break
        onDrag(change.positionChange().y)
        change.consume()
    }
    onRelease(tracker.calculateVelocity().y)
}

private fun span(fingers: List<PointerInputChange>) =
    (fingers[0].position - fingers[1].position).getDistance()

private suspend fun AwaitPointerEventScope.consumeUntilUp() {
    do {
        val event = awaitPointerEvent()
        event.changes.forEach { it.consume() }
    } while (event.changes.any { it.pressed })
}
