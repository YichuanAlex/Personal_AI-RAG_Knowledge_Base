# RAG 检索增强（Memory Preload）

在本项目中，RAG 主要指：**推理第一轮 Turn 前**，从 Memory 库检索与当前用户问题相关的条目，以 `<memory_preload>` 系统消息注入 LLM 上下文。

（无独立向量库产品；检索链路与 Memory、Embedding 配置绑定。）

## 数据流

```
LoopTurn.runMainTurn (step == 1)
    │
    ▼
loadMemoryPreload(sessionId)  ← LoopTurn 内
    │
    ▼
MemoryPreload.loadPreload / MemoryService.loadPreload
    │
    ├─ memory.enabled && preload.enabled ?
    ├─ MemoryService.search(userQuery, maxEntries, minScore)
    │     └─ 当前实现：关键词 contains；embedding 路径见 EmbeddingService
    ├─ 可选 Reranker.rerank (core/memory/Reranker)
    └─ 格式化为:
         <memory_preload>
         Relevant context from previous interactions:
         - [path] content
         </memory_preload>
    │
    ▼
aiMessages.add(new SystemMessage(preloadText))
    │
    ▼
SessionProcessor → LLM
```

## 关键类

| 类 | 路径 | 作用 |
|----|------|------|
| `MemoryPreload` | `core/memory/` | 预加载门面 |
| `MemoryService.loadPreload` | `base/service/` | 搜索 + 拼块 + token 预算 |
| `EmbeddingService` | `base/service/` | 调用 embedding API（BGE 等） |
| `Reranker` | `core/memory/` | 二次排序（启发式，可换 cross-encoder） |
| `FileMemoryStore` / `PgMemoryStore` | `core/memory/` | 向量/文本存储（视模式） |

## 配置

```yaml
memory:
  enabled: true
  embedding:
    enabled: true
    provider: embedding-bge
    model: bge-m3
  preload:
    enabled: true
    maxTokens: 2000
    maxEntries: 10
  rerank:
    enabled: false
```

`LLMLoopTurn` 仅在 **embedding.enabled** 为 true 时调用 preload（与 TS 行为对齐处见代码注释）。

## 与 memory_* 工具的区别

| | memory_* 工具 | RAG Preload |
|---|---------------|-------------|
| 触发 | LLM 主动调用 | 每轮 step=1 自动 |
| 目的 | 读写持久记忆 | 检索已有记忆注入上下文 |
| 可见性 | 前端 Tool Part | 一般不单独展示（系统消息） |

## Agent 显式检索

LLM 仍可调用 `memory_search` 做按需检索；Preload 是**被动**召回。

## 测试

- 先 `memory_write` 再新会话提问相关主题，观察是否引用历史（间接验证）
- 配置关闭 `preload.enabled` 做 A/B 对比

## TS 对照

`backend/src/memory/MemoryPreload.ts`、`EmbeddingService` 等价逻辑
