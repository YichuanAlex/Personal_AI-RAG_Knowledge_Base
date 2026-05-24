# AgentRT 后台 API 手册

> 基于代码实际Controller扫描生成，服务端口 `5700`，无 context-path 前缀。
> 所有接口统一响应格式：`{ "code": 0, "message": "ok", "data": T }`

---

## 目录

- [分类总览](#分类总览)
- [一、系统集成 API（对外提供）](#一系统集成-api对外提供)
- [二、前端交互 API（UI 专用）](#二前端交互-apiui-专用)
- [三、内部管理 API（运维/管理）](#三内部管理-api运维管理)
- [四、SSE 实时事件协议](#四sse-实时事件协议)
- [五、WebSocket 协议](#五websocket-协议)
- [附录：数据结构定义](#附录数据结构定义)

---

## 分类总览

| 分类 | 说明 | 面向对象 |
|------|------|----------|
| **系统集成 API** | 其他开发团队接入时必须使用的核心接口 | 外部开发团队 |
| **前端交互 API** | 仅供 Web UI 前端调用，与浏览器交互紧密耦合 | 前端开发 |
| **内部管理 API** | 系统运维、Provider 管理、MCP 配置等 | 运维/管理员 |

---

## 一、系统集成 API（对外提供）

> 这部分是**给别的开发团队提供 API 的核心部分**，覆盖会话创建、对话交互、结果获取的完整生命周期。

### 1.1 基础连通与健康检查

#### GET `/ping`

连通性测试，返回 `"pong"`。

**响应**: `Result<String>`，data = `"pong"`

#### GET `/health`

进程级健康检查，返回状态、版本、uptime。

**响应**: `Result<Map>`，data 包含 status/version/uptime

#### GET `/version`

版本信息。

**响应**: `Result<String>`

#### GET `/command`

获取所有可用命令列表（如 init、review、/commit 等命名命令）。

**响应**: `Result<List>`

---

### 1.2 会话管理（核心集成接口）

#### POST `/session` — 创建会话

创建新的 AI 会话，返回会话完整信息。

**请求体**: `SessionCreateRequest`

```json
{
  "userId": "user001",       // 用户标识（必填）
  "projectId": "proj001",   // 项目标识（必填）
  "directory": "/workspace/project",  // 工作目录（必填）
  "title": "新建会话"       // 会话标题（可选，默认空）
}
```

**响应**: `Result<Session>`

```json
{
  "code": 0,
  "message": "ok",
  "data": {
    "id": "ses_a1b2c3d4",     // 会话ID，格式 ses_ + UUID
    "userId": "user001",
    "projectId": "proj001",
    "directory": "/workspace/project",
    "title": "新建会话",
    "status": 1,              // 1=active, 0=idle, 5=archived
    "createdAt": 1700000000000,
    "updatedAt": 1700000000000
  }
}
```

#### GET `/session` — 会话列表

列出会话，支持多维度过滤。

**查询参数**:

- `userId` — 按用户过滤
- `directory` — 按工作目录过滤
- `projectId` — 按项目过滤
- `status` — 按状态过滤（0=idle, 1=active, 5=archived）
- `roots` — 仅列出根会话（排除fork子会话）
- `start` — 分页起始偏移
- `search` — 标题关键词搜索
- `limit` — 每页数量

**响应**: `Result<List<Session>>`

#### GET `/session/{sessionID}` — 会话详情

获取单个会话完整信息。

**响应**: `Result<Session>`

#### PATCH `/session/{sessionID}` — 更新会话

更新会话属性（标题、归档状态）。

**请求体**: `SessionUpdateRequest`

```json
{
  "title": "更新后的标题",   // 可选
  "archived": true           // 可选，true=归档
}
```

**响应**: `Result<Session>`

#### DELETE `/session/{sessionID}` — 删除会话

删除会话及所有关联消息、Part数据。

**响应**: `Result<Boolean>`

#### GET `/session/status` — 所有会话运行时状态

返回所有会话当前是否在推理中（busy/idle）。

**响应**: `Result<Map<String, Object>>`

```json
{
  "data": {
    "ses_a1b2": { "busy": true, "startedAt": 170000, "currentModel": "glm-5.1", "currentAgent": "coordinator" },
    "ses_c3d4": { "busy": false }
  }
}
```

---

### 1.3 会话对话（核心推理接口）

#### POST `/session/{sessionID}/message` — 同步发送消息

发送消息并等待AI完整响应返回。适合**不需要流式推送**的集成场景。

**请求体**: `PromptRequest`

```json
{
  "content": "请帮我分析这段代码的性能问题",  // 用户消息内容
  "agent": "coordinator",                     // 指定Agent（可选，默认defaultAgent）
  "model": {                                  // 指定模型（可选，默认defaultModel）
    "providerID": "wxp-dashscope",
    "modelID": "glm-5.1"
  },
  "system": "额外的系统提示",                  // 可选
  "command": null,                             // 命名命令（可选）
  "parts": null                                // 消息分片（可选）
}
```

**响应**: `Result<Map>`，data 包含AI完整回复消息

#### POST `/session/{sessionID}/prompt_stream` — SSE 流式发送消息

发送消息，通过 SSE 逐步推送AI推理过程。适合**需要实时展示推理过程**的场景。

**请求体**: 同 `PromptRequest`

**响应**: `SseEmitter`（SSE 流），事件格式见 [SSE 实时事件协议](#四sse-实时事件协议)

**集成要点**:
- SSE emitter 超时设为 0（永不超时），需客户端主动关闭
- 事件以 `data:` 行推送，JSON 格式
- 收到 `session.status` idle 事件表示推理完成

#### POST `/session/{sessionID}/prompt_async` — 异步发送消息

发送消息后立即返回，AI在后台推理。适合**fire-and-forget**场景，结果通过 SSE 事件流获取。

**请求体**: 同 `PromptRequest`

**响应**: `ResponseEntity<Void>`（HTTP 202 Accepted）

**集成要点**:
- 需同时订阅 SSE `/event` 流来接收推理结果
- 推理完成后推送 `session.status` idle 事件

#### POST `/session/{sessionID}/abort` — 中止推理

中止当前会话的推理循环。

**响应**: `Result<Boolean>`

---

### 1.4 会话历史与消息

#### GET `/session/{sessionID}/message` — 消息列表

列出会话所有消息，支持分页。

**查询参数**:
- `start` — 起始偏移
- `limit` — 数量限制

**响应**: `Result<List<ChatMessage>>`

#### GET `/session/{sessionID}/message/{messageID}` — 消息详情

获取指定消息完整内容（含所有 Part）。

**响应**: `Result<ChatMessage>`

---

### 1.5 会话 Fork 与回退

#### POST `/session/{sessionID}/fork` — Fork 会话

从指定消息处 fork 出新会话，保留原始会话不变。

**请求体**:

```json
{
  "upToMessageId": "msg_xxx"   // 从哪条消息处fork（可选）
}
```

**响应**: `Result<Session>`，返回新 fork 出的子会话

#### GET `/session/{sessionID}/children` — Fork 子会话列表

列出从指定会话 fork 出的所有子会话。

**响应**: `Result<List<Session>>`

#### POST `/session/{sessionID}/revert` — 回退会话

回退到指定消息之前的状态，VCS层面也做文件回退。

**请求体**:

```json
{
  "upToMessageId": "msg_xxx"   // 回退到哪条消息之前
}
```

**响应**: `Result<Map>`，包含 diff 信息

#### POST `/session/{sessionID}/unrevert` — 恢复回退

取消所有曾被 revert 的操作，恢复到最新状态。

**响应**: `Result<Map>`

#### GET `/session/{sessionID}/diff` — 文件变更 Diff

获取会话中用户消息导致的文件变更 diff。

**查询参数**:
- `from` — 起始消息ID（可选）
- `to` — 结束消息ID（可选）

**响应**: `Result<List<SessionDiffEvent.FileDiff>>`

---

### 1.6 会话导出与摘要

#### GET `/session/{sessionID}/export` — 导出会话

导出会话完整数据（消息、Part等）。

**查询参数**:
- `format` — 导出格式（可选）

**响应**: `Result<List<Map>>`

#### POST `/session/{sessionID}/summarize` — AI 摘要压缩

对会话历史进行AI摘要压缩，减少token占用。

**请求体**:

```json
{
  "maxTokens": 4000   // 摘要最大token数（可选）
}
```

**响应**: `Result<Session>`

---

### 1.7 待办（Todo）管理

#### GET `/session/{sessionID}/todo` — 获取待办

获取会话关联的待办列表。

**响应**: `Result<List<SessionTodo.Info>>`

```json
{
  "data": [
    { "content": "完成数据库迁移", "status": "pending", "priority": 1, "source": "plan" },
    { "content": "编写单元测试", "status": "in_progress", "priority": 2, "source": "plan" }
  ]
}
```

#### PUT `/session/{sessionID}/todo` — 更新待办

更新待办状态（逐条标记完成/进行中等）。

**请求体**: `List<SessionTodo.Info>`

**响应**: `Result<Boolean>`

#### POST `/session/{sessionID}/todo/execute_async` — 后台执行待办

异步执行会话中的所有待办项。

**请求体**: `PromptRequest`（指定执行参数）

**响应**: `ResponseEntity<Void>`（HTTP 202）

---

### 1.8 能力查询

#### GET `/agent` — Agent 列表

获取所有可用 Agent，含模型、工具、技能、MCP、权限等完整信息。

**响应**: `Result<List>`，每个 Agent 包含 name/model/tools/skills/mcp/permissions

#### GET `/skill` — Skill 列表

获取所有可用 Skill 列表。

**响应**: `Result<List>`

#### GET `/config` — 运行时核心配置

获取系统核心配置（defaultAgent、defaultModel、内存压缩、部署模式、UI配置）。

**响应**: `Result<Map>`

```json
{
  "data": {
    "defaultAgent": "coordinator",
    "defaultModel": "wxp-dashscope/glm-5.1",
    "language": "en",
    "compaction": { "auto": true, "prune": true },
    "ui": { "timeline": { "reasoning_display": "auto-collapse" } }
  }
}
```

#### PATCH `/config` — 更新运行时配置

安全更新运行时配置（仅 defaultAgent/defaultModel）。

**请求体**:

```json
{
  "defaultAgent": "build",
  "defaultModel": "wxp-dashscope/deepseek-v4-pro"
}
```

**响应**: `Result<Map>`

---

### 1.9 SSE 全局事件流

#### GET `/event` — SSE 全局事件流

订阅全局 SSE 事件流，接收所有会话的实时事件推送。

**响应**: `SseEmitter`（长连接）

**集成要点**:
- 这是**系统集成最关键的实时通信接口**
- 所有会话状态变更、消息更新、推理过程都通过此流推送
- 事件格式见 [SSE 实时事件协议](#四sse-实时事件协议)
- 建议集成方保持长连接，断线后自动重连

---

### 1.10 人机交互审批（集成方需回调）

#### GET `/interact` — 查询交互请求

查询待处理的人机交互请求（如AI需要用户确认操作）。

**查询参数**:
- `sessionID` — 按会话过滤（可选）

**响应**: `Result<List<InteractRequest>>`

#### POST `/interact/{requestID}/reply` — 回复交互

同意/回复交互请求。

**请求体**:

```json
{
  "replyData": { "confirmed": true, "input": "用户输入" }
}
```

**响应**: `Result<Boolean>`

#### POST `/interact/{requestID}/reject` — 拒绝交互

拒绝交互请求。

**响应**: `Result<Boolean>`

#### GET `/permiss` — 查询权限审批

查询待审批的权限请求（如AI请求执行bash命令权限）。

**响应**: `Result<List<PermissionRequest>>`

#### POST `/permiss/{requestID}/reply` — 回复权限审批

审批权限请求。

**请求体**:

```json
{
  "allow": true,
  "always": ["bash:ls", "bash:cat"]  // 始终允许的模式（可选）
}
```

**响应**: `Result<Boolean>`

---

### 1.11 分享

#### POST `/share` — 创建分享

创建会话分享链接，允许其他用户查看对话内容。

**请求体**: `ShareCreateRequest`

```json
{
  "sessionID": "ses_xxx",
  "user_id": "user001",
  "message_id": "msg_xxx",         // 从哪条消息开始分享（可选）
  "allow_continue_ask": true       // 是否允许继续提问（可选）
}
```

**响应**: `Result<Share>`

#### GET `/share/{shareID}` — 分享详情

获取分享元信息。

**响应**: `Result<Share>`

#### GET `/share/{shareID}/data` — 分享完整数据

获取分享的完整对话数据内容。

**响应**: `Result<Map>`

---

### 1.12 会话初始化

#### POST `/session/{sessionID}/init` — 初始化会话

初始化会话工作目录（生成 AGENTS.md 等），通常在创建会话后调用。

**响应**: `Result<Boolean>`

---

## 二、前端交互 API（UI 专用）

> 以下接口与浏览器交互紧密耦合，仅供前端 UI 调用，**不建议外部系统集成使用**。

### 2.1 文件操作

| 方法 | 路径 | 说明 |
|------|------|------|
| GET | `/file` | 文件目录树（maxDepth=3） |
| GET | `/file/content?path=&withDiff=false` | 文件内容读取 |
| GET | `/file/status` | Git 变更状态 |

### 2.2 搜索

| 方法 | 路径 | 说明 |
|------|------|------|
| GET | `/find?query=&path=` | 文本搜索（git grep） |
| GET | `/find/file?pattern=` | 文件名搜索 |
| GET | `/find/symbol?name=` | 符号搜索（LSP占位） |

### 2.3 消息 Part 操作

| 方法 | 路径 | 说明 |
|------|------|------|
| DELETE | `/session/{id}/message/{mid}/part/{pid}` | 删除消息Part |
| PATCH | `/session/{id}/message/{mid}/part/{pid}` | 更新Part文本内容 |

### 2.4 Web 终端

| 方法 | 路径 | 说明 |
|------|------|------|
| GET | `/webpty` | 终端会话列表 |
| POST | `/webpty` | 创建终端会话 |
| GET | `/webpty/{id}` | 终端详情 |
| DELETE | `/webpty/{id}` | 关闭终端 |
| PUT | `/webpty/{id}` | 更新终端（title/size） |
| GET | `/webpty/{id}/connect` | WebSocket连接信息 |

### 2.5 A2UI 模板

| 方法 | 路径 | 说明 |
|------|------|------|
| GET | `/a2ui-template/{formId}` | 获取A2UI预设模板 |
| POST | `/a2ui-template/reasoning` | 模板推理（占位） |

### 2.6 运行时信息

| 方法 | 路径 | 说明 |
|------|------|------|
| GET | `/runtime/tool/ids` | 工具ID列表 |
| GET | `/runtime/tool` | 工具详细定义 |
| GET | `/runtime/worktree` | Worktree列表 |
| POST | `/runtime/worktree` | 创建Worktree |
| DELETE | `/runtime/worktree` | 删除Worktree |
| POST | `/runtime/worktree/reset` | 重置Worktree |
| GET | `/runtime/vcs` | VCS信息（当前分支） |
| GET | `/runtime/path` | 路径信息 |
| GET | `/runtime/resource` | MCP资源列表 |

### 2.7 客户端日志

| 方法 | 路径 | 说明 |
|------|------|------|
| POST | `/log` | 客户端远程写日志 |

### 2.8 开发工具状态

| 方法 | 路径 | 说明 |
|------|------|------|
| GET | `/lsp` | LSP服务器状态 |
| GET | `/formatter` | Formatter状态 |

---

## 三、内部管理 API（运维/管理）

> 以下接口用于系统运维、Provider 管理、MCP 配置，**不应暴露给外部集成方**。

### 3.1 系统级控制

| 方法 | 路径 | 说明 |
|------|------|------|
| GET | `/system/status` | 业务级健康状态 |
| GET | `/system/config` | 获取全局配置 |
| PATCH | `/system/config` | 更新全局配置（defaultAgent/defaultModel/smallModel/language） |
| POST | `/system/dispose` | 全局实例销毁 |

### 3.2 Provider 管理

| 方法 | 路径 | 说明 |
|------|------|------|
| GET | `/provider` | Provider列表（含模型详情） |
| GET | `/provider/auth` | Provider鉴权方式 |
| PUT | `/auth/{providerID}` | 设置Provider鉴权凭据 |
| DELETE | `/auth/{providerID}` | 移除Provider鉴权凭据 |
| POST | `/provider/{id}/oauth/authorize` | OAuth授权 |
| POST | `/provider/{id}/oauth/callback` | OAuth回调 |

### 3.3 MCP Server 管理

| 方法 | 路径 | 说明 |
|------|------|------|
| GET | `/mcpsvr` | MCP Server列表 |
| POST | `/mcpsvr` | 新增MCP Server连接配置 |
| POST | `/mcpsvr/{name}/connect` | 连接MCP Server |
| POST | `/mcpsvr/{name}/disconnect` | 断开MCP Server |
| POST | `/mcpsvr/{name}/auth` | 鉴权查询 |
| POST | `/mcpsvr/{name}/auth/callback` | OAuth回调 |
| POST | `/mcpsvr/{name}/auth/authenticate` | 直接认证 |
| DELETE | `/mcpsvr/{name}/auth` | 移除鉴权凭据 |

### 3.4 Provider 配置详情

| 方法 | 路径 | 说明 |
|------|------|------|
| GET | `/config/providers` | Provider详情列表（含模型thinking能力） |

### 3.5 实例销毁

| 方法 | 路径 | 说明 |
|------|------|------|
| POST | `/instance/dispose` | 清理并释放当前实例资源 |

### 3.6 记忆管理

| 方法 | 路径 | 说明 |
|------|------|------|
| GET | `/memory/get?path=&directory=` | 读取记忆 |
| POST | `/memory/append` | 追加记忆 |
| POST | `/memory/write` | 覆盖写入记忆 |
| POST | `/memory/remove` | 删除记忆 |
| POST | `/memory/search` | 搜索记忆 |
| GET | `/memory/list?directory=&prefix=` | 列出记忆路径 |
| POST | `/memory/archive` | 归档会话记忆 |

### 3.7 项目管理

| 方法 | 路径 | 说明 |
|------|------|------|
| GET | `/project` | 项目列表 |
| GET | `/project/current` | 当前项目（基于工作目录自动查找） |
| PATCH | `/project/{id}` | 更新项目（name/icon/commands） |

### 3.8 分享管理（内部）

| 方法 | 路径 | 说明 |
|------|------|------|
| POST | `/share/save-by-code` | 通过分享码保存到个人列表 |
| GET | `/share/saved` | 已保存分享列表 |
| PATCH | `/share/saved/{id}` | 更新已保存分享标题 |
| DELETE | `/share/saved/{id}` | 删除已保存分享 |
| DELETE | `/share/{id}` | 删除分享（需secret验证） |
| POST | `/share/{id}/sync` | 同步分享数据到最新 |

### 3.9 OpenAPI 元信息

| 方法 | 路径 | 说明 |
|------|------|------|
| GET | `/openapi.json` | OpenAPI规范元数据 |
| GET | `/api-console-defaults.json` | API控制台默认值 |

---

## 四、SSE 实时事件协议

> SSE 是系统集成中最核心的实时通信机制。通过 `/event` 全局流或 `/prompt_stream` 专属流接收。

### 4.1 SSE 连接方式

| 流类型 | 接口 | 说明 |
|--------|------|------|
| 全局事件流 | GET `/event` | 接收所有会话的事件推送 |
| 专属推理流 | POST `/session/{id}/prompt_stream` | 接收特定会话的推理过程 |

### 4.2 事件类型一览

| 事件类型 | 说明 | 集成方关注 |
|----------|------|-----------|
| `session.status` | 会话busy/idle状态变更 | **必须** — 判断推理是否完成 |
| `message.updated` | 消息元信息更新 | 推荐 — 获取最终消息 |
| `message.part.updated` | 消息Part增量更新（含delta） | 推荐 — 流式文本展示 |
| `message.parts.cleanup` | 通知移除冗余Part | 可选 |
| `session.blocked` | 阻塞状态（需交互审批） | **必须** — 需回调处理 |
| `prompt.start` | 推理开始 | 可选 |
| `prompt.turn` | 推理轮次事件（含step） | 可选 |
| `prompt.complete` | 推理完成 | 推荐 |
| `todo.updated` | 待办列表更新 | 可选 |
| `session.header.updated` | 会话标题更新 | 可选 |
| `session.diff` | 回退差异 | 可选 |

### 4.3 关键事件数据格式

#### session.status（会话状态变更）

```json
{
  "eventType": "session.status",
  "data": {
    "sessionID": "ses_xxx",
    "status": "busy",           // "busy" 或 "idle"
    "currentModel": "glm-5.1",
    "currentAgent": "coordinator"
  }
}
```

**集成要点**: 收到 `idle` 表示推理结束，可查询消息获取完整结果。

#### message.part.updated（流式文本推送）

```json
{
  "eventType": "message.part.updated",
  "data": {
    "messageID": "msg_xxx",
    "partID": "part_xxx",
    "delta": "这是一段增量文本",
    "type": "text"              // text | tool_call | reasoning
  }
}
```

**集成要点**: `delta` 是增量文本，需要逐块拼接显示。

#### session.blocked（阻塞需交互）

```json
{
  "eventType": "session.blocked",
  "data": {
    "sessionID": "ses_xxx",
    "reason": "permission_required",
    "requestID": "req_xxx"
  }
}
```

**集成要点**: 收到此事件后，需调用 `/interact/{requestID}/reply` 或 `/permiss/{requestID}/reply` 解除阻塞。

---

## 五、WebSocket 协议

### 5.1 Web 终端 WebSocket

**路径**: `/agentrt/webpty/ws`

**协议**:

- 客户端 → 服务端:
  ```json
  { "type": "input", "data": "ls -la" }
  { "type": "resize", "cols": 120, "rows": 40 }
  ```
- 服务端 → 客户端:
  ```json
  { "type": "output", "data": "终端输出文本..." }
  { "type": "exit", "code": 0 }
  ```

---

## 附录：数据结构定义

### Session（会话）

| 字段 | 类型 | 说明 |
|------|------|------|
| id | String | 会话ID，格式 `ses_` + UUID |
| userId | String | 用户标识 |
| projectId | String | 项目标识 |
| directory | String | 工作目录绝对路径 |
| title | String | 会话标题 |
| parentId | String | Fork来源父会话ID（Transient，仅返回时携带） |
| status | Integer | 状态码：0=idle, 1=active, 2=paused, 3=completed, 4=error, 5=archived |
| createdAt | Long | 创建时间戳 |
| updatedAt | Long | 最后更新时间戳 |

### PromptRequest（对话请求）

| 字段 | 类型 | 说明 |
|------|------|------|
| content | String | 用户消息文本内容 |
| agent | String | 指定Agent名称（可选） |
| model | ModelRef | 指定模型（可选） |
| command | String | 命名命令（可选） |
| parts | List<Map> | 消息分片（可选） |
| system | String | 额外系统提示（可选） |

### ModelRef（模型引用）

| 字段 | 类型 | 说明 |
|------|------|------|
| providerID | String | Provider标识 |
| modelID | String | 模型标识 |

### InteractRequest（交互请求）

| 字段 | 类型 | 说明 |
|------|------|------|
| requestID | String | 请求唯一标识 |
| sessionID | String | 所属会话ID |
| type | String | 交互类型 |
| payload | Map | 交互内容 |
| status | String | 请求状态 |
| timeoutAt | Long | 超时时间 |

### PermissionRequest（权限请求）

| 字段 | 类型 | 说明 |
|------|------|------|
| id | String | 请求唯一标识 |
| sessionID | String | 所属会话ID |
| permission | String | 权限类型 |
| patterns | List<String> | 权限模式列表 |
| always | List<String> | 始终允许模式 |

### SessionCreateRequest（创建会话请求）

| 字段 | 类型 | 说明 |
|------|------|------|
| userId | String | 用户标识 |
| projectId | String | 项目标识 |
| directory | String | 工作目录 |
| title | String | 会话标题 |

### SessionUpdateRequest（更新会话请求）

| 字段 | 类型 | 说明 |
|------|------|------|
| title | String | 新标题 |
| archived | Boolean | 是否归档 |

### Result<T>（统一响应）

| 字段 | 类型 | 说明 |
|------|------|------|
| code | int | 状态码，0=成功 |
| message | String | 状态描述 |
| data | T | 业务数据 |

### SessionStatus 枚举

| 枚举值 | code | 说明 |
|--------|------|------|
| IDLE | 0 | 空闲 |
| ACTIVE | 1 | 活跃（推理中） |
| PAUSED | 2 | 暂停 |
| COMPLETED | 3 | 已完成 |
| ERROR | 4 | 错误 |
| ARCHIVED | 5 | 已归档 |