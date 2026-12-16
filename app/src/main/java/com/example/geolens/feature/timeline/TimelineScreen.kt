package com.example.geolens.feature.timeline

import androidx.compose.foundation.*
import androidx.compose.foundation.gestures.*
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.tween
import androidx.lifecycle.compose.LifecycleResumeEffect
import com.example.geolens.domain.Source
import java.io.File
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
fun TimelineScreen(viewModel: TimelineViewModel, onBack: () -> Unit, modifier: Modifier = Modifier, photo: File? = null) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    Page(modifier.navigationBarsPadding()) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            BackLink(onBack)
            Text("地球时光机", Modifier.weight(1f).padding(horizontal = 8.dp), style = type.titleMedium)
            state.evolution?.let { SourceBadge(it.source) }
        }
        state.evolution?.let { TimelineContent(it, state, viewModel, photo) }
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
private fun TimelineContent(evolution: Evolution, state: TimelineUiState, vm: TimelineViewModel, photo: File?) {
    val index = state.stageIndex.coerceAtMost(evolution.stages.lastIndex)
    val stage = evolution.stages[index]
    val last = evolution.stages.lastIndex
    val haptic = LocalHapticFeedback.current
    val reduced = LocalReducedMotion.current
    val scope = rememberCoroutineScope()
    var snapping by remember { mutableStateOf<Job?>(null) }
    var playing by remember { mutableStateOf(false) }
    var compare by remember { mutableStateOf(false) }
    fun stop() {
        snapping?.cancel()
        playing = false
    }
    LifecycleResumeEffect(reduced) {
        onPauseOrDispose { stop() }
    }
    fun play() {
        stop()
        if (state.position >= last) vm.moveTo(0f)
        playing = true
        snapping = scope.launch {
            val start = vm.state.value.position
            if (reduced) {
                for (step in start.toInt()+1..last) {
                    kotlinx.coroutines.delay(2400)
                    vm.moveTo(step.toFloat())
                }
            } else animate(start, last.toFloat(), animationSpec = tween(
                ((last-start)*2800).toInt().coerceAtLeast(1), easing = LinearEasing
            )) { value, _ -> vm.moveTo(value) }
            playing = false
        }
    }
    fun move(position: Float) {
        if (!reduced && nearestStage(position) != vm.state.value.stageIndex)
            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
        vm.moveTo(position)
    }
    fun align(number: Int) {
        stop()
        val target = number.coerceIn(0, last).toFloat()
        if (reduced) vm.moveTo(target)
        else snapping = scope.launch {
            animate(vm.state.value.position, target, animationSpec = spring(1f, 460f)) { value, _ -> move(value) }
        }
    }
    Text(evolution.title, style = type.headlineMedium)
    val local = evolution.source == Source.LOCAL
    SectionViewer(evolution, state.position, photo, compare)
    FlowRow(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
        Link(if (playing) "暂停" else if (state.position >= last) "重新播放" else "播放演变",
            { if (playing) stop() else play() }, if (playing) Mark.Pause else Mark.Play)
        if (photo != null || evolution.source == Source.MOCK) {
            Link(if (compare) "关闭对照" else "照片对照", { compare = !compare }, Mark.Compare)
        }
    }
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(stage.name, Modifier.weight(1f).semantics { liveRegion = LiveRegionMode.Polite }, style = type.titleLarge)
        Note("${index + 1} / ${last + 1}")
    }
    Slider(state.position, {
        stop()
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
    Note(if (local) "结合照片线索的科普示意，未复原拍摄地历史。阶段间距不代表实际时长。"
        else "剖面为演变示意，未实地测绘。各阶段可能重叠，间距不代表实际时长。")
    MovieExport(evolution, ::stop)
    if (stage.facts.isNotEmpty()) {
        HorizontalDivider()
        Heading("科学事实")
        stage.facts.forEach { fact ->
            Text(fact.statement)
            val uri = androidx.compose.ui.platform.LocalUriHandler.current
            val ref = android.net.Uri.parse(fact.reference)
            if (ref.scheme == "https" && ref.host in setOf("www.nps.gov", "home.nps.gov", "pubs.usgs.gov")) {
                Link(fact.sourceTitle, { runCatching { uri.openUri(fact.reference) } }, Mark.Next)
            } else SelectionContainer { Note(fact.sourceTitle) }
            Note("资料版本 " + fact.catalogVersion)
        }
    }
    stage.reconstruction?.let {
        HorizontalDivider()
        Kicker("推测性复原")
        Text(it)
    }
}

@Composable
private fun SectionViewer(evolution: Evolution, position: Float, file: File?, compare: Boolean) {
    var edge by remember { mutableFloatStateOf(.48f) }
    var width by remember { mutableIntStateOf(1) }
    val drag = rememberDraggableState { dx -> edge = (edge + dx/width).coerceIn(.03f, .97f) }
    val sample = evolution.source == Source.MOCK
    Box(Modifier.fillMaxWidth().heightIn(max = 390.dp).aspectRatio(1.12f)
        .clip(MaterialTheme.shapes.large).onSizeChanged { width = it.width.coerceAtLeast(1) }
        .then(if (compare) Modifier.draggable(drag, Orientation.Horizontal)
            .semantics {
                contentDescription = "照片与剖面对照，左右滑动"
                progressBarRangeInfo = ProgressBarRangeInfo(edge, .03f.. .97f)
                setProgress { value -> edge = value.coerceIn(.03f, .97f); true }
            } else Modifier)) {
        GeologyCanvas(evolution, position, Modifier.matchParentSize())
        if (compare) {
            val clip = Modifier.matchParentSize().drawWithContent {
                clipRect(right = edge * size.width) { this@drawWithContent.drawContent() }
                val x = edge * size.width
                drawLine(Color.White, Offset(x,0f), Offset(x,size.height), 2.dp.toPx())
                val center = Offset(x, size.height/2)
                drawCircle(Color.White, 16.dp.toPx(), center)
                for (sign in listOf(-1,1)) {
                    val point = center + Offset(sign*9.dp.toPx(),0f)
                    for (y in listOf(-1,1)) drawLine(Color(0xff134a43), point,
                        point + Offset(-sign*4.dp.toPx(), y*5.dp.toPx()), 2.dp.toPx())
                }
            }
            if (sample) GuideImage(if (evolution.title.contains("台地")) GuidePhoto.MESA else GuidePhoto.BEND, clip)
            else FieldImage(file, "观察照片", clip)
        }
        Text(if (compare) (if (sample) "参考照片  /  剖面示意" else "观察照片  /  剖面示意") else "剖面示意",
            Modifier.align(Alignment.BottomStart).padding(12.dp).background(Color.Black.copy(.55f), CircleShape)
                .padding(horizontal = 10.dp, vertical = 5.dp), color = Color.White, style = type.labelLarge)
    }
}
