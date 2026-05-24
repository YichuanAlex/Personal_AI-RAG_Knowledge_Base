# 上下文压缩（Compaction）

会话消息过长或 token 溢出时，** summarization + 剪枝**，必要时先 **memory flush**，保证后续 Turn 仍在模型上下文窗口内。

## 触发点（主循环内）

`MainLoopRunner` / `MainLoop` 每轮扫描消息末尾：

```
发现 compaction task part  → LoopCompaction.runCompactionTask
发现 overflow 条件         → LoopCompaction.runOverflowFlushAndCreate
```

## 两种路径

### 1. Compaction Task（显式压缩任务）

```
LoopCompaction.runCompactionTask
  → SessionCompaction.process (sess/flow/)
  → LLM 生成对话摘要
  → 写入 summary assistant Message (finish=compaction, summary=true)
  → 返回 STOP 或 CONTINUE
```

### 2. Overflow Flush + Auto Compaction

```
LoopCompaction.runOverflowFlushAndCreate
  若 compaction.memoryFlush.enabled 且本会话未 flush:
    → 插入 synthetic user 消息，提示模型写入 memory
    → LoopTurn.runMainTurn (flush turn)
  → SessionCompaction.create({ auto: true })
```

`memoryFlushedSessions` 在 `MainLoopRunner` 中跟踪，避免重复 flush。

## 关键类

| 类 | 路径 | 作用 |
|----|------|------|
| `LoopCompact` | `chat/loop/` | overflow + task 入口 |
| `SessionCompaction` | `sess/flow/` | 摘要生成、创建 compaction 记录 |
| `CompactionTaskInput` | `chat/input/` | 任务输入 DTO |
| `OverflowCreateInput` | `chat/input/` | overflow 输入 DTO |

## 配置

```yaml
compaction:
  auto: true
  prune: true
  memoryFlush:
    enabled: false   # 溢出前先写 memory
```

与 `memory.*` 配合见 [memory.md](./memory.md)。

## 与 RAG / Memory 关系

- **Compaction**：缩短**当前会话**消息链
- **Memory flush**：把要点写入**长期记忆**再压缩
- **RAG preload**：下轮从 memory **读回**相关片段

## TS 对照

`backend/src/session/prompt/one/LoopCompaction.ts`、`SessionCompaction.ts`

## 改这里时检查

- 压缩后会话是否仍能继续 tool call
- summary Message 是否被 `MessageConverter` 正确纳入后续 prompt
- overflow 是否与双主循环（Runner / MainLoop）都生效
