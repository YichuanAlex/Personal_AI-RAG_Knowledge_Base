# 人机交互（Interact）

Agent 需要**用户确认、选答、Surface UI** 时，不阻塞线程等待，而是 **suspend 当前 Turn**，持久化交互请求，待用户回复后 **ResumeWorker** 恢复推理。

## 模型

```
Tool (ask_question / display_surface / await_surface / plan_enter / plan_exit)
    → 返回 { __suspend: true, __suspendType: "interact" }
    → ToolCallExecutor.isSuspendResult() 检测到 suspend（白名单校验 + JSON/regex 双模式）
    → SessionProcessor 标记 suspended，MainLoop 收到 SUSPEND 退出循环
    → InteractService.request() 持久化 InteractRequest
    → SSE: interact.asked

用户在前端操作
    → POST /interact/{requestID}/reply 或 /reject
    → InteractService.reply() / reject()
    → SSE: interact.replied / interact.rejected
    → resumeExecutor 异步提交 ResumeWorker.enqueue()
    → 定位 tool part → InteractionOutputFormatter 格式化输出 → 更新 ToolState 为 COMPLETED
    → PlanResumeHandler 处理 plan-enter/plan-exit 合成消息
    → PromptService.mainLoopPublic(sessionId) 恢复推理
```

## 关键类

### 工具层（`tools/interact/`）

- **`AskQuestionTool`** — 选择题/问答题（1–5 题），返回 `__suspend: true`。自动为中文是否类问题填充"是/否"选项
- **`DisplaySurfaceTool`** — 展示 A2UI 表单（非阻断）。若 catalog 标记 `mode: blocking`，运行时自动纠偏为阻断模式
- **`AwaitSurfaceTool`** — 阻断式 A2UI 表单，等待用户提交。若 catalog 标记 `mode: display`，运行时纠偏为非阻断
- **`A2uiCatalogResolver`** — 解析 bundle 下 `a2ui/` 目录的表单模板 JSON/YAML，提取 `catalogMeta.mode`（display/blocking）和 `surfaceId`

### 核心服务层（`core/interact/`）

- **`InteractService`** — 统一交互服务（替代旧 QuestionService / SurfaceService）。`request()` / `reply()` / `reject()` / `listBySession()` / `listPending()`。通过 `Bus.publish()` 发送 SSE 事件，通过 `resumeExecutor`（单线程守护线程池）异步触发恢复
- **`InteractRequest`** — 交互请求数据结构。字段：requestID、sessionID、type（question/surface）、surfaceId、payload、toolContext（messageID/callID）、status（pending/replied/rejected/timed_out）、replyData、createdAt、timeoutAt、repliedAt
- **`QuestionInfo`** / **`QuestionOption`** — 问题结构定义。支持 type：choice / select / date / datetime / time / number / textarea
- **`InteractStore`**（接口）— `create()` / `update()` / `get()` / `listBySession()` / `listPending()` / `remove()`
- **`FileInteractStore`** — 文件存储实现（standalone 模式），key 为 `["interact", sessionID, requestID]`
- **`PgInteractStore`** — PostgreSQL 存储实现（cluster 模式），操作 `agentrt_interact` 表

### 恢复层（`core/interact/`）

- **`ResumeWorker`** — 恢复工作器。`enqueue()` 定位 tool part → 格式化输出 → 更新状态 → 委托 PlanResumeHandler → 调用 `mainLoopPublic()`。还提供 `tryRepairCompletedAwaitSurfacePart()` 读时兜底修复历史数据
- **`PlanResumeHandler`**（package-private）— 处理 plan-enter / plan-exit surface 确认。用户选"Yes"时创建合成 USER 消息（agent="plan" 或 "build"），触发模式切换；选"No"时跳过
- **`InteractionOutputFormatter`**（package-private）— 格式化交互回复为 LLM 可读文本。区分 timed_out / rejected / replied 三种结果，question 和 surface 两种类型

### REST 接口

- **`InteractController`** — `@RequestMapping({"/interact", "/interaction"})`
  - `GET /interact?sessionID=xxx` — 查询交互请求列表
  - `POST /interact/{requestID}/reply` — 回复
  - `POST /interact/{requestID}/reject` — 拒绝
- **`A2uiTemplateController`** — `GET /a2ui-template/{formId}` — 获取 A2UI 模板内容

### JPA 实体

- **`Interact`**（`base/model/`）— `agentrt_interact` 表的 JPA 映射实体

## Suspend 机制

### 白名单

`ToolCallExecutor.SUSPEND_CAPABLE_TOOLS` 限制仅以下工具可触发挂起：

- `question` / `ask_question`
- `plan_enter` / `plan_exit`
- `await_surface` / `display_surface`

其他工具（read/grep 等）返回内容中可能包含 `__suspend` 字面量，白名单防止误判。

### 检测逻辑

`isSuspendResult(result, toolName)` 双模式检测：
1. 优先按 JSON 结构解析（兼容 `"__suspend": true` 和 `"__suspend": "true"`）
2. 失败时退化到正则匹配（兼容 `Map.toString` 的 `__suspend=true`）

### 传播链

```
ToolCallExecutor.executeToolCalls() → suspended=true
  → SessionProcessor → ctx.setSuspended(true) → AfterLoopResult.SUSPEND
    → MainLoop → TurnResult.SUSPEND → break 退出循环
```

## SSE 事件

- **`interact.asked`** — 交互请求创建，等待用户
- **`interact.replied`** — 用户已回复
- **`interact.rejected`** — 用户拒绝
- **`interact.timed_out`** — 超时（已定义，暂无触发器）

ResumeWorker 恢复时还会发送 **`message.part.updated`**（通过 `GlobalBus.broadcast`），确保前端实时替换 waiting 文案。

chatmsg **只认上述事件**，与 `message.part.updated` 并列。

## A2UI 运行时纠偏

`A2uiCatalogResolver` 从各 bundle 的 `a2ui/` 目录读取表单模板，解析 `catalogMeta.mode`：

- `mode: display` → 应走 `display_surface`（非阻断）
- `mode: blocking`（默认）→ 应走 `await_surface`（阻断）

若 LLM 选错工具，运行时自动纠偏：
- `display_surface` 遇到 blocking 表单 → 转为阻断（返回 `__suspend: true`）
- `await_surface` 遇到 display 表单 → 转为非阻断（返回 `<a2ui-surface>` 标签）

## 存储

- `deployment.mode=cluster` → PostgreSQL `agentrt_interact` 表
  - 主键：`request_id`
  - 索引：`idx_agentrt_interact_session(session_id, status)`
  - 外键：`session_id` → `agentrt_session.id`
  - 字段：request_id, session_id, type, surface_id, payload(JSON), tool_context(JSON), status, reply_data(JSON), created_at, timeout_at, replied_at
- standalone → `FileInteractStore`，key 为 `["interact", sessionID, requestID]`

## 与推理循环关系

- Suspend 后**不会**自动进入下一轮 LLM，直到 `ResumeWorker` 重入 `mainLoopPublic`
- `ResumeWorker.enqueue()` 流程：查找 tool part → 格式化输出 → 更新 ToolState 为 COMPLETED → 持久化 → 发送 SSE → 处理 plan resume → 启动新 TURN
- `tryRepairCompletedAwaitSurfacePart()` 在 `MessageController` 读取消息时调用，兜底修复历史 await_surface 数据
- 改 `ToolCallExecutor.isSuspendResult` / `SUSPEND_CAPABLE_TOOLS` 或 interact 工具返回值时，需 E2E 测 ask_question 流程

## 测试

- 单元：`ResumeWorkerTest`、`AskQuestionToolTest`、`DisplaySurfaceToolTest`、`AwaitSurfaceToolTest`、`A2uiCatalogResolverTest`
- 控制器：`InteractControllerTest`（ListRequests / ReplyRequest / RejectRequest / RouteCompatibility）
- E2E：`InteractE2ETest`
- 手动：`../testcase/basic-tools-natural-language-test.md` § 交互（第 24–26 条）

## TS 对照

- `backend/src/interact/InteractService.ts` → `InteractService`
- `backend/src/interact/ResumeWorker.ts` → `ResumeWorker` + `PlanResumeHandler` + `InteractionOutputFormatter`
- `backend/src/interact/InteractRequest.ts` → `InteractRequest`
- `backend/src/tools/AskQuestionTool.ts` → `AskQuestionTool`
- `backend/src/tools/DisplaySurfaceTool.ts` → `DisplaySurfaceTool`
- `backend/src/tools/AwaitSurfaceTool.ts` → `AwaitSurfaceTool`
