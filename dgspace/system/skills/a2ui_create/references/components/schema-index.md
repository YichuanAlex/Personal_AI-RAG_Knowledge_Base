---
description: A2UI 组件 JSON Schema 索引（生成 JSON 前必读对应 schema 文件）
---

# JSON Schema 索引

> 共 54 个组件 Schema | 源目录 `docs/public/a2ui-protocols/`  
> **生成组件 JSON 前，必须先读对应 schema 文件**，禁止臆造属性。

## 用法

1. 在 [catalog.md](catalog.md) 确认组件名（如 `WButton`）
2. 打开本表对应 [schemas/](schemas/) 下的 `.json` 文件
3. 仅使用 schema `properties` 中声明的字段
4. 遵守 [protocol/guidelines.md](protocol/guidelines.md) 的扁平结构与消息格式

## 组件 Schema 列表

| component | Schema 文件 | 说明 |
| --- | --- | --- |
| `pango-editor` | [schemas/pango-editor.json](schemas/pango-editor.json) | 编辑器组件 |
| `Text` | [schemas/text.json](schemas/text.json) | 文本组件 |
| `WAutocomplete` | [schemas/w-autocomplete.json](schemas/w-autocomplete.json) | 自动补全输入框 |
| `WButton` | [schemas/w-button.json](schemas/w-button.json) | 按钮组件 |
| `WCard` | [schemas/w-card.json](schemas/w-card.json) | 卡片组件 |
| `WCascader` | [schemas/w-cascader.json](schemas/w-cascader.json) | 级联选择器组件 |
| `WCheckboxGroup` | [schemas/w-checkbox-group.json](schemas/w-checkbox-group.json) | 复选框组组件 |
| `WCol` | [schemas/w-col.json](schemas/w-col.json) | 列组件 |
| `WCollapseItem` | [schemas/w-collapse-item.json](schemas/w-collapse-item.json) | 折叠项组件 |
| `WCollapse` | [schemas/w-collapse.json](schemas/w-collapse.json) | 折叠面板组件 |
| `WDatePicker` | [schemas/w-date-picker.json](schemas/w-date-picker.json) | 日期选择器组件 |
| `WDescriptionsItem` | [schemas/w-descriptions-item.json](schemas/w-descriptions-item.json) | 描述项组件 |
| `WDescriptions` | [schemas/w-descriptions.json](schemas/w-descriptions.json) | 描述列表组件 |
| `WDivider` | [schemas/w-divider.json](schemas/w-divider.json) | 分割线组件 |
| `WEmpty` | [schemas/w-empty.json](schemas/w-empty.json) | 空状态组件 |
| `WFormItem` | [schemas/w-form-item.json](schemas/w-form-item.json) | 表单项组件 |
| `WForm` | [schemas/w-form.json](schemas/w-form.json) | 表单组件 |
| `WIcon` | [schemas/w-icon.json](schemas/w-icon.json) | 图标组件 |
| `WInputNumber` | [schemas/w-input-number.json](schemas/w-input-number.json) | 数字输入框组件 |
| `WInputTag` | [schemas/w-input-tag.json](schemas/w-input-tag.json) | 标签输入框 |
| `WInput` | [schemas/w-input.json](schemas/w-input.json) | 输入框组件 |
| `WLink` | [schemas/w-link.json](schemas/w-link.json) | 链接组件 |
| `WList` | [schemas/w-list.json](schemas/w-list.json) | 列表组件 |
| `WMention` | [schemas/w-mention.json](schemas/w-mention.json) | 提及组件 |
| `WProgress` | [schemas/w-progress.json](schemas/w-progress.json) | 进度条 |
| `WRadioGroup` | [schemas/w-radio-group.json](schemas/w-radio-group.json) | 单选框组组件 |
| `WRow` | [schemas/w-row.json](schemas/w-row.json) | 行组件 |
| `WSegmented` | [schemas/w-segmented.json](schemas/w-segmented.json) | 分段控制器 |
| `WSelectV2` | [schemas/w-select-v2.json](schemas/w-select-v2.json) | 虚拟化下拉选择组件 |
| `WSelect` | [schemas/w-select.json](schemas/w-select.json) | 下拉选择组件 |
| `WSpace` | [schemas/w-space.json](schemas/w-space.json) | 间距组件 |
| `WSplitterPanel` | [schemas/w-splitter-panel.json](schemas/w-splitter-panel.json) | 分隔面板项 |
| `WSplitter` | [schemas/w-splitter.json](schemas/w-splitter.json) | 分隔面板 |
| `WStatus` | [schemas/w-status.json](schemas/w-status.json) | 状态组件 |
| `WSwitch` | [schemas/w-switch.json](schemas/w-switch.json) | 开关组件 |
| `WTableColumn` | [schemas/w-table-column.json](schemas/w-table-column.json) | 表格列组件 |
| `WTableSelect` | [schemas/w-table-select.json](schemas/w-table-select.json) | 下拉表格选择组件 |
| `WTableV2` | [schemas/w-table-v2.json](schemas/w-table-v2.json) | 虚拟化表格组件 |
| `WTable` | [schemas/w-table.json](schemas/w-table.json) | 表格组件 |
| `WTag` | [schemas/w-tag.json](schemas/w-tag.json) | 标签组件 |
| `WText` | [schemas/w-text.json](schemas/w-text.json) | 文本组件 |
| `WTimePicker` | [schemas/w-time-picker.json](schemas/w-time-picker.json) | 时间选择器组件 |
| `WTimeSelect` | [schemas/w-time-select.json](schemas/w-time-select.json) | 时间选择组件 |
| `WTimelineItem` | [schemas/w-timeline-item.json](schemas/w-timeline-item.json) | 时间线节点组件 |
| `WTimeline` | [schemas/w-timeline.json](schemas/w-timeline.json) | 时间线组件 |
| `WTitle` | [schemas/w-title.json](schemas/w-title.json) | 标题组件 |
| `WTransfer` | [schemas/w-transfer.json](schemas/w-transfer.json) | 穿梭框 |
| `WTreeSelect` | [schemas/w-tree-select.json](schemas/w-tree-select.json) | 树形选择组件 |
| `WTreeV2` | [schemas/w-tree-v2.json](schemas/w-tree-v2.json) | 虚拟化树形控件 |
| `WTree` | [schemas/w-tree.json](schemas/w-tree.json) | 树形控件 |
| `WiCheckboxGroup` | [schemas/wi-checkbox-group.json](schemas/wi-checkbox-group.json) | 复选框组组件 |
| `WiListTableSelect` | [schemas/wi-list-table-select.json](schemas/wi-list-table-select.json) | 列表选择器组件 |
| `WiRadioGroup` | [schemas/wi-radio-group.json](schemas/wi-radio-group.json) | 单选框组组件 |
| `WiTag` | [schemas/wi-tag.json](schemas/wi-tag.json) | 标签组件 |

## 协议级 Schema（仓库内）

消息信封格式见仓库 `specification/v0_9/json/`（如 `server_to_client.json`）。本 Skill 以 [protocol/basics.md](../protocol/basics.md) 为消息结构说明。

详细字段说明见 [schemas/README.md](schemas/README.md)。
