---
name: automation-job-ui
description: 自动化页接入真实 Job 管理；REST 在 backend，经 JobApi 访问；DB/Disk 双模式对称扩展
metadata:
  type: project
---

# 自动化（Job 管理）UI 设计 Spec

> 状态：待实现  
> 日期：2026-06-25  
> 范围：`frontend` 自动化页 + `backend` REST + `agt2java` JobApi 扩展

## 1. 背景与目标

### 1.1 现状

| 层级 | 现状 |
|------|------|
| 前端 | `AutomationPage` / `AutomationCard` 使用 `mock/data.ts` 的 `AUTOMATIONS`；「新建自动化」「查看详情」无实现 |
| agt2java | `JobApi` + `JobApiImpl`（DB）/ `DiskJobApiImpl`（Disk）；`job_*` 对话工具可 CRUD；`JobController` 仅有 list/trigger/kill/todo-by-id |
| backend | 无 automation 模块；session/memory 等已采用 `/api/*` + `ApiResponse` 模式 |

### 1.2 目标

1. 自动化列表与编辑弹窗接入 **真实 JobDef / JobTodo**。
2. **REST 写在 backend**（agentrt 为嵌入库，产品面经 `JobApi` 访问）。
3. 列表展示 **所有 `source=dialog` 任务**：对话 `job_schedule` 创建 + UI 创建，且在多 scope 可见（与 `job_list` 一致）。
4. 编辑 UI 参考设计稿（名称、工作空间、提示词、执行频率、暂停/测试/删除等）；**v1 不做**：连接器、生效日期区间、提示词底部工具栏。

### 1.3 非目标（v1）

- `resource`（YAML 扫描）、`builtin` 任务的管理 UI（可 v2 只读展示）。
- 事件触发（「会议结束后」等）。
- `agentrt.job.control-plane` 集群控制面。

---

## 2. 总体架构

```text
frontend
  AutomationPage / AutomationEditorModal
       │
       │  POST /api/automations/*
       ▼
backend  modules/automation/
  AgenticAutomationController
  AutomationService          ← DTO 转换、directory 入参、AutomationView 组装
       │
       │  JobApiHolder.INSTANCE（接口，无 store 分支）
       ▼
agt2java
  JobApiImpl          @ConditionalOnBean(agentrtDataSource)     → PostgreSQL
  DiskJobApiImpl      @ConditionalOnMissingBean(agentrtDataSource) → DiskJobStore JSON
       │
       │  调度（互斥）
       ▼
  DB:   TodoGenerator + JobScheduler + JobExecutor
  Disk: DiskTodoGenerator + StandaloneJobCoordinator
```

**原则**

- frontend **不**直连 `/agentrt/job/*`（可保留作调试）。
- backend **不**写 `instanceof JobApiImpl` / Disk 分支。
- 共享业务规则放在 agt2java **`JobDialogOperations`**（或同名 support 类），两实现只做 I/O。

---

## 3. 双模式（DB / Disk）

### 3.1 激活条件

| 模式 | 实现 | 条件 | 存储 |
|------|------|------|------|
| DB | `JobApiImpl` | 存在 `agentrtDataSource` bean | `agentrt_job_def` / `agentrt_job_todo` |
| Disk | `DiskJobApiImpl` | 无 `agentrtDataSource` | `{agentrt.root-dir}/data/jobdef`、`jobtodo` |

全局入口：`JobApiHolder.INSTANCE`（二者 Spring 互斥，仅一个生效）。

**配置注意**：`agentrt.store=disk` 且未创建 `agentrtDataSource` → Disk；生产 DB 模式两者同时满足时用 DB 实现。backend `AutomationService` 仅检查 `JobApiHolder.INSTANCE != null` 且 `agentrt.job.enabled=true`。

### 3.2 扩展 JobApi 的必守规则

1. **新方法只声明在 `JobApi` 接口**，`JobApiImpl` 与 `DiskJobApiImpl` **都必须实现**（可用 default 方法委托 `JobDialogOperations`，但 I/O 层两实现都要有）。
2. **共享逻辑不复制**：scope 计算、jobKey 构造、JobDef 字段填充、`nextFireAt` 计算 → `JobDialogOperations`（与 `JobScheduleTool` 共用）。
3. **upsert 只写 JobDef**，pending Todo 由各自调度器生成（与 `job_schedule` 一致）：
   - DB：`TodoGenerator` + `JobScheduler`
   - Disk：`DiskTodoGenerator` + `StandaloneJobCoordinator`
4. **单测**：同一套 case 在 Disk（`StorageTestSupport.isolate`）与 DB（Mapper mock 或 PG）各跑一遍。

### 3.3 现有不对称（扩展前先修）

| 方法 | DB 现状 | Disk 现状 | 目标 |
|------|---------|-----------|------|
| `listDefs(scope)` | `listDue(horizon)` 再 filter | `listDefsByScope` | **按 scope 返回全部 JobDef** |
| `listTodosByJobKey` | **仅 pending** | **全状态** | 新增 **`listAllTodosByJobKey`**，两模式均返回全状态 |

自动化「执行历史 / 最近结果 / N 次运行」依赖全状态 Todo，必须在 DB 侧补 `JobTodoMapper.listByJobKey`（或等价 SQL）。

### 3.4 操作语义对齐

| 操作 | DB | Disk | 备注 |
|------|-----|------|------|
| `registerDef` / upsert | `jobDefMapper.upsert` | `store.upsertDef`（by-key 路径） | scope 仅存 JSON 字段 |
| `removeDef` | `deleteByKey` | 删 def + 清全部 todo | DB 需确认/补齐 todo 级联删除 |
| `enableDef` | `updateEnabled` | `store.enableDef` | 一致 |
| `trigger` | insert pending todo | `store.insertTodo` | 测试运行 |
| `killTodo` | update status | update status | running → killed |

---

## 4. JobApi 扩展清单

### 4.1 接口新增 / 调整

```java
public interface JobApi {

    // ── 修正语义 ──
    List<JobDef> listDefs(String scope);  // DB：改为按 scope 查全量，禁止误用 listDue

    List<JobTodo> listAllTodosByJobKey(String jobKey);  // 新增：全状态历史

    // ── dialog / 自动化专用 ──
    /** 可见 scope 内 source=dialog 的任务，jobKey 去重（与 job_list 一致） */
    List<JobDef> listDialogDefs(String workspaceDirectory);

    /** 与 job_schedule 语义一致的 upsert（source=dialog, handler=prompt.run） */
    JobDef upsertDialogSchedule(DialogJobSpec spec);

    JobTodo findLatestTodo(String jobKey);

    int countFinishedTodos(String jobKey);  // completed/failed/killed/timeout
}
```

### 4.2 DialogJobSpec

| 字段 | 说明 |
|------|------|
| `name` | slug，`a-z0-9.-`；编辑时不可改 |
| `displayName` | 展示名 |
| `agent` | 执行智能体 |
| `prompt` | 提示词 |
| `workspaceDirectory` | 当前工作空间绝对路径（**显式入参**，不依赖 `Instance.directory()`） |
| `schedule` | 见 §5.3 |
| `enabled` | 是否启用 |

### 4.3 JobDialogOperations（agt2java 共享类）

职责：

- `visibleScopes(workspaceDirectory)` → `workspace:{dir}` + 各 agent 的 `workspace_root`（对齐 `JobToolSupport.visibleJobScopes`，但 directory 由参数传入）。
- `buildDialogDef(DialogJobSpec)` → 填充 `JobDef`（`source=dialog`、`handler=prompt.run`、`jobKey=dialog:{scope}:{name}`、`paramsJson`、`nextFireAt` 等）。
- `filterDialog(List<JobDef>)` → `source.equals("dialog")`。
- cron / interval / once → `triggerType` + `triggerExpr` + `triggerTz`（默认 `Asia/Shanghai`）。

`JobScheduleTool` 内部改为调用 `JobDialogOperations`，避免 UI 路径与对话路径两套规则。

---

## 5. 数据模型：UI ↔ JobDef

### 5.1 列表范围（已确认）

**显示**：

| 创建方式 | JobDef.source | 列表 |
|----------|---------------|------|
| 自动化 UI upsert | `dialog` | ✅ |
| 对话 `job_schedule` | `dialog` | ✅ |
| dgspace YAML | `resource` | ❌ v1 |
| 内置 memory 等 | `builtin` | ❌ v1 |

查询：`listDialogDefs(directory)` = 多 scope 合并 + `source=dialog` + `jobKey` 去重。  
例如 agent 资料根 `workspace:/Users/.../linxi_ws` 下的 `daily-novel-chapter` 在当前 workspace 视图下也应可见。

### 5.2 表单字段（对齐设计稿）

| UI 字段 | JobDef / 存储 | v1 规则 |
|---------|---------------|---------|
| 名称 | `name` + `displayName` | 编辑时 `name` 不可变 |
| 工作空间 | `scope` | **只读**，显示当前 workspace；值为 `workspace:{绝对路径}` 或 agent 资料根（由 agent 决定 scope，与 job_schedule 一致） |
| 提示词 | `paramsJson.prompt` | 纯 textarea |
| 执行智能体 | `paramsJson.agent` + `agentCode` | 下拉选择 agent |
| 执行频率 · 周期 | `triggerType=cron` + `triggerExpr` | 如每天 21:15 → `0 15 21 * * ?` |
| 执行频率 · 按间隔 | `triggerType=fixed_delay` + `triggerExpr` | 如 `fixed_delay:30m` |
| 执行频率 · 单次 | `triggerType=once` + `nextFireAt` | 单次触发 |
| 运行状态 | `enabled` | 1=运行中，0=已暂停 |
| 创建于 | `createdAt` | 详情 meta |
| N 次运行 | 聚合 Todo | `countFinishedTodos` |
| 最近结果 | `findLatestTodo` | 卡片 badge |
| 连接器 | — | **隐藏** |
| 生效日期区间 | — | **隐藏**（JobDef 无字段，v1 不实现） |

固定字段（表单不展示，服务端写入）：

```text
source=dialog  handler=prompt.run  runMode=GLUE_PROMPT
misfire=IGNORE  block=SERIAL  timeoutSec=3600  maxRetries=1
triggerTz=Asia/Shanghai
```

### 5.3 调度 UI ↔ 存储

| UI | triggerType | triggerExpr 示例 |
|----|-------------|------------------|
| 每天 21:15 | cron | `0 15 21 * * ?` |
| 每 30 分钟 | fixed_delay | `fixed_delay:30m` |
| 单次 | once | `nextFireAt` 由 picker 计算 |

前端 `automationSchedule.ts` 负责可读文案 ↔ 存储字段双向转换；v1 支持「每天+时刻」「每 N 分钟/小时」「单次」即可。

### 5.4 AutomationView（backend 返回 DTO）

```typescript
interface AutomationView {
  jobKey: string
  name: string
  displayName: string
  agent: string
  prompt: string
  scope: string
  scheduleLabel: string       // 「每天 17:40」
  enabled: boolean
  createdAt: number
  updatedAt: number
  nextFireAt: number
  runCount: number
  lastRun?: {
    status: string
    finishedAt?: number
    summary?: string
  }
  origin?: 'ui' | 'conversation'  // 可选：paramsJson._origin，仅展示
}
```

**origin（可选）**：v1 可在 UI upsert 写 `paramsJson._origin=ui`，`job_schedule` 写 `conversation`；不影响调度。

---

## 6. backend REST 设计

### 6.1 模块结构

```text
backend/src/main/java/com/winning/ihs/agentic/modules/automation/
  AgenticAutomationController.java   # /api/automations/*
  AutomationService.java
  dto/
    AutomationListRequest.java       # { directory }
    AutomationDetailRequest.java     # { jobKey, directory }
    AutomationUpsertRequest.java
    AutomationEnableRequest.java
    AutomationDeleteRequest.java
    AutomationTriggerRequest.java
    AutomationTodosRequest.java
    AutomationView.java
```

### 6.2 API 契约

前缀 **`/api/automations`**，响应 **`ApiResponse<T>`**（与 session/memory 一致）。  
写操作请求体带 **`directory`**（当前工作空间根路径，与 `/api/sessions/list` 一致）。

| 方法 | 路径 | 说明 |
|------|------|------|
| `POST` | `/list` | `{ directory }` → `List<AutomationView>` |
| `POST` | `/detail` | `{ jobKey, directory }` → `AutomationView` |
| `POST` | `/upsert` | 新建/更新 → `AutomationView` |
| `POST` | `/enable` | `{ jobKey, enabled, directory }` |
| `POST` | `/delete` | `{ jobKey, directory }` |
| `POST` | `/trigger` | 测试运行 → `{ todoId }` |
| `POST` | `/todos` | `{ jobKey, limit? }` → 执行历史 |

### 6.3 AutomationService 职责

1. 校验 `JobApiHolder.INSTANCE` 可用（否则 503）。
2. 将 `AutomationUpsertRequest` 转为 `DialogJobSpec`，调用 `api.upsertDialogSchedule(spec)`。
3. 列表：`api.listDialogDefs(directory)` → 并行/批量 `findLatestTodo` + `countFinishedTodos` → `AutomationView`。
4. **不**包含 DB/Disk 分支逻辑。

### 6.4 性能（可选 Phase 1.5）

列表 N 条 job 各查 lastRun 可能 N+1。后续可在 `JobApi` 增加 `listDialogDefsWithSummary(directory)` 聚合接口；v1 可接受 job 数量 ≤20 时并行请求。

---

## 7. 前端设计

### 7.1 文件结构

```text
frontend/src/
  api/automationApi.ts
  composables/useAutomationList.ts
  types/automation.ts
  components/automation/
    AutomationPage.vue              # 改：真实数据
    AutomationCard.vue              # 改：jobKey、状态、操作
    AutomationEditorModal.vue       # 新：新建/编辑（对齐设计稿）
    automationSchedule.ts           # cron/interval 转换
```

### 7.2 列表页

- 挂载 / 切换 workspace 时 `POST /api/automations/list`。
- 空态、加载失败重试。
- 卡片：标题、agent·调度、最近结果 badge、运行/暂停 icon、「查看详情」。

### 7.3 编辑弹窗（对齐设计稿）

**Header**：新建/编辑标题；编辑时展示创建于、运行次数、状态点。

**表单**：名称、工作空间（只读 tag）、提示词 textarea、执行智能体 select、执行频率 segmented（周期/按间隔/单次）。

**Footer**：

| 按钮 | 行为 |
|------|------|
| 删除 | 确认 → `/delete` |
| 测试运行 | `/trigger` |
| 暂停/恢复 | `/enable` |
| 取消 | 关闭 |
| 保存 | `/upsert` |

样式参考 `CreateAgentModal.vue`。

### 7.4 与设计稿差异（v1 intentional）

- 无提示词底部工具栏（Auto/技能/召唤专家/权限）。
- 工作空间单选只读，非多选 tag。
- 无连接器、无生效日期区间。

---

## 8. agt2java JobController

现有 `/agentrt/job/*` **不扩展**为产品主路径；保留调试/兼容。产品能力经 backend + JobApi 提供。

---

## 9. 测试计划

| 层级 | 内容 |
|------|------|
| `JobDialogOperationsTest` | scope、jobKey、cron、nextFireAt 纯逻辑 |
| `JobApiDialogDiskTest` | Disk + isolate；list/upsert/enable/delete/trigger/history |
| `JobApiDialogDbTest` | Mapper mock 或 PG；同上 case |
| `AutomationServiceTest` | mock JobApi；DTO 转换 |
| 集成 | backend 启 dev profile；frontend 列表 + 保存 + 对话 job_schedule 任务可见 |

**双模式必测 case**：

- `listDialogDefs` 多 scope 去重、仅 dialog。
- upsert 后 Disk 查 `jobdef/by-key/` / DB 查表。
- 对话创建的任务出现在 UI 列表。
- enable / remove / trigger / lastRun / runCount。

---

## 10. 实现分期

| 阶段 | 内容 |
|------|------|
| **P0 agt2java** | 修 `listDefs`/`listTodos` 语义；`JobDialogOperations`；扩展 `JobApi`；`JobScheduleTool` 复用；双模式单测 |
| **P1 backend** | `AutomationService` + `AgenticAutomationController` + 单测 |
| **P2 frontend 列表** | `automationApi` + `useAutomationList` + 卡片 |
| **P3 frontend 弹窗** | 新建/编辑/保存/暂停/删除/测试运行 |
| **P4 polish** | origin 标签、cron 高级、list 聚合优化、空态/错误态 |

---

## 11. 依赖与开关

| 配置 | 说明 |
|------|------|
| `agentrt.job.enabled=true` | 必须；否则 JobApi 不装配 |
| `agentrt.store` | disk / db；决定 JobApi 实现，Automation 两模式均支持 |
| frontend vite proxy | `/api` → backend（已有） |

---

## 12. 决策记录

| 决策 | 选择 | 原因 |
|------|------|------|
| REST 位置 | backend `/api/automations` | agentrt 嵌入，产品面经 JobApi |
| 列表范围 | 全部 `source=dialog` + 多 scope | 对话与 UI 创建均要可见 |
| 连接器 / 生效日期 | v1 不做 | 无后端字段 / 调度不支持 |
| YAML/builtin 任务 | v1 不展示 | 避免误删内置任务 |
| JobApi 扩展 | 接口 + 共享 Operations + 双实现对称 | DB/Disk 行为一致 |

---

## 13. 参考

- 模型：`agt2java/.../base/model/JobDef.java`
- 对话工具：`JobScheduleTool.java`、`JobListTool.java`、`JobToolSupport.java`
- Disk 存储：`DiskJobStore.java`、`DiskTodoGenerator.java`
- DB 调度：`TodoGenerator.java`、`JobScheduler.java`
- 前端 Mock：`frontend/src/mock/data.ts`（`AUTOMATIONS`）
- 任务调度设计：`docinfos/设计方案/任务调度.md`
