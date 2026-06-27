# 自动化（Job 管理）UI Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** 将 frontend 自动化页从 Mock 改为真实 Job 管理（列表 + 编辑弹窗），REST 经 backend `/api/automations` 调用 agt2java `JobApi`，DB/Disk 双模式行为一致。

**Architecture:** agt2java 新增 `JobDialogOperations` + 扩展 `JobApi`（两实现对称）；`JobScheduleTool` 复用同一套 upsert 逻辑；backend `AutomationService` 仅依赖 `JobApiHolder.INSTANCE`；frontend 通过 `automationApi.ts` 访问 backend。

**Tech Stack:** Java 17、Spring Boot 3.4、MyBatis（DB Job）、DiskJobStore（Disk Job）、Vue 3 + TypeScript、Vitest/JUnit 5。

**Spec:** [`../specs/2026-06-25-automation-job-ui-design.md`](../specs/2026-06-25-automation-job-ui-design.md)

---

## 文件结构总览

| 路径 | 职责 |
|------|------|
| `agt2java/.../base/api/DialogJobSpec.java` | upsert 入参 DTO |
| `agt2java/.../tools/job/JobDialogOperations.java` | scope/buildDef/schedule 共享逻辑 |
| `agt2java/.../base/api/JobApi.java` | 扩展接口方法 |
| `agt2java/.../base/api/JobApiImpl.java` | DB 实现 |
| `agt2java/.../base/api/DiskJobApiImpl.java` | Disk 实现 |
| `agt2java/.../base/mapper/JobTodoMapper.java` | 新增 listByJobKey / countFinished |
| `agt2java/.../tools/job/JobScheduleTool.java` | 改为委托 JobDialogOperations |
| `agt2java/.../test/.../JobDialogOperationsTest.java` | 纯逻辑单测 |
| `agt2java/.../test/.../JobApiDialogDiskTest.java` | Disk 集成单测 |
| `agt2java/.../test/.../JobApiDialogDbTest.java` | DB mock 单测 |
| `backend/.../modules/automation/*` | Controller + Service + DTO |
| `frontend/src/api/automationApi.ts` | HTTP 客户端 |
| `frontend/src/composables/useAutomationList.ts` | 列表状态 |
| `frontend/src/components/automation/AutomationEditorModal.vue` | 新建/编辑弹窗 |
| `frontend/src/components/automation/automationSchedule.ts` | cron ↔ UI |

---

## Phase P0 — agt2java JobApi 双模式扩展

### Task 1: JobTodoMapper 全状态查询

**Files:**
- Modify: `agt2java/src/main/java/com/winning/ihs/agentrt/base/mapper/JobTodoMapper.java`
- Test: `agt2java/src/test/java/com/winning/ihs/agentrt/base/api/JobApiDialogDbTest.java`（Task 5 创建）

- [ ] **Step 1: 在 JobTodoMapper 追加 SQL**

```java
@Select("SELECT * FROM agentrt_job_todo WHERE job_key = #{jobKey} ORDER BY created_at DESC LIMIT #{limit}")
@ResultMap("jobTodoMap")
List<JobTodo> listByJobKey(@Param("jobKey") String jobKey, @Param("limit") int limit);

@Select("SELECT COUNT(*) FROM agentrt_job_todo WHERE job_key = #{jobKey} " +
        "AND status IN ('completed','failed','killed','timeout')")
int countFinishedByJobKey(@Param("jobKey") String jobKey);
```

- [ ] **Step 2: 编译**

Run: `cd agt2java && mvn -q compile`
Expected: BUILD SUCCESS

---

### Task 2: 修正 JobApiImpl.listDefs

**Files:**
- Modify: `agt2java/src/main/java/com/winning/ihs/agentrt/base/api/JobApiImpl.java`
- Modify: `agt2java/src/test/java/com/winning/ihs/agentrt/base/action/JobControllerTest.java`（若 mock 了 listDue）

- [ ] **Step 1: 替换 listDefs 实现**

```java
@Override
public List<JobDef> listDefs(String scope) {
    if (scope == null || scope.isBlank()) {
        // 无 scope 时返回空列表（避免全表扫描）；dialog 列表走 listDialogDefs
        return List.of();
    }
    return MapperHolder.INSTANCE.jobDefMapper.listByScope(scope, 500);
}
```

- [ ] **Step 2: 追加 listAllTodosByJobKey**

```java
@Override
public List<JobTodo> listAllTodosByJobKey(String jobKey) {
    if (jobKey == null || jobKey.isBlank()) return List.of();
    return MapperHolder.INSTANCE.jobTodoMapper.listByJobKey(jobKey, 200);
}
```

- [ ] **Step 3: 运行现有 Job 相关测试**

Run: `cd agt2java && mvn -Dtest=JobControllerTest,JobScheduleToolTest -q test`
Expected: PASS（若有失败，更新 mock：`when(defMapper.listByScope(...))` 替代 `listDue`）

---

### Task 3: DialogJobSpec + JobDialogOperations

**Files:**
- Create: `agt2java/src/main/java/com/winning/ihs/agentrt/base/api/DialogJobSpec.java`
- Create: `agt2java/src/main/java/com/winning/ihs/agentrt/tools/job/JobDialogOperations.java`
- Create: `agt2java/src/test/java/com/winning/ihs/agentrt/tools/job/JobDialogOperationsTest.java`

- [ ] **Step 1: 写失败测试 — scope 与 jobKey**

```java
@Test
void buildDialogDefUsesAgentWorkspaceRootScope() {
    DialogJobSpec spec = new DialogJobSpec();
    spec.setName("daily-novel");
    spec.setDisplayName("每日小说");
    spec.setAgent("build");
    spec.setPrompt("写下一章");
    spec.setWorkspaceDirectory("/Users/kami/tmp/linxi_ws");
    spec.setScheduleMode(DialogJobSpec.ScheduleMode.CRON);
    spec.setCronExpr("0 40 17 * * ?");
    spec.setEnabled(true);

    JobDef def = JobDialogOperations.buildDialogDef(spec, scope -> {
        if ("build".equals(spec.getAgent())) {
            return "workspace:/Users/kami/tmp/linxi_ws";
        }
        return "workspace:" + spec.getWorkspaceDirectory();
    });

    assertThat(def.getSource()).isEqualTo("dialog");
    assertThat(def.getHandler()).isEqualTo("prompt.run");
    assertThat(def.getScope()).isEqualTo("workspace:/Users/kami/tmp/linxi_ws");
    assertThat(def.getJobKey()).isEqualTo("dialog:workspace:/Users/kami/tmp/linxi_ws:daily-novel");
    assertThat(def.getTriggerExpr()).isEqualTo("0 40 17 * * ?");
    assertThat(def.getNextFireAt()).isGreaterThan(System.currentTimeMillis() - 60_000);
}
```

- [ ] **Step 2: 运行测试确认 FAIL**

Run: `cd agt2java && mvn -Dtest=JobDialogOperationsTest -q test`
Expected: FAIL（类不存在）

- [ ] **Step 3: 实现 DialogJobSpec**

```java
package com.winning.ihs.agentrt.base.api;

public class DialogJobSpec {
    public enum ScheduleMode { CRON, INTERVAL, ONCE }

    private String name;
    private String displayName;
    private String agent;
    private String prompt;
    private String workspaceDirectory;
    private ScheduleMode scheduleMode = ScheduleMode.CRON;
    private String cronExpr;
    private String intervalExpr; // e.g. "30m"
    private Long onceAtMs;
    private Boolean enabled = true;
    private String origin; // "ui" | "conversation"

    // getters/setters ...
}
```

- [ ] **Step 4: 实现 JobDialogOperations 核心方法**

```java
public final class JobDialogOperations {
    private JobDialogOperations() {}

    public static List<String> visibleScopes(String workspaceDirectory,
            java.util.function.Function<String, String> agentScopeResolver) {
        LinkedHashSet<String> scopes = new LinkedHashSet<>();
        scopes.add("workspace:" + Path.of(workspaceDirectory).toAbsolutePath().normalize());
        if (AgentService.INSTANCE != null) {
            for (Agent agent : AgentService.INSTANCE.listAgents()) {
                String scope = agentScopeResolver.apply(agent.name());
                if (scope != null && !scope.isBlank()) {
                    scopes.add(scope);
                }
            }
        }
        return new ArrayList<>(scopes);
    }

    public static JobDef buildDialogDef(DialogJobSpec spec,
            java.util.function.Function<String, String> agentScopeResolver) {
        String agent = spec.getAgent() != null && !spec.getAgent().isBlank()
                ? spec.getAgent().trim()
                : AgentRTProp.INSTANCE.getDefaultAgent();
        String scope = agentScopeResolver.apply(agent);
        String jobKey = JobKey.of("dialog", scope, spec.getName().trim()).canonical();
        // 填充 JobDef 字段：source/handler/runMode/trigger/paramsJson/enabled/...
        // paramsJson 含 agent、prompt、可选 _origin
        // nextFireAt = JobNextFireSupport.initialNextFire(def, now)
        return def;
    }

    public static boolean isDialog(JobDef def) {
        return def != null && "dialog".equals(def.getSource());
    }

    public static JobTodo pickLatest(List<JobTodo> todos) {
        return todos.stream()
                .max(Comparator.comparingLong(t -> t.getFinishedAt() > 0 ? t.getFinishedAt() : t.getCreatedAt()))
                .orElse(null);
    }

    public static int countFinished(List<JobTodo> todos) {
        return (int) todos.stream().filter(t -> isTerminal(t.getStatus())).count();
    }

    private static boolean isTerminal(String status) {
        return "completed".equals(status) || "failed".equals(status)
                || "killed".equals(status) || "timeout".equals(status);
    }
}
```

`agentScopeResolver` 注入方式：在 JobApi 实现里用 `(agentName) -> JobToolSupport.jobScopeForAgent(agentName)` 的 directory 版（Task 4 抽 `jobScopeForAgent(agentName, workspaceDirectory)` 到 JobDialogOperations 或 JobToolSupport）。

- [ ] **Step 5: 运行测试 PASS**

Run: `cd agt2java && mvn -Dtest=JobDialogOperationsTest -q test`

---

### Task 4: 扩展 JobApi 接口 + 双实现

**Files:**
- Modify: `agt2java/src/main/java/com/winning/ihs/agentrt/base/api/JobApi.java`
- Modify: `agt2java/src/main/java/com/winning/ihs/agentrt/base/api/JobApiImpl.java`
- Modify: `agt2java/src/main/java/com/winning/ihs/agentrt/base/api/DiskJobApiImpl.java`
- Modify: `agt2java/src/main/java/com/winning/ihs/agentrt/tools/job/JobToolSupport.java`（新增 directory 版 scope 方法）
- Create: `agt2java/src/test/java/com/winning/ihs/agentrt/base/api/JobApiDialogDiskTest.java`

- [ ] **Step 1: JobApi 追加方法**

```java
List<JobTodo> listAllTodosByJobKey(String jobKey);

List<JobDef> listDialogDefs(String workspaceDirectory);

JobDef upsertDialogSchedule(DialogJobSpec spec);

default JobTodo findLatestTodo(String jobKey) {
    return JobDialogOperations.pickLatest(listAllTodosByJobKey(jobKey));
}

default int countFinishedTodos(String jobKey) {
    return JobDialogOperations.countFinished(listAllTodosByJobKey(jobKey));
}
```

- [ ] **Step 2: JobToolSupport 增加显式 directory 版**

```java
public static String workspaceScope(String directory) {
    return "workspace:" + Path.of(directory).toAbsolutePath().normalize();
}

public static String jobScopeForAgent(String agentName, String workspaceDirectory) {
    if (agentName != null && !agentName.isBlank()) {
        Agent runtime = EffectiveAgentResolver.resolveRuntime(agentName);
        String dir = agentWorkspaceDirectory(runtime != null ? runtime.info() : null);
        if (dir != null && !dir.isBlank()) {
            return "workspace:" + dir;
        }
    }
    return workspaceScope(workspaceDirectory);
}

public static List<String> visibleJobScopes(String workspaceDirectory) {
    return JobDialogOperations.visibleScopes(workspaceDirectory,
            agent -> jobScopeForAgent(agent, workspaceDirectory));
}
```

原有无参 `workspaceScope()` / `visibleJobScopes()` 改为委托 `Instance.directory()`，保持对话工具兼容。

- [ ] **Step 3: DiskJobApiImpl 实现**

```java
@Override
public List<JobTodo> listAllTodosByJobKey(String jobKey) {
    if (!storeAvailable()) return List.of();
    return store.listTodosByJobKey(jobKey);
}

@Override
public List<JobDef> listDialogDefs(String workspaceDirectory) {
    if (!storeAvailable() || workspaceDirectory == null || workspaceDirectory.isBlank()) {
        return List.of();
    }
    LinkedHashMap<String, JobDef> merged = new LinkedHashMap<>();
    for (String scope : JobToolSupport.visibleJobScopes(workspaceDirectory)) {
        for (JobDef def : store.listDefsByScope(scope)) {
            if (JobDialogOperations.isDialog(def)) {
                merged.put(def.getJobKey(), def);
            }
        }
    }
    return new ArrayList<>(merged.values());
}

@Override
public JobDef upsertDialogSchedule(DialogJobSpec spec) {
    if (!storeAvailable()) throw new IllegalStateException("DiskJobStore not initialized");
    JobDef def = JobDialogOperations.buildDialogDef(spec,
            agent -> JobToolSupport.jobScopeForAgent(agent, spec.getWorkspaceDirectory()));
    JobDef existing = store.getDefByKey(def.getJobKey());
    if (existing != null) {
        def.setCreatedAt(existing.getCreatedAt());
        def.setVersion(existing.getVersion() + 1);
        if (JobNextFireSupport.shouldPreserveNextFire(existing, def, System.currentTimeMillis())) {
            def.setNextFireAt(existing.getNextFireAt());
        }
    } else {
        def.setVersion(1);
    }
    def.setUpdatedAt(System.currentTimeMillis());
    store.upsertDef(def);
    return def;
}
```

- [ ] **Step 4: JobApiImpl 实现（对称）**

```java
@Override
public List<JobDef> listDialogDefs(String workspaceDirectory) {
    if (workspaceDirectory == null || workspaceDirectory.isBlank()) return List.of();
    LinkedHashMap<String, JobDef> merged = new LinkedHashMap<>();
    for (String scope : JobToolSupport.visibleJobScopes(workspaceDirectory)) {
        for (JobDef def : MapperHolder.INSTANCE.jobDefMapper.listByScope(scope, 500)) {
            if (JobDialogOperations.isDialog(def)) {
                merged.put(def.getJobKey(), def);
            }
        }
    }
    return new ArrayList<>(merged.values());
}

@Override
public JobDef upsertDialogSchedule(DialogJobSpec spec) {
    JobDef def = JobDialogOperations.buildDialogDef(spec,
            agent -> JobToolSupport.jobScopeForAgent(agent, spec.getWorkspaceDirectory()));
    JobDef existing = MapperHolder.INSTANCE.jobDefMapper.getByKey(def.getJobKey());
    if (existing != null) {
        def.setCreatedAt(existing.getCreatedAt());
        def.setVersion(existing.getVersion() + 1);
        if (JobNextFireSupport.shouldPreserveNextFire(existing, def, System.currentTimeMillis())) {
            def.setNextFireAt(existing.getNextFireAt());
        }
    } else {
        def.setVersion(1);
    }
    def.setUpdatedAt(System.currentTimeMillis());
    MapperHolder.INSTANCE.jobDefMapper.upsert(def);
    return def;
}
```

- [ ] **Step 5: DB removeDef 级联删 todo（若尚未实现）**

在 `JobApiImpl.removeDef` 中，delete def 前先 `listAllTodosByJobKey` 并 delete（或新增 `JobTodoMapper.deleteByJobKey`）。Disk 已在 `DiskJobStore.removeDef` 处理。

- [ ] **Step 6: Disk 单测**

```java
@Test
void listDialogDefsIncludesMultiScopeJobs() {
    // scope A: workspace:/tmp/ws  name=job-a
    // scope B: workspace:/tmp/agent-root  name=job-b (模拟 agent workspace_root)
    // listDialogDefs("/tmp/ws") 返回 2 条，均 source=dialog
}
```

Run: `cd agt2java && mvn -Dtest=JobApiDialogDiskTest,JobDialogOperationsTest,DiskJobStoreTest -q test`

- [ ] **Step 7: DB mock 单测 JobApiDialogDbTest**

Mock `JobDefMapper.listByScope` / `JobTodoMapper.listByJobKey`，验证 `listDialogDefs` / `findLatestTodo` / `countFinishedTodos` 与 Disk case 对称。

Run: `cd agt2java && mvn -Dtest=JobApiDialogDbTest -q test`

---

### Task 5: JobScheduleTool 复用 JobDialogOperations

**Files:**
- Modify: `agt2java/src/main/java/com/winning/ihs/agentrt/tools/job/JobScheduleTool.java`
- Test: `agt2java/src/test/java/com/winning/ihs/agentrt/tools/job/JobScheduleToolTest.java`

- [ ] **Step 1: jobSchedule 改为构建 DialogJobSpec + api.upsertDialogSchedule**

```java
DialogJobSpec spec = new DialogJobSpec();
spec.setName(name.trim());
spec.setDisplayName(name.trim());
spec.setAgent(agentName);
spec.setPrompt(prompt);
spec.setWorkspaceDirectory(Instance.directory());
spec.setScheduleMode(DialogJobSpec.ScheduleMode.CRON);
spec.setCronExpr(cron.trim());
spec.setEnabled(wantEnabled);
spec.setOrigin("conversation");

JobDef def = api.upsertDialogSchedule(spec);
```

删除 JobScheduleTool 内联 JobDef 字段赋值逻辑。

- [ ] **Step 2: 运行测试**

Run: `cd agt2java && mvn -Dtest=JobScheduleToolTest -q test`
Expected: PASS

---

## Phase P1 — backend REST

### Task 6: Automation DTO + Service

**Files:**
- Create: `backend/src/main/java/com/winning/ihs/agentic/modules/automation/dto/*.java`
- Create: `backend/src/main/java/com/winning/ihs/agentic/modules/automation/AutomationService.java`
- Create: `backend/src/test/java/com/winning/ihs/agentic/modules/automation/AutomationServiceTest.java`

- [ ] **Step 1: AutomationView 与请求 DTO**

```java
// AutomationView.java — 字段对齐 spec §5.4
public class AutomationView {
    private String jobKey;
    private String name;
    private String displayName;
    private String agent;
    private String prompt;
    private String scope;
    private String scheduleLabel;
    private boolean enabled;
    private long createdAt;
    private long updatedAt;
    private long nextFireAt;
    private int runCount;
    private LastRunView lastRun;
    private String origin;
}
```

`AutomationUpsertRequest` 含：`directory, name, displayName, agent, prompt, scheduleMode, cronExpr, intervalExpr, onceAtMs, enabled`。

- [ ] **Step 2: AutomationService.list**

```java
public List<AutomationView> list(String directory) {
    JobApi api = requireJobApi();
    return api.listDialogDefs(directory).stream()
            .sorted(Comparator.comparingLong(JobDef::getUpdatedAt).reversed())
            .map(def -> toView(def, api))
            .toList();
}

private JobApi requireJobApi() {
    JobApi api = JobApiHolder.INSTANCE;
    if (api == null) {
        throw new AppException(HttpStatus.SERVICE_UNAVAILABLE, "Job scheduling is not enabled");
    }
    return api;
}
```

`toView` 解析 `paramsJson`（agent/prompt/_origin），调用 `api.findLatestTodo` / `api.countFinishedTodos`，`scheduleLabel` 由 `ScheduleLabelFormatter`（backend 内 small util，或前端格式化 — v1 可 backend 返回原始 trigger 字段 + 前端 format）。

- [ ] **Step 3: upsert / enable / delete / trigger / todos 方法**

均委托 `JobApi`，upsert 时 `spec.setOrigin("ui")`。

- [ ] **Step 4: AutomationServiceTest（Mockito mock JobApi）**

验证：`list` 过滤由 JobApi 负责；`upsert` 转 DialogJobSpec；JobApi null 抛 503。

Run: `cd backend && mvn -Dtest=AutomationServiceTest -q test`

---

### Task 7: AgenticAutomationController

**Files:**
- Create: `backend/src/main/java/com/winning/ihs/agentic/modules/automation/AgenticAutomationController.java`

- [ ] **Step 1: Controller**

```java
@RestController
@RequestMapping("/api/automations")
@RequiredArgsConstructor
public class AgenticAutomationController {

    private final AutomationService automationService;

    @PostMapping("/list")
    public ApiResponse<List<AutomationView>> list(@RequestBody AutomationListRequest req) {
        return ApiResponse.ok(automationService.list(req.getDirectory()));
    }

    @PostMapping("/detail")
    public ApiResponse<AutomationView> detail(@RequestBody AutomationDetailRequest req) {
        return ApiResponse.ok(automationService.detail(req.getJobKey(), req.getDirectory()));
    }

    @PostMapping("/upsert")
    public ApiResponse<AutomationView> upsert(@RequestBody AutomationUpsertRequest req) {
        return ApiResponse.ok(automationService.upsert(req));
    }

    @PostMapping("/enable")
    public ApiResponse<Void> enable(@RequestBody AutomationEnableRequest req) {
        automationService.enable(req.getJobKey(), req.isEnabled());
        return ApiResponse.ok(null);
    }

    @PostMapping("/delete")
    public ApiResponse<Void> delete(@RequestBody AutomationDeleteRequest req) {
        automationService.delete(req.getJobKey());
        return ApiResponse.ok(null);
    }

    @PostMapping("/trigger")
    public ApiResponse<Map<String, String>> trigger(@RequestBody AutomationTriggerRequest req) {
        String todoId = automationService.trigger(req.getJobKey());
        return ApiResponse.ok(Map.of("todoId", todoId));
    }

    @PostMapping("/todos")
    public ApiResponse<List<Map<String, Object>>> todos(@RequestBody AutomationTodosRequest req) {
        return ApiResponse.ok(automationService.todos(req.getJobKey(), req.getLimit()));
    }
}
```

- [ ] **Step 2: 编译 backend**

Run: `cd backend && mvn -q compile`
Expected: SUCCESS

- [ ] **Step 3: 手动 smoke（dev profile 已 agentrt.job.enabled=true）**

```bash
curl -s -X POST http://127.0.0.1:5800/api/automations/list \
  -H 'Content-Type: application/json' \
  -d '{"directory":"/Users/kami/tmp/linxi_ws"}' | head -c 500
```

Expected: JSON 含 `daily-novel-chapter` 等 dialog job（若存在）

---

## Phase P2 — frontend 列表

### Task 8: automationApi + types

**Files:**
- Create: `frontend/src/types/automation.ts`
- Create: `frontend/src/api/automationApi.ts`

- [ ] **Step 1: types**

```typescript
export interface AutomationView {
  jobKey: string
  name: string
  displayName: string
  agent: string
  prompt: string
  scope: string
  scheduleLabel: string
  enabled: boolean
  createdAt: number
  updatedAt: number
  nextFireAt: number
  runCount: number
  lastRun?: { status: string; finishedAt?: number; summary?: string }
  origin?: 'ui' | 'conversation'
}
```

- [ ] **Step 2: automationApi**

```typescript
const BASE = '/api/automations'

export async function listAutomations(directory: string): Promise<AutomationView[]> {
  const res = await fetch(`${BASE}/list`, {
    method: 'POST',
    headers: { 'Content-Type': 'application/json' },
    body: JSON.stringify({ directory }),
  })
  if (!res.ok) throw new Error(`list failed: ${res.status}`)
  const json = await res.json()
  return json.data ?? []
}
```

同理实现 `detail` / `upsert` / `enable` / `delete` / `trigger`。

---

### Task 9: useAutomationList + AutomationPage

**Files:**
- Create: `frontend/src/composables/useAutomationList.ts`
- Modify: `frontend/src/components/automation/AutomationPage.vue`
- Modify: `frontend/src/components/automation/AutomationCard.vue`

- [ ] **Step 1: composable**

```typescript
export function useAutomationList() {
  const items = ref<AutomationView[]>([])
  const loading = ref(false)
  const error = ref<string | null>(null)
  const workspaceStore = useWorkspaceStore()

  async function load(force = false) {
    const dir = workspaceStore.activeWorkspace?.path
    if (!dir) { items.value = []; return }
    loading.value = true
    error.value = null
    try {
      items.value = await listAutomations(dir)
    } catch (e) {
      error.value = e instanceof Error ? e.message : '加载失败'
    } finally {
      loading.value = false
    }
  }

  watch(() => workspaceStore.activeWorkspace?.path, () => load(true))

  return { items, loading, error, load, refresh: () => load(true) }
}
```

- [ ] **Step 2: AutomationPage 替换 AUTOMATIONS**

- 移除 `import { AUTOMATIONS } from '@/mock/data'`
- 挂载时 `load()`
- 「新建自动化」打开 Modal（Task 10）
- 空态 / 错误态 UI

- [ ] **Step 3: AutomationCard 接 AutomationView**

Props 改为 `item: AutomationView`；badge 来自 `lastRun`；icon 来自 `enabled`；emit `detail` / `toggle`。

- [ ] **Step 4: 浏览器验收**

1. 启动 backend + frontend dev
2. 打开自动化页，确认出现真实 job（含对话创建的 `daily-novel-chapter`）
3. 切换 workspace 列表刷新

---

## Phase P3 — frontend 编辑弹窗

### Task 10: automationSchedule.ts

**Files:**
- Create: `frontend/src/components/automation/automationSchedule.ts`

- [ ] **Step 1: 实现 format / parse**

```typescript
export type ScheduleMode = 'cron' | 'interval' | 'once'

export function dailyCron(hour: number, minute: number): string {
  return `0 ${minute} ${hour} * * ?`
}

export function formatSchedule(def: Pick<AutomationView, 'scheduleLabel'> & {
  triggerType?: string; triggerExpr?: string
}): string { /* 每天 17:40 / 每 30 分钟 */ }

export function toUpsertSchedule(form: ScheduleForm): {
  scheduleMode: string; cronExpr?: string; intervalExpr?: string; onceAtMs?: number
} { /* ... */ }
```

- [ ] **Step 2: 单元测试（可选 vitest）**

Run: `cd frontend && npm test -- automationSchedule`（若项目已配 vitest）

---

### Task 11: AutomationEditorModal

**Files:**
- Create: `frontend/src/components/automation/AutomationEditorModal.vue`
- Modify: `frontend/src/components/automation/AutomationPage.vue`

- [ ] **Step 1: Modal 结构（参考 CreateAgentModal.vue）**

Props: `show`, `mode: 'create' | 'edit'`, `initial?: AutomationView`  
Emits: `close`, `saved`

表单字段：名称、工作空间只读、提示词、agent select、执行频率 segmented、周期/间隔/单次控件。

Header meta（edit）：`createdAt`、`runCount`、enabled 状态点。

Footer：删除 / 测试运行 / 暂停|恢复 / 取消 / 保存。

- [ ] **Step 2: 保存调用 upsertAutomation**

新建时从 displayName 生成 slug name（`a-z0-9-`）；编辑时 name 不可改。

- [ ] **Step 3: 操作按钮**

- 测试运行 → `triggerAutomation(jobKey)` + toast
- 暂停/恢复 → `enableAutomation(jobKey, !enabled)`
- 删除 → confirm → `deleteAutomation`

- [ ] **Step 4: 浏览器端到端验收**

1. 新建自动化，cron 设为 2 分钟后
2. 列表出现新 job
3. 测试运行 → jobtodo 或日志有 pending
4. 编辑 prompt 保存后再打开详情一致
5. 暂停后 enabled=false

---

## Phase P4 — Polish（可选，v1 可部分跳过）

### Task 12: origin 标签 + 空态优化

- [ ] 卡片副标题对 `origin=conversation` 显示「对话创建」
- [ ] 列表加载 skeleton
- [ ] cron 解析失败时 fallback 显示原始 `triggerExpr`

---

## 验收清单（对齐 Spec §9）

- [ ] Disk：`listDialogDefs` 多 scope、仅 dialog、upsert 写 `jobdef/by-key/`
- [ ] DB：`JobApiImpl` 同上（Mapper mock 或 PG 环境）
- [ ] 对话 `job_schedule` 创建的任务在 UI 列表可见
- [ ] UI 创建的任务可被编辑/暂停/删除/测试运行
- [ ] backend 无 DB/Disk 分支代码
- [ ] `agentrt.job.enabled=false` 时 API 返回 503

---

## Spec 覆盖自检

| Spec 章节 | 对应 Task |
|-----------|-----------|
| §3 双模式 | Task 1–4, 6 |
| §4 JobApi 扩展 | Task 2–4 |
| §5 列表 dialog + 多 scope | Task 4, 6, 9 |
| §6 backend REST | Task 6–7 |
| §7 前端 | Task 8–11 |
| §5.4 origin | Task 5, 12 |
| JobScheduleTool 复用 | Task 5 |

---

## 执行方式

Plan 已保存至 [`agt2java/docs/superpowers/plans/2026-06-25-automation-job-ui-plan.md`](2026-06-25-automation-job-ui-plan.md)。

**两种执行方式：**

1. **Subagent-Driven（推荐）** — 每个 Task 派生子 agent，Task 间人工/自动 review  
2. **Inline Execution** — 本会话按 P0→P1→P2→P3 顺序实现，每 Phase 结束 checkpoint

你希望用哪种方式开始？建议从 **Task 1（JobTodoMapper）** 起。
