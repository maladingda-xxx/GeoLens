# 技术计划

独立 gateway/ 服务使用 Python 3.12+、aiohttp、Pydantic、Pillow 和 cryptography。以单用户联调为界，在 127.0.0.1 上启用 TLS 和短时 Bearer，限制频率、并发和总调用，拒绝重放。网关调用可配置 HTTPS Chat Completions 视觉模型，采用中文 JSON 提示及严格校验。模型地址和密钥不从手机接收。默认示例为百炼 qwen3-vl-plus 非思考模式。任务使用模型在本地授权模板内选择。事实和模板直接读取 core/data 资源。

Android 沿用 Compose、MVVM、Retrofit 与 Room。设置页增加用户主动发起的免照片连接检查，短时凭据继续仅内存保存，错误可恢复。复用镜头、任务、时间轴、图鉴页面和动画。USB 调试通过 adb reverse 和仅 Debug 可用的本机专属证书，不放宽全局 TLS。反馈用请求编号、操作、状态与耗时。

宪章检查通过。闭环优先，事实与复原分离且不设具体年代，演示及逐次确认保留，照片二次去元数据，网关与领域分离，沿用既有视觉。单独记录本机替身测试、构建、真机和真实计费结果。
