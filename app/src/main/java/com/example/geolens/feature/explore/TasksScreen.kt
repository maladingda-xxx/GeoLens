package com.example.geolens.feature.explore

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.*
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.geolens.domain.mission.*
import com.example.geolens.domain.RecordId
import com.example.geolens.R
import com.example.geolens.ui.*
import com.example.geolens.ui.theme.*

@Composable
fun TasksScreen(
    vm: ExploreViewModel, id: RecordId?, onBack: () -> Unit, onMap: () -> Unit,
    onOpen: (RecordId) -> Unit, onLens: (RecordId) -> Unit, onDiscovery: (RecordId) -> Unit,
    modifier: Modifier = Modifier,
) {
    val state by vm.state.collectAsStateWithLifecycle()
    LaunchedEffect(Unit) { vm.refreshSuggestions() }
    LaunchedEffect(state.message, state.error) {
        if (state.message != null || state.error != null) {
            kotlinx.coroutines.delay(4000)
            vm.clearMessage()
        }
    }
    Page(modifier) {
        BackLink(onBack)
        if (id == null) {
            PhotoCover(R.drawable.field_sandstone, 148.dp) { Title("探索任务") }
        } else Title("任务手记")
        state.message?.let { Notice(it, mark = Mark.Check) }
        state.error?.let { Notice(it.fieldMessage, true) }
        if (!state.missionsReady) Skeleton("正在读取任务…")
        else if (id != null) {
            val progress = state.progress.firstOrNull { it.mission.id == id }
            if (progress != null) MissionDetail(progress, state, vm, onMap, onLens, onDiscovery, onBack)
            else Note("找不到这项任务，可能已被移除。")
        } else {
            if (state.progress.isEmpty()) Note("你的下一次发现，从这里开始")
            state.progress.forEach { progress ->
                val mission = progress.mission
                IndexRow(if (progress.completed) Mark.Check else Mark.Task, mission.template.goal,
                    if (progress.completed) "已完成 · ${progress.evidence?.source?.fieldLabel}" else "进行中") { onOpen(mission.id) }
                HorizontalDivider()
            }
            Heading("为你推荐")
            state.suggestions.forEach { suggestion ->
                Kicker(if (suggestion.template.category == null) "自由观察" else suggestion.reason)
                Requirements(suggestion.template, suggestion.evidencePolicy)
                Action("接受任务", { vm.accept(suggestion, onLens) }, mark = Mark.Camera)
                HorizontalDivider()
            }
            if (state.onlineAvailable) {
                Heading("在线推荐")
                Note("选择这次可以分享的内容。照片、标题、地点、轨迹和其他图鉴信息都不会发出。")
                ToggleRow("兴趣类别", state.onlineIncludeInterests, onChange = vm::toggleOnlineInterests)
                ToggleRow("各类别的记录数量", state.onlineIncludeRecent, onChange = vm::toggleOnlineRecent)
                if (state.onlineLoading) Skeleton("正在寻找观察主题…")
                else Action("获取在线建议", vm::prepareOnline, secondary = true)
                state.onlineError?.let { Notice(it.fieldMessage, true) }
                state.onlineSuggestions.forEach {
                    HorizontalDivider()
                    Kicker(it.reason)
                    Requirements(it.template, it.evidencePolicy)
                    Action("接受任务", { vm.accept(it, onLens) })
                }
            }
        }
    }
    state.pendingOnline?.let { request ->
        val interests = if (state.onlineIncludeInterests) "分享兴趣类别" else "不分享兴趣"
        val counts = if (state.onlineIncludeRecent) "分享类别计数" else "不分享记录数量"
        ConfirmSheet("获取在线建议", "${request.receiver.recipientDisclosure}\n\n本次$interests，$counts。不发送照片、标题、位置、轨迹或其他图鉴记录。仅对本次请求有效。",
            "确认并发送", "不发送", vm::confirmOnline, vm::rejectOnline)
    }
}

@Composable
private fun Requirements(template: MissionTemplate, policy: EvidencePolicy) {
    Text(template.goal, style = type.titleLarge)
    Note("完成条件  ${template.completion}")
    Note(if (policy == EvidencePolicy.REAL_OBSERVATION) "需关联符合类别的本机或在线观察。" else "可使用演示发现，不计入真实成就。")
    Notice(template.safety, mark = Mark.Shield)
}

@Composable
private fun MissionDetail(
    progress: MissionProgress, state: ExploreUiState, vm: ExploreViewModel,
    onMap: () -> Unit, onLens: (RecordId) -> Unit, onDiscovery: (RecordId) -> Unit, onBack: () -> Unit,
) {
    val mission = progress.mission
    val evidence = progress.evidence
    val source = if (mission.origin == MissionOrigin.LOCAL) "本地推荐" else "在线推荐"
    val reason = when (mission.reasonCode) {
        ReasonCode.INTEREST -> "来自你的兴趣"
        ReasonCode.RECENT_ACTIVITY -> "延续近期观察"
        ReasonCode.REGION_CONTEXT -> "结合所在区域"
        ReasonCode.GENERAL -> "自由观察"
    }
    Kicker("$source · $reason")
    Requirements(mission.template, mission.evidencePolicy)
    HorizontalDivider()
    val feedback = LocalHapticFeedback.current
    val reduced = LocalReducedMotion.current
    var wasComplete by remember { mutableStateOf(progress.completed) }
    LaunchedEffect(progress.completed) {
        if (progress.completed && !wasComplete && !reduced) feedback.performHapticFeedback(HapticFeedbackType.LongPress)
        wasComplete = progress.completed
    }
    if (evidence != null) {
        Heading("已完成")
        IndexRow(Mark.Check, evidence.analysis.title, evidence.source.fieldLabel) { onDiscovery(evidence.id) }
        Link("撤回关联", { vm.unlink(mission) })
    } else {
        Heading("进行中")
        Action("打开镜头", { onLens(mission.id) }, mark = Mark.Camera)
        state.savedDiscoveries.firstOrNull { mission.evidenceAccepts(it) }?.let {
            IndexRow(Mark.Book, "关联最近的发现", "${it.analysis.title} · ${it.source.fieldLabel}") { vm.link(mission, it.id) }
        }
    }
    Link("查看地图", onMap, Mark.Map)
    HorizontalDivider()
    var removing by remember { mutableStateOf(false) }
    Link("移除任务", { removing = true }, Mark.Trash, palette.error)
    if (removing) ConfirmSheet("移除这项任务？", "任务进度会被清除，图鉴中的发现会保留。", "移除", "保留",
        { removing = false; vm.remove(mission); onBack() }, { removing = false }, destructive = true)
}
