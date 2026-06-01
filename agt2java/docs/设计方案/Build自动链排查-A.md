# Build 自动链排查报告（负责人 A）

**会话**：`ses_430c236d5f354f3db216a95a57`  
**UI**：http://127.0.0.1:3600/session/ses_430c236d5f354f3db216a95a57  
**排查时间**：2026-06-01  
**协作**：B（前端 `chatmsg`）、C（后端 agent/主循环）— 本报告侧重会话证据与 E2E 断点，避免重复改同一文件。

---

## 1. 结论（Executive Summary）

| 项 | 结论 |
|---|---|
| **断点位置** | **步骤 1：LLM 未调用 `plan_enter`**，在 `build` 智能体上直接 `todo_add` 后 `end-turn` |
| **是否前端回归** | **否**（本会话无 `plan_exit` part，编排器无 SSE 信号可消费） |
| **是否后端 plan_exit 故障** | **未触及**（未进入 plan 轮次） |
| **根因类型** | **模型路径选择 + 工具策略缺口**：`build` 允许 `todo_add`，且用户文案含「简单」与 `PlanEnterTool`「简单任务勿调用」一致，模型走捷径 |
| **已做最小修复** | `TodoAddTool`：非 `plan` 智能体拒绝 `todo_add`，错误文案引导 `plan_enter`（见 §6） |

---

## 2. 会话数据（`.run/data` + 日志）

### 2.1 会话元数据

- **目录**：`/Users/admin/Documents/agentrt/ihsmdt/mdt-agt`
- **标题/首条用户意图**：「给出3条 pending 简单的待办…用来测试 todo…要简单」
- **智能体**：全程 `build`（用户消息、助手消息均为 `agent: build`）
- **状态**：`status: 1`，助手轮 `finish: end-turn`

### 2.2 消息与工具链

| 消息 ID | 角色 | agent | finish | 工具调用 |
|---------|------|-------|--------|----------|
| `msg_97962721898958` | user | build | — | — |
| `msg_97962733260666` | assistant | build | end-turn | **仅 `todo_add`**（3 条 pending） |

**未出现**：`plan_enter`、`plan_exit`；无 `agent: plan` 的助手轮。

模型 reasoning（part 文本）：认为任务简单，直接使用 `todo_add`。

### 2.3 Todos

`todo/ses_430c236d5f354f3db216a95a57.json`：3 条 **pending**，`source: skill`（因调用方为 `build`，非 `plan`）。

### 2.4 PlanTransitionStore

本会话 **无** `plan_transition` 持久化记录（未执行 `plan_enter` → 未 `rememberOriginAgent`）。

### 2.5 运行日志（`agentrt.log` 摘录）

```
PromptEntry ... agent=build
=== Tool call: todo_add ===
（无 plan_enter / plan_exit）
Session ... is now idle
```

---

## 3. 预期链路 vs 实际链路

```mermaid
sequenceDiagram
    participant U as User
    participant B as build
    participant P as plan
    participant FE as 前端编排器

    Note over U,FE: 预期（自动链）
    U->>B: 复杂任务
    B->>B: plan_enter
    B->>P: 切换 + 合成轮次
    P->>P: todo_add (plan)
    P->>P: plan_exit
    P->>B: 回切 originAgent
    FE->>FE: SSE plan_exit → auto execute

    Note over U,FE: 本会话实际
    U->>B: 「简单待办测试」
    B->>B: todo_add (skill) 
    B->>B: end-turn
    Note over FE: 无 plan_exit 信号 → 不自动执行
```

---

## 4. 断点定位（四问）

### 4.1 LLM 没调 `plan_enter`？

**是（主断点）。**

- `build` 具备 `plan_enter` 与 `todo_add`（`BuildAgent` tools `allow: *`）。
- `PlanEnterTool` 描述含：**「简单直接的任务」不要调用**；用户强调「简单」「测试 todo」→ 模型判定为简单任务。
- `TodoAddTool` 描述含：**「用户明确要求待办列表」时使用** → 与用户需求字面匹配。
- 对比 **正常样本** `ses_b686379da8f248ee88089afbcd`：用户写明「先进入 plan 模式…plan_exit…执行」，同模型调用了 `plan_enter`。

### 4.2 `plan_enter` 调了但 `plan_exit` 没调？

**不适用**（未进入 plan）。

### 4.3 `plan_exit` 调了但前端没 auto-execute？

**不适用**。

补充（给 B）：当前 `useTodoBatchExecution` 注释明确 **自动执行仅两种入口**：

1. **当次 SSE `plan_exit`**（`autoExecutePlanTodos=true` 且存在 `originAgent`）
2. 用户点击「开始执行 / 继续执行」

`source: skill` 的 `todo_add` **不会**触发自动编排（与旧版 `TodoAddTool` 文案「skill 自动执行」不一致，属设计收敛后的文档/行为差）。

### 4.4 后端 `autoExecuteNudge`？

`ProcessorContext.autoExecuteNudgeCount` **仅有字段，无调用方**；`autoExecuteReminder` 仅见于架构 HTML/文档，**未接入** `SessionProcessor`。非本会话主因，但说明「build 上 todo_add 后后端 nudge 执行」路径当前不存在。

---

## 5. E2E 与环境

| 服务 | 端口 | 状态 |
|------|------|------|
| chatmsg UI | 3600 | HTTP 200（Vite 测试页） |
| agt2java API | 5600 | 会话创建/ prompt 有日志；`/api/session/.../messages` 返回 `Unexpected error`（未阻塞 `.run/data` 取证） |

**复现要点**（与 checklist 场景 A 对齐）：

- 用 **build/dev** + **复杂/明确规划** 文案（如 checklist 中 dev 用例），应出现 `plan_enter → todo_add → plan_exit`。
- 用本会话类 **「简单待办列表」** 文案，在修复前易再现 **仅 `todo_add`**；修复后应出现 **`todo_add` 报错 → 模型改调 `plan_enter`**（依赖模型遵从 tool error）。

未在本轮对 5600 发起长轮询 E2E（避免与 C 并发压测）；证据以已落盘会话 + 日志为准。

---

## 6. Git 近期提交（`agentrt` 仓库）

```
6b7a8b4 / 4d551a6  这是个比较完美的版本了
deb9ccd           refactor(chat): 待办执行与主循环；plan_exit 实时信号
fde7811           （同上 duplicate message）
cd431fa           refactor(config): 运行时根目录
adcc648           feat(plan): 手动/自动 Plan 分离、手动 Plan todo_add 后收束
8164d36           refactor(agent): PlanTransitionStore、plan_exit 仅消费 SSE 自动执行
```

**与本案最相关**：

- **8164d36 / adcc648**：自动链契约改为 **`plan_enter → plan → plan_exit → 前端 SSE`**；削弱/移除了「build 直接 `todo_add` + skill 自动跑」的隐含路径。
- **本会话**：模型仍走旧习惯路径（build 直写 todo），与前端新契约叠加 → **表现为「整条自动链丢失」**。

工作区根目录 `/Users/admin/Documents/agentrt` **非 git 根**；历史以 `agentrt/.git` 为准。

---

## 7. 最小修复（A 侧，后端工具层）

**文件**：`TodoAddTool.java`

**策略**：仅 **`plan` 智能体** 允许 `todo_add`；`build`/`dev` 等调用返回 error，引导 **`plan_enter` → plan 侧 `todo_add` → `plan_exit`**。

**理由**：

1. 与 `规划模式.md` §1.1 自动链定义一致。
2. 与前端「仅 `plan_exit` 触发自动执行」一致，避免 skill 来源 todos 静默挂起。
3. 不改变 B 的 `useTodoBatchExecution.ts`、C 的 `PlanExitTool`（避免冲突）。

**测试**：`TodoAddToolAgentGuardTest`（build 拒绝 / plan 允许）。

**建议 B/C 跟进（不在此 diff）**：

- 同步更新 `TodoAddTool` / SDK 类型注释中「skill 自动执行」过时描述。
- 评估是否在 `PlanEnterTool` 增加：用户提及「待办/todo/计划」时 **优先** `plan_enter`（软约束，守卫为硬约束）。
- `promotePlanTodosToSkill` 仍无调用方（验收报告已记），与 plan_exit 后 todo 来源策略可一并收敛。

---

## 8. 验收建议（修复后）

1. 同会话类 prompt（简单 3 条 todo）在 **build** 下：应先 `plan_enter` 或收到 `todo_add` error 后改调 `plan_enter`。
2. 全链工具序：`plan_enter` →（plan 轮）`todo_add` → `plan_exit`。
3. `plan_exit` metadata：`autoExecutePlanTodos=true`，`originAgent=build`。
4. UI idle 后 Dock「执行中 1/N」或 `POST /todo/execute_async` 日志（C 侧可盯）。

---

## 9. 分工备忘

| 负责人 | 建议动作 |
|--------|----------|
| **A（本报告）** | 会话取证、断点定性、`TodoAddTool` 守卫 |
| **B** | 确认 SSE `plan_exit` 注册/消费、历史 bootstrap 是否误伤当次信号 |
| **C** | `PlanEnterTool` 调度、`PlanResumeHandler` 合成轮、execute_async 与 busy/idle 时序 |

---

*报告人：排查负责人 A*
