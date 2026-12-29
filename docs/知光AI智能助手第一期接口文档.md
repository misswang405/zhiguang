# 知光 AI 智能助手第一期接口文档

v1.0 · 2026-12-15 · 前后端联调设计稿，接口尚未实现

对应[需求文档第四节 A01～A08](./知光AI智能助手需求文档.md)和[接入指南第五节](./知光AI智能助手接入指南.md)。第一期只做独立聊天和历史管理。AgentScope 在服务端工作，前端无需安装其 SDK。帖子检索、收藏、引用、工具进度和模型切换不在本期范围。旧 Spring AI 接口不变。

## 1. 先跑通一次问答

第一次发消息只需按顺序调用两个接口。先创建会话，拿到会话 ID，再把该 ID 和问题一起交给流式接口。之后在同一窗口追问时，直接复用会话 ID，每轮换一个请求编号。

| 编号 | 方法 | 完整路径 | 使用时机 | 成功状态 |
| --- | --- | --- | --- | --- |
| 01 | POST | `/api/v1/agent/sessions` | 空白页首次发送 | 201 |
| 02 | GET | `/api/v1/agent/sessions` | 打开历史列表 | 200 |
| 03 | GET | `/api/v1/agent/sessions/{sessionId}/messages` | 恢复对话、加载更早消息 | 200 |
| 04 | DELETE | `/api/v1/agent/sessions/{sessionId}` | 确认删除 | 204 |
| 05 | POST | `/api/v1/agent/chat/stream` | 提问、追问或主动重试 | 200 SSE |
| 06 | POST | `/api/v1/agent/tasks/{requestId}/stop` | 停止正在生成的回答 | 200 |

| 名称 | 示例 | 怎么记 |
| --- | --- | --- |
| sessionId | 101 | 一整个对话窗口。新建窗口才换 |
| requestId | b49ca76a-4572-42f7-9915-4b3e81d0ce46 | 一次生成任务。停止时用这个编号 |
| 消息 id | 301 和 302 | 同一轮中，问题和回答各有自己的编号 |

## 2. 通用约定

- 前缀 `/api/v1/agent`。所有请求携带 `Authorization: Bearer <accessToken>`，由后端从 JWT 取得当前用户。会话、消息和任务均校验归属。
- 普通请求有正文时使用 `Content-Type: application/json`。普通响应直接返回 JSON 对象，204 无正文。响应禁止缓存，建议设置 `Cache-Control: private, no-store`。
- 会话和消息 ID 均为十进制字符串，不转换为 JavaScript Number。时间为带时区的 ISO 8601 字符串。路径中的占位符用真实值替换。
- 普通接口复用工程 apiClient.ts。流式请求沿用其服务地址、Bearer 凭证、credentials: include 和已有 XSRF 请求头规则，单独读取响应流。
- 本文的分页范围、标题长度、输入上限、状态码及轮询间隔为首版建议值。示例数据仅用于联调。

## 3. 会话管理

### 3.1 新建会话

`POST /api/v1/agent/sessions`　请求体为 `{}`。首次发送问题时调用，成功后使用返回的 id 发起对话。点击“新建对话”只清空当前视图，不立即请求。

成功示例（201）：

```json
{
  "id": "101",
  "title": "新对话",
  "createdAt": "2026-12-15T10:00:00+08:00",
  "updatedAt": "2026-12-15T10:00:00+08:00"
}
```

首条问题保存成功后，后端取问题前 30 个字符作为标题，换行替换为空格。未收到问题的空会话不进入历史列表。发送失败时保留已创建的会话 ID，重试无需再创建。

### 3.2 获取我的会话

`GET /api/v1/agent/sessions?limit=20`

| 查询参数 | 类型 | 必填 | 说明 |
| --- | --- | --- | --- |
| limit | 整数 | 否 | 默认 20，范围 1～50 |
| cursor | 字符串 | 否 | 首次省略，下一页传上次返回的 nextCursor，需 URL 编码 |

成功示例（200）：

```json
{
  "items": [
    {
      "id": "101",
      "title": "用一句话解释缓存",
      "createdAt": "2026-12-15T10:00:00+08:00",
      "updatedAt": "2026-12-15T10:00:05+08:00"
    }
  ],
  "nextCursor": null
}
```

按更新时间和 ID 倒序。只返回本人未删除的非空会话。nextCursor 为 null 表示已到底，空列表返回 items 为空数组。游标由后端生成，前端不解析。新增消息或生成结束后刷新首屏，按 id 去重。

### 3.3 获取历史消息

`GET /api/v1/agent/sessions/101/messages?limit=30`

limit 默认 30，范围 1～100。首次获取最新一页，向上滚动时携带 cursor 读取更早的消息。每页内部按消息产生顺序从旧到新排列，旧页插入列表头部，按消息 id 去重。

成功示例（200）：

```json
{
  "items": [
    {
      "id": "301",
      "requestId": "b49ca76a-4572-42f7-9915-4b3e81d0ce46",
      "role": "user",
      "content": "用一句话解释缓存",
      "status": "completed",
      "createdAt": "2026-12-15T10:00:01+08:00"
    },
    {
      "id": "302",
      "requestId": "b49ca76a-4572-42f7-9915-4b3e81d0ce46",
      "role": "assistant",
      "content": "缓存把常用数据放在取用更快的地方，减少重复查询。",
      "status": "completed",
      "createdAt": "2026-12-15T10:00:01+08:00"
    }
  ],
  "nextCursor": null
}
```

| 字段 | 类型 | 说明 |
| --- | --- | --- |
| id | string | 单条消息 ID。用户问题和助手回答各有一个 |
| requestId | string | 本次生成的唯一编号。同一轮的两条消息共用 |
| role | string | user 为用户，assistant 为助手 |
| content | string | 正文。生成中或失败时可为空字符串 |
| status | string | 用户消息保存后为 completed。助手状态见下表 |
| createdAt | string | 该条消息创建时间 |

| 助手状态 | 页面显示 | 用于后续模型上下文 |
| --- | --- | --- |
| running | 正在生成，可停止 | 否 |
| completed | 正常回答 | 是，按完整问答轮次选取 |
| cancelled | 已停止，保留已保存片段 | 否 |
| failed | 回答中断，可重试 | 否 |

刷新时若仍有 running，先显示已保存片段，每 2 秒查询一次最新消息，直到结束或离开页面。不要再次提交原问题。首版不做流式断点续传。页面保留未完成记录，模型上下文跳过整轮未完成问答。

### 3.4 删除会话

`DELETE /api/v1/agent/sessions/101`　无请求体。用户确认后调用。成功返回 **204，无响应体**，前端不要解析 JSON。删除当前会话后回到空白页，旧地址不能再访问。

如果会话正在生成，返回 409 `AGENT_SESSION_BUSY`。前端先停止生成，确认已结束后再删除。不存在、已删除或不属于当前用户均返回 404。

## 4. 发送问题并接收流式回答

`POST /api/v1/agent/chat/stream`

```http
POST /api/v1/agent/chat/stream HTTP/1.1
Authorization: Bearer <accessToken>
Content-Type: application/json
Accept: text/event-stream

{"sessionId":"101","requestId":"b49ca76a-4572-42f7-9915-4b3e81d0ce46","message":"用一句话解释缓存"}
```

| 请求字段 | 类型 | 必填 | 约束 |
| --- | --- | --- | --- |
| sessionId | string | 是 | 本人有效会话的 ID，来自 3.1 或 3.2 |
| requestId | string | 是 | 前端每次新生成时创建 UUID v4，推荐 crypto.randomUUID()。同一用户下唯一 |
| message | string | 是 | 去掉首尾空白后 1～4000 个 Unicode 码点，允许换行。仅传本轮文本 |

后端读取本人会话历史，客户端不传 userId、模型密钥、系统提示词或完整历史。同一会话只允许一轮处于 running。接受请求时一起保存用户消息和助手占位消息，然后开始推流。

### 4.1 成功响应

HTTP 200，`Content-Type: text/event-stream`，UTF-8。SSE 可以理解为一次请求分多次收到消息。每个事件用一个空行结束。下例演示同一轮回答分两段传输。

```text
event: start
data: {"sessionId":"101","requestId":"b49ca76a-4572-42f7-9915-4b3e81d0ce46","userMessageId":"301","messageId":"302"}

event: delta
data: {"text":"缓存把常用数据放在取用更快的地方，"}

event: delta
data: {"text":"减少重复查询。"}

event: done
data: {"status":"completed"}

```

| 事件 | 次数 | 前端动作 |
| --- | --- | --- |
| start | 1 | 绑定用户消息和助手消息 ID。messageId 特指助手消息。启用停止按钮 |
| delta | 0 至多次 | 把 text 原样追加到当前助手消息，保留空格和换行 |
| done | 与 error 二选一 | completed 表示成功，cancelled 表示已停止。结束加载并刷新会话列表 |
| error | 与 done 二选一 | 保留已有内容，标记 failed，按 retryable 决定是否展示重试 |

同一连接只对应一轮。服务端保存最终状态后发送终止事件并关闭连接。正常完成必须有非空回答。允许使用 `: ping` 注释行保活，前端忽略。若响应中途断开，客户端可能收不到终止事件，应查历史确认，不能直接标成功。

### 4.2 流开始后的异常

例如已经收到 start 和部分文字，模型服务超时。HTTP 状态仍为 200，最后一个事件如下。

```text
event: error
data: {"code":"AGENT_TIMEOUT","message":"回答超时，请重试","retryable":true}

```

开始推流前的参数或权限错误使用第 6 节的普通 HTTP 错误响应。推流后不再变更 HTTP 状态。第一期不发送工具进度、引用或模型内部推理。

### 4.3 前端处理要点

- 用 fetch 发送 POST 并携带登录凭证。先检查 HTTP 状态与 Content-Type，再决定解析普通错误还是读取流。原生 EventSource 不适合这个 POST 接口。
- 用 TextDecoder 增量解码，兼容 LF 与 CRLF。一次网络读取可能包含半个汉字、半条事件或多条事件，缓存未完成的部分，按空行分帧后再解析 data 中的 JSON。
- 切换对话时按 sessionId 和 requestId 隔离消息，不能把旧回答追加到新会话。不要对流式 POST 自动重发。

## 5. 停止回答与重试规则

### 5.1 停止本轮生成

`POST /api/v1/agent/tasks/b49ca76a-4572-42f7-9915-4b3e81d0ce46/stop`　路径参数为 requestId，无请求体。以下为同一轮在完成前被停止的另一种结果。

成功示例（200）：

```json
{
  "requestId": "b49ca76a-4572-42f7-9915-4b3e81d0ce46",
  "status": "cancelled"
}
```

点击停止后按钮显示“停止中”。后端取消上游生成，保存已生成片段。若原连接仍在，发送以下事件并关闭。

```text
event: done
data: {"status":"cancelled"}

```

重复停止返回已经保存的最终状态。若自然完成先于停止生效，则返回 completed，不覆盖已完成回答。失败任务返回 failed。停止请求超时时查历史确认。中断浏览器读取不能替代调用停止接口。后端检测到断连时尝试取消仍在运行的生成。

### 5.2 网络重发与主动重试

| 场景 | requestId 怎么用 | 处理规则 |
| --- | --- | --- |
| 双击发送或网络层重发 | 保持原编号 | 同一编号只执行一次。重复提交返回 409，查历史恢复当前状态 |
| 发送后网络断开，不确定是否保存 | 先用原编号查最新消息 | 找到对应记录就按状态展示。确认未保存时用原编号和原内容重新提交 |
| 用户对失败或停止的回答点击重试 | 生成新编号 | 复用 sessionId 和原问题，新建一轮，保留旧记录。无需单独的重试接口 |
| 用户主动再问一次相同问题 | 生成新编号 | 视为新的提问 |
| 同一编号更换问题或会话 | 禁止复用 | 返回 409，不生成新消息 |

## 6. 错误响应

普通接口和推流前失败均返回 JSON。例如同一会话有其他任务尚未结束：

```json
{"code":"AGENT_SESSION_BUSY","message":"当前对话正在生成回答，请等待或先停止"}
```

| HTTP | code | 如何处理 |
| --- | --- | --- |
| 400 | AGENT_INVALID_ARGUMENT | 检查 ID、请求编号、问题长度、分页大小或游标 |
| 401 | AGENT_UNAUTHORIZED | 未登录或登录已过期，恢复登录后先确认原请求状态 |
| 404 | AGENT_SESSION_NOT_FOUND | 会话不存在、已删除或无权访问，刷新列表 |
| 404 | AGENT_TASK_NOT_FOUND | 任务不存在或无权操作，重新获取本人消息 |
| 409 | AGENT_SESSION_BUSY | 等本轮结束或停止。与重复请求同时满足时优先判定重复请求 |
| 409 | AGENT_DUPLICATE_REQUEST | 相同编号与相同内容已受理，查原会话历史，不重复计费 |
| 409 | AGENT_REQUEST_ID_CONFLICT | 本人同一编号对应的会话或问题不同，检查客户端编号生成逻辑 |
| 429 | AGENT_RATE_LIMITED | 请求过于频繁，稍后再试 |
| 500 | AGENT_INTERNAL_ERROR | 服务异常，保留用户输入，先核对历史 |
| 503 | AGENT_UNAVAILABLE | 助手暂不可用，旧功能仍可使用 |

流内 error 的 code 可为 AGENT_TIMEOUT、AGENT_UNAVAILABLE 或 AGENT_INTERNAL_ERROR，必带 message 和布尔字段 retryable。不得返回异常堆栈、模型密钥或其他账号信息。

**后端实现注意**　现有 [GlobalExceptionHandler](../src/main/java/com/tongji/common/web/GlobalExceptionHandler.java) 对 BusinessException 统一返回 400。上表为目标协议，需要在 Agent 模块及鉴权入口按场景明确映射状态码，保留其他业务的错误行为。前端应先识别 HTTP 状态，再根据 code 细分提示。

## 7. 联调验收

| 需求 | 联调操作 | 预期 |
| --- | --- | --- |
| A01 | 创建会话，发送第 4 节请求，再重复提交同一请求 | 首次返回 start、分段文本、done。重复提交 409，历史只有一问一答 |
| A02 | 沿用 101，换新 requestId，发送“举个生活中的例子” | 能结合缓存话题回答，历史累计四条消息 |
| A03 | 生成长回答时停止两次，刷新 | 若停止先完成，两次均返回 cancelled，片段保留，后续不再增长 |
| A04 | 建多个会话，用 limit=1 翻页，刷新并回看 | 列表按最近更新排序，消息按阅读顺序展示，最后一页 nextCursor 为 null |
| A05 | 新建会话并追问“刚才说了什么” | 不读取另一会话的上下文 |
| A06 | 取消删除，再确认删除 | 取消不发请求。确认返回 204，旧消息地址返回 404 |
| A07 | 模拟中途超时，再主动重试 | error 后不发 done，旧回答为 failed，新编号只生成一次 |
| A08 | 问“我昨天收藏了什么” | 明确提示未接入收藏，不能假装查询，不发送工具事件 |
| 权限 | B 用 A 的会话或任务编号读取、发送、删除、停止 | 均为 404，不改变 A 的数据。未登录为 401 |
| 边界 | 发送纯空格、4001 字问题或 limit=0；在生成中用不同编号再次发送 | 非法参数返回 400，并发提交返回 409，不新增无效消息 |

**建议联调顺序**　先验证 01 → 05 → 03，核对拼接后的回答和历史正文一致。再验证 02、06、04，最后覆盖断网、并发、重复请求和跨账号场景。
