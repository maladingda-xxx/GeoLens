package com.example.geolens.feature.profile

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.*
import androidx.compose.ui.unit.dp
import com.example.geolens.GeoLensApplication
import com.example.geolens.data.discovery.NotebookTransfer
import com.example.geolens.ui.*
import kotlinx.coroutines.*

@Composable
internal fun TransferPanel() {
    if (android.os.Build.VERSION.SDK_INT < 26) return
    val app = LocalContext.current.applicationContext as GeoLensApplication
    val scope = rememberCoroutineScope()
    var show by remember { mutableStateOf(false) }
    var password by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    var message by remember { mutableStateOf<String?>(null) }
    fun transfer(uri: Uri?, exporting: Boolean) {
        val pass = password.toCharArray()
        password = ""
        if (uri == null) { pass.fill(' '); return }
        if (pass.size < 10) { message = "请重新输入口令并选择文件。"; return }
        busy = true
        message = null
        scope.launch {
            try {
                val count = withContext(Dispatchers.IO) {
                    val service = NotebookTransfer(app, app.graph.discoveries)
                    if (exporting) requireNotNull(app.contentResolver.openOutputStream(uri, "wt")).use {
                        service.export(it, pass)
                    } else requireNotNull(app.contentResolver.openInputStream(uri)).use { service.restore(it, pass) }
                }
                message = if (exporting) "已导出 $count 条记录。" else "已补充 $count 条记录，已有记录未改动。"
            } catch (cancelled: CancellationException) { throw cancelled }
            catch (_: Exception) {
                message = if (exporting) "导出未完成，请检查可用空间与记录数量，勿使用不完整的副本。"
                    else "未能恢复，请检查口令、文件完整性与剩余空间。"
            } finally { pass.fill(' '); busy = false }
        }
    }
    val create = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/octet-stream")) { transfer(it, true) }
    val open = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { transfer(it, false) }
    Link(if (show) "收起图鉴迁移" else "迁移图鉴", { if (!busy) { show = !show; password = "" } }, Mark.Book)
    if (show) {
        Note("可选择本机或系统文件选择器中的云盘。加密副本含照片、分析、问答、演变和收藏，不含位置字段、路线或演示。恢复只添加缺少的记录。")
        Note("支持 1 至 500 条，最多 512 MiB。请妥善保存口令，丢失后无法找回。")
        OutlinedTextField(password, { password = it.take(128) }, Modifier.fillMaxWidth(), singleLine = true,
            label = { Text("副本口令，至少 10 位") }, visualTransformation = PasswordVisualTransformation(),
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password), enabled = !busy)
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Action("加密导出", { create.launch("GeoLens-" + System.currentTimeMillis() + ".gls") },
                Modifier.weight(1f), enabled = !busy && password.length >= 10)
            Action("合并副本", { open.launch(arrayOf("*/*")) }, Modifier.weight(1f), secondary = true,
                enabled = !busy && password.length >= 10)
        }
        if (busy) Note("正在处理，请保持此页面打开。")
        message?.let { Notice(it) }
    }
}
