# 见界私信 API 接口文档

**版本** V1.1 · 联调契约　　**日期** 2026-12-09

本文描述一期目标接口。当前服务处于开发阶段。已有 REST 路径沿用，响应字段和图片读写按本版联调。[私信功能 PRD](./私信功能PRD.md) · [系统开发方案](./私信系统设计方案.md)

## 1. 通用约定

- REST 前缀为 `/api/v1/chat`。请求携带 `Authorization: Bearer <JWT>`。当前用户从 JWT 提取。会话和图片接口校验请求用户的成员关系。
- 除图片上传与图片读取外，请求体和响应体使用 JSON。ID 和会话内 `sequence` 使用十进制字符串。客户端按字符串保留原值，比较序号时使用 `BigInt`。时间使用 ISO 8601，示例为 UTC。
- 成功响应直接返回对象，常规成功码为 `200`。错误响应为 `{"code":"DM_CONVERSATION_NOT_FOUND","message":"会话不可用"}`。私信响应使用 `Cache-Control: private, no-store`。
- 请求参数表中标为可选的字段可省略。响应字段按示例返回，带 `null` 的字段语义见各对象定义。

## 2. 接口清单

路径以下均相对于 `/api/v1/chat`。

| 方法 | 路径 | 用途 | 成功码 |
| --- | --- | --- | --- |
| POST | `/conversations` | 获取或创建一对一会话 | 200 |
| GET | `/conversations` | 获取会话列表 | 200 |
| GET | `/conversations/{conversationId}` | 获取详情和双方已读位置 | 200 |
| GET | `/conversations/{conversationId}/messages` | 最新、历史或增量消息 | 200 |
| POST | `/messages` | 发送文字或图片 | 200 |
| POST | `/conversations/{conversationId}/read` | 推进当前用户已读位置 | 200 |
| GET | `/unread-summary` | 导航私信未读汇总 | 200 |
| POST | `/conversations/{conversationId}/images` | 暂存待发送图片 | 201 或 200 |
| GET | `/conversations/{conversationId}/messages/{messageId}/image` | 鉴权读取图片 | 200 |
| POST | `/ws-ticket` | 获取 WebSocket 一次性票据 | 200 |

## 3. 会话

### 3.1 获取或创建会话

`POST /conversations` 接收 `{"peerUserId":"1002"}`。`peerUserId` 必填。双方未建立关注关系也可发起。本人返回 `DM_SELF_CHAT_NOT_ALLOWED`，对方不存在或不可接收返回 `DM_PEER_NOT_FOUND` 或 `DM_PEER_UNAVAILABLE`。会话已存在时复用其 ID。

首次打开的响应示例见下方。`created` 仅表示本次是否新建会话。首条消息成功保存后，会话才出现在双方会话列表中。

~~~json
{
  "created": true,
  "conversation": {
    "id": "1930000000000000100",
    "peer": {"id": "1002", "nickname": "林一", "avatar": null, "zgId": "zg_1002"},
    "unreadCount": 0,
    "lastReadMessageId": null,
    "lastReadSequence": null,
    "peerLastReadMessageId": null,
    "peerLastReadSequence": null,
    "lastMessage": null,
    "lastMessageAt": null
  }
}
~~~

### 3.2 会话列表

`GET /conversations?limit=20&cursor={nextCursor}`。`limit` 可选，默认 20，范围 1～50。`cursor` 可选，首屏省略，后续原样传入响应的 `nextCursor`。无更多时 `nextCursor` 为 `null`。

响应字段为 `items` 和 `nextCursor`，其中 `items` 是 `ConversationResponse[]`，元素结构与 3.1 示例的 `conversation` 一致。列表只返回当前用户已产生消息的会话，按最近消息时间、会话 ID 依次倒序。实时事件发生时刷新首屏并重新开始分页。

### 3.3 会话详情

`GET /conversations/{conversationId}` 直接返回 `ConversationResponse`。空会话也支持查询。四个已读字段在对应成员尚未确认已读时为 `null`。`unreadCount` 始终为当前用户的会话未读数。首次在界面打开时可传 `opened=true` 计入打开次数，后台刷新省略该参数。

`lastMessage` 为 `null`，或为以下摘要对象。`preview` 对文本最多保留 40 个 Unicode 码点，图片固定为 `[图片]`。

~~~json
{
  "id": "1930000000000000456",
  "senderId": "1002",
  "type": "text",
  "preview": "晚上一起自习吗",
  "createdAt": "2026-12-09T02:20:00.000Z"
}
~~~

## 4. 消息与已读

### 4.1 获取历史或增量消息

`GET /conversations/{conversationId}/messages`

| 查询参数 | 规则 |
| --- | --- |
| `limit` | 可选，默认 20。最新和历史模式范围 1～50，增量模式范围 1～200。 |
| `beforeMessageId` | 可选，从此消息之前查最近一页。省略两个游标时返回最新一页。 |
| `afterMessageId` | 可选，从此消息之后按顺序补齐。传 `"0"` 从会话第一条消息开始，适用于客户端已确认会话此前为空的情况。 |

两个游标互斥。除增量的 `"0"` 外，游标必须指向本会话中的消息。所有模式的 `items` 均按会话内 `sequence` 升序返回。`hasMore=true` 时，最新或历史模式提供 `nextBeforeMessageId`，增量模式提供 `nextAfterMessageId`。其余游标为 `null`。

以下为消息页响应。`items` 的元素在发送响应和 `msg.new` 中使用同一结构。

~~~json
{
  "items": [
    {
      "id": "1930000000000000456",
      "conversationId": "1930000000000000100",
      "sequence": "7",
      "senderId": "1002",
      "receiverId": "1001",
      "clientMsgId": "353500c1-fe54-410d-96cb-2e026ded6eb0",
      "type": "text",
      "content": "晚上一起自习吗",
      "payload": null,
      "status": "normal",
      "createdAt": "2026-12-09T02:20:00.000Z"
    }
  ],
  "hasMore": false,
  "nextBeforeMessageId": null,
  "nextAfterMessageId": null
}
~~~

**撤回记录**　消息状态为 `withdrawn` 时仅展示撤回提示。消息 ID 和会话内序号保留，`content` 和 `payload` 均为空。最近消息预览为“[消息已撤回]”，原图与缩略图返回 404。历史查询、增量查询及幂等重试使用同一返回规则。此约定不新增撤回写入接口。

### 4.2 发送文字或图片

`POST /messages`。`conversationId`、`clientMsgId` 和 `type` 必填。`clientMsgId` 由客户端生成，每次发送意图使用一个新值，长度 1～64，推荐 UUID。`type` 取 `text` 或 `image`。

~~~json
{
  "conversationId": "1930000000000000100",
  "clientMsgId": "17edb137-fbb8-4738-aab8-87640d9cd213",
  "type": "text",
  "content": "可以发一下文中提到的资料吗？"
}
~~~

~~~json
{
  "conversationId": "1930000000000000100",
  "clientMsgId": "e35082c6-57a4-4a1d-ac64-762cc55891b9",
  "type": "image",
  "mediaId": "1930000000000000555"
}
~~~

| 类型 | 请求类型专属字段 | 响应消息字段 |
| --- | --- | --- |
| `text` | `content` 必填。支持 Emoji 和换行，按 Unicode 码点计最多 2,000 个，拒绝纯空白。 | `content` 为原正文，`payload` 为 `null`。 |
| `image` | `mediaId` 必填，来自同一会话、同一登录账号、同一 `clientMsgId` 的成功上传。 | `content` 为 `null`，`payload` 为 `{"mediaId":"1930000000000000555","contentType":"image/png","sizeBytes":403127,"width":1200,"height":900}`。按 5.2 组装图片请求。 |

响应包含 `message` 和 `duplicated`，`message` 结构同 4.1，首次成功时 `duplicated=false`。服务端确认保存后返回成功。同一会话内由同一用户以 `clientMsgId` 和相同正文或同一图片资源重试时，返回原消息，`duplicated=true`。同一发送 ID 对应不同内容返回 `409 DM_IDEMPOTENCY_CONFLICT`。重复成功请求不增加未读、不再次投递。新请求每用户限 20 条 / 10 秒，超限返回 `429` 和整数秒 `Retry-After`。

### 4.3 标记已读

`POST /conversations/{conversationId}/read` 接收 `{"lastReadMessageId":"1930000000000000456"}`。该字段必填，必须指向同一会话中已经展示的消息。服务端只向前推进位置，保留位置之后的未读。重复提交或提交更早的消息时，回传当前状态。

~~~json
{
  "lastReadMessageId": "1930000000000000456",
  "lastReadSequence": "7",
  "unreadCount": 1,
  "totalUnread": 3
}
~~~

`unreadCount` 是当前会话剩余未读，`totalUnread` 是该用户全部私信未读消息数。发送者只在 `peerLastReadSequence` 覆盖最近一条自己已成功发送的消息时显示「已读」。

### 4.4 未读汇总

`GET /unread-summary` 返回 `{"total":5,"conversations":2}`。`total` 是未读消息总数，`conversations` 是有未读消息的会话数。导航在 `total > 0` 时显示红点。

## 5. 图片

### 5.1 上传并暂存图片

`POST /conversations/{conversationId}/images`，请求类型为 `multipart/form-data`。表单包含 `clientMsgId` 和一个 `file` 部件。`clientMsgId` 使用将来发送本图时的同一个值。支持 JPEG、PNG、WebP，文件最大 10,485,760 字节，按实际文件类型校验。

首次上传返回 `201`，同键同文件重试并复用已有资源时返回 `200`。复用以 `(conversationId, uploaderId, clientMsgId)` 和实际文件指纹判定。资源过期且消息未保存时，可以用原文件和同一 `clientMsgId` 重传，发送使用本次返回的有效 `mediaId`。内容变化时生成新 `clientMsgId`。上传成功只返回暂存元数据，消息保存后接收方才可读图。

~~~json
{
  "mediaId": "1930000000000000555",
  "contentType": "image/png",
  "sizeBytes": 403127,
  "width": 1200,
  "height": 900,
  "expiresAt": "2026-12-10T02:20:00.000Z"
}
~~~

暂存期默认 24 小时。重试时若原资源已绑定到发送成功的消息，返回原 `mediaId`，`expiresAt` 为 `null`。

### 5.2 读取消息图片

`GET /conversations/{conversationId}/messages/{messageId}/image?variant=thumbnail`

`variant` 可选，取 `thumbnail`（默认）或 `original`。成功返回图片二进制，`Content-Type` 为实际图片类型，并设置 `Cache-Control: private, no-store`、`X-Content-Type-Options: nosniff`。会话不存在或无权访问返回 `404 DM_CONVERSATION_NOT_FOUND`。图片不存在、消息并非该会话的图片或资源与消息不匹配时返回 `404 DM_MEDIA_NOT_FOUND`。

前端携带 Bearer 请求图片后创建 Blob URL。切换账号、离开会话或替换图片时释放旧对象 URL。

## 6. WebSocket

### 6.1 票据与连接

`POST /ws-ticket` 无请求体，返回 `{"ticket":"6f1b0c3e-2d1a-4a8e-9c3f-1a2b3c4d5e6f","expiresInSeconds":60,"wsUrl":"wss://example.test/ws/chat"}`。票据绑定签发用户和当前登录授权，一次性使用，有效期最长 60 秒。客户端在 `wsUrl` 拼接经过 URL 编码的 `?ticket=…` 并发起握手。握手无有效票据返回 HTTP `401`，Origin 不允许时返回 HTTP `403`。生产环境使用 `wss`。

### 6.2 事件

帧为 JSON 文本，包含 `type` 和 `data`。`msg.new` 的信封另带 `committedAt`，为服务端在事务提交后生成的 ISO 8601 时间。`MessageResponse` 和 `ConversationResponse` 分别见消息页和会话创建示例。

| `type` | 方向 | `data` | 客户端动作 |
| --- | --- | --- | --- |
| `connected` | 服务端 → 客户端 | `userId`、`serverTime` | 建立连接基线并发起状态同步。 |
| `msg.new` | 服务端 → 消息双方 | `MessageResponse` | 同 ID 仅接收一次。按 `sequence` 排序，发现缺口时补拉。发送端用 `clientMsgId` 对齐发送占位。 |
| `msg.read` | 服务端 → 会话双方 | `conversationId`、`readerId`、`lastReadMessageId`、`lastReadSequence` | 只接受推进后的阅读位置，同账号多端同步。 |
| `conversation.updated` | 服务端 → 相关用户 | `conversationId` | 合并短时间内重复刷新，重新获取会话状态及未读汇总。发送事件通知双方，已读变化通知读者的多个连接。 |
| `ping` | 客户端 → 服务端 | 默认空对象。可选 `reconnected` 布尔值和 `observed` 数组。 | 每 25 秒发送一次。重连后首次心跳可携带 `reconnected=true`。 |
| `pong` | 服务端 → 客户端 | `serverTime` | 刷新心跳状态。 |
| `error` | 服务端 → 客户端 | `code`、`message` | `DM_WS_BAD_FRAME` 表示 JSON 或帧类型无效。 |

客户端从建连或最近一次收到有效 `pong` 起满 60 秒仍无响应时重连，退避起始 1 秒，上限 30 秒，每次使用新票据。重连时先建立实时连接并暂存事件，再刷新列表与未读汇总，并拉取当前会话详情以及自最后连续消息位置之后的所有页。补齐后按 ID 去重、按序号合并缓冲帧。没有本地基线时使用最新消息页初始化。登录授权到期时更新授权，再重新签票建连。

`observed` 最多 10 项，每项为 `{"id":"1930000000000000456","receivedAt":1796782800000}`。`receivedAt` 按服务端时钟校准，为收件方收到 `msg.new` 时的毫秒时间戳。服务端只采集当前连接已实际投递给收件方的消息，且同一消息只计一次。

## 7. 错误码

| HTTP | `code` | 条件及调用方处理 |
| --- | --- | --- |
| 400 | `BAD_REQUEST` | 参数格式、必填项、分页范围、游标互斥或 `variant` 不合法。 |
| 400 | `DM_SELF_CHAT_NOT_ALLOWED` | 收件人是当前用户。 |
| 400 | `DM_PEER_NOT_FOUND` / `DM_PEER_UNAVAILABLE` | 对方不存在或暂不可接收，提示「暂时无法向该用户发送私信」。 |
| 400 | `DM_EMPTY_MESSAGE` / `DM_MESSAGE_TOO_LONG` / `DM_UNSUPPORTED_TYPE` | 文本空白、超过长度或消息类型不受支持。 |
| 400 | `DM_INVALID_MESSAGE_POSITION` | 历史游标或已读位置不属于该会话。 |
| 400 | `DM_MEDIA_INVALID` | 图片未通过格式或解码校验。 |
| 401 | `UNAUTHORIZED` | 缺少有效登录凭据，重新验证身份。 |
| 404 | `DM_CONVERSATION_NOT_FOUND` | 会话不存在或当前用户无权访问。 |
| 404 | `DM_MEDIA_NOT_FOUND` | 图片不存在、已过期或不属于对应资源。按场景重新上传或重新读取。 |
| 409 | `DM_IDEMPOTENCY_CONFLICT` | 同一发送 ID 对应不同内容，确认用户是否发起新发送。 |
| 413 | `DM_MEDIA_TOO_LARGE` | 单张图片超过大小限制。 |
| 429 | `DM_RATE_LIMITED` | 新发送超限。根据 `Retry-After` 显示重试等待。 |
| 503 | `DM_STORAGE_UNAVAILABLE` | 图片存储暂不可用，保留文件与发送意图，允许重试。 |
| 500 | `INTERNAL_ERROR` | 服务异常，保留内容和发送 ID 后允许重试。 |

## 8. 双账号联调顺序

1. A 从知文打开 B 的会话。检查会话详情为空，并验证双方列表看不到空会话。
2. A 发送文字，使用相同 `clientMsgId` 重放。检查双方列表都只有该会话，B 的未读只增加 1。
3. B 在前台展示消息后上报已读。交叉发送下一条，确认未展示的新消息在 B 端仍计未读。A 刷新后可恢复已读回执。
4. A 上传并发送图片。A、B 可读取缩略图和原图。C 用相同资源路径验证访问失败。
5. B 断线，A 连续发送。B 重新签票并补拉，确认顺序、去重、摘要、未读和回执一致。
