# A2UI v0.9 协议参考索引

> 渲染器 `win-design-a2ui-vue` | 生成 JSON 前必读对应 schema

本目录是 `a2ui_create` 技能的协议知识库，按"AI 生成 JSON 的工作流"分四块。

## 一、组件（白名单 + Schema）

| 文件 | 用途 |
| --- | --- |
| [components/catalog.md](components/catalog.md) | 54 组件白名单（component 名、分类、用途） |
| [components/schema-index.md](components/schema-index.md) | 组件 → schema 文件映射表 |
| [components/schemas/](components/schemas/) | 54 个组件 JSON Schema（**属性权威源**） |

## 二、协议规则

| 文件 | 用途 |
| --- | --- |
| [protocol/basics.md](protocol/basics.md) | 4 种消息类型（createSurface/updateComponents/updateDataModel/deleteSurface） |
| [protocol/guidelines.md](protocol/guidelines.md) | 协议硬规则（扁平结构、children 仅 id） |
| [protocol/validation.md](protocol/validation.md) | 校验规则 |
| [protocol/forbidden.md](protocol/forbidden.md) | 禁止项清单 |
| [protocol/data-binding.md](protocol/data-binding.md) | 数据绑定（modelValue.path） |
| [protocol/events.md](protocol/events.md) | 事件机制（action.event.name） |
| [protocol/load-event-handler.md](protocol/load-event-handler.md) | loadEventHandler |
| [protocol/json-format.md](protocol/json-format.md) | 消息/action/格式大全 |
| [protocol/examples.md](protocol/examples.md) | 完整示例 |
| [protocol/recipes/](protocol/recipes/) | 分类配方（布局/表单/数据展示/文本/交互） |

## 三、场景骨架

| 文件 | 用途 |
| --- | --- |
| [scenes/query-form.md](scenes/query-form.md) | 查询表单 JSON 骨架 |
| [scenes/list-table.md](scenes/list-table.md) | 列表表格 JSON 骨架 |

## 四、Vue 接入（生成 JSON 任务一般用不到）

| 文件 | 用途 |
| --- | --- |
| [vue-setup/usage-guide.md](vue-setup/usage-guide.md) | 双模式用法总览 |
| [vue-setup/setup.md](vue-setup/setup.md) | 安装 win-design-a2ui-vue |
| [vue-setup/processor-api.md](vue-setup/processor-api.md) | processMessages / processMessages2 |
| [vue-setup/event-listener.md](vue-setup/event-listener.md) | 事件监听 |

## 生成 JSON 工作流

1. 查 [components/catalog.md](components/catalog.md) 确认组件名
2. read [components/schemas/{组件}.json](components/schemas/) 拿属性权威源
3. 读 [protocol/basics.md](protocol/basics.md) + [protocol/forbidden.md](protocol/forbidden.md) 掌握规则
4. 按场景套 [scenes/](scenes/) 或 [protocol/recipes/](protocol/recipes/) 骨架
5. 对照 [protocol/validation.md](protocol/validation.md) 校验
