package com.example.geolens.feature.museum

import androidx.compose.foundation.*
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
    val columns = if (LocalDensity.current.fontScale > 1.3f) GridCells.Fixed(1) else GridCells.Adaptive(138.dp)
    LazyVerticalGrid(columns, modifier, contentPadding = PaddingValues(16.dp),
        horizontalArrangement = Arrangement.spacedBy(16.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
        item(span = { GridItemSpan(maxLineSpan) }) {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Title("自然图鉴", Modifier.weight(1f))
                    Link(if (state.favoritesOnly) "显示全部" else "只看收藏",
                        { viewModel.showFavorites(!state.favoritesOnly) }, Mark.Star)
                }
                Note("${state.discoveries.size} 条记录  ·  保存在本机，可离线阅读")
                Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    val categories = listOf(null) + ObservationCategory.entries.filter { it != ObservationCategory.UNKNOWN }
                    categories.forEach { category ->
                        val chosen = state.category == category
                        Column(Modifier.widthIn(min = 48.dp).heightIn(min = 48.dp)
                            .clickable(role = Role.Tab) { viewModel.filterCategory(category) }
                            .semantics { selected = chosen }, verticalArrangement = Arrangement.Center,
                            horizontalAlignment = Alignment.CenterHorizontally) {
                            Text(category?.label ?: "全部", style = type.titleMedium,
                                color = if (chosen) palette.primary else palette.onSurfaceVariant)
                            Box(Modifier.padding(top = 6.dp).size(24.dp, 2.dp).background(if (chosen) Clay else Color.Transparent))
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
            Column(Modifier.clickable(role = Role.Button) { onOpen(discovery.id) },
                verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Box {
                    Specimen(discovery, viewModel, Modifier.fillMaxWidth().aspectRatio(.92f).clip(MaterialTheme.shapes.medium), 640)
                    IconButton({ viewModel.toggleFavorite(discovery) }, Modifier.align(Alignment.TopEnd)
                        .semantics { contentDescription = if (discovery.favorite) "取消收藏" else "收藏" }) {
                        Box(Modifier.background(Night.copy(alpha = .78f), CircleShape).padding(7.dp)) {
                            Glyph(Mark.Star, 19.dp, if (discovery.favorite) PaleAmber else Paper, discovery.favorite)
                        }
                    }
                }
                Text(discovery.analysis.title, Modifier.padding(top = 4.dp), style = type.titleMedium)
                Note("${discovery.category.label} · ${discovery.date()}")
                SourceBadge(discovery.source)
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("#${discovery.id.toString().take(8)}", Modifier.weight(1f), style = type.labelSmall)
                    IconButton({ viewModel.requestDelete(discovery) },
                        Modifier.semantics { contentDescription = "删除发现" }) { Glyph(Mark.Trash, 18.dp, palette.onSurfaceVariant) }
                }
            }
        }
    }
    DeleteDialog(state, viewModel)
}

private fun Discovery.date() = SimpleDateFormat("yyyy.MM.dd", Locale.CHINA).format(Date(discoveredAt))

@Composable
private fun Specimen(discovery: Discovery, vm: MuseumViewModel, modifier: Modifier, size: Int = 1600) {
    var loaded by remember(discovery.mediaId) { mutableStateOf(false) }
    var file by remember(discovery.mediaId) { mutableStateOf<java.io.File?>(null) }
    LaunchedEffect(discovery.mediaId) {
        file = vm.mediaFile(discovery)
        loaded = true
    }
    if (!loaded) Skeleton(null, modifier)
    else FieldImage(file, discovery.analysis.title, modifier, size)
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
    var discovery by remember(id) { mutableStateOf<Discovery?>(null) }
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
        Specimen(current, viewModel, Modifier.fillMaxWidth().aspectRatio(1.28f).clip(MaterialTheme.shapes.medium))
        Note("${current.date()}  ·  编号 ${current.id.toString().take(8)}")
        MuseumStatus(state, viewModel)
        Action(if (current.favorite) "取消收藏" else "加入收藏", { viewModel.toggleFavorite(current) },
            mark = Mark.Star, secondary = true)
        Report(current.analysis)
        current.evolution?.let { evolution ->
            Action("重看地球时光机 · ${evolution.stages.size} 个阶段", { onTimeline(evolution) }, mark = Mark.Layers)
        }
        if (current.location != null) Action("在地图中查看", onMap, mark = Mark.Pin, secondary = true)
        if (current.turns.isNotEmpty()) Heading("观察问答")
        Questions(current.turns)
        HorizontalDivider()
        Link("删除发现", { viewModel.requestDelete(current) }, Mark.Trash, palette.error)
    }
    DeleteDialog(state, viewModel)
}
