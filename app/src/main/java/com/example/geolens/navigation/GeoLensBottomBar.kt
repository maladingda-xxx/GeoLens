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
import androidx.compose.ui.graphics.Color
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
fun GeoLensBottomBar(selected: Tab, phase: RecordingPhase, onSelect: (Tab) -> Unit, onStopRecording: () -> Unit) {
    Surface(color = palette.surface) {
        Column(Modifier.navigationBarsPadding().windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Horizontal))) {
            HorizontalDivider()
            if (phase != RecordingPhase.IDLE) {
                Row(Modifier.fillMaxWidth().background(palette.tertiaryContainer).padding(horizontal = 16.dp),
                    verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(if (phase == RecordingPhase.PAUSED) "路线已暂停" else "正在记录路线 · 仅限前台",
                        Modifier.weight(1f), color = palette.onTertiaryContainer, style = type.labelLarge)
                    Link("查看", { onSelect(Tab.MAP) }, tint = palette.onTertiaryContainer)
                    Link("停止", onStopRecording, tint = palette.onTertiaryContainer)
                }
            }
            Row(Modifier.fillMaxWidth().selectableGroup().padding(horizontal = 4.dp),
                verticalAlignment = Alignment.CenterVertically) {
                Tab.entries.forEach { tab ->
                    val chosen = tab == selected
                    val width by animateDpAsState(if (chosen) 22.dp else 0.dp,
                        if (LocalReducedMotion.current) snap() else tween(180), label = "当前栏目")
                    val tint = if (chosen) palette.primary else palette.onSurfaceVariant
                    Column(Modifier.weight(1f).selectable(chosen, role = Role.Tab) { onSelect(tab) }
                        .heightIn(min = 72.dp).padding(bottom = 6.dp),
                        horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(3.dp)) {
                        Box(Modifier.size(width, 3.dp).background(Clay, CircleShape))
                        Box(Modifier.size(36.dp).background(if (tab == Tab.LENS) palette.primary else Color.Transparent,
                            MaterialTheme.shapes.medium), contentAlignment = Alignment.Center) {
                            Glyph(tab.mark, 23.dp, if (tab == Tab.LENS) palette.onPrimary else tint)
                        }
                        Text(tab.label, color = tint, style = type.labelSmall)
                    }
                }
            }
        }
    }
}
