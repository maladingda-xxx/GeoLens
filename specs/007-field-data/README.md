# GeoLens 1.3.1 真机测试版

## 体验路径

- 在线识别使用个人 API Key。在「我的 → 设置 → 使用在线服务」选择百炼并输入个人 Key，进程结束后需重新输入。本测试包未配置托管服务。
- 镜头可拍摄或导入。离线流程对取景框做 TinyCLIP 分类，同时测量色调分布和相邻像素明暗差异。可在「查看判断依据」阅读相关资料。颜色占比不是置信度。模型仍只有 24 个自然主题，无独立准确率结论。
- 河流峡谷、河谷、台地边缘、岩壁、层状岩石、瀑布在区分度足够时可组合 3 至 4 个讲解阶段。最后一帧回到取景框实测信息。演变与剖面均为科普假设。在线演变以照片、线索和可用资料生成 3 至 8 个阶段，允许证据不足。关于年代的规则可拦截常见的数字表达，仍需核对模型推断。
- 普通 APK 不包含固定问答和模拟照片。首页保留两篇地貌科普案例。旧图鉴记录保留来源，演示不参与正常推荐、正式任务和导出。开发测试样例需要显式传入 `-PgeoLensLab=true`，只影响 Debug。
- 探索页点击「定位查找」，大致位置即可。已授权时，进入探索页或地图会使用系统前台定位，跨页可复用一分钟内的位置，应用进入后台清除该临时位置。可手动重新定位。按手机位置在本机计算直线距离，展示最近三处，可点进详情查看地图。没有定位时仍可检索园名、英文名和地质主题，不展示距离推荐。标记表示目录参考点，不代表入口、园区边界、通行条件或实拍地质证据。保存地点的记录也可查看最近园区。任务按兴趣、最近 30 条真实记录、日期和较少观察的类别推荐。
- 地图默认显示离线陆地、河湖与园区概览，放大到街区时仅有网格与标记。点击「加载在线底图」并确认后，后续每次打开地图均按当前视野向 OpenStreetMap 请求瓦片，可能透露所查看的区域。点「切换离线」关闭。绿点可打开园区资料。离线时仍可记录路线。不可作为导航。
- 在公园详情、地图定位后或带地点的图鉴记录上，可单独确认查询天气或三维地形。天气坐标取到 0.1°，地形中心取到 0.01°，请求 9 × 9 个采样点，形成可拖动旋转的当代高程示意。点距约 556 m，纵向夸张。没有推算史前高程。
- 「我的」可分享不含照片、坐标、轨迹和问答的文字摘要。「我的 → 设置 → 迁移图鉴」支持 Android 8 及以上手动导出或合并 .gls 副本。系统文件选择器可使用已经安装的云盘提供程序。最多 500 条、512 MiB，单条元数据最多 512 KiB。副本含照片、分析、问答、收藏、时间和演变。照片及文字自身仍可能包含隐私信息。位置字段、路线、任务、模型密钥均不参与迁移。恢复会重编码照片，可能有轻微画质变化。已有同 ID 记录不会被改写。未实现自动同步、账号或远程删除。

## 资料和服务

- [UNESCO Global Geoparks](https://data.unesco.org/explore/dataset/eg0001/) 的 2026-11-17 目录含 241 个参考点。取名称、坐标、链接，添加中文名和描述关键词。关键词只表示原文提及，可能包含比较对象。改编后的 [parks.json](../../core/data/src/main/assets/field/parks.json) 单独按 [CC BY-SA 4.0](https://creativecommons.org/licenses/by-sa/4.0/) 提供。可下载 [源 JSON](https://data.unesco.org/api/explore/v2.1/catalog/datasets/eg0001/exports/json) 后从仓库根目录运行 `py -3.11 specs/007-field-data/parks.py build/unesco.json`。更新前复核索引、名称和许可。
- [facts.json](../../core/data/src/main/assets/field/facts.json) 记录 12 条一般原理与案例，含美国国家公园管理局和 USGS 的原文链接。客户端及网关使用同版本目录。一般原理和异地案例不能证实本次照片的岩性或年代。端侧用关键词选取延伸阅读，网关为追问匹配背景资料，尚无区域地层模型。
- 离线概览取自 [Natural Earth 1:50m 自然地理矢量数据](https://www.naturalearthdata.com/downloads/50m-physical-vectors/)。[转换脚本](physical_map.py) 读取 v5.1.2 版 GeoJSON 并校验 SHA-256，转换为 16 位 Web Mercator 坐标。可在仓库根目录运行 `py -3.11 specs/007-field-data/physical_map.py` 重新生成 physical.bin。
- 地图测试使用 [OpenStreetMap](https://www.openstreetmap.org/copyright) 的[标准瓦片服务](https://operations.osmfoundation.org/policies/tiles/)，使用独立 User-Agent、按响应头缓存、只加载可见区域。公开大规模发行前需评估相应地区的地图供应、数据要求及服务容量。
- Debug 版使用 Open-Meteo [天气](https://open-meteo.com/en/docs)和[高程](https://open-meteo.com/en/docs/elevation-api)，高程数据来自 Copernicus DEM GLO-90，展示时对原数据采样并夸张显示。请遵循[服务条款](https://open-meteo.com/en/terms)和 [CC BY 4.0](https://creativecommons.org/licenses/by/4.0/)。免费端点仅供非商业测试，Release 隐藏相应按钮。商业发行需要有授权的服务和实际设备验证。
- 副本按独立随机盐、PBKDF2-HMAC-SHA256（600000 轮）和 AES-256-GCM 分条处理。每条包含索引和总数派生的 nonce。全部验证通过以后才写入数据库。请使用长且唯一的口令，只导入本人可信文件。参考 [Android 加密建议](https://developer.android.com/privacy-and-security/cryptography) 和 [OWASP](https://cheatsheetseries.owasp.org/cheatsheets/Password_Storage_Cheat_Sheet.html)。

## 托管网关

沿用 aiohttp 及已有模型协议。使用单机 SQLite 记录过去 24 小时的请求号、网络地址的带密钥摘要和时间，过期数据在后续计费请求时清理。默认每个 IPv4 或 IPv6 /64 每分钟 5 次、滚动 24 小时 20 次，全局 24 小时 200 次。共用网络可能共用配额。并发上限为 2。模型调用前记账，失败也可能消耗额度。应用不自动重复付费请求，重试需重新确认。请求次数无法保证账单金额，上游还应设置预算并监控实际用量。

1. 单机 Linux 试点部署可把 gateway 下的 Python 源码、requirements.txt 以及 core/data/src/main/assets/field 下的 facts.json、mission_templates.json 以原目录层级放至 /opt/geolens。不要拷贝 .local、开发证书、密钥或构建目录。使用 Python 3.11 及以上创建 .venv 并安装依赖。
2. 为 [服务单元](../../gateway/geolens.service) 配置仅管理员可读的 /etc/geolens/model.env。设置 GEOLENS_MODEL_KEY 和独立随机的 GEOLENS_QUOTA_SALT，后者至少 32 字符。可选 GEOLENS_MODEL_BASE、GEOLENS_MODEL（默认百炼北京兼容接口与 qwen3-vl-plus）、GEOLENS_MINUTE、GEOLENS_DAILY、GEOLENS_TOTAL。不要把服务密钥写入 APK 或提交到版本库。
3. 网关只监听 127.0.0.1:8090。配置同机 [Caddy](../../gateway/Caddyfile)，用 GEOLENS_HOST 指定真实域名，由其终止 HTTPS、覆盖 X-Real-IP。不要直接对外开放 8090。该模式对外匿名开放，适合限额试点。多代理、分布式限流、用户认证、生产监测和实际账单告警需在扩大流量前处理。
4. 构建时启用 `-PgeoLensService=https://实际域名/`，只传公开 HTTPS 根地址。新安装的托管版使用此接收方，设置中不显示个人 Key 或自建网关。老用户的离线选择保留，每次发送仍需确认。无地址的本地测试包保留可选的百炼直连和 USB 联调入口。网关状态检查不会调用模型。
5. 部署后用获准上传的实拍图走通首次识别、追问、动态演变、重复请求拒绝与断网重试。检查反代、供应商数据留存和真实账单。当前未部署公网服务。

## 验证命令

```powershell
& build/gateway-env/Scripts/python.exe -m unittest discover -s gateway
.\gradlew.bat :core:domain:test :core:data:testDebugUnitTest :app:testDebugUnitTest :app:assembleDebug :app:lintDebug :app:assembleDebugAndroidTest --offline
.\gradlew.bat -I specs/002-modern-naturalism/verify.gradle -I specs/003-live-recognition/integration.gradle -I specs/006-discovery/host.gradle :app:testDebugUnitTest --tests '*DiscoveryTest' --no-configuration-cache --offline
.\gradlew.bat -PgeoLensLab=true -I specs/002-modern-naturalism/verify.gradle -I specs/003-live-recognition/integration.gradle -I specs/006-discovery/host.gradle :app:testDebugUnitTest --tests '*ConnectionTest' --tests '*PreviewTest' --no-configuration-cache --offline
```

[照片检查](check_photos.py) 需要 Python、numpy、Pillow 与 onnxruntime。在仓库根目录运行，读取 7 张项目摄影图，对 6 张有目标类别的图片检查模型输出，另 1 张山景记录供人工查看。此集不足以评价识别准确率。主机界面测试使用桌面 ORT 和 Android 资源。网关自动测试连接测试上游，不消耗模型额度。

## 1.3.1 验证记录（2026-12-14）

- [离线地图预览](map-1.3.1.png) 和 [按距离推荐预览](nearby-1.3.1.png) 来自主机界面测试，当前位置由测试注入。测试从张家界切到北京房山，核验了按距离更新、跳转地图、关闭系统定位与撤销授权。电脑通过 HTTPS 请求一张公开区域的地图瓦片，返回 200 和 PNG。尚未接入真机验证手机定位与街道显示。
- 59 项 JVM 单元测试、4 项普通版主机测试、9 项开发版主机测试和 10 项 Python 测试通过。Android 测试包编译通过。
- 普通 Debug APK 共 65,376,798 字节，versionCode 5。v2 签名与 1.3 同证书，含 241 处园区和离线概览数据，已排除开发样例和旧地图插图。SHA-256 为 8372DF28C4F0EFCDCF1DB1CFFB937624C96ABF9EAB52F427230ECC9CB982DCAC。

## 1.3 验证记录（2026-12-14）

- [首页主机预览](home.png)。1.3 普通 Debug APK 为 65,060,364 字节，versionCode 4，已核验 v2 签名和包内资源。SHA-256 为 358EBA395EC99E48441EF83B19B8C952573BB2EF83B2266E09E1E7AFC0997D63。
- 58 项 JVM 单元测试、3 项普通版主机集成测试、9 项开发版主机测试、10 项 Python 网关测试通过。Lint 0 错误、12 条提示。Android 测试包已编译。ADB 未连接设备。
- 使用公开园区参考点对天气和高程发出实际 HTTP 请求，收到天气及完整的 81 点高程数组。未上传手机位置、图鉴或个人照片。7 张项目摄影图检查中 6 张与预设宽类别一致，另 1 张山景模型拒绝分类。该验证不覆盖植物细分类、化石和非自然对象。
- 仍待真实模型、域名反代、终端地图网络、相机与 GPS、真机云盘读写、账户同步及实际费用验证。
