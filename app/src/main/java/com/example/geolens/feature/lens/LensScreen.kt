package com.example.geolens.feature.lens

import android.content.pm.PackageManager
import android.Manifest
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.*
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.compose.LifecycleResumeEffect
import com.example.geolens.AppGraph
import com.example.geolens.domain.*
import com.example.geolens.domain.observation.ObservationSession
import com.example.geolens.ui.*
import com.example.geolens.ui.theme.*

@Composable
fun LensScreen(
    graph: AppGraph, viewModel: LensViewModel,
    onTimeline: (ObservationSession) -> Unit, onSave: (ObservationSession) -> Unit,
    modifier: Modifier = Modifier, missionId: RecordId? = null, onBack: (() -> Unit)? = null,
    onClose: (() -> Unit)? = null,
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val haptic = LocalHapticFeedback.current
    val reduced = LocalReducedMotion.current
    val scope = rememberCoroutineScope()
    fun granted() = ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED
    var cameraAllowed by remember { mutableStateOf(granted()) }
    var showSamples by remember { mutableStateOf(false) }
    var rechoose by remember { mutableStateOf(false) }
    var attempt by remember { mutableIntStateOf(0) }
    var capturing by remember { mutableStateOf(false) }
    val session = state.session
    val controller = remember(attempt, cameraAllowed, session?.id) { CameraCaptureController(context, graph.draftImages, scope) }
    val permission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {
        cameraAllowed = it
        if (it) viewModel.clearMessage() else viewModel.reportInputFailure(Failure.DENIED)
    }
    LifecycleResumeEffect(Unit) {
        cameraAllowed = granted()
        if (cameraAllowed && state.error == Failure.DENIED) viewModel.clearMessage()
        onPauseOrDispose { }
    }
    LaunchedEffect(missionId, session?.id) { if (session == null) viewModel.setOriginMission(missionId) }
    val pickPhoto = rememberPhotoPicker(viewModel::selectPhoto, viewModel::selectionCancelled)
    val otherMission = missionId != null && session != null && session.originMissionId != missionId
    val report = session?.analysis != null
    val source = session?.source ?: if (graph.gateway.currentMode() == RunMode.ONLINE &&
        graph.gateway.configuredReceiver() != null) Source.ONLINE else Source.LOCAL
    key(report, session?.id) {
        BoxWithConstraints(modifier.background(ViewfinderInk)) {
            val maxPanel = (maxHeight - WindowInsets.statusBars.asPaddingValues().calculateTopPadding()).coerceAtLeast(1.dp)
            val status: @Composable () -> Unit = {
                state.message?.let { Notice(it) }
                state.error?.let { error ->
                    Notice(error.fieldMessage, true)
                    when (error) {
                        Failure.DENIED -> PermissionSettings()
                        Failure.CAMERA_UNAVAILABLE -> Link("重试相机", { attempt++; viewModel.clearMessage() })
                        else -> if (session != null) Link("重试", viewModel::retry)
                    }
                }
            }
            if (report) {
                FieldPanel(112.dp, maxHeight * .62f, maxHeight, backdrop = { frame ->
                    FieldImage(state.previewFile, "观察照片", frame,
                        scale = androidx.compose.ui.layout.ContentScale.Fit)
                }) {
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        if (onBack != null) BackLink(onBack)
                        Text("观察手记", Modifier.weight(1f), style = type.titleLarge)
                        Link("重新观察", { rechoose = true }, Mark.Camera)
                    }
                    status()
                    ObservationPane(state, viewModel::updateQuestion, viewModel::ask, { viewModel.cancelOperation() },
                        { session?.let(onTimeline) }, { session?.let(onSave) })
                }
            } else {
                LensCapturePane(state, maxPanel, source, capturing, onClose = onBack ?: onClose,
                    mission = missionId != null, status = status,
                    cameraPreview = {
                        if (cameraAllowed) CameraPreview(controller, Modifier.matchParentSize(), viewModel::reportInputFailure)
                        else {
                            GuideImage(GuidePhoto.FERN, Modifier.matchParentSize(), alpha = .55f)
                            Column(Modifier.align(Alignment.Center).fillMaxWidth().fillMaxHeight(.48f)
                                .verticalScroll(rememberScrollState()).padding(horizontal = 32.dp),
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.spacedBy(12.dp, Alignment.CenterVertically)) {
                                Glyph(Mark.Focus, 42.dp, Color.White)
                                Text("自然镜头", style = type.headlineMedium, color = Paper)
                                Note("仅在取景时使用相机，也可以选择相册。", color = Paper)
                                Action("开启相机", { permission.launch(Manifest.permission.CAMERA) },
                                    color = Paper, ink = Night, expand = false)
                            }
                        }
                    },
                    onShutter = {
                        if (!cameraAllowed) permission.launch(Manifest.permission.CAMERA)
                        else {
                            capturing = true
                            if (!reduced) haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                            controller.capture(onResult = { result ->
                                capturing = false
                                when (result) {
                                    is Outcome.Success -> viewModel.cameraCaptured(result.value)
                                    is Outcome.Error -> viewModel.reportInputFailure(result.reason)
                                }
                            }, onError = { capturing = false; viewModel.reportInputFailure(it) })
                        }
                    }, onImport = pickPhoto, onSample = { showSamples = true },
                    onConfirm = viewModel::startAnalysis, onLocal = viewModel::analyzeOnDevice, onRechoose = viewModel::reset,
                    onCancel = { viewModel.cancelOperation() })
            }
        }
    }
    state.pending?.let {
        ConfirmSheet(it.purpose, "${it.request.receiver.recipientDisclosure}\n\n${it.detail}\n\n只授权本次发送。",
            "确认并发送", "不发送", viewModel::confirmSend, viewModel::rejectSend)
    }
    if (otherMission || rechoose) {
        fun stay() { rechoose = false; if (otherMission) onBack?.invoke() }
        ConfirmSheet(if (otherMission) "为这项任务重新取景？" else "重新观察？",
            "未保存的照片和问答将被清除，已存入图鉴的内容会保留。", "重新取景", "保留当前观察",
            { viewModel.reset(); rechoose = false }, ::stay)
    }
    if (showSamples && com.example.geolens.BuildConfig.LAB) {
        AlertDialog(onDismissRequest = { showSamples = false }, title = { Text("野外样例", style = type.headlineSmall) },
            text = {
                Column(Modifier.verticalScroll(rememberScrollState())) {
                    SourceBadge(Source.MOCK)
                    Note("本地示意图与固定讲解，不会分析你的照片。")
                    graph.mockAi.fixtures().forEach { fixture ->
                        HorizontalDivider(Modifier.padding(top = 8.dp))
                        IndexRow(Mark.Book, fixture.category.label, fixture.title) {
                            showSamples = false
                            viewModel.selectSample(fixture)
                        }
                    }
                }
            }, confirmButton = { Link("返回", { showSamples = false }) })
    }
}
