# AgentRT Java 架构说明

> **详细架构点文档 → [`architecture/`](./architecture/README.md)**（推理循环、内置工具、MCP、Interact、Skills、Memory、RAG、Compaction）

摘要见 [`../../AGENTS.md`](../../AGENTS.md) §4。TS 对照：`/Users/admin/Documents/github/wxp-ont/ihs_mdt/agentrt/backend`。

## 快速链路

```
chatmsg → ChatController → PromptService → MainLoopRunner → LoopTurn
  → SessionProcessor / StreamDispatch → ToolCallExecutor → (继续或结束)
```

Interact 恢复：`ResumeWorker` → `mainLoopPublic`

## 架构点速查

| 主题 | 文档 |
|------|------|
| 推理循环 | [architecture/inference-loop.md](./architecture/inference-loop.md) |
| bash / read / write … | [architecture/builtin-tools.md](./architecture/builtin-tools.md) |
| MCP | [architecture/mcp-tools.md](./architecture/mcp-tools.md) |
| Interact | [architecture/interact.md](./architecture/interact.md) |
| Skills | [architecture/skills.md](./architecture/skills.md) |
| Memory | [architecture/memory.md](./architecture/memory.md) |
| RAG | [architecture/rag.md](./architecture/rag.md) |
| Compaction | [architecture/compaction.md](./architecture/compaction.md) |
