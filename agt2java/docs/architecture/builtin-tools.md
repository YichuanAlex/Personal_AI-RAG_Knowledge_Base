# 内置 CLI / 本地工具（Builtin Tools）

Agent 在 workspace 内执行的**本地**工具：文件、Shell、网络、DB、编排等。通过 Spring AI `ToolCallback` 注册，由 LLM 在推理循环中调用。

## 注册与解析

```
PromptService / chat/core/ToolRegistry  — 启动时注册内置 ToolCallback
ResolveTools / ToolResolver             — 按 agent + model 过滤可用工具
ToolCallExecutor                        — 流结束后批量 invoke
ToolCallHandler                         — 单次调用、权限、结果写回 Part
PermissionGate / core/permiss           — bash/read/edit 等规则
```

全局注册表：`tools/base/ToolRegistry.java`（静态 Map，与 TS ToolRegistry 对应）。

## 工具分类

### 文件系统 `tools/fs/`

| 工具名 | 类 | 说明 |
|--------|-----|------|
| `read` | `ReadTool` | 读文件 |
| `write` | `WriteTool` | 写/覆盖文件 |
| `edit` | `EditTool` | 单处字符串替换 |
| `multiedit` | `MultiEditTool` | 同文件多处编辑 |
| `apply_patch` | `ApplyPatchTool` | 补丁格式改文件 |
| `glob` | `GlobTool` | 路径 glob |
| `grep` | `GrepTool` | 内容搜索 |
| `list` | `ListTool` | 列目录 |

### Shell `tools/shell/`

| 工具名 | 类 | 说明 |
|--------|-----|------|
| `bash` | `BashTool` | 执行 shell；受 `permission.bash` 规则约束 |

### 网络 `tools/net/`

| 工具名 | 类 | 说明 |
|--------|-----|------|
| `web_fetch` | `NetTool` | HTTP 抓取 |
| `web_search` | `WebSearchTool` | 网页搜索 |
| `code_search` | `CodeSearchTool` | 代码/仓库搜索 |

### 数据库 `tools/db/`

| 工具名 | 类 | 说明 |
|--------|-----|------|
| `db_query` | `DbQueryTool` | SQL 查询（依赖 `dbs.yaml` 等配置） |

### Agent 编排 `tools/agent/`

| 工具名 | 类 | 说明 |
|--------|-----|------|
| `task` | `TaskTool` | 子 Agent / 子任务 |
| `batch` | `BatchTool` | 批量并行工具；有路径/嵌套限制 |
| `todowrite` / `todoread` | `TodoWriteTool` / `TodoReadTool` | 会话 Todo |
| `plan_enter` / `plan_exit` | `PlanEnterTool` / `PlanExitTool` | 计划模式 |
| `skill` | `SkillTool` | 加载 Skill 内容 → 见 [skills.md](./skills.md) |

### 其他

| 工具名 | 类 | 说明 |
|--------|-----|------|
| `lsp` | `LspTool` | LSP documentSymbol 等 |
| `invalid` | `InvalidTool` | 未知工具名兜底 |
| `mcp_status` | `McpStatusTool` | MCP 连接状态（非远程 MCP 本身） |

## 执行上下文

- **工作目录**：`Instance.directory()` / 请求 `directory` 参数 / session 绑定路径
- **ToolContext**：`tools/base/ContextHolder` — sessionId、messageId 等
- **结果**：写入 `ToolPart.state`（pending → running → completed/error），经 SSE 推前端

## 权限

`application.yml` → `permission.read/edit/bash/web/...`（allow/deny/ask）。  
高危 bash 默认 deny；读写的 workspace 隔离由 `PermissEvaluate` 等实现。

## 测试

- 用例清单：`../testcase/basic-tools-natural-language-test.md`
- 批量脚本：`../testcase/scripts/run-basic-tools-batch.sh`

## TS 对照

`backend/src/agent/tools/` 下各 `*Tool.ts`，Java 在 `tools/` 包按域分子目录。
