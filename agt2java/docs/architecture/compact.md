# 上下文压缩（Compaction）

会话消息过长或 token 溢出时，通过**五层渐进式压缩管道**对消息链做截断、折叠、摘要，保证后续 Turn 仍在模型上下文窗口内。

## 架构总览

```
入口 A/B/C
    │
    ▼
CompactionPipeline（编排器）
    │
    ├─ OverflowDetector（溢出检测，基础设施）
    │
    ├─ L0 TokenEstimatorV2（token 估算，基础设施）
    │
    ├─ L1 ToolBudgetHandler ── 工具结果截断
    ├─ L2 SnipCompact ──────── 逐条截断
    ├─ L3 MicroCompact ─────── 微压缩（时间/计数触发）
    ├─ L4 AutoCompactHandler ─ 摘要压缩（含熔断器）
    │     ├─ PostCompactRecovery ── 恢复管道
    │     └─ QualityChecker ─────── 质量校验
    └─ L5 PtlEmergencyHandler ─ 紧急降级
```

L0 和 OverflowDetector 是**基础设施**，不是压缩层。L1–L5 是压缩层，逐层递进，任一层解决溢出后即停止。

## 双路径存储架构

压缩结果与原始消息**分离存储**，两条读取路径互不干扰：

```
前端路径（原始消息）：
  MessageService.getMessages(sessionId)
  → MessageCacheManager → 原始消息列表（完整，不受压缩影响）
  → 用户滚动查看所有历史消息

LLM 路径（压缩上下文 + 新消息）：
  CompactContextService.getLLMMessages(sessionId)
  → CompactContext.compactMessages（压缩结果）
  + 原始消息中 ID > last_covered_msg_id 的部分
  → 仅供 LLM 使用，前端不可见
```

### agentrt_compact 表

每个会话一行，重新压缩时 UPDATE 覆盖：

```sql
CREATE TABLE agentrt_compact (
    session_id   VARCHAR(64)  PRIMARY KEY,
    compact_data TEXT          NOT NULL,    -- PipelineResult JSON
    last_covered_msg_id VARCHAR(64),        -- 管道输出中最后一条原始消息 ID
    layer        INT           NOT NULL,
    token_count  INT           NOT NULL,
    compact_at   BIGINT        NOT NULL,
    created_at   TIMESTAMP     DEFAULT CURRENT_TIMESTAMP,
    updated_at   TIMESTAMP     DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP
);
```

### 内存与 DB

- **内存**：`ConcurrentHashMap<sessionId, CompactContext>`，Java 对象格式，LLM 立即可读
- **DB**：`compact_data` 为 JSON 字符串，加载时反序列化回内存
- **写入**：内存立即写 + DB 异步写，DB 失败不阻塞
- **CompactContextService**：门面类，提供 `getLLMMessages()` / `save()` / `loadFromDb()` / `clear()`

### 关键改造点

- `MainLoopRunner.scanMessageState()` → `CompactContextService.getLLMMessages()`（LLM 读取路径）
- `CompactBridge` → 写入 `CompactContextService.save()`（不再调用 `MessageService.replaceMessages()`）
- SSE 事件 → `session.compact.created`（不再广播 `message.removed`）
- 原始消息始终完整保留，前端滚动不受压缩影响

## 三个触发入口

- **入口 A — PRE_CHECK**：Turn 开始前预检查，阈值 = modelTokenLimit × 80% - buffer
- **入口 B — POST_CHECK**：Turn 完成后后检查，阈值 = modelTokenLimit × 85% - buffer
- **入口 C — PTL_ERROR**：API 报 PTL 超限错误驱动，跳过 L1–L4，直接进 L5

入口枚举类：`EntryPoint`（PRE_CHECK / POST_CHECK / PTL_ERROR）

## 执行路径

**入口 A/B**（从 L1 开始逐层试探）：

```
L1 → 不超限? 停 → L2 → 不超限? 停 → L3 → 不超限? 停
→ L4（熔断器 OPEN? 跳 L5）→ 不超限? 停（+ 恢复 + 质量校验）
→ L5（仍超限或熔断器 OPEN）
```

**入口 C**（直接跳 L5）：

```
L5 紧急降级 → 折叠长文本 → 保留最近消息 → PTL 重试循环
```

## 各层详解

### L0 — Token 估算（基础设施）

- 类：`L0TokenEstimatorV2`
- 职责：根据 modelId 查模型 token 上限，估算消息列表 token 数
- 静态方法：`estimateTokens(messages)` / `getModelTokenLimit(modelId)`

### L1 — 工具预算

- 类：`L1ToolBudgetHandler`
- 职责：遍历所有消息的工具结果 part，对超过 `maxResultChars` 的结果截断至 `maxResultRatio`
- 保护机制：`protectedTools` 集合中的工具不截断（默认保护 `skill`）

### L2 — 逐条截断

- 类：`L2SnipCompact`
- 职责：按 softTrimThreshold / hardTrimThreshold 两级阈值对长消息做 head+tail 裁剪
- 保护机制：最近 `protectedRecent` 条 assistant 消息不裁剪

### L3 — 微压缩

- 类：`L3MicroCompact`
- 职责：时间/计数双重触发，压缩可 compact 的工具结果
- 触发条件：间隔 > `gapThresholdMinutes` 分钟 或 可 compact 数 > `compactableThreshold`
- 保护机制：保留最近 `keepCompactable` 条结果

### L4 — 自动摘要

- 类：`L4AutoCompactHandler`
- 职责：将前 `summaryRatio`(70%) 消息生成摘要，保留尾部 `tailProtection`(20) 条原始消息
- 输出：1 条 COMPACT 类型摘要消息 + 尾部保护消息
- 当前阶段：简化实现（不调用 LLM），等引擎接入后替换
- 熔断器：`L4CompactionCircuitBreaker`，连续失败 ≥ `maxConsecutiveFailures`(3) 次 → OPEN → 跳 L5

**L4 完成后附加管道**：

- `PostCompactRecovery` — 恢复管道，补充文件、Skill、计划、记忆等上下文
- `CompactQualityChecker` — 质量校验，检查关键词覆盖率等四项指标

### L5 — 紧急降级

- 类：`L5PtlEmergencyHandler`
- 职责：不消耗 LLM，仅做消息裁剪与折叠
- 流程：折叠长文本块 (> 5000 字符) → 保留最近 5 条 → PTL 重试循环
- PTL 重试：每次丢弃最旧 20% 消息，最多重试 3 次
- 重试后仍超限 → 返回 `isFatal=true`

## 编排器

`CompactPipeline` 是管道的唯一入口，负责串联各层并根据溢出检测结果决定执行路径。

构造器注入 9 个组件（各层处理器可为 null，管道会跳过对应层级）：

1. `L1ToolBudgetHandler`
2. `L2SnipCompact`
3. `L3MicroCompact`
4. `L4AutoCompactHandler`
5. `L4CompactionCircuitBreaker`
6. `L5PtlEmergencyHandler`
7. `PostCompactRecovery`
8. `CompactQualityChecker`
9. `OverflowDetector`

返回 `PipelineResult`，包含：压缩后消息列表、到达层数、节省 token 数、恢复结果、质量校验结果、是否 FATAL。

## 类清单

**压缩存储架构**：

- `CompactService` — 压缩上下文管理门面（内存缓存 + DB 持久化 + LLM 拼接）
- `CompactContext` — 压缩上下文数据结构（compactMessages + lastOriginalMsgId + layer + tokenCount + compactAt）
- `CompactPersistence` — 压缩上下文 DB 持久化（agentrt_compact 表读写）

**管道与基础设施**：

- `CompactPipeline` — 五层压缩管道编排器
- `PipelineResult` — 管道执行结果封装
- `EntryPoint` — 入口类型枚举（PRE_CHECK / POST_CHECK / PTL_ERROR）
- `OverflowDetector` — 溢出检测器（阈值计算 + 超限判定）
- `L0TokenEstimatorV2` — Token 估算器（静态工具类）

**压缩层处理器**：

- `L1ToolBudgetHandler` — L1 工具结果截断
- `L2SnipCompact` — L2 逐条截断
- `L3MicroCompact` / `L3MicroCompactResult` — L3 微压缩
- `L4AutoCompactHandler` — L4 自动摘要
- `L4CompactionCircuitBreaker` — L4 熔断器（三态：CLOSED / OPEN / HALF_OPEN）
- `L5PtlEmergencyHandler` / `L5EmergencyResult` — L5 紧急降级

**恢复与质量**：

- `PostCompactRecovery` — 压缩后恢复管道
- `RecoveryContext` — 恢复上下文
- `RecoveryResult` — 恢复结果
- `CompactQualityChecker` — 质量校验器
- `QualityCheckResult` — 质量校验结果

**错误分类**：

- `ErrorClassifier` — 错误分类器
- `ErrorClassification` — 错误分类枚举

## 配置

`CompactionConfig` 包含 9 个内部配置类，对应各层参数：

```yaml
compaction:
  auto: true
  prune: true
  overflow:
    preCheckRatio: 0.80        # 入口A阈值比例
    postCheckRatio: 0.85       # 入口B阈值比例
  toolBudget:
    maxResultChars: 400000     # L1 单工具结果字符上限
    maxResultRatio: 0.30       # L1 截断保留比例
    protectedTools: [skill]    # L1 受保护工具
  snip:
    softTrimThreshold: 0.30    # L2 软裁剪触发比例
    hardTrimThreshold: 0.50    # L2 硬清除触发比例
    headTailChars: 1500        # L2 头尾保留字符
    protectedRecent: 3         # L2 保护最近N条
  micro:
    gapThresholdMinutes: 60    # L3 时间触发阈值
    compactableThreshold: 5    # L3 计数触发阈值
    keepCompactable: 5         # L3 保留最近N条
  autoCompact:
    summaryRatio: 0.70         # L4 摘要比例
    tailProtection: 20         # L4 尾部保护条数
    maxConsecutiveFailures: 3  # L4 熔断器阈值
    autoCompactBuffer: 13000   # L4 预留 token buffer
  emergency:
    foldThresholdChars: 5000   # L5 折叠阈值
    keepEmergency: 5           # L5 保留条数
    ptlRetryDiscardRatio: 0.20 # L5 重试丢弃比例
    ptlMaxRetries: 3           # L5 最大重试次数
  recovery:
    maxFiles: 5                # 恢复最大文件数
    maxSkills: 5               # 恢复最大 Skill 数
    memorySearchCount: 5       # 记忆搜索条数
  quality:
    keywordCoverageRatio: 0.50 # 质量校验关键词覆盖率
```

## 与 Memory 关系

- **Compaction**：缩短**当前会话**消息链
- **Memory flush**：把要点写入**长期记忆**再压缩（`memoryFlush.enabled`）
- **RAG preload**：下轮从 memory **读回**相关片段
- **PostCompactRecovery**：压缩后从 RecoveryContext 恢复文件/Skill/计划/记忆片段

详见 [memory.md](./memory.md)。

## 改这里时检查

- 压缩后 CompactContextService.getLLMMessages() 是否正确拼接 compact + 新原始消息
- last_covered_msg_id 是否指向管道输出中最后一条原始消息（非摘要消息）
- 原始消息是否始终完整（MessageService.replaceMessages 不再被压缩流程调用）
- 前端滚动是否不受压缩影响（MessageService.getMessages 仍返回完整原始消息）
- 前端会话是否仍能继续 tool call
- summary Message 是否被 `MessageConverter` 正确纳入后续 prompt
- 熔断器状态是否在会话间正确维护
- 各层处理器为 null 时管道是否正确跳过
- PipelineResult 的 `isFatal` 是否被上层正确处理（终止/reset）
- DB 异步写入失败是否不影响主循环（内存数据仍有效）
- 第二次压缩的 last_covered_msg_id 是否正确更新
