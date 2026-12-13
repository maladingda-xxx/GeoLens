# Phase 0 Research: GeoLens 野外探索原型

调研范围：现有项目、Android 工具链、关键集成和可演示性。这里记录设计决策，不把文档、缓存或候选版本视作构建通过。

## R1. 保留脚手架与现有工具链

- **Decision**：以当前 `app`、`com.example.geolens`、版本目录、Windows Wrapper 和现有 SDK/JDK 为基线；新增依赖集中锁定在版本目录。实现先验证原始脚手架，再逐步加入模块和依赖。
- **Rationale**：脚手架已有 Compose 与测试入口；先建立基线，可把既有版本/仓库问题与增量实现失败区分开。具体依赖决策与待运行验证见本文件末尾。
- **Alternatives considered**：另建工程、全量升级工具链或更换全局仓库。不采用：会改变已准备的本地环境，也会掩盖原始构建的基线问题。

## R2. 三个模块，按用户流程组织界面

- **Decision**：`:app` 管 Android UI、权限请求、路由和 ViewModel；`:core:domain` 放纯 Kotlin 领域模型、验证、规则和接口；`:core:data` 实现媒体、位置、Room、AI 网关和离线样例。应用为唯一装配点。
- **Rationale**：科学分级、轨迹分段和任务规则可脱离 Android 测试；减少功能间耦合。镜头、时光机和图鉴可共享同一份发现快照而不互相引用页面实现。
- **Alternatives considered**：单模块包分层简单，但框架依赖边界较难检查；五个独立功能模块与 DI 框架会带来当前原型不需要的拆分成本。

## R3. AI 网关、固定样例与证据来源

- **Decision**：App 只调用自有 `v1` HTTPS 网关契约，不写死模型厂商。默认本地 Mock；有有效配置、获用户同意才调用在线路径。开发可用测试服务器验证契约；真实模型验收依赖用户已授权、遵循契约的网关，不创建托管资源。探索 Agent 是由用户控制的任务建议流程，不是有设备工具权限的自主代理。
- **Rationale**：同一领域契约下可以离线完整演示；在服务端保管模型密钥，用户可替换供应商。使用唯一请求标识、取消信号和显式错误，避免旧结果覆盖已换图的会话；未经核实的模型解释不能变成事实。
- **Alternatives considered**：把厂商密钥装进 APK 或交给手机直接调用，违反保密约束；接入通用托管 Agent/付费地图服务会扩大权限与成本；只做 Mock 则无法满足在线契约。
- **证据策略**：应用维护少量经过内容审阅的事实条目，包含规范描述、书目或链接。从 USGS、NPS 或相应地学机构整理来源时逐条核对。在线结果只可引用已有条目 ID；应用以条目原文展示事实。当前照片推演出的地点历史单独显示为推测；无证据时不生成精确时间。不要把能打开的任意网址当作已核实证据。
- **参考**：[Retrofit 声明与请求](https://square.github.io/retrofit/)、[OkHttp 项目文档](https://square.github.io/okhttp/)。

## R4. 地质交互与付费服务的边界

- **Decision**：时光机采用 Compose Canvas 上的二维地质剖面。用阶段提示选择有限的剖面形态，插值和稳定颗粒解释侵蚀、抬升或沉积；相邻阶段用单一播放头关联。固定证据说明不随插画滚走，可拖动，也可逐步跳转。地图采用本地坐标示意图，带方向、尺度和可点选发现；明确不做导航，不配置外部底图即可完成首发验收。
- **Rationale**：动态图有因果提示，不要求每次识别联网生成图像，也不让自由生成绘制指令带来闪烁或非法输入。地图能在无网时联动位置、任务和图鉴，也不会向地图厂商发用户位置。
- **Alternatives considered**：视频循环难以交互，AR 或 3D 引擎成本高，任意生成的插画无法保证地质可信。在线底图未作为首发依赖，未来可在用户同意下增加。
- **参考**：[Compose 绘图概览](https://developer.android.com/develop/ui/compose/graphics/draw/overview)、[Compose 无障碍语义](https://developer.android.com/develop/ui/compose/accessibility/semantics)。

## R5. 图片导入、持久化与前台定位

- **Decision**：用 CameraX 的 `Preview` / `ImageCapture`，在 Compose 内呈现并随镜头页面释放；系统 Photo Picker 只取单张照片，不请求整库权限，不启用实时图像分析或视频。导入后检查实际图像与体积，校正方向并重编码，建立应用私有草稿；显式归档，不依赖相册 URI。
- **Rationale**：这样可提供真正的应用内取景，允许用户只共享选中图片，并在原图不可读时离线重开图鉴。系统选图可能提供云端项目，断网验收应使用内置或设备本地样例。上传只读重编码副本，无源文件名或 EXIF/GPS。
- **Alternatives considered**：启动外部相机不满足内置实时取景；只保存 URI 会受到授权、原图变更和云端可用性的影响。不使用整库权限或公开图片目录。
- **Decision**：前台定位使用 Android `LocationManager` / AndroidX 兼容层，不依赖 Google Play 服务。一次性定位、给发现附地点、持续记录和外发同意分别触发。轨迹录制可随 App 在五个入口间切换，任何入口都显示录制状态和停止操作；离开 App 前台、锁屏或失去定位时注销回调、封段，返回后由用户恢复，不发起后台服务。记录线路要求精确定位与有效点；仅近似定位时只提供带精度说明的当前位置。
- **Rationale**：运动轨迹服务徒步，切到镜头时仍处于前台且可见记录状态；失权与迟到回调通过会话校验处理。参数从 5 秒更新目标、有效点龄 ≤ 20 秒、误差 ≤ 50 米、30 秒无有效点暂停开始，须在实机走查中调整，不伪造或跨断点补画。
- **备份边界**：现有 Manifest 允许备份，旧、新规则均为脚手架。实现必须修订 `allowBackup`、旧系统 `fullBackupContent` 和新版 `dataExtractionRules`（云备份、设备间迁移均排除实际数据域）；媒体归档使用内部不备份目录。不能认为 `allowBackup=false` 就验证了所有厂商的迁移行为。
- **参考**：[CameraX 架构](https://developer.android.com/media/camera/camerax/architecture)、[系统照片选择器](https://developer.android.com/training/data-storage/shared/photo-picker)、[应用专属存储](https://developer.android.com/training/data-storage/app-specific)、[自动备份](https://developer.android.com/identity/data/autobackup)、[运行时定位权限](https://developer.android.com/develop/sensors-and-location/location/permissions/runtime)、[LocationManagerCompat](https://developer.android.com/reference/androidx/core/location/LocationManagerCompat)。

## R6. 依赖候选与兼容性验证门槛

- **Decision**：暂不更换 AGP `9.5.3`、Gradle `9.6.0`、Kotlin Compose 插件 `2.2.10` 与 JDK 25。SDK 的 API 37 平台和 `36.0.0` Build Tools 已在本机。现有 Android 模块保持 AGP 的 Kotlin 集成；领域 JVM 模块对齐 Kotlin 版本和 Java 11 字节码目标。首先构建原有脚手架，再按下表逐组解析和锁定候选。
- **Rationale**：本地 AGP `.module` 明确请求 KGP `2.2.10` 和 KSP `2.2.10-2.0.2`；Lifecycle 的本地元数据与 Compose BOM 有已知传递版本差异，编译目标之外还要核查完整运行时依赖图。
- **Alternatives considered**：升级全套工具链、强压所有 Compose 依赖到 BOM 版本、同时更改 JDK 与 KSP；这些做法会增加变量。只有构建或运行时元数据给出明确冲突时，才按最小范围统一版本，不绕过编译或依赖检查。

| 边界 | 首选集成候选 | 依据与验证 |
| --- | --- | --- |
| 相机 | CameraX `1.6.2`：`camera-camera2`、`camera-lifecycle`、`camera-view` 同版 | [CameraX 发行记录](https://developer.android.com/jetpack/androidx/releases/camera#1.6.2)；用 PreviewView 集成 Compose。核查 AAR 和实体预览、切页释放、拍照行为。 |
| 归档 | Room `2.8.5` 的 `room-runtime` / `room-compiler`，KSP2 `2.2.10-2.0.2` | [Room 发行记录](https://developer.android.com/jetpack/androidx/releases/room)及本地 AGP 插件元数据。先验证最小实体生成 `*_Impl`、导出 schema v1，再加完整数据库。优先用处理器 schema 参数，避免新插件变量。 |
| 状态与界面 | 现有 Compose BOM `2026.02.01` 与 Material 3；Lifecycle 同锁 `2.11.1`，加入 `lifecycle-runtime-compose` 及所用 ViewModel 依赖；Coroutines `1.9.0`（JVM / Android / Test 按需） | 缓存 Lifecycle 模块请求 Compose Runtime `1.11.0`，而 BOM POM 的 Runtime 为 `1.10.4`；不能假定实际解析就是其一。检查最终选版和 Compose 构建/真机表现，不强压降级；若冲突再统一成验证过的组合。 |
| 网络 | Retrofit `3.0.0`、同版 `converter-gson`，OkHttp `4.12.0` 作为首次集成基线，测试中使用同版 MockWebServer | [Retrofit 3.0.0 发行记录](https://github.com/square/retrofit/releases/tag/3.0.0)包含 OkHttp 版本依据。显式领域校验，不能只依赖 JSON 反序列化。从实际解析图确认版本，正式外发前核对维护与安全公告。 |

工具链参考：[AGP 9.5 兼容矩阵](https://developer.android.com/build/releases/agp-9-5-0-release-notes)、[Gradle JVM 兼容矩阵](https://docs.gradle.org/current/userguide/compatibility.html)、[KSP 版本](https://github.com/google/ksp/tree/2.2.10-2.0.2)。本地已有部分 Lifecycle 和 Coroutines 缓存；相机、Room/KSP、网络库的完整依赖解析和候选组合尚未运行。实现首先验证基线；其次用最小 Room/KSP 组合编译；然后用 Gradle `dependencyInsight` 和构建验证新增依赖，对体量、最低 SDK 或安全公告有冲突的依赖单独处理。无真机不阻塞这些本地检查。
