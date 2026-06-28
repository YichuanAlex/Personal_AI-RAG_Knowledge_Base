# 使用指南

本 Skill 用于 **A2UI v0.9 JSON 生成** 与 **win-design-a2ui-vue 渲染接入**。

## 推荐 Prompt（生成 JSON）

```
生成 A2UI v0.9 JSON，使用 WButton/WForm/WTable 等组件。
先读 protocol/protocol-basics.md、protocol/guidelines.md；
组件名查 component-catalog.md，属性必须对照 references/schemas/{组件}.json，禁止编造字段；
禁止内联嵌套、禁止 Vue 模板。
```

## 推荐 Prompt（JSON Schema 驱动）

```
根据用户需求，先查 schema-index.md 定位组件，
读取 schemas/ 下对应 JSON Schema，按 properties 生成 updateComponents 消息流。
每条消息 version: v0.9，必须有 id:root。
```

## 知识边界

| 需要 | 读本 Skill | 不需要 |
| --- | --- | --- |
| A2UI JSON 消息 | `protocol/` + `schemas/` + `scenes/` | Vue 模板 |
| 组件有哪些属性 | **`schemas/*.json`**（唯一权威） | win-design-next by-name |
| 消息信封 / 绑定 / 事件 | `json-format.md`、`protocol/` | design-patterns |
| 页面布局色值 | — | 用 **win-design-next-vue** Skill |
| AI 聊天气泡 wi- | — | 用 **win-design-ai** Skill |
| 传统 Vue 列表页 | — | 用 **win-design-next-vue** Skill |

## 工作流

**JSON**：协议基础 → catalog 认组件 → **读 schema** → 场景骨架 → validation → forbidden

**Vue 接入**：setup → processor-api → event-listener

## 维护

```bash
node win-design-a2ui-vue/scripts/sync-schemas.js
```

从 `docs/public/a2ui-protocols/` 同步组件 JSON Schema。
