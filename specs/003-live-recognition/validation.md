# 本机验证 · 2026-12-13

|检查|结果|
|---|---|
|Spec Kit|003 独立目录，前置检查通过|
|虚拟环境|Windows Python 3.14.6，依赖安装在 build/gateway-env|
|网关|8 项通过。真实 HTTP 访问本地模型替身，覆盖鉴权、限额、过期、图片预处理、历史、证据、任务、错误、重定向与重复提交|
|Kotlin 到 Python|1 项通过。实际 Retrofit/OkHttp 经 TLS 连接本机网关，验证拒绝无凭据、状态检查、照片识别、两次追问、事实引用与任务选择。替换推理环节，测试图片为随包的 field_bend.jpg|
|Android 单元测试|领域 13、数据 19、应用 15，共 47 项通过，0 失败、0 跳过|
|主机 UI|6 项通过。含 320dp 宽、1.3 倍字体下的在线设置、编辑地址后禁用凭据操作和离线样例，及原有五项走查。首次新用例未应用 Windows 文件适配导致超时，复用 002 的 Robolectric FileOps 后通过。包含演示记录保存和重开，未跑真机在线保存|
|构建|两种 Debug APK 及 Android 测试包构建成功。Lint 0 错误，14 项已有依赖版本提示|
|包检查|两包通过 apksigner v2 验证。aapt 检查均禁明文，仅 USB 专版回环地址信任工作区 CA。核对了 CA 字节一致性，两个包均未检出 PEM 私钥标记|
|未执行|adb devices -l 无实体设备，未验证安装与反向端口、系统授权、相机、实拍识别、在线保存重开与真实模型质量。未配置上游密钥、未调用计费模型、未公开部署或进行发布签名|

## 复现

在项目根目录按次序执行。首条命令准备依赖、证书并生成 USB 专版。主机测试复用 002 的环境，单元测试报告会被后续同名 Gradle 任务更新。

```powershell
pwsh -NoProfile -File .\gateway\phone.ps1 -PrepareOnly
.\build\gateway-env\Scripts\python.exe -m unittest discover -s gateway
.\gradlew.bat -I specs/003-live-recognition/integration.gradle :core:data:testDebugUnitTest --tests '*UsbContractTest' --no-configuration-cache --console=plain
.\gradlew.bat -I specs/002-modern-naturalism/verify.gradle -I specs/003-live-recognition/integration.gradle :app:testDebugUnitTest --tests '*ConnectionTest' --tests '*PreviewTest' --no-configuration-cache --console=plain
.\gradlew.bat assembleDebug :core:domain:test --rerun :core:data:testDebugUnitTest --rerun :app:testDebugUnitTest --rerun :core:data:assembleDebugAndroidTest :app:assembleDebugAndroidTest :app:lintDebug --continue --console=plain
```

## 本轮产物 SHA-256

- build/usb/GeoLens-usb.apk · 1.0-usb · `7CFB932DC0FBA820E91281CD7C927DBB662539494C81DB2A78A01233294F22EC`
- app/build/outputs/apk/debug/app-debug.apk · 1.0 · `2A90D2BF06659E02A7C22275E51E53B7360BF7E2DBDDD490242F00EFDC8B39F9`

重新生成 USB 证书或更换调试签名会改变包摘要。USB 脚本会复用默认 Debug 产物路径构建后复制专版，重新运行普通 assembleDebug 可恢复普通版本。

[真机流程](quickstart.md) · [反馈模板](feedback.md) · [契约](contracts/gateway.md)
