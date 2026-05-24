# 事件流 → 前端渲染 完整映射树

> 从后端 streamText 事件 → Handler 处理 → DB 写入 → SSE 推送 → 前端组件渲染，一条线穿到底。

---

## 总览：一次 LLM.stream() 调用的完整生命周期

```
┌─────────────────────────────────────────────────────────────────────────────┐
│                           BACKEND (agentrt/backend)                          │
│  SessionProcessor.process(streamInput)                                       │
│    while(true) {                                                             │
│      LLM.stream(streamInput)                                                 │
│        → streamText(maxSteps=1, messages, tools, model, ...)                 │
│          → HTTP POST /chat/completions (SSE)                                 │
│          → 解析 SSE → fullStream async iterable                              │
│                                                                              │
│      for await (const value of stream.fullStream) {                          │
│        StreamDispatch.dispatch(value, streamInput, ctx)                      │
│          → 各 Handler 创建/更新 part                                         │
│          → Session.updatePart(part) → 写 DB                                 │
│          → Bus.publish("message.part.updated") → SSE 推前端                  │
│      }                                                                       │
│                                                                              │
│      AfterLoopHandler.run(ctx)                                               │
│        → 收尾 patch part / 标记未完成工具 / 更新 assistant 消息              │
│        → return "continue" | "stop" | "compact"                              │
│    }                                                                         │
└─────────────────────────────────────────────────────────────────────────────┘
                                      │
                                      │ SSE (Server-Sent Events)
                                      │ event: message.part.updated
                                      │ data: { sessionID, messageID, part }
                                      ▼
┌─────────────────────────────────────────────────────────────────────────────┐
│                      FRONTEND (chatmsg/src)                                  │
│  SessionDataContext.store.part[messageID] → part[]                           │
│  GlobalSyncContext → 同步 DB 状态到前端 store                                │
│                                                                              │
│  TurnView.vue 读取 store 中的 parts → 分发到子组件渲染                        │
└─────────────────────────────────────────────────────────────────────────────┘
```

---

## 完整事件流 → 前端组件映射树

```
一次 LLM.stream(streamInput) → streamText(maxSteps=1)

stream.fullStream 事件序列:
│
├─ event: "start"                                ← streamText 调用开始
│  │
│  │  BACKEND: StreamDispatch.dispatch("start")
│  │    → SessionStatus.set(sessionID, { type: "busy" })
│  │    → Bus.publish → SSE → 前端: "会话忙碌中"
│  │
│  │  FRONTEND: (状态层，无直接组件)
│  │    → SessionStatusContext → 控制全局 loading 指示器
│  │    → PromptArea.vue 中 responding 状态可能联动
│
├─ event: "start-step"                           ← 单次 API 调用的 step 开始
│  │
│  │  BACKEND: StepHandler.handleStartStep(ctx)
│  │    → Snapshot.track() → 创建文件系统快照
│  │    → 写入 part(type="step-start", snapshot=快照ID)
│  │    → Session.updatePart(part) → DB
│  │
│  │  FRONTEND: (不渲染)
│  │    → isVisibleAssistantPart() 对 "step-start" 返回 false
│  │    → AssistantTimelineView 过滤掉，不产生任何 UI
│
├─ event: "reasoning-start"                      ← 推理阶段开始
│  │
│  │  BACKEND: ReasoningHandler.handleStart(value, ctx)
│  │    → 创建 ReasoningPart(id, type="reasoning", text="", time.start=now)
│  │    → ctx.reasoningMap[id] = part
│  │
│  │  FRONTEND: (part 已存在于 store.part[msgID]，内容为空)
│  │    → 等待 delta 事件才有内容渲染
│
├─ event: "reasoning-delta" ×N                   ← 推理内容流式写入
│  │
│  │  BACKEND: ReasoningHandler.handleDelta(value, ctx)
│  │    → part.text += value.text
│  │    → Session.updatePart({ part, delta }) → DB + SSE
│  │
│  │  FRONTEND: ┌─────────────────────────────────────────────┐
│  │             │ AssistantTimelineView.vue 渲染循环          │
│  │             │                                             │
│  │             │ groups[] → 遍历 visibleItems                │
│  │             │   item.part.type === "reasoning"            │
│  │             │     → ★ v-if 特权通道 ★                     │
│  │             │       不经过 PartRendererView               │
│  │             │       直接渲染:                              │
│  │             │                                             │
│  │             │   🧩 ReasoningCardView.vue                  │
│  │             │   ├─ props: part, message,                  │
│  │             │   │          reasoningDisplay,              │
│  │             │   │          working, contentAfter          │
│  │             │   │                                        │
│  │             │   ├─ visualState 计算:                      │
│  │             │   │   streaming-collapsed:                  │
│  │             │   │     → 3行渐变预览 + 🧠 图标 + "思考中"   │
│  │             │   │   expanded:                             │
│  │             │   │     → 完整 🧩 MarkdownView.vue          │
│  │             │   │   finished-collapsed:                   │
│  │             │   │     → "已思考 N 秒"                     │
│  │             │   │                                        │
│  │             │   └─ 用户可点击标题栏 toggle 展开/折叠       │
│  │             └─────────────────────────────────────────────┘
│
├─ event: "reasoning-end"                         ← 推理阶段结束
│  │
│  │  BACKEND: ReasoningHandler.handleEnd(value, ctx)
│  │    → part.text = trimEnd()
│  │    → part.time.end = now
│  │    → Session.updatePart(part) → DB (最终写入)
│  │    → delete ctx.reasoningMap[id]
│  │
│  │  FRONTEND: ReasoningCardView 收到最终 text
│  │    → isFinished 变为 true
│  │    → 若用户未手动展开 → visualState → "finished-collapsed"
│  │    → 若用户已展开 → 保持 expanded 显示完整内容

├─ event: "text-start"                            ← 文本输出阶段开始
│  │
│  │  BACKEND: TextHandler.handleStart(value, ctx)
│  │    → 创建 TextPart(id, type="text", text="", time.start=now)
│  │    → ctx.currentText = part
│  │
│  │  FRONTEND: (part 内容为空，等待 delta)
│
├─ event: "text-delta" ×N                         ← 文本流式输出
│  │
│  │  BACKEND: TextHandler.handleDelta(value, ctx)
│  │    → part.text += value.text
│  │    → Session.updatePart({ part, delta }) → DB + SSE
│  │
│  │  FRONTEND: ┌─────────────────────────────────────────────┐
│  │             │ AssistantTimelineView 渲染循环              │
│  │             │   item.part.type === "text"                │
│  │             │     → v-else 通用通道                       │
│  │             │       PartRendererView.vue                 │
│  │             │         → 查 PART_MAPPING["text"]          │
│  │             │         → 🧩 TextPartDisplay.vue            │
│  │             │             └─ 🧩 MarkdownView.vue          │
│  │             │                 (支持表格/图表/代码高亮/     │
│  │             │                  A2UI 等子渲染)             │
│  │             │                                            │
│  │             │   textSegment 标记:                         │
│  │             │   - "transition": 非最后一段 text, UI 弱化  │
│  │             │   - "final":      最后一段 text, UI 强调    │
│  │             └─────────────────────────────────────────────┘
│
├─ event: "text-end"                              ← 文本阶段结束
│  │
│  │  BACKEND: TextHandler.handleEnd(value, ctx)
│  │    → part.text = trimEnd()
│  │    → Plugin.trigger("experimental.text.complete") → 后处理
│  │    → part.time.end = now
│  │    → Session.updatePart(part) → DB (最终写入)
│  │    → ctx.currentText = undefined
│  │
│  │  FRONTEND: MarkdownView 收到最终文本 → 完成渲染

├─ ┌── ★ 工具调用区 ★ ──────────────────────────┐
│  │                                              │
│  ├─ event: "tool-input-start"                   │  工具参数开始构建
│  │  │                                           │
│  │  │  BACKEND: ToolCallHandler.handleInputStart(value, ctx)
│  │  │    → 创建 ToolPart(
│  │  │        type="tool",
│  │  │        tool=value.toolName,
│  │  │        callID=value.id,
│  │  │        state={ status: "pending", input:{}, raw:"" }
│  │  │      )
│  │  │    → 若 MCP 工具: metadata = { kind:"mcp", mcpServer:"xxx" }
│  │  │    → Session.updatePart(part) → DB + SSE
│  │  │    → ctx.toolcalls[callID] = part
│  │  │                                           │
│  │  │  FRONTEND: ToolPart 已存在于 store        │
│  │  │    status="pending" → 前端显示为灰色等待态 │
│  │  │                                           │
│  │  │                                           │
│  │  │  (以下事件对前端无意义，直接 return)        │
│  │  ├─ event: "tool-input-delta" ×N             │
│  │  │  → StreamDispatch 直接 return              │
│  │  ├─ event: "tool-input-end"                  │
│  │  │  → StreamDispatch 直接 return              │
│  │  │                                           │
│  │  │                                           │
│  │  ├─ event: "tool-call"                       │  工具调用确认
│  │  │  │                                        │
│  │  │  │  BACKEND: ToolCallHandler.handleToolCall(value, ctx)
│  │  │  │    → part.state = { status:"running", input, time.start }
│  │  │  │    → Session.updatePart(part) → DB + SSE
│  │  │  │    → doom_loop 检测: 连续3次相同工具+参数 → 弹权限
│  │  │  │                                        │
│  │  │  │  🔧 SDK 自动执行工具的 execute():       │
│  │  │  │  ┌───────────────────────────────────┐ │
│  │  │  │  │ Plugin.trigger("execute.before")  │ │
│  │  │  │  │                                   │ │
│  │  │  │  │ tool.execute(args, ctx):          │ │
│  │  │  │  │   read   → fs.readFile(path)      │ │
│  │  │  │  │   grep   → rg_search(pattern)     │ │
│  │  │  │  │   glob   → glob(pattern)          │ │
│  │  │  │  │   list   → fs.readdir(path)       │ │
│  │  │  │  │   bash   → child_process.exec()   │ │
│  │  │  │  │   write  → fs.writeFile(path,c)   │ │
│  │  │  │  │   edit   → applyEdit(diff)        │ │
│  │  │  │  │   webfetch→ fetch(url) → text     │ │
│  │  │  │  │   task   → 创建子 agent 任务       │ │
│  │  │  │  │   ...                             │ │
│  │  │  │  │                                   │ │
│  │  │  │  │ Plugin.trigger("execute.after")   │ │
│  │  │  │  └───────────────────────────────────┘ │
│  │  │  │                                        │
│  │  │  │  FRONTEND: 此时 tool 状态="running"    │
│  │  │  │    → 前端看到 spinner 动画              │
│  │  │  │                                        │
│  │  │  │                                        │
│  │  │  ├─ event: "tool-result"                  │  工具执行完成
│  │  │  │  │                                     │
│  │  │  │  │  BACKEND: ToolResultHandler.handleResult(value, ctx)
│  │  │  │  │    → part.state = {
│  │  │  │  │        status: "completed",
│  │  │  │  │        output: 工具输出文本,
│  │  │  │  │        time: { start, end }
│  │  │  │  │      }
│  │  │  │  │    → Session.updatePart(part) → DB + SSE
│  │  │  │  │    → delete ctx.toolcalls[callID]
│  │  │  │  │                                     │
│  │  │  │  │  FRONTEND: ┌───────────────────────┐│
│  │  │  │  │             │ part 到达前端 store    ││
│  │  │  │  │             │                       ││
│  │  │  │  │             │ AssistantTimelineView  ││
│  │  │  │  │             │ groups[] 构建时判断:   ││
│  │  │  │  │             │                       ││
│  │  │  │  │             │ ┌─ isContextGroupTool? ││
│  │  │  │  │             │ │  tool∈{read,glob,    ││
│  │  │  │  │             │ │  grep,list}          ││
│  │  │  │  │             │ │  → 进 ContextGroup  ││
│  │  │  │  │             │ │   🧩 ContextTool-   ││
│  │  │  │  │             │ │   GroupView.vue     ││
│  │  │  │  │             │ │   默认折叠           ││
│  │  │  │  │             │ │   摘要: "已读取      ││
│  │  │  │  │             │ │   X个文件, Y次搜索"  ││
│  │  │  │  │             │ │   展开→PartRenderer  ││
│  │  │  │  │             │ │   逐个渲染tool part  ││
│  │  │  │  │             │ │                     ││
│  │  │  │  │             │ ├─ isMcpTool?         ││
│  │  │  │  │             │ │  metadata.kind=     ││
│  │  │  │  │             │ │  "mcp" 或非内置     ││
│  │  │  │  │             │ │  → 进 McpGroup     ││
│  │  │  │  │             │ │   🧩 McpToolGroup-  ││
│  │  │  │  │             │ │   View.vue          ││
│  │  │  │  │             │ │   默认折叠           ││
│  │  │  │  │             │ │   摘要: "调用        ││
│  │  │  │  │             │ │   {server} N次"     ││
│  │  │  │  │             │ │   展开→PartRenderer  ││
│  │  │  │  │             │ │                     ││
│  │  │  │  │             │ └─ 都不是 → 独立      ││
│  │  │  │  │             │    PartRendererView   ││
│  │  │  │  │             │    →查PART_MAPPING    ││
│  │  │  │  │             │    ["tool"]           ││
│  │  │  │  │             │    →ToolPartDisplay   ││
│  │  │  │  │             │    →查ToolRegistry    ││
│  │  │  │  │             │    .render(工具名)    ││
│  │  │  │  │             │     →具体工具组件      ││
│  │  │  │  │             └───────────────────────┘│
│  │  │  │  │                                     │
│  │  │  │  │  工具组件分类:                       │
│  │  │  │  │                                     │
│  │  │  │  │  read   → 🧩 ReadToolPart.vue       │
│  │  │  │  │           BasicTool(glasses)         │
│  │  │  │  │           + 已加载文件列表            │
│  │  │  │  │                                     │
│  │  │  │  │  glob   → 🧩 GlobToolPart.vue       │
│  │  │  │  │  grep   → 🧩 GrepToolPart.vue       │
│  │  │  │  │  list   → 🧩 ListToolPart.vue       │
│  │  │  │  │           BasicTool(图标)            │
│  │  │  │  │           + MarkdownView(output)     │
│  │  │  │  │                                     │
│  │  │  │  │  bash   → 🧩 BashToolPart.vue       │
│  │  │  │  │           BasicTool(console)         │
│  │  │  │  │           + MarkdownView(ansi strip) │
│  │  │  │  │                                     │
│  │  │  │  │  write  → 🧩 WriteToolPart.vue      │
│  │  │  │  │  edit   → 🧩 EditToolPart.vue       │
│  │  │  │  │           BasicTool(code-lines)      │
│  │  │  │  │           + CodeC/DiffC + Diagnostics│
│  │  │  │  │                                     │
│  │  │  │  │  webfetch→🧩 WebfetchToolPart.vue   │
│  │  │  │  │           BasicTool(window-cursor)   │
│  │  │  │  │           + ↗链接 + MarkdownView     │
│  │  │  │  │                                     │
│  │  │  │  │  task   → 🧩 TaskToolPart.vue       │
│  │  │  │  │           BasicTool(task)            │
│  │  │  │  │           + 子权限面板               │
│  │  │  │  │                                     │
│  │  │  │  │  apply_  → 🧩 ApplyPatchToolPart.vue│
│  │  │  │  │  patch     BasicTool(code-lines)     │
│  │  │  │  │           + 文件变更列表 + DiffC     │
│  │  │  │  │                                     │
│  │  │  │  │  todo-   → 🧩 TodosToolPart.vue     │
│  │  │  │  │  write     BasicTool(checklist)      │
│  │  │  │  │           + ☑/☐ 任务清单            │
│  │  │  │  │                                     │
│  │  │  │  │  question→ 🧩 SurfaceToolPart.vue   │
│  │  │  │  │  await_    BasicTool + A2UI 表单    │
│  │  │  │  │  surface                             │
│  │  │  │  │                                     │
│  │  │  │  │  ask_    → 🧩 AskQuestionToolPart   │
│  │  │  │  │  question  .vue                     │
│  │  │  │  │           A2UI host + BasicTool      │
│  │  │  │  │           + 问答展示                 │
│  │  │  │  │                                     │
│  │  │  │  │  MCP     → 🧩 外部工具组件           │
│  │  │  │  │  工具      (通过 ToolRegistry)       │
│  │  │  │  │                                     │
│  │  │  │  │                                     │
│  │  │  │  └─ event: "tool-error"                │  工具执行失败
│  │  │  │     │                                  │
│  │  │  │     │  BACKEND: ToolResultHandler.handleError(value, ctx)
│  │  │  │     │    → part.state = {
│  │  │  │     │        status: "error",
│  │  │  │     │        error: error.toString()
│  │  │  │     │      }
│  │  │  │     │    → 若 Permission.Rejected → ctx.blocked = true
│  │  │  │     │    → Session.updatePart(part) → DB
│  │  │  │     │                                  │
│  │  │  │     │  FRONTEND: ToolPartDisplay.vue   │
│  │  │  │     │    → errorCard 红色错误卡片       │
│  │  │  │     │    → 🧩 Icon(circle-ban-sign)    │
│  │  │  │     │    + 错误信息文本                 │
│  │  │  └───────────────────────────────────────┘
│  │                                              │
│  └─ (重复上述工具调用流程，一轮可以有 N 个工具)    │
│                                                  │
├─ event: "finish-step"                           ← step 结束
│  │
│  │  BACKEND: FinishStepHandler.handle(value, streamInput, ctx)
│  │    → value.finishReason: "stop" | "tool_calls" | "length" | ...
│  │    → assistantMessage.finish = finishReason
│  │    → 计算 cost / tokens / usage
│  │    → Snapshot.patch() → 生成文件变更
│  │    → 写入 part(type="step-finish", reason, tokens, cost, snapshot)
│  │    → SessionSummary.summarize()
│  │    → AccessRecordBuilder.build() → 写访问记录
│  │    → Plugin.trigger("llm.access.after")
│  │    → SessionCompaction.isOverflow() → ctx.needsCompaction
│  │
│  │  FRONTEND: (不渲染)
│  │    → isVisibleAssistantPart() 对 "step-finish" 返回 false
│  │    → 但 step-finish 中的 patch 信息用于 SummaryPanelView 的 DiffsAccordionView
│
├─ event: "finish"                                ← streamText 调用结束
│  │
│  │  BACKEND: StreamDispatch.dispatch("finish") → return (空操作)
│  │
│  │  FRONTEND: (无直接渲染)
│
│  stream.fullStream 自然耗尽 → for await 退出
│
├─ AfterLoopHandler.run(ctx)                      ← 单次调用的收尾
│  │
│  │  BACKEND:
│  │    → 若 ctx.snapshot 存在: Snapshot.patch() → 写 patch part
│  │    → 遍历 tool parts: 未完成的标记 error("Tool execution aborted")
│  │    → assistantMessage.time.completed = now
│  │    → Session.updateMessage(assistantMessage)
│  │    → 返回: "compact" | "stop" | "continue"
│  │
│  │  FRONTEND:
│  │    → 收尾阶段写入的 patch part 到达前端
│  │    → 🧩 SummaryPanelView.vue
│  │        ├─ 🧩 DiffsAccordionView.vue           ← 文件变更手风琴
│  │        │   ├─ 🧩 DiffChanges (inject)         ← +N -M 统计
│  │        │   └─ 🧩 DiffC (inject)               ← diff 内容
│  │        │
│  │        └─ 🧩 ChatActionsView.vue              ← 操作按钮栏
│  │            ├─ ⎘  复制
│  │            ├─ 💾  保存本地
│  │            ├─ W   导出 Word
│  │            ├─ PDF 导出 PDF
│  │            ├─ 🔗  分享
│  │            ├─ </> 提取 SQL
│  │            ├─ 👍  有用
│  │            └─ 👎  无用
│
└─ SessionProcessor.process 返回
     → MainLoop 根据返回值/消息状态决定 stop / compact / continue
```

---

## 两个 Reasoning 组件的分流路径（重点）

```
                         ┌─────────────────────────────────────────┐
                         │         reasoning part 产生后            │
                         │         store.part[msgID] 中包含它       │
                         └─────────────┬───────────────────────────┘
                                       │
              ┌────────────────────────┼────────────────────────┐
              │                        │                        │
              ▼                        ▼                        ▼
    TurnView 正常路径           TurnView Shell模式          其他使用场景
    (非 pending.shellMode)     (pending.isShellMode)      (Message.vue内
              │                        │                  assistant分支等)
              │                        │                        │
              ▼                        ▼                        ▼
   AssistantTimelineView      PartRendererView.vue      PartRendererView.vue
   v-if="type===              查 PART_MAPPING           查 PART_MAPPING
   'reasoning'"               ["reasoning"]             ["reasoning"]
   ★ 特权通道 ★                   │                        │
              │                   ▼                        ▼
              ▼           ReasoningPartDisplay.vue  ReasoningPartDisplay.vue
   ReasoningCardView.vue    (简化的 reasoning 展示)   (简化的 reasoning 展示)
   ├─ throttledText
   ├─ 三种 visualState
   ├─ userManuallyExpanded
   ├─ Icon(brain)
   └─ MarkdownView

关键差异:
  ReasoningCardView:           ReasoningPartDisplay:
  - 需要 reasoningDisplay      - 不需要 reasoningDisplay
  - 需要 working 状态          - 不需要 working 状态
  - 需要 contentAfter 判断     - 直接渲染 MarkdownView
  - 支持流式预览(3行渐变)      - 无流式预览
  - 支持用户手动展开/折叠       - 基础渲染
  - 显示"已思考N秒"摘要        - 无思考时长显示
```

---

## ThinkingShimmerView 的触发条件

```
ThinkingShimmerView.vue
  show = working && visibleCount === 0

  visibleCount = AssistantTimelineView 中所有 part
    经过 isVisibleAssistantPart 过滤后的数量

  isVisibleAssistantPart 过滤规则:
    - step-start / step-finish → 不可见
    - todoread 工具 → 不可见 (HIDDEN_TOOLS)
    - reasoning 在 display="hidden" 时 → 不可见
    - reasoning 在 display="auto-collapse" 时 → 可见 (折叠摘要也算可见)
    - text 为空 → 不可见

  所以 ThinkingShimmer 只在:
    working=true 且所有 part 都还没产出可见内容时显示
    例如: display="hidden" 模式下，模型在后台思考但前端不展示 reasoning
          → visibleCount=0 → ThinkingShimmer 兜底 "正在思考..."
```

---

## 完整 TurnView 组件展开结构

```
TurnView.vue                                        ← 单轮 Q&A 的根
│
├─ [shellMode]                                      ← Shell 模式分支
│   └─ 🧩 PartRendererView.vue
│       → 查 PART_MAPPING → 通用通道
│       → 可能渲染: TextPartDisplay / ToolPartDisplay /
│                  ReasoningPartDisplay / PluginPartDisplay
│
├─ [非 shellMode]                                   ← 正常模式分支
│   ├─ 🧩 MessageColumnView.vue                     ← 用户侧
│   │   ├─ 🧩 Message.vue (role="user")             ← 附件区
│   │   ├─ 🧩 Message.vue (role="user")             ← 用户气泡
│   │   │   └─ 🧩 HighlightedTextView.vue            ← @文件/@agent 高亮
│   │   ├─ <img> (用户头像)
│   │   ├─ <img> (bot头像)
│   │   └─ <span> (bot名称)
│   │
│   ├─ 🧩 AssistantTimelineView.vue                 ← 助手侧 (扁平时间线)
│   │   ├─ 🧩 ContextToolGroupView.vue              ← 上下文工具折叠组
│   │   │   └─ 🧩 PartRendererView ×N (展开后)
│   │   ├─ 🧩 McpToolGroupView.vue                  ← MCP 工具折叠组
│   │   │   └─ 🧩 PartRendererView ×N (展开后)
│   │   ├─ 🧩 ReasoningCardView.vue                 ← ★ 推理特权通道
│   │   │   └─ 🧩 MarkdownView.vue
│   │   └─ 🧩 PartRendererView.vue                  ← 独立 part 通用通道
│   │       ├─ TextPartDisplay      → MarkdownView
│   │       ├─ ToolPartDisplay      → Bash/Write/Edit/Webfetch/...
│   │       ├─ ReasoningPartDisplay → (其他路径用)
│   │       └─ PluginPartDisplay    → 插件渲染
│   │
│   ├─ 🧩 ThinkingShimmerView.vue                   ← 等待占位
│   │   (working && visibleCount===0)
│   │
│   └─ 🧩 SummaryPanelView.vue                      ← Turn 底部
│       ├─ 🧩 DiffsAccordionView.vue                 ← 文件变更
│       └─ 🧩 ChatActionsView.vue                    ← 操作按钮
│
└─ error card (msg.error 存在时)                    ← 错误提示
```

---

## Part 渲染两级查表

```
PartRendererView.vue  ← 统一入口

  const component = PART_MAPPING[props.part.type]

  PART_MAPPING 注册表 (parts/registerPartMappings.ts):
  ┌──────────────┬──────────────────────────────┐
  │ part.type    │ 组件                          │
  ├──────────────┼──────────────────────────────┤
  │ "text"       │ TextPartDisplay.vue           │
  │ "tool"       │ ToolPartDisplay.vue           │ ← 会二次查表
  │ "reasoning"  │ ReasoningPartDisplay.vue      │ ← 通用通道用
  │ "plugin"     │ PluginPartDisplay.vue         │
  └──────────────┴──────────────────────────────┘

  ToolPartDisplay.vue  ← "tool" 类型的二次分发

    const render = ToolRegistry.render(part.tool)

    ToolRegistry 注册表 (tools/RegisterTools*.ts):
    ┌──────────────────┬──────────────────────────────┐
    │ 工具名            │ 组件                          │
    ├──────────────────┼──────────────────────────────┤
    │ read             │ ReadToolPart.vue              │
    │ list             │ ListToolPart.vue              │
    │ glob             │ GlobToolPart.vue              │
    │ grep             │ GrepToolPart.vue              │
    │ bash             │ BashToolPart.vue              │
    │ edit             │ EditToolPart.vue              │
    │ write            │ WriteToolPart.vue             │
    │ webfetch         │ WebfetchToolPart.vue          │
    │ task             │ TaskToolPart.vue              │
    │ apply_patch      │ ApplyPatchToolPart.vue        │
    │ todowrite        │ TodosToolPart.vue             │
    │ question         │ SurfaceToolPart.vue           │
    │ await_surface    │ SurfaceToolPart.vue           │
    │ ask_question     │ AskQuestionToolPart.vue       │
    │ (MCP 工具名)     │ MCP 注册的组件 / 外部队列      │
    │ (未注册)         │ GenericTool (fallback)        │
    └──────────────────┴──────────────────────────────┘
```
