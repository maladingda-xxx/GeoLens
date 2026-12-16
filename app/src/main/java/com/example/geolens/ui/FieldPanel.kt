package com.example.geolens.ui

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.spring
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Surface
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.*
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.example.geolens.ui.theme.LocalReducedMotion
import kotlin.math.abs
import kotlin.math.roundToInt

/** A bounded viewport keeps the last row reachable at every stop, even with a keyboard. */
@Composable
fun BoxScope.FieldPanel(
    peek: Dp, middle: Dp, expanded: Dp, dock: Dp = 0.dp,
    initial: Int = 1, backdrop: (@Composable (Modifier) -> Unit)? = null,
    resetKey: Any? = Unit,
    content: @Composable ColumnScope.() -> Unit,
) {
    val density = LocalDensity.current
    val reduced = LocalReducedMotion.current
    val stops = with(density) {
        val top = expanded.coerceAtLeast(64.dp).toPx()
        val bottom = peek.toPx().coerceAtMost(top)
        listOf(bottom, middle.toPx().coerceIn(bottom, top), top)
    }
    var index by remember(initial, resetKey) { mutableIntStateOf(initial) }
    val height = remember(stops) { Animatable(if (reduced) stops[index] else stops[0]) }
    var dragging by remember(stops) { mutableStateOf(false) }
    var drawn by remember(stops) { mutableFloatStateOf(height.value) }
    LaunchedEffect(index, dragging, height, reduced) {
        if (dragging) return@LaunchedEffect
        height.snapTo(drawn)
        if (reduced) height.snapTo(stops[index])
        else height.animateTo(stops[index], spring(.9f, 460f))
    }
    backdrop?.invoke(Modifier.fillMaxWidth().layout { measurable, constraints ->
        val panel = (if (dragging) drawn else height.value) + dock.toPx()
        val px = (constraints.maxHeight - panel + 24.dp.toPx()).roundToInt().coerceIn(0, constraints.maxHeight)
        val child = measurable.measure(constraints.copy(minHeight = px, maxHeight = px))
        layout(child.width, child.height) { child.place(0, 0) }
    })
    Surface(Modifier.align(Alignment.BottomCenter).fillMaxWidth().layout { measurable, constraints ->
        val px = ((if (dragging) drawn else height.value) + dock.toPx()).roundToInt().coerceIn(0, constraints.maxHeight)
        val child = measurable.measure(constraints.copy(minHeight = px, maxHeight = px))
        layout(child.width, child.height) { child.place(0, 0) }
    }, shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp),
        color = palette.surface.copy(alpha = .97f), shadowElevation = 9.dp) {
        Column(Modifier.padding(bottom = dock)) {
            Box(Modifier.fillMaxWidth().height(44.dp)
                .draggable(rememberDraggableState { delta ->
                    drawn = (drawn - delta).coerceIn(stops.first(), stops.last())
                }, Orientation.Vertical, onDragStarted = {
                    drawn = height.value
                    dragging = true
                }, onDragStopped = { velocity ->
                    val destination = drawn - velocity * .14f
                    index = stops.indices.minBy { abs(stops[it] - destination) }
                    dragging = false
                }).clickable(role = Role.Button) {
                    drawn = height.value
                    index = when (index) { 2 -> 0; 0 -> 1; else -> 2 }
                }
                .semantics { contentDescription = if (index == 2) "收起面板" else "展开面板" },
                contentAlignment = Alignment.Center) {
                Box(Modifier.size(38.dp, 5.dp).background(palette.onSurfaceVariant.copy(.38f), CircleShape))
            }
            val scroll = key(resetKey) { rememberScrollState() }
            Column(Modifier.fillMaxWidth().verticalScroll(scroll)
                .padding(horizontal = gutter).padding(bottom = 24.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp), content = content)
        }
    }
}
