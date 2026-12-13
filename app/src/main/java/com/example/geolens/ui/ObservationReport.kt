package com.example.geolens.ui

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.*
import androidx.compose.ui.unit.dp
import com.example.geolens.domain.observation.Analysis
import com.example.geolens.domain.observation.QuestionTurn
import com.example.geolens.domain.Source
import com.example.geolens.ui.theme.*

@Composable
fun Report(result: Analysis) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        Kicker(result.category.label)
        SourceBadge(result.source)
    }
    Title(result.title)
    if (result.source == Source.MOCK) {
        Notice("这是固定的科普示例，未对你的照片进行鉴定。")
    }
    Note("仅作观察参考，请勿据此食用、采样或判断户外安全。")
    HorizontalDivider()
    Heading("可见线索")
    result.clues.forEach { clue ->
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Box(Modifier.padding(top = 10.dp).size(5.dp).background(Clay, CircleShape))
            Text(clue)
        }
    }
    Heading("可能的解释")
    if (result.candidates.isEmpty()) Note("线索还不够，暂时无法判断。")
    result.candidates.forEach {
        Text(it.label, style = type.titleMedium, color = palette.primary)
        Text(it.reason)
    }
    Kicker("尚待确认")
    Text(result.uncertainty)
    Column(Modifier.fillMaxWidth().background(palette.surfaceContainer, MaterialTheme.shapes.medium).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text("下一步观察", style = type.titleMedium, color = palette.primary)
        Text(result.nextObservation)
    }
}

@Composable
fun Questions(turns: List<QuestionTurn>) {
    turns.forEach { turn ->
        HorizontalDivider()
        Text(turn.question, style = type.titleMedium, color = palette.primary)
        Text(turn.answer)
        Note("仍需留意  ${turn.uncertainty}")
        SourceBadge(turn.source)
    }
}
