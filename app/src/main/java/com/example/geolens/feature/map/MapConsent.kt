package com.example.geolens.feature.map

import android.content.Context
import android.os.Build
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalUriHandler
import com.amap.api.maps.MapsInitializer
import com.amap.api.services.core.ServiceSettings
import com.example.geolens.BuildConfig
import com.example.geolens.ui.Link
import com.example.geolens.ui.Note

internal val amapAvailable: Boolean
    get() = BuildConfig.HAS_AMAP && Build.SUPPORTED_ABIS.any { it == "arm64-v8a" || it == "armeabi-v7a" }

internal fun enableMapServices(context: Context) {
    MapsInitializer.updatePrivacyShow(context, true, true)
    MapsInitializer.updatePrivacyAgree(context, true)
    ServiceSettings.updatePrivacyShow(context, true, true)
    ServiceSettings.updatePrivacyAgree(context, true)
    MapsInitializer.setProtocol(MapsInitializer.HTTPS)
    MapsInitializer.setNetWorkEnable(true)
    ServiceSettings.getInstance().setProtocol(ServiceSettings.HTTPS)
}

internal fun revokeMapConsent(context: Context) {
    MapsInitializer.setNetWorkEnable(false)
    MapsInitializer.updatePrivacyAgree(context, false)
    ServiceSettings.updatePrivacyAgree(context, false)
}

@Composable
internal fun MapConsent(onAmap: () -> Unit, onOsm: () -> Unit, onDismiss: () -> Unit) {
    val browser = LocalUriHandler.current
    AlertDialog(onDismissRequest = onDismiss, title = { Text("加载在线底图？") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                if (amapAvailable) {
                    Text("高德地图提供街道、卫星影像和周边搜索。北京高德图强科技有限公司的地图和搜索 SDK 会处理设备、网络及 Wi-Fi 信息和地图可见区域，可能涉及位置信息。搜索时还会发送关键词和地图中心。")
                    Link("高德地图开放平台隐私权政策", {
                        runCatching { browser.openUri("https://lbs.amap.com/home/privacy/") }
                    })
                }
                Note("OpenStreetMap 按可见区域请求街道地图，可能透露所查看的地点。")
                Note("选择会保存在本机。可在地图页点「切换离线」关闭对应服务。")
                if (amapAvailable) Link("仅使用 OpenStreetMap", onOsm)
            }
        },
        confirmButton = {
            if (amapAvailable) TextButton(onAmap) { Text("同意并开启高德") }
            else TextButton(onOsm) { Text("开启在线地图") }
        },
        dismissButton = { TextButton(onDismiss) { Text("保留离线") } })
}
