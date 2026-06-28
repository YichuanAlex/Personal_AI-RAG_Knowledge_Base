---
name: a2ui_create
description: "在当前智能体/分身自己 .agent/a2ui/ 下创建符合 A2UI v0.9 协议的交互表单 JSON。先按 references/schemas 生成合规 JSON，再用 a2ui_create 工具落盘并热加载。只能创建自己的 a2ui。"
metadata:
  category: resource-create
  priority: 5
  ui_hidden: true
---

# 创建 a2ui 表单（a2ui_create）

> A2UI **v0.9** | 渲染器 `win-design-a2ui-vue` | 生成 JSON 前必读对应 schema

本技能合并两类职责：
- **协议知识**：生成符合 A2UI v0.9、能被 `win-design-a2ui-vue` 渲染器正确渲染的 JSON
- **落盘操作**：用 `a2ui_create` 工具把 JSON 写到当前智能体/分身 `.agent/a2ui/{id}.json` 并热加载

---

## 何时使用

用户要求「加一个 a2ui 表单 / 新增交互表单 / 配一个选择表单 / 加个表单界面」时使用。
只创建**当前智能体/分身自己** `.agent/a2ui/` 下的表单，不能跨智能体/分身。

---

## 一、生成合规 JSON（协议）

### S — Scope

| 项 | 说明 |
| --- | --- |
| 协议 | A2UI v0.9 |
| 组件 | 54 个，见 [references/components/catalog.md](references/components/catalog.md) |
| **属性权威源** | [references/components/schemas/](references/components/schemas/) 下 JSON Schema（**非**臆造） |
| 禁止 | Vue 模板冒充 JSON、内联嵌套、无 root、胡编 component 名或 schema 外属性 |

### P — Process

1. 读 [references/protocol/basics.md](references/protocol/basics.md) 了解消息结构与扁平规则
2. 在 [references/components/catalog.md](references/components/catalog.md) 确认组件名（如 `WInput`/`WButton`/`WForm`）
3. **用 read 工具打开 [references/components/schemas/{组件}.json](references/components/schemas/)**，仅使用 schema `properties` 声明的字段（按需读，不要全量加载）
4. 按场景读 [references/scenes/](references/scenes/)（query-form / list-table 骨架）
5. 对照 [references/protocol/validation.md](references/protocol/validation.md)
6. 输出前 → [references/protocol/forbidden.md](references/protocol/forbidden.md)

### O — Output 清单（JSON 必须满足）

- [ ] 顶层含 `surfaceId`、`catalogMeta`、`components` 数组
- [ ] `components` 中存在 `id: "root"` 组件
- [ ] 扁平结构，`children` 仅为 id 字符串（非内联对象）
- [ ] 每个组件 `component` 名在白名单内、字段均来自对应 **JSON Schema**
- [ ] `WButton` 文案通过 `Text`/`WText` child
- [ ] `action.event.name` 已定义（如需交互）
- [ ] `catalogMeta.mode`：`blocking`（阻塞等用户提交）或非阻塞

### JSON 顶层结构

```json
{
  "surfaceId": "<唯一标识>",
  "catalogMeta": {
    "description": "<表单描述>",
    "keywords": ["关键词1"],
    "stage": "<业务阶段>",
    "mode": "blocking"
  },
  "components": [
    { "id": "root", "component": "WSpace", "direction": "vertical", "size": 12, "children": ["form1"] },
    { "id": "form1", "component": "WForm", "children": ["item1"] },
    { "id": "item1", "component": "WFormItem", "label": "姓名", "children": ["input1"] },
    { "id": "input1", "component": "WInput", "prop": "name" }
  ]
}
```

> 上面仅为示意；每个组件的真实字段以 [references/components/schemas/{组件}.json](references/components/schemas/) 为准。

---

## 二、落盘（工具）

### 创建表单

```
a2ui_create(
  id   = "<表单id>",
  json = "<完整合规 JSON>"
)
```

写入 `a2ui/{id}.json`，自动热加载。

### 更新已有表单

`a2ui_create` 拒绝覆盖既有文件；改用：

```
agent_fs(operation="edit", path="a2ui/<表单id>.json", oldString=..., newString=...)
agent_fs(operation="reload")
```

---

## 约束

- 只能写自己 `.agent/a2ui/` 下；越界会被拒绝
- 不能覆盖既有表单（同名 JSON 已存在时 a2ui_create 拒绝；更新走 agent_fs edit）
- 内置管理智能体（build/plan/ask）无 .agent bundle，不能用本技能
- 生成 JSON 必须符合 A2UI v0.9 协议，否则渲染器无法渲染
- 创建智能体/分身本身不在此列——那是 BuildAgent 的 `agent_create`/`avatar_create`

---

## references 索引

> 完整索引见 [references/README.md](references/README.md)

| 路径 | 用途 |
| --- | --- |
| [references/README.md](references/README.md) | **总索引**（按工作流分四块） |
| [references/components/catalog.md](references/components/catalog.md) | 54 组件白名单 |
| [references/components/schema-index.md](references/components/schema-index.md) | **Schema 入口**（组件→schema 映射） |
| [references/components/schemas/](references/components/schemas/) | 54 组件 JSON Schema（属性权威源） |
| [references/protocol/](references/protocol/) | 协议规则、分类配方、校验、禁止项 |
| [references/scenes/](references/scenes/) | JSON 场景骨架（表单 / 表格） |
| [references/vue-setup/](references/vue-setup/) | Vue 接入渲染器（生成 JSON 任务一般用不到） |
