# GeoLens（地球之眼）

GeoLens 是一个原生 Android 野外探索应用：**一镜探索万物，一滑穿越亿年**。它围绕一次真实或演示观察，串起镜头识别与追问、地质时光机、个人图鉴、探索任务和前台徒步地图。

## 当前交付状态

1.4.0 支持高德地图。把 Android 平台 Key 写入本机 `local.properties` 的 `AMAP_KEY`，与安装包的包名、签名证书匹配。ARM 设备上进入「地图 → 加载在线底图 → 同意并开启高德」，已开启 OpenStreetMap 时点「使用高德地图」。点「切换离线」撤回选择。高德 SDK 会使用设备、网络和地图区域信息，详见[高德隐私权政策](https://lbs.amap.com/home/privacy/)。

在高德图层点「卫星图」切换影像，点定位按钮回到当前位置。「搜周边」按当前地图中心搜索 30 公里内的地点，发送关键词与中心坐标。结果来自高德地点库。点公园或搜索结果可调起高德路线规划，公园参考点需另核对入口。照片、轨迹和公园在展示时由 GPS 坐标转换为高德坐标。参见 [1.3.1 真机测试指南与数据来源](specs/007-field-data/README.md)。

- 镜头默认使用本机 TinyCLIP 初筛个人照片，按像素计算色调与边缘线索。1.4.1 支持使用千问 AI 平台（`sk-ws-`）或阿里云百炼北京地域的按量付费 API Key。在「我的 → 设置 → 使用在线服务」中输入。
- 用户照片的本机时光机根据匹配类别和当前照片线索组合阶段。探索页的河谷、台地科普案例独立展示。仅开发测试包带有固定问答和模拟图片。
- 探索页支持离线查找 241 个 UNESCO 世界地质公园，授权后在前台按手机位置推荐最近三处并支持跳转地图。离线显示 Natural Earth 陆地和水系概览，确认后可启用 OpenStreetMap 街道底图，选择会保存在本机。Debug 支持单次确认后查询 Open-Meteo 区域天气和三维高程。
- 图鉴保存到私有目录和 Room，可离线重开。设置中可手动导出加密副本，并在另一台设备合并缺少的发现。轨迹只在前台记录，不补画暂停区间。
- 「我的」包含兴趣、外观、减动效、探索统计、分享和连接偏好。线上发送每次确认，临时凭据只保留在当前进程。
- [1.2 识别与分享示例](specs/006-discovery/README.md)、[005 界面预览](specs/005-field-motion/README.md)、[随包摄影](specs/002-modern-naturalism/photography.md)和[插图素材](specs/005-field-motion/prompts.md)保留历史版本的验证记录。

## 环境

- Windows 11；使用现有 Android Studio、JDK 25、SDK 和 Gradle Wrapper，不修改全局配置。
- `JAVA_HOME` 指向现有 JDK；Android SDK 平台需包含 API 37（现有环境为 `android-37.0`）。
- 不要安装模拟器、创建 AVD 或下载模拟器镜像；本项目只用实体 Android 手机验收。
- `local.properties` 中的 SDK 路径属于本机配置，不应提交或分享。

## 构建与单元测试

在项目根目录用 PowerShell：

```powershell
.\gradlew.bat assembleDebug
.\gradlew.bat :core:domain:test :core:data:testDebugUnitTest :app:testDebugUnitTest
```

Debug APK：

```text
app\build\outputs\apk\debug\app-debug.apk
```

离线缓存不完整时，先确认是缓存缺失还是版本冲突；不要用关闭检查或强制降级掩盖问题。Room schema 导出在 `core/data/schemas`。

## 实体手机运行

手机开启开发者选项和 USB 调试，用支持数据传输的 USB 线连接并确认授权：

```powershell
$adb = Join-Path $env:ANDROID_HOME 'platform-tools\adb.exe'
& $adb devices -l
& $adb -d install -r .\app\build\outputs\apk\debug\app-debug.apk
& $adb -d shell am start -n com.example.geolens/.MainActivity
```

如果 `ANDROID_HOME` 未设置，使用 Android Studio SDK Manager 中显示的 SDK 路径执行 `adb`。只用一台已授权的实体 USB 手机；多设备时先人工确认序列号。

## 本机识别与分享

在「镜头」拍照或从相册导入，确认中央方框，再点「开始识别」。目前支持 24 个自然主题，结果为初步判断。匹配河谷、台地边缘、瀑布、岩壁或层状岩石且区分度足够时可以查看科普推演。可保存本机图鉴，预览和分享海报，或从时光机分享 GIF。自由追问及针对照片生成的演变仍需启用在线服务。

## 开发版离线演示主线

仅使用带有 -PgeoLensLab=true 的 Debug 构建执行以下操作。

1. 打开「镜头」→「样例」→ 选岩石/植物/化石/地貌。确认分析、问答和时光机都显示 `MOCK / 演示`。
2. 进入地貌样例的「地球时光机」，拖动、点节点或上一/下一阶段。事实和「推测性复原」须分栏阅读；没有来源时不应出现精确年代。
3. 返回镜头保存到图鉴，可尝试取消/开启单个位置授权。断网、退出并重启后，从「图鉴」打开记录，再重开已保存时光机。
4. 重复保存同一会话，确认图鉴中没有出现第二条；删除需在确认框中同意，路径上的任务证据会失效。

## 手机直连识别

未配置托管地址时，在「我的 → 设置 → 使用在线服务」选择「使用个人 API Key」，粘贴完整的按量付费 API Key，再点「启用在线识别」。`sk-ws-` 开头的 Key 连接千问 AI 平台，阿里云百炼北京地域的通用 Key 连接百炼。首次在线分析会验证 Key 和模型权限。应用进程结束后需重新输入 Key。

## 在线网关

已提供单用户 HTTPS 网关与 USB 真机脚本。可在项目根目录运行 `pwsh -NoProfile -File .\gateway\phone.ps1`。按 [真机指南](specs/003-live-recognition/quickstart.md) 在电脑终端配置模型，在手机使用临时凭据。默认关闭在线模式，保存地址不会探测服务。另有 [反馈模板](specs/003-live-recognition/feedback.md) 与 [验证记录](specs/003-live-recognition/validation.md)。

- 在「我的 → 设置」开启在线服务后选择「自建网关」，填写显示名称和 HTTPS 根地址，例如 `https://example.invalid/exploration/`；保存只验证 URL 格式，不发请求。
- 开启「使用在线服务」；**每次**分析、追问、演变和任务建议都必须看到接收方与发送范围并单独确认。切换模式、接收方或照片/任务上下文会让旧的授权失效。
- 如网关签发短会话凭据，可在「我的 → 设置」输入临时访问凭据并选择「使用临时凭据」。该值只在当前进程内存中，应用不写入日志、数据库或 APK。
- 自建网关的模型密钥由服务端保管。个人直连的 Key 仅在手机当前进程内使用。
- 「检查连接」只检查网关和认证。导入或拍摄新照片才能使用模型。内置样例固定离线。网关会将本次授权的观察资料转给配置的模型服务，使用前确认其数据处理规则。
- 网关路径和字段约束见 [ai-gateway.md](specs/001-field-exploration/contracts/ai-gateway.md)。在线失败会保留已经成功的识别或问答，不会静默回退成 Mock。

## 隐私与数据边界

- 相机权限在需要取景时申请；授权后进入探索页和地图会读取前台位置，附地点和记录路线仍需主动操作。底图、区域天气、高程和数据迁移的发送范围参见上方 1.3 真机测试指南。拒绝后仍可看既有图鉴、轨迹和演示。
- 照片导入后按长边 1600 px、编码上限 2 MiB 重编码为 JPEG，不复制原始 EXIF/GPS/XMP、文件名或 URI；应用私有归档位于不参与备份的目录。
- 图鉴、问答、轨迹和偏好默认仅在本机。`allowBackup=false`，旧版/新版备份规则都排除应用数据域；实际厂商迁移行为仍需真机复核。
- 原始相册照片不会被应用删除。删除发现只影响本应用的归档副本，并在数据库删除后登记待清理文件，可重试。
- 任务证据关联可以撤回；演示发现可以走通演示任务，但不计入真实观察成就。

## 代码结构

```text
app/                     Compose UI、CameraX、导航、ViewModel、主题
core/domain/             纯 Kotlin 领域模型、证据/年龄/轨迹/任务规则、接口
core/data/               Room、私有媒体、前台定位、Mock、HTTPS 网关适配
gateway/                 Python 视觉模型网关、本机 TLS 与 USB 调试脚本
specs/003-live-recognition/  在线契约、跨端测试、真机流程与反馈
specs/001-field-exploration/  业务规范、计划、数据模型、契约、任务和验证记录
specs/002-modern-naturalism/  UI 规范、设计契约、主机测试、资源授权和布局预览
specs/005-field-motion/       当前原生页面预览、手势、插图和验证记录
```

依赖方向为 `:app → :core:data → :core:domain` 和 `:app → :core:domain`，没有反向依赖，也没有引入 DI 框架、托管后端、付费地图或 Google Play Services 定位。

## 验证范围

| 范围 | 状态 |
| --- | --- |
| Gradle 编译、APK 打包 | 实际执行，见 validation.md |
| JVM 领域/网关/ViewModel 测试 | 实际执行，见 validation.md |
| Robolectric + Compose 主机走查 | 执行步骤与覆盖情况见 [005 验证记录](specs/005-field-motion/README.md) |
| Room instrumented 测试 | 已编写，需实体手机；本机无设备，未执行 |
| CameraX、系统选图、定位、权限、轨迹 | 需实体手机，未执行 |
| 自建网关 | 本地 HTTPS 与替身测试已运行，真实模型和实体手机仍待验证 |
| 至少 5 位首次体验者和户外单手走查 | 未执行 |

验收命令和场景见 [quickstart.md](specs/001-field-exploration/quickstart.md)。不能把 Mock、JVM 测试或代码阅读结果当作在线或真机通过。
