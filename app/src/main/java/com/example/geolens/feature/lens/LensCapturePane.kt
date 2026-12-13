package com.example.geolens.feature.lens

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.*
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.example.geolens.ui.*
import com.example.geolens.ui.theme.*

@Composable
fun LensCapturePane(
    state: LensUiState, frameHeight: Dp, mock: Boolean, capturing: Boolean,
    cameraPreview: @Composable BoxScope.() -> Unit, onShutter: () -> Unit, onImport: () -> Unit,
    onSample: () -> Unit, onConfirm: () -> Unit, onRechoose: () -> Unit, onCancel: () -> Unit,
) {
    val reading = state.phase == LensPhase.IMPORTING
    val analyzing = state.phase == LensPhase.ANALYZING
    Box(Modifier.fillMaxWidth().heightIn(min = frameHeight).background(ViewfinderInk),
        contentAlignment = Alignment.Center) {
        if (state.session == null) cameraPreview()
        else FieldImage(state.previewFile, "本次观察的照片", Modifier.matchParentSize(), scale = ContentScale.Fit)
        Canvas(Modifier.matchParentSize()) {
            val pad = 18.dp.toPx()
            for (x in listOf(pad, size.width - pad)) for (y in listOf(pad, size.height - pad)) {
                val length = 24.dp.toPx()
                drawLine(PaleAmber, Offset(x,y), Offset(x + if (x == pad) length else -length,y), 2.dp.toPx())
                drawLine(PaleAmber, Offset(x,y), Offset(x,y + if (y == pad) length else -length), 2.dp.toPx())
            }
        }
        if (analyzing || reading || capturing) {
            Box(Modifier.matchParentSize().background(Night.copy(alpha = .65f)))
            Text(when {
                reading -> "正在读取照片…"
                capturing -> "正在拍摄…"
                else -> "正在梳理观察线索…"
            }, Modifier.semantics { liveRegion = LiveRegionMode.Polite }, color = Paper, style = type.titleLarge)
            if (!LocalReducedMotion.current) LinearProgressIndicator(Modifier.fillMaxWidth().align(Alignment.BottomCenter),
                color = PaleAmber, trackColor = Forest)
        }
    }
    Column(Modifier.padding(horizontal = gutter, vertical = 16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        when {
            analyzing || reading -> Action("取消", onCancel, secondary = true)
            state.session == null -> {
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceEvenly) {
                    if (!capturing) Link("相册", onImport, Mark.Gallery)
                    Box(Modifier.size(72.dp).clip(CircleShape).border(2.dp, palette.primary, CircleShape)
                        .clickable(enabled = !capturing, role = Role.Button, onClickLabel = "拍照", onClick = onShutter)
                        .semantics { contentDescription = "拍照" }.padding(6.dp).background(palette.primary, CircleShape),
                        contentAlignment = Alignment.Center) { Glyph(Mark.Camera, 28.dp, palette.onPrimary) }
                    if (!capturing) Link("样例", onSample, Mark.Book)
                }
                Note(if (mock) "取景不会上传。当前为本地演示，只展示固定讲解。" else "取景不会上传。分析前由你确认照片和接收方。")
            }
            else -> {
                Text(state.fixtureTitle ?: "确认这张照片", style = type.titleLarge)
                Note(if (mock) "只展示固定科普内容，不会联网或识别你的照片。"
                    else "仅发送去除原始信息的照片副本，下一步确认接收方。")
                Action(if (mock) "查看演示" else "开始识别", onConfirm, mark = Mark.Focus)
                Action("重选照片", onRechoose, secondary = true)
            }
        }
    }
}
