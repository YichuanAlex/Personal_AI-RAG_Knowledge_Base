# Build 自动链排查 — B（前端）

**排查人**：B（前端触发链）  
**会话**：`ses_430c236d5f354f3db216a95a57`  
**日期**：2026-06-01  
**范围**：`plan_exit` SSE → `switchCurrentAgent` → `runBatchExecute` 编排器自动启动

---

## 1. 结论摘要

| 维度 | 判定 | 说明 |
|------|------|------|
| ses_430c 会话证据 | **前端链未触发（无输入）** | 会话内**无 `plan_exit` part**，也无 `plan_enter`；Build 智能体直接 `todo_add`，前端编排器无 SSE 信号可消费 |
| 前端触发链代码 | **基本完整，存在 1 处竞态缺口** | 已修复：`bootstrapHistoricalPlanExitSignals` 未排除 `SessionDataContext` 缓冲键 |
| Build vs 手动 Plan 分支 | **无 Build 专用分支** | 自动执行仅认 `plan_exit` metadata + SSE 实时信号，与 originAgent 是 `build` 还是其他 agent 无关 |
| sessionStorage consumed | **ses_430c 无相关键** | 该会话未产生 plan_exit，不存在误标 consumed |

**与 A/C 分工**：ses_430c 根因在 **LLM/后端未走 plan_enter → plan_exit 自动链**（C 域）；本次前端修复针对「plan_exit 已发生但 bootstrap 误杀 live 信号」的竞态，对 ses_430c 本身无效。

---

## 2. ses_430c 会话数据

### 2.1 会话元数据

- **目录**：`/Users/admin/Documents/agentrt/ihsmdt/mdt-agt`
- **标题**：给出 3 条 pending 简单待办（测试 todo）
- **用户消息 agent**：`build`（`msg_97962721898958`）
- **助手回复 agent**：仍为 `build`（`msg_97962733260666`，`finish=end-turn`）

### 2.2 工具调用（assistant 唯一一轮）

| Part | tool | 关键 metadata |
|------|------|---------------|
| `prt_e7f0714c4001g10Wr46wjS` | `todo_add` | `agent=build`，3 条 todo **`source=skill`** |
| （无） | `plan_enter` | — |
| （无） | `plan_exit` | — |

### 2.3 与预期自动链对比

```
预期：build → plan_enter → plan(todo_add, source=plan) → plan_exit → 切 originAgent=build → 自动执行
实际：build → todo_add(source=skill) → end-turn
```

前端 `extractPlanExitAutoRunSignal` **从未被调用**（无 plan_exit part），`pendingLivePlanExitSignal` 始终为 null，编排器只能显示「开始执行」手动入口。

---

## 3. 前端触发链梳理

### 3.1 信号产生（SSE 实时）

```
useSessionSSE.flush()
  → message.part.updated (plan_exit, status=completed)
  → extractPlanExitAutoRunSignal(messageId, part)
  → SessionPageView.onPlanExitAutoRun
  → SessionDataContext.triggerPlanExitAutoRun
```

`extractPlanExitAutoRunSignal` 条件（`planExitAutoRun.ts`）：

- `tool === "plan_exit"` 且 `status !== running/error`
- `metadata.autoSwitch === true`
- `metadata.autoExecutePlanTodos === true` **或** `metadata.trigger === "plan_exit"`
- `targetAgent` 取自 `originAgent` / `agent`

参考成功会话 `ses_b686379da8f248ee88089afbcd` 的 plan_exit metadata：

```json
{
  "autoSwitch": true,
  "originAgent": "build",
  "autoExecutePlanTodos": true,
  "trigger": "plan_exit"
}
```

### 3.2 信号消费（DockLite / 编排器）

```
SessionTodoDockLite 挂载
  → useTodoBatchExecution()
  → registerPlanExitAutoRun(onLivePlanExitSignal)
  → flushBufferedPlanExitAutoRun(sessionId)   // Dock 未挂载时补回放
  → registerPlanExitHistoryLoaded(bootstrapHistoricalPlanExitSignals)

onLivePlanExitSignal(signal):
  1. switchCurrentAgent(originAgent)     // SessionPageView → selectedAgent
  2. pendingLivePlanExitSignal = signal
  3. shouldAutoStart() → consumePlanExitSignal → runBatchExecute()

shouldAutoStart 门禁（全部满足才自动执行）：
  - pendingLivePlanExitSignal 存在且未 consumed
  - 非 orchestratorRunning / orchestratorFinishedOnce
  - session 非 busy（idle 后 onAgentIdle 重试）
  - 当前 agent 非 plan（plan_exit 后应已 switch）
  - canExecute / sendSinglePrompt 可用
  - todos 含 source=plan|skill 的可执行项
```

### 3.3 idle 推进

```
session.status idle / message.updated end-turn
  → SessionPageView.triggerOrchestratorIdle
  → SessionTodoDockLite.onAgentIdle
  → shouldAutoStart（补触发）或 advanceToNext（逐条执行）
```

### 3.4 历史 vs 实时隔离

| 来源 | 行为 |
|------|------|
| SSE 实时 plan_exit | 写入 `pendingLivePlanExitSignal` 或 buffer，可触发自动执行 |
| API 历史 plan_exit | `bootstrapHistoricalPlanExitSignals` 一律标记 consumed（刷新不重跑） |
| sessionStorage | 键 `agentrt:todo-plan-exit-consumed:{sessionId}` 持久化已消费键 |

---

## 4. 发现的问题与修复

### 4.1 【已修复】bootstrap 未保护 Context 缓冲键

**现象**：近期修复用 `pendingLivePlanExitSignal.key` 防止 bootstrap 误杀 live 信号，但当：

1. plan_exit SSE 到达时 **Dock 未挂载**（`hasSessionTodos=false`，todo 尚未入库）  
2. 信号进入 `SessionDataContext.bufferedLivePlanExitBySession`  
3. `notifyPlanExitHistoryLoaded` / `registerPlanExitHistoryLoaded` 触发 bootstrap  
4. 此时 `pendingLivePlanExitSignal` 仍为 null（尚未 `flushBuffered`）  
5. 历史扫描含同一 plan_exit 键 → **被误标 consumed**  
6. 随后 Dock 挂载 flush → `onLivePlanExitSignal` 发现已 consumed → **自动执行丢失**

**修复**（最小 diff）：

1. `SessionDataContext` 新增 `peekBufferedPlanExitAutoRunKey(sessionId)`  
2. `bootstrapHistoricalPlanExitSignals` 合并保护键：`pendingLive + buffered`  
3. `applyHistoricalPlanExitConsumption` 第三参改为 `protectedLiveKeys: Iterable<string>`

**涉及文件**：

- `chatmsg/src/session/planExitAutoRun.ts`
- `chatmsg/src/session/SessionDataContext.ts`
- `chatmsg/src/session/useTodoBatchExecution.ts`
- `chatmsg/test/plan-mode.regression.test.ts`（+2 回归用例）

### 4.2 【已修复】plan_exit 切 agent 未同步 picker

`onSwitchCurrentAgent` 仅更新 `selectedAgent`，未同步 `deps.local.agent`，导致输入区 picker 仍显示 plan 而编排器 `getCurrentAgentName` 已是 build。

**修复**：`SessionPageView.vue` 中 `onSwitchCurrentAgent` 增加 `deps.local.agent.set(agent)`。

### 4.3 【非前端 / 非本次】ses_430c 无 plan_exit

该会话 LLM 在 Build 下直接 `todo_add`，未调用 `plan_enter`/`plan_exit`。前端无法凭空触发自动链，需 C 排查 Build prompt/skill 是否仍要求复杂任务走 plan 模式。

---

## 5. Build 模式 vs 手动 Plan（前端视角）

| 场景 | plan_exit metadata | 前端行为 |
|------|-------------------|----------|
| Build → plan_enter → … → plan_exit | `autoSwitch=true`, `autoExecutePlanTodos=true`, `originAgent=build` | SSE 信号 → 切 build → 自动 `runBatchExecute` |
| 用户手动切 plan → todo_add | 无 plan_exit（后端隐藏工具） | 仅「开始执行 / 继续执行」按钮 |
| 误调 plan_exit（无 originAgent） | `autoSwitch=false`, `autoExecutePlanTodos=false` | `extractPlanExitAutoRunSignal` 返回 null |

前端**没有** `agent === 'build'` 专用分支；Build 自动链完全依赖后端 emit 的 plan_exit metadata。

---

## 6. sessionStorage consumed 检查

- 键格式：`agentrt:todo-plan-exit-consumed:ses_430c236d5f354f3db216a95a57`
- ses_430c **无 plan_exit**，正常不应写入 consumed 键
- 误标场景：bootstrap 在 live/buffer 键未受保护时提前 consumed（见 §4.1，已修复）
- 刷新页面后历史 plan_exit 被 consumed 是**设计行为**（避免重复自动执行）

---

## 7. 回归测试

```bash
cd agentrt/chatmsg && npm test -- test/plan-mode.regression.test.ts
```

结果：**11 passed**（含新增 buffer 键保护用例）

---

## 8. 建议 A/C 跟进项

| 负责 | 项 |
|------|-----|
| **C** | ses_430c：Build agent 为何未调 `plan_enter`？`TodoAddTool` 在 build 下打 `source=skill` 是否符合预期？ |
| **A** | E2E：完整 prompt「先 plan_enter，3 条 pending，再 plan_exit」复现；DevTools 观察 `plan_exit` SSE 后 Dock 是否「执行中 1/N」 |
| **B** | 若 plan_exit 已发生仍不执行：查 DevTools → Application → sessionStorage consumed 键；Network → `POST .../todo/execute_async` |

---

## 9. 附录：关键代码锚点

| 文件 | 职责 |
|------|------|
| `useSessionSSE.ts` L73-80 | SSE 实时解析 plan_exit |
| `SessionDataContext.ts` L257-274 | buffer + flush + peek |
| `useTodoBatchExecution.ts` L255-328 | bootstrap / shouldAutoStart / onLivePlanExitSignal |
| `SessionPageView.vue` L288-292, L399-401 | switchAgent + 桥接 triggerPlanExitAutoRun |
| `SessionTodoDockLite.vue` L22-44 | 挂载编排器、注册 idle |
