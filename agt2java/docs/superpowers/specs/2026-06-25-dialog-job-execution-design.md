---
name: dialog-job-execution
description: dialog 定时任务执行机制优化 — 并发、AgentRTApi 入口、SUSPEND、会话可见性、run/session 生命周期
metadata:
  type: project
---

# Dialog 任务执行机制设计 Spec

> 状态：设计草稿（待评审）  
> 日期：2026-06-25  
> 范围：`agt2java` job 执行链 + `JobDialogOperations` + backend `AutomationService` + frontend 执行记录/会话跳转  
> 关联：[自动化 UI Spec](./2026-06-25-automation-job-ui-design.md)

## 1. 背景与问题

### 1.1 现状摘要

| 环节 | 现状 | 问题 |
|------|------|------|
| Disk 调度 | `StandaloneJobCoordinator` 每 tick `listClaimable(now, 1)`，**同步**跑完才返回 | 多任务到点只能排队；tick 线程被长任务占满 |
| 进 loop | `HeadlessPromptRunner` → `ChatService.promptSyntheticUser` | 与 `AgentRTApi` 分叉；job 层无 busy/idle 回调 |
| SUSPEND | loop 遇人机交互挂起，job 线程仍可能判「结束」 | 无人 resume → 半成品 + 状态不一致 |
| 执行记录 | 终态才写 `_runHistory`；旧任务仅有 `_lastRun` | 展开列表空；进行中不可见 |
| 会话 | `ses_job_<todoId>` 消息在磁盘，synthetic 用户气泡 UI 不展示 | 点进会话难以理解「这次任务在干什么」 |
| 同 job 多次跑 | 已按 todoId 派生 sessionId | 规则未文档化；session 元数据/标题不友好 |

### 1.2 设计目标

1. **可配置的跨 job 并发**，默认保守（本机 Disk = 1），结构与 DB 模式 `JobExecutor` 对齐。
2. **统一 prompt 入口**：job 层委托 `AgentRTApi`，保留 job 同步语义（超时、summary、recordExecution）。
3. **明确的 SUSPEND 策略**，自动化场景默认不允许「等人填表」悬而未决。
4. **执行记录与 session 一一对应、可读可跳转**（含 running 态）。
5. **同一 jobKey 每次执行独立 session**，历史 run 不混在一个会话里。

### 1.3 非目标（本 spec）

- 改 `chatmsg` 源码（Java 侧 metadata + SSE 协议对齐即可；frontend 自有会话页可单独演进）。
- 集群多实例 job 路由（沿用现有 DB `RouteSelector`；Disk 单进程）。
- 事件触发、resource/builtin job UI。

---

## 2. 核心概念

```text
JobDef (jobKey 固定，如 dialog:workspace:/path/ws:automation-xxx)
  │
  │  调度 fire
  ▼
JobTodo (每次执行一条，id = job_<uuid> 或 job_std_...)
  │  todoId ──deterministic──► sessionId = ses_job_<todoId 去前缀截 22>
  │
  │  claim → run → terminal
  ▼
_runHistory[] 条目 { todoId, sessionId, status, fireAt, startedAt, finishedAt, summary, ... }
  │
  └──► message/{sessionId}/  完整对话与工具轨迹（审计源）
```

**不变量**

- **1 Todo = 1 Run = 1 Session**（同 jobKey 多次执行 **永远新建** `ses_job_*`，不 reuse）。
- **sessionId 由 todoId 确定性推导**（与 `HeadlessPromptRunner.jobSessionId` 一致，frontend `jobSessionId()` 保持同算法）。
- **JobDef 是任务定义；Run 是某次 Todo 的执行实例**。

---

## 3. 并发执行设计

### 3.1 并发策略（评审结论）

| 层级 | 配置 | 默认 | 说明 |
|------|------|------|------|
| **L1 同 jobKey** | `JobDef.blockStrategy` | `SERIAL` | 同一任务定义不叠跑（已有） |
| **L2 全局任务线程池** | `agentrt.job.executor.*` | 见下 | **所有 job（含 dialog）共用一个 `JobExecutor` 线程池** |

**评审拍板**

- **不用** workspace 级 Semaphore 作为默认限流（原 L3 过保守）。
- Disk / DB **统一**为：`runnerTick` 只负责 generate + claim，`JobExecutor` 线程池异步 `runOne`。
- 并发上限 = 线程池 `maxThreads` + `queueCapacity`（与 DB 模式同一套 `JobProperties.Executor`），**不再单独设 `max-concurrent-dialog`**（避免双控）。
- 同 workspace 多任务并行若踩文件，由 LLM/工具层处理冲突；必要时以后再加可选 `max-concurrent-per-workspace`（默认 **0 = 关闭**）。

`blockStrategy` 语义（已有，dialog 默认 SERIAL）：

| 值 | 同 jobKey 行为 |
|----|----------------|
| `SERIAL` | 有 active Todo → 不生成新 Todo |
| `DISCARD_LATER` | 到点但仍在跑 → 跳过本次 |
| `COVER_EARLY` | 新 fire 将 running mark killed，再跑新的 |

### 3.2 Standalone（Disk）执行模型改造

**现状**

```text
@Scheduled runnerTick
  generateDueTodos
  listClaimable(now, 1)
  executeOne()  ──同步阻塞──► HeadlessPromptRunner (Future.get 最多 timeoutSec)
```

**目标**

```text
@Scheduled runnerTick          （轻量，不阻塞）
  generateDueTodos
  listClaimable(now, claimBatchSize)
  for each todo: jobExecutorPool.trySubmit(executeOneAsync)

jobExecutorPool                 （ThreadPoolExecutor，配置见下）
  claimTodo
  DialogJobPromptRunner.runSync(...)   // 见 §4
  recordExecution + deleteTodo
```

配置（复用现有 `JobProperties.Executor`，Disk 与 DB 对齐）：

```yaml
agentrt.job.executor:
  core-threads: 5
  max-threads: 8
  queue-capacity: 100
  claim-batch-size: 10
  # max-concurrent-per-workspace: 0   # 可选，默认 0 = 不限制
```

**并发准入**

1. `runnerTick` 每轮 claim 最多 `claimBatchSize` 条 pending Todo。
2. 每条 submit 到 **同一** `JobExecutor` 线程池；池满则 CallerRuns 或队列排队。
3. **不**在 workspace 维度默认限流。

### 3.3 与 MainLoop 的关系

- MainLoop 互斥 **per sessionId**；不同 Todo 的 `ses_job_*` **互不阻塞**。
- 并行风险在 **共享 workspace 文件 / MCP / LLM 配额**；默认可并行，靠池大小控总量。

### 3.4 时序（两任务同到点，maxConcurrent=2，不同 workspace）

```mermaid
sequenceDiagram
  participant Tick as runnerTick
  participant Pool as jobExecutorPool
  participant A as Job A (todo_a)
  participant B as Job B (todo_b)
  participant ML as MainLoop

  Tick->>Pool: submit execute(todo_a)
  Tick->>Pool: submit execute(todo_b)
  par
    Pool->>A: claim + runSync
    A->>ML: ses_job_a
  and
    Pool->>B: claim + runSync
    B->>ML: ses_job_b
  end
  ML-->>A: completed
  ML-->>B: completed
  Pool->>Pool: recordExecution + deleteTodo
```

---

## 4. Prompt 入口：AgentRTApi 统一

### 4.1 原则

- **MainLoop 只有一条**；优化的是 **job 外壳**，不是换推理引擎。
- Job 层 **必须同步知道结束**（Todo 终态、超时、summary），不能裸用 fire-and-forget。

### 4.2 新组件：`DialogJobPromptRunner`

职责（替代 `HeadlessPromptRunner` 的主体逻辑，或由其委托）：

```java
JobResult runSync(JobDef def, JobTodo todo, String agent, String prompt) {
  String sessionId = jobSessionId(todo.getId());
  String workspace = resolveWorkspaceDirectory(def, agent);
  CompletableFuture<JobCompletion> done = new CompletableFuture<>();

  ChatStateCallback cb = new ChatStateCallback() {
    void onIdle(sid) { done.complete(success(sid)); }
    void onError(sid, err) { done.complete(fail(err)); }
    // onBusy → 可选 recordExecution(running)
  };

  JobExecutionContextBinder.runWithContext(def, agent, sessionId, () -> {
    AgentRTApi.INSTANCE.promptAsyncSynthetic(
        sessionId, prompt, agent, null, null,
        workspace, "usr_system", null, cb);
    return null;
  });

  try {
    JobCompletion c = done.get(def.getTimeoutSec(), SECONDS);
    return c.toJobResult(sessionId);
  } catch (TimeoutException e) {
    AgentRTApi.INSTANCE.abort(sessionId);
    return JobResult.fail("timeout after " + def.getTimeoutSec() + "s");
  }
}
```

**保留 / 迁移**

| 能力 | 归属 |
|------|------|
| workspace / dgspace 绑定 | `JobExecutionContextBinder`（runWithContext 外层） |
| prompt + MainLoop | `AgentRTApi` → `ChatService` |
| 超时 abort | `DialogJobPromptRunner` |
| summary 抽取 | `DialogJobPromptRunner`（复用现有 `extractSummary`） |
| `JobResult` | 返回给 `PromptRunJobHandler` / Coordinator |

`HeadlessPromptRunner`：**v1 可保留类名，内部改为委托 `DialogJobPromptRunner`**，减少调用方改动。

### 4.3 相对直接 `ChatService` 的收益

| 点 | 说明 |
|----|------|
| 入口统一 | embedded backend、未来其他宿主与 job 同路径 |
| 生命周期 | `onBusy` → 写 `_runHistory` running；`onIdle/onError` → 终态 |
| 并行 | 与 `AgentRTApi` 线程池模型一致；job 池在其上控并发 |
| 可测试 | mock `AgentRTApi` + callback 即可单测 job 层 |

---

## 5. 禁止进入 SUSPEND（评审结论：声明式，非事后判 fail/partial）

### 5.1 问题

MainLoop 遇 `await_surface` / `question` 等 → `MainTurnResult.SUSPEND` → loop 退出。  
自动化 **不应进入 SUSPEND**；应 **事先声明**「无人值守模式」，让工具返回可恢复错误，**由 LLM 自行改策略继续推理**（换工具、跳过交互、直接给出结论）。

### 5.2 设计原则（替代原 fail/partial/wait 枚举）

| 原则 | 说明 |
|------|------|
| **预防优于补救** | 不在 run 结束后才用 `suspendPolicy` 判 failed/partial |
| **声明 executionMode** | run 开始时写入上下文：`automation` + `allowSuspend=false` |
| **工具不挂起** | 交互类工具在 automation 下 **不返回 `__suspend`**，返回结构化错误 |
| **LLM 继续 loop** | 错误进 tool result → 同一 MainLoop 继续下一步，直到正常结束或步数/超时 |
| **兜底** | 若仍出现 SUSPEND（漏网）→ 终态 `failed`，summary「不应挂起交互」 |

### 5.3 上下文声明（三处一致）

```json
{
  "executionMode": "automation",
  "allowSuspend": false,
  "jobKey": "...",
  "todoId": "..."
}
```

| 注入点 | 作用 |
|--------|------|
| `RequestCtx` / ThreadLocal | `ToolCallExecutor`、Interact 工具可读 |
| synthetic user `part.metadata` | 审计、UI 任务卡 |
| **extraSystemPrompt**（job run 专用） | 明确告知模型：不得调用需用户填表/点按钮的工具；若需选择请自行假设并继续 |

### 5.4 工具层行为（v1 必做）

对 `SUSPEND_CAPABLE_TOOLS`（`question`、`await_surface`、`display_surface`、`todo_orchestrate` 等）：

- 当 `allowSuspend=false`：不创建 InteractRequest / 不返回 `__suspend`
- 返回例如：`{"error":"AUTOMATION_NO_INTERACT","message":"无人值守任务不能等待用户交互，请改用其他方式完成"}`  
- `ToolCallExecutor.isSuspendResult` → **false** → loop **CONTINUE**

正常聊天路径 `allowSuspend` 缺省或为 `true`，行为不变。

### 5.5 不再采用（原草稿）

- ~~`_suspendPolicy`: fail / partial / wait~~  
- ~~`wait` + ResumeWorker 续跑 Todo~~（v2 若产品要「半自动」再单独立项）

---

## 6. 会话可见性

### 6.1 目标体验

- **执行记录只出现在自动化页**：展开某条自动化 → 看到历次 run → 点进该次 session。
- **侧边栏会话列表不展示 job 会话**（`ses_job_*`）；避免与日常聊天会话混在一起。
- 从执行记录点进 session 后，能看懂：**哪条自动化、哪次触发、任务指令是什么**，而不是「空会话只有 assistant 在说话」。

### 6.2 Synthetic 用户消息展示策略

| 字段 | 值 | 作用 |
|------|-----|------|
| `part.synthetic` | `true` | 保持（模型可见） |
| `part.metadata.display` | `"automation_task"` | UI 识别为「任务指令卡」 |
| `part.metadata.jobKey` | | 跳转回自动化详情 |
| `part.metadata.todoId` | | 关联 run |
| `part.metadata.triggerMode` | manual / once / cron | 展示触发方式 |
| `part.metadata.displayName` | JobDef.displayName | 标题 |

**UI 行为（frontend / 会话页约定，不改 chatmsg 时的最小方案）**

- 不展示为普通用户气泡；展示 **折叠卡片**：「自动化任务 · {displayName} · {触发方式} · {时间}」，展开见 prompt 全文。
- 若宿主仅为 frontend 自有 Session 页：按 metadata 渲染即可。

### 6.3 Job 会话与侧边栏隔离（评审结论）

**产品规则**

| 入口 | 是否展示 job 会话 |
|------|-------------------|
| 自动化列表 → 展开执行记录 | ✅ **唯一浏览入口** |
| 侧边栏 / `GET /session` 列表 | ❌ **不展示** |
| 执行记录 deep link 打开 session 页 | ✅（`sessionId` + `?dir=` + `from=automation`） |

**存储策略（不为侧边栏建索引）**

- **Disk**：继续 **message-only**（`.run/data/message/ses_job_*/`）；**不**为 sidebar 单独写 session 文件。
- **DB**：若 `ensureJobSession` 仍 insert 行，须带 `data.automationRun=true`（或约定 `id` 前缀 `ses_job_`），供列表 **过滤**。
- run 的 `sessionId`、`workspaceDirectory` 以 **`_runHistory` + active Todo** 为准；跳转不依赖 session 列表。

**会话页可读性（P1，仍需要）**

- synthetic user metadata（§6.2）+ 可选 `MessageService` 侧 session 标题 hint（仅 deep link 页用，不进 sidebar）。
- 从自动化进入时，session 页顶栏可用 query/`runHistory` 展示：`{displayName} · {触发方式} · {时间}`，**不必**依赖 session 表 title。

**侧边栏过滤（实现约定，P1 frontend 或 backend 二选一）**

```text
排除：sessionId.startsWith("ses_job_")
  或 session.data.automationRun == true
```

frontend `useSessionList` / backend `SessionService.list*` 至少一处过滤即可（推荐 **backend 统一过滤**，chatmsg 若直连 agentrt 也受益）。

### 6.4 执行记录 API 与 session 关系

`POST /api/automations/runs` 返回 `AutomationRunView`：

| 字段 | 来源 |
|------|------|
| `todoId` | Todo 或 `_runHistory` |
| `sessionId` | `jobSessionId(todoId)` |
| `status` | pending / running / completed / failed / suspended / timeout |
| `fireAt`, `startedAt`, `finishedAt` | Todo 或 history |
| `summary` | 终态 summary |
| `workspaceDirectory` | 供前端 `?dir=` 跳转 |

**listRuns 合并顺序**

1. 内存/磁盘 **active Todo**（pending + running）→ 实时态  
2. **`_runHistory`**（JobDef.paramsJson）→ 终态与 suspended  
3. **回填**：仅有 `_lastRun` 且无 history → 合成 1 条（兼容旧数据）  
4. ~~扫描 message 目录~~：**v1 不做**（todoId 已在 history 时足够；扫描成本高且难关联 jobKey）

### 6.5 recordExecution 生命周期

| 时机 | 动作 |
|------|------|
| **claim 后 / onBusy** | `appendRunHistory(..., status=running, startedAt=now)` |
| **onIdle 成功** | update `completed`, `finishedAt`, `summary` |
| **onError / timeout / suspend** | update 对应终态 + error/summary |
| **deleteTodo 前** | 确保 history 已写入（终态 Todo 仍删文件） |

`_runHistory` 条目 schema（扩展）：

```json
{
  "todoId": "job_abc...",
  "sessionId": "ses_job_abc...",
  "status": "running",
  "triggerMode": "once",
  "fireAt": 1782463140000,
  "startedAt": 1782463141000,
  "finishedAt": null,
  "summary": null,
  "errorMessage": null,
  "suspendPolicy": "fail"
}
```

---

## 7. 同一 jobKey 多次执行与 Session 生命周期

### 7.1 规则（明确写死）

| 问题 | 决策 |
|------|------|
| 同 jobKey 第 N 次跑，session 用哪个？ | **每次新 Todo → 新 `ses_job_*`**，绝不复用旧 session |
| sessionId 算法 | `ses_job_` + `todoId.replace("job_", "").substring(0, 22)` |
| 旧 session 是否删除？ | **不删**；message 目录长期保留作审计（可后续 archival job） |
| 周期任务第 2 次跑 | 新 Todo、新 session、新 history 条目；**会话内不继承**上次 MainLoop 上下文 |
| 用户手动「测试运行」 | 新 Todo（`triggerMode=manual`），同样新 session |

### 7.2 与 SERIAL 的关系

- SERIAL 保证 **同一时刻** 同 jobKey 只有一个 active Todo。
- 多次执行是 **时间上串行、数据上隔离**（多个 session 并列挂在 `_runHistory`）。

### 7.3 跳转与返回

- 链接：`/session/{sessionId}?dir={workspace}&from=automation&jobKey={...}`（frontend 已实现 `from=automation` 返回栏，保持）。
- 返回自动化列表时 **展开对应 jobKey 的执行记录**（可选 UX：query `expandJobKey`）。

---

## 8. 端到端流程（目标态）

```mermaid
flowchart TB
  subgraph schedule [调度]
    TG[DiskTodoGenerator / TodoGenerator]
    Tick[runnerTick 轻量]
    Pool[jobExecutorPool]
  end

  subgraph run [单次 Run]
    Claim[claimTodo]
    RecStart[recordExecution running]
    DJP[DialogJobPromptRunner.runSync]
    API[AgentRTApi.promptAsyncSynthetic]
    ML[MainLoopRunner]
    RecEnd[recordExecution terminal]
    Del[deleteTodo]
  end

  TG --> Tick
  Tick --> Pool
  Pool --> Claim
  Claim --> RecStart
  RecStart --> DJP
  DJP --> API
  API --> ML
  ML -->|tool needs interact| Tools[allowSuspend=false 返回错误]
  Tools --> ML
  ML -->|仍 SUSPEND 兜底| Fail[failed]
  ML -->|complete| Ok[completed]
  Fail --> RecEnd
  Ok --> RecEnd
  RecEnd --> Del
```

---

## 9. 配置与 API 变更摘要

### 9.1 配置

| 键 | 默认 | 说明 |
|----|------|------|
| `agentrt.job.executor.*` | 同 DB 默认 | 全局唯一线程池 |
| `agentrt.job.executor.max-concurrent-per-workspace` | `0` | 可选，默认关闭 |
| `RequestCtx.allowSuspend` | job run = `false` | 见 §5 |

### 9.2 JobDialogOperations

- `recordExecution`：支持 **running 更新**（按 todoId upsert history 条目，已有 `removeIf todoId equals`）。
- 新增 `beginExecution(def, todo)` / `finishExecution(def, todo, status, summary)` 或扩展现有方法。
- synthetic metadata 构建：`buildExecutionMetadata(def, todo)`。

### 9.3 backend AutomationService

- `listRuns`：合并 active Todo + history + `_lastRun` 回填。
- `AutomationRunView`：增加 `suspendPolicy`、`workspaceDirectory`（若缺）。

### 9.4 frontend（小改）

- `runStatusLabel`：增加 `suspended` → 「需人工」。
- 会话页（若自有）：识别 `metadata.display=automation_task` 渲染任务卡。

---

## 10. 迁移与兼容

| 场景 | 处理 |
|------|------|
| 仅有 `_lastRun`、无 `_runHistory` | `listRuns` 合成 1 条；sessionId 若未知则不填或按 legacy todo 查 message |
| 旧 run 已完成、Todo 已删 | 依赖 `_runHistory` 回填；**无法恢复则仅显示 lastRun 摘要** |
| 升级后新 run | 完整 running → terminal 两阶段 history |

---

## 11. 分阶段实施

| 阶段 | 内容 | 验收 |
|------|------|------|
| **P0** | `recordExecution` running + terminal；`listRuns` 回填；`allowSuspend=false` + 工具不挂起 | 执行记录可见；自动化不 SUSPEND |
| **P1** | `DialogJobPromptRunner` + AgentRTApi；任务卡 metadata；**sidebar 过滤 ses_job_** | 自动化展开可看 run；侧边栏无 job 会话 |
| **P2** | Standalone 改用 **统一 JobExecutor 线程池** + claimBatch | 多任务并行由池容量决定 |

---

## 12. 评审结论与曾待澄清问题

| # | 结论 |
|---|------|
| **1 并发** | workspace 限流过保守；**所有任务共用一个 JobExecutor 总线程池**，不设默认 workspace 上限 |
| **2 SUSPEND** | **声明 `allowSuspend=false`**，工具层禁止挂起，LLM 见错误自行调整；不做 fail/partial/wait 策略枚举 |
| **3 session 可见性** | **侧边栏不显示 job 会话**；仅自动化执行记录入口 + deep link（见下方白话） |
| **4 partial** | **不做**；与 #2 一体，预防 SUSPEND 后无需「部分成功」分支 |

### 问题 3 白话（session 要不要进侧边栏）

- 跑 job 时，对话在 `message/ses_job_xxx/`，执行记录在自动化 `_runHistory`。
- 原问题：要不要写 session 表，让 **侧边栏会话列表** 也能看到这次 run？
- **决策（更新）**：**不要**。侧边栏只显示用户正常聊天会话；job run **只在自动化列表展开后**出现，点「查看会话」再 deep link 打开。
- 因此 **无需** 为 sidebar 建 session 索引；Disk 保持 message-only 即可。若 DB 已有 session 行，列表 API **过滤掉** `ses_job_*`。

### 问题 4 白话（partial 是什么）

- 原草稿设想：若 LLM 还是进了 SUSPEND，有两种收尾——标 **失败**，或标 **部分成功**（completed 但摘要写「需人工跟进」）。
- 你已选 **不让进 SUSPEND**，LLM 自己换做法，则 **不需要** partial 这种折中；万一仍 SUSPEND，统一 **failed** 即可。

---

## 13. 参考代码（现状）

| 模块 | 路径 |
|------|------|
| Disk 调度 | `job/standalone/StandaloneJobCoordinator.java` |
| DB 线程池 | `job/execute/JobExecutor.java` |
| Headless 入口 | `job/execute/HeadlessPromptRunner.java` |
| AgentRTApi | `base/api/AgentRTApi.java`, `AgentRTApiImpl.java` |
| 执行记录 | `tools/job/JobDialogOperations.java` |
| MainLoop | `chat/loop/MainLoopRunner.java` |
| SUSPEND | `chat/loop/MainTurnRouter.java`, `SessionProcessor.java` |
