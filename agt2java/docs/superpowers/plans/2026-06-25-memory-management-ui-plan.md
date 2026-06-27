# 记忆管理 UI Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** 将 frontend 记忆页从 Mock 改为真实 Memory 管理（列表 + 筛选 + 创建/编辑 + 归档/删除），REST 经 backend `/api/memories` 调用 agt2java `MemoryApi`；**不读 SQLite mapper**。

**Architecture:** agt2java 新增 `MemoryApiHolder` + `MemoryManagementSupport`（可见范围合并、筛选、View 字段推导）；backend `MemoryManagementService` 仅依赖 `MemoryApiHolder.INSTANCE`；frontend 通过 `memoryApi.ts` + composables 访问 backend。

**Tech Stack:** Java 17、Spring Boot 3.4、DiskMemoryStore / PgMemoryStore、Vue 3 + TypeScript、JUnit 5 / Vitest（可选）。

**Spec:** [`../specs/2026-06-25-memory-management-ui-design.md`](../specs/2026-06-25-memory-management-ui-design.md)

**已确认决策（spec §2）：**

1. 列表 = 用户层全局记忆 + 当前工作空间 scope 记忆（任意 ws 下均可见 3 类全局记忆）。
2. 主操作 = 归档；物理删除在「更多」菜单 + 二次确认。
3. 数据源仅 agt2java store。

---

## 文件结构总览

| 路径 | 职责 |
|------|------|
| `agt2java/.../base/api/MemoryApiHolder.java` | 全局持有者（仿 JobApiHolder） |
| `agt2java/.../base/api/MemoryApi.java` | 扩展 listVisible / restoreById |
| `agt2java/.../base/api/MemoryApiImpl.java` | 委托 MemoryService + Support |
| `agt2java/.../tools/mem/MemoryManagementSupport.java` | scope 合并、筛选、summary、toView 字段 |
| `agt2java/.../tools/mem/MemoryListQuery.java` | 列表查询 DTO |
| `agt2java/.../test/.../MemoryManagementSupportTest.java` | 纯逻辑单测 |
| `backend/.../modules/memory/MemoryManagementService.java` | 新建，替代 SQLite CRUD |
| `backend/.../modules/memory/dto/*.java` | MemoryView、请求 DTO |
| `backend/.../modules/memory/AgenticMemoryController.java` | 改造路由与 DTO |
| `backend/.../test/.../MemoryManagementServiceTest.java` | mock MemoryApi |
| `frontend/src/types/memory.ts` | 类型定义 |
| `frontend/src/api/memoryApi.ts` | HTTP 客户端 |
| `frontend/src/components/memory/memoryMeta.ts` | 页签/类型/时效/挂载常量 |
| `frontend/src/composables/useMemoryList.ts` | 列表 + 筛选 + 页签联动 |
| `frontend/src/composables/useMemoryForm.ts` | 创建/编辑表单 schema |
| `frontend/src/components/memory/MemoryEditorModal.vue` | 弹窗 |
| `frontend/src/components/memory/MemoryTypeBadge.vue` | 类型 badge |
| `frontend/src/components/memory/MemoriesPage.vue` | 主页面（从 more/ 迁入或 re-export） |

**废弃/不动：** `backend/.../memory/mapper/AgenticMemoryMapper.java` 写路径不再调用；可保留文件不删。

---

## Phase P0 — agt2java 扩展 + backend 列表/创建 + 前端列表

### Task 1: MemoryApiHolder

**Files:**
- Create: `agt2java/src/main/java/com/winning/ihs/agentrt/base/api/MemoryApiHolder.java`
- Modify: `agt2java/src/main/java/com/winning/ihs/agentrt/base/api/MemoryApiImpl.java`

- [ ] **Step 1: 新增 Holder**

```java
public class MemoryApiHolder {
    public static volatile MemoryApi INSTANCE;
}
```

- [ ] **Step 2: MemoryApiImpl 构造器赋值**

```java
public MemoryApiImpl() { MemoryApiHolder.INSTANCE = this; }
```

- [ ] **Step 3: 编译**

Run: `cd agt2java && mvn -q compile`

---

### Task 2: MemoryListQuery + MemoryManagementSupport

**Files:**
- Create: `agt2java/src/main/java/com/winning/ihs/agentrt/tools/mem/MemoryListQuery.java`
- Create: `agt2java/src/main/java/com/winning/ihs/agentrt/tools/mem/MemoryManagementSupport.java`
- Create: `agt2java/src/test/java/com/winning/ihs/agentrt/tools/mem/MemoryManagementSupportTest.java`

- [ ] **Step 1: MemoryListQuery 字段**

```java
public class MemoryListQuery {
    private String keyword;
    private MemoryType type;           // null = all types
    private DurationFilter duration;   // ALL, LONG, SHORT
    private MountFilter mount;         // ALL, GLOBAL, WORKSPACE
    private MemoryStatus status;       // null/ACTIVE default
    private int page = 1;
    private int size = 50;
}
```

- [ ] **Step 2: 写失败测试 — 可见范围合并**

```java
@Test
void listVisibleMergesGlobalUserLevelAndWorkspaceScoped() {
    // mock 两条：scope="" IDENTITY + scope="wspace:foo" PROJECT_JOURNAL
    // assert 合并后 2 条、按 updatedAt DESC
}
```

- [ ] **Step 3: 实现 collectVisibleMemories**

逻辑：

```text
userId = 默认 "usr_default"（与 MemoryController 一致，backend 可透传）
wsScope = MemoryWorkspaceScope.resolve(null, directory)
global = store.findActiveByScope(userId, "", 500)  // 仅 IDENTITY/PREFERENCE/PRACTICE
workspace = store.findActiveByScope(userId, wsScope, 500)  // ws 层类型
merge by id → apply filters → sort updatedAt DESC → page slice
```

- [ ] **Step 4: 实现 applyFilters**

| 筛选 | 规则 |
|------|------|
| `type` | memoryType 相等 |
| `duration LONG` | `type.isLongTerm()` |
| `duration SHORT` | `type.isShortTerm()` |
| `mount GLOBAL` | `workspaceScope` 为空 |
| `mount WORKSPACE` | `workspaceScope` 等于 wsScope |
| `keyword` | content 忽略大小写 contains |

- [ ] **Step 5: 实现 buildSummary**

返回 `totalCount`, `globalCount`, `workspaceCount`, `longTermCount`, `byType` map。

- [ ] **Step 6: 实现 deriveSummary(content)** — 普通截断 40 字；PORTRAIT →「项目画像 · N 章」

Run: `cd agt2java && mvn -Dtest=MemoryManagementSupportTest -q test`

---

### Task 3: 扩展 MemoryApi

**Files:**
- Modify: `agt2java/src/main/java/com/winning/ihs/agentrt/base/api/MemoryApi.java`
- Modify: `agt2java/src/main/java/com/winning/ihs/agentrt/base/api/MemoryApiImpl.java`

- [ ] **Step 1: 接口追加**

```java
/** 管理 UI：合并全局 + 当前 ws scope，带筛选分页 */
MemoryListResult listVisible(String userId, String directory, MemoryListQuery query);

/** 管理 UI：统计 chips */
Map<String, Object> summary(String userId, String directory);

/** 恢复归档 */
boolean restoreById(String memoryId);
```

- [ ] **Step 2: listVisible / summary 委托 MemoryManagementSupport**

- [ ] **Step 3: restoreById**

```java
existing.setStatusEnum(MemoryStatus.ACTIVE);
store.update(existing);
```

- [ ] **Step 4: create 时 UI 来源 metadata**

```java
metadata.put("_origin", "ui");
```

画像 create：`metadata.put("chapter", chapter)`。

---

### Task 4: backend MemoryManagementService + DTO

**Files:**
- Create: `backend/src/main/java/com/winning/ihs/agentic/modules/memory/MemoryManagementService.java`
- Create: `backend/src/main/java/com/winning/ihs/agentic/modules/memory/dto/MemoryView.java`
- Create: `backend/src/main/java/com/winning/ihs/agentic/modules/memory/dto/MemoryListRequest.java`
- Create: `backend/src/main/java/com/winning/ihs/agentic/modules/memory/dto/MemoryCreateRequest.java`
- Create: `backend/src/main/java/com/winning/ihs/agentic/modules/memory/dto/MemorySummaryView.java`
- Modify: `backend/src/main/java/com/winning/ihs/agentic/modules/memory/AgenticMemoryController.java`
- Create: `backend/src/test/java/com/winning/ihs/agentic/modules/memory/MemoryManagementServiceTest.java`

- [ ] **Step 1: requireMemoryApi()**

```java
MemoryApi api = MemoryApiHolder.INSTANCE;
if (api == null) throw new AppException(SERVICE_UNAVAILABLE, "Memory is not enabled");
```

- [ ] **Step 2: summary(directory)**

调用 `api.summary(userId, directory)` → `MemorySummaryView`。

- [ ] **Step 3: list(MemoryListRequest)**

- `directory` 必填
- 映射 `type` 页签 id → `MemoryType` enum
- 返回 `PageResponse<MemoryView>`

- [ ] **Step 4: create(MemoryCreateRequest)**

- 校验 content 长度（300 / portrait 3000）
- portrait 必填 chapter
- `api.create(userId, wsScope, type, content, metadata)`
- ContentScanner 拒绝 → 400

- [ ] **Step 5: 改造 Controller**

| 路径 | 方法 |
|------|------|
| `/summary` | 替换 `/directory` |
| `/list` | 新 DTO |
| `/create` | 新 DTO |
| `/detail` | 保留，走 `getById` + toView |

**删除/停用旧 SQLite Service 注入：** `AgenticMemoryController` 改注入 `MemoryManagementService`；原 `com.winning.ihs.agentic.modules.memory.MemoryService` 标记 `@Deprecated` 或移除 bean 名冲突（新 Service 用 `@Service("memoryManagementService")`）。

- [ ] **Step 6: MemoryManagementServiceTest**

mock `MemoryApiHolder.INSTANCE`，测 list 映射、503。

Run: `cd backend && mvn -Dtest=MemoryManagementServiceTest -q test`

---

### Task 5: frontend 基础列表 + 创建

**Files:**
- Create: `frontend/src/types/memory.ts`
- Create: `frontend/src/api/memoryApi.ts`
- Create: `frontend/src/components/memory/memoryMeta.ts`
- Create: `frontend/src/composables/useMemoryList.ts`
- Modify: `frontend/src/components/more/MemoriesPage.vue`（或迁至 `components/memory/MemoriesPage.vue`）

- [ ] **Step 1: memoryMeta.ts**

```typescript
export const MEMORY_TABS = [
  { id: 'all', label: '全部' },
  { id: 'identity', label: '身份', type: 'IDENTITY' },
  // ... practice 对应 PRACTICE「习惯」
]
export function showSecondaryFilters(tabId: string): boolean
export function showDurationMountColumns(tabId: string): boolean
```

- [ ] **Step 2: memoryApi.ts**

```typescript
listMemories(req: MemoryListRequest): Promise<PageResponse<MemoryView>>
getMemorySummary(directory: string): Promise<MemorySummaryView>
createMemory(payload: MemoryCreatePayload): Promise<MemoryView>
```

- [ ] **Step 3: useMemoryList**

- 绑定 `workspaceStore.activeWorkspace`
- 切换 workspace → `activeTab='all'`，清空 duration/mount filter
- debounce keyword 300ms
- `showSecondaryFilters` 控制筛选区 DOM

- [ ] **Step 4: MemoriesPage 去 mock**

- 统计 chips 来自 summary API
- 表格列：摘要/类型/时效/挂载/更新时间/操作（操作列 P1 先占位）
- 加载/空态/错误态

- [ ] **Step 5: 创建记忆按钮 → 最简弹窗（P0）**

仅支持：选类型 + content + 提交；挂载/时效只读展示。

Run: `cd frontend && npm run build`

**P0 验收：**

1. 启用 `agentrt.memory.enabled=true`，重启 backend + agt2java。
2. 记忆页可见真实数据；切换工作空间列表刷新。
3. 创建一条「偏好」记忆，刷新后出现在列表（挂载=全局）。

---

## Phase P1 — 筛选联动 + 编辑 + 归档/恢复

### Task 6: 筛选与列显隐

**Files:**
- Modify: `frontend/src/composables/useMemoryList.ts`
- Modify: `frontend/src/components/memory/MemoriesPage.vue`

- [ ] **Step 1: 「全部」页签显示时效/挂载下拉**

选项见 spec §5.3；变更时重新 list。

- [ ] **Step 2: 非 all 页签隐藏筛选 + 隐藏时效/挂载列**

- [ ] **Step 3: 切换页签清空 duration/mount 参数**

- [ ] **Step 4: 单测 memoryMeta**

```typescript
expect(showSecondaryFilters('preference')).toBe(false)
expect(showSecondaryFilters('all')).toBe(true)
```

---

### Task 7: backend update / archive / restore

**Files:**
- Modify: `backend/.../MemoryManagementService.java`
- Modify: `backend/.../AgenticMemoryController.java`
- Add DTO: `MemoryUpdateRequest.java`

- [ ] **Step 1: update** — `api.update(id, content, null, metadata)`

- [ ] **Step 2: archive** — `api.archiveById(id)`

- [ ] **Step 3: restore** — `api.restoreById(id)`

- [ ] **Step 4: 单元测试各路径 404/503**

---

### Task 8: MemoryEditorModal + 操作列

**Files:**
- Create: `frontend/src/components/memory/MemoryEditorModal.vue`
- Create: `frontend/src/composables/useMemoryForm.ts`
- Modify: `frontend/src/components/memory/MemoriesPage.vue`

- [ ] **Step 1: 编辑模式** — 类型只读；ACTIVE 可改 content

- [ ] **Step 2: 操作列**

| 按钮 | 行为 |
|------|------|
| Power | ACTIVE→archive；ARCHIVED→restore |
| 行点击 | ACTIVE→编辑弹窗 |

- [ ] **Step 3: ARCHIVED 行样式 + 只读打开**

**P1 验收：**

1. 「全部」下时效/挂载筛选生效；切「偏好」后筛选隐藏。
2. 归档后 badge/状态变化；恢复后回到 ACTIVE。
3. 编辑 content 保存后列表摘要更新。

---

## Phase P2 — 画像表单 + 详情抽屉 + 删除

### Task 9: 画像创建/编辑

**Files:**
- Modify: `frontend/src/composables/useMemoryForm.ts`
- Modify: `frontend/src/components/memory/MemoryEditorModal.vue`

- [ ] **Step 1: PROJECT_PORTRAIT 显示章节下拉（4 项）**

- [ ] **Step 2: 校验 content ≥20 字（与 MemoryService 一致）**

- [ ] **Step 3: 创建/更新传 `chapter` metadata**

- [ ] **Step 4: 列表摘要显示「项目画像 · N 章」**

---

### Task 10: 详情抽屉 + 更多菜单删除

**Files:**
- Create: `frontend/src/components/memory/MemoryDetailDrawer.vue`
- Modify: `frontend/src/components/memory/MemoriesPage.vue`

- [ ] **Step 1: 更多菜单** — 查看详情、删除

- [ ] **Step 2: 删除二次确认** — `POST /delete`

- [ ] **Step 3: 详情展示** — content、confidence、metadata、时间戳

**P2 验收：**

1. 画像选章节创建成功；列表摘要正确。
2. 删除需确认；删除后列表消失且不可恢复。
3. 主操作仍为归档，删除仅在更多菜单。

---

## Phase P3（后续，本 plan 不阻塞）

- [ ] 语义搜索（`queryByUser` hybrid）
- [ ] 「清理建议」对接 maintain job 统计
- [ ] 归档列表独立页 `/archives`

---

## 联调与验收脚本

### 环境

```bash
# application-dev.properties
agentrt.memory.enabled=true
```

```bash
cd agt2java && mvn -q install -DskipTests
# restart backend（嵌入 agt2java）
```

### 测试命令

```bash
cd agt2java && mvn -Dtest=MemoryManagementSupportTest test
cd backend && mvn -Dtest=MemoryManagementServiceTest test
cd frontend && npm run build
```

### curl 冒烟（backend 5800）

```bash
curl -s -X POST http://127.0.0.1:5800/api/memories/summary \
  -H 'Content-Type: application/json' \
  -d '{"directory":"default"}' | jq .

curl -s -X POST http://127.0.0.1:5800/api/memories/list \
  -H 'Content-Type: application/json' \
  -d '{"directory":"default","page":1,"size":20}' | jq .

curl -s -X POST http://127.0.0.1:5800/api/memories/create \
  -H 'Content-Type: application/json' \
  -d '{"directory":"default","memoryType":"PREFERENCE","content":"测试偏好记忆"}' | jq .
```

### 浏览器验收（agentrt-verify 流程）

1. `http://127.0.0.1:3700` → 更多 → 记忆管理
2. 确认统计 chips、页签、列表与 Disk store 一致
3. 创建 → 归档 → 恢复 → 编辑 → 删除（P2）

---

## 风险与注意事项

| 风险 | 缓解 |
|------|------|
| `MemoryService` 未初始化 | backend 503；前端展示「记忆功能未启用」 |
| `restoreById` 新增 | Task 3 一并实现并单测 |
| 列表分页在内存合并 | v1 limit 500；数据量大时再下沉 store |
| userId 硬编码 | v1 用 `usr_default`；与 Session 对齐可后续迭代 |
| 旧 Controller `/directory` | 保留别名转发 `/summary` 或 breaking 改前端 |

---

## Task 依赖顺序

```text
T1 Holder → T2 Support → T3 MemoryApi 扩展 → T4 backend → T5 frontend P0
    → T6 筛选 → T7 archive/update → T8 编辑操作
    → T9 画像 → T10 删除/详情
```

建议 **P0 合并为一个 PR**，**P1 一个 PR**，**P2 一个 PR**。
