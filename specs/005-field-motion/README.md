# GeoLens · 野外观察

2026 年 12 月 13 日的原生 Android 界面。以下图片来自 API 35 的 Compose 主机渲染。普通尺寸为 390 × 844 dp，另测 320 dp 小屏、612 × 1088 dp 宽屏、深色模式和 1.6 倍字号。点击图片可以查看原图。

| 探索 | 地图 | 镜头授权前 |
| --- | --- | --- |
| [![探索](preview/screen-home.png)](preview/screen-home.png) | [![地图](preview/screen-map.png)](preview/screen-map.png) | [![镜头授权前](preview/screen-lens.png)](preview/screen-lens.png) |

| 照片确认 | 观察手记 | 地球时光机 |
| --- | --- | --- |
| [![照片确认](preview/screen-confirm.png)](preview/screen-confirm.png) | [![观察手记](preview/screen-report.png)](preview/screen-report.png) | [![地球时光机](preview/screen-timeline.png)](preview/screen-timeline.png) |

| 图鉴空态 | 图鉴收藏 | 发现详情 |
| --- | --- | --- |
| [![图鉴空态](preview/screen-museum.png)](preview/screen-museum.png) | [![图鉴收藏](preview/screen-collection.png)](preview/screen-collection.png) | [![发现详情](preview/screen-detail.png)](preview/screen-detail.png) |

| 我的 | 设置 | 探索足迹 |
| --- | --- | --- |
| [![我的](preview/screen-profile.png)](preview/screen-profile.png) | [![设置](preview/screen-settings.png)](preview/screen-settings.png) | [![探索足迹](preview/screen-awards.png)](preview/screen-awards.png) |

| 探索任务 | 深色小屏 | 深色镜头 |
| --- | --- | --- |
| [![探索任务](preview/screen-tasks.png)](preview/screen-tasks.png) | [![深色小屏](preview/screen-small.png)](preview/screen-small.png) | [![深色镜头](preview/screen-darklens.png)](preview/screen-darklens.png) |

| 大字首页 | 大字镜头 | 大字图鉴 |
| --- | --- | --- |
| [![大字首页](preview/screen-scaled.png)](preview/screen-scaled.png) | [![大字镜头](preview/screen-bigfont.png)](preview/screen-bigfont.png) | [![大字图鉴](preview/screen-bigbook.png)](preview/screen-bigbook.png) |

| 宽屏 · 已保存一条演示 | 宽屏 · 深色 |
| --- | --- |
| [![宽屏浅色](preview/screen-wide.png)](preview/screen-wide.png) | [![宽屏深色](preview/screen-widedark.png)](preview/screen-widedark.png) |

## 交互

- 首页默认浅色，深色下保留同一张雪山封面。「我的 → 设置 → 外观」可以切换浅色、深色或跟随系统，选择保存在本机。
- 首页上滑收起大标题。最近发现优先显示保存的照片，不足三张时补充标注「示例」的观察提示，点开可进入镜头。示例不会写入图鉴或计入任务。点湖面上的问题可打开河谷演变示例。
- 镜头左上角返回原栏目。授权后可轻触取景位置对焦。识别前仍需确认照片，在线发送需要另行确认。拖动照片下方的横条，可切换照片和手记的可见比例。
- 地图右上角按需定位，拖动面板横条可收起、停在中间或展开。空白地图的等高线和河流是插图。显示真实位置、地点或路线时使用本地投影网格。距离与时长按同一轨迹段内的相邻采样点估算，暂停区间不计入。地图不可用于导航。
- 图鉴支持双指调整一至三列，大字体时保持单列。长按条目可收藏、分享文字摘要或申请删除。分享由系统选择器完成，不附照片和坐标。打开详情后向下拖动照片即可返回。
- 时光机拖动时连续变化，松开后吸附到阶段。开启「我的 → 设置 → 减少动态效果」可关闭主要动效。

## 设计与验证

[设计稿和插图生成记录](prompts.md) 记录了内置 imagegen 使用的提示词。Android 12 及以上开启硬件加速时，探索页在底栏范围内模糊背后的内容。旧系统及软件绘制使用半透明底色。主机渲染图无法验证硬件模糊或测量实际流畅度。设备系统栏由 Android 绘制。相册使用系统选择器，未预读用户照片。

以下命令在 Windows 项目根目录运行。主机测试沿用 [PreviewTest](../002-modern-naturalism/host/PreviewTest.kt)，输出至 `build/field-preview`。

```powershell
.\gradlew.bat assembleDebug :core:domain:test :core:data:testDebugUnitTest :app:testDebugUnitTest :app:lintDebug :app:assembleDebugAndroidTest --offline
.\gradlew.bat -I specs/002-modern-naturalism/verify.gradle :app:testDebugUnitTest --tests '*PreviewTest' --no-configuration-cache --offline
```

51 项单元测试通过，覆盖领域、数据层和应用。7 组主机走查通过，覆盖观察示例、宽屏单条记录、外观切换与偏好存储、页面跳转、面板拖动、返回、任务、样例识别、追问、收藏、长按菜单、删除与离线回退。Lint 为 0 错误、14 条依赖更新提示。调试包使用 v2 签名。

当前未连接实体设备。实机相机取景与对焦、定位、振动、系统手势、户外可读性以及 60/120 Hz 下的帧时仍待验证。
