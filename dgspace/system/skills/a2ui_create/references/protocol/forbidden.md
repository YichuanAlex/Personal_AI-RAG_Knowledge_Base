# 禁用清单

## 绝对禁止（JSON 任务）

- 在 **A2UI JSON 任务** 中输出 Vue 模板替代协议消息
- 组件 **内联嵌套**（必须扁平 `id` + `children`/`child` 引用）
- 省略 `version: "v0.9"`
- 无 `id: "root"` 根组件
- 臆造未在 [components/catalog.md](../components/catalog.md) 列出的 `component` 类型
- **臆造 schema 未声明的属性**（须对照 [components/schemas/](../components/schemas/)）
- 按钮文字直接写在 `WButton` 上（须 `child` 引用 `Text`/`WText`）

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
