---
description: GeoLens 野外探索原型按用户故事拆分的实施与验收任务
---

# Tasks: GeoLens 野外探索原型

**Input**: [功能规范](spec.md)、[技术计划](plan.md)、[调研](research.md)、[数据模型](data-model.md)、[页面契约](contracts/ui.md)、[AI 网关契约](contracts/ai-gateway.md)、[验证指南](quickstart.md)、[项目宪章](../../.specify/memory/constitution.md)。

**Prerequisites**: 使用现有 Windows 工具链；不重新初始化工程，不启用模拟器，不更改全局配置。`[P]` 表示完成注明的共同前置后，可以和指定的不同文件任务并行，不表示必须委派。`[USn]` 对应规范中的用户故事。除链接外，任务中的文件路径均相对于工程根目录；不存在的源码路径是实施目标。

**Tests**: 规范要求验证关键状态、数据与契约。先写针对行为的检查，用最小可编译接口让测试因未实现行为而失败，再实现并重跑。真机、真实在线及参与者验收与 JVM 测试分开；受条件阻塞的任务保持未勾选并记录原因，不拿 Mock、桩或静态审阅代替。

## Phase 1: Setup（脚手架与依赖基线）

**Purpose**: 确认现有工具链后按组解析依赖，先隔离 Room 代码生成风险。

- [X] T001 记录未修改脚手架的 `gradlew.bat --offline :app:assembleDebug :app:testDebugUnitTest` 结果和已有 JDK/SDK/Wrapper，在 `specs/001-field-exploration/validation.md` 区分缺缓存、仓库与编译问题；不改全局配置，不安装模拟器或系统镜像。
- [X] T002 在 `settings.gradle.kts`、`build.gradle.kts`、`gradle/libs.versions.toml`、`core/domain/build.gradle.kts`、`core/data/build.gradle.kts`、`app/build.gradle.kts` 接入 `:app → :core:data → :core:domain` 及 `:app → :core:domain`，保留 minSdk 24、编译/目标 API 37 和 Java 11 字节码目标；先只加入 Room/KSP 集成候选（2.8.5、2.2.10-2.0.2）。
- [X] T003 [P] 在 `core/data/src/main/kotlin/com/example/geolens/data/roomcheck/RoomSmoke.kt` 临时定义最小实体与 DAO 验证 Room 生成，实际编译 `:core:data` 并确认 `*_Impl` 与 schema 导出；验证后移除临时探针和相应临时 schema，在 `specs/001-field-exploration/validation.md` 记录结果，不让它成为产品数据表。
- [X] T004 [P] 在 `app/src/main/AndroidManifest.xml`、`app/src/main/res/xml/backup_rules.xml`、`app/src/main/res/xml/data_extraction_rules.xml` 配置相机非安装前置、运行时相机/前台位置权限、联网声明与明文限制；不申请整库读取、后台定位和定位前台服务权限；显式排除数据库及日志文件、偏好和媒体的云备份与设备迁移。
- [X] T005 在 `gradle/libs.versions.toml`、`app/build.gradle.kts`、`core/data/build.gradle.kts`、`core/domain/build.gradle.kts` 按调研逐组锁定 CameraX 1.6.2、Lifecycle 2.11.1、Coroutines 1.9.0、Retrofit 3.0.0/OkHttp 4.12.0 等候选，检查 Compose Runtime/BOM 等解析冲突；验证 Debug 构建与单测入口，将实测选版写入 `specs/001-field-exploration/validation.md`。

**Checkpoint**: 工具链与依赖解析可复现；无真机不阻塞本阶段。

## Phase 2: Foundational（共享基础，阻塞故事实现）

**Purpose**: 建立不依赖具体页面的类型、数据保存、媒体与传输边界，提供导航和测试底座。

- [X] T006 [P] 在 `core/domain/src/main/kotlin/com/example/geolens/domain/Foundation.kt` 定义稳定 UUID、UTC 时间、来源/运行模式、可失败结果、取消语义及递增请求代数；保持纯 Kotlin，不引用 Android、Room 或 HTTP 类型。
- [X] T007 [P] 在 `app/src/main/java/com/example/geolens/navigation/Routes.kt` 与 `app/src/main/java/com/example/geolens/navigation/NavState.kt` 建立五一级入口和可保存路线栈，以 ID 参数区分会话、样例、任务、发现；处理系统返回、重复跳转及无效 ID，不在状态或路由中传图片、位置对象或令牌。
- [X] T008 [P] 在 `core/data/src/main/kotlin/com/example/geolens/data/db/GeoLensDatabase.kt`、`core/data/src/main/kotlin/com/example/geolens/data/db/Records.kt` 和 `core/data/schemas` 建立最终 Room v1 表、索引、约束及 schema 导出：`discoveries` 有类别、模式、收藏、时间和成对地点字段，`discovery_turns(discoveryId, ordinal)` 有父项，`missions`、`mission_evidence`、`tracks`、`track_points` 独立；外键支持发现删除时清证据、路线删除时级联清点；不启用破坏性回退。
- [X] T009 在 `core/data/src/main/kotlin/com/example/geolens/data/location/CurrentLocationReader.kt` 实现用户发起才执行的可取消单次定位，区分权限、关闭定位、近似、超时和无结果；遵守「纬度范围 `[-90, 90]`、经度 `[-180, 180]`，过滤非有限值和陈旧结果；仅近似定位显示精度范围」，不得把授权视为附地点、录制或外发许可。
- [X] T010 在 `core/data/src/main/kotlin/com/example/geolens/data/ai/GatewayTransport.kt` 与 `core/data/src/main/kotlin/com/example/geolens/data/ai/GatewaySession.kt` 实现 HTTPS 配置及延迟装配、取消与截止、256 KiB 解包上限、版本/UUID 回显检查、显式错误和禁止跨源重定向/自动重放；凭据与按用途/图库会话/接收方绑定的同意只留进程内，不记录敏感内容、不自动探测网关，未配置不创建联网路径。
- [X] T011 [P] 在 `core/data/src/main/kotlin/com/example/geolens/data/media/DraftImageStore.kt` 实现私有临时文件、有界读取与实际图像校验，应用方向后重编码为长边 ≤ 1600 px、编码 ≤ 2 MiB 的 JPEG；不复制 EXIF/GPS/XMP、原名或 URI；区分取消、坏图、失权和空间不足。
- [X] T012 [P] 在 `app/src/main/java/com/example/geolens/ui/theme/FieldTheme.kt`（保留脚手架原文件）建立森林、岩石、暖白、琥珀色与字阶/间距令牌、夜间和减动效入口；保留可读语义与 48 dp 触点目标，不引入模板化卡片或紫蓝渐变。
- [X] T013 在 `app/src/main/java/com/example/geolens/GeoLensApplication.kt`、`app/src/main/java/com/example/geolens/AppGraph.kt`、`app/src/main/AndroidManifest.xml` 装配单一数据库、应用私有存储、协程调度和可替换的模式/服务提供者，注入测试替代依赖；核查 Room schema 与合并 Manifest，避免在应用启动时采集位置或发请求。

**Checkpoint**: 数据和运行边界可注入测试，各故事可用受控样例独立验证。

## Phase 3: User Story 1 — 从取景到可追问的识别结果 (Priority: P1)

**Goal**: 三种图像入口、可取消分析、四类观察、分证据的结果和至少两轮问答。

**Independent Test**: 用拍照和相册各确认一次输入；分别用未配置的 Mock 与配置的受控网关完成分析和两轮追问，重选照片后上下文清空。可在不打开时光机或图鉴时验收，真实网关另见 T064。

### Tests for User Story 1

- [X] T014 [P] [US1] 在 `core/data/src/test/kotlin/com/example/geolens/data/ai/ObservationGatewayTest.kt` 先写分析/追问的契约测试：有界 multipart、图片无源元数据、非法枚举/空体/超限、回显不符、重定向、超时和取消；Mock 零 HTTP 请求，照片与历史不跨会话。
- [X] T015 [P] [US1] 在 `app/src/test/java/com/example/geolens/feature/lens/LensViewModelTest.kt` 先覆盖拒绝权限、选择取消、坏图、连续触发、取消后迟到回复、两轮连续问答和失败重试保留先前内容。

### Implementation for User Story 1

- [X] T016 [US1] 在 `core/domain/src/main/kotlin/com/example/geolens/domain/observation/Observation.kt`、`core/domain/src/main/kotlin/com/example/geolens/domain/observation/ExplorationAi.kt` 定义会话、分析与问答契约；会话按「`id`、`inputKind`（拍照/导入/样例）、`draftMediaId`、`fixtureId?`、`mode`、`generation`、`analysis?`、有序 `turns`、`evolution?`、可选 `originMissionId`」演进，各故事接入前不留下未解析类型。分析校验「`category` 为岩石、植物、化石、地貌、不可判定之一」「`source` 为 `MOCK` 或 `ONLINE`，线上只表示来源，不保证鉴定正确」「一轮与所属会话的 `source` 一致」「只保留完成轮次」。分析可独立保存，不依赖位置或演变。
- [X] T017 [P] [US1] 在 `core/data/src/main/kotlin/com/example/geolens/data/ai/MockObservationAi.kt`、`core/data/src/main/assets/mock/observations.json` 和 `core/data/src/main/assets/mock/SOURCES.md` 提供四类本地样例、两轮以上追问、素材与出处；自带图和导入图均明确演示，不把预设结果说成对照片的分析，不消费外部链接。
- [X] T018 [P] [US1] 在 `core/data/src/main/kotlin/com/example/geolens/data/ai/ObservationGateway.kt` 接入 `v1/observations/analyze` 与 `v1/observations/ask`。显式校验网关契约：`clues[]` 1–6、`candidates[]` 0–3（非 `UNKNOWN` 至少 1）、标题/标签 ≤ 80、答案 ≤ 2,000、其它文本 ≤ 500、问题 1–500 字符；最多发送同会话最近 8 个成功轮次，每操作 45 秒。错误不清掉结果；不在请求中包含位置、轨迹或图鉴历史。
- [X] T019 [P] [US1] 在 `app/src/main/java/com/example/geolens/feature/lens/CameraInput.kt` 与 `app/src/main/java/com/example/geolens/feature/lens/PhotoPickerInput.kt` 接 CameraX Preview/ImageCapture 与系统单图选择。只在相关操作申请权限；绑定/解绑页面用例；处理拒绝、占用、无硬件、撤权、取消与导入失败；只交付具会话 ID 的可确认私有草稿。
- [X] T020 [US1] 在 `app/src/main/java/com/example/geolens/feature/lens/LensViewModel.kt` 以 `StateFlow` 实现取景/确认/处理/可追问状态；「`(sessionId, generation, requestId)` 是接受结果的前置条件」；分析、问答及切换按同意与来源隔离。换图新建 ID，取消递增代数；重建校验草稿，进程死亡不恢复在飞请求。
- [X] T021 [P] [US1] 在 `app/src/main/java/com/example/geolens/feature/lens/LensCapturePane.kt` 实现科考取景、快门、导入、样例和确认/重选，保证单手可见；扫描效果仅作待处理反馈，无持续视频识别或发送，减少动态效果时显示静态状态。
- [X] T022 [P] [US1] 在 `app/src/main/java/com/example/geolens/feature/lens/ObservationPane.kt` 实现可见线索、候选、不确定性、补拍建议、科普安全提示及观察式问答；加载/取消/重试有可读状态，在线发送前明确范围和接收方，Mock 标签始终可见。
- [X] T023 [US1] 在 `app/src/main/java/com/example/geolens/feature/lens/LensScreen.kt`、`app/src/main/java/com/example/geolens/AppGraph.kt` 与 `app/src/main/java/com/example/geolens/MainActivity.kt` 接通相机/导入/样例、ViewModel 和两种分析实现，确保拒绝仍可用、确认前零上传。
- [X] T024 [US1] 重跑镜头 JVM/HTTP 测试；在 `specs/001-field-exploration/validation.md` 记录拒绝、坏图、无配置、超时及两轮追问测试结果；满足设备条件时实际取景及导入，否则仅标记硬件未验。

**Checkpoint**: 不依赖时光机和图鉴即可演示完整识别、追问与恢复路径。

## Phase 4: User Story 2 — 用一滑读懂地貌形成 (Priority: P1)

**Goal**: 可拖动或逐步浏览的多阶段地质剖面，区分有来源的事实与地点复原。

**Independent Test**: 打开两组独立地貌样例，用拖动、逐步按钮和减动效到达所有阶段；用受控网关验证合法、缺证据和响应无效，不要求先保存发现。

### Tests for User Story 2

- [X] T025 [P] [US2] 在 `core/domain/src/test/kotlin/com/example/geolens/domain/evolution/EvolutionValidationTest.kt` 先验证 3–8 阶段、连续顺序、年代端点非逆序、未知年龄、无效事实 ID、合法区间可重叠以及拒绝缺失证据的阶段。
- [X] T026 [P] [US2] 在 `core/data/src/test/kotlin/com/example/geolens/data/ai/EvolutionGatewayTest.kt` 验证可接受的地质阶段、只用本地事实原文、`422 INSUFFICIENT_EVIDENCE` 与不完整响应、取消和 60 秒截止映射；线上演变失败不覆写已有识别也不套用演示。

### Implementation for User Story 2

- [X] T027 [US2] 在 `core/domain/src/main/kotlin/com/example/geolens/domain/evolution/Evolution.kt` 定义 `Evolution`/`Stage`/`FactRef` 与校验。「`title`、同一来源、按 `order` 排列 3–8 个阶段」「`age`（未知或 `olderMa ≥ youngerMa ≥ 0`，上限 4,600 Ma）」「连续已知阶段的两个年龄端点均不得朝更古老方向反转，可重叠表示区间不确定」；`reconstruction?` 可空，每阶段至少含复原说明或有效事实。
- [X] T028 [US2] 在 `core/data/src/main/assets/mock/evolutions.json`、`core/data/src/main/assets/mock/facts.json` 与 `core/data/src/main/kotlin/com/example/geolens/data/evolution/LocalEvolutionCatalog.kt` 创建至少两组原创/合规的三阶段以上样例和已核验地学来源；事实采用「受审阅目录的 `id`、来源 `title` 与文献/URL、规范说明、目录版本」，网关未知 ID 不升格为事实。
- [X] T029 [P] [US2] 在 `core/data/src/main/kotlin/com/example/geolens/data/ai/EvolutionGateway.kt` 接 `v1/evolutions/generate`，传当前图片、分类线索、目录版本与允许的事实 ID；识别输出仅解析约定阶段及 `DEPOSITION/LIFT/EROSION/PRESENT/STATIC`，资料不足、非法年龄/结构或内容为空时返回明确错误，不传地点或外部绘制指令。
- [X] T030 [P] [US2] 在 `app/src/main/java/com/example/geolens/feature/timeline/GeologyCanvas.kt` 实现本地地质剖面、阶段间插值和稳定颗粒，缓存几何，不在绘制线程做 I/O；减动效时输出静态剖面，动态信息有可读替代。
- [X] T031 [US2] 在 `app/src/main/java/com/example/geolens/feature/timeline/TimelineScreen.kt` 与 `app/src/main/java/com/example/geolens/feature/timeline/TimelineViewModel.kt` 把时间轴、前后按钮、剖面与阶段说明绑定到同一播放头；边界不越界，说明可读出阶段/来源/证据类型，`null` 年龄显示「年代不确定」，减动效仍遍历所有阶段。
- [ ] T032 [US2] 在 `app/src/main/java/com/example/geolens/feature/lens/LensScreen.kt`、`app/src/main/java/com/example/geolens/feature/explore/ExploreSamples.kt`、`app/src/main/java/com/example/geolens/AppGraph.kt` 接通在线生成、独立演示和保留来源页的返回；运行阶段与失败测试，将两组样例的拖动/分步/减动效结果记入 `specs/001-field-exploration/validation.md`。

**Checkpoint**: 样例时光机可单独打开；识别可进入适用演变，生成失败仍可继续识别与问答。

## Phase 5: User Story 3 — 把一次发现带回个人博物馆 (Priority: P1)

**Goal**: 保存当前观察，图鉴重开时能离线查看照片、问答、演变及证据。

**Independent Test**: 用本地观察样例产生已保存的发现，断网重启后查看并恢复时光机；用测试库准备 10 条档案，筛选、重复保存、收藏和删除，不依赖相机或在线网关。

### Tests for User Story 3

- [ ] T033 [US3] 在 `core/data/src/androidTest/kotlin/com/example/geolens/data/discovery/DiscoveryArchiveTest.kt`、`app/src/test/java/com/example/geolens/feature/museum/MuseumStateTest.kt` 先覆盖稳定 ID 保存 3 次、写入失败保留旧引用、原始图片不可读后重开、收藏、查询、文件清理失败与发现删除不留证据边；真机 Instrumentation 与 JVM 状态测试结果分别记录。

### Implementation for User Story 3

- [X] T034 [US3] 在 `core/domain/src/main/kotlin/com/example/geolens/domain/discovery/Discovery.kt`、`core/data/src/main/kotlin/com/example/geolens/data/db/DiscoveryDao.kt` 定义带版本快照、按类别/收藏/时间查询和事务；「`id` 取自会话 ID」「`location?` 由保存流程单独确认，含纬经度、精度、获取时间」，更新不重复新增，无完整演变时保留识别、问答和来源。
- [X] T035 [US3] 在 `core/data/src/main/kotlin/com/example/geolens/data/discovery/DiscoveryRepository.kt` 与 `core/data/src/main/kotlin/com/example/geolens/data/media/ArchiveMediaStore.kt` 实现私有媒体与事务一致性；「归档先把完整媒体写到同目录临时文件并提交为唯一文件，再在事务中提交发现及关联」，失败清新文件保留旧引用。删除事务登记待清文件、回收孤文件并可重试，不能触及相册原图。
- [X] T036 [P] [US3] 在 `app/src/main/java/com/example/geolens/feature/museum/SaveDiscoverySheet.kt` 与 `app/src/main/java/com/example/geolens/feature/lens/LensScreen.kt` 接入显式保存、独立同意附地点、无位置继续保存和同会话更新；保存不触发网络，不把样例坐标当真实位置，写入失败不报成功。
- [X] T037 [P] [US3] 在 `app/src/main/java/com/example/geolens/feature/museum/MuseumViewModel.kt` 以 Room Flow 驱动目录/详情、类别、收藏和确认删除；空态有清筛选/去镜头入口，缺媒体仍可读科学文本，文件清理未完成有可重试状态。
- [X] T038 [US3] 在 `app/src/main/java/com/example/geolens/feature/museum/MuseumScreen.kt`、`app/src/main/java/com/example/geolens/feature/museum/DiscoveryDetail.kt` 实现照片与标本目录、规格化详情、来源、问答、收藏及删除；照片到详情可用受减动效约束的共享过渡，不能妨碍返回或读屏。
- [X] T039 [US3] 在 `app/src/main/java/com/example/geolens/navigation/AppNavHost.kt`、`app/src/main/java/com/example/geolens/AppGraph.kt` 接入发现详情和已保存的时光机，按 ID 还原本地快照；删除后来源页与地图读同一数据，不额外维护标记缓存。
- [X] T040 [US3] 依据 `specs/001-field-exploration/quickstart.md` 验证「镜头或样例 → 问答 → 时光机 → 保存 → 断网重开」，记录 10 条测试档案、3 次重复保存、收藏与删除结果到 `specs/001-field-exploration/validation.md`；无设备时保留未执行的 Android 验收范围。

**Checkpoint — 第一版 MVP 界线**: US1–US3 的未配置离线主路径可运行并重开归档。这是第一版可演示切片，不是五入口完整原型或已完成真实在线验收。

## Phase 6: User Story 4 — 得到和完成一项可执行的探索任务 (Priority: P2)

**Goal**: 结合可用兴趣、历史和明确授权的位置建议观察任务，关联发现形成可重访的进度与成就。

**Independent Test**: 用预置偏好和本地档案在拒绝/同意位置两种场景获取建议，接受、关联和撤回证据，重启核对；可使用直接注入的偏好及发现，不依赖地图或「我的」页面。

### Tests for User Story 4

- [X] T041 [P] [US4] 在 `core/domain/src/test/kotlin/com/example/geolens/domain/mission/MissionRulesTest.kt` 先覆盖不同上下文、证据类别/来源、已删除发现、重复关联不递增、撤回后重新接受态以及 `MOCK` 不计真实成就。
- [X] T042 [P] [US4] 在 `core/data/src/test/kotlin/com/example/geolens/data/ai/MissionGatewayTest.kt` 验证每项授权独立选择、缺省字段、`regionHint` 仅粗网格、非法模板/理由/类别和在线失败，不发送标题、照片或轨迹。

### Implementation for User Story 4

- [X] T043 [US4] 在 `core/domain/src/main/kotlin/com/example/geolens/domain/mission/Mission.kt`、`core/domain/src/main/kotlin/com/example/geolens/domain/mission/Achievement.kt` 定义规则：「`id`、内置 `templateId`、来源 `LOCAL` / `ONLINE`、`reasonCode`、可选类别」「证据策略 `DEMO_ALLOWED` 或 `REAL_OBSERVATION`，`acceptedAt?`」「证据边为 `missionId → discoveryId`，每任务至多一条」。候选须为已保存且符合模板的发现；达到条件的真实任务/观察才进入成就。
- [X] T044 [P] [US4] 在 `core/data/src/main/kotlin/com/example/geolens/data/mission/LocalMissionSuggestions.kt` 与 `core/data/src/main/assets/mock/mission_templates.json` 从兴趣、历史分类和已授权位置构造有缘由的可行任务，无上下文仍有通用本地建议；完成条件和安全观察说明由内置模板控制，演示任务单列。
- [X] T045 [P] [US4] 在 `core/data/src/main/kotlin/com/example/geolens/data/ai/MissionGateway.kt` 实现 `v1/missions/suggest`（30 秒截止、1–3 建议），仅发送逐项明确同意的兴趣、分类计数和/或 `floor(坐标 × 10)` 的 0.1° 网格；校验模板 ID 与理由的输入依据。网关不能发起定位、发送设备指令或自动完成任务；拒绝或失败仍有可见的本地建议入口。
- [X] T046 [P] [US4] 在 `core/data/src/main/kotlin/com/example/geolens/data/db/MissionDao.kt` 与 `core/data/src/main/kotlin/com/example/geolens/data/mission/MissionRepository.kt` 实现接单、事务关联/解除与从有效证据派生完成状态；删除发现后任务仍在且不计完成，重复关联不新增证据。
- [ ] T047 [US4] 在 `app/src/main/java/com/example/geolens/feature/explore/ExploreViewModel.kt`、`app/src/main/java/com/example/geolens/feature/explore/ExploreScreen.kt` 与 `app/src/main/java/com/example/geolens/navigation/AppNavHost.kt` 展示建议理由、目标、来源、授权选择、证据和成就入口；可到镜头、图鉴并返回任务；为地图生成 ID 路线，地图到位后由 T054/T060 实测。用独立测试输入重跑证据与授权测试，在 `specs/001-field-exploration/validation.md` 记录结果。

## Phase 7: User Story 5 — 在地图回看发现与步行轨迹 (Priority: P2)

**Goal**: 本地示意地图可回看发现和有效路线，定位与轨迹采集只在用户主动操作、应用前台时发生。

**Independent Test**: 真机允许定位，开始、移动、暂停/恢复、停止并保存；重启后从地图打开带位置发现，检查至少一条路线并删除。再验证拒绝、无定位、撤权和后台中断。

### Tests for User Story 5

- [X] T048 [P] [US5] 在 `core/domain/src/test/kotlin/com/example/geolens/domain/track/TrackRulesTest.kt` 先覆盖纬经范围、经度环绕、过旧/重复/逆序/低精度点、分段、迟到回调及停止后不再新增。
- [ ] T049 [P] [US5] 在 `core/data/src/androidTest/kotlin/com/example/geolens/data/track/TrackPersistenceTest.kt` 覆盖记录重启恢复为中断、路线回看与删除级联、不足两点不报保存成功；应用内真实定位另由 T055 验证。

### Implementation for User Story 5

- [X] T050 [US5] 在 `core/domain/src/main/kotlin/com/example/geolens/domain/track/Track.kt` 与 `core/domain/src/main/kotlin/com/example/geolens/domain/track/LocalProjection.kt` 实现轨迹与相对东/北投影。「点以 `trackId + segmentNo + sequence` 唯一，含纬经度、点时间、采样单调时间和水平精度」「至少有一段含两个不同的有效点才是可回看的路线」；范围采用「纬度范围 `[-90, 90]`、经度 `[-180, 180]`」，相邻分段不连线。
- [X] T051 [US5] 在 `core/data/src/main/kotlin/com/example/geolens/data/location/ForegroundLocationFeed.kt` 与 `app/src/main/java/com/example/geolens/feature/map/TrackController.kt` 接前台位置监听：初始目标间隔 5 秒、点龄 ≤ 20 秒、误差 ≤ 50 米、30 秒无有效点暂停。明确解释精确权限，近似只显示精度范围；后台、锁屏、关闭定位或失权注销订阅封段，回来显式恢复；旧代回调拒收，应用内切页仍可显示状态并停止。
- [X] T052 [US5] 在 `core/data/src/main/kotlin/com/example/geolens/data/db/TrackDao.kt` 与 `core/data/src/main/kotlin/com/example/geolens/data/track/TrackRepository.kt` 事务写入点和段，恢复已提交的有效片段但不重订阅；删除路线只清附属点，从发现派生地图点，避免坐标或证据副本。
- [X] T053 [US5] 在 `app/src/main/java/com/example/geolens/feature/map/FieldMapCanvas.kt`、`app/src/main/java/com/example/geolens/feature/map/MapScreen.kt` 绘制方向、比例、当前位置与精度、标记及独立轨迹段；平移、缩放、回到范围、点选发现及可读列表替代可用，明确「示意视图，不用于导航」，无位置仍可看既有档案。
- [X] T054 [US5] 在 `app/src/main/java/com/example/geolens/feature/map/MapViewModel.kt`、`app/src/main/java/com/example/geolens/navigation/AppNavHost.kt` 接录制、暂停/继续、保存/删除及无效路径的状态；支持地图点到图鉴详情、任务的地点回链和前台录制状态共享。
- [ ] T055 [US5] 按 `specs/001-field-exploration/quickstart.md` 在实体手机完成一条前台步行、切页、锁屏/后台/撤权断段、停止后零新增、重开和删除；在 `specs/001-field-exploration/validation.md` 记精确/近似/拒绝行为与物理路线证据。无实体机时只跑可运行的测试，此任务保留未验。

## Phase 8: User Story 6 — 掌握探索偏好与当前状态 (Priority: P2)

**Goal**: 五入口有效、镜头突出，「我的」可以理解和控制模式、隐私、兴趣、动效、成就及本地记录。

**Independent Test**: 任一一级入口可切到「我的」，修改兴趣、动效和模式后重启，核对偏好、权限说明和探索建议；五入口均到真实页面，不使用账号或占位页。

### Tests for User Story 6

- [X] T056 [US6] 在 `app/src/test/java/com/example/geolens/feature/profile/ProfileStateTest.kt` 与 `app/src/test/java/com/example/geolens/navigation/NavStateTest.kt` 先验证偏好重启恢复、切接收方/模式使凭据及请求同意失效、旧发现来源不变、一级入口与深页返回关系。

### Implementation for User Story 6

- [X] T057 [US6] 在 `core/domain/src/main/kotlin/com/example/geolens/domain/preferences/Preferences.kt` 与 `core/data/src/main/kotlin/com/example/geolens/data/preferences/PreferencesStore.kt` 保存「兴趣类别集合、模式偏好（本地演示/在线可用时）、减少动态效果，非秘密的网关地址与显示名称」，「短会话凭据、上传同意和实时位置只在相应内存作用域」，变更模式使旧请求无效。
- [X] T058 [P] [US6] 在 `app/src/main/java/com/example/geolens/feature/profile/ProfileScreen.kt`、`app/src/main/java/com/example/geolens/feature/profile/ProfileViewModel.kt` 实现隐私和模式状态、兴趣、减动效、达成条件、数据管理入口及网关配置；配置格式确认不发请求，用户不配置也可完成主闭环。
- [X] T059 [P] [US6] 在 `app/src/main/java/com/example/geolens/navigation/GeoLensBottomBar.kt` 与 `app/src/main/res/values/strings.xml` 实现探索、地图、镜头、图鉴、我的，突出居中镜头；当前选中有可读标记，前台录制状态和停止操作从入口可达。
- [ ] T060 [US6] 在 `app/src/main/java/com/example/geolens/navigation/AppNavHost.kt`、`app/src/main/java/com/example/geolens/AppGraph.kt`、`app/src/main/java/com/example/geolens/MainActivity.kt` 合并五入口与偏好、样例、任务、地图和图鉴回链；从五入口打开实际功能，校验重开兴趣、拍照入口可达和失效记录友好返回，记录到 `specs/001-field-exploration/validation.md`。

## Phase 9: Polish & Cross-Cutting Concerns

**Purpose**: 在不扩大原型范围的前提下交付可构建、可验证和可演示的完整五入口原型。

- [ ] T061 [P] 对照 `specs/001-field-exploration/contracts/ui.md` 检查 `app/src/main/java/com/example/geolens/ui/theme/Theme.kt`、`app/src/main/java/com/example/geolens/feature/timeline/TimelineScreen.kt`、`app/src/main/java/com/example/geolens/feature/museum/MuseumScreen.kt` 的单手控制、实际文字对比、读屏语义、大字体与减动效；只修可观察问题，不引入无关交互。
- [X] T062 [P] 编写 `README.md` 说明 Windows 安装环境、构建、APK 路径、离线演示、获授权网关配置与隐私、实体手机步骤和当前待验范围；不写凭据或个人记录。
- [X] T063 运行 `gradlew.bat assembleDebug`、`:core:domain:test`、`:core:data:testDebugUnitTest`、`:app:testDebugUnitTest`，核验 `app/build/outputs/apk/debug/app-debug.apk` 与合并 Manifest；审查 `core/data/src/main/kotlin/com/example/geolens/data/ai/GatewayTransport.kt` 的出站限制、敏感日志及凭据边界，将实际命令和结果写入 `specs/001-field-exploration/validation.md`。
- [ ] T064 用符合 `specs/001-field-exploration/contracts/ai-gateway.md` 的已授权真实多模态网关验收到四类样例分析、同图两轮追问、一次在线演变与在线任务建议；先确认允许外发的测试图片与接收方，另记录超时恢复。把实际在线结果或缺授权/配置的阻碍写入 `specs/001-field-exploration/validation.md`；桩服务不计为真实在线。
- [ ] T065 按 `specs/001-field-exploration/quickstart.md` 只用实体 Android 手机运行适用的 Room/UI 测试与户外走查；实测归档、相机/选图、定位、48 dp 可达性及减少动态效果。对 SC-001、003、007 记录至少 5 位首次使用者的结果，对照主闭环 3 分钟、证据辨别和单手操作标准，填入 `specs/001-field-exploration/validation.md`；无手机或参与者明确标「未执行」。
- [X] T066 汇总 `specs/001-field-exploration/validation.md` 与 `README.md`，核对 FR-001–017 / SC-001–007，按构建、JVM、真机、在线、参与者分别标记通过/失败/未执行与对应条件；审阅实现差异和输出，保留用户改动，不自动提交、发布或删除数据。

## Dependencies & Execution Order

### Phase Dependencies

```text
T001 → T002 → (T003 ∥ T004) → T005
T005 → Phase 2 → 各故事
US1 → US2（从同一观察生成演变；独立样例可提前验证渲染）
US1 + US2 → US3（镜头保存 / 已存演变；归档可先用独立快照验证）
US3 → US4（证据）及 US5（发现标记）
US4 + US5 → US6（全量入口、偏好与联动收口）
US1…US6 → 本地交付检查；真实在线、真机、参与者验收另需各自条件
```

任务按阶段和编号串行可执行。`[P]` 只在下列配对中启动；每个故事的模型和服务完成后，再联接页面和共有入口。US4 的任务到地图先以路线 ID 契约对接，地图建成后由 T054/T060 走查闭合；不把未接通的入口算作可用。T055、T064、T065 的外部条件不阻挡其他可本地执行的任务，但验收缺项不能标通过。

### Parallel Opportunities

| 范围 | 可并行任务 | 共同前置与收口 |
| --- | --- | --- |
| Setup | T003 Room 探针、T004 Manifest/备份 | T002 后，T005 在两项后核查依赖。 |
| Foundation | T006 领域基础、T007 路由、T008 数据库表、T011 媒体草稿、T012 主题 | T005 后；T009/T010 在共同类型准备后，T013 最后统一装配。 |
| US1 | T014/T015；T017/T018/T019；T021/T022 | 测试先行；模型 T016 和基础服务后可分实现；T021/T022 共用 T020 状态，不改同一文件，T023 集成。 |
| US2 | T025/T026；T029/T030 | 模型 T027、目录 T028 及阶段测试后，网络与画布分别实现，T031/T032 接通。 |
| US3 | T036 镜头保存入口、T037 图鉴状态 | T033 先设回归，T034/T035 完成归档契约后，可并行编写采集端保存表单和读取端状态；T038–T040 接通目录及回链。 |
| US4 | T041/T042；T044/T045/T046 | T043 和基础数据模型后分别实现本地建议、在线契约与证据持久化，T047 做全链路联接。 |
| US5 | T048/T049 | 测试先行，T050–T055 串行接前台监听与点入库，避免状态机和持久化竞态。 |
| US6 | T058/T059 | T056/T057 后，偏好页面和导航控件不共写，T060 才改共有入口。 |
| 交付 | T061/T062 | 六故事完成后分别检查 UI 和撰写 README；T063–T066 核对真实证据，不并行写验收记录。 |

## Implementation Strategy

1. **核心 MVP（US1–US3）**：先做到明确标记的无网样例可以分析、追问、拖动演变和保存重开；同时落实适用的在线契约与错误恢复。完成此切片后停下来验证主线，不把样例当真实识别或将 MVP 当完整交付。
2. **五入口原型（US4–US6）**：再联接建议、证据、真实前台路线和图鉴、偏好/成就；辅助功能不阻挡无位置离线镜头链路。
3. **交付**：按 Quickstart 分层记录证据。没有设备、授权网关或参与者则保留相应缺项，仍交付已验证的本地结果；不使用模拟器或替换方式伪造通过。

### Requirement Traceability

| 需求 / 指标 | 实施任务 | 验证入口 |
| --- | --- | --- |
| FR-001、FR-015 / SC-007 | T007、T057–T060 | T056、T065 |
| FR-002–005 / SC-002、005 | T009–T011、T016–T023 | T014、T015、T024、T064 |
| FR-006 / SC-001、005 | T010、T017、T020、T022、T028、T034、T039、T058 | T014、T040、T063、T065 |
| FR-007–008 / SC-003 | T027–T032 | T025、T026、T032、T064、T065 |
| FR-009–010 / SC-001、004 | T008、T034–T039 | T033、T040、T065 |
| FR-011–012 / SC-004、006 | T043–T047、T060 | T041、T042、T047、T064、T065 |
| FR-013–014 / SC-005、006 | T009、T050–T054、T059 | T048、T049、T055 |
| FR-016 / SC-005 | T004、T009–T011、T018、T029、T035–T036、T045、T057 | T014、T026、T042、T063–T065 |
| FR-017 / SC-007 | T012、T021–T022、T030–T031、T038、T058–T061 | T061、T065 |

## Notes

- 对照已解析的 Spec Kit 任务模板；只按仓库约定运行或修改，不自动 Git 初始化、提交或部署。
- 外部设备、在线服务、测试参与者都不是本阶段已具备的验证证据。组件局部模拟只用于隔离依赖，不等于真实设备或网络通过。
