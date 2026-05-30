# AgentRT Java 架构目录

> 工作区约定见 [`../../AGENTS.md`](../../AGENTS.md)。TS 对照：`/Users/admin/Documents/github/wxp-ont/ihs_mdt/agentrt/backend`。

本目录按**架构点**拆分说明，便于改某一块时快速定位代码与数据流。

## 架构点索引

| 架构点 | 文档 | 核心包/类 |
|--------|------|-----------|
| 推理循环 | [inference-loop.md](./mainloop.md) | `chat/loop/`、`chat/handler/` |
| 内置 CLI 工具 | [builtin-tools.md](./builtintools.md) | `tools/fs/`、`tools/shell/`、`tools/net/`… |
| MCP 工具 | [mcp-tools.md](./mcptools.md) | `core/mcpsdk/`、`tools/mcp/` |
| MCP 四大特性实现计划 | [mcp-four-features-plan.md](./mcp-four-features-plan.md) | mcp_search、熔断器、超时、循环护栏 |
| 人机交互 Interact | [interact.md](./interact.md) | `core/interact/`、`tools/interact/` |
| Skills | [skills.md](./skills.md) | `core/skills/`、`tools/agent/SkillTool` |
| 记忆 Memory | [memory.md](./memory.md) | `core/memory/`、`tools/mem/` |
| RAG 检索增强 | [rag.md](./graphrag.md) | `MemoryPreload`、`EmbeddingService` |
| 上下文压缩 Compaction | [compaction.md](./compact.md) | `chat/loop/LoopCompaction`、`sess/flow/` |

## 总览：一次对话里各块怎么串

```
用户消息 (chatmsg)
    │
    ▼
ChatController → PromptService → MainLoopRunner          ← inference-loop
    │
    ├─ LoopTurn
    │     ├─ SystemPrompt + MessageConverter
    │     ├─ MemoryPreload (RAG)                         ← rag / memory
    │     └─ SessionProcessor → StreamDispatch (SSE)
    │           └─ LLM 流式输出 → tool calls
    │
    ├─ ToolCallExecutor                                  ← builtin-tools / mcp / interact / skill
    │     ├─ bash / read / write / …
    │     ├─ MCP 远程工具 (mdt-clinical 等)
    │     ├─ ask_question / display_surface → suspend   ← interact
    │     └─ skill → 加载 SKILL 内容                    ← skills
    │
    ├─ 分支：subtask / compaction / overflow             ← compaction
    │
    └─ AfterLoopHandler → 下一轮或结束

Interact 恢复：ResumeWorker → mainLoopPublic            ← interact
```

## 两条 HTTP 主循环（改代码时注意）

| 路径 | 入口 | 说明 |
|------|------|------|
| **生产** | `PromptService` → `MainLoopRunner` | chatmsg `prompt_async` 走这条 |
| **迁移** | `PromptEntry` → `MainLoop` | `/command` 等，与 TS 1:1 对齐中 |

详见 [inference-loop.md](./mainloop.md)。

## 配置入口

| 配置块 | 文件 | 影响架构点 |
|--------|------|------------|
| `memory.*` | `application.yml` / `application-local.yml` | memory、rag |
| `compaction.*` | 同上 | compaction |
| `mcp.*` | 同上 | mcp-tools |
| `skills` / `bundles` | 同上 | skills |
| `permission.*` | 同上 | builtin-tools、bash |
| `enabled_providers` | 同上 | inference-loop |

## 相关文档

- SSE 协议：`../superpowers/specs/2026-05-13-sse-event-alignment-design.md`
- 测试用例：`../testcase/`
- 代码规范：`../conventions.md`
