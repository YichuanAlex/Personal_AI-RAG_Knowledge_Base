# 内置 CLI / 本地工具（Builtin Tools）

Agent 在 workspace 内执行的**本地**工具：文件、Shell、网络、DB、交互、记忆、编排等。通过 Spring AI `@Tool` 注解声明，由 LLM 在推理循环中调用。

## 注册与解析

```
chat/core/ToolRegistry          — 启动时注册所有 @Tool ToolCallback（Spring AI 集成层）
tools/base/ToolRegistry         — 静态 Map 工具注册表（与 TS ToolRegistry 对应）
chat/resolve/ResolveTools       — 按 agent + model 过滤可用工具
chat/core/ToolResolver          — 工具元数据解析
chat/loop/ToolCallExecutor      — 流结束后批量 invoke
chat/handler/ToolCallHandler    — 单次调用、权限、结果写回 Part
chat/handler/PermissionGate     — 权限裁决入口
core/permiss/PermissEvaluate    — 规则评估（allow/deny/ask）
```

## 工具分类

### 文件系统 `tools/fs/`

- `read` — `ReadTool`：读文件
- `write` — `WriteTool`：写/覆盖文件
- `edit` — `EditTool`：单处字符串替换
- `multiedit` — `MultiEditTool`：同文件或多文件多处编辑
- `apply_patch` — `ApplyPatchTool`：补丁格式改文件
- `glob` — `GlobTool`：路径 glob 匹配
- `grep` — `GrepTool`：正则内容搜索
- `list` — `ListTool`：列目录

辅助类：`EditInputParser`（编辑输入解析）。

### Shell `tools/shell/`

- `bash` — `BashTool`：执行 shell 命令；受 `permission.bash` 规则约束

### 网络 `tools/net/`

- `webfetch` — `NetTool`：HTTP 抓取网页内容
- `websearch` — `WebSearchTool`：网页搜索
- `code_search` — `CodeSearchTool`：项目代码/仓库搜索

### 数据库 `tools/db/`

- `db_query` — `DbQueryTool`：SQL 查询（只读 SELECT）

辅助类：`DbConfigLoader`（配置加载）、`DbConnectionPool`（连接池）。

### 交互 `tools/interact/`

Agent 与用户之间的阻断/非阻断交互工具。

- `ask_question` — `AskQuestionTool`：向用户提问并等待回复（choice/select/date 等）；用于推理澄清和数据收集
- `await_surface` — `AwaitSurfaceTool`：渲染 A2UI 表单并阻断等待用户填写（mode: blocking）
- `display_surface` — `DisplaySurfaceTool`：非阻断显示 A2UI 表单（mode: display）；运行时自动纠偏 blocking 表单

辅助类：`A2uiCatalogResolver`（解析 A2UI 模板 catalog 的 mode 和 surfaceId）。

### 记忆 `tools/mem/`

Agent 长期记忆管理，支持存取、搜索、列表。

- `memory_get` — `MemoryTool#memoryGet`：按路径读取内存条目
- `memory_append` — `MemoryTool#memoryAppend`：向内存条目追加内容（不存在则创建）
- `memory_write` — `MemoryTool#memoryWrite`：覆盖写入内存条目
- `memory_search` — `MemoryTool#memorySearch`：基于语义相似度的记忆检索
- `memory_list` — `MemoryTool#memoryList`：列出目录下所有内存路径

### Agent 编排 `tools/agent/`

- `task` — `TaskTool`：子 Agent / 子任务分发
- `batch` — `BatchTool`：批量并行工具调用；同文件只可修改一次，有路径/嵌套限制
- `todo_add` — `TodoAddTool`：添加待办条目（默认 pending 状态）
- `todo_get` — `TodoGetTool`：读取当前会话待办列表
- `plan_enter` — `PlanEnterTool`：自动切换到规划智能体（无需用户确认）
- `plan_exit` — `PlanExitTool`：退出规划模式（系统自动处理，兜底工具）
- `skill` — `SkillTool`：加载 Skill 内容 → 见 [skills.md](./skills.md)

辅助类：`BatchPathGuard`（批量路径冲突检测）、`BatchInputParser`（批量输入解析）。

### MCP `tools/mcp/`

- `mcp_status` — `McpStatusTool`：查询已配置 MCP 服务器的连接状态、工具数量和连接地址

### 其他

- `lsp` — `LspTool`（`tools/lsp/`）：LSP 操作（goToDefinition、findReferences、hover、documentSymbol、workspaceSymbol 等）
- `invalid` — `InvalidTool`（`tools/base/`）：未知工具名兜底

辅助类（`tools/lsp/`）：`LspClient`（LSP 客户端连接）。

## 执行上下文

- **工作目录**：`Instance.directory()` / 请求 `directory` 参数 / session 绑定路径
- **ContextHolder**（`tools/base/ContextHolder.java`）：ThreadLocal 持有当前工具调用上下文
  - `sessionID` — 会话 ID
  - `agentName` — Agent 名称
  - `TOOL_CTX` — `InteractRequest.ToolContext`（messageID/callID 等）
- **结果**：写入 `ToolPart.state`（pending → running → completed/error），经 SSE 推前端

## 权限

`application.yml` → `permission.read/edit/bash/web/...`（allow/deny/ask）。
高危 bash 默认 deny；读写的 workspace 隔离由 `core/permiss/PermissEvaluate` 实现。

权限相关类（`core/permiss/`）：`Permiss`、`PermissRules`、`PermissSchemas`、`PermissRoute`、`PermissStore`、`PermissEvaluate`、`PermissAskReply`、`Rule`、`Ruleset`、`ToolRef`、`BashArity`、`PermissionRequest`、`PermissionRejectedError`、`PermissionErrors`。

## 基础类 `tools/base/`

- `ToolRegistry` — 静态工具注册表（Map<toolName, ToolCallback>）
- `ToolInfo` / `ToolMetadata` / `ToolDefintion` — 工具元数据描述
- `ToolResult` — 工具调用结果封装
- `ToolContext` — 工具上下文（配合 `ContextHolder`）
- `CallbackInvoke` — 回调调用辅助
- `ExtDirectory` — 扩展目录
- `Truncate` — 输出截断工具
- `InvalidTool` — 未知工具兜底

## 测试

- 用例清单：`../testcase/basic-tools-natural-language-test.md`
- 批量脚本：`../testcase/scripts/run-basic-tools-batch.sh`

## TS 对照

`backend/src/agent/tools/` 下各 `*Tool.ts`，Java 在 `tools/` 包按域分子目录（fs/shell/net/db/interact/mem/agent/mcp/lsp/base）。
