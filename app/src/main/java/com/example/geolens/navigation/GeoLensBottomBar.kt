package com.example.geolens.navigation

import androidx.compose.animation.core.*
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.layer.GraphicsLayer
import androidx.compose.ui.graphics.layer.drawLayer
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.dropShadow
import androidx.compose.ui.graphics.shadow.Shadow
import androidx.compose.ui.unit.DpOffset
import androidx.compose.ui.unit.Dp
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.ui.draw.clip
import androidx.compose.ui.unit.sp
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.*
import androidx.compose.ui.unit.dp
import com.example.geolens.feature.map.RecordingPhase
import com.example.geolens.ui.*
import com.example.geolens.ui.theme.*

private val Tab.mark get() = when (this) {
    Tab.EXPLORE -> Mark.Explore
    Tab.MAP -> Mark.Map
    Tab.LENS -> Mark.Camera
    Tab.MUSEUM -> Mark.Book
    Tab.PROFILE -> Mark.User
}

@Composable
fun GeoLensBottomBar(selected: Tab, phase: RecordingPhase, backdrop: GraphicsLayer?,
    onSelect: (Tab) -> Unit, onStopRecording: () -> Unit) {
    BoxWithConstraints(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
        val scale = (maxWidth / 390.dp).coerceIn(1f, 1.4f)
        val lift = 10.dp * scale
        val safe = WindowInsets.safeDrawing.only(WindowInsetsSides.Horizontal)
        Column(Modifier.widthIn(max = 680.dp).navigationBarsPadding().windowInsetsPadding(safe)
            .padding(horizontal = 12.dp * scale, vertical = lift)) {
            if (phase != RecordingPhase.IDLE) {
                Row(Modifier.fillMaxWidth().background(palette.tertiaryContainer, MaterialTheme.shapes.medium).padding(horizontal = 16.dp),
                    verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(if (phase == RecordingPhase.PAUSED) "路线已暂停" else "正在记录路线 · 仅限前台",
                        Modifier.weight(1f), color = palette.onTertiaryContainer, style = type.labelLarge)
                    Link("查看", { onSelect(Tab.MAP) }, tint = palette.onTertiaryContainer)
                    Link("停止", onStopRecording, tint = palette.onTertiaryContainer)
                }
            }
            Dock(selected, scale, lift, backdrop, onSelect)
        }
    }
}

@Composable
private fun Dock(selected: Tab, scale: Float, lift: Dp, backdrop: GraphicsLayer?, onSelect: (Tab) -> Unit) {
    val reduced = LocalReducedMotion.current
    val selection by animateFloatAsState(selected.ordinal.toFloat(),
        if (reduced) snap() else spring(.83f, 580f), label = "栏目位置")
    val dark = palette.surface == Night
    val glass = if (dark) Color(0xFF222327) else Paper
    val wash = if (backdrop == null) .96f else if (dark) .82f else .77f
    val shape = RoundedCornerShape(42)
    val insets = WindowInsets.navigationBars.asPaddingValues()
    val rim = Brush.verticalGradient(listOf(Paper.copy(if (dark) .26f else .95f),
        Paper.copy(if (dark) .06f else .35f), Paper.copy(if (dark) .15f else .9f)))
    Box(Modifier.fillMaxWidth()
        .dropShadow(CircleShape, Shadow(16.dp, Color.Black.copy(if (dark) .34f else .16f), offset = DpOffset(0.dp, 5.dp)))
        .clip(CircleShape).border(1.dp, rim, CircleShape)) {
        if (backdrop != null) {
            // Bound the render effect to the capsule, leaving icons and labels sharp.
            Box(Modifier.matchParentSize().blur(18.dp).drawBehind {
                val x = (size.width - backdrop.size.width) / 2f
                val y = size.height - backdrop.size.height + (lift + insets.calculateBottomPadding()).toPx()
                translate(x, y) { drawLayer(backdrop) }
            })
        }
        Box(Modifier.matchParentSize().background(Brush.verticalGradient(listOf(
            glass.copy(wash), glass.copy((wash + .09f).coerceAtMost(1f)),
            palette.surfaceContainer.copy(wash)))))
        Box(Modifier.padding(horizontal = 7.dp * scale, vertical = 4.dp * scale)) {
            Box(Modifier.matchParentSize()) {
                Box(Modifier.fillMaxWidth(1f / Tab.entries.size).fillMaxHeight()
                    .graphicsLayer { translationX = size.width * selection }
                    .padding(horizontal = 3.dp * scale)
                    .background(if (dark) Color(0xFF344B43) else Color(0xDCDEF0E9), shape)
                    .border(1.dp, rim, shape))
            }
            Row(Modifier.fillMaxWidth().selectableGroup(), verticalAlignment = Alignment.CenterVertically) {
                Tab.entries.forEach { tab ->
                    val chosen = tab == selected
                    val tint = if (chosen) palette.primary else palette.onSurface
                    val touch = remember { MutableInteractionSource() }
                    val pressed by touch.collectIsPressedAsState()
                    val zoom by animateFloatAsState(if (!reduced && pressed) .89f else 1f,
                        if (reduced) snap() else spring(.68f, 880f), label = "轻按栏目")
                    Column(Modifier.weight(1f).clip(shape)
                        .selectable(chosen, touch, null, role = Role.Tab) { onSelect(tab) }
                        .heightIn(min = 50.dp * scale)
                        .graphicsLayer { scaleX = zoom; scaleY = zoom; alpha = if (pressed) .72f else 1f },
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(1.dp * scale, Alignment.CenterVertically)) {
                        Glyph(tab.mark, 23.dp * scale, tint, filled = chosen && tab == Tab.EXPLORE)
                        Text(tab.label, color = tint, style = type.labelSmall, fontSize = 11.sp * scale,
                            lineHeight = 16.sp * scale)
                    }
                }
            }
        }
    }
}
