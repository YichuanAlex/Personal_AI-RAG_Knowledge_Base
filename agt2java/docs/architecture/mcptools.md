# MCP 工具

连接**外部 MCP Server**，将其 tools 暴露给 Agent，与内置工具在同一推理循环里被 LLM 调用。

## 架构

```
application.yml  mcp.mdt-clinical.url → http://127.0.0.1:8091/mcp
        │
        ▼
McpClientService          @PostConstruct initAll，维护 McpSyncClient
        ├─ McpConnectionManager
        ├─ McpReconnectManager
        └─ McpToolAggregator    聚合各 server 的 tools → ToolCallback
                │
                ▼
ToolResolver / ResolveTools   合并内置 + MCP 工具列表
                │
                ▼
ToolCallExecutor              LLM 选中 MCP 工具名时 invoke
```

## 关键类

| 类 | 路径 | 作用 |
|----|------|------|
| `McpClientService` | `core/mcpsdk/` | 连接生命周期、状态 |
| `McpToolAggregator` | `core/mcpsdk/` | 工具名 → callback |
| `McpToolCallback` | `core/mcpsdk/` | 单次 MCP tool 调用适配 |
| `McpStatusTool` | `tools/mcp/` | Agent 可查连接与工具数量 |
| `McpPolicyBuilder` | `core/agents/` | Agent 级 MCP 策略 |

## 配置示例

```yaml
mcp:
  mdt-clinical:
    type: remote
    url: http://127.0.0.1:8091/mcp
    enabled: true
```

本地联调需 **ihsmdt 后端 :8091** 运行（`./devctl.sh status`）。

## 与内置工具的区别

| | 内置工具 | MCP 工具 |
|---|----------|----------|
| 实现 | `tools/*` Java 类 | 远程 server 提供 schema |
| 注册 | `ToolRegistry.register` | `McpToolAggregator` 动态聚合 |
| 典型 | bash、read、write | `application_get_by_id` 等临床工具 |

工具名在 LLM 视野中**扁平列表**；MCP 工具通常带 server 前缀或原名（以 aggregator 为准）。

## 事件与状态

- 连接状态：`connected` / `disconnected` / `disabled`
- Agent 通过 `mcp_status` 工具或内部状态 Map 观测

## 测试

- `../testcase/basic-tools-natural-language-test.md` § MCP 抽样（申请 ID 37 等）
- 前置：8091 MCP endpoint 可达

## TS 对照

`backend/src/mcp/`、`McpClient` 系列；Java 为 `core/mcpsdk/`。
