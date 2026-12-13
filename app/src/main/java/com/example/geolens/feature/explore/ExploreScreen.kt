package com.example.geolens.feature.explore

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.compose.LifecycleResumeEffect
import com.example.geolens.R
import com.example.geolens.ui.*
import com.example.geolens.ui.theme.*
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Locale

data class NotebookStats(val saved: Int, val favorites: Int, val completed: Int)

fun ExploreUiState.stats() = NotebookStats(savedDiscoveries.size,
    savedDiscoveries.count { it.favorite }, progress.count { it.completed })

internal fun greeting(hour: Int) = when (hour) {
    in 5..10 -> "早上好"
    in 11..13 -> "中午好"
    in 14..17 -> "下午好"
    else -> "晚上好"
}

@Composable
fun ExploreScreen(
    viewModel: ExploreViewModel, onLens: () -> Unit, onMuseum: (Boolean) -> Unit,
    onTasks: () -> Unit, onSample: (String) -> Unit, onAchievements: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    var now by remember { mutableStateOf(Calendar.getInstance()) }
    LifecycleResumeEffect(Unit) {
        now = Calendar.getInstance()
        viewModel.refreshSuggestions()
        onPauseOrDispose { }
    }
    val date = remember(now) { SimpleDateFormat("M月d日  EEEE", Locale.CHINA).format(now.time) }
    val stats = remember(state.savedDiscoveries, state.progress) { state.stats() }
    val reader = state.interests.singleOrNull()?.let { "${it.label}爱好者" } ?: "探索者"
    Column(modifier.verticalScroll(rememberScrollState()).padding(horizontal = 16.dp).padding(bottom = 32.dp)) {
        BoxWithConstraints(Modifier.fillMaxWidth().padding(horizontal = 6.dp, vertical = 16.dp)) {
            val width = maxWidth.value / androidx.compose.ui.platform.LocalDensity.current.fontScale
            val compact = width < 310
            FlowRow(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween,
                verticalArrangement = Arrangement.spacedBy(8.dp), itemVerticalAlignment = Alignment.CenterVertically) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    Box {
                        Glyph(Mark.Hill, if (compact) 28.dp else 34.dp, palette.primary)
                        Box(Modifier.padding(start = if (compact) 17.dp else 21.dp, top = 3.dp)
                            .size(if (compact) 6.dp else 7.dp).background(Clay, CircleShape))
                    }
                    Text("GeoLens", fontSize = if (compact) 23.sp else 28.sp,
                        fontFamily = FontFamily.Serif, fontWeight = FontWeight.Bold,
                        lineHeight = 34.sp, letterSpacing = (-1).sp, color = palette.primary)
                }
                Column(horizontalAlignment = if (width < 270) Alignment.Start else Alignment.End) {
                    Text("${greeting(now.get(Calendar.HOUR_OF_DAY))}，$reader", style = type.labelLarge)
                    Text(date, style = type.bodySmall, color = palette.onSurfaceVariant)
                }
            }
        }
        Box(Modifier.fillMaxWidth().heightIn(min = 296.dp).clip(MaterialTheme.shapes.large).background(Night)) {
            Image(painterResource(R.drawable.field_lake), "松林与群山环抱的高山湖泊",
                Modifier.matchParentSize(), contentScale = ContentScale.Crop)
            Box(Modifier.matchParentSize().background(Brush.verticalGradient(
                0f to Color.Transparent, .34f to Color(0x18132119), .67f to Color(0xAD091A12), 1f to Color(0xE0102019))))
            Column(Modifier.align(Alignment.BottomStart).fillMaxWidth().padding(24.dp).padding(top = 72.dp)) {
                Kicker("今日探索", Color.White)
                Text("读懂眼前的山野", Modifier.padding(top = 6.dp, bottom = 18.dp).semantics { heading() },
                    style = type.headlineLarge, color = Color.White)
                Action("开始探索", onLens, Modifier, Mark.Camera, color = Paper, ink = Forest, expand = false)
            }
        }
        Column(Modifier.padding(horizontal = 6.dp)) {
            Row(Modifier.fillMaxWidth().padding(top = 18.dp).clickable(role = Role.Button, onClick = { onMuseum(false) })
                .heightIn(min = 48.dp), verticalAlignment = Alignment.CenterVertically) {
                Text("我的野外手记", Modifier.weight(1f).semantics { heading() }, style = type.headlineSmall)
                Glyph(Mark.Next, 18.dp, palette.onSurfaceVariant)
            }
            if (!state.notebookReady) Skeleton("正在翻开手记…") else {
                Notebook(stats, onMuseum, onTasks)
            }
            HorizontalDivider(Modifier.padding(top = 16.dp))
            Heading("地貌探索", Modifier.padding(top = 14.dp, bottom = 12.dp))
        }
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Terrain("河谷", "流水的雕刻", R.drawable.field_bend, Modifier.weight(1f)) { onSample("river-valley") }
            Terrain("台地边缘", "岩层的起伏", R.drawable.field_mesa, Modifier.weight(1f)) { onSample("plateau-edge") }
        }
        Column(Modifier.padding(top = 16.dp, start = 6.dp, end = 6.dp)) {
            val active = state.progress.count { !it.completed }
            IndexRow(Mark.Task, "探索任务", if (active == 0) "你的下一次发现，从这里开始" else "$active 项进行中", onTasks)
            HorizontalDivider(Modifier.padding(vertical = 8.dp))
            IndexRow(Mark.Medal, "探索足迹", "查看成就与达成条件", onAchievements)
        }
    }
}

@Composable
private fun Terrain(label: String, detail: String, photo: Int, modifier: Modifier, onOpen: () -> Unit) {
    Column(modifier.clip(MaterialTheme.shapes.medium).clickable(role = Role.Button, onClick = onOpen)) {
        Image(painterResource(photo), null, Modifier.fillMaxWidth().aspectRatio(1.42f)
            .clip(MaterialTheme.shapes.medium), contentScale = ContentScale.Crop)
        Row(Modifier.padding(top = 10.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(label, Modifier.weight(1f), style = type.titleMedium)
            Glyph(Mark.Arrow, 18.dp, palette.primary)
        }
        Note(detail)
    }
}

@Composable
fun Notebook(stats: NotebookStats, onMuseum: (Boolean) -> Unit, onTasks: () -> Unit) {
    Row(Modifier.fillMaxWidth().height(IntrinsicSize.Min).padding(vertical = 4.dp)) {
        listOf("发现" to stats.saved, "收藏" to stats.favorites, "完成任务" to stats.completed).forEachIndexed { index, (label, count) ->
            if (index > 0) VerticalDivider(Modifier.padding(vertical = 8.dp))
            Column(Modifier.weight(1f).clickable(role = Role.Button, onClick = { if (index == 2) onTasks() else onMuseum(index == 1) })
                .padding(vertical = 4.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                Text(count.toString(), style = type.headlineMedium, color = palette.primary)
                Note(label)
            }
        }
    }
}
