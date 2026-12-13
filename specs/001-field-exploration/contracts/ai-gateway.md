# Contract: AI 探索网关 v1

范围：FR-003–008、FR-011、FR-016。定义 GeoLens 客户端和用户已授权网关之间的契约，不是厂商的通用 API，也不是本项目已上线的服务。Mock 对应同一领域结果类型，不通过 HTTP。已决定不在本项目创建、部署或付费测试生产网关。

## 请求边界

- Base URL 为操作者明确配置的 HTTPS 根路径（应用将下列相对路径附加到根路径下，例如 `/exploration/`）。禁止明文传输、URL 内嵌账号密码、跨源重定向、关闭 TLS 校验。设置页先验证配置格式，不自动探测服务或上传文件。
- 可使用网关发放的短时会话凭据 `Authorization: Bearer …`，只在进程内保存，不写入构建配置、APK、应用日志、文件或数据库。访客可用演示而不配置认证。生产密钥由网关管理，服务端负责鉴权、配额和模型适配；真实在线验证需明确授权。
- 各请求携带客户端生成的 `requestId`（UUID），响应回显。客户端每次根据当前操作、图片会话和已同意的网关确认发送；更换接收方、用途、照片或任务上下文后不得复用确认。取消会尝试取消传输，但不能撤回服务端已经收到的数据，且客户端不得采用迟到结果。
- 初始客户端边界：JPEG 长边 ≤ 1600 px、编码体积 ≤ 2 MiB；服务器可以拒绝更小限制冲突的请求。请求只提交重新编码的像素，不提交原名、文件路径、外部 URI、EXIF/XMP 或坐标。请求文本、响应长度、历史轮数另有下式约束；未界定的扩展字段忽略，不执行其中的代码、指令或链接。
- 接受分层 JSON DTO（数据传输对象），用显式枚举、长度、范围、前置关系校验，再映射领域结果。元数据字段非法、`requestId` 不匹配或超出上限不入库。响应解包上限 256 KiB（独立于 `Content-Length`），错误体也作限制和脱敏，不展示原始服务端调试信息。

## 操作

| 方法及相对路径 | 请求 | 成功响应 `data` |
| --- | --- | --- |
| `POST v1/observations/analyze` | `multipart/form-data`：`image` 为 `image/jpeg`，`input` 为 `application/json`，含 `requestId`、`locale`（`zh-CN`） | `category`、`title`、`clues[]`、`candidates[]`、`uncertainty`、`nextObservation`、`timelineEligible`。`category` 是 `ROCK`、`PLANT`、`FOSSIL`、`LANDFORM`、`UNKNOWN` 中之一；`candidates[]` 元素含 `label` 与 `reason`；证据不足允许 `UNKNOWN`。 |
| `POST v1/observations/ask` | 同上两 part；`input` 含 `requestId`、`locale`、`context`（当前分类和线索）、`history[]`（至多最近 8 个完成轮次，每个为 `question`、`answer`）、`question`（1–500 字符） | `answer` 和 `uncertainty`。历史只包含同一照片会话问答，不包含图鉴历史；客户端可保存更多本地轮次，不外发更早轮次。返回内容只作为文本科普。 |
| `POST v1/evolutions/generate` | 同上两 part；`input` 含 `requestId`、`locale`、`context`（当前分类和线索）、`factCatalogVersion`、`allowedFactIds[]`；不传地点或其他发现 | `title` 和 `stages[]`（3–8 个）或业务错误 `INSUFFICIENT_EVIDENCE`。阶段结构见下节。 |
| `POST v1/missions/suggest` | `application/json`：`requestId`、`locale`；另按同意分别携带 `interests[]`、`recentCategoryCounts`（分类计数，不含标题、照片等）、`regionHint`（最小化到 0.1° 坐标网格，不含原定位）。未勾选的字段缺省，不得传默认值推断同意。 | `suggestions[]`（1–3 条），每条 `templateId`、`category`、`reasonCode`（`INTEREST`、`RECENT_ACTIVITY`、`REGION_CONTEXT`、`GENERAL` 之一，且与实际提供信息一致）。任务目标、完成条件和安全措辞由端上内置模板生成，不接受控制位置、采样或导航的模型指令。 |

`context` 仅 `{category, clues}`，沿用首轮限制。`recentCategoryCounts` 是类别枚举到非负整数的对象；选了 `regionHint` 时只有整型 `latCell` 和 `lonCell`，取 `floor(latitude × 10)` 与 `floor(longitude × 10)`；无法得到获准的有效位置则省略。任务模板 ID 必须在应用目录中，任务 `category` 用分析类别枚举或 `null`（不限类别）。上述 `data` 字段默认必填。`title`、`label` ≤ 80 字符，`answer` ≤ 2,000，其余自由文字每字段 ≤ 500；`clues[]` 1–6 条，`candidates[]` 0–3 条（非 `UNKNOWN` 至少 1 条），兴趣和事实条目列表随本地小型目录上限校验。所有字符串必须为非空可读文本，不渲染远端 HTML。首次成功后的问答、演变或建议失败不会覆盖已有成功内容。

## 阶段与科学标注

`stages[]` 元素必有 `order`（从 0 连续编号）、`name`、`sceneCue`（`DEPOSITION`、`LIFT`、`EROSION`、`PRESENT` 或 `STATIC`）、`reconstruction`（与照片相关的复原文本，允许空值）和 `factIds[]`（允许空数组）。`age` 为 `null`（未知）或 `{olderMa, youngerMa}`（距今百万年）。

- 至少有一项复原说明或一个有效事实条目；每个已知时间范围须符合模型中的范围和顺序规则。未知 ID 不允许显示为事实；剔除后若阶段无有效内容，整组作为不完整处理。
- `factIds` 只引用本地已核验的条目，显示本地规范描述和来源；不显示网关自报的事实正文或任意链接。`reconstruction` 始终显示「推测性复原」，`age` 若非未知只作为这一推测的时间范围，不能附在本地通用事实下冒充证据。阶段可以同时显示两种内容，标签分别呈现。
- 剖面只消耗本地 `sceneCue` 枚举。不接受生成 SVG、动画脚本、任意坐标路径、远端图片或设备操作。

## 响应与故障处理

- 成功为 HTTP 200，JSON 顶层 `{version: 1, requestId, data}`；预期业务失败为 `{version: 1, requestId, error: {code}}` 且非 2xx。成功与错误互斥。未知版本、空体或不合规结构 → 「响应不完整」；不要将错误当作空列表成功。
- `400` / `413` / `415`：输入无效或图片过大/不支持 → 重选或缩小；`401` / `403` → 检查配置或更新会话凭据；`422` 且 `INSUFFICIENT_EVIDENCE` → 保留识别、建议补拍或另开演示；`429` → 等待再试；`5xx`、断网或 DNS/TLS 错误 → 提示失败与人工重试。其它状态给通用失败，禁止跨源重定向或补发。
- 建议客户端总截止时间：分析和问答每操作 45 秒、时光机 60 秒、任务 30 秒，截止后允许人工重试；不自动重放产生费用的请求。每个观察同时只允许一个网络动作；任务用独立请求状态。切换照片、模式或收到不匹配的响应时不修改当前会话。
- 检查：测试服务器覆盖允许/禁止的字段、重定向、非法 JSON、回复过大、错误状态、超时与取消；用真正获授权的多模态网关分别验收四类图片及至少一次在线演变。测试服务器响应不计作真实 AI 成功。

## 契约样例：演变成功响应

这里的事实 ID 是示意值。测试目录须显式提供该条目；生产目录没有对应 ID 时不得显示该事实。地点复原和年代不能从此样例复用为真实结论。

```json
{
  "version": 1,
  "requestId": "5f0e46a2-8685-4e6a-a6ba-6fc064d86c9f",
  "data": {
    "title": "河谷形成的示意推演",
    "stages": [
      {
        "order": 0,
        "name": "早期沉积",
        "sceneCue": "DEPOSITION",
        "age": null,
        "reconstruction": null,
        "factIds": ["demo.sedimentation"]
      },
      {
        "order": 1,
        "name": "河流切入",
        "sceneCue": "EROSION",
        "age": null,
        "reconstruction": "这类沟谷可能经历了持续的流水下切。",
        "factIds": []
      },
      {
        "order": 2,
        "name": "现今形态",
        "sceneCue": "PRESENT",
        "age": null,
        "reconstruction": "若流水下切是主因，平行开展的侧向侵蚀可能改变谷壁形态。",
        "factIds": []
      }
    ]
  }
}
```
