# Verify · 002 现代自然主义

2026-12-13，Windows，现有 JDK 25、SDK 37 和 Gradle Wrapper。项目无 Git 元数据，使用 Spec Kit 的 PowerShell 脚本创建 002、设置计划、解析任务模板、检查前置条件。未创建仓库或切换分支。

## 构建与回归

| 检查 | 结果 |
| --- | --- |
| assembleDebug | 成功，app/build/outputs/apk/debug/app-debug.apk，19,854,254 字节，minSdk 24，targetSdk 37 |
| apksigner verify --verbose | 成功，v2 调试签名。SHA-256 见下 |
| :core:domain:test | 强制重跑，13 通过 |
| :core:data:testDebugUnitTest | 强制重跑，18 通过 |
| :app:testDebugUnitTest | 强制重跑，15 通过，含新增 4 项展示逻辑测试 |
| 可选 Robolectric 主机 UI | 5 通过，见下 |
| :app:lintDebug | 0 错误，14 条版本更新提示（5 GradleDependency、9 NewerVersionAvailable），保留原依赖版本 |
| :app:assembleDebugAndroidTest 和 :core:data:assembleDebugAndroidTest | 测试 APK 编译成功，未在设备上运行 |
| 包内资源 | 七张摄影逐一与源文件比对长度和 SHA-256，无缺失或变化。四张演示图、四份 JSON 与来源文件存在 |

APK SHA-256 为 `31DCDA6C327A56C44BB6D21AF022E325A61C817FE540598EE249F42B370961A4`。包名保持 com.example.geolens。没有使用发布密钥。

```powershell
.\.specify\scripts\powershell\check-prerequisites.ps1 -Json -RequireSpec -RequireTasks -IncludeTasks
.\gradlew.bat assembleDebug :core:domain:test :core:data:testDebugUnitTest :app:testDebugUnitTest :core:data:assembleDebugAndroidTest :app:assembleDebugAndroidTest :app:lintDebug
.\gradlew.bat -I specs/002-modern-naturalism/verify.gradle :app:testDebugUnitTest --tests '*PreviewTest' --no-configuration-cache
.\gradlew.bat :core:domain:test --rerun :core:data:testDebugUnitTest --rerun :app:testDebugUnitTest --rerun
& "$env:ANDROID_HOME\build-tools\36.0.0\apksigner.bat" verify --verbose app/build/outputs/apk/debug/app-debug.apk
```

## 主机界面走查

[18 张截图](preview.md)来自 API 35 的 Robolectric Native Graphics 主机测试，输出到 build/field-preview。可选初始化脚本只给测试加入 Robolectric 和 Compose Test，首次运行需要下载测试依赖。Windows 的 Robolectric 文件接口没有完整实现 Android 的 lstat、rename 和 remove，测试中的 FileOps 将这三项映射到测试临时目录的实际文件操作。没有修改生产存储、网关或业务数据。运行时 JDK 有原生访问警告，主机测试中曾有未指明资源的关闭警告，设备行为待核查。

1. screens 在 390×844dp 检查所有入口、剖面切换、地貌样例、连续两次追问、保存、收藏、重开问答和已存演变、取消删除与确认删除。
2. mission 从任务镜头保存岩石演示，验证完成反馈、真实成就仍为零和撤回后恢复进行中。
3. compact 在 320×640dp 夜间模式检查品牌排版和相机权限入口。
4. largeText 在 320×680dp、字体比例 1.6 检查首页、样例分析、取消保存、减少动态效果及图鉴。
5. invalidConnectionAndOfflineFallback 验证 HTTP 地址被拒绝、演示来源仍可见、收藏空态可清除筛选。

走查中修复了窄屏品牌换行、收藏筛选文字只露出一半、保存浮层覆盖时光机按钮、保存与会话演变复用相同键的问题。对比度按 sRGB 相对亮度计算，浅色正文 13.58:1、次级文案 6.30:1、赭色文字 6.10:1、主按钮 8.52:1。深色正文 15.07:1、次级文案 10.40:1、主按钮 5.99:1。数值仅针对指定纯色组合，照片底图与实际强光场景仍需实测。

## 验收边界

两次 adb devices -l 均无授权设备。按宪章未使用模拟器。真机 CameraX、系统选图、实际权限弹窗、前后台定位、轨迹手势和标记命中、触觉、读屏、异形屏系统栏、进程重启和备份迁移仍待实测。没有连接真实网关，未执行户外多人体验验收。主机走查与网关单测不代表这些条件通过。后续按 [quickstart](quickstart.md) 验收。
