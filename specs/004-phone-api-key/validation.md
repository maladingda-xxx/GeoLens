# 004 本机验证 · 2026-12-13

- Kotlin 50 项测试通过，领域 13、数据 22、应用 15。直连使用本地 HTTPS 供应商替身，检查发送同意、图片 JSON、单次发送、切换凭据、追问、事实校验、任务模板、供应商错误及回包截断。
- Robolectric Compose 共 7 项通过。覆盖手机 Key 输入与开启、切换方式清除、原有网关设置、离线样例、图鉴和布局回归。
- 1.1（versionCode 2）普通 Debug 构建通过，Lint 0 错误和 14 条既有依赖更新提示。签名 v2 验证通过。包未包含 USB CA，未发现测试 Key 或 PEM 私钥标记，明文网络禁用。
- [可分享 APK](../../build/share/GeoLens-1.1.apk)（含界面优化构建）SHA-256 为 `05CCC22AA4F0867F0E65A100A82DF1A2D6774D13DB9F859F50609FCDF0AB1CC0`。
- adb 无实体设备，且当前环境未配置个人模型 Key。真机安装和实拍访问百炼仍待验收。

```powershell
.\gradlew.bat assembleDebug :core:domain:test --rerun :core:data:testDebugUnitTest --rerun :app:testDebugUnitTest --rerun :app:lintDebug --continue --console=plain
.\gradlew.bat -I specs/002-modern-naturalism/verify.gradle -I specs/003-live-recognition/integration.gradle :app:testDebugUnitTest --tests '*ConnectionTest' --tests '*PreviewTest' --no-configuration-cache --console=plain
```
