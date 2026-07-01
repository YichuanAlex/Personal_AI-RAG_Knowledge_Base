---
name: knowledge-management-ui
description: RAG 知识库管理台（顶层整页）；REST 在 backend，经 RagService.Holder 访问 agentrt-rag 引擎
metadata:
  type: project
---

# 知识库管理 UI 设计 Spec

> 状态：待实现（v1）
> 日期：2026-06-30
> 范围：`frontend` 顶层 `/knowledge` 整页 + `backend` `modules/knowledge` + `agentrt-rag` `RagService.listDocs` 新增
> 配套任务书：`temp/HANDOFF-RAG知识库管理台-任务书-20260630.md`

## 1. 背景与目标

### 1.1 现状

| 层级 | 现状 |
|------|------|
| agentrt-rag | 引擎全真：`RagService`（retrieve/ingest/delete/health）+ pgvector + BM25 + RRF；运行时已验收（mock 向量，链路/排序/阈值/降级正确）。**缺 `listDocs` 方法** |
| agt2java | `knowledge_search` 工具已注册、`<knowledge>` 注入已实现、`/agentrt/api/rag/*` 调试口可用（无 per-endpoint 鉴权，仅调试） |
| backend | `modules/knowledge` **零代码** |
| frontend | `/knowledge` 页面 **零代码** |

### 1.2 目标

1. 顶层整页 `/knowledge`（与 Agents/Skills/Automation 平级），文档列表、上传摄入、删除接入 **agentrt-rag 真实知识库数据**。
2. **检索测试面板**：打 query → 排序命中片段 + score + 来源；面向领导演示。
3. 架构一致：`frontend → backend REST → RagService.Holder.INSTANCE`（**不直连** agt2java `/agentrt/api/rag/*`）。
4. 维持 mock 向量；检索面板常驻 mock 标注横幅（§7）。切真实 bge 仅改配置。

### 1.3 非目标（v1）

- PDF / docx 上传解析（引擎 Phase 2，前端不开入口）。
- 多 collection 的建库/改名/合并管理 UI（v1 单一 `default` 库 + collection 只读筛选列）。
- 评估 baseline（黄金集 recall@k）、rerank 接真实模型。
- metadata JSONB 深度解析、向量维度配置化（mock 下不阻塞，后置）。
- 知识库版本/历史、分享、多用户权限。

---

## 2. 已确认决策

| # | 问题 | 决策 |
|---|------|------|
| **1** | 导航位置 | **顶层** `/knowledge`，照 `agents`/`skills`/`automation` 注册，**不进「更多」flyout**。 |
| **2** | 向量调性 | **维持 mock**；检索面板顶部常驻横幅（§7 原文）。非语义面（链路/排序/阈值/降级）已全验，切真改一行配置。 |
| **3** | 数据/写入通道 | 管理读写**走 backend `/api/knowledge`**，经 `RagService.Holder.INSTANCE`；落控制台鉴权后。`/agentrt/api/rag/*` 仅保留为引擎调试口，前端不用。 |
| **4** | 工作空间隔离 | 沿用记忆的 `directory = activeWorkspace → scope` 映射；顺手补 `KnowledgeSearchTool` 写死空 scope 的 TODO。 |
| **5** | 信息架构 | v1 **平铺文档列表** + `collection` 可筛选列；默认单一 `default` 库。 |

---

## 3. 领域模型

### 3.1 实体

| 概念 | 来源 | 说明 |
|------|------|------|
| 文档 doc | `agentrt_knowledge_doc` | 一次摄入的一篇内容（docId / title / collection / scope / sourceUri / 时间） |
| 片段 chunk | `agentrt_knowledge_chunk` | doc 切分后的检索单元（embedding / content / seq / score） |
| 集合 collection | doc.collection | 逻辑知识库，v1 默认 `default` |
| 作用域 scope | doc.workspace_scope | 工作空间隔离，`""`=全局 / 否则按 ws |

### 3.2 挂载（mount）

- 由 `workspace_scope` 决定：`""` → UI 显示「全局」；否则 `resolveScope(activeDirectory)` → 当前工作空间名。
- 与 `<knowledge>` 注入、`knowledge_search` 的 scope 过滤口径一致。

### 3.3 列表字段

| UI 列 | 来源 |
|-------|------|
| 标题 | `doc.title`（缺省 `untitled`） |
| 摘要（副文案） | 首 chunk `content` 截断 |
| 集合 | `doc.collection` → badge |
| 挂载 | `workspace_scope` → 全局 / 工作空间名 |
| 片段数 | `count(chunk)` |
| 来源 | `doc.sourceUri` 或 `_origin:ui` |
| 更新时间 | `doc.updatedAt` |

---

## 4. 总体架构

```text
frontend
  KnowledgeBasePage / DocumentUploadModal / RetrievalTestPanel / useKnowledgeList
       │
       │  POST /api/knowledge/*
       ▼
backend  modules/knowledge/
  KnowledgeController
  KnowledgeManagementService   ← DTO 装配、directory→scope、分页
       │
       │  RagService.Holder.INSTANCE（已存在，volatile）
       ▼
agentrt-rag
  DefaultRagService → IngestionPipeline / RetrievalPipeline / PgVectorStore
```

**原则**
- backend **不**重写检索/摄入/分块逻辑；只做 DTO 装配 + 鉴权 + directory→scope，全委托 `RagService`。
- agentrt-rag **只允许 api 包新增**（`listDocs`），不改既有 4 个方法签名。
- 前端不直连无鉴权的 `/agentrt/api/rag/*`。

---

## 5. 列表页

### 5.1 布局

```
[标题 + 统计 chips]                       [检索测试] [上传文档]
[搜索框]   [全部集合 ▼]                    ← collection 筛选
[表头：标题 | 集合 | 挂载 | 片段数 | 来源 | 更新时间 | 操作]
[行 …]   [分页]
```

### 5.2 筛选

| 控件 | 规则 |
|------|------|
| 搜索框 | placeholder `搜索文档标题/内容…`，debounce 300ms，AND 组合 |
| 集合筛选 | `全部集合` 不过滤；否则按 `collection` |

切换工作空间：刷新列表（按新 scope 拉取）。

### 5.3 统计 chips

`POST /api/knowledge/summary` → 当前 directory 可见的 文档数 / 片段数 / 集合数。

---

## 6. 上传 / 摄入弹窗

弹窗 `DocumentUploadModal`。**v1 仅 Markdown / 纯文本**。

| 字段 | 规则 |
|------|------|
| 标题 | 选填，缺省取首行/`untitled` |
| 集合 | 选填，缺省 `default` |
| 内容 | 必填，粘贴或上传 `.md`/`.txt`；前端读文本传 `content` |
| 挂载 | 只读展示（随当前工作空间，`directory → scope`） |

提交 → `POST /api/knowledge/upload` → 调 `ingest` → 返回 `{docs, chunks, embedded}` → 关闭弹窗、刷新列表、toast「摄入 N 片段」。

---

## 7. 检索测试面板（演示核心，净新增）

组件 `RetrievalTestPanel`（抽屉或整页内页签）。

**顶部常驻横幅（原文照挂，不可弱化）**
> 接真实 BGE 后语义相关度大幅提升；当前 Mock 向量已验证链路通路 / 排序 / 阈值 / 降级逻辑正确。

**输入**

| 字段 | 默认 |
|------|------|
| query | — |
| topK | 5 |
| minScore | 0.1 |
| mode | `VECTOR_ONLY` / `HYBRID` / `HYBRID_RERANK` |
| collection | 全部 |

**输出**：命中列表，每行 `[score 保留4位] 片段 content`（高亮 query 词）+ 来源 `sourceUri` + docId。**score 降序**；无命中显示空态。

→ `POST /api/knowledge/retrieve-test`，调 `RagService.retrieve`。

---

## 8. 操作列

| 操作 | 位置 | API |
|------|------|-----|
| **检索测试** | 顶部主按钮 | 打开 §7 面板 |
| **详情** | 行点击 / 更多 | 抽屉：title、collection、scope、片段数、来源、首片段预览 |
| **删除** | 更多菜单 | `POST /api/knowledge/delete`，**二次确认**；删 doc + 全部 chunk |

`agentrt.rag.enabled=false` 或 `RagService.Holder.INSTANCE==null` → 503 + 前端提示「知识库未启用」。

---

## 9. API

### 9.1 REST（backend，POST 为主）

| POST | 路径 | 说明 |
|------|------|------|
| ✓ | `/api/knowledge/summary` | `{ directory }` → 文档/片段/集合计数 |
| ✓ | `/api/knowledge/list` | 分页 + 筛选 |
| ✓ | `/api/knowledge/detail` | `{ docId }` |
| ✓ | `/api/knowledge/upload` | 摄入 MD/文本 |
| ✓ | `/api/knowledge/delete` | `{ docId }` 物理删除 |
| ✓ | `/api/knowledge/retrieve-test` | 检索测试 |

### 9.2 `list` 请求

```typescript
interface KnowledgeListRequest {
  directory: string
  keyword?: string
  collection?: string            // 缺省全部
  page?: number
  size?: number
}
```

### 9.3 `KnowledgeDocView`

```typescript
interface KnowledgeDocView {
  docId: string
  title: string
  collection: string
  workspaceScope: string
  mount: 'global' | 'workspace'
  mountLabel: string
  chunkCount: number
  sourceUri?: string
  sourceHint?: string
  summary: string                // 首片段截断
  createdAt: number
  updatedAt: number
}
```

### 9.4 检索测试请求 / 命中

```typescript
interface RetrieveTestRequest {
  directory: string
  query: string
  collection?: string
  topK?: number                  // 默认 5
  minScore?: number              // 默认 0.1
  mode?: 'VECTOR_ONLY' | 'HYBRID' | 'HYBRID_RERANK'
}

interface RetrieveHit {
  id: string
  docId: string
  content: string
  score: number                  // 降序
  sourceUri?: string
  collection?: string
}
```

### 9.5 引擎改造（agentrt-rag，api 包新增）

```java
// RagService.java —— 新增方法，不动既有 4 个
List<KnowledgeDoc> listDocs(ListDocsRequest req);

// api/ListDocsRequest.java（record）
//   collection, workspaceScope, keyword(可空), offset, limit
// api/KnowledgeDoc.java（record）
//   docId, title, collection, workspaceScope, chunkCount, sourceUri, createdAt, updatedAt
```
- `DefaultRagService.listDocs` 委托 `KnowledgeMapper`。
- `KnowledgeMapper` 新增 `listDocs`（按 doc 聚合 `count(chunk)`，过滤 scope/collection/keyword，`order by updated_at desc`，分页）+ `countDocs`。

### 9.6 backend 改造

1. `KnowledgeController` + `KnowledgeManagementService`，委托 `RagService.Holder.INSTANCE`。
2. `toView()`、directory→scope、分页。
3. 确认 `/api/knowledge` 落在与 `/api/memories` 相同的鉴权过滤器后。

---

## 10. Frontend 模块

```
frontend/src/
  types/knowledge.ts
  api/knowledgeApi.ts            // BASE '/api/knowledge'
  composables/useKnowledgeList.ts
  composables/useKnowledgeUpload.ts
  components/knowledge/
    KnowledgeBasePage.vue        // 整页：列表 + 筛选 + 统计
    DocumentUploadModal.vue      // 上传/摄入（MD/文本）
    RetrievalTestPanel.vue       // 检索测试（演示核心）
    knowledgeMeta.ts             // 列/常量
  router/index.ts                // 顶层 { path: 'knowledge', name: 'knowledge', component: KnowledgeBasePage }
  components/shell/ShellSidebar.vue  // 顶层导航项「知识库」，照 agents/skills 注册
```

- `directory = workspaceStore.activeWorkspace`
- 切换工作空间 → 刷新列表

---

## 11. 实施分期

| 阶段 | 内容 |
|------|------|
| **P0** | 引擎 `listDocs`（api 新增 + mapper SQL）；backend list/upload/summary；前端整页列表 + 上传弹窗 + 顶层路由/导航 |
| **P1** | 删除（二次确认）+ **检索测试面板**（含 mock 横幅）；workspaceScope 全链路接通 |
| **P2** | 集合筛选、统计 chips、详情抽屉、分页 |
| **P3（后置）** | 真实 bge、PDF/docx、多 collection 管理、评估 baseline、rerank |

---

## 12. 验收（AGENTS.md §7，浏览器端到端）

1. `/knowledge` 是顶层导航项，刷新直达，鉴权生效。
2. 上传一篇 Markdown → 列表立即出现该文档（标题/集合/挂载/片段数）。
3. 检索面板打 query → 返回命中片段，**score 降序**，带来源；mock 横幅可见。
4. 删除该文档 → 列表消失、检索不再命中。
5. 数据来自 agentrt-rag（经 backend），前端无直连 `/agentrt/api/rag/*`。
6. 测完清端口。
