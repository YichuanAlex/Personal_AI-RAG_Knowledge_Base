---
name: a2ui_create
description: "在当前智能体/分身自己 .agent/a2ui/ 下创建交互表单（A2UI）。用 a2ui_create 写 JSON 表单文件，再用 agent_fs 更新。只能创建自己的 a2ui。"
metadata:
  category: resource-create
  priority: 5
  ui_hidden: true
---

# 创建 a2ui 表单（a2ui_create）

## 何时使用

用户要求「加一个 a2ui 表单 / 新增交互表单 / 配一个选择表单 / 加个表单界面」时使用。
只创建**当前智能体/分身自己** `.agent/a2ui/` 下的表单，不能跨智能体/分身。

## 工具

- `a2ui_create` —— 写 `a2ui/{id}.json`（单文件）并触发热加载
- `agent_fs` —— 增量改表单 JSON、reload

## 步骤

1. **写表单 JSON**
   ```
   a2ui_create(
     id   = "<表单id>",
     json = "<完整 JSON 内容>"
   )
   ```
   写入 `a2ui/{id}.json`，自动热加载。

2. **更新已有表单**
   `a2ui_create` 拒绝覆盖既有文件；改用：
   ```
   agent_fs(operation="edit", path="a2ui/<表单id>.json", oldString=..., newString=...)
   agent_fs(operation="reload")
   ```

## JSON 格式

```json
{
  "surfaceId": "<唯一标识>",
  "catalogMeta": {
    "description": "<表单描述>",
    "keywords": ["关键词1", "关键词2"],
    "stage": "<业务阶段>",
    "statusCode": "<状态码，可选>",
    "mode": "blocking"
  },
  "components": [
    {
      "id": "page_root",
      "component": "WSpace",
      "direction": "vertical",
      "size": 12,
      "alignment": "start",
      "children": ["<子组件id>"]
    }
  ]
}
```

- `surfaceId`：表单唯一标识
- `catalogMeta.mode`：`blocking`（阻塞，等用户提交）或非阻塞
- `components`：组件树，每个组件有 `id`/`component`/`children` 等

## 约束

- 只能写自己 `.agent/a2ui/` 下；越界会被拒绝
- 不能覆盖既有表单（同名 JSON 已存在时 a2ui_create 拒绝；更新走 agent_fs edit）
- 内置管理智能体（build/plan/ask）无 .agent bundle，不能用本技能
- 创建智能体/分身本身不在此列——那是 BuildAgent 的 `agent_create`/`avatar_create`
