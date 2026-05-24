# 人机交互（Interact）

Agent 需要**用户确认、选答、Surface UI** 时，不阻塞线程等待，而是 **suspend 当前 Turn**，持久化交互请求，待用户回复后 **ResumeWorker** 恢复推理。

## 模型

```
Tool (ask_question / display_surface / await_surface / plan_*)
    → 返回 { __suspend: true }
    → ToolCallExecutor 检测到 suspend，结束当前 Turn
    → InteractService.request() 持久化 InteractRequest
    → SSE: interact.asked

用户在前端操作
    → API 回复 interact
    → InteractService.reply()
    → SSE: interact.replied
    → ResumeWorker 异步触发 PromptService.mainLoopPublic(sessionId)
    → 推理继续
```

## 关键类

| 类 | 路径 | 作用 |
|----|------|------|
| `AskQuestionTool` | `tools/interact/` | 选择题/问答 |
| `DisplaySurfaceTool` | `tools/interact/` | 展示卡片 / A2UI |
| `AwaitSurfaceTool` | `tools/interact/` | 需用户确认/取消的 Surface |
| `InteractService` | `core/interact/` | request / reply / reject |
| `InteractStore` | `core/interact/` | `FileInteractStore` / `PgInteractStore` |
| `ResumeWorker` | `core/interact/` | 回复后恢复主循环 |
| `PlanResumeHandler` | `core/interact/` | 计划模式相关恢复 |

## SSE 事件

| 事件 | 含义 |
|------|------|
| `interact.asked` | 等待用户 |
| `interact.replied` | 用户已回复 |
| `interact.rejected` | 用户拒绝 |
| `interact.timed_out` | 超时（定义已有，触发视实现） |

chatmsg **只认上述事件**，与 `message.part.updated` 并列。

## 存储

- `deployment.mode=cluster` → PostgreSQL `agentrt_interact`
- standalone → 文件 store

## 与推理循环关系

- Suspend 后 **不会** 自动进入下一轮 LLM，直到 `ResumeWorker` 重入 `mainLoopPublic`
- 改 `ToolCallExecutor.isSuspendResult` 或 interact 工具返回值时，需 E2E 测 ask_question 流程

## 测试

- `../testcase/basic-tools-natural-language-test.md` § 交互（第 24–26 条）
- 单元：`ResumeWorkerTest`

## TS 对照

`backend/src/interact/InteractService.ts`、`ResumeWorker.ts`
