package com.example.geolens.feature.profile

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.geolens.domain.observation.ObservationCategory
import com.example.geolens.domain.RunMode
import com.example.geolens.feature.explore.Notebook
import com.example.geolens.feature.explore.NotebookStats
import com.example.geolens.R
import com.example.geolens.ui.*
import com.example.geolens.ui.theme.*

@Composable
fun ProfileScreen(viewModel: ProfileViewModel, stats: NotebookStats, onMuseum: (Boolean) -> Unit,
    onTasks: () -> Unit, onAchievements: () -> Unit, onSettings: () -> Unit, modifier: Modifier = Modifier) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    Page(modifier) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Title("我的", Modifier.weight(1f))
            Link("设置", onSettings, Mark.Settings)
        }
        PhotoCover(R.drawable.field_pines, 176.dp) {
            Text("野外手记", style = type.headlineMedium)
            Text(if (state.configured && state.preferences.mode == RunMode.ONLINE) "在线观察 · 发送前逐次确认"
                else "本地演示 · 不会联网", style = type.labelLarge)
        }
        Notebook(stats, onMuseum, onTasks)
        HorizontalDivider()
        IndexRow(Mark.Book, "自然图鉴", "翻阅保存的照片与问答") { onMuseum(false) }
        IndexRow(Mark.Task, "探索任务", "挑选下一次观察主题", onTasks)
        IndexRow(Mark.Medal, "探索足迹", "已达成 ${state.achievements.count { it.achieved }} 项成就", onAchievements)
        HorizontalDivider()
        Heading("探索兴趣")
        Note("在本机为你挑选观察任务。")
        ObservationCategory.entries.filter { it != ObservationCategory.UNKNOWN }.forEach { category ->
            ToggleRow(category.label, category in state.preferences.interests) { viewModel.toggleInterest(category) }
        }
    }
}

@Composable
fun SettingsScreen(viewModel: ProfileViewModel, onBack: () -> Unit, modifier: Modifier = Modifier) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val online = state.preferences.mode == RunMode.ONLINE
    Page(modifier) {
        BackLink(onBack)
        Title("设置")
        ToggleRow("减少动态效果", state.preferences.reduceMotion, onChange = viewModel::setReduceMotion)
        HorizontalDivider()
        Heading("自然识别")
        ToggleRow("使用在线服务", online) { viewModel.setMode(if (it) RunMode.ONLINE else RunMode.DEMO) }
        Note(when {
            !online -> "当前为本地演示，不会联网。"
            !state.configured -> "请先保存有效的服务地址。在此之前只提供本地演示。"
            else -> "每次发送前都会显示接收方与内容，由你决定是否发送。"
        })
        Heading("在线连接")
        Note("只使用你信任的 HTTPS 网关。保存时仅检查地址格式，不会尝试连接或上传图片。长期密钥请留在服务端。")
        OutlinedTextField(state.gatewayName, { viewModel.updateGatewayFields(it, state.gatewayUrl) },
            Modifier.fillMaxWidth(), label = { Text("服务名称（选填）") }, singleLine = true)
        OutlinedTextField(state.gatewayUrl, { viewModel.updateGatewayFields(state.gatewayName, it) },
            Modifier.fillMaxWidth(), label = { Text("HTTPS 服务地址") }, singleLine = true)
        Action("保存连接", viewModel::saveGateway)
        state.message?.let { Notice(it, mark = Mark.Check) }
        state.error?.let { Notice(it.fieldMessage, true) }
        OutlinedTextField(state.token, viewModel::tokenChanged, Modifier.fillMaxWidth(),
            label = { Text("临时访问凭据（选填）") }, singleLine = true, visualTransformation = PasswordVisualTransformation())
        Note("凭据只在本次运行中有效，不会写入设备。")
        Action("使用临时凭据", viewModel::useToken, secondary = true)
        HorizontalDivider()
        Heading("隐私与本地记录")
        Notice("只有确认后才发送去除原始信息的照片副本。附上地点、记录路线和在线发送分别授权。", mark = Mark.Shield)
        Note("图鉴保存在应用的私有空间，不参与云备份。删除发现请在图鉴中确认，相册原图会保留。上传同意和实时定位不会长期保存。")
        PermissionSettings()
    }
}

@Composable
fun AchievementsScreen(state: ProfileUiState, onBack: () -> Unit, modifier: Modifier = Modifier) {
    Page(modifier) {
        BackLink(onBack)
        PhotoCover(R.drawable.field_dawn, 184.dp) {
            Text("探索足迹", style = type.displaySmall)
            Text("已达成 ${state.achievements.count { it.achieved }} 项成就", style = type.labelLarge)
        }
        Note("只统计关联真实在线发现的正式任务。演示任务和演示发现不计入成就。")
        if (state.achievements.isEmpty()) Skeleton("正在读取进度…")
        state.achievements.forEach { item ->
            HorizontalDivider(Modifier.padding(vertical = 8.dp))
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                Glyph(if (item.achieved) Mark.Medal else Mark.Hill, 36.dp, if (item.achieved) palette.tertiary else palette.primary)
                Text(item.title, Modifier.weight(1f), style = type.titleLarge)
                Note(if (item.achieved) "已达成" else "${item.completedRealMissions} / ${item.target}")
            }
            LinearProgressIndicator(progress = { (item.completedRealMissions.toFloat() / item.target).coerceIn(0f, 1f) },
                modifier = Modifier.fillMaxWidth(), trackColor = palette.surfaceContainerHighest)
            Note(item.condition)
        }
    }
}
