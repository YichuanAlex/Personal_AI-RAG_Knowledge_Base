---
name: rest_create
description: "在当前智能体/分身自己 .agent/rest/ 下创建 REST 接口分区目录。用 rest_create 写 partition.yaml，再用 agent_fs 补 swagger 等。只能创建自己的 rest 分区。"
metadata:
  category: resource-create
  priority: 5
  ui_hidden: true
---

# 创建 rest 接口分区（rest_create）

## 何时使用

用户要求「加一个 rest 接口目录 / 新增服务分区 / 接入一个 swagger 服务」时使用。
只创建**当前智能体/分身自己** `.agent/rest/` 下的分区，不能跨智能体/分身。

## 工具

- `rest_create` —— 写 `rest/{code}/partition.yaml` 并触发热加载
- `agent_fs` —— 补 swagger-resources.json / catalog.json、reload

## 步骤

1. **写 partition.yaml**
   ```
   rest_create(
     code          = "<serviceCode>",
     partitionYaml = "<完整 partition.yaml 内容>"
   )
   ```
   写入 `rest/{code}/partition.yaml`，自动热加载。

2. **（可选）补 swagger / catalog**
   ```
   agent_fs(operation="write", path="rest/<code>/swagger-resources.json", content="<json>")
   agent_fs(operation="reload")
   ```

3. **更新已有分区**
   `rest_create` 拒绝覆盖；改用：
   ```
   agent_fs(operation="edit", path="rest/<code>/partition.yaml", oldString=..., newString=...)
   agent_fs(operation="reload")
   ```

## partition.yaml 格式

```yaml
apiVersion: agentrt.rest-partition/v1
code: <serviceCode>
regFrom: <serviceCode>
instanceSerials: [<序号列表>]
gatewayPrefix: "/<前缀>"
gatewayPrefixes:
  - /<前缀>
swaggerPath: /v2/api-docs
summary: "<描述>"
enabled: true
consulServices:
  - <服务名>
```

- `code`：分区唯一标识（与目录名一致）
- `gatewayPrefix`：网关前缀
- `swaggerPath`：swagger 文档路径
- `enabled`：是否启用

## 约束

- 只能写自己 `.agent/rest/` 下；越界会被拒绝
- 不能覆盖既有分区（目录已存在时 rest_create 拒绝；更新走 agent_fs edit）
- 内置管理智能体（build/plan/ask）无 .agent bundle，不能用本技能
- 创建智能体/分身本身不在此列——那是 BuildAgent 的 `agent_create`/`avatar_create`
