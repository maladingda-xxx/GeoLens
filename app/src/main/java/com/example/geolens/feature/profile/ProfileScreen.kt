package com.example.geolens.feature.profile

import androidx.compose.foundation.*
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.geolens.domain.observation.ObservationCategory
import com.example.geolens.domain.RunMode
import com.example.geolens.domain.preferences.Appearance
import com.example.geolens.domain.Failure
import com.example.geolens.feature.explore.Notebook
import com.example.geolens.feature.explore.NotebookStats
import com.example.geolens.R
import androidx.compose.ui.draw.clip
import com.example.geolens.ui.*
import com.example.geolens.ui.theme.*

@Composable
fun ProfileScreen(viewModel: ProfileViewModel, stats: NotebookStats, onMuseum: (Boolean) -> Unit,
    onTasks: () -> Unit, onAchievements: () -> Unit, onSettings: () -> Unit, modifier: Modifier = Modifier) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    Page(modifier.background(palette.surfaceContainer)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Title("我的", Modifier.weight(1f))
            Link("设置", onSettings, Mark.Settings)
        }
        Group {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                Box(Modifier.size(52.dp).background(palette.primaryContainer, androidx.compose.foundation.shape.CircleShape),
                    contentAlignment = Alignment.Center) { Glyph(Mark.Hill, 29.dp, palette.primary) }
                Column {
                    Text("野外手记", style = type.titleLarge)
                    Note(if (state.configured && state.preferences.mode == RunMode.ONLINE) "在线观察 · 发送前逐次确认"
                        else "本机识别 · 照片不上传")
                }
            }
            Spacer(Modifier.height(14.dp))
            Notebook(stats, onMuseum, onTasks)
            if (stats.saved > 0) {
                val context = androidx.compose.ui.platform.LocalContext.current
                val summary = "我在 GeoLens 探索了 ${stats.days} 天，记录了 ${stats.saved} 条发现，覆盖 ${stats.categories} 个自然类别，完成 ${stats.completed} 个任务。"
                Spacer(Modifier.height(12.dp))
                Note(summary)
                Link("分享足迹摘要", {
                    val send = android.content.Intent(android.content.Intent.ACTION_SEND)
                        .setType("text/plain").putExtra(android.content.Intent.EXTRA_TEXT, summary)
                    context.startActivity(android.content.Intent.createChooser(send, "分享足迹摘要"))
                }, Mark.Share)
            }
        }
        Group {
            IndexRow(Mark.Book, "自然图鉴", null) { onMuseum(false) }
            HorizontalDivider()
            IndexRow(Mark.Task, "探索任务", null, onTasks)
            HorizontalDivider()
            IndexRow(Mark.Medal, "探索足迹", "已达成 ${state.achievements.count { it.achieved }} 项成就", onAchievements)
        }
        Heading("探索兴趣")
        Group {
            ObservationCategory.entries.filter { it != ObservationCategory.UNKNOWN }.forEachIndexed { index, category ->
                if (index > 0) HorizontalDivider()
                ToggleRow(category.label, category in state.preferences.interests) { viewModel.toggleInterest(category) }
            }
        }
        Note("在本机为你挑选观察任务。")
    }
}

@Composable
private fun Group(content: @Composable ColumnScope.() -> Unit) {
    Column(Modifier.fillMaxWidth().clip(MaterialTheme.shapes.large).background(palette.surface)
        .padding(horizontal = 16.dp, vertical = 12.dp), content = content)
}

@Composable
fun SettingsScreen(viewModel: ProfileViewModel, onBack: () -> Unit, modifier: Modifier = Modifier) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val online = state.preferences.mode == RunMode.ONLINE
    Page(modifier) {
        BackLink(onBack)
        Title("设置")
        Heading("外观")
        Row(Modifier.fillMaxWidth().selectableGroup().background(palette.surfaceContainer, MaterialTheme.shapes.medium)
            .padding(4.dp), verticalAlignment = Alignment.CenterVertically) {
            Appearance.entries.forEach { option ->
                val selected = option == state.preferences.appearance
                val label = when (option) {
                    Appearance.LIGHT -> "浅色"
                    Appearance.DARK -> "深色"
                    Appearance.SYSTEM -> "跟随系统"
                }
                Box(Modifier.weight(1f).clip(MaterialTheme.shapes.medium)
                    .background(if (selected) palette.surface else androidx.compose.ui.graphics.Color.Transparent)
                    .selectable(selected, role = Role.RadioButton) { viewModel.setAppearance(option) }
                    .heightIn(min = FieldSpace.touchTarget), contentAlignment = Alignment.Center) {
                    Text(label, style = type.labelLarge, color = if (selected) palette.primary else palette.onSurface)
                }
            }
        }
        ToggleRow("减少动态效果", state.preferences.reduceMotion, onChange = viewModel::setReduceMotion)
        HorizontalDivider()
        Heading("自然识别")
        ToggleRow("使用在线服务", online) { viewModel.setMode(if (it) RunMode.ONLINE else RunMode.LOCAL) }
        if (!online) Note("本机 AI 可离线初步识别自然景观和常见物体。在线服务可进一步分析并追问。")
        if (online && com.example.geolens.BuildConfig.SERVICE_URL.isNotEmpty()) {
            Note("由 GeoLens 提供在线分析、追问和地貌推演。每次发送前都可以取消。")
            Link(if (state.checking) "正在检查…" else "检查连接", { if (state.canCheck) viewModel.checkConnection() })
            state.message?.let { Notice(it) }
            state.error?.let { Notice(it.fieldMessage, true) }
        } else if (online) {
            Heading("连接方式")
            val direct = state.preferences.usePersonalKey
            Action("使用个人 API Key", { viewModel.choosePersonalKey(true) }, secondary = !direct, enabled = !state.checking)
            Action("自建网关", { viewModel.choosePersonalKey(false) }, secondary = direct, enabled = !state.checking)
            if (direct) {
                PersonalKeySettings(state.configured, viewModel::applyPersonalKey, viewModel::clearPersonalKey)
            } else GatewaySettings(state, viewModel)
            state.message?.let { Notice(it, mark = Mark.Check) }
            state.error?.let { error ->
                Notice(if (direct && error == Failure.INVALID_INPUT)
                    "请粘贴完整的按量付费 API Key。输入框接受千问 AI 平台或阿里云百炼北京地域的密钥。" else error.fieldMessage, true)
            }
        }
        HorizontalDivider()
        Heading("隐私与本地记录")
        Notice("只有确认后才发送去除原始信息的照片副本。附上地点、记录路线和在线发送分别授权。", mark = Mark.Shield)
        Note("图鉴保存在应用的私有空间，不参与系统自动备份。删除发现请在图鉴中确认，相册原图会保留。上传同意和实时定位不会长期保存。")
        TransferPanel()
        PermissionSettings()
    }
}

@Composable
private fun PersonalKeySettings(active: Boolean, onApply: (String) -> Boolean, onClear: () -> Unit) {
    var key by remember { mutableStateOf("") }
    val focus = LocalFocusManager.current
    Note("支持千问 AI 平台（sk-ws-）和阿里云百炼北京地域的按量付费 API Key。调用费用计入你的模型账户。")
    Note(if (active) "API Key 已启用。应用进程结束后需重新输入。" else "请粘贴创建时显示的完整 Key。Key 仅在本次运行中保留。")
    OutlinedTextField(key, { key = it.take(256) }, Modifier.fillMaxWidth(), singleLine = true,
        label = { Text("按量付费 API Key") }, visualTransformation = PasswordVisualTransformation(),
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password))
    Action(if (active) "更新 API Key" else "启用在线识别", {
        if (onApply(key)) {
            key = ""
            focus.clearFocus()
        }
    }, enabled = key.isNotBlank())
    if (active) Link("清除 API Key", { key = ""; onClear() })
}

@Composable
private fun GatewaySettings(state: ProfileUiState, viewModel: ProfileViewModel) {
    Heading("网关连接")
    Note("只使用你信任的 HTTPS 网关。保存时仅检查地址格式，不会尝试连接或上传图片。长期密钥请留在服务端。")
    OutlinedTextField(state.gatewayName, { viewModel.updateGatewayFields(it, state.gatewayUrl) },
        Modifier.fillMaxWidth(), label = { Text("服务名称（选填）") }, singleLine = true)
    OutlinedTextField(state.gatewayUrl, { viewModel.updateGatewayFields(state.gatewayName, it) },
        Modifier.fillMaxWidth(), label = { Text("HTTPS 服务地址") }, singleLine = true)
    Action("保存连接", viewModel::saveGateway, enabled = !state.checking)
    if (state.savedOnline) {
        OutlinedTextField(state.token, viewModel::tokenChanged, Modifier.fillMaxWidth(),
            label = { Text("临时访问凭据（选填）") }, singleLine = true,
            enabled = !state.checking, visualTransformation = PasswordVisualTransformation())
        Note("仅本次运行有效。请使用网关凭据，切勿输入模型密钥。留空提交可清除凭据。")
        Action("使用临时凭据", viewModel::useToken, secondary = true, enabled = !state.checking)
        Note("检查时只向 ${state.preferences.gatewayUrl} 发送请求编号、语言和已启用的凭据。不会上传照片或调用模型。")
        Action(if (state.checking) "正在检查…" else "检查连接", viewModel::checkConnection, enabled = state.canCheck)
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
        Note("只统计关联真实发现的正式任务。演示任务和演示发现不计入成就。")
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
