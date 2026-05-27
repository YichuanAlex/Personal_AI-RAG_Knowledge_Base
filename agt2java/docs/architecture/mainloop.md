# 推理循环（Inference Loop）

## 1. 编排

```
ChatController.prompt_async / PromptService.prompt
  → MainLoopRunner.mainLoop(sessionId, extraSystemPrompt)
       while (true) 解析最近 user/assistant/tool 消息
         ├─ subtask part      → LoopSubtask.runSubtask
         ├─ compaction task   → LoopCompaction.runCompactionTask
         ├─ overflow          → LoopCompaction.runOverflowFlushAndCreate
         └─ 正常轮次          → LoopTurn.runMainTurn
                → SessionProcessor.process (Flux 流)
                → StreamDispatch (SSE: message.part.updated)
                → ToolCallExecutor (若有 tool calls)
                → AfterLoopHandler
```

迁移路径：`PromptEntry.prompt` → `MainLoop.loop`（逻辑与上类似，类不同）。

## 关键类

| 类 | 路径 | 作用 |
|----|------|------|
| `MainLoopRunner` | `chat/loop/` | 互斥锁、排队、abort、分支调度 |
| `MainLoop` | `chat/loop/` | TS 对齐版主循环 |
| `LLMLoopTurn` | `chat/loop/` | 单轮：拼 prompt、preload、调 LLM |
| `SessionProcessor` | `chat/loop/` | 消费 `Flux<ChatResponse>` |
| `StreamDispatch` | `chat/handler/` | 流式 Part + SSE |
| `ToolCallExecutor` | `chat/loop/` | 批量执行 tool calls |
| `AfterLoopHandler` | `chat/handler/` | 轮次收尾、是否继续 |
| `PromptService` | `chat/core/` | Spring 门面、工具注册 |
| `MessageConverter` | `msg/convert/` | Message ↔ Spring AI Message |

## 单轮 Turn 内部

```
LoopTurn.runMainTurn
  1. ResolveTools / AgentResolver — 解析 agent、模型、工具列表
  2. 创建 assistant Message + Parts
  3. SystemPromptBuilder.buildSystemPrompt
  4. MessageConverter.toModelMessages(历史)
  5. [step=1] MemoryPreload → 注入 <memory_preload>     ← 见 rag.md
  6. SessionProcessor.process → ChatModel.stream/call
  7. 持久化 Part / Message
```

## 状态与并发

- **会话互斥**：`PromptStateEntry.busy`，同 session 同时只跑一个 loop
- **排队**：busy 时 `wait(queueTimeout)`，超时 409
- **中止**：`MainLoopRunner.requestAbort` → 流与工具阶段检查 `isAbortRequested`
- **Session 状态 SSE**：`SessionStateTracker` → `session.status`

## SSE 输出

必须通过 `ProcessorContext.emitPartUpdated` / `emitMessageUpdated` 推送，**禁止** `assistant.*` 事件。见 `../superpowers/specs/2026-05-13-sse-event-alignment-design.md`。

## TS 对照

| TS | Java |
|----|------|
| `session/prompt/one/MainLoop.ts` | `MainLoop` + `MainLoopRunner` |
| `session/prompt/one/LoopTurn.ts` | `LLMLoopTurn` |
| `session/prompt/one/SessionProcessor.ts` | `SessionProcessor` |
| `session/prompt/run/PromptEntry.ts` | `PromptEntry` |

## 改这里时检查

- HTTP 与 `MainLoop` 两条路径是否都要改
- 工具执行后是否触发新一轮 loop
- Interact suspend 后是否由 `ResumeWorker` 恢复（见 [interact.md](./interact.md)）
