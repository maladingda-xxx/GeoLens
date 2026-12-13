package com.example.geolens.feature.timeline

import androidx.compose.foundation.*
import androidx.compose.animation.core.animate
import androidx.compose.animation.core.spring
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.*
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.geolens.domain.evolution.Evolution
import com.example.geolens.domain.Failure
import com.example.geolens.ui.*
import com.example.geolens.ui.theme.*

@Composable
fun TimelineScreen(viewModel: TimelineViewModel, onBack: () -> Unit, modifier: Modifier = Modifier) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    Page(modifier) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            BackLink(onBack)
            Spacer(Modifier.weight(1f))
            state.evolution?.let { SourceBadge(it.source) }
        }
        state.evolution?.let { TimelineContent(it, state, viewModel) }
        if (state.loading || (state.evolution == null && state.error == null && state.pending == null)) {
            Skeleton("正在整理地貌演变…", Modifier.fillMaxWidth().height(180.dp))
        }
        state.error?.let {
            Notice(it.fieldMessage, true)
            if (it != Failure.INSUFFICIENT_EVIDENCE) Action("重新加载", viewModel::retry, secondary = true)
        }
    }
    state.pending?.let {
        val data = if (it.receiver.isDirectModel) "发送当前照片、分类线索和可用的科学资料。"
            else "发送当前照片、分类线索、资料目录版本和允许引用的资料编号。"
        ConfirmSheet("生成地貌演变", "${it.receiver.recipientDisclosure}\n\n$data 不发送位置、轨迹或其他图鉴记录。",
            "确认并生成", "取消", viewModel::confirmOnline, viewModel::rejectOnline)
    }
}

@Composable
private fun TimelineContent(evolution: Evolution, state: TimelineUiState, vm: TimelineViewModel) {
    val index = state.stageIndex.coerceAtMost(evolution.stages.lastIndex)
    val stage = evolution.stages[index]
    val last = evolution.stages.lastIndex
    val haptic = LocalHapticFeedback.current
    val reduced = LocalReducedMotion.current
    val scope = rememberCoroutineScope()
    var snapping by remember { mutableStateOf<Job?>(null) }
    fun move(position: Float) {
        if (!reduced && nearestStage(position) != vm.state.value.stageIndex)
            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
        vm.moveTo(position)
    }
    fun align(number: Int) {
        snapping?.cancel()
        val target = number.coerceIn(0, last).toFloat()
        if (reduced) vm.moveTo(target)
        else snapping = scope.launch {
            animate(vm.state.value.position, target, animationSpec = spring(1f, 460f)) { value, _ -> move(value) }
        }
    }
    Text("地球时光机", style = type.labelLarge, color = palette.primary)
    Text(evolution.title, style = type.headlineMedium)
    GeologyCanvas(evolution, state.position, Modifier.clip(MaterialTheme.shapes.large))
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(stage.name, Modifier.weight(1f).semantics { liveRegion = LiveRegionMode.Polite }, style = type.titleLarge)
        Note("${index + 1} / ${last + 1}")
    }
    Slider(state.position, {
        snapping?.cancel()
        move(if (reduced) nearestStage(it).toFloat() else it)
    }, onValueChangeFinished = { align(nearestStage(vm.state.value.position)) },
        valueRange = 0f..last.toFloat(),
        modifier = Modifier.fillMaxWidth().semantics { contentDescription = "地质阶段" })
    FlowRow(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween,
        itemVerticalAlignment = Alignment.CenterVertically) {
        TextButton({ align(index - 1) }, enabled = index > 0) { Text("上一阶段") }
        evolution.stages.forEachIndexed { i, item ->
            Box(Modifier.size(48.dp).clip(CircleShape).clickable(role = Role.Button) { align(i) }
                .semantics { selected = index == i; contentDescription = item.name },
                contentAlignment = Alignment.Center) {
                Box(Modifier.size(if (index == i) 12.dp else 8.dp)
                    .background(if (index == i) palette.primary else palette.outlineVariant, CircleShape))
            }
        }
        TextButton({ align(index + 1) }, enabled = index < last) { Text("下一阶段") }
    }
    Note(stage.age?.let { "推测年代范围  ${it.olderMa}–${it.youngerMa} Ma" } ?: "年代不确定")
    Note("剖面为示意图，未实地测绘。各阶段可能重叠，间距不代表实际时长。")
    if (stage.facts.isNotEmpty()) {
        HorizontalDivider()
        Heading("科学事实")
        stage.facts.forEach { fact ->
            Text(fact.statement)
            SelectionContainer { Note("${fact.sourceTitle}\n${fact.reference}\n资料版本 ${fact.catalogVersion}") }
        }
    }
    stage.reconstruction?.let {
        HorizontalDivider()
        Kicker("推测性复原")
        Text(it)
    }
}
