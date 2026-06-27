---
name: dbs_create
description: "在当前智能体/分身自己 .agent/dbs/db_connection.yaml 中追加数据源声明。用 dbs_create 声明式追加，保留既有数据源。领域文档用 agent_fs 写。只能创建自己的 dbs 资源。"
metadata:
  category: resource-create
  priority: 5
  ui_hidden: true
---

# 创建 dbs 数据源（dbs_create）

## 何时使用

用户要求「加一个数据源 / 配一个数据库连接 / 新增 db 连接」时使用。
只操作**当前智能体/分身自己** `.agent/dbs/` 下的资源，不能跨智能体/分身。

## 两种资源

1. **数据源声明**：`dbs/db_connection.yaml`（聚合单文件）— 用 `dbs_create` 追加
2. **领域文档**：`dbs/{数据源名}/{域名}.md` — 用 `agent_fs` 写

## 工具

- `dbs_create` —— 在 `db_connection.yaml` 的 `datasources:` 下追加新数据源条目
- `agent_fs` —— 写领域文档、reload

## 步骤

### 新增数据源

```
dbs_create(
  name        = "<数据源名>",     // 如 primary
  purpose     = "<用途说明>",
  url         = "jdbc:oracle:thin:@//<host>:<port>/<sid>",
  driverClass = "oracle.jdbc.OracleDriver",
  username    = "<user>",
  password    = "<password>",
  host        = "<host>",         // 可选
  port        = <port>,           // 可选
  database    = "<sid>",          // 可选
  enabled     = true              // 可选，默认 true
)
```
自动在 `datasources:` 下追加条目并热加载，保留既有数据源。
若文件不存在，会创建 `default: <name>` + `datasources:` + 条目。

### 新增领域文档

```
agent_fs(operation="write",
  path="dbs/<数据源名>/<域名>.md",
  content="<领域说明 markdown>")
agent_fs(operation="reload")
```

## db_connection.yaml 格式（dbs_create 自动生成）

```yaml
default: <数据源名>

datasources:
  <数据源名>:
    purpose: "<用途说明>"
    enabled: true
    driver-class-name: <driverClass>
    url: <url>
    host: <host>
    port: <port>
    database: <sid>
    username: <user>
    password: "<password>"
```

## 约束

- 只能写自己 `.agent/dbs/` 下；越界会被拒绝
- dbs_create 保留既有数据源（只追加，不覆盖）
- 内置管理智能体（build/plan/ask）无 .agent bundle，不能用本技能
- 创建智能体/分身本身不在此列——那是 BuildAgent 的 `agent_create`/`avatar_create`
