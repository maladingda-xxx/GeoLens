# Implementation Plan: GeoLens 野外探索原型

**Branch**: 无 Git 分支（Spec Kit 逻辑标识 `001-field-exploration`） | **Date**: 2026-12-12 | **Spec**: [spec.md](spec.md)

**Input**: `specs/001-field-exploration/spec.md`；[项目宪章 v1.0.0](../../.specify/memory/constitution.md)

## Summary

保留现有 Android 工程。依次交付 **镜头（拍照／导入／样例、分析、追问）→ 时光机（分阶段交互及证据标注）→ 图鉴（本地归档、断网重开）**，再接通探索任务、地图轨迹和「我的」。第一条完整路径须能在无网络、无模型密钥时用带标记的本地内容演示；在线路径通过同一个领域接口，接入用户已授权的 HTTPS 网关。把验证规则、权限与数据所有权作为实现阶段的验收项，不为原型引入账号、托管基础设施或付费底图。

## Technical Context

| 项目 | 计划 |
| --- | --- |
| Language / Version | Kotlin；现有版本目录声明 Kotlin Compose 插件 2.2.10、AGP 9.5.3，Wrapper 9.6.0，守护进程约定 JDK 25。保持当前 Java 11 字节码目标并对齐新模块；实际 Kotlin 编译器及依赖组合须用 Gradle 验证。 |
| Primary Dependencies | Jetpack Compose BOM `2026.02.01` 与 Material 3；加入 Lifecycle ViewModel、CameraX、Room、Retrofit、OkHttp、Coroutines/Flow。版本核查与保守锁定策略见 [research.md](research.md)。用 Compose Canvas 绘制剖面和本地地图；无需图片生成服务。 |
| Storage | Room 存储发现、识别快照、问答、演变、收藏、轨迹和任务；应用私有文件存放照片；独立私有设置存储兴趣、模式与减动效开关。排除敏感内容的备份和设备迁移。 |
| Testing | JVM 验证业务规则、状态转换和传输 DTO 的校验，HTTP 契约使用仅测试服务器；Room 事务、UI、CameraX 和定位需要 Android 实体设备。体验指标按 [quickstart.md](quickstart.md) 单独记录，不由单测代替。 |
| Target Platform | Windows + Android Studio；现有 `minSdk 24`、目标和编译 API 37。真机为唯一 Android 运行目标；无真机继续本地构建及单测，禁止安装模拟器、AVD 或系统镜像。 |
| Project Type | 原生 Android 应用，单 APK；三模块 MVVM，不新增独立生产后端工程或部署。 |
| Performance Goals | 计划工程目标：归档 10 条样例仍可流畅浏览；测试机上本地入口与预览以可操作状态为准，Mock 分析目标 2 秒内；连续滑动时绘制只更新当前画布，无显示线程 I/O，无可观察卡顿。线上有明确进入加载、取消和有界截止时间；用户体验指标沿用 SC-001–007。 |
| Constraints | 默认零外部请求；现场网络可中断；在线须确认发送；未配置不访问网络，不把在线失败静默变成 Mock；不打包密钥。只记录经用户操作开启的前台位置，外部数据一律先验证。 |
| Scale / Scope | 五个一级入口；四类自然对象，至少两组内置地貌演变；用户可从地图与任务重开图鉴发现。验证至少 10 条持久化发现与一条真实步行记录，不做云同步、离线导航、外部知识检索、ARCore 或端侧推理。 |

## Constitution Check

*设计前确认原则可以满足；Phase 1 完成后按下表再次检查。此处「通过」指方案遵循宪章，不代表构建或产品验收通过。*

| 门槛 | 设计前 | Phase 1 复核依据 |
| --- | --- | --- |
| I. 核心探索闭环 | 通过 | [交互契约](contracts/ui.md) 定义主线、五入口和错误恢复，[验证指南](quickstart.md) 把离线主线列为第一功能验收。 |
| II. 科学证据可辨 | 通过 | [数据模型](data-model.md) 分开可见线索、候选、通用事实和地点推测；[网关契约](contracts/ai-gateway.md) 只接受本地核验目录中的事实引用，不采用模型自报来源。 |
| III. 隐私默认与离线可用 | 通过 | 默认不创建联网路径；出站数据按动作及接收方确认；照片去元数据；定位仅前台、用户发起；私有归档、删除、备份排除与短会话凭据均有验证路径。 |
| IV. 模块边界与可验证状态 | 通过 | UI、领域、数据单向依赖；离线、在线通过 `ExplorationAi`；模型输出通过数据边界校验；AI 任务没有自动操作权限；扩展保留接口不引入新基础设施。 |
| V. 野外优先的视觉与交互 | 通过 | [交互契约](contracts/ui.md) 明确相机、剖面、目录三种交互形态，且有可读文字、非拖动替代、减动效和单手走查。 |
| 工程和交付 | 通过 | 复用现有 Wrapper/JDK/SDK，无模拟器；[验证指南](quickstart.md) 单列本地、在线、实体设备和参与者验收。 |

## Project Structure

### Documentation (this feature)

```text
specs/001-field-exploration/
├── spec.md
├── plan.md
├── research.md
├── data-model.md
├── quickstart.md
├── contracts/
│   ├── ai-gateway.md
│   └── ui.md
└── checklists/
    └── requirements.md
```

### Source Code (repository root)

以下为实现阶段目标路径，本轮不创建源码目录。

```text
app/
└── src/
    ├── main/java/com/example/geolens/
    │   ├── MainActivity.kt
    │   ├── navigation/          # 五入口、嵌套路由、返回和跨入口跳转
    │   ├── ui/theme/            # 自然系色彩令牌、字体、间距、减动效
    │   ├── feature/explore/     # 任务建议及任务详情
    │   ├── feature/map/         # 位置、发现标记、轨迹
    │   ├── feature/lens/        # 取景、拍照、导入、结果和问答
    │   ├── feature/timeline/    # 剖面 Canvas、时间轴和证据说明
    │   ├── feature/museum/      # 目录、收藏、发现详情
    │   └── feature/profile/     # 偏好、模式、隐私、成就
    ├── test/                   # ViewModel 与导航状态
    └── androidTest/            # Android 交互和权限走查辅助
core/
├── domain/src/{main,test}/kotlin/com/example/geolens/domain/
│   └── ...                     # 领域数据类、接口、科学校验、任务、投影与轨迹规则
└── data/src/
    ├── main/kotlin/com/example/geolens/data/
    │   └── ...                 # Room、媒体、位置、Mock 和线上适配、设置
    ├── main/assets/             # 小型演示图、事实目录、素材来源记录
    ├── test/                    # DTO、HTTP 契约、仓库组合行为
    └── androidTest/             # Room 事务、应用私有媒体及系统集成
```

**Structure Decision**：`:app → :core:domain` 与 `:app → :core:data → :core:domain`，无反向依赖。`:core:domain` 是 Kotlin/JVM 模块，不引用 Android、Room 或 Retrofit；`:core:data` 是 Android 库。应用装配单一数据库、服务实现和各 ViewModel。功能目录由路由和领域 ID 协作，不互相实例化页面；不增加 DI 框架。RAG 以后作为网关侧可选来源，端侧推理可替换 `ExplorationAi`，AR 展示未来可消费同一演变模型，不提前链接这些组件。

## Phase 0 — Research

[research.md](research.md) 记录模块拆分、依赖版本策略、媒体与权限、证据、网关、动画和地图取舍。后续已确定的验证步骤不是未决产品问题：原始工程构建、首批依赖解析、实体硬件、在线服务均须按条件独立实测。

## Phase 1 — Design & Contracts

- [data-model.md](data-model.md)：域对象、关系、约束、状态机、写入一致性和数据保留。
- [contracts/ui.md](contracts/ui.md)：页面结构、导航、设计语言、时光机交互及错误恢复。
- [contracts/ai-gateway.md](contracts/ai-gateway.md)：请求、响应、认证边界、证据校验和故障语义。
- [quickstart.md](quickstart.md)：实现后的构建命令、离线与在线验收、真机和用户走查。

| 交付片段 | 需求覆盖 | 主要验证 |
| --- | --- | --- |
| 镜头与分析 | FR-002–006、016、017 | 取景、导入、Mock/在线、两轮追问，断网、取消、换图与失败；SC-001、002、005 |
| 地球时光机 | FR-006–008、017 | 两组内置三阶段以上的地貌，滑动/逐步等价，未知年代与文字证据；SC-001、003、007 |
| 图鉴与冷启动恢复 | FR-006、009、010、016、017 | 10 条样例、快照更新、收藏、离线重开和级联失效；SC-001、004 |
| 探索任务与成就 | FR-011、012、015、016 | 本地任务、授权在线建议、完成/撤回关联及证据规则；SC-004、006 |
| 地图与前台位置 | FR-013、014、016 | 关联标记、录制/暂停/停止/删除、权限和无网；SC-005、006 |
| 五入口与户外走查 | FR-001、015、017 | 当前模式、兴趣持久化、操作语义与单手可用；SC-007 |

## Complexity Tracking

无需要豁免的宪章冲突。三模块用于隔离领域与 Android 依赖；不引入额外生产服务。进入 `/speckit-tasks` 前，本次产出到此为止。
