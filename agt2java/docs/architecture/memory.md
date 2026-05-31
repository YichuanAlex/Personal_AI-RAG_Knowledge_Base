# 记忆（Memory）

跨会话持久化的**业务记忆**：用户/Agent 通过 `memory_*` 工具读写，后台 Job 归档，推理时可选 **Preload**（见 [rag.md](./graphrag.md)）。

> 非 IDE 的 Cursor/Claude「记忆」；配置项 `memory.enabled`。

## 架构

```
Agent 调用 memory_write / memory_get / memory_search / …  (tools/mem/MemoryTool)
        │
        ▼
MemoryService / MemoryFacade
        │
        ├─ FileMemoryStore     standalone: .run/data/memory
        └─ PgMemoryStore       cluster: PostgreSQL agentrt_memory

MemoryJob (base/service/)      定时 daily / longTerm 归档会话 → 记忆
MemoryController               REST /agentrt/memory/*
```

## 关键类

| 类 | 路径 | 作用 |
|----|------|------|
| `MemoryTool` | `tools/mem/` | write/get/append/search/list/delete |
| `MemoryService` | `base/service/` | CRUD、search、loadPreload、archiveSession |
| `MemoryFacade` | `core/memory/` | 门面 |
| `FileMemoryStore` / `PgMemoryStore` | `core/memory/` | 存储后端 |
| `MemoryMapper` | `base/mapper/` | MyBatis |
| `MemoryRoute` | `core/memory/` | HTTP 路由前缀 |
| `MemoryJob` | `base/service/` | 调度任务 |

## 工具名（LLM 可见）

| 工具 | 说明 |
|------|------|
| `memory_write` | 写入/覆盖 |
| `memory_get` | 按 path 读取 |
| `memory_append` | 追加 |
| `memory_search` | 关键词搜索 |
| `memory_list` | 列举 path |
| `memory_delete` | 删除 |

## 配置

```yaml
memory:
  enabled: true          # application-local.yml；默认 yml 可能为 false
  embedding: …           # 向量检索 → rag.md
  preload: …             # 推理前注入
  schedule:
    daily: …
    longTerm: …
```

数据目录（local）：`agt2java/.run/data/memory`

## 工作空间 scope（`workspace_scope`）

与 `directory`（记忆逻辑域）正交，用于检索边界：

| 存库值 | 含义 |
|--------|------|
| `''` / `global` | 用户级通用（身份、跨 agent 偏好） |
| `agent:{agentDirId}` | 应用智能体（Git 目录 ID，见 `AgentInfo.options.digital_space_agent_id`） |
| `avatar:{avatarDir}` | 数字分身 |

- **每轮 prompt** 按当前 agent 刷新 `RequestCtx.workspaceScope`（不固化到 session）
- **Preload**：`当前 scope + global`（`memory.preload.includeGlobal`，默认 true）
- **迁移**：`docs/db_tables/migrations/20260530_memory_workspace_scope.sql`；历史行保持 `''`

## 与 Compaction 关系

上下文过长触发 overflow 时，可配置 `compaction.memoryFlush`：先跑一轮让模型把要点写入 memory，再压缩会话（见 [compaction.md](./compact.md)）。

## 测试

- `../testcase/basic-tools-natural-language-test.md` § 内存工具
- 报告：`../testcase/reports/tools-test-report.md`

## TS 对照

`backend/src/memory/`、`tool/memory*.ts`
