# DailyJob `content` 改造计划

> **依据**：[`记忆系统.html`](./记忆系统.html)（SSOT，不引用 `设计方案/记忆设计.md`）  
> **现状**：`JobService.memoryDailyJob` 写入 `Session {id} archived at {epoch}` 占位；`longTerm` 对 daily 正文做 LLM 摘要，与架构图中 LongTerm「调 Consolidator + 衰减 + embedding 补齐」不完全一致。  
> **目标**：DailyJob 产出可分类、可向量化、可被 Consolidator 消费的**会话级日志摘要**；LongTerm 主路径对齐架构。

---

## 1. 背景与目标

### 1.1 架构要求（记忆系统.html 摘录）

| 组件 | 要求 |
|------|------|
| DailyJob | 每 5min 扫描 24h 会话；**写摘要** + **自动写日志**；**短期**被动；conf=0.7 |
| 写管道 | 安全扫描 → 分类推断 → 向量 → 存储 |
| MemoryExtractor | 会话末 forked agent **从对话提炼**（细粒度） |
| Consolidator | ≥24h；emb>0.8 聚类；5 条零散→1 精华 |
| LongTermJob | **调 Consolidator**、衰减淘汰、**embedding 补齐** |
| 互斥 | 仅 Extractor 受 `hasMemoryWritesSince` 约束；DailyJob **不在互斥范围** |

### 1.2 改造目标

1. `agentrt_memory.content`（Daily 域）为**可读日志摘要**，非 epoch 书签。  
2. 配套填充 `description`、`type`（内容推断）、`content_hash`（变更检测）。  
3. 有对话增量才 UPSERT，避免每 5min 空转 embedding。  
4. 与 `memory/extracted/{sessionId}/summary` **分工/去重**，不双份向量。  
5. LongTerm 主路径改为 Consolidator + 补向量；LLM 提升降为补充或删除。

### 1.3 非目标（本阶段不做）

- DailyJob 内默认开启**每会话 LLM 摘要**（档位 C，另开配置项）。  
- 改 chatmsg / SSE 协议。  
- 重写 MemoryConsolidator 聚类算法（仅接入调用）。  
- 实现 MEMORY.md 文件索引双上限（存储层索引，可后续单独立项）。

---

## 2. 字段规范（Daily 域）

**唯一键**：`(directory=daily, user_id, path=sessions/{sessionId}/summary)`

| 字段 | 规范 |
|------|------|
| `content` | 会话级日志摘要（见 §3.2 模板）；长度建议 200–2000 字符，硬上限 4000 |
| `description` | 单行检索摘要，≤150 字；`title` + 关键词 |
| `type` | `MemoryType.inferFromContent(content)` |
| `source` | `PASSIVE` |
| `confidence` | `0.7`（仅新建；更新时保留 decay 后的值，见实现注意） |
| `content_hash` | 基于「消息指纹」或 content 的稳定 hash，用于跳过无变化写入 |
| `embedding` | 仅 content 变化时由 `writePassive` → `PgMemoryStore` 重算 |
| `directory` | 固定 `daily`（不再使用 `daily/YYYY-MM-DD`） |
| `path` | `sessions/{sessionId}/summary` |

---

## 3. 方案设计

### 3.1 组件划分

```
JobService.memoryDailyJob()
    └── DailySessionLogBuilder（新建，core/memory/ 或 base/service/）
            ├── loadSession(sessionId)
            ├── loadMessages(sessionId)          // MessageService
            ├── tryLoadExtractorSummary(...)     // memory/extracted/...
            ├── tryLoadCompactionSummary(...)    // 档位 B，可选 Phase 2
            ├── buildContent() / buildDescription()
            └── shouldSkipWrite(session, existing, fingerprint)
    └── MemoryService.writePassive(dir, user, path, content, type, description)
```

**原则**：Job 只编排；摘要拼装逻辑集中在一个类，便于单测。

### 3.2 `content` 模板（档位 A，默认）

```text
[会话日志] {title|null→无标题} · {sessionId}
时间: {createdAt} ~ {updatedAt} · 消息: {userCount}/{totalCount}
要点:
- {userSnippet1}
- {userSnippet2}   // 最多 2–3 条用户句，各 ≤200 字
助手: {assistantSnippet}  // 可选 1 条，≤200 字
--- 
提取记忆: {extractorPath} · {extractorPreview≤300字}  // 若存在则追加
```

**消息选取规则**：

- 跳过 system/tool 纯 JSON 大块（超 500 字截断）。  
- 优先最近 N 条 `user`（N=3），再取最近 1 条 `assistant`。  
- 与 `MemoryExtractor.capTranscript` 类似上限，避免撑爆 content。

### 3.3 与 Extractor 去重

| 条件 | DailyJob 行为 |
|------|----------------|
| 无 `memory/extracted/{id}/summary` | 正常写日志摘要 |
| 有 Extractor 且 content 非空 | **推荐**：日志摘要 = 元数据 + 「要点」节引用 Extractor 前 300 字；**不**整段复制 Extractor 全文 |
| Extractor 与 Daily  path 不同 | 不 UPSERT 到 extracted path，保持域隔离 |

**不**对 DailyJob 应用 `hasMemoryWritesSince` 互斥（与架构 HTML 一致）。

### 3.4 增量写入（避免 5min 空转）

```
fingerprint = hash(sessionId + messageCount + lastMessageUpdatedAt + lastUserHash)
if existing != null && existing.contentHash == fingerprint:
    skip write
else:
    writePassive(...)
```

`session.updated_at > memory.updated_at` 可作为辅助条件，但以**消息指纹**为准（session 更新但消息未变时不写）。

### 3.5 LongTerm 对齐架构（Phase 3）

**现状**：`isOldEnough(24h)` → `summarizeForLongTerm(LLM)` → 写入 `MEMORY/consolidated/...`。

**目标**（记忆系统.html）：

```
memoryLongTermJob():
  1. embeddingBackfill(limit)     // 已有 SQL：embedding IS NULL
  2. for each userId:
       MemoryConsolidator.consolidate(daily memories, userId)  // 或按 path 批量
  3. persistDecay / archiveCold / autoArchive / deleteExpired  // 保持
  4. （可选）对 Consolidator 产出再做 LLM 精炼 — 非默认
```

**LLM `summarizeForLongTerm`**：Phase 3 改为「Consolidator 不可用时的 fallback」，或删除 daily→MEMORY 直连提升。

---

## 4. 分阶段实施

### Phase 0：准备（0.5d）

- [x] 在 `agt2java/docs/testcase/` 增加用例条目：Daily 摘要内容、description、跳过无变化、Extractor 共存。  
- [x] 确认 DB 无 `daily/%` 遗留（`cleanup_memory_daily_legacy.sql` 已执行则可勾选）。  
- [ ] 记录验收基线：`agentrt_memory` daily 条数、embedding 非空率。

### Phase 1：Daily 摘要生成（档位 A）（1.5d）

| 任务 | 文件 |
|------|------|
| [x] 新增 `DailySessionLogBuilder` | `core/memory/DailySessionLogBuilder.java` |
| [x] 改造 `memoryDailyJob` | `base/service/JobService.java` |
| [x] 单测：空会话、仅 system、有 title、有 Extractor | `test/.../DailySessionLogBuilderTest.java` |

**验收**：

- 跑一轮 daily Job 后，`content` 含 title/时间/要点，**不含** `archived at {纯数字epoch}` 模式。  
- `description` 非空且 ≤150 字。  
- `source=PASSIVE`，`confidence=0.7`。  
- 同一 session 连续两次 Job（无新消息）**不**更新 `updated_at`/embedding。

### Phase 2：Compaction 摘要复用（档位 B，可选）（1d）

- [ ] 调研 L4 摘要落在 `agentrt_message` / part 的 type 字段。  
- [ ] `DailySessionLogBuilder` 增加 `tryLoadCompactionSummary(sessionId)`，有则作为「要点」主文案。  
- [ ] 单测：mock 含 compaction part 的 message 列表。

**验收**：有压缩摘要的 session，Daily `content` 以压缩摘要为主体。

### Phase 3：LongTerm 对齐 Consolidator（1.5d）

| 任务 | 说明 |
|------|------|
| [x] 接入 `MemoryConsolidator` | 对 `directory=daily` 且 `isOldEnough(24h)` 的条目聚类整合 |
| [x] 保留 `summarizeForLongTerm` | 仅作 Consolidator 未命中时的单条 fallback |
| [x] embedding 补齐 | LongTerm 首段 `findNullEmbedding` + `EmbeddingService` |

**验收**：

- 人工造 5+ 条同主题 daily（测试环境），24h 门控可用 mock 时间或调低 `isOldEnough` 仅测试。  
- Consolidator 产出条数减少、content 为精华合并。  
- `embedding IS NULL` 条数下降。

### Phase 4：配置与可观测（0.5d） — 已完成配置项；JobLog 已含 written/skippedUnchanged

在 `memory.schedule.daily` 下增加（`MemoryConfig` + `application.yml`）：

```yaml
memory:
  schedule:
    daily:
      maxMessageSnippets: 3      # 用户句条数
      maxSnippetChars: 200
      maxContentChars: 4000
      skipIfUnchanged: true
```

- [ ] JobLog 增加 `skippedUnchanged` / `written` 计数。  
- [ ] 审计日志 `agentrt_audit_log` 仍可追踪 write。

---

## 5. 测试计划

| 层级 | 内容 |
|------|------|
| 单元 | `DailySessionLogBuilderTest`：拼装、截断、fingerprint、Extractor 引用 |
| 单元 | `MemoryJobTest` 扩展（若仅配置则保持） |
| 集成 | `JobService` + H2/PG testcontainer（可选）：insert session/message → run daily → assert memory row |
| 手工 | `agentrt-verify`：新会话对话 → 等 5min 或调低 interval → 查 PG `content`/`description`/embedding |

**回归**：

- `memory_search` / SmartPreload 不因 daily 占位污染。  
- Extractor 仍写 `memory/extracted/...`，互斥仍仅作用于 Extractor。

---

## 6. 风险与回滚

| 风险 | 缓解 |
|------|------|
| 消息量大导致 Job 变慢 | `maxSessionsPerRun` + 单 session 消息截断 |
| 与 Extractor 内容重复 | 引用式追加，不全文复制 |
| LongTerm 行为变化 | Phase 3 单独上线；保留 fallback LLM |
| embedding 成本上升 | `skipIfUnchanged` 强制开启 |

**回滚**：恢复 `JobService` 占位一行 + 关闭 `skipIfUnchanged`；DB 无需结构变更。

---

## 7. 里程碑与依赖

```mermaid
gantt
  title DailyJob content 改造
  dateFormat YYYY-MM-DD
  section Phase1
  DailySessionLogBuilder     :p1, 2026-05-31, 2d
  section Phase2
  Compaction复用可选        :p2, after p1, 1d
  section Phase3
  LongTerm Consolidator    :p3, after p1, 2d
  section Phase4
  配置与观测               :p4, after p3, 1d
```

**依赖**：`MemoryService.writePassive`、`PgMemoryStore`、`MessageService.getMessages` 可用；cluster 模式 PG 数据源正常。

**总工时（估）**：4–5 人日（含 Phase 2 则 +1）。

---

## 8. 完成定义（DoD）

- [x] DailyJob 写入的 `content` 符合 §3.2，且通过单测。  
- [x] 无变化不重复写入（§3.4）。  
- [x] `description` / `type` / `PASSIVE` / embedding 策略符合 §2。  
- [x] LongTerm 主路径调用 Consolidator（§3.5），与记忆系统.html 一致。  
- [x] `agt2java/docs/testcase/` 有记录 + 浏览器/DB 验收说明（待手工执行）。  
- [x] 不修改 `chatmsg` 代码。

---

## 9. 后续可选（档位 C）

`memory.schedule.daily.llmSummaryEnabled: false`（默认 false）：

- 当 `messageCount > 20` 且档位 A 要点为空时，调用轻量模型生成摘要。  
- 单独配额与超时，避免拖垮 Job 线程池。

不在本计划 Phase 1–4 范围内，需单独评审成本。
