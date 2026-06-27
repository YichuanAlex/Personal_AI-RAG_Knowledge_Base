---
name: mcp_create
description: "在当前智能体/分身自己 .agent/mcp/mcp.yaml 中追加 MCP 服务条目。用 mcp_create 声明式追加，保留既有条目。只能创建自己的 mcp 配置。"
metadata:
  category: resource-create
  priority: 5
  ui_hidden: true
---

# 创建 MCP 服务配置（mcp_create）

## 何时使用

用户要求「加一个 MCP 服务 / 配一个 MCP 连接 / 接入一个 MCP 端点」时使用。
只操作**当前智能体/分身自己** `.agent/mcp/` 下的资源，不能跨智能体/分身。

## 资源形态

`mcp/mcp.yaml` 是**聚合单文件**，结构 `mcp: { <服务名>: { ... } }`。
`mcp_create` 在 `mcp:` 下追加一个服务条目，保留既有条目。

## 工具

- `mcp_create` —— 声明式追加 MCP 服务条目
- `agent_fs` —— 查看现有配置、reload

## 步骤

1. **追加 MCP 服务**
   ```
   mcp_create(
     name            = "<服务名>",
     type            = "remote",                // local | remote
     url             = "http://127.0.0.1:5700/mcp/<名>",
     enabled         = true,                    // 可选，默认 true
     environmentYaml = "<键>: <值>",            // 可选，environment 块的多行 yaml
     toolTimeoutMs   = 60000,                   // 可选，默认 60000
     timeout         = 10000                    // 可选，默认 10000
   )
   ```
   自动在 `mcp:` 下追加条目并热加载。保留既有条目。
   若文件不存在，会创建 `mcp:` + 条目。

2. **查看现有配置**
   ```
   agent_fs(operation="read", path="mcp/mcp.yaml")
   ```

## 生成的条目格式

```yaml
mcp:
  <服务名>:
    type: <type>
    enabled: <enabled>
    url: <url>
    environment:
      <键>: <值>
    toolTimeoutMs: <toolTimeoutMs>
    timeout: <timeout>
```

- `type`：`local`（内置 Java MCP）或 `remote`（远端 HTTP MCP）
- `url`：remote 时的 MCP Streamable HTTP 端点
- `environment`：连接器默认凭据 / 内置服务配置项
- `toolTimeoutMs`：单次工具调用超时（毫秒）
- `timeout`：连接/握手超时（毫秒）

## 约束

- 只能写自己 `.agent/mcp/` 下；越界会被拒绝
- mcp_create 只追加不覆盖（保留既有条目）
- 内置管理智能体（build/plan/ask）无 .agent bundle，不能用本技能
- 创建智能体/分身本身不在此列——那是 BuildAgent 的 `agent_create`/`avatar_create`
