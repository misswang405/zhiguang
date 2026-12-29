# 知光 AI 第一期后端开发与联调

本文配合[需求文档](./知光AI智能助手需求文档.md)、[第一期接口协议](./知光AI智能助手第一期接口文档.md)和[工程接入指南](./知光AI智能助手接入指南.md)阅读。路径均相对于 zhiguang_be。

## 一、第一次看代码，从哪里开始

登录用户发送“什么是缓存”，紧接着追问“举个生活中的例子”。这两个问题共用一个 sessionId，每次发送都要生成一个新的 UUID v4 作为 requestId，一轮内的问题和回答各有一个消息 id。

| 阅读顺序 | 入口 | 需要理解的事 |
| --- | --- | --- |
| 1 | [AgentChatController](../src/main/java/com/tongji/agent/api/AgentChatController.java) | 用户身份来自经过验证的 JWT。控制器返回 SseEmitter，容器保持连接等待后续事件 |
| 2 | [AgentChatService](../src/main/java/com/tongji/agent/service/AgentChatService.java) | 校验会话归属、问题长度、重复请求和限流，在推流前返回可识别的 HTTP 错误 |
| 3 | [AgentTurnStore](../src/main/java/com/tongji/agent/service/AgentTurnStore.java) | 短事务锁定会话，一起保存问题和回答占位行。事务提交后才请求模型 |
| 4 | [AgentTaskManager](../src/main/java/com/tongji/agent/task/AgentTaskManager.java) | 保存运行中的任务、订阅和计时器。用用户 ID 和 requestId 共同定位要停止的任务 |
| 5 | [AgentMemoryService](../src/main/java/com/tongji/agent/memory/AgentMemoryService.java) | 只恢复最近完整问答，避免给模型重复发送当前问题或已中断的内容 |
| 6 | [AgentRuntime](../src/main/java/com/tongji/agent/core/AgentRuntime.java) | 业务层只感知问题、历史、增量正文、用量和取消句柄 |
| 7 | [AgentStreamWriter](../src/main/java/com/tongji/agent/stream/AgentStreamWriter.java) | 将增量回答写成浏览器认识的 SSE 事件，模型的内部推理不得输出 |

AgentScope 负责组织一轮模型执行。DeepSeek 是实际生成文字的服务。MySQL 保存跨请求的会话记忆。Redis 只承担生成请求限流。第一期不注册业务工具，也不访问用户收藏、知识索引和私信。

## 二、本地准备

1. 使用 JDK 21 和 Maven。先确认旧服务的 Spring AI 描述生成及单帖问答能正常工作，保留测试结果。
2. 使用专用测试库，在数据库客户端选定正确的 schema，检查是否已有同名表。查阅并执行 [db/agent_schema.sql](../db/agent_schema.sql)。两个 CREATE TABLE 包含 IF NOT EXISTS，已有表的字段差异需要单独核对。应用不自动建表。
3. 按原工程配置 MySQL 和 Redis。使用与现有服务一致的 JDBC 时区。Agent 的 XML 位于 resources/mapper 根目录，符合当前 classpath*:mapper/*.xml 扫描规则。
4. 在启动后端的环境中设置下表变量。独立的 Agent 开关不改变旧 Spring AI 对启动配置的要求。不要把密钥粘贴到聊天、脚本或版本库。

| 变量 | 默认值 | 作用 |
| --- | --- | --- |
| AGENT_ENABLED | false | 显式开启后才能调用助手。关闭时已认证的有效请求返回 503 |
| AGENT_API_KEY | 继承 DEEPSEEK_API_KEY 环境变量 | 两者至少设置一个。不要假定新模块会读取旧 Spring AI 配置项中的密钥 |
| AGENT_MODEL_BASE_URL | https://api.deepseek.com | 模型供应商基地址，仅允许指向可信服务 |
| AGENT_MODEL_NAME | deepseek-flash | 依据 [DeepSeek 接入说明](https://api-docs.deepseek.com/) 设置，联调时以账号实际可用模型为准 |
| AGENT_RATE_LIMIT_ENABLED | true | 每个账号每 60 秒最多 20 次生成请求，查询和停止不消耗额度 |
| VITE_AGENT_MOCK | 开发时默认 true | **前端变量**。改为 false 后重启 Vite，才能调用本模块 |

后端使用现有项目的启动配置，在已配置测试环境的 PowerShell 中执行：

```powershell
$env:AGENT_ENABLED = 'true'
mvn.cmd -B -ntp "-Dtest=AgentApiTest,AgentConfigTest,AgentScopeRuntimeTest" test
mvn.cmd spring-boot:run
```

前端在另一个 PowerShell 窗口进入 zhiguang_fe 后执行：

```powershell
$env:VITE_AGENT_MOCK = 'false'
npm.cmd run dev
```

通过前端登录后打开 /agent。确认页面没有“本地演示”标记。浏览器开发者工具的 Network 面板应出现 /api/v1/agent/sessions。生产环境优先使用同源代理，代理读超时要大于心跳间隔，并检查 SSE 不被缓冲。

## 三、接口联调

以下 PowerShell 示例使用已通过原有登录流程获取的测试账号访问令牌。将其安全注入当前终端环境变量 ZG_TEST_TOKEN，测试完成后移除。不要把真实令牌写入示例。发送问题会实际使用模型额度。

```powershell
$base = 'http://localhost:8080/api/v1/agent'
$headers = @{ Authorization = "Bearer $env:ZG_TEST_TOKEN" }
$session = Invoke-RestMethod -Method Post -Uri "$base/sessions" -Headers $headers -ContentType 'application/json' -Body '{}'
$id = $session.id
$requestId = [guid]::NewGuid().ToString()
$body = @{sessionId = "$id"; requestId = $requestId; message = '用一句话解释缓存'} | ConvertTo-Json -Compress
$OutputEncoding = [System.Text.UTF8Encoding]::new($false)
$body | curl.exe -N -H "Authorization: $($headers.Authorization)" -H 'Accept: text/event-stream' -H 'Content-Type: application/json' --data-binary '@-' "$base/chat/stream"
Invoke-RestMethod -Headers $headers -Uri "$base/sessions/$id/messages"
Invoke-RestMethod -Headers $headers -Uri "$base/sessions?limit=20"
```

正常情况依次收到 start、多个 delta、done。检查 delta.text 拼接后的文字等于历史中对应助手消息的 content。复用 $id、更换 $requestId 并修改 $body 可继续追问。用完全相同的请求重发应得到 409，历史不新增消息。

生成长回答时在页面点击停止，或在另一个已配置相同测试身份的客户端调用 POST /api/v1/agent/tasks/{requestId}/stop。核对停止后返回 cancelled 或已经完成的实际终态。重复调用不能改变终态。确认仅操作刚创建的测试会话后，可调用 DELETE /api/v1/agent/sessions/{sessionId}，预期 204，旧地址不再可读。

## 四、为什么这样处理记忆和并发

- 历史先从新到旧读取，按两条一组选择完整轮次，再还原为时间正序。默认最多 10 轮。8000 是历史估算预算，使用 UTF-8 字节数加消息开销保守估算，具体 Token 消耗以供应商用量为准。
- 前端重试使用新编号。网络重发使用原编号，数据库唯一索引保证同一用户的同一编号只能写入一条问题和一条回答。同一会话同时只允许一个 running。
- 回答每隔约 1 秒有新片段时保存快照，终止时保存完整缓冲。断线后前端先查消息状态。跨进程重启不续传，遗留超时任务会转为 failed。
- 任务表只存在于本实例。多副本部署前需要引入任务归属和跨实例取消通知。单纯共享 Redis 限流计数不能远程取消另一台机器上的 SDK 订阅。
- 删除是逻辑删除，按用户和 deleted_at 过滤。物理清理和数据保留周期需按部署要求另行配置。

## 五、排错与回滚

| 现象 | 优先检查 |
| --- | --- |
| 返回 401 | 沿用原登录流程，检查 Authorization 是否携带有效访问令牌 |
| 返回 503 | 检查开关、密钥是否配置、限流用 Redis 是否可用 |
| 返回 404 | 登录账号是否与会话创建人一致，操作对象是否已删除 |
| 返回 409 | 看 code 区分会话正在生成、重复提交和编号冲突 |
| HTTP 200 但最后收到 error | 连接已建立，按事件中的 code 判断超时或供应商异常。先查历史，再决定是否重试 |
| 所有文本最后一起出现 | 先用 curl.exe -N 直连后端，再检查反向代理缓冲和压缩 |
| 启动提示找不到类或方法 | 执行 mvn.cmd dependency:tree，检查 AgentScope、Reactor、Jackson 依赖冲突，避免直接升级整个 Spring AI 栈 |

上线前在专用环境回归旧描述生成、单帖问答、未登录访问、两账号会话隔离、长输出停止和断线恢复。关闭 AGENT_ENABLED 并重启可停用新助手。若故障发生在类加载阶段，回退应用构建。保留历史表，避免误删数据。


## 六、零基础跟读 AgentScope

可以先运行 [AgentScopeRuntimeTest](../src/test/java/com/tongji/agent/AgentScopeRuntimeTest.java)，再按下面的顺序加断点。测试启动临时的本地 HTTP 服务模拟模型，调用的是实际的 AgentScope Java 2.0.5 SDK。它只验证协议行为，不评价模型回答的质量。

1. 在 [AgentConfig](../src/main/java/com/tongji/agent/config/AgentConfig.java) 看开关。开关打开且模型参数有效时，应用才会装配真实智能体。Agent 模块不创建 Spring AI 的 ChatClient、ChatModel 或 VectorStore。
2. 在 [AgentFactory](../src/main/java/com/tongji/agent/core/AgentFactory.java) 看 model。OpenAIChatModel 是 AgentScope 提供的协议适配器，实际连接的服务由 baseUrl 和 modelName 决定。当前默认使用 DeepSeek。模型客户端共享，每轮重新构造 ReActAgent，避免多个用户共用记忆。
3. 在 [AgentScopeRuntime.run](../src/main/java/com/tongji/agent/core/AgentScopeRuntime.java) 查看 input。第一次提问只有一条 UserMessage，再次追问时先放历史问题和回答，再放新问题。用户消息永远不会被提升为系统指令。助手的身份与能力边界写在 [AgentPrompt](../src/main/java/com/tongji/agent/core/AgentPrompt.java)。
4. 在 streamEvents 处观察事件。TextBlockDeltaEvent 携带新的正文，直接发送给浏览器。AgentResultEvent 用于读取用量，不能再把整段回答追加一次。模型没有返回的用量保持为空。
5. 在 [AgentTaskManager](../src/main/java/com/tongji/agent/task/AgentTaskManager.java) 的 attach 和 finish 处观察停止。取消上游订阅、终止本轮等待、保存已生成片段和关闭 SSE 是四个不同操作。停止请求使用 requestId，不用 sessionId。

### 本机离线验证

如果默认 Maven 配置指向其他仓库，而本机有 settings-personal.xml 和完整的 repository-personal 缓存，可在后端根目录执行以下命令。命令不会修改全局 Maven 配置。

```powershell
mvn.cmd -s "$HOME/.m2/settings-personal.xml" "-Dmaven.repo.local=$HOME/.m2/repository-personal" -o -B -ntp test
```

缓存缺失时需要联网拉取依赖，可去掉 -o。在其他开发机上使用自己的 Maven 配置即可，不要直接复制个人设置文件。

| 测试 | 使用的组件 | 核对点 |
| --- | --- | --- |
| [AgentApiTest](../src/test/java/com/tongji/agent/AgentApiTest.java) | MockMvc、MyBatis、H2 的 MySQL 兼容模式 | 六个接口、历史排序、取消、重复提交、失败片段和用户隔离 |
| [AgentConfigTest](../src/test/java/com/tongji/agent/AgentConfigTest.java) | Spring 测试容器、模拟 Redis | 开关、原有 LlmConfig 与新助手共存、模型隔离和限流 |
| [AgentScopeRuntimeTest](../src/test/java/com/tongji/agent/AgentScopeRuntimeTest.java) | AgentScope SDK、本地 HTTP 模型服务 | 包含历史的请求、中文分片、正文不重复 |

接口测试会在 target 中生成 agent-success.sse 和 agent-failure.sse，两者都只含固定测试数据。联调时用前端的 readAgentStream 读取，预期成功流为 start → delta → delta → done，失败流为 start → delta → error。不要将真实用户的会话内容放进测试样本。

### 上线前核对

本地测试替换了外部模型和部分基础设施。仍需在实际测试环境验证有效 JWT、MySQL 时区和锁行为、Redis 限流、DeepSeek 账号权限与代理长连接。密钥和用户正文不应进入日志。对外开放前再验证两个测试账号不能互相查看历史、停止或删除任务。
