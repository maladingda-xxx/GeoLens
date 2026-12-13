# GeoLens（地球之眼）

GeoLens 是一个原生 Android 野外探索应用：**一镜探索万物，一滑穿越亿年**。它围绕一次真实或演示观察，串起镜头识别与追问、地质时光机、个人图鉴、探索任务和前台徒步地图。

## 当前交付状态

- 五入口为 **探索、地图、镜头、图鉴、我的**；镜头是主要入口。
- 未配置网关时默认使用**零外部请求**的 Mock 模式：四类原创本地示意图、固定的科学说明、至少两次连续追问，所有相关界面显示「MOCK / 演示」。
- 时光机有 **河谷**、**台地边缘** 两组本地演示，各四个阶段；可拖动、点选节点、用上一/下一阶段遍历。科学事实只引用本地审阅目录，地点复原和年代明确标为推测或「年代不确定」。
- 图鉴保存到应用私有目录与 Room 数据库；同一会话重复保存不会新增记录。断网重启后照片文本、问答和演变都可重开。
- 地图是**本地示意视图，不用于导航**。位置只在你主动点击时读取；路线只在你主动开始且应用处于前台时记录，暂停或中断后恢复会新开一段，不补画缺失区间。
- 「我的」可设置兴趣、减少动态效果、本地演示/在线模式和 HTTPS 网关；短会话凭据只存在内存中。

当前 UI 见 [005 界面预览、手势和验证记录](specs/005-field-motion/README.md)。应用使用[随包摄影](specs/002-modern-naturalism/photography.md)和[生成插图与照片素材](specs/005-field-motion/prompts.md)。演示素材与真实记录独立标记。

点底栏「镜头」进入取景，或在「探索」中下滑到「探索任务」接受一项任务。在「我的」里设置兴趣，点「设置」管理外观、减动效与连接。默认浅色，可切换深色或跟随系统。默认本地演示，不主动读取位置或上传照片。实体设备、真实网关、备份迁移与户外走查仍待验证。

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

## 离线演示主线

1. 打开「镜头」→「样例」→ 选岩石/植物/化石/地貌。确认分析、问答和时光机都显示 `MOCK / 演示`。
2. 进入地貌样例的「地球时光机」，拖动、点节点或上一/下一阶段。事实和「推测性复原」须分栏阅读；没有来源时不应出现精确年代。
3. 返回镜头保存到图鉴，可尝试取消/开启单个位置授权。断网、退出并重启后，从「图鉴」打开记录，再重开已保存时光机。
4. 重复保存同一会话，确认图鉴中没有出现第二条；删除需在确认框中同意，路径上的任务证据会失效。

## 手机直连识别

分享普通 Debug APK 后，收件人可以在「我的 → 设置 → 使用在线服务」选择「百炼 · 使用个人 API Key」，输入自己的阿里云百炼北京地域按量付费 API Key，再点「启用百炼识别」。手机联网后即可用新拍摄或导入的照片识别。应用进程结束后需重新输入 Key。见 [安装与测试说明](specs/004-phone-api-key/quickstart.md)。

## 在线网关

已提供单用户 HTTPS 网关与 USB 真机脚本。可在项目根目录运行 `pwsh -NoProfile -File .\gateway\phone.ps1`。按 [真机指南](specs/003-live-recognition/quickstart.md) 在电脑终端配置模型，在手机使用临时凭据。默认关闭在线模式，保存地址不会探测服务。另有 [反馈模板](specs/003-live-recognition/feedback.md) 与 [验证记录](specs/003-live-recognition/validation.md)。

- 在「我的 → 设置」开启在线服务后选择「自建网关」，填写显示名称和 HTTPS 根地址，例如 `https://example.invalid/exploration/`；保存只验证 URL 格式，不发请求。
- 开启「使用在线服务」；**每次**分析、追问、演变和任务建议都必须看到接收方与发送范围并单独确认。切换模式、接收方或照片/任务上下文会让旧的授权失效。
- 如网关签发短会话凭据，可在「我的 → 设置」输入临时访问凭据并选择「使用临时凭据」。该值只在当前进程内存中，应用不写入日志、数据库或 APK。
- 自建网关的模型密钥由服务端保管。个人直连的 Key 仅在手机当前进程内使用。
- 「检查连接」只检查网关和认证。导入或拍摄新照片才能使用模型。内置样例固定离线。网关会将本次授权的观察资料转给配置的模型服务，使用前确认其数据处理规则。
- 网关路径和字段约束见 [ai-gateway.md](specs/001-field-exploration/contracts/ai-gateway.md)。在线失败会保留已经成功的识别或问答，不会静默回退成 Mock。

## 隐私与数据边界

- 相机权限在需要取景时申请；位置权限只用于用户主动的定位、附地点或前台路线。拒绝后仍可看既有图鉴、轨迹和演示。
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
