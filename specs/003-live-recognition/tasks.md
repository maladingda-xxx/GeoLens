# 开发任务
- [x] T001 在 gateway/test_gateway.py、core/data 测试目录建立可执行的鉴权、隐私、成功响应与非法模型输出用例。
- [x] T002 依赖 T001。gateway/ 实现受限 HTTPS 网关和模型适配，先验证照片与追问，再验证演变、任务及错误映射。
- [x] T003 依赖 T002。core/data、app 设置增加显式连接检查、接收方说明和可恢复错误，检查模式切换和任务约束。
- [x] T004 依赖 T003。gateway/ 提供本机 HTTPS 证书与 USB 启动工具，Debug 限定信任，运行本机跨端测试。
- [x] T005 构建 APK、JVM 与 lint，更新 README、quickstart、validation 及反馈模板。
- [ ] T006 授权真机和真实模型验收四类照片、追问、保存重开、任务与演变。