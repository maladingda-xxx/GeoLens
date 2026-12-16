package com.example.geolens.feature.lens

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.*
import androidx.compose.ui.unit.dp
import com.example.geolens.domain.observation.*
import com.example.geolens.domain.Source
import com.example.geolens.ui.*
import com.example.geolens.ui.theme.*

@Composable
fun ObservationPane(
    state: LensUiState, onQuestion: (String) -> Unit, onAsk: () -> Unit,
    onCancel: () -> Unit, onTimeline: () -> Unit, onSave: () -> Unit,
) {
    val session = state.session ?: return
    val result = session.analysis ?: return
    val asking = state.phase == LensPhase.ASKING
    Column(Modifier.padding(bottom = 16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        var preview by remember(session.id) { mutableStateOf(false) }
        if (preview) PosterPreview(result, state.previewFile) { preview = false }
        Report(result) {
            if (result.timelineEligible) {
                Action("地球时光机", onTimeline, mark = Mark.Layers, enabled = !asking)
            }
            val large = androidx.compose.ui.platform.LocalDensity.current.fontScale > 1.2f
            FlowRow(Modifier.fillMaxWidth(), maxItemsInEachRow = if (large) 1 else 2,
                horizontalArrangement = Arrangement.spacedBy(10.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Action("保存到图鉴", onSave, Modifier.weight(1f), mark = Mark.Book, enabled = !asking,
                    secondary = result.timelineEligible, expand = false)
                Action("分享发现", { preview = true }, Modifier.weight(1f), mark = Mark.Share, secondary = true, expand = false)
            }
        }
        if (result.source == Source.LOCAL) {
            Note("本机识别不上传照片。需要自由追问时，可在设置中启用在线服务后重新观察。")
            return@Column
        }
        HorizontalDivider(Modifier.padding(top = 12.dp))
        Heading("继续观察")
        Note(if (result.source == Source.MOCK) "演示问答只在本机进行。" else "提问围绕当前照片，每次发送前都会请你确认。")
        Questions(session.turns)
        OutlinedTextField(state.question, onQuestion, Modifier.fillMaxWidth(), minLines = 2, maxLines = 4,
            label = { Text("还想了解什么？") }, placeholder = { Text("还应该补拍哪些细节？") },
            supportingText = { Text("${state.question.length}/500") }, enabled = !asking)
        if (asking) {
            Skeleton("正在整理回答…")
            Action("取消提问", onCancel, secondary = true)
        } else {
            if (state.error != null) Notice(state.error.fieldMessage, true)
            Action("提问", onAsk, enabled = state.question.isNotBlank())
        }
    }
}
