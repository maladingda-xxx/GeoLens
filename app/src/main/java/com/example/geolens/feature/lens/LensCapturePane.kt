package com.example.geolens.feature.lens

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.animation.core.*
import com.example.geolens.domain.Source
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.*
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.example.geolens.ui.*
import com.example.geolens.ui.theme.*

@Composable
fun BoxScope.LensCapturePane(
    state: LensUiState, frameHeight: Dp, source: Source, capturing: Boolean,
    onClose: (() -> Unit)?, mission: Boolean, status: @Composable () -> Unit,
    cameraPreview: @Composable BoxScope.() -> Unit, onShutter: () -> Unit, onImport: () -> Unit,
    onSample: () -> Unit, onConfirm: () -> Unit, onLocal: () -> Unit, onRechoose: () -> Unit, onCancel: () -> Unit,
) {
    val reading = state.phase == LensPhase.IMPORTING
    val analyzing = state.phase == LensPhase.ANALYZING
    val busy = analyzing || reading || capturing
    val glass = Color.Black.copy(.58f)
    if (state.session == null) cameraPreview()
    else if (busy) FieldImage(state.previewFile, "本次观察的照片", Modifier.matchParentSize(), scale = ContentScale.Fit)
    Box(Modifier.matchParentSize().background(Brush.verticalGradient(
        0f to Color.Black.copy(.58f), .26f to Color.Transparent, .65f to Color.Transparent, 1f to Color.Black.copy(.88f))))
    val bottom = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
    if (busy) {
        Column(Modifier.align(Alignment.BottomCenter).fillMaxWidth().background(glass)
            .padding(horizontal = gutter, vertical = 24.dp).navigationBarsPadding(),
            verticalArrangement = Arrangement.spacedBy(16.dp)) {
            Text(when {
                reading -> "正在读取照片…"
                capturing -> "正在拍摄…"
                else -> "正在梳理观察线索…"
            }, Modifier.semantics { liveRegion = LiveRegionMode.Polite }, color = Paper, style = type.titleLarge)
            if (!LocalReducedMotion.current) LinearProgressIndicator(Modifier.fillMaxWidth(), color = Paper)
            if (!capturing) Action("取消", onCancel, color = Paper, ink = Night)
        }
    } else if (state.session == null) {
        Column(Modifier.align(Alignment.BottomCenter).fillMaxWidth().navigationBarsPadding()
            .heightIn(max = (frameHeight * .46f).coerceAtLeast(154.dp)).verticalScroll(rememberScrollState())
            .padding(horizontal = gutter).padding(bottom = 20.dp), horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(14.dp)) {
            if (state.message != null || state.error != null) {
                Surface(shape = MaterialTheme.shapes.medium) { Column(Modifier.padding(10.dp)) { status() } }
            }
            Note(if (source == Source.LOCAL) "对准画面中央 · 本机识别，照片不上传" else "取景不会上传，发送前由你确认", color = Paper)
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween) {
                IconButton(onImport, Modifier.size(60.dp).background(glass, CircleShape)) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Glyph(Mark.Gallery, 22.dp, Paper)
                        Text("相册", style = type.labelSmall, color = Paper)
                    }
                }
                val touch = remember { MutableInteractionSource() }
                val pressed by touch.collectIsPressedAsState()
                val factor by animateFloatAsState(if (pressed && !LocalReducedMotion.current) .86f else 1f,
                    spring(.72f, 850f), label = "快门")
                Box(Modifier.size(80.dp).border(3.dp, Paper, CircleShape)
                    .clickable(touch, null, role = Role.Button, onClick = onShutter)
                    .semantics { contentDescription = "拍照" }.padding(7.dp)
                    .graphicsLayer { scaleX = factor; scaleY = factor }.background(Paper, CircleShape))
                if (com.example.geolens.BuildConfig.LAB) IconButton(onSample, Modifier.size(60.dp).background(glass, CircleShape)) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Glyph(Mark.Book, 22.dp, Paper)
                        Text("样例", style = type.labelSmall, color = Paper)
                    }
                } else Spacer(Modifier.size(60.dp))
            }
        }
    } else {
        FieldPanel(86.dp, 276.dp, frameHeight - bottom - 76.dp, bottom, backdrop = { frame ->
            FieldImage(state.previewFile, "本次观察的照片", frame.padding(bottom = 24.dp), scale = ContentScale.Fit, markCrop = source == Source.LOCAL)
        }) {
            Text(state.fixtureTitle ?: "确认这张照片", style = type.titleLarge)
            status()
            Note(when (source) {
                Source.MOCK -> "这是内置样例，只展示固定科普内容。"
                Source.LOCAL -> "本机 AI 将分析方框内的景物。无需联网，照片留在手机里。"
                Source.ONLINE -> "仅发送去除原始信息的照片副本，下一步确认接收方。"
            })
            Action(if (source == Source.MOCK) "查看演示" else "开始识别", onConfirm, mark = Mark.Focus)
            if (source == Source.ONLINE) Link("改用本机识别，不上传", onLocal, Mark.Shield)
            Action("重选照片", onRechoose, secondary = true)
        }
    }
    Row(Modifier.fillMaxWidth().statusBarsPadding().padding(horizontal = 14.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically) {
        if (onClose != null) IconButton(onClose, Modifier.background(glass, CircleShape)
            .semantics { contentDescription = "关闭镜头" }) { Glyph(Mark.Down, tint = Color.White) }
        Spacer(Modifier.weight(1f))
        if (mission) Text("任务镜头", color = Paper, style = type.labelLarge, modifier = Modifier.padding(end = 6.dp))
        Text(source.fieldLabel,
            Modifier.background(glass, CircleShape).padding(horizontal = 16.dp, vertical = 8.dp),
            style = type.labelLarge, color = Paper)
        Spacer(Modifier.weight(1f))
        if (!mission) Spacer(Modifier.width(48.dp))
    }
}
