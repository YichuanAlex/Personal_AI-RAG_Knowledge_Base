---
name: memory-management-ui
description: 记忆管理页接入真实 Memory 数据；REST 在 backend，经 MemoryApi 访问 agt2java
metadata:
  type: project
---

# 记忆管理 UI 设计 Spec

> 状态：P0–P2 已实现，待联调验收  
> 日期：2026-06-25  
> 范围：`frontend` 记忆页 + `backend` REST 改造 + `agt2java` `MemoryApi`

## 1. 背景与目标

### 1.1 现状

| 层级 | 现状 |
|------|------|
| 前端 | `MemoriesPage.vue` 使用硬编码 mock；页签/筛选/操作均无真实 API |
| agt2java | `MemoryApi` + `MemoryApiImpl` → `MemoryService`（Disk/DB）；6 类记忆 + scope 规则完整 |
| backend | 已有 `/api/memories/*`，但走 SQLite `AgenticMemoryMapper`，**不纳入本方案** |

### 1.2 目标

1. 列表、创建、编辑、归档/删除接入 **agt2java 真实 Memory 数据**。
2. 搜索区与页签联动：**时效、挂载仅在「全部」页签显示**；选定具体类型后按类型规则隐藏。
3. 创建/编辑表单 **严格服从 MemoryType 约束**（scope、长度、画像章节等）。
4. 架构与自动化一致：`frontend → backend REST → MemoryApi`（不直连 agt2java HTTP）。

### 1.3 非目标（v1）

- 向量相似度搜索 UI、embedding 可视化。
- 批量 consolidate / maintain 任务配置页（「清理建议」可保留占位）。
- 跨工作空间批量管理、多用户权限。
- 画像四章节可视化编辑器（v1 仅支持选章节 + 写单章内容）。
- **backend SQLite `AgenticMemoryMapper` 数据迁移** — 本方案 **只读 agt2java store**。

---

## 2. 已确认决策

| # | 问题 | 决策 |
|---|------|------|
| **1** | 列表范围：任意工作空间下是否展示 3 类全局记忆？ | **是**。列表 = 用户层（IDENTITY / PREFERENCE / PRACTICE，`workspace_scope=""`）+ 当前工作空间层记忆；与 preload 行为一致。 |
| **2** | 删除 vs 归档 | **主操作 = 归档**（Power 图标，软删可恢复）；**物理删除** 放进「更多」菜单，二次确认后调用 `deleteById`。 |
| **3** | 数据来源 | **仅 agt2java**（`MemoryApi` / `MemoryService` / Disk 或 DB store）；不考虑 SQLite mapper 历史数据。 |

---

## 3. 领域模型

### 3.1 类型映射（Mock → 真实）

| UI 页签 id | 后端 enum | 中文 | 时效 | 挂载 |
|------------|-----------|------|------|------|
| `all` | — | 全部 | — | — |
| `identity` | `IDENTITY` | 身份 | 长期 | 全局 |
| `preference` | `PREFERENCE` | 偏好 | 长期 | 全局 |
| `practice` | `PRACTICE` | 习惯 | 长期 | 全局 |
| `portrait` | `PROJECT_PORTRAIT` | 画像 | 长期 | 当前工作空间 scope |
| `journal` | `PROJECT_JOURNAL` | 日志 | 短期 | 当前工作空间 scope |
| `lesson` | `PROJECT_LESSON` | 教训 | 短期 | 当前工作空间 scope |

> Mock 中的 `habit` 对应 **`PRACTICE`（习惯）**。

### 3.2 时效与挂载

- **时效**：由 `MemoryType.isLongTerm()` 推导，非独立 DB 字段。
  - 长期：`IDENTITY` / `PREFERENCE` / `PRACTICE` / `PROJECT_PORTRAIT`
  - 短期：`PROJECT_JOURNAL` / `PROJECT_LESSON`
- **挂载**：由类型 + `workspace_scope` 决定。
  - 用户层 → `workspace_scope=""`，UI 显示「全局」
  - 工作空间层 → `MemoryWorkspaceScope.resolve(null, directory)`，UI 显示当前工作空间名

### 3.3 列表字段

| UI 列 | 来源 |
|-------|------|
| 摘要 | `content` 截断；画像类 →「项目画像 · {有效章节数} 章」 |
| 类型 | `memoryType` → badge |
| 时效 | type 推导 |
| 挂载 | `workspace_scope` → 全局 / 工作空间名 |
| 更新时间 | `updatedAt` |
| 来源（副文案） | `metadata.sourceSessionId` 或 `_origin:ui` |
| 状态 | `ACTIVE` / `ARCHIVED` |

---

## 4. 总体架构

```text
frontend
  MemoriesPage / MemoryEditorModal / useMemoryList
       │
       │  POST /api/memories/*
       ▼
backend  modules/memory/
  AgenticMemoryController（改造）
  MemoryManagementService     ← DTO、directory→scope、MemoryView
       │
       │  MemoryApiHolder.INSTANCE（新增，对齐 JobApiHolder）
       ▼
agt2java
  MemoryApiImpl → MemoryService → DiskMemoryStore / DB
```

**原则**

- backend **不**再写 SQLite `AgenticMemoryMapper` CRUD；旧 mapper 可保留只读或废弃。
- `directory` 经 `MemoryWorkspaceScope.resolve(null, directory)` 转 scope。
- 列表合并：**用户层全局记忆 + 当前工作空间 scope 记忆**（见 §2 决策 1）。

---

## 5. 列表页

### 5.1 布局

```
[标题 + 统计 chips]                    [清理建议] [创建记忆]
[页签：全部 | 身份 | 偏好 | 习惯 | 画像 | 日志 | 教训]
[搜索框]  [全部时效 ▼]  [全部挂载 ▼]     ← 条件显示
[表头 + 行]
```

### 5.2 页签与筛选联动

| 当前页签 | 搜索 | 时效筛选 | 挂载筛选 | 表头「时效」 | 表头「挂载」 |
|----------|------|----------|----------|--------------|--------------|
| **全部** | ✓ | ✓ | ✓ | ✓ | ✓ |
| 身份/偏好/习惯 | ✓ | 隐藏 | 隐藏 | 隐藏 | 隐藏 |
| 画像/日志/教训 | ✓ | 隐藏 | 隐藏 | 隐藏 | 隐藏 |

切换页签：清空时效/挂载筛选；切换工作空间：**回到「全部」页签**并清空筛选。

### 5.3 「全部」页签二级筛选

**时效**

| 选项 | 规则 |
|------|------|
| 全部时效 | 不过滤 |
| 长期 | `IDENTITY, PREFERENCE, PRACTICE, PROJECT_PORTRAIT` |
| 短期 | `PROJECT_JOURNAL, PROJECT_LESSON` |

**挂载**

| 选项 | 规则 |
|------|------|
| 全部挂载 | 不过滤 |
| 全局 | `workspace_scope = ""` |
| 当前工作空间 | `workspace_scope = resolveScope(activeDirectory)` |

### 5.4 搜索

- placeholder：`搜索记忆内容…`
- debounce 300ms
- 与页签、二级筛选 AND 组合

### 5.5 统计 chips

`POST /api/memories/summary` — 当前 directory 可见 ACTIVE 记忆计数。

---

## 6. 创建 / 编辑表单

弹窗 `MemoryEditorModal`（`create | edit`）。

| 字段 | 创建 | 编辑 |
|------|------|------|
| 类型 | 必选 | **只读** |
| 内容 | 必填 | 可改 |
| 挂载/时效 | 只读展示（随类型） | 只读 |

**按类型**

| 类型 | 挂载 UI | 时效 UI | 额外 |
|------|---------|---------|------|
| IDENTITY / PREFERENCE / PRACTICE | 全局 | 长期 | — |
| PROJECT_JOURNAL / PROJECT_LESSON | 当前 ws 名 | 短期 | content ≤300 |
| PROJECT_PORTRAIT | 当前 ws 名 | 长期 | 章节下拉（4 项）+ 内容 ≥20 字，≤3000 |

**画像章节**（与 `MemoryService` 一致）：概况与架构、技术栈与决策、协作与流程、进展与里程碑。

**编辑限制**

- 手动创建（`_origin=ui`）：可编辑 content / 画像章节。
- 会话抽取（`metadata.sourceSessionId`）：v1 可编辑 content，不可改 type/scope。
- `ARCHIVED`：只读 +「恢复」。

---

## 7. 操作列（已确认 §2）

| 操作 | 位置 | 条件 | API |
|------|------|------|-----|
| **归档** | 主按钮 Power | `ACTIVE` | `POST /archive` |
| **恢复** | 主按钮 Power（高亮） | `ARCHIVED` | restore / update status |
| **编辑** | 行点击 | `ACTIVE` | 打开弹窗 |
| **删除** | **更多菜单** | 任意 | `POST /delete`，**二次确认** |
| 详情 | 更多 | — | 抽屉：content、metadata、confidence |

行点击 ACTIVE → 编辑；ARCHIVED → 详情只读。

---

## 8. API

### 8.1 REST

| POST | 路径 | 说明 |
|------|------|------|
| ✓ | `/api/memories/summary` | `{ directory }` |
| ✓ | `/api/memories/list` | 分页 + 筛选 |
| ✓ | `/api/memories/detail` | `{ id }` |
| ✓ | `/api/memories/create` | 创建 |
| ✓ | `/api/memories/update` | 更新 |
| ✓ | `/api/memories/archive` | 归档 |
| ✓ | `/api/memories/delete` | 物理删除 |

`memory.enabled=false` → 503 + 前端提示。

### 8.2 `list` 请求

```typescript
interface MemoryListRequest {
  directory: string
  keyword?: string
  type?: MemoryTypeEnum       // 页签非 all
  duration?: 'all' | 'long' | 'short'   // 仅 all 页签
  mount?: 'all' | 'global' | 'workspace' // 仅 all 页签
  status?: 'ACTIVE' | 'ARCHIVED' | 'all' // 默认 ACTIVE
  page?: number
  size?: number
}
```

### 8.3 `MemoryView`

```typescript
interface MemoryView {
  id: string
  memoryType: MemoryTypeEnum
  typeLabel: string
  duration: 'long' | 'short'
  durationLabel: '长期' | '短期'
  mount: 'global' | 'workspace'
  mountLabel: string
  workspaceScope: string
  content: string
  summary: string
  status: 'ACTIVE' | 'ARCHIVED'
  confidence: number
  origin?: 'ui' | 'extract' | 'unknown'
  sourceHint?: string
  createdAt: number
  updatedAt: number
  portraitChapter?: string
}
```

### 8.4 backend 改造

1. 新增 `MemoryApiHolder`（仿 `JobApiHolder`）。
2. `MemoryManagementService`：`toView()`、list 合并用户层 + ws 层。
3. 废弃 SQLite mapper 写路径；读写均走 `MemoryApi`。

---

## 9. Frontend 模块

```
frontend/src/
  types/memory.ts
  api/memoryApi.ts
  composables/useMemoryList.ts
  composables/useMemoryForm.ts
  components/memory/
    MemoriesPage.vue
    MemoryEditorModal.vue
    MemoryTypeBadge.vue
    memoryMeta.ts
```

- `directory = workspaceStore.activeWorkspace`
- 切换工作空间 → 页签 reset 为 `all`、刷新列表

---

## 10. 实施分期

| 阶段 | 内容 |
|------|------|
| **P0** | `MemoryApiHolder` + backend list/create/summary；前端列表 + 创建 |
| **P1** | 筛选隐藏逻辑、编辑、归档/恢复 |
| **P2** | 画像章节表单、详情抽屉、更多菜单删除 |
| **P3** | 语义搜索、清理建议 |

---

## 11. 验收

1. 任意工作空间下列表可见 3 类全局记忆 + 当前 ws 记忆。
2. 「全部」页签：时效/挂载筛选可见；切到「偏好」后隐藏且不影响结果。
3. 主操作归档；删除仅在更多菜单且需确认。
4. 创建各类型表单字段与 scope/长度规则正确。
5. 数据来自 agt2java store；不依赖 SQLite mapper。
