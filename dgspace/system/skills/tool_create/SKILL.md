---
name: tool_create
description: "在当前智能体/分身自己 .agent/tools/ 下创建自定义工具目录 + tool.yaml。用 tool_create 写 tool.yaml 并触发热加载。只能创建自己的 tool。"
metadata:
  category: resource-create
  priority: 5
  ui_hidden: true
---

# 创建自定义工具（tool_create）

## 何时使用

用户要求「加一个自定义工具 / 新增 tool / 配一个 tool.yaml」时使用。
只创建**当前智能体/分身自己** `.agent/tools/` 下的工具，不能跨智能体/分身。

## 资源形态

`tools/{toolName}/tool.yaml` —— 每个工具一个目录，内含 `tool.yaml` 声明。

## 工具

- `tool_create` —— 写 `tools/{name}/tool.yaml` 并触发热加载
- `agent_fs` —— 增量改、reload

## 步骤

1. **写 tool.yaml**
   ```
   tool_create(
     name     = "<toolName>",
     toolYaml = "<完整 tool.yaml 内容>"
   )
   ```
   写入 `tools/{name}/tool.yaml`，自动热加载。

2. **更新已有工具**
   `tool_create` 拒绝覆盖；改用：
   ```
   agent_fs(operation="edit", path="tools/<toolName>/tool.yaml", oldString=..., newString=...)
   agent_fs(operation="reload")
   ```

## tool.yaml 格式

参考 `dgspace/system/tools/system_ping/tool.yaml` 等样例。一般包含工具 id、描述、参数 schema、执行方式（local 脚本 / remote 调用）等。

## 约束

- 只能写自己 `.agent/tools/` 下；越界会被拒绝
- 不能覆盖既有工具（目录已存在时 tool_create 拒绝；更新走 agent_fs edit）
- 内置管理智能体（build/plan/ask）无 .agent bundle，不能用本技能
- 创建智能体/分身本身不在此列——那是 BuildAgent 的 `agent_create`/`avatar_create`
