# GeoLens 实施与验收记录

## T001 · 原始脚手架基线

- 环境：Windows 11；现有 JDK 25（`JAVA_HOME`）、Gradle Wrapper 9.6.0、AGP 9.5.3、Android SDK `android-37.0` 平台。未修改全局设置，未安装模拟器或系统镜像。
- **失败（离线缓存缺失）**：`gradlew.bat --offline :app:assembleDebug :app:testDebugUnitTest`。配置缓存报告的直接原因是无法解析 `com.android.tools.build:aapt2:9.5.3-16666295`；Gradle 在执行编译与测试任务前退出。这不是已确认的源码或配置缓存兼容错误。
- **未运行（真机）**：`adb devices -l` 没有列出设备；未安装 APK、未执行设备测试。

- **通过（原始工程，允许从现有 Maven 仓库获取依赖）**：`gradlew.bat :app:assembleDebug :app:testDebugUnitTest`，43 个任务执行成功，样板 JVM 测试 1/1；生成的是原始脚手架 APK，不是 GeoLens 原型。

## T002–T004 · 模块与 Room 探针

- **失败（初选 KSP 兼容性）**：新增三模块与 Room 2.8.5 后，KSP `2.2.10-2.0.2` 将生成目录接到 `kotlin.sourceSets`。AGP 9.5.3 的内置 Kotlin 不接受这个接入方式，`projects` 在配置 `:core:data` 时失败，独立编译探针也未通过。
- 复核 [AGP 内置 Kotlin 迁移文档](https://developer.android.com/build/migrate-to-built-in-kotlin) 与 [KSP 接入文档](https://developer.android.com/build/migrate-to-ksp) 后，只改 KSP 候选为 `2.3.4`，保留 AGP/Kotlin/JDK 和现有检查；通过项目配置和代码生成验证，不设置 `android.disallowKotlinSourceSets=false`。

- **通过（T004 源配置检查）**：XML 解析确认相机可选、相机与前台定位和联网为唯一显式权限、禁止明文 HTTP，旧版备份及新版云备份／设备迁移都排除私有数据域。待合并 Manifest 与真机分别复核；未实测厂商迁移。
- **通过（T002、T003）**：`gradlew.bat projects :core:data:compileDebugKotlin :app:processDebugMainManifest` 使用 KSP `2.3.4` 成功（13 个任务）；Gradle 识别 `:app`、`:core:domain`、`:core:data`，实际生成并编译 `RoomSmoke_Impl` 和 `RoomSmokeDao_Impl`，导出 v1 JSON（单表 `RoomSmokeRow`）。验证后移除了临时源文件与临时 schema。没有把探针作为产品数据表。
- **通过（T004 合并清单，未加入 CameraX 的首轮）**：minSdk 24、targetSdk 37、相机可选、四条应用权限、HTTP 禁用和备份排除配置均保留；合并额外出现 AndroidX 自用的应用签名级广播权限。未见整库读取、后台位置或定位服务权限；尚未做真机权限与迁移测试。

## T005 · 依赖与三模块构建基线

- **通过**：`gradlew.bat :app:assembleDebug :core:domain:test :core:data:testDebugUnitTest :app:testDebugUnitTest`。领域、数据模块尚无测试源码，本次实际执行 1 个原有 App 样板单测通过。Debug APK 仍为脚手架，并非 MVP。
- **通过（解析）**：`:app:dependencyInsight --configuration debugRuntimeClasspath --dependency androidx.compose.runtime` 最终选择 Compose Runtime `1.11.0`，未强压至 BOM 所列 `1.10.4`。`:app:dependencies --configuration debugRuntimeClasspath` 确认 CameraX `1.6.2`、Lifecycle `2.11.1`、Coroutines `1.9.0`、Retrofit `3.0.0`、OkHttp `4.12.0` 实际入图。另加入 AndroidX ExifInterface `1.4.1` 用于图片方向与 Gson `2.11.0` 的严格 JSON 解析。
- **合并清单复核**：新增依赖解析后多出普通权限 `ACCESS_NETWORK_STATE`。依然没有整库读取、后台定位、定位前台服务或必需相机声明；厂商备份／迁移行为未实测。已确认构建没有重新生成 Room 临时探针。

## T006–T062 · 实现与 JVM 验证（2026-12-12）

- **通过（共享基础）**：`:core:domain:test` 实际执行 13 项：UUID 规范化、请求代数与三元匹配、坐标范围、演变 3–8 阶段/顺序/年代/事实 ID、任务证据与成就去重、轨迹有效点/断段/经度环绕，全部通过。
- **通过（镜头 HTTP 契约）**：`:core:data:testDebugUnitTest` 实际执行 18 项，全部通过。覆盖 HTTPS 根校验、256 KiB 解压后限幅、严格 JSON/重复字段/回显、单次授权、重定向和重试不重发、45 秒操作截止语义、两轮问答历史最多 8 条、在线任务只发送逐项授权字段、演变未知事实拒绝。
- **通过（App JVM）**：`:app:testDebugUnitTest` 实际执行 11 项，全部通过。覆盖两轮镜头问答、拒绝与取消、取消后迟到回复不覆盖、失败保留成功内容、导航恢复与返回关系、切换模式/接收方使授权失效、HTTPS 格式拒绝。
- **仅静态/单测覆盖，未实际 Android 运行**：Room DAO 与归档、CameraX 预览/拍照、系统 Photo Picker、单次定位、前台轨迹订阅、Compose 布局/读屏/大字体、媒体编解码。已编写 `DiscoveryArchiveTest` 与 `TrackPersistenceTest`，并实际编译 Android 测试源码；本机 `adb devices -l` 没有设备，**未执行真机 instrumentation**。
- **发现并修复**：AGP 9.5.3 内置 Kotlin 与初选 KSP `2.2.10-2.0.2` 的生成目录接入不兼容，改用 KSP `2.3.4` 后通过；Android 私有文件 API `unlink` 不可用，改为 `Os.remove`；本地 HTTPS MockWebServer 的 `localhost` 名称解析被系统 hosts 映射，测试证书增加对应 SAN 后通过；测试自身一个不稳定的 400 ms 截止已放宽，并把超时断言拆到专用短截止客户端。
- **未执行**：T024 的设备取景/导入、T032 的 UI 拖动/逐步操作、T033/T049 的 instrumented Room 测试、T040 的 10 条档案重启与 3 次重复保存、T047 的 UI 任务回链、T055 的实体手机徒步、T060 的五入口真实点击、T061 的户外对比度与大字体走查、T064 的真实在线网关、T065 的 5 位首次使用者。

## T063 · 最终构建与出站审查（2026-12-12）

- **通过**：`gradlew.bat assembleDebug :core:domain:test :core:data:testDebugUnitTest :app:testDebugUnitTest :core:data:compileDebugAndroidTestKotlin :app:compileDebugAndroidTestKotlin` 成功；92 个任务完成。APK 为 `app/build/outputs/apk/debug/app-debug.apk`，约 17.7 MiB，SHA-256 `2f4a5c64e1612b4bcd6f65a2795e669271bb55520f315de55b4dd29ad73a595b`。
- **通过（测试）**：42 项 JVM 测试，0 失败：domain 13、data 18、app 11。Android instrumentation 源码已编译，但因为无连接设备，**未运行任何 connected 测试**。
- **通过（APK 静态检查）**：包名 `com.example.geolens`，minSdk 24、target/compile 37；权限只有相机、粗略/精确前台位置、网络及 AndroidX 应用内广播签名权限；三处相机特性都非安装前置；`allowBackup=false`、明文 HTTP 禁用；APK 内含四类观察示意图、两组演变、事实和任务模板。
- **通过（代码审阅与竞态保护）**：`core/data` 与 `core/domain` 及 `app` 主源码中未发现 `Log`、`println`、`printStackTrace`；Bearer 值只在 `GatewaySession` 内存字段与请求头使用，不写数据库或偏好；传输层不允许重定向、自动重试或明文 HTTPS。归档保存与启动孤儿文件清理共用互斥锁，避免刚写入、尚未提交数据库的照片被回收。
- **未执行（设备）**：`adb devices -l` 返回空设备列表；未安装 APK、未运行 CameraX、Photo Picker、定位、轨迹、Room instrumented、备份迁移、读屏/大字体或户外走查。
- **未执行（在线与用户）**：没有获授权的真实多模态网关、测试图片或接收方，T064 不执行；没有 5 位首次体验者，T065 不执行。本地 HTTPS MockWebServer 通过只证明客户端传输契约，不证明模型识别质量。


## T066 · 需求与验收汇总

**范围区分**：构建、JVM 测试、静态 APK 检查、Android 测试源码编译均有实际证据；UI 点击、相机、定位、Room instrumented、真实在线和参与者验收没有设备/授权，不能记为通过。

| 需求 | 实现检索点 | 已实际验证 | 未执行 |
| --- | --- | --- | --- |
| FR-001 五入口 | `GeoLensRoot.kt`、`GeoLensBottomBar.kt`、`NavStateTest` | 导航状态 JVM 测试、编译 | 真机切换与单手可达 |
| FR-002 三种镜头输入 | `LensImageInput.kt`、`CameraInput.kt`、`PhotoPickerInput.kt` | 编译、权限拒绝状态测试 | 实际取景、系统选图 |
| FR-003 四类分析 | `ObservationCategory`、`MockObservationAi`、`ObservationGatewayTest` | 四类资产静态检查、HTTP 字段测试 | 真实模型结果 |
| FR-004 进度/取消/恢复 | `LensViewModel`、Lens 状态测试 | 取消迟到回复、失败保留结果 | 真机动态扫描与页面恢复 |
| FR-005 两轮追问/隔离 | `ObservationGateway`、`LensViewModelTest` | 两轮问答、8 轮历史、换图隔离单位测试 | 实际 UI 追问 |
| FR-006 无配置 Mock | `GatewaySession` 默认 DEMO、`MockObservationAi` | 授权前置测试、编译 | 真机零外发流量检查 |
| FR-007 在线结构化演变 | `EvolutionGatewayTest` | 事实 ID、缺证据、超时 | 真实网关 |
| FR-008 三阶段时光机 | `EvolutionValidationTest`、两组 JSON、`TimelineScreen` | 领域规则、两组样例静态校验 | 拖动/逐步/减动效 UI |
| FR-009 保存与幂等 | `DiscoveryRepository`、`DiscoveryArchiveTest` | 源码编译；instrumented 未运行 | 3 次保存/断网重开 |
| FR-010 图鉴筛选/收藏/删除 | `MuseumViewModel`、`MuseumScreen` | 编译 | 重启与删除 UI |
| FR-011 任务建议 | `LocalMissionSuggestions`、`MissionGatewayTest` | 本地逻辑编译、字段授权测试 | 真实在线建议与 UI 回链 |
| FR-012 任务证据/成就 | `MissionRulesTest` | 证据资格、去重、成就测试 | 真机关联与重启 |
| FR-013 本地地图 | `FieldMapCanvas`、`MapScreen` | 编译 | 真机平移/缩放/点选 |
| FR-014 前台轨迹 | `TrackRulesTest`、`ForegroundLocationFeed` | 点龄/误差/断段/投影测试 | 实体步行、锁屏/撤权 |
| FR-015 我的/偏好 | `ProfileStateTest`、`ProfileScreen` | 模式/接收方失效授权测试 | 真机重启后兴趣保留 |
| FR-016 出站告知与最小化 | `GatewayTransportTest`、`ObservationGatewayTest`、`MissionGatewayTest`、`SaveDiscoverySheet` | 字段最小化/无元数据/HTTPS 测试 | 真实发送与接收方 |
| FR-017 视觉与无障碍 | `FieldTheme`、各页面文本标签 | 主题色对比脚本、编译 | 户外强光、读屏、大字体、单手走查 |

- **SC-001、SC-003、SC-007**：没有 5 位首次使用者或实体手机，未执行。
- **SC-002**：只有本地契约/静态素材验证，真实四类图片和在线追问未执行。
- **SC-004**：instrumented 测试源码已编写并编译，未运行；10 条档案与断网重启未执行。
- **SC-005**：异常恢复状态在单元测试和代码中覆盖，真实 5 种场景与零外发流量未在设备执行。
- **SC-006**：轨迹证据规则测试通过；真实任务、真实步行和停止后零增长未执行。

**当前结论**：可编译、可打包的五入口原型已生成，核心领域和 HTTP 契约的 42 项 JVM 测试全部通过；但真机运行、真实在线、备份迁移和用户验收均为未执行，不能称为已完成全部验收的 MVP。
