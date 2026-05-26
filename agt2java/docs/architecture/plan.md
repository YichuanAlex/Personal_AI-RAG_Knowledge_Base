# 前端驱动待办执行架构改造方案

> **状态：草案，等待确认后才能改代码。**

## 1. 架构概述

**核心思路**：将待办（todo）执行编排从「LLM 调用 todo_add 推进状态」改为「前端驱动逐条执行」。

**现状问题**（ses_ca9bac9b 实例分析）：
- LLM 驱动状态不可靠：6 次 todo_add 调用、重复更新（index 1 两次 82 秒间隔）、遗忘更新触发 nudge、最终 force-finalize
- 后端异步线程池风险：多用户并发可能耗尽线程
- DB delete+insert 模式：不支持逐条 UPDATE，每次全量覆写

**新架构流程**：

```
用户点击「开始执行」
  → 前端编排器启动
  → 取第一条 pending 待办
  → 调 PUT /session/{sid}/todo/{todoId} {status: "in_progress"}  （后端单行 UPDATE + SSE 推送）
  → 调 POST /session/{sid}/prompt_async 发送执行 prompt
  → 等待 SSE session.status.idle
  → 调 PUT /session/{sid}/todo/{todoId} {status: "completed"}
  → 取下一条 pending → 重复循环
  → 全部完成 → 编排器结束
```

**关键原则**：
- LLM 不负责 todo 状态管理，只负责执行任务本身
- 后端只提供 PUT 单条状态更新 API，不做编排
- 前端通过 SSE idle 检测 LLM 完成信号
- todo 条目增加唯一 `id` 字段，DB 使用真 UPDATE（不是 delete+insert）

---

## 2. 后端改动清单

### 2.1 SessionTodo.Info 增加 id 字段

**文件**：`agt2java/src/main/java/com/winning/ihs/agentrt/sess/content/SessionTodo.java`

**当前**：`Info` 类只有 `content/status/priority/source` 四字段，无 id。

**改动**：
- `Info` 类增加 `id` 字段（`String`，UUID 自动生成）
- 构造器 `Info(String content)` 中自动生成 id：`this.id = UUID.randomUUID().toString()`
- 增加 `getId()/setId()` 方法
- SSE 推送和 API 返回均携带 id

**新增方法**：
- `updateStatusById(String sessionID, String todoId, String newStatus)`：按 id 定位单条，更新其 status，然后 todoStore.put + 按部署模式持久化 + Bus.publish
- 移除旧的 `updateStatus(String sessionID, int index, String newStatus)`（index-based 已废弃）

**持久化改动**：
- `writeTodoToDb` 不再 delete+insert，改为逐条 INSERT（新建时）或 UPDATE（状态变更时）
- 新增 `writeTodoStatusToDb(String sessionID, String todoId, String status)`：单行 UPDATE

**内存查找**：`todoStore` 保持 `ConcurrentHashMap<String, List<Info>>` 结构不变，`updateStatusById` 内部遍历 List 按 id 匹配。

---

### 2.2 Todo JPA 实体增加 id 字段

**文件**：`agt2java/src/main/java/com/winning/ihs/agentrt/base/model/Todo.java`

**当前**：复合主键 `TodoId(sessionId, position)`，无 id 列。

**改动**：
- 增加 `id` 列（`@Column(name = "id", columnDefinition = "TEXT")`，UUID 字串）
- 改主键为 `TodoId(sessionId, id)` 或直接用 `id` 作主键（需评估 JPA 约束）
- `position` 保留但不再是主键组成部分（仍用于排序）
- 数据库需要迁移：`ALTER TABLE agentrt_todo ADD COLUMN id TEXT`，存量数据需回填 id

---

### 2.3 TodoMapper 增加 UPDATE 方法

**文件**：`agt2java/src/main/java/com/winning/ihs/agentrt/base/mapper/TodoMapper.java`

**当前**：只有 `deleteBySession` / `insert` / `listBySession`。

**新增方法**：
- `updateStatusById`：`UPDATE agentrt_todo SET status = #{status}, updated_at = #{updatedAt} WHERE session_id = #{sessionId} AND id = #{id}`
- `insert` 语句增加 `id` 列和 `source` 列（当前 insert 缺少 source）
- `listBySession` 返回结果增加 `id` 和 `source` 字段
- `deleteBySession` 和 `insert` 仍保留（TodoAddTool 创建条目时使用），但状态更新只用 UPDATE

---

### 2.4 SessionController 新增 PUT 单条状态 API

**文件**：`agt2java/src/main/java/com/winning/ihs/agentrt/base/action/SessionController.java`

**当前**：`PUT /{sessionID}/todo` 全量更新，`GET /{sessionID}/todo` 返回列表。

**新增端点**：
- `PUT /{sessionID}/todo/{todoId}`：接收 `{status: "in_progress" | "completed" | "cancelled"}`，调用 `SessionTodo.updateStatusById(sessionID, todoId, status)` → 单行 DB UPDATE → Bus.publish → SSE 推送
- `GET /{sessionID}/todo` 返回结果需携带 id 字段

**请求体定义**：
```json
{
  "status": "in_progress"  // 或 "completed" / "cancelled"
}
```

**响应**：`Result<Boolean>` — 成功返回 true，找不到 todoId 返回 404

---

### 2.5 TodoAddTool 职责简化

**文件**：`agt2java/src/main/java/com/winning/ihs/agentrt/tools/agent/TodoAddTool.java`

**当前**：503 行，包含大量执行期合并逻辑。

**移除以下全部代码**：
- `mergeExecutionTodoUpdates` 方法（L210-247）
- `clampSingleExecutionStep` 方法（L253-303）
- `isAllowedExecutionTransition` 方法（L337-353）
- `allPriorCompleted` 方法（L367-374）
- `firstIncompleteIndexBefore` 方法（L377-384）
- `findMatchingTodoIndex` 方法（L398-435）
- `emitProgressiveTodoUpdates` 方法（L446-503）
- `findStatusChangedIndices` / `selectSingleAllowedChange` / `normalizeStatus` 等辅助方法
- 执行期间分支（L115-127）：`SessionTodo.isExecutingTodos` 检查和合并逻辑全部移除

**保留的代码**：
- `todoAdd` 主方法骨架（解析 + 校验 + 创建 + 返回），但简化：
  - 不做执行期合并，直接全量写入
  - 每条 Info 自动生成 id
  - 只接受 pending 状态（执行期不再由 LLM 更新状态）
- `parseTodos` / `parseTodoItem` 方法
- `validatePlanTodoStatuses` 方法（Plan 模式只允许 pending）

**PROMPT_EN / PROMPT_ZH 更新**：
- 移除「Only ONE task in_progress at a time」「Mark tasks complete IMMEDIATELY after finishing」「批量执行期间每次 todo_add 只推进一条」等状态管理指令
- 改为：「此工具仅用于添加待办条目，所有条目默认 pending 状态。执行期间不要调用此工具更新状态——状态由系统自动推进。」

---

### 2.6 TodoGetTool 返回 id

**文件**：`agt2java/src/main/java/com/winning/ihs/agentrt/tools/agent/TodoGetTool.java`

**改动**：返回的 todo 列表需包含 id 字段，让 LLM 和前端都能按 id 引用条目。代码改动很小，只需确保 `SessionTodo.Info` 的 id 在序列化时输出。

---

### 2.7 TodoExecutionTracker 移除或大幅简化

**文件**：`agt2java/src/main/java/com/winning/ihs/agentrt/sess/content/TodoExecutionTracker.java`

**当前**：138 行，三个核心方法：
- `onBatchExecuteStart`：后端标第一条 pending 为 in_progress
- `onAssistantToolIteration`：检测 LLM 做了工作但没调 todo_add → nudge
- `finalizeOnSessionIdle`：idle 时强制完成所有剩余条目

**改动**：整个类移除（或保留空壳待后续清理）。原因：
- `onBatchExecuteStart` → 前端编排器负责，调 PUT API 标 in_progress
- `onAssistantToolIteration` → 不再需要 nudge，前端驱动状态
- `finalizeOnSessionIdle` → 前端编排器逐条标 completed，不需要后端批量 finalize

---

### 2.8 SessionProcessor 简化 nudge 逻辑

**文件**：`agt2java/src/main/java/com/winning/ihs/agentrt/chat/loop/SessionProcessor.java`

**当前** nudge 注入代码（需移除的）：
- L106-116：批量执行 nudge（`TodoExecutionTracker.onAssistantToolIteration` + `batchExecuteStatusReminder`）
- L124-130：`finishBatchExecutionIfReady`（全部 todo 完成后的收束）
- L134-142：自动执行 nudge（`autoExecuteReminder`，tool-calls 路径）
- L157-164：批量执行检查（idle 后 `finishBatchExecutionIfReady`）
- L167-177：自动执行 nudge（text 路径）

**保留的 nudge**：
- L149-155：Plan 模式 todo_write nudge（`shouldNudgeForTodoWrite`）— 仍然需要，Plan 智能体必须以 todo_add 收束
- `finishBatchExecutionIfReady` 中的 `shouldNudgeForFinalReport` — 可保留，但触发时机改为前端编排器检测全部完成后的最后一轮 prompt

**移除引用**：
- `SessionTodo.isExecutingTodos(sessionId)` 相关分支全部移除
- `SessionTodo.setExecutingTodos` 不再被调用（前端不设此标记）
- `TodoExecutionTracker` 的所有引用移除

---

### 2.9 ChatController execute_async 端点改造

**文件**：`agt2java/src/main/java/com/winning/ihs/agentrt/base/action/ChatController.java`

**当前**：`POST /{sessionID}/todo/execute_async`（L151-181）：
- 设 `executingTodos=true`
- 调 `TodoExecutionTracker.onBatchExecuteStart`
- 提交异步 prompt 到线程池

**改动**：
- 移除 `executingTodos` 标记逻辑
- 移除 `TodoExecutionTracker.onBatchExecuteStart` 调用
- 端点可简化为仅发送 prompt（前端已通过 PUT API 标了 in_progress）
- 或此端点完全移除，前端直接用 `prompt_async` 发送单条执行 prompt

**线程池风险缓解**：前端逐条驱动意味着每条待办是一个独立的 prompt_async 调用，不再是一次长批量执行占用线程。但并发用户仍需评估线程池容量。

---

### 2.10 PlanTurnGuard 简化

**文件**：`agt2java/src/main/java/com/winning/ihs/agentrt/chat/plan/PlanTurnGuard.java`

**移除的方法/常量**：
- `shouldNudgeForAutoExecute`（L160-165）— 前端驱动执行，不需要推动 LLM 自动执行
- `autoExecuteReminder`（L283-305）— 对应的 nudge 提醒文案
- `batchExecuteStatusReminder`（L308-323）— 批量执行 nudge 提醒文案
- `continueBatchExecutionReminder`（L230-243）— 批量执行续行提醒
- `MAX_AUTO_EXECUTE_NUDGES` 常量（L21）
- `hasStartedExecution`（L170-184）— 不再需要判断 LLM 是否已开始执行
- `allTodosCompleted`（L260-281）— 可保留给前端判断使用，但后端不再主动调用

**保留的方法**：
- `shouldNudgeForTodoWrite` — Plan 模式必须以 todo_add 收束
- `todoDeliverableReminder` — Plan 模式提醒文案
- `shouldNudgeForFinalReport` — 最终报告提醒（可选保留）
- `isPlanAgent` / `isConversationalOnly` / `hasSuccessfulTodoWrite` — 基础判断方法

---

### 2.11 PlanAgent 系统提示词更新

**文件**：`agt2java/src/main/java/com/winning/ihs/agentrt/core/agents/PlanAgent.java`

**改动**：系统提示词中移除关于 LLM 在执行期间必须调 todo_add 更新状态的描述。执行由前端驱动，LLM 不需要知道状态推进机制。

当前提示词中无执行状态相关指令（Plan 模式只要求 pending），此文件改动可能很小甚至不需要改。

---

### 2.12 数据库迁移

**新增 SQL**：
```sql
-- 1. 增加 id 列
ALTER TABLE agentrt_todo ADD COLUMN id TEXT;

-- 2. 回填存量数据 id（用 UUID 或 sessionId+position 组合）
-- 方案 A：用 position 转字符串作为临时 id
UPDATE agentrt_todo SET id = sessionId || '-' || position WHERE id IS NULL;

-- 3. 增加 source 列（当前可能已存在或缺失）
ALTER TABLE agentrt_todo ADD COLUMN source TEXT;
```

**主键迁移**：根据 JPA 实体改动决定是否需要调整主键约束。

---

## 3. 前端改动清单

### 3.1 useTodoBatchExecution 改为前端编排器

**文件**：`chatmsg/src/session/useTodoBatchExecution.ts`

**当前**：99 行，`runBatchExecute()` 构造合并 prompt，调用 `executeTodo({executeAll: true})`。

**改为前端编排器**：
```typescript
async function runBatchExecute() {
  const sid = sessionID.value
  if (!sid) return
  const pendingTodos = todos.value.filter(t => normalizeTodoStatus(t) === "pending")
  if (pendingTodos.length === 0) return

  data.requestScrollToBottom?.()

  for (const todo of pendingTodos) {
    // 1. 标 in_progress
    await updateTodoStatus(sid, todo.id, "in_progress")

    // 2. 发送执行 prompt
    await sendExecutePrompt(sid, todo.content)

    // 3. 等待 SSE session idle
    await waitForSessionIdle(sid)

    // 4. 标 completed
    await updateTodoStatus(sid, todo.id, "completed")
  }
}
```

**新增依赖**：
- `updateTodoStatus(sid, todoId, status)`：调 `PUT /session/{sid}/todo/{todoId}`
- `sendExecutePrompt(sid, content)`：调 `POST /session/{sid}/prompt_async`，content 为单条待办内容
- `waitForSessionIdle(sid)`：监听 SSE `session.status.type === "idle"`，可用 Promise + 回调实现

**移除**：
- `executeTodo({executeAll: true})` 调用
- 合并 prompt 构造逻辑（不再将所有待办合并成一条 prompt）

---

### 3.2 SessionDataContext 类型更新

**文件**：`chatmsg/src/session/SessionDataContext.ts`

**改动**：
- `TodoExecuteFn` 类型简化：移除 `executeAll` 参数，改为逐条执行
- `SessionDataStore.executingTodos` 字段移除（不再需要前端标记执行状态）
- 或保留但不再使用（渐进式清理）

---

### 3.3 SseEventHandler 处理 id 字段

**文件**：`chatmsg/src/session/SseEventHandler.ts`

**当前**：`todo.updated` handler（L214-220）直接赋值 `store.todo[sessionID] = todos`。

**改动**：无需特殊处理——后端推送的 todos 数组中每条已包含 id 字段，前端 Todo 类型（SDK）已有 id 字段定义，直接赋值即可。但需确认 SDK `Todo` 类型确实包含 `id`。

---

### 3.4 sessionTodoUiState 按 id 匹配

**文件**：`chatmsg/src/session/sessionTodoUiState.ts`

**当前**：`reconcileTodoLists`（L51-74）按 content 前缀匹配，不可靠。

**改动**：
- `reconcileTodoLists` 改为按 `id` 字段匹配：primary 和 secondary 中相同 id 的条目取 statusPriority 更高的状态
- 移除 `contentsAlign` / `normalizeTodoContent` 等基于 content 匹配的辅助函数

---

### 3.5 SessionPageView.vue 编排器集成

**文件**：`chatmsg/src/embedded/SessionPageView.vue`

**当前**：`onSessionIdle` 回调（L366）处理发送钮状态恢复和 prompt handler。

**改动**：
- `onTodoExecute` 回调改为触发前端编排器（而非调用 `execute_async` 端点）
- 或编排器独立运行，不依赖 `onTodoExecute` prop

---

### 3.6 SessionTodoDockLite.vue 按钮行为

**文件**：`chatmsg/src/sespage/SessionTodoDockLite.vue`

**当前**：「开始执行」按钮触发 `runBatchExecute()`。

**改动**：按钮触发前端编排器的新 `runBatchExecute()`（已改造为逐条驱动），无其他改动。

---

### 3.7 SessionMainColumn.vue 适配 id

**文件**：`chatmsg/src/sespage/SessionMainColumn.vue`

**改动**：`latestSessionTodos` 返回的 todo 列表已包含 id 字段（因为后端推送和 API 返回都带 id），无需特殊改动。确认 `getSessionTodosForUi` 返回结果包含 id。

---

### 3.8 TurnView.vue 适配 id

**文件**：`chatmsg/src/sesturn/TurnView.vue`

**改动**：`executionStepSummary` 和 `dockProgressTitle` 不依赖 id（只用 status），无需改动。

---

### 3.9 useSessionSSE 提供 idle Promise

**文件**：`chatmsg/src/session/useSessionSSE.ts`

**当前**：`onSessionIdle` 是回调函数。

**改动**：为编排器提供 Promise 化的 idle 等待机制：
- 新增 `waitForIdle(sessionID): Promise<void>` 方法
- 内部实现：注册一次性 `onSessionIdle` 回调，resolve Promise
- 编排器 `waitForSessionIdle` 调用此方法

或者编排器直接使用现有的 `onSessionIdle` 回调 + Promise resolve 模式，不改 useSessionSSE 本身。

---

## 4. 改动优先级与依赖关系

### 第一阶段：基础设施（必须先完成）

1. **Todo 实体加 id** → TodoMapper 加 UPDATE → SessionTodo.Info 加 id → SessionTodo 加 updateStatusById
2. **数据库迁移**：ALTER TABLE 加 id 列，回填存量数据
3. **SessionController 新端点**：PUT /{sessionID}/todo/{todoId}

### 第二阶段：后端简化（依赖第一阶段）

4. **TodoAddTool 简化**：移除执行期合并逻辑，Info 自动生成 id
5. **TodoExecutionTracker 移除**
6. **SessionProcessor 移除执行相关 nudge**
7. **PlanTurnGuard 移除自动执行和批量执行 nudge**
8. **ChatController execute_async 端点简化**

### 第三阶段：前端编排器（依赖第二阶段）

9. **useTodoBatchExecution 改为编排器**
10. **sessionTodoUiState 按 id 匹配**
11. **SessionPageView.vue / SessionTodoDockLite.vue 集成编排器**
12. **SseEventHandler / SessionDataContext 类型适配**

### 第四阶段：清理（依赖第三阶段验证通过）

13. **移除 SessionTodo.isExecutingTodos / setExecutingTodos**
14. **移除 SessionDataStore.executingTodos**
15. **移除 TodoAddTool 中所有已废弃方法的残留引用**

---

## 5. 风险点与待确认事项

1. **SSE idle 检测可靠性**：LLM 执行任务时可能触发多轮 tool-calls，每轮中间状态不是 idle。需确认 `session.status.type === "idle"` 只在 LLM 真正完成本轮后触发，不会在 tool-calls 间歇误触发。
   - 当前 useSessionSSE 的 idle 检测已有防闪烁逻辑（L65-83），可复用

2. **prompt_async 并发**：前端逐条发 prompt_async，每条待办是一个独立 HTTP 调用。需确认后端 `PromptService.prompt` 能正确排队（同一 sessionID 不会并发处理两条 prompt）。

3. **用户中途取消**：编排器需支持取消——用户点「停止」时中断循环，当前条目标为 cancelled 或保留 in_progress。

4. **LLM 执行失败**：某条待办 LLM 执行异常（报错/空输出），编排器仍应标为 completed 并继续下一条，或由用户手动决定。

5. **存量数据迁移**：数据库加 id 列需回填，standalone 模式 JSON 文件中的 todo 也需兼容无 id 的情况（读取时自动生成）。

6. **standalone 模式持久化**：SessionTodo.Info 加 id 后，JSON 文件写入和读取都需处理 id 字段。旧文件无 id 时需兼容（读取时自动生成）。

---

## 6. 不改动的文件

以下文件确认无需改动或改动极小：
- `TodoGetTool.java` — 仅需确保序列化输出 id，改动极小
- `PlanAgent.java` — 系统提示词无执行状态指令，可能不改
- `TurnView.vue` — 不依赖 id，不改
- `BusEvent.java` — todo.updated 事件定义不变
- `SseEventEmitter.java` — SSE 推送机制不变
- `CompactionConfig.java` — 不涉及 todo

---

## 7. 溢出检测与压缩管道交互考量

前端驱动待办执行架构下，每条待办对应一次独立的 `prompt_async` 调用。对于一个包含 N 条待办的会话，会依次发送 N 次 prompt，每次都追加到同一会话的消息历史中。这意味着 context 将随待办执行逐条增长，可能在执行过程中触发压缩管道。

### 7.1 三层入口检测

压缩管道有三个入口检测点，前端驱动执行时需关注：

| 入口 | 检测时机 | 阈值 | 说明 |
|------|----------|------|------|
| PRE_CHECK | prompt 前检测 | ratio ≥ 0.80 | 执行前检测，如果已接近上限则先压缩再发送 prompt |
| POST_CHECK | prompt 后检测（LLM 输出后） | ratio ≥ 0.85 | LLM 输出后检测，如果超出则压缩后再继续 |
| PTL_ERROR | 工具调用异常时 | 不限 | 工具调用导致 context overflow 错误时触发压缩 |

### 7.2 前端编排器与压缩管道的交互

**问题**：前端编排器逐条驱动执行时，每次 prompt_async 调用都会向会话追加消息。第 K 条待办执行时，context 已包含前 K-1 条执行的历史消息，可能接近或超出 context 窗口。

**交互流程**：

```
前端编排器执行第 K 条待办:
  → PUT /todo/{id} {status: "in_progress"}
  → POST /prompt_async {content: "执行待办 K: ..."}
  → 后端 SessionProcessor:
      PRE_CHECK → ratio ≥ 0.80?
        → YES: 先压缩（L0→L5），再发送 prompt
        → NO: 正常发送 prompt
      LLM 处理 + 输出
      POST_CHECK → ratio ≥ 0.85?
        → YES: 压缩输出后继续
        → NO: 正常结束
      SSE session.status → idle
  → 前端编排器收到 idle
  → PUT /todo/{id} {status: "completed"}
  → 继续下一条
```

**关键保证**：压缩管道在 SessionProcessor 循环内部自行处理，前端无需感知压缩发生。前端编排器只需关注 SSE idle 信号——无论中间是否发生压缩，idle 都意味着本轮执行完成。

### 7.3 maxOverflowAttempts 保护

压缩管道有 `maxOverflowAttempts: 3` 限制——如果连续 3 次 POST_CHECK 后仍 overflow，则强制截断并 end-turn。前端编排器需处理这种情况：

- 后端强制 end-turn 后，SSE 推送 `session.status.idle`（finish = "end-turn" 或 "overflow-truncated"）
- 前端编排器收到 idle 后，无论 finish 原因，都将当前待办标为 `completed`（即使输出被截断）
- 如果连续多条待办都触发 overflow 截断，编排器应提示用户：「context 空间不足，建议新建会话继续」

### 7.4 前端编排器的上下文保护策略

为减少压缩触发频率，前端编排器可采取以下策略：

1. **逐条 prompt 内容精简**：每条 prompt 只包含当前待办内容，不重复之前的待办描述
2. **不构造合并 prompt**：不再将所有待办合并为一条长 prompt（旧架构的做法）
3. **监控压缩事件**：如果 SSE 推送压缩相关事件（如 `session.compaction`），前端可据此判断 context 压力
4. **暂停/恢复机制**：如果检测到频繁压缩，编排器可暂停并提示用户手动决定是否继续

### 7.5 暂不改动压缩管道代码

当前改造范围内，压缩管道（CompactionPipeline、L0TokenEstimatorV2 等）的代码不做改动。原因：
- 压缩管道已自动处理 PRE_CHECK/POST_CHECK/PTL_ERROR 三个入口
- 前端驱动执行只是增加了 prompt 调用次数，每次调用走相同的压缩检测流程
- 唯一需要关注的是前端编排器对 overflow-truncated end-turn 的处理策略