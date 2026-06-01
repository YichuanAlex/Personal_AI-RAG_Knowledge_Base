# Build 自动规划链排查报告（负责人 C：后端 / Agent）

| 项 | 值 |
|---|---|
| 会话 | `ses_430c236d5f354f3db216a95a57` |
| 智能体 | `build` |
| 模型 | `glm-5.1` / `wxp-dashscope` |
| 排查时间 | 2026-06-01 |
| 分工 | A：前端 SSE / 编排器；B：Dock / 消费键；**C：本报告（Agent 配置、工具、主循环）** |

---

## 1. 结论摘要

| 问题 | 结论 |
|------|------|
| LLM 是否收到应调 `plan_enter` 的指令？ | **基本未收到**。`BuildAgent` 的 `prompt` 为空，系统提示走 provider 通用模板 + `TodoAddTool`/`PlanEnterTool` 工具描述；后者明确写「简单任务不要调 `plan_enter`」。 |
| 是否只 `todo_add` 没 `plan_enter`？ | **是**。日志与 part 数据仅 1 次 `todo_add`，无 `plan_enter`/`plan_exit`。 |
| 工具执行是否失败？ | **否**。`todo_add` 成功，`source=skill`，无异常栈。 |
| `plan_exit` metadata 能否到 SSE？ | **链路正常**（`PlanExitTool` → `ToolResultHandler.handleResult` → part.state.metadata）；本会话**未调用**故无信号。 |
| 根因归类 | **Agent 提示缺失 + 工具描述与用户话术叠加**，使模型将「3 条简单 pending 待办」判为 straightforward；非 `PlanExitTool`/SSE 实现故障。 |

**已做最小修复（C 范围）**：为 `BuildAgent` 补充中英文 identity prompt（规划链三步）；强化 `PlanEnterTool.prompt()` 中「多条 pending + 后续执行 → 先 plan_enter」条款。

---

## 2. 会话 `ses_430c` 实证

### 2.1 用户输入

```text
给出3条pending 简单的待办，我只要是用来测试todo 的，待办不要复杂，要简单。
```

### 2.2 模型推理（reasoning part）

```text
The user wants 3 simple pending todos for testing purposes. This is straightforward -
I'll use the todo_add tool to create 3 simple test todos.
```

### 2.3 工具调用序列（日志）

```text
PromptEntry ... agent=build
=== Tool call: todo_add === effectiveSessionId=ses_430c236d5f354f3db216a95a57
Turn result: CONTINUE → Terminal assistant already completed, stop main loop
```

**无** `plan_enter`、`plan_exit`、`Async todo execute`。

### 2.4 持久化结果

| 字段 | 值 |
|------|-----|
| `todo_add` 次数 | 1 |
| 待办 `source` | `skill`（build 上直接写入，非 plan） |
| `PlanTransitionStore` | 无 `originAgent`（未 `plan_enter`） |
| `finish` | `end-turn`（单轮结束） |

---

## 3. Agent 配置与 Prompt 排查

### 3.1 `BuildAgent`（修复前）

- `PROMPT_EN` / `PROMPT_ZH` 均为 **空字符串**。
- `SystemPromptBuilder.buildIdentitySegment()` 在 agent prompt 为空时回退到 **provider 通用提示**，不含规划链约束。
- 注释写「question 和 plan_enter 显式 allow」，但 **allow 为 `*`**，未在 identity 层引导调用顺序。

### 3.2 `PlanAgent`

- 已写明：`plan_enter` 自动链路完成后可 `plan_exit`；手动 plan 禁止误调 `plan_exit`。
- **仅当模型先进入 plan 才生效**；build 未 `plan_enter` 时整条 plan agent 提示不可见。

### 3.3 `InsertReminders`

- 类存在，但 **Java 主循环未调用** `InsertReminders.insertReminders()`。
- `LLMLoopTurn` 仅实现 `insertAgentSwitchReminder`（智能体切换时注入），**非 plan 执行提醒**。
- 注释「Full plan-mode workflow reminders will be added when plan mode is fully supported」— 规划工作流提醒未接入。

### 3.4 工具层描述（影响 LLM 决策）

| 工具 | 与本次会话相关的描述 |
|------|----------------------|
| `PlanEnterTool` | 「简单直接的任务」→ **不要**调用 |
| `TodoAddTool` | 「用户明确要求待办列表」→ **要**用；「skill 来源由前端编排器自动执行」 |

模型在 build 上选择 **直接 `todo_add`**，与上述描述一致，属于 **按当前文档的理性行为**，不是工具注册或权限问题。

### 3.5 工作区 `AGENTS.md`

- 会话 `cwd`：`/Users/admin/Documents/agentrt/ihsmdt/mdt-agt`
- 内容为 MDT coordinator 业务规则，**无** `plan_enter` / 规划链说明。

---

## 4. 后端实现链路（代码审查）

### 4.1 `PlanEnterTool`

- `planEnter()`：`PlanTransitionStore.rememberOriginAgent(sessionID, currentAgent)`，返回 `__suspend: true`，异步 `promptSyntheticUser(..., "plan", ...)`。
- 单元测试：`PlanEnterToolTest` 通过。

### 4.2 `PlanExitTool` 与 metadata

自动链路 metadata（有 `originAgent` 时）：

```java
metadata.put("autoSwitch", true);
metadata.put("agent", originAgent);
metadata.put("originAgent", originAgent);
metadata.put("autoExecutePlanTodos", true);
metadata.put("requiresManualExecution", false);
metadata.put("trigger", "plan_exit");
```

- `PlanExitToolTest`：5/5 通过。
- 完成态经 `ToolInvoker` → `ToolResultHandler.handleResult(..., metadata, ...)` 写入 `part.state.metadata`，**可供 SSE `part.updated` 消费**（与 A 侧 `extractPlanExitAutoRunSignal` 字段对齐）。

### 4.3 `SessionProcessor` / `PlanTurnGuard`

- `SessionProcessor` 注释：**已移除**执行期 `autoExecuteReminder`、批量执行 nudge（见 `docs/architecture/plan.md` §2.8）。
- 保留：手动 plan + `todo_add` 后立即 `end-turn`；**`enteredViaPlanEnter`** 时纯文本收束 → `todoDeliverableReminder` nudge。
- `PlanTurnGuard`：**无** `shouldNudgeForAutoExecute`（已删）；执行推动完全依赖前端 `plan_exit` 信号或用户点击。

### 4.4 `LLMLoopTurn`

- 手动 plan：从 `enabledTools` **移除 `plan_exit`**（无 `originAgent` 时）。
- `enteredViaPlanEnter` 且 plan 未 `todo_add`：追加 `PlanTurnGuard.todoDeliverableReminder`（UserMessage nudge）。

### 4.5 `MainLoopRunner`

- `plan_enter` SUSPEND 后由 `PlanEnterTool.scheduleAutoSwitch` 拉起 plan 轮次。
- 本会话无 SUSPEND，主循环一步结束。

### 4.6 `TodoAddTool`

```java
String source = ("plan".equalsIgnoreCase(agentName)) ? "plan" : "skill";
```

- build 直接 `todo_add` → `source=skill`。
- 文档写 skill 待办由前端编排器自动执行，但 **当前编排器自动入口仅 `plan_exit` SSE**（见 §5），存在产品语义与实现差异。

### 4.7 `ChatController.execute_async`

- 端点正常；依赖前端在 `plan_exit` 或手动「开始执行」后调用。
- 本会话无调用记录。

---

## 5. 与前端职责边界（供 A/B 对照）

| 自动执行入口 | 实现位置 | 本会话 |
|--------------|----------|--------|
| `plan_exit` + `autoExecutePlanTodos=true` | `useTodoBatchExecution.shouldAutoStart()` | 未触发（无 `plan_exit`） |
| 用户点击「开始执行 / 继续执行」 | 同上 `runBatchExecute()` | 待用户操作 |
| build 直接 `todo_add`（`source=skill`） | **无** 独立 SSE 信号；`TodoAddTool` 文案仍写「自动执行」 | 未自动跑 |

**C 侧结论**：自动链断在 **第一步（LLM 未 `plan_enter`）**；即便修复 prompt，仍需 A 确认 `plan_exit` 完成后编排器是否拉起（历史会话已验证的链路不变）。

---

## 6. 与「以前会自动」的差异说明

根据 `docs/architecture/plan.md` 与 `SessionProcessor` 现状：

1. **后端 `autoExecuteReminder` nudge 已删除** — build 在 `todo_add` 后不会再被 SessionProcessor 注入「请自动执行」类 UserMessage。
2. **前端编排器收敛为仅消费实时 `plan_exit`** — 避免刷新重复执行；与「skill 来源自动执行」的旧文案不完全一致。
3. **`BuildAgent` 长期无 identity prompt** — 非 plan 执行智能体没有「必须先 plan_enter」的硬约束。

因此「Build 不再自动 plan_enter/plan_exit」在本次会话中 **主要是模型策略 + Agent 配置**，而非 `PlanExitTool` metadata 或 SSE 管道损坏。

---

## 7. 修复说明（最小 diff，C 已提交）

| 文件 | 变更 |
|------|------|
| `BuildAgent.java` | 补充 `PROMPT_ZH` / `PROMPT_EN`：明确 plan_enter → plan → todo_add → plan_exit 三步；限制 build 直接 `todo_add` 的适用场景。 |
| `PlanEnterTool.java` | `prompt()` 中英文：多条 pending + 后续执行、进入 plan 模式 → **必须先** `plan_enter`；保留「仅快速测试 todo」例外。 |

**未改动（有意留给 A/B 或后续）**：

- `InsertReminders` 接入主循环（需评估与 synthetic part 的交互）。
- `SessionProcessor` 恢复非 plan 的 `autoExecute` nudge（与 architecture/plan 决策冲突，需产品确认）。
- 前端：skill 来源 `todo_add` 后是否应自动跑（与 `plan_exit` 双轨）。

---

## 8. 复测建议

### 8.1 场景 A（完整自动链，修复后）

用户话术应 **避免** 单独强调「简单 / 不要复杂」，否则模型仍可能走 `PlanEnterTool` 的「简单任务」例外。推荐：

```text
请先进入 plan 模式，给出 3 条 pending 简单待办，然后 plan_exit 退出并执行。仅用于测试 todo。
```

期望：

1. `=== Tool call: plan_enter ===`
2. plan 智能体 `todo_add`，`source=plan`
3. `=== Tool call: plan_exit ===`，metadata 含 `autoExecutePlanTodos=true`, `originAgent=build`
4. A 侧：SSE idle 后编排器 `execute_async`

### 8.2 场景 B（本会话原话术，修复后）

原话「简单待办测试」可能仍直接 `todo_add`（符合工具「简单 / 快速测试」例外）。若产品要求 **凡多条 pending 必走 plan**，需再收紧 `PlanEnterTool` 的「不要调用」条款或增加服务端启发式（超出本次最小 diff）。

### 8.3 静态检查

```bash
cd agentrt/agt2java
mvn -q -Dtest=PlanEnterToolTest,PlanExitToolTest,PlanTurnGuardTest test
```

---

## 9. 分工回传

| 负责人 | 本会话相关项 | 状态 |
|--------|--------------|------|
| **C** | Agent prompt、`PlanEnterTool` 描述、工具/metadata/主循环审查 | ✅ 本文 + 代码修复 |
| **A** | `plan_exit` SSE → `onLivePlanExitSignal` → `execute_async` | 待复测（本会话无信号） |
| **B** | Dock 按钮、消费键、skill 来源是否应显示「开始执行」 | 待确认与 `TodoAddTool` 文案一致性 |

---

## 10. 关键代码索引

| 组件 | 路径 |
|------|------|
| Build 定义 | `core/agents/BuildAgent.java` |
| Plan 进入/退出 | `tools/agent/PlanEnterTool.java`, `PlanExitTool.java` |
| 主循环 | `chat/loop/MainLoopRunner.java`, `LLMLoopTurn.java`, `SessionProcessor.java` |
| Plan 守卫 | `chat/loop/PlanTurnGuard.java` |
| 待办写入 | `tools/agent/TodoAddTool.java` |
| 异步执行 API | `base/action/ChatController.java` `#executeTodoAsync` |
| 前端信号解析 | `chatmsg/src/session/planExitAutoRun.ts` |
| 需求口径 | `docs/设计方案/规划模式.md` |
