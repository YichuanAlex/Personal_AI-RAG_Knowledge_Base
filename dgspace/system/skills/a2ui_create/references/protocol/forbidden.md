# 禁用清单

## 绝对禁止（JSON 任务）

- 在 **A2UI JSON 任务** 中输出 Vue 模板替代协议消息
- 组件 **内联嵌套**（必须扁平 `id` + `children`/`child` 引用）
- 用 **标准消息格式**（`version`/`createSurface`/`updateComponents` 包裹）落盘——a2ui_create 落盘用**简化格式**（`{surfaceId, catalogMeta, components}` 直接顶层，**不要 `version` 字段**）
- 无 `id: "root"` 根组件
- 臆造未在 [components/catalog.md](../components/catalog.md) 列出的 `component` 类型
- **臆造 schema 未声明的属性**（须对照 [components/schemas/](../components/schemas/)）

## 文案字段硬规则（写错直接渲染空白）

| 组件 | 正确 | 错误 | 后果 |
| --- | --- | --- | --- |
| `Text` / `WText` | `text` | ❌ `content` | 文字不显示 |
| `WButton` 引用文案节点 | `child`（单字符串） | ❌ `children`（数组） | 按钮变空白方块 |

- 按钮文字**必须**通过 `child` 指向一个 `Text`/`WText` 节点（`child` 是**单字符串**，不是数组）
- `Text`/`WText` 的文案用 **`text`** 字段，不是 `content`
- 容器组件（`WSpace`/`WForm`/`WFormItem`/`WCard`/`WRow`/`WCol` 等）才用 `children`（数组）

## 勿混淆

| 场景 | 用什么 |
| --- | --- |
| AI Agent 推 JSON 渲染 | 本 Skill：`components/schemas/` + `protocol/` |
| 传统 Vue 页面 | win-design-next-vue Skill |
| AI 聊天气泡 Vue 页 | win-design-ai Skill |
| 颜色 / 布局 Token | win-design-next-vue Skill（本 Skill **无** design-patterns） |

## 协议硬规则

见 [guidelines.md](guidelines.md)、[validation.md](validation.md)。

## 属性查表顺序

1. [components/schema-index.md](../components/schema-index.md) → `components/schemas/{组件}.json`
2. [recipes/](recipes/) 分类配方（辅助）
3. **禁止** 直接照搬 win-design-next 的 Vue props 文档

> ⚠️ 注意：`protocol/` 下部分文档（examples.md、scenes/）示例用的是**标准消息格式**（`version`+`updateComponents` 包裹），那是渲染器运行时消息格式，**不是 a2ui_create 落盘格式**。落盘一律用**简化格式**（`{surfaceId, catalogMeta, components}` 直接顶层），参见 SKILL.md 顶层结构示例。
