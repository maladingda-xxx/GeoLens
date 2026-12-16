# GeoLens 1.2 · 本机识别与分享

[取景范围](preview/screen-frame.png) · [识别结果](preview/screen-local.png) · [照片对照](preview/screen-split.png) · [发现海报](preview/poster.jpg) · [演变动图](preview/river.gif)

## 使用

1. 在镜头中拍照或从相册导入。确认页标出送给本机模型的中央方框。首次使用不用登录、联网或申请密钥。启用在线服务后可在发送前改用本机识别。在线失败不会自动转换为本机结果。
2. 结果页先展示初步判断和局限，可查看依据、保存到图鉴或分享。正式任务允许匹配类别的本机发现和在线发现。演示记录不能用于正式任务。旧版图鉴中的 MOCK 内容保持原有来源。
3. 地球时光机支持拖动、逐步查看、播放暂停、照片对照。减动效时播放改为逐阶段跳转。河谷、台地的本机剖面来自已审阅的本地科普目录，属于通用示意。照片对照不代表地理配准。在线生成保留逐次授权流程。
4. 海报在本机绘制成 1080 × 1440 JPEG，使用预览中的照片和文字，不复制原始元数据。分享前需检查画面本身是否包含私人信息。可通过系统文档选择器保存图片。演变动图以 480 × 540 GIF 导出，仅包含示意和阶段名。系统分享使用只读的临时 URI，缓存目录只开放 posters，后续生成文件时清理超过 24 小时的导出副本。

## 模型与限制

- 使用 [TinyCLIP](https://github.com/microsoft/Cream/tree/main/TinyCLIP) 的 ViT-8M-16-Text-3M-YFCC15M。上游 [ONNX Community 量化权重](https://huggingface.co/onnx-community/TinyCLIP-ViT-8M-16-Text-3M-YFCC15M-ONNX/blob/main/onnx/model_quantized.onnx) 通过 ModelScope 同名仓库取得，已与上游 SHA-256 比对。随包保留 [MIT 许可](../../core/data/src/main/assets/vision/TinyCLIP-LICENSE.txt)。
- [导出脚本](export.py) 使用英文提示词原型，预先计算文本向量，仅发布视觉分支和 46 列的相似度矩阵。其中 24 列对应自然观察主题，其余列用于排除不支持的内容。顺序与 LocalVision.kt 中的 FieldLabels 一致。模型约 9 MB，在 Android 使用 ONNX Runtime 1.22.0 CPU 推理。
- 相似度没有校准为概率。最高分低于 0.35、与第二名差距小于 0.006 或最匹配排除类时提示补拍。河谷和台地另要求差距至少 0.018 才匹配科普剖面。这些数值是初始启发式设置，需用独立实拍集校准。多主体、插画、低光和纹理相近的物体可能误判。尚未测量准确率。该模型不支持物种、岩性或年代鉴定，也不生成自由问答。
- 如需重新导出，将上游 model_quantized.onnx 命名为 ms.onnx，另将 [OpenAI CLIP BPE 词表](https://github.com/openai/CLIP/blob/main/clip/bpe_simple_vocab_16e6.txt.gz) 命名为 vocab.gz 放在工作目录。用 Python 3.11、onnx 1.19.1、onnxruntime 1.31.1、numpy 和 Pillow 执行 export.py，后面可传入待测照片路径。核对输出后将 nature.onnx 放入 core/data/src/main/assets/vision。正常构建直接使用随包模型。

## 2026 年 12 月 14 日验证记录

- 普通 Debug 安装包 GeoLens-1.2.apk，versionCode 3，65,305,168 字节。APK v2 签名验证通过。SHA-256 为 `06B38C6871B5ED7446ED4CCEF32267AD895A529D885DE698F381E93BE6816750`。
- 53 项单元测试与 10 项主机走查通过。Lint 为 0 错误，10 条依赖升级提示与 1 条 KTX 写法建议。Android 设备测试包已编译，当前未连接真机。
- 主机加载实际模型，导入河谷照片并得到“河流峡谷”。海报尺寸为 1080 × 1440，不含 EXIF。动图为 43 帧、7.9 秒，已逐帧解码。此结果仅用于功能验证。

## 复验命令

```powershell
.\gradlew.bat :core:domain:test :core:data:testDebugUnitTest :app:testDebugUnitTest :app:assembleDebug :app:lintDebug :app:assembleDebugAndroidTest
.\gradlew.bat -I specs/002-modern-naturalism/verify.gradle -I specs/003-live-recognition/integration.gradle -I specs/006-discovery/host.gradle :app:testDebugUnitTest --tests '*DiscoveryTest' --tests '*ConnectionTest' --tests '*PreviewTest' --no-configuration-cache
```

第二条命令只在主机单元测试中替换为桌面版 ONNX Runtime，加载与 APK 相同的模型。使用项目已有的河谷照片导入、真实推理、图鉴重开及导出检查。预览文件生成于 build/field-preview。Windows 主机路径分隔符与 AndroidX FileProvider 的路径规则不同，提供方读权限单独由设备测试 PosterShareTest 覆盖。实体设备仍需实测 Android 原生推理、相机和选图、文件保存、接收方打开 JPEG/GIF、权限与帧率。
