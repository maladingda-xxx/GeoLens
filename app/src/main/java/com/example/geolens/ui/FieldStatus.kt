package com.example.geolens.ui

import com.example.geolens.data.ai.GatewayReceiver
import com.example.geolens.domain.Failure
import com.example.geolens.domain.Source

internal val GatewayReceiver.recipientDisclosure: String
    get() = directServiceName?.let { "接收方  $it\n$root\n调用费用计入你的模型账户。" }
        ?: "接收方  $root\n网关会把获准发送的内容交给模型处理。"

internal val Source.fieldLabel: String
    get() = when (this) {
        Source.MOCK -> if (com.example.geolens.BuildConfig.LAB) "MOCK / 演示" else "科普演示"
        Source.LOCAL -> "本机 AI · 初步判断"
        Source.ONLINE -> "在线 / 观察建议"
    }

internal val Failure.fieldMessage: String
    get() = when (this) {
        Failure.CANCELLED -> "操作已取消。"
        Failure.DENIED -> "系统权限未授予或已撤回。可检查权限后再试。"
        Failure.LOCATION_DISABLED -> "系统定位已关闭。已保存的记录仍可查看。"
        Failure.LOCATION_UNAVAILABLE -> "没有得到可用定位。可到信号较好的地方重试。"
        Failure.TIMEOUT -> "本次等待超时。可重试，不会清除已有结果。"
        Failure.CAMERA_UNAVAILABLE -> "相机暂时不可用或被占用。可以导入照片。"
        Failure.INVALID_IMAGE -> "无法读取图片。请重新选择本机照片。"
        Failure.IMAGE_TOO_LARGE -> "图片超出可处理大小。请裁剪后重新选择。"
        Failure.STORAGE -> "未能写入设备存储。请检查可用空间后重试。"
        Failure.NOT_FOUND -> "找不到该记录或本地照片。"
        Failure.INVALID_INPUT -> "输入不符合要求，请检查后重试。"
        Failure.BUSY -> "正在处理另一个操作。"
        Failure.NOT_CONFIGURED -> "尚未连接在线服务。请前往「我的」中的设置，或使用本机识别。"
        Failure.CONSENT_REQUIRED -> "请重新确认发送内容和接收方。"
        Failure.AUTHORIZATION -> if (com.example.geolens.BuildConfig.SERVICE_URL.isNotEmpty())
            "在线服务暂时无法授权，请稍后重试或改用本机识别。"
        else "服务拒绝了请求，请在设置中检查 API Key 或网关凭据。"
        Failure.RATE_LIMITED -> "请求频繁或已达使用限额，请稍后重试。"
        Failure.INSUFFICIENT_EVIDENCE -> "现有线索不足。可保留观察、补拍，或另开通用演示。"
        Failure.INVALID_RESPONSE -> "未收到完整有效的回答。已有结果已保留。"
        Failure.LOCAL_MODEL -> "本机模型暂时不可用，请重试或在设置中启用在线识别。"
        Failure.NETWORK -> "未能完成连接。请检查网络后手动重试。"
    }
