package com.example.geolens.feature.museum

import androidx.compose.animation.*
import androidx.compose.animation.core.*
import androidx.compose.foundation.*
import androidx.compose.foundation.gestures.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import android.content.Intent
import kotlinx.coroutines.launch
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.grid.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.*
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.geolens.domain.discovery.Discovery
import com.example.geolens.domain.evolution.Evolution
import com.example.geolens.domain.observation.ObservationCategory
import com.example.geolens.domain.RecordId
import com.example.geolens.R
import com.example.geolens.ui.*
import com.example.geolens.ui.theme.*
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Composable
fun MuseumScreen(viewModel: MuseumViewModel, onOpen: (RecordId) -> Unit, onLens: () -> Unit,
    modifier: Modifier = Modifier) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val filtered = state.category != null || state.favoritesOnly
    var count by rememberSaveable { mutableIntStateOf(2) }
    val columns = GridCells.Fixed(if (LocalDensity.current.fontScale > 1.3f) 1 else count)
    val zoom = Modifier.pointerInput(Unit) {
        awaitEachGesture {
            awaitFirstDown(requireUnconsumed = false)
            var scale = 1f
            do {
                val event = awaitPointerEvent()
                if (event.changes.count { it.pressed } >= 2) {
                    scale *= event.calculateZoom()
                    event.changes.forEach { it.consume() }
                    if (scale > 1.28f || scale < .78f) {
                        count = (count + if (scale > 1) -1 else 1).coerceIn(1, 3)
                        scale = 1f
                    }
                }
            } while (event.changes.any { it.pressed })
        }
    }
    LazyVerticalGrid(columns, modifier.then(zoom), contentPadding = PaddingValues(16.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
        item(span = { GridItemSpan(maxLineSpan) }) {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Title("自然图鉴", Modifier.weight(1f))
                    Link(if (state.favoritesOnly) "显示全部" else "只看收藏",
                        { viewModel.showFavorites(!state.favoritesOnly) }, Mark.Star)
                }
                if (state.discoveries.isNotEmpty()) Note("${state.discoveries.size} 条记录 · 仅保存在本机")
                Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    val categories = listOf(null) + ObservationCategory.entries.filter { it != ObservationCategory.UNKNOWN }
                    categories.forEach { category ->
                        val chosen = state.category == category
                        Column(Modifier.widthIn(min = 48.dp).heightIn(min = 48.dp).clip(CircleShape)
                            .background(if (chosen) palette.primaryContainer else Color.Transparent)
                            .clickable(role = Role.Tab) { viewModel.filterCategory(category) }
                            .semantics { selected = chosen }.padding(horizontal = 6.dp), verticalArrangement = Arrangement.Center,
                            horizontalAlignment = Alignment.CenterHorizontally) {
                            Text(category?.label ?: "全部", style = type.titleMedium,
                                color = if (chosen) palette.primary else palette.onSurfaceVariant)
                        }
                    }
                }
                MuseumStatus(state, viewModel)
                if (state.loading) Skeleton("正在读取图鉴…")
                else if (state.discoveries.isEmpty()) {
                    if (filtered) {
                        EmptyState(Mark.Book, "没有匹配的记录", "试试其他类别，或查看全部发现。")
                        Action("清除筛选", { viewModel.filterCategory(null); viewModel.showFavorites(false) })
                    } else {
                        PhotoCover(R.drawable.field_strata, 196.dp) { Text("第一篇手记", style = type.headlineMedium) }
                        Note("拍下一片叶子或一块岩石，保存后就可以在这里翻阅。", Modifier.padding(vertical = 8.dp))
                        Action("打开镜头", onLens, mark = Mark.Camera)
                    }
                }
            }
        }
        items(state.discoveries, key = { it.id.toString() }) { discovery ->
            var menu by remember { mutableStateOf(false) }
            val context = LocalContext.current
            val reduced = LocalReducedMotion.current
            val starScale by animateFloatAsState(if (discovery.favorite && !reduced) 1.18f else 1f,
                spring(.48f, 580f), label = "收藏")
            Column(Modifier.combinedClickable(role = Role.Button, onLongClickLabel = "更多操作",
                onLongClick = { menu = true }, onClick = { onOpen(discovery.id) }),
                verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Box {
                    Specimen(discovery, viewModel, Modifier.fillMaxWidth().aspectRatio(.92f).clip(MaterialTheme.shapes.medium), 640)
                    IconButton({ viewModel.toggleFavorite(discovery) }, Modifier.align(Alignment.TopEnd)
                        .semantics { contentDescription = if (discovery.favorite) "取消收藏" else "收藏" }) {
                        Box(Modifier.graphicsLayer { scaleX = starScale; scaleY = starScale }.background(Night.copy(alpha = .64f), CircleShape).padding(7.dp)) {
                            Glyph(Mark.Star, 19.dp, if (discovery.favorite) PaleAmber else Paper, discovery.favorite)
                        }
                    }
                }
                Text(discovery.analysis.title, Modifier.padding(top = 4.dp), style = type.titleMedium,
                    maxLines = 2, overflow = TextOverflow.Ellipsis)
                if (count < 3) Note("${discovery.category.label} · ${discovery.date()}")
                SourceBadge(discovery.source)
                DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                    DropdownMenuItem(text = { Text(if (discovery.favorite) "取消收藏" else "加入收藏") },
                        onClick = { menu = false; viewModel.toggleFavorite(discovery) })
                    DropdownMenuItem(text = { Text("分享观察摘要") }, onClick = {
                        menu = false
                        val text = "GeoLens · ${discovery.source.fieldLabel}\n${discovery.analysis.title}\n${discovery.analysis.uncertainty}"
                        val share = Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, text)
                        context.startActivity(Intent.createChooser(share, "分享观察摘要"))
                    })
                    DropdownMenuItem(text = { Text("删除发现", color = palette.error) },
                        onClick = { menu = false; viewModel.requestDelete(discovery) })
                }
            }
        }
    }
    DeleteDialog(state, viewModel)
}

private fun Discovery.date() = SimpleDateFormat("yyyy.MM.dd", Locale.CHINA).format(Date(discoveredAt))

@Composable
internal fun Specimen(discovery: Discovery, vm: MuseumViewModel, modifier: Modifier, size: Int = 1600) {
    var loaded by remember(discovery.mediaId) { mutableStateOf(false) }
    var file by remember(discovery.mediaId) { mutableStateOf<java.io.File?>(null) }
    LaunchedEffect(discovery.mediaId) {
        file = vm.mediaFile(discovery)
        loaded = true
    }
    val shared = LocalPhotoScope.current
    val scene = LocalScene.current
    val frame = if (shared != null && scene != null && !LocalReducedMotion.current) with(shared) {
        Modifier.sharedBounds(rememberSharedContentState(discovery.id.toString()), scene)
    } else Modifier
    Box(frame.then(modifier)) {
        if (!loaded) Skeleton(null, Modifier.matchParentSize())
        else FieldImage(file, discovery.analysis.title, Modifier.matchParentSize(), size)
    }
}

@Composable
private fun MuseumStatus(state: MuseumUiState, vm: MuseumViewModel) {
    state.message?.let { Notice(it) }
    state.error?.let { Notice(it.fieldMessage, true) }
    if (state.cleanupPending) Link("重新清理照片副本", vm::retryCleanup)
    LaunchedEffect(state.message, state.error) {
        if (state.message != null || state.error != null) {
            kotlinx.coroutines.delay(3500)
            vm.clearMessage()
        }
    }
}

@Composable
private fun DeleteDialog(state: MuseumUiState, vm: MuseumViewModel) {
    if (state.pendingDelete != null) ConfirmSheet("删除这条发现？",
        "将从本机图鉴和地图移除，无法恢复。关联任务的证据也会失效，相册原图会保留。",
        "确认删除", "保留", vm::confirmDelete, vm::cancelDelete, destructive = true)
}

@Composable
fun DiscoveryDetailScreen(
    viewModel: MuseumViewModel, id: RecordId, onBack: () -> Unit, onTimeline: (Evolution) -> Unit,
    onMap: () -> Unit, modifier: Modifier = Modifier, savedNotice: String? = null,
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    var loaded by remember(id) { mutableStateOf(false) }
    var discovery by remember(id) { mutableStateOf(state.discoveries.find { it.id == id }) }
    LaunchedEffect(id) { viewModel.observeDetail(id).collect { discovery = it; loaded = true } }
    LaunchedEffect(state.deletedId) { if (state.deletedId == id) onBack() }
    Page(modifier) {
        BackLink(onBack)
        val current = discovery
        if (current == null) {
            if (!loaded) Skeleton("正在翻开手记…")
            else EmptyState(Mark.Book, "找不到这条记录", "它可能已被删除。")
            return@Page
        }
        savedNotice?.let { Notice(it, mark = Mark.Check) }
        var drag by remember { mutableFloatStateOf(0f) }
        val reduced = LocalReducedMotion.current
        val scope = rememberCoroutineScope()
        var reset by remember { mutableStateOf<kotlinx.coroutines.Job?>(null) }
        val threshold = with(LocalDensity.current) { 78.dp.toPx() }
        Specimen(current, viewModel, Modifier.fillMaxWidth().aspectRatio(1.28f)
            .graphicsLayer { if (!reduced) translationY = drag * .36f }
            .draggable(rememberDraggableState { drag = (drag + it).coerceIn(0f, threshold * 2) },
                Orientation.Vertical, onDragStarted = { reset?.cancel() }, onDragStopped = {
                    if (drag > threshold) onBack()
                    else if (reduced) drag = 0f
                    else reset = scope.launch {
                        animate(drag, 0f, animationSpec = spring(.88f, 640f)) { value, _ -> drag = value }
                    }
                }).clip(MaterialTheme.shapes.medium))
        var preview by remember(id) { mutableStateOf(false) }
        if (preview) {
            val file by produceState<java.io.File?>(null, id) { value = viewModel.mediaFile(current) }
            PosterPreview(current.analysis, file) { preview = false }
        }
        MuseumStatus(state, viewModel)
        Report(current.analysis) {
            current.evolution?.let { evolution ->
                Action("重看地球时光机 · ${evolution.stages.size} 个阶段", { onTimeline(evolution) }, mark = Mark.Layers)
            }
            FlowRow(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                Link(if (current.favorite) "取消收藏" else "加入收藏", { viewModel.toggleFavorite(current) }, Mark.Star)
                Link("分享发现", { preview = true }, Mark.Share)
            }
            Note(current.date())
        }
        current.location?.let { location ->
            Action("在地图中查看", onMap, mark = Mark.Pin, secondary = true)
            if (current.source != com.example.geolens.domain.Source.MOCK)
                com.example.geolens.feature.explore.ParkGuide(com.example.geolens.domain.Coordinates(location.latitude, location.longitude))
        }
        if (current.turns.isNotEmpty()) Heading("观察问答")
        Questions(current.turns)
        HorizontalDivider()
        Link("删除发现", { viewModel.requestDelete(current) }, Mark.Trash, palette.error)
    }
    DeleteDialog(state, viewModel)
}

private val LocalPhotoScope = staticCompositionLocalOf<SharedTransitionScope?> { null }
private val LocalScene = staticCompositionLocalOf<AnimatedVisibilityScope?> { null }

@Composable
internal fun GalleryTransition(
    id: RecordId?, grid: @Composable () -> Unit, detail: @Composable (RecordId) -> Unit,
) {
    val reduced = LocalReducedMotion.current
    SharedTransitionLayout {
        val shared = this
        AnimatedContent(id, transitionSpec = {
            if (reduced) EnterTransition.None togetherWith ExitTransition.None
            else fadeIn(tween(180)) togetherWith fadeOut(tween(150))
        }, label = "展开照片") { current ->
            CompositionLocalProvider(LocalPhotoScope provides shared, LocalScene provides this) {
                if (current == null) grid() else detail(current)
            }
        }
    }
}
