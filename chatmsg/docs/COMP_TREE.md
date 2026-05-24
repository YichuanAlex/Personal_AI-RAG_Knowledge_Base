# chatmsg 完整组件关系图

> 自动生成于 2026-04-30，基于 `/agentrt/chatmsg/src/` 源码。

---

## 目录结构总览

```
chatmsg/src/
├── 📦 index.ts                          — 包入口，导出所有公共 API
│
├── 📂 sespage/                          — 会话页面层（顶层编排）
├── 📂 sesturn/                          — 单轮消息层（TurnView 及其子组件）
├── 📂 msgpart/                          — 消息 Part 渲染层（插件化注册）
├── 📂 prompt/                           — 输入提示层
├── 📂 titlebar/                         — 标题栏层
├── 📂 session/                          — 会话数据+逻辑层（非UI为主）
├── 📂 review/                           — Review/变更审查层
├── 📂 widget/                           — 通用UI组件库（原子级）
├── 📂 markdown/                         — Markdown渲染层
├── 📂 runtime/                          — 运行时基础设施
├── 📂 shared/                           — 共享工具
└── 📂 a2ui-util/                        — A2UI工具
```

---

## 完整组件树

```
SessionMainColumn.vue  ← ★ 顶层容器，整个会话页面的根
│
├─ props: deps, state, handlers, abovePrompt, viewLabels
│
├── 🧩 SessionPromptArea.vue             — 底部输入区外壳（定位+布局）
│   └── 🧩 PromptArea.vue                — 输入区容器
│       ├── 🧩 BasicTool.vue              — 权限请求卡片（doom_loop 等）
│       │   └── 🧩 Icon                   — 工具图标
│       ├── 🧩 Button ×3                  — 拒绝/始终允许/允许一次
│       └── 🧩 PromptInput.vue            — contenteditable 输入框
│           └── props: inputRef, onSubmit, newSessionWorktree, ...
│
├── 🧩 SessionContentArea.vue            — 已有会话的消息内容区
│   ├── 🧩 SessionTitleBar.vue           — 标题栏（标题编辑/返回/菜单）
│   │   ├── 🧩 Icon                       — 返回箭头
│   │   └── 🧩 DeleteSession.vue          — 删除会话确认对话框
│   │       └── props: sessionID, onDelete
│   │
│   ├── 🧩 Button                        — "加载更早消息"按钮
│   ├── 🧩 Icon                           — 滚动到底部箭头（arrow-down-to-line）
│   │
│   ├── 🧩 SessionTurnsRenderer.vue      — 多轮消息列表渲染器
│   │   └── 🧩 TurnView.vue ×N           — ★ 单轮消息（最核心组件）
│   │       │
│   │       ├── 📊 MessageModel           — 消息数据模型
│   │       ├── 📊 PendingModel           — shell模式/待处理状态
│   │       ├── 📊 WorkingModel           — 流式工作状态（displayResponse/hasDiffs/retry）
│   │       ├── 📊 EffectsModel           — 副作用（复制/反馈/滚动/权限响应）
│   │       │
│   │       ├── 🧩 PartRendererView.vue   — [shell模式] 直接渲染单个 part
│   │       │   └── 详见下方 "Part 渲染注册机制"
│   │       │
│   │       ├── 🧩 MessageColumnView.vue  — 用户消息列（头像+气泡+bot标识）
│   │       │   ├── 🧩 Message.vue        — 用户消息体
│   │       │   │   ├── 🧩 HighlightedTextView.vue  — 高亮文本（@文件/@agent）
│   │       │   │   └── 🧩 PartRendererView.vue     — 助手 part 子渲染
│   │       │   ├── <img>                 — 用户头像
│   │       │   ├── <img>                 — bot 头像
│   │       │   └── <span>               — bot 名称
│   │       │
│   │       ├── 🧩 AssistantTimelineView.vue  — ★ 助手时间线（扁平化所有 assistant part）
│   │       │   │
│   │       │   ├── 🧩 ContextToolGroupView.vue   — 连续 read/glob/grep/list 聚合折叠
│   │       │   │   ├── 🧩 Icon                    — 搜索图标
│   │       │   │   ├── <spinner>                  — 运行中动画
│   │       │   │   └── 🧩 PartRendererView.vue ×N — 展开后逐个渲染 tool part
│   │       │   │       ├── ReadToolPart.vue        — BasicTool(glasses) + 已加载文件列表
│   │       │   │       ├── GlobToolPart.vue        — BasicTool(magnifying-glass-menu) + MarkdownView
│   │       │   │       ├── GrepToolPart.vue        — BasicTool(magnifying-glass-menu) + MarkdownView
│   │       │   │       └── ListToolPart.vue        — BasicTool(bullet-list) + MarkdownView
│   │       │   │
│   │       │   ├── 🧩 McpToolGroupView.vue        — 连续同 server MCP 工具聚合折叠
│   │       │   │   ├── 🧩 Icon                    — MCP 图标
│   │       │   │   ├── <spinner>                  — 运行中动画
│   │       │   │   └── 🧩 PartRendererView.vue ×N — 展开后逐个渲染
│   │       │   │
│   │       │   ├── 🧩 ReasoningCardView.vue       — 推理卡片【时间线特权通道】
│   │       │   │   │                              AssistantTimelineView 对 reasoning 不走通用 PartRendererView，
│   │       │   │   │                              而是 v-if="type==='reasoning'" 直接渲染本组件，
│   │       │   │   │                              以获取 reasoningDisplay/working 控制三种视觉态。
│   │       │   │   ├── 🧩 Icon                    — brain 图标
│   │       │   │   └── 🧩 MarkdownView.vue        — 推理内容 Markdown 渲染
│   │       │   │       streaming-collapsed: 3行渐变预览
│   │       │   │       expanded:           完整 MarkdownView
│   │       │   │       finished-collapsed: "已思考 N 秒"
│   │       │   │
│   │       │   └── 🧩 PartRendererView.vue        — 独立 part（不参与聚合的零散 part）
│   │       │       │                               v-else 通用通道，查 PART_MAPPING 表分发
│   │       │       │
│   │       │       ├── part.type="text" → TextPartDisplay.vue   ← 文本回复
│   │       │       │   └── 🧩 MarkdownView.vue                   — 最终文本 Markdown 渲染
│   │       │       │
│   │       │       ├── part.type="tool" → ToolPartDisplay.vue   ← 工具调用
│   │       │       │   └── ToolRegistry.render(工具名)
│   │       │       │       ├── BashToolPart.vue        — BasicTool(console) + MarkdownView(ansi stripped)
│   │       │       │       ├── WriteToolPart.vue       — BasicTool(code-lines) + CodeC + DiagnosticsDisplay
│   │       │       │       ├── EditToolPart.vue        — BasicTool(code-lines) + DiffC + DiagnosticsDisplay
│   │       │       │       ├── WebfetchToolPart.vue    — BasicTool(window-cursor) + ↗外部链接 + MarkdownView
│   │       │       │       ├── TaskToolPart.vue        — BasicTool(task) + 子权限面板
│   │       │       │       ├── ApplyPatchToolPart.vue  — BasicTool(code-lines) + 文件变更列表 + DiffC
│   │       │       │       ├── TodosToolPart.vue       — BasicTool(checklist) + ☑/☐ 任务清单
│   │       │       │       ├── SurfaceToolPart.vue     — BasicTool + A2UI 表单（question/await_surface）
│   │       │       │       └── AskQuestionToolPart.vue — A2UI host + BasicTool 问答展示
│   │       │       │
│   │       │       ├── part.type="reasoning" → ReasoningPartDisplay.vue  ← 【通用通道】
│   │       │       │   │                              其他路径（Message.vue / shell模式等）通过
│   │       │       │   │                              PartRendererView 查表时命中此组件，
│   │       │       │   │                              与上面的 ReasoningCardView 是两条独立路径。
│   │       │       └── part.type="plugin"    → PluginPartDisplay.vue
│   │       │
│   │       ├── 🧩 ThinkingShimmerView.vue     — 思考中闪烁占位
│   │       │   └── (working && visibleCount===0 时显示)
│   │       │
│   │       └── 🧩 SummaryPanelView.vue        — Turn 底部容器
│   │           ├── 🧩 DiffsAccordionView.vue   — 文件变更手风琴
│   │           │   ├── 🧩 DiffChanges          — diff 统计（inject 注入）
│   │           │   └── 🧩 DiffC                — diff 内容渲染（inject 注入）
│   │           └── 🧩 ChatActionsView.vue      — 全局操作按钮栏
│   │               ├── ⎘  复制
│   │               ├── 💾  保存本地
│   │               ├── W   导出 Word
│   │               ├── PDF 导出 PDF
│   │               ├── 🔗  分享
│   │               ├── </> 提取 SQL/另存为查询
│   │               ├── 👍  有用
│   │               └── 👎  无用
│   │
│   └── 🧩 SessionEmptyState.vue            — 消息未就绪时的加载空状态
│       └── 🧩 Mark (Logo)                  — 产品 Logo
│
├── 🧩 NewSessionView.vue                  — 新对话空页面（选择 worktree）
│   └── props: worktree, onWorktreeChange
│
├── 🧩 SessionEmptyState.vue               — 通用空状态（loading 文案）
│   └── 🧩 Mark (Logo)
│
└── 🧩 ResizeHandle                        — 拖拽调整宽度手柄
    └── props: direction, size, min, max, onResize
```

---

## Part 渲染两级注册机制

```
import "entry/MessagePart" (副作用执行)
│
├─→ PART_MAPPING["tool"]      = ToolPartDisplay.vue       ← parts/registerPartMappings.ts
├─→ PART_MAPPING["text"]      = TextPartDisplay.vue
├─→ PART_MAPPING["reasoning"] = ReasoningPartDisplay.vue
├─→ PART_MAPPING["plugin"]    = PluginPartDisplay.vue
│
├─→ ToolRegistry["read"]        = ReadToolPart.vue        ← tools/RegisterToolsFilesystem.ts
├─→ ToolRegistry["list"]        = ListToolPart.vue
├─→ ToolRegistry["glob"]        = GlobToolPart.vue
├─→ ToolRegistry["grep"]        = GrepToolPart.vue
├─→ ToolRegistry["bash"]        = BashToolPart.vue        ← tools/RegisterToolsShellCode.ts
├─→ ToolRegistry["edit"]        = EditToolPart.vue
├─→ ToolRegistry["write"]       = WriteToolPart.vue
├─→ ToolRegistry["webfetch"]    = WebfetchToolPart.vue    ← tools/RegisterToolsWebfetch.ts
├─→ ToolRegistry["task"]        = TaskToolPart.vue        ← tools/RegisterToolsTask.ts
├─→ ToolRegistry["apply_patch"] = ApplyPatchToolPart.vue  ← tools/RegisterToolsPatch.ts
├─→ ToolRegistry["todowrite"]   = TodosToolPart.vue       ← tools/RegisterToolsUx.ts
├─→ ToolRegistry["question"]    = SurfaceToolPart.vue
├─→ ToolRegistry["await_surface"] = SurfaceToolPart.vue
└─→ ToolRegistry["ask_question"]= AskQuestionToolPart.vue

运行时查表:

PartRendererView.vue
  └─ 查 PART_MAPPING[part.type] → 获取 Vue 组件
       │
       ├─ "text"      → TextPartDisplay.vue      → MarkdownView.vue
       ├─ "tool"      → ToolPartDisplay.vue      → 二次查 ToolRegistry.render(工具名) → 具体工具组件
       ├─ "reasoning" → ReasoningPartDisplay.vue
       └─ "plugin"    → PluginPartDisplay.vue
```

---

## 核心渲染链路（一次用户提问的完整展开路径）

```
SessionMainColumn.vue
  │
  ├─ SessionPromptArea.vue → PromptArea.vue → PromptInput.vue    ← 用户输入
  │
  └─ SessionContentArea.vue
       └─ SessionTurnsRenderer.vue
            └─ TurnView.vue                                       ← 每一轮 Q&A
                 │
                 ├─ MessageColumnView.vue → Message.vue            ← 用户气泡
                 │
                 ├─ AssistantTimelineView.vue                      ← 助手回复时间线
                 │    ├─ ContextToolGroupView                      ← read/glob/grep/list 聚合
                 │    │    └─ PartRendererView → ReadToolPart/GlobToolPart/...
                 │    ├─ McpToolGroupView                          ← MCP 工具聚合
                 │    │    └─ PartRendererView → MCP 工具组件
                 │    ├─ ReasoningCardView → MarkdownView          ← 推理过程【特权通道】
                 │    │   (AssistantTimelineView 对 reasoning part
                 │    │    绕过 PartRendererView，直接渲染 ReasoningCardView)
                 │    │
                 │    └─ PartRendererView                          ← 零散 part（v-else 通用通道）
                 │         ├─ TextPartDisplay → MarkdownView       ← 最终文本回复
                 │         ├─ ToolPartDisplay → BashToolPart/...   ← 独立工具
                 │         ├─ ReasoningPartDisplay                  ← reasoning【通用通道】
                 │         │   (其他组件如 Message.vue 中 reasoning
                 │         │    part 经 PartRendererView 查表命中此组件)
                 │         └─ PluginPartDisplay
                 │
                 ├─ ThinkingShimmerView                            ← 等待中占位
                 │
                 └─ SummaryPanelView
                      ├─ DiffsAccordionView                        ← 代码变更
                      └─ ChatActionsView                           ← 复制/导出/分享/反馈
```

---

## 各层职责速查

| 目录 | 层级 | 职责 |
|------|------|------|
| `sespage/` | 页面编排 | 顶层 SessionMainColumn、路由、状态工厂、副作用编排、新会话/空状态 |
| `sesturn/` | 单轮消息 | TurnView 及其子组件：用户气泡、助手时间线、推理、工具、diff、操作栏 |
| `msgpart/` | Part 渲染 | 插件化 Part→组件映射 + Tool→组件映射，支持外部扩展注册 |
| `prompt/` | 输入 | contenteditable 输入框、上下文用量、@文件提示 |
| `titlebar/` | 标题栏 | 会话标题编辑、返回、菜单（重命名/删除/分享/导出） |
| `session/` | 数据逻辑 | Provide/Inject 上下文、CRUD、标题同步、滚动、ChatBI、分享、删除 |
| `review/` | 变更审查 | SessionReview、Diff 分类/导航、拖拽 |
| `widget/` | 原子组件 | Button、Icon、Tabs、Toast、Dialog、Tooltip、ResizeHandle 等 |
| `markdown/` | Markdown | MarkdownView 渲染、表格、图表、A2UI |
| `runtime/` | 基础设施 | i18n、全局同步、主题、平台检测、导航 |
| `shared/` | 共享工具 | BackendUrl、Base64、文本节流 hook、类型定义 |
