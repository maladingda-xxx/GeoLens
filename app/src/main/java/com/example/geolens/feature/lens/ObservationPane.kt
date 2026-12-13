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
    FieldImage(state.previewFile, "观察照片", Modifier.fillMaxWidth().aspectRatio(1.45f))
    Column(Modifier.padding(horizontal = gutter, vertical = 16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Report(result)
        if (result.timelineEligible) Action("地球时光机", onTimeline, mark = Mark.Layers, secondary = true, enabled = !asking)
        else Note("这次观察没有足够的地貌线索。可在「探索」中查看地貌演变示例。")
        Action("保存到图鉴", onSave, mark = Mark.Book, enabled = !asking)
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
