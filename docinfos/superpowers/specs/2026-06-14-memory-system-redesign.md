# 记忆系统重构设计 Spec

> **版本**: v1.0  
> **日期**: 2026-06-14  
> **状态**: 设计评审  
> **关联**: [记忆优化.md](../../设计方案/记忆优化.md)

---

## 1. 概述

### 1.1 目标

重新设计记忆系统，建立完整的 6 类记忆体系，覆盖写入（主动 + 定时抽取 + 沉淀 + 维护）和读取（Pin + Preload + 按需搜索）全链路。不考虑现有系统数据迁移。

### 1.2 核心原则

| 原则 | 结论 |
|------|------|
| 时效 | 仅 **长期 / 短期** 两档，无「中期」 |
| 挂载 | **用户（global）** 或 **用户 + 工作空间**（`user_id` + `workspace_scope`） |
| 读取 | Preload 偏长期；step=1 自动载入 + 工具按需 |
| 消息与压缩 | 消息全量落库；压缩只影响 LLM 上下文，不因压缩丢 DB 消息 |
| 写入 | 无压缩 Flush、无「会话结束」写入；到量只压缩、不额外写记忆 |

### 1.3 一句话定义

**用户层记「这个人」；工作空间层记「这个项目」；短期是草稿（流水、教训），项目画像是定稿。**

---

## 2. 记忆分类

### 2.1 六类记忆

| 记忆类型 | 枚举值 | 时效 | 挂载 | 记什么 |
|:---------|:-------|:-----|:-----|:-------|
| 个人身份 | `IDENTITY` | 长期 | 用户 | 角色、称呼、我是谁 |
| 个人偏好 | `PREFERENCE` | 长期 | 用户 | 喜恶、风格、语言习惯 |
| 个人惯例 | `PRACTICE` | 长期 | 用户 | 跨项目一贯做法（小步提交、先写契约等） |
| 项目画像 | `PROJECT_PORTRAIT` | 长期 | 用户+工作空间 | 项目定稿：是什么、定什么、怎么做 |
| 项目流水 | `PROJECT_JOURNAL` | 短期 | 用户+工作空间 | 项目向流水账：每日/每次发生了什么 |
| 项目教训 | `PROJECT_LESSON` | 短期 | 用户+工作空间 | 踩坑 + 原因 + 如何修正（含原 FEEDBACK） |

> **注意**：当下情感（EMOTION）不纳入记忆系统。情感表达不写入记忆、不参与 Preload、不存储。

### 2.2 类型边界

| 对比 | 区分 |
|------|------|
| 个人偏好 vs 个人惯例 | 喜恶 vs 一贯怎么做 |
| 项目画像 vs 流水/教训 | 定稿 vs 草稿 |
| 项目流水 vs 项目教训 | 发生了什么 vs 坑 + 怎么修 |
| 原 REFERENCE | 不写 Memory，走 Knowledge / RAG |

### 2.3 项目画像章节

每个 `user_id + workspace_scope` 一份画像，固定四章：

```markdown
## 概况与架构
## 技术栈与决策
## 协作与流程
## 进展与里程碑
```

---

## 3. 数据库设计

### 3.1 表结构：`agentrt_memory`

单表设计，记忆内容与 embedding 向量共存一张表。

| 字段 | 类型 | 约束 | 说明 |
|------|------|------|------|
| `id` | `BIGINT` | PK, auto-increment | 主键 |
| `user_id` | `VARCHAR(64)` | NOT NULL | 用户标识 |
| `workspace_scope` | `VARCHAR(255)` | DEFAULT `''` | 工作空间范围，空串 = global |
| `memory_type` | `VARCHAR(32)` | NOT NULL | 记忆类型枚举（6 类之一） |
| `content` | `TEXT` | NOT NULL | 记忆内容 |
| `embedding` | `VECTOR(1024)` | NULLABLE | bge-m3 向量（1024 维） |
| `confidence` | `FLOAT` | DEFAULT 1.0 | 置信度（衰减用，访问加权） |
| `status` | `VARCHAR(16)` | DEFAULT `'ACTIVE'` | `ACTIVE` / `ARCHIVED` |
| `metadata` | `JSONB` | NULLABLE | 扩展信息 |
| `created_at` | `TIMESTAMP` | NOT NULL | 创建时间（不可变） |
| `updated_at` | `TIMESTAMP` | NOT NULL | 最后更新/访问时间（衰减基准） |

### 3.2 索引

| 索引名 | 类型 | 字段 | 用途 |
|--------|------|------|------|
| `idx_memory_user_ws` | B-tree | `(user_id, workspace_scope)` | 按范围过滤 |
| `idx_memory_type` | B-tree | `(memory_type)` | 按类型查询 |
| `idx_memory_status` | B-tree | `(status)` | 过滤 archived |
| `idx_memory_embedding` | ivfflat | `(embedding vector_cosine_ops)` | 向量检索 |

### 3.3 metadata JSON 结构

```json
// 项目画像（单条记录，4 章内容在 content 字段中）
{ "lastConsolidateAt": 1718280000000, "chapterUpdatedDaysAgo": { "概况与架构": 3, "技术栈与决策": 10 } }

// 项目流水/教训
{ "sourceSessionId": "xxx", "sourceMessageId": "yyy", "date": "2026-06-14" }
```

### 3.4 关联表处理

- `agentrt_memory_archive` — **删除**（归档用 `status=ARCHIVED` 替代）
- `agentrt_audit_log` — **保留**（审计日志继续使用）

### 3.5 向量模型

- **模型**: bge-m3（可私有部署）
- **维度**: 1024
- **服务地址**: 可配置，默认 `http://localhost:8090/embedding`

---

## 4. 核心服务架构

### 4.1 架构模式

**Central Service（中心服务）**：所有记忆操作通过 `MemoryService` 统一调度。

### 4.2 依赖关系

```
ToolCallExecutor ──→ memory_write / memory_search / session_search
                          │
                          ▼
                    MemoryService ──→ MemoryStore (接口)
                          │              │
                          │              └──→ PgMemoryStore (实现)
                          │                       │
                          │                       ▼
                          │                agentrt_memory 表
                          │
                          ├──→ EmbeddingService (bge-m3)
                          └──→ LLMService (抽取/沉淀)

MemoryExtractJob ──→ MemoryService
MemoryConsolidateJob ──→ MemoryService
MemoryMaintainJob ──→ MemoryService

TurnPromptBuilder ──→ MemoryService.loadPin() / loadForPreload()
```

### 4.3 MemoryService 方法集

```
MemoryService
├── 写入
│   ├── write(userId, scope, type, content, chapter?)  → 主动写入
│   ├── batchWrite(entries)                             → 批量写入（Job 用）
│   └── archive(memoryId)                               → 归档
│
├── 读取
│   ├── loadForPreload(userId, scope, query)            → step=1 Preload
│   ├── loadPin(userId)                                 → step=1 Pin（身份）
│   ├── search(userId, scope, query, filters)           → memory_search 工具
│   └── searchSession(userId, query)                    → session_search 工具
│
├── 画像
│   ├── getPortrait(userId, scope)                      → 获取完整画像
│   └── updatePortraitChapter(userId, scope, chapter, content) → 更新指定章节
│
└── 维护
    ├── touchAccessed(memoryIds)                        → 访问时更新 updated_at/confidence
    ├── decayAndArchive()                               → 衰减 + 归档
    └── deduplicate(userId, scope)                      → 去重
```

### 4.4 存储接口

保留 `MemoryStore` 接口作为存储抽象层，仅实现 `PgMemoryStore`。`FileMemoryStore` 不做实现。

### 4.5 包结构

```
core/memory/
├── MemoryService.java              // 中心服务
├── MemoryStore.java                // 存储接口
├── MemoryRepository.java           // MyBatis Mapper 封装
├── MemoryWorkspaceScope.java       // scope 解析
├── model/
│   ├── Memory.java                 // 实体
│   ├── MemoryType.java             // 枚举（6 类）
│   └── MemoryStatus.java           // 枚举（ACTIVE/ARCHIVED）
├── store/
│   └── PgMemoryStore.java          // PostgreSQL 实现
├── embedding/
│   └── EmbeddingService.java       // bge-m3 向量生成
├── extract/
│   ├── JournalExtractor.java       // 流水抽取器
│   └── LessonExtractor.java        // 教训抽取器
├── job/
│   ├── MemoryExtractJob.java       // 定时抽取
│   ├── MemoryConsolidateJob.java   // 定时沉淀
│   └── MemoryMaintainJob.java      // 定时维护
├── tool/
│   └── MemoryTools.java            // 3 个 LLM 工具
├── security/
│   ├── ContentScanner.java         // 安全扫描（保留）
│   └── AuditLog.java               // 审计日志（保留）
└── config/
    └── MemoryConfig.java           // 配置绑定
```

---

## 5. 写入路径

### 5.1 主动写入（memory_write 工具调用）

```
用户/LLM 调用 memory_write(type, content, chapter?)
  │
  ├─ ContentScanner 安全检查
  ├─ 校验：type 合法性、content ≤300 字（画像除外，画像单章节 ≤3000 字）
  ├─ 解析 workspace_scope（当前会话上下文）
  ├─ 生成 embedding（EmbeddingService）
  ├─ 去重检查（同 user+scope+type 下 embedding 相似度 >0.95）
  │    ├─ 命中 → 合并更新已有记录（content 追加/替换，更新 embedding + updated_at）
  │    └─ 未命中 → 新增记录
  ├─ AuditLog 记录
  └─ 落库 agentrt_memory
```

**画像写入特殊处理：**
- 获取现有画像 → 更新指定章节内容 → 整体重新生成 embedding → 写回

### 5.2 定时抽取（MemoryExtractJob）

**触发**：每 5 分钟扫描一次，处理 24h 内有更新的 session

**流程（每个 session）：**

```
1. 读取 session.data.memoryExtract 状态
   ├─ messageFingerprint 未变 → 跳过
   └─ 有变化 → 继续

2. 读取增量消息（lastExtractMessageId 之后的新消息）

3. 判断是否有项目向信号（关键词 + tool 调用）
   ├─ 无信号 → 整 session 跳过
   └─ 有信号 → 继续

4. 解析 workspace_scope
   └─ MemoryWorkspaceScope.resolve(agent, session.directory)

5. 并行抽取（LLM，用主对话模型）
   ├─ JournalExtractor：决策/进展/项目向 tool → 项目流水
   │   └─ cap：每轮 ≤2 条/session，每天 ≤5 条
   └─ LessonExtractor：tool 失败→修复、用户纠错 → 项目教训
       └─ cap：每轮 ≤1 条/session，每天 ≤3 条

6. 质量门控
   ├─ 每条 ≤300 字
   ├─ 生成 embedding
   ├─ 与已有记忆去重（cosine > 0.9 → 丢弃）
   └─ 同片段教训与流水冲突 → 只保留教训

7. MemoryService.batchWrite(entries)

8. 更新 session.data.memoryExtract 状态
```

**抽取 Prompt 格式：**

```
// LessonExtractor prompt
你是一个记忆抽取器。从以下对话片段中提取「项目教训」。
格式要求：「现象；原因；修正」，每条 ≤300 字。
如果没有值得记录的教训，返回空数组。

对话片段：
{messages}

返回 JSON：[{ "content": "..." }]
```

```
// JournalExtractor prompt
你是一个记忆抽取器。从以下对话片段中提取「项目流水」。
格式要求：「YYYY-MM-DD：一句事实」，每条 ≤300 字。
只记录有项目意义的决策、进展、技术变更。
如果没有值得记录的流水，返回空数组。

对话片段：
{messages}

返回 JSON：[{ "content": "..." }]
```

**每日 cap 检查：**
- 同一 `user_id + workspace_scope` 当天已写入流水 ≥5 条 → 停止写入流水
- 同一 `user_id + workspace_scope` 当天已写入教训 ≥3 条 → 停止写入教训

### 5.3 定时沉淀（MemoryConsolidateJob）

**触发**：每天 1 次（默认凌晨 2:03）+ 可选（workspace 活跃短期 ≥10 条且距上次 ≥12h）

**流程：**

```
1. 按 user_id + workspace_scope 聚合 ACTIVE 短期记忆（流水+教训）

2. 对每组 (user_id, workspace_scope)：
   │
   ├─ 短期条数 < 3 → 跳过（太少不值得沉淀）
   │
   ├─ 获取当前项目画像
   │   └─ 不存在 → 初始化空模板（4 个空章节）
   │
   ├─ 对画像 4 个章节逐一处理：
   │   │
   │   ├─ 该章节 7 天内有 ACTIVE 主动写入 → 跳过（主动优先）
   │   │
   │   ├─ 筛选相关短期记忆（cosine > 0.5）
   │   │   └─ 无相关 → 跳过
   │   │
   │   └─ LLM 合并更新：
   │       ├─ 输入：现有章节内容 + 相关短期记忆列表
   │       ├─ 矛盾处理：同事实新版覆盖；仅出现1次的流水不进画像
   │       ├─ 输出：更新后的章节内容
   │       ├─ MemoryService.updatePortraitChapter(...)
   │       └─ 被合并的短期记忆标记 ARCHIVED
   │
   └─ 未被合并到任何章节的短期记忆保持 ACTIVE，自然衰减

3. 记录 consolidate 执行状态
```

### 5.4 定时维护（MemoryMaintainJob）

**触发**：每天 1 次（凌晨 2:30，接在沉淀之后）

```
1. 衰减计算（批量）
   ├─ 分类型衰减系数 λ：
   │   ├─ IDENTITY/PREFERENCE/PRACTICE/PORTRAIT: λ = 0.001/天
   │   └─ PROJECT_JOURNAL/LESSON:                λ = 0.01/天
   └─ SQL 批量更新：
      UPDATE agentrt_memory
      SET confidence = confidence * (1 - λ * days_since(updated_at))
      WHERE status = 'ACTIVE'

2. 归档
   UPDATE agentrt_memory SET status = 'ARCHIVED'
   WHERE status = 'ACTIVE' AND confidence < 0.2
     AND created_at < now() - interval '90 days'

3. 清理
   DELETE FROM agentrt_memory
   WHERE status = 'ARCHIVED' AND updated_at < now() - interval '180 days'

4. 去重
   ├─ 按 user_id + workspace_scope + memory_type 分组
   ├─ 组内 pairwise cosine similarity
   └─ > 0.95 的对 → 保留 updated_at 较新的，归档另一条

5. 补 embedding
   └─ 扫描 embedding IS NULL 的记录，调用 EmbeddingService 补生成
```

---

## 6. 读取路径

### 6.1 三通道总览

| 通道 | 含义 | 触发方 |
|------|------|--------|
| **Pin（固定注入）** | 不检索，step=1 必带的身份/偏好 | 系统自动 |
| **Preload（召回注入）** | 用本轮用户话 hybrid search 相关条 | 系统自动，step=1 |
| **按需（工具）** | `memory_search`、`session_search` | 模型或编排器 |

### 6.2 智能体/分身优先级

**核心规则：当智能体/分身（.agent 基线）已定义身份、偏好等内容时，以智能体/分身的定义为准，记忆中的 IDENTITY/PREFERENCE 不覆盖。**

```
构建 system prompt 时：
  1. 先构建 .agent 基线（Knowledge / 智能体定义）
  2. 检查基线是否已包含身份/偏好定义
  3. Pin 注入决策：
     ├─ 基线已有身份定义 → 跳过记忆 IDENTITY Pin
     ├─ 基线已有偏好定义 → 跳过记忆 PREFERENCE Pin
     └─ 基线无对应定义 → 注入记忆中的 IDENTITY/PREFERENCE
```

**实现方式：**
- `.agent` 基线中通常包含 identity/personality/preference 等段落
- `TurnPromptBuilder` 在注入 `<memory_preload>` 前，检查基线内容
- 如果基线已定义了身份（如「你是一个 XX 助手」），则记忆的 IDENTITY 不重复注入
- 如果基线已定义了偏好（如「回复风格：简洁」），则记忆的 PREFERENCE 不重复注入

### 6.3 载入时间线

```
用户发话 → 解析 workspace_scope
    │
    ├─ [构建 system] Knowledge / .agent 基线（非 Memory 表）
    │
    ├─ step = 1（每用户轮次只一次）
    │     ├─ Pin 轨：IDENTITY（必带 ≤300 tok）+ 可选 PREFERENCE 短 Pin（≤150 tok）
    │     ├─ Recall 轨：hybrid search（用户 query）
    │     │     ├─ 全桶搜索（不限类型）
    │     │     ├─ embedding cosine * 0.7 + text_rank * 0.3 融合排序
    │     │     ├─ confidence 加权
    │     │     ├─ 长期记忆取前 8 条
    │     │     └─ 短期记忆（JOURNAL/LESSON）取前 2 条
    │     ├─ Token 控制
    │     │     ├─ Pin 合计 ≤400 tok
    │     │     ├─ Preload 合计 ≤2000 tok
    │     │     └─ 总条数 ≤10 条
    │     ├─ 命中记录调用 touchAccessed()
    │     └─ 注入 <memory_preload> 块到 system prompt
    │
    ├─ step > 1（同轮 tool 循环）
    │     └─ 不再自动 Preload
    │
    └─ LLM 执行中按需调用工具
          ├─ memory_search → 任意类型（含 archived 可选）
          └─ session_search → 聊天原文
```

### 6.4 Pin 加载

```sql
SELECT * FROM agentrt_memory
WHERE user_id = ?
  AND workspace_scope = ''
  AND memory_type IN ('IDENTITY', 'PREFERENCE')
  AND status = 'ACTIVE'
ORDER BY
  CASE memory_type WHEN 'IDENTITY' THEN 0 ELSE 1 END,
  confidence DESC
LIMIT 3
```

- **IDENTITY** 必带（≤300 tok）
- **PREFERENCE** 可选短 Pin（≤150 tok），与 IDENTITY 合计 ≤400 tok
- 按 confidence 降序取最可靠的

### 6.5 Preload（hybrid search）

```sql
SELECT *,
  (cosine_similarity(embedding, ?) * 0.7
   + text_rank(content, ?) * 0.3) * confidence AS score
FROM agentrt_memory
WHERE user_id = ?
  AND (workspace_scope = ? OR workspace_scope = '')
  AND status = 'ACTIVE'
ORDER BY score DESC
```

后处理：
- 长期记忆取前 8 条
- 短期记忆（JOURNAL/LESSON）取前 2 条
- 总条数 ≤10
- 总 token ≤2000（硬截断）
- 命中记录调用 `touchAccessed()`

### 6.6 注入格式

```xml
<memory_preload>
  <pin>
    <identity>用户是一名 Java 后端工程师，偏好中文交流</identity>
    <preference>喜欢简洁的代码风格，不喜欢过度注释</preference>
  </pin>
  <recall>
    <portrait chapter="技术栈与决策">项目使用 Spring Boot 3.4 + PostgreSQL...</portrait>
    <practice>习惯小步提交，每次提交附带测试</practice>
    <lesson>2026-06-10：MCP 超时问题；原因是连接池未配置；修正：添加 pool.maxSize=10</lesson>
  </recall>
</memory_preload>
```

### 6.7 各类型加载策略

| 记忆类型 | Pin step=1 | Preload step=1 | memory_search |
|:---------|:-----------|:---------------|:--------------|
| IDENTITY | ✅ 必带（智能体/分身未定义时） | — | ✅ |
| PREFERENCE | ⚠️ 可选短 Pin（智能体/分身未定义时） | ✅ 相关时 | ✅ |
| PRACTICE | — | ✅ 相关时 | ✅ |
| PROJECT_PORTRAIT | — | ✅ 主召回 | ✅ |
| PROJECT_JOURNAL | — | ≤2 条（短期名额） | ✅ |
| PROJECT_LESSON | — | ≤2 条（短期名额） | ✅ |

### 6.8 Token 预算

| 池子 | 默认上限 | 内容 |
|------|----------|------|
| Pin 合计 | ≤400 tok | IDENTITY ≤300 + PREFERENCE ≤150 |
| Preload 合计 | ≤2000 tok | 长期 ≥80%；短期 ≤20% 且 ≤2 条 |
| 单条 | ≤300 字 | 与写入原子一致 |
| Preload 条数 | ≤10 条 | 长期 7～8 条，短期 0～2 条 |

---

## 7. 工具 API 设计

### 7.1 memory_write

```json
{
  "name": "memory_write",
  "description": "写入一条记忆。系统自动识别挂载范围。",
  "parameters": {
    "type": {
      "type": "string",
      "enum": ["IDENTITY", "PREFERENCE", "PRACTICE", "PROJECT_PORTRAIT", "PROJECT_JOURNAL", "PROJECT_LESSON"],
      "description": "记忆类型"
    },
    "content": {
      "type": "string",
      "description": "记忆内容，≤300 字（PROJECT_PORTRAIT 除外）"
    },
    "chapter": {
      "type": "string",
      "enum": ["概况与架构", "技术栈与决策", "协作与流程", "进展与里程碑"],
      "description": "仅 PROJECT_PORTRAIT 时必填，指定写入哪个章节"
    }
  },
  "required": ["type", "content"]
}
```

**返回**：`{ "success": true, "memoryId": 123 }`

### 7.2 memory_search

```json
{
  "name": "memory_search",
  "description": "搜索记忆库，返回相关记忆条目。",
  "parameters": {
    "query": { "type": "string", "description": "搜索查询" },
    "types": {
      "type": "array",
      "items": { "type": "string", "enum": ["IDENTITY", "PREFERENCE", "PRACTICE", "PROJECT_PORTRAIT", "PROJECT_JOURNAL", "PROJECT_LESSON"] },
      "description": "可选，限定搜索类型"
    },
    "include_archived": { "type": "boolean", "default": false },
    "limit": { "type": "integer", "default": 10, "maximum": 50 }
  },
  "required": ["query"]
}
```

**返回**：

```json
{
  "results": [
    {
      "id": 123, "type": "PROJECT_LESSON",
      "content": "MCP 超时问题；原因是连接池未配置；修正：添加 pool.maxSize=10",
      "confidence": 0.95, "created_at": "2026-06-10T08:30:00Z", "score": 0.87
    }
  ],
  "total": 3
}
```

### 7.3 session_search

```json
{
  "name": "session_search",
  "description": "搜索历史会话中的聊天消息原文。",
  "parameters": {
    "query": { "type": "string", "description": "搜索关键词或语义查询" },
    "session_id": { "type": "string", "description": "可选，限定搜索指定 session" },
    "limit": { "type": "integer", "default": 10, "maximum": 50 }
  },
  "required": ["query"]
}
```

**返回**：

```json
{
  "results": [
    {
      "session_id": "sess_abc123", "role": "assistant",
      "content": "...匹配的聊天内容...",
      "created_at": "2026-06-13T14:20:00Z", "score": 0.82
    }
  ],
  "total": 5
}
```

### 7.4 工具注册

三个工具在 `ToolCallExecutor` / `ToolRegistry` 中注册为内置工具，与现有的 `find`、`read` 等工具同级。当 `memory.enabled=false` 时不注册。

---

## 8. 定时 Job 设计

### 8.1 三个 Job 总览

| Job | Handler 名称 | 触发频率 | 职责 |
|-----|-------------|----------|------|
| `MemoryExtractJob` | `memory.extract` | 每 5 分钟 | 扫描近期 session，增量抽取流水/教训 |
| `MemoryConsolidateJob` | `memory.consolidate` | 每天凌晨 2:03 + 条件触发 | 短期记忆沉淀进画像 |
| `MemoryMaintainJob` | `memory.maintain` | 每天凌晨 2:30 | 衰减、归档、清理、去重、补 embedding |

复用项目已有的 job 机制，注册为内置 Scheduled Job Handler。

### 8.2 MemoryExtractJob

**调度配置：**

```yaml
memory:
  jobs:
    extract:
      enabled: true
      interval: 5m
      sessionWindow: 24h
      maxSessionsPerRun: 20
```

**执行细节：**
- 单次最多处理 20 个 session
- 每个 session 独立事务，失败不影响批次
- 抽取结果写入 `session.data.memoryExtract` 状态字段

**抽取状态字段（存 session `data` JSON）：**

```json
{
  "memoryExtract": {
    "lastMessageId": "...",
    "messageFingerprint": "...",
    "lastExtractAt": 1718280000000,
    "extractedCount": { "journal": 2, "lesson": 1 }
  }
}
```

### 8.3 MemoryConsolidateJob

**调度配置：**

```yaml
memory:
  jobs:
    consolidate:
      enabled: true
      cron: "0 3 2 * * *"
      thresholdTrigger:
        minShortTermEntries: 10
        minIntervalHours: 12
      activeWriteProtectionDays: 7
```

**执行细节：**
- 按章节独立更新，不重写整篇画像
- 主动写入保护：章节 7 天内有 ACTIVE 主动写入则跳过
- 沉淀完成后短期记忆标记 ARCHIVED

### 8.4 MemoryMaintainJob

**调度配置：**

```yaml
memory:
  jobs:
    maintain:
      enabled: true
      cron: "0 30 2 * * *"
```

**执行细节：**
- 衰减按类型分系数（长期 λ=0.001/天，短期 λ=0.01/天）
- 访问加权：`updated_at` 在被检索时已刷新，自然保护常用记忆
- 归档条件：`confidence < 0.2 AND created_at > 90 days`
- 清理条件：`ARCHIVED AND updated_at > 180 days`

### 8.5 Job 安全机制

- **幂等性**：每个 Job 记录执行状态，重复执行不产生重复数据
- **锁机制**：复用项目 job 机制的并发控制，同一 Job 不并行执行
- **错误处理**：单条处理失败不影响批次，记录失败日志继续下一条
- **超时保护**：单次 Job 执行设置最大时间（10 分钟），超时中断并记录

---

## 9. workspace_scope 解析

### 9.1 解析规则（优先级从高到低）

| 优先级 | 条件 | `workspace_scope` |
|:-------|:-----|:------------------|
| 1 | 用户分身 | `avatar:{avatarDir}` |
| 2 | 存在 `agents/{agentDirId}/` | `agent:{agentDirId}` |
| 3 | 前端 `directory` | `wspace:*` 或 `path:*` |
| 4 | 兜底 | `agent:{agentName}`（尽量避免） |

### 9.2 关键行为

- 同目录下 plan / build / ask **共享** workspace 记忆
- 换目录 **隔离** 记忆（不同项目各自独立）
- 用户层记忆（IDENTITY/PREFERENCE/PRACTICE）不受 workspace 影响，始终 `workspace_scope = ''`

### 9.3 Job 中的使用

```java
String scope = MemoryWorkspaceScope.resolve(
    session.getLastAgent(),      // 消息中最后的 agent
    session.getDirectory()       // session 记录的目录
);
// 禁止仅按 agent 名解析为 "agent:build"
```

### 9.4 读取时的 scope 匹配

```sql
WHERE user_id = ?
  AND (workspace_scope = ? OR workspace_scope = '')
```

---

## 10. 系统集成

### 10.1 TurnPromptBuilder 集成

```java
public String buildStep1Prompt(TurnContext ctx) {
    StringBuilder system = new StringBuilder();
    String baseline = buildKnowledgeBaseline(ctx);  // .agent 基线（含智能体/分身定义）
    system.append(baseline);

    if (memoryConfig.isEnabled()) {
        String userId = ctx.getUserId();
        String scope = MemoryWorkspaceScope.resolve(ctx.getAgent(), ctx.getDirectory());

        // 智能体/分身优先级：检查基线是否已定义身份/偏好
        boolean agentHasIdentity = baselineContainsIdentity(baseline);
        boolean agentHasPreference = baselineContainsPreference(baseline);

        List<Memory> pins = memoryService.loadPin(userId);
        // 过滤：智能体已定义的字段不注入记忆版本
        pins = pins.stream()
            .filter(m -> !(agentHasIdentity && m.getType() == IDENTITY))
            .filter(m -> !(agentHasPreference && m.getType() == PREFERENCE))
            .toList();

        List<Memory> recalls = memoryService.loadForPreload(userId, scope, ctx.getUserQuery());

        system.append(formatMemoryPreload(pins, recalls));
    }

    return system.toString();
}
```

### 10.2 ToolRegistry 集成

```java
public void registerMemoryTools() {
    if (!memoryConfig.isEnabled()) return;

    register("memory_write", MemoryTools::memoryWrite);
    register("memory_search", MemoryTools::memorySearch);
    register("session_search", MemoryTools::sessionSearch);
}
```

### 10.3 MainLoopRunner 调整

- **删除** `cleanupSession()` 中的 `triggerMemoryExtraction()` 调用
- **删除** `memoryFlushedSessions` 和 `MemoryFlushConfig` 相关代码
- 消息全量落库由现有逻辑保证，记忆抽取完全由 ExtractJob 异步处理

---

## 11. 现有代码处理

### 11.1 删除（~17 个文件）

**存储层：**
- `FileMemoryStore` — 文件存储不再需要（保留接口，不做实现）
- `MemoryFactory` — 不再需要存储后端切换
- `IndexManager` — MEMORY.md 索引不再需要
- `MemoryAttachment` / `MultimodalSearch` — 多模态不在新设计范围

**写入路径：**
- `DailySessionLogBuilder` — 每日摘要改为增量抽取
- `MemoryMarkdown` — 被动写入 Markdown 模板不再使用
- `MemorySource` — ACTIVE/FLUSH/PASSIVE 枚举，新设计无 FLUSH
- `ColdStorage` — 独立归档表改为 status=ARCHIVED

**触发机制：**
- `cleanupSession → triggerExtraction` 链路 — 无会话结束写入
- `memoryFlushedSessions` + `MemoryFlushConfig` — 无压缩 Flush
- `MemoryRefreshScheduler` — 替换为新的 3 个 Job Handler

**工具：**
- 删除 `memory_get`、`memory_append`、`memory_list`、`memory_delete`、`memory_validate`
- `MemoryDomain`（team 域）、`MemoryQuotaManager` — 新设计不含

### 11.2 重写（~14 个文件）

| 文件 | 改动要点 |
|------|----------|
| `MemoryType` | 4 类 7 子类型 → 7 个平级枚举 |
| `Memory` 实体 | 字段重构（去掉 path/directory/contentHash/description，加 status/metadata） |
| `MemoryMapper` | 表结构按新 schema 重写 |
| `MemoryService` | 方法集重定义 |
| `MemoryExtractor` → `JournalExtractor` + `LessonExtractor` | 启发式 → LLM |
| `MemoryConsolidator` | 聚类合并 → 按章节独立沉淀 |
| `JobService` → 3 个 Job Handler | 拆分为 Extract/Consolidate/Maintain |
| `HybridSearchPipeline` | 简化权重逻辑 |
| `SmartPreload` / `MemoryPreload` | 新注入格式 |
| `MemoryWorkspaceScope` | 解析规则调整 |
| `MemoryTool` → `MemoryTools` | 7 工具 → 3 工具 |
| `MemoryConfig` | 配置项重构 |
| `TurnPromptBuilder` | 新注入逻辑 |
| `MemoryFacade` | 简化为新 MemoryService 的委托 |

### 11.3 保留（~9 个文件）

| 文件 | 理由 |
|------|------|
| `ContentScanner` | 安全扫描仍然需要 |
| `AuditLog` | 审计日志仍然需要 |
| `PgVectorStrategy` | pgvector 向量检索直接复用 |
| `Bm25Strategy` | BM25 全文检索直接复用 |
| `Reranker` | 搜索结果重排直接复用 |
| `Tokenizer` | token 估算直接复用 |
| `MemoryConfigBinder` | 配置绑定直接复用 |
| `HybridSearchOptions` | 搜索配置 DTO 直接复用 |
| `MemoryRoute` | 路由常量直接复用 |

### 11.4 数据库表处理

- `agentrt_memory` 表 — **重建**（新 schema 不兼容旧字段）
- `agentrt_memory_archive` 表 — **删除**（归档用 status 字段替代）
- `agentrt_audit_log` 表 — **保留**

---

## 12. 配置项

```yaml
memory:
  enabled: false                        # 总开关
  embedding:
    model: bge-m3
    dimension: 1024
    endpoint: http://localhost:8090/embedding
  preload:
    enabled: true
    onlyStep: 1                         # 仅用户轮次 step=1
    maxEntries: 10
    maxTokens: 2000
    shortTermMaxEntries: 2              # 流水+教训合计
    shortTermMaxTokenRatio: 0.2
    includeArchived: false
  pin:
    identityMaxTokens: 300
    optionalPreferenceMaxTokens: 150
  write:
    maxContentLength: 300               # 单条上限（画像除外）
    portraitMaxContentLength: 3000      # 画像单章节上限
    deduplicationThreshold: 0.95        # 去重相似度阈值
  jobs:
    extract:
      enabled: true
      interval: 5m
      sessionWindow: 24h
      maxSessionsPerRun: 20
      journalCapPerSession: 2
      journalCapPerDay: 5
      lessonCapPerSession: 1
      lessonCapPerDay: 3
      extractionSimilarityThreshold: 0.9  # 抽取去重阈值
    consolidate:
      enabled: true
      cron: "0 3 2 * * *"
      thresholdTrigger:
        minShortTermEntries: 10
        minIntervalHours: 12
      activeWriteProtectionDays: 7
      minEntriesToConsolidate: 3
      relevanceThreshold: 0.5           # 短期记忆与章节相关性阈值
    maintain:
      enabled: true
      cron: "0 30 2 * * *"
      archiveConfidenceThreshold: 0.2
      archiveMinAgeDays: 90
      deleteArchivedAgeDays: 180
      deduplicationThreshold: 0.95
      decay:
        longTermLambda: 0.001           # 长期记忆衰减系数/天
        shortTermLambda: 0.01           # 短期记忆衰减系数/天
```

---

## 13. 结构一览

```
用户 global · 长期
├── 个人身份 (IDENTITY)        ← 智能体/分身已定义时以智能体为准
├── 个人偏好 (PREFERENCE)      ← 智能体/分身已定义时以智能体为准
└── 个人惯例 (PRACTICE)

用户 + workspace_scope
├── 长期
│   └── 项目画像 (PROJECT_PORTRAIT) — 四章定稿
└── 短期
    ├── 项目流水 (PROJECT_JOURNAL)  ──沉淀──▶ 项目画像
    └── 项目教训 (PROJECT_LESSON)   ──沉淀──▶ 项目画像
```

**写入链路：**

```
主动 memory_write ──→ MemoryService.write()
定时 extract     ──→ MemoryService.batchWrite()
定时 consolidate ──→ MemoryService.updatePortraitChapter()
定时 maintain    ──→ MemoryService.decayAndArchive() / deduplicate()
```

**读取链路：**

```
step=1 Pin     ──→ MemoryService.loadPin()
step=1 Preload ──→ MemoryService.loadForPreload()
按需工具       ──→ MemoryService.search() / searchSession()
```
