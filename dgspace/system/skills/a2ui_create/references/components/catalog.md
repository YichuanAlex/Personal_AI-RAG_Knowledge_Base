---
description: 'win-design-a2ui-vue(A2UI、a2ui) 组件参考，包含所有内置组件及其事件类型。'
---

# 组件参考

`a2ui-vue` 内置了 53 个组件，覆盖布局、内容展示、交互、数据展示等类别。

所有组件均可通过 A2UI JSON 消息驱动，也可直接作为 Vue 组件导入使用。

> **生成 JSON 时**：属性以 [schema-index.md](schema-index.md) → [schemas/](schemas/) 下 JSON Schema 为准（**非** Vue 文档）。  
> 需要了解哪些属性支持 `path` 数据绑定？请参阅 [path 数据绑定速查](#path-数据绑定速查)。

## 组件汇总

| 组件名              | 类型        | 说明                                | Schema |
| ------------------- | ----------- | ----------------------------------- | ---------------------------------- |
| `Text`              | A2UI 基础   | 文本组件，支持语义化变体渲染        | [text.json](schemas/text.json) |
| `WRow`              | WinDesign   | 行布局容器，水平排列子组件          | [w-row.json](schemas/w-row.json) |
| `WCol`              | WinDesign   | 列布局容器，配合 WRow 使用          | [w-col.json](schemas/w-col.json) |
| `WSpace`            | WinDesign   | 间距组件，设置组件间间距            | [schemas/w-space.json](schemas/w-space.json)              |
| `WDivider`          | WinDesign   | 分割线，用于内容区域分隔            | [schemas/w-divider.json](schemas/w-divider.json)            |
| `WCard`             | WinDesign   | 卡片组件，信息容器                  | [schemas/w-card.json](schemas/w-card.json)               |
| `WButton`           | WinDesign   | 按钮组件，支持点击事件              | [schemas/w-button.json](schemas/w-button.json)             |
| `WLink`             | WinDesign   | 链接组件，跳转或触发点击事件        | [schemas/w-link.json](schemas/w-link.json)               |
| `WText`             | WinDesign   | WinDesign 文本组件                  | [schemas/w-text.json](schemas/w-text.json)               |
| `WTag`              | WinDesign   | 标签组件，用于标记和分类            | [schemas/w-tag.json](schemas/w-tag.json)                |
| `WStatus`           | WinDesign   | 状态指示，带圆点的状态文字展示      | [schemas/w-status.json](schemas/w-status.json)             |
| `WProgress`         | WinDesign   | 进度条，展示任务或加载进度          | [schemas/w-progress.json](schemas/w-progress.json)           |
| `WTitle`            | WinDesign   | 标题组件，用于页面区块标题          | [schemas/w-title.json](schemas/w-title.json)              |
| `WForm`             | WinDesign   | 表单容器，用于数据收集              | [schemas/w-form.json](schemas/w-form.json)               |
| `WFormItem`         | WinDesign   | 表单项，配合 WForm 使用             | [schemas/w-form.json](schemas/w-form.json)               |
| `WInput`            | WinDesign   | 输入框组件，支持双向绑定            | [schemas/w-input.json](schemas/w-input.json)              |
| `WAutocomplete`     | WinDesign   | 自动补全输入框，输入时匹配建议列表  | [schemas/w-autocomplete.json](schemas/w-autocomplete.json)       |
| `WMention`          | WinDesign   | 提及输入框，@ 触发人员/对象提及     | [schemas/w-mention.json](schemas/w-mention.json)            |
| `WInputTag`         | WinDesign   | 标签输入框，输入回车生成多值标签    | [schemas/w-input-tag.json](schemas/w-input-tag.json)           |
| `WInputNumber`      | WinDesign   | 数字输入框，支持步进与精度控制      | [schemas/w-input-number.json](schemas/w-input-number.json)        |
| `WSelect`           | WinDesign   | 下拉选择组件，支持单选多选搜索      | [schemas/w-select.json](schemas/w-select.json)             |
| `WSelectV2`         | WinDesign   | 虚拟化下拉选择，适合大数据量选项      | [schemas/w-select-v2.json](schemas/w-select-v2.json)           |
| `WTableSelect`      | WinDesign   | 下拉表格选择，展示多列选项信息        | [schemas/w-table-select.json](schemas/w-table-select.json)        |
| `WTransfer`         | WinDesign   | 穿梭框，左右栏移动多选数据            | [schemas/w-transfer.json](schemas/w-transfer.json)           |
| `WSwitch`           | WinDesign   | 开关，用于两种状态切换                | [schemas/w-switch.json](schemas/w-switch.json)             |
| `WRadioGroup`       | WinDesign   | 数据驱动单选框组，通过 dataSource 渲染 | [schemas/w-radio-group.json](schemas/w-radio-group.json)        |
| `WCheckboxGroup`    | WinDesign   | 数据驱动复选框组，通过 dataSource 渲染 | [schemas/w-checkbox-group.json](schemas/w-checkbox-group.json)     |
| `WSegmented`        | WinDesign   | 分段控制器，多选项互斥切换            | [schemas/w-segmented.json](schemas/w-segmented.json)          |
| `WTreeSelect`       | WinDesign   | 树形选择，适用于层级数据选取          | [schemas/w-tree-select.json](schemas/w-tree-select.json)         |
| `WTree`             | WinDesign   | 树形控件，展示与操作层级数据          | [schemas/w-tree.json](schemas/w-tree.json)               |
| `WTreeV2`           | WinDesign   | 虚拟化树形控件，适合大规模层级数据    | [schemas/w-tree-v2.json](schemas/w-tree-v2.json)             |
| `WCascader`         | WinDesign   | 级联选择器，支持多级数据选择        | [schemas/w-cascader.json](schemas/w-cascader.json)           |
| `WDatePicker`       | WinDesign   | 日期选择器，支持日期/范围选择       | [schemas/w-date-picker.json](schemas/w-date-picker.json)         |
| `WTimePicker`       | WinDesign   | 时间选择器，支持时刻/范围选择       | [schemas/w-time-picker.json](schemas/w-time-picker.json)         |
| `WTimeSelect`       | WinDesign   | 固定时间点选择，适合预约时段        | [schemas/w-time-select.json](schemas/w-time-select.json)         |
| `WCollapse`         | WinDesign   | 折叠面板，用于内容分组              | [schemas/w-collapse.json](schemas/w-collapse.json)           |
| `WCollapseItem`     | WinDesign   | 折叠项，配合 WCollapse 使用         | [schemas/w-collapse.json](schemas/w-collapse.json)           |
| `WSplitter`         | WinDesign   | 分隔面板，可拖拽调整区域大小        | [schemas/w-splitter.json](schemas/w-splitter.json)           |
| `WSplitterPanel`    | WinDesign   | 分隔面板项，配合 WSplitter 使用     | [schemas/w-splitter.json](schemas/w-splitter.json)           |
| `WTimeline`         | WinDesign   | 时间线，用于展示时间流信息          | [schemas/w-timeline.json](schemas/w-timeline.json)           |
| `WTimelineItem`     | WinDesign   | 时间线节点，配合 WTimeline 使用     | [schemas/w-timeline.json](schemas/w-timeline.json)           |
| `WDescriptions`     | WinDesign   | 描述列表，用于键值对展示            | [schemas/w-descriptions.json](schemas/w-descriptions.json)       |
| `WDescriptionsItem` | WinDesign   | 描述列表项，配合 WDescriptions 使用 | [schemas/w-descriptions.json](schemas/w-descriptions.json)       |
| `WList`             | WinDesign   | 数据驱动列表，通过模板自动循环渲染  | [schemas/w-list.json](schemas/w-list.json)               |
| `WIcon`             | WinDesign   | 图标组件，支持颜色/尺寸/名称数据绑定 | [schemas/w-icon.json](schemas/w-icon.json)              |
| `WTable`            | WinDesign   | 表格组件，用于数据列表展示          | [schemas/w-table.json](schemas/w-table.json)              |
| `WTableV2`          | WinDesign   | 虚拟化表格，适合大数据量列表        | [schemas/w-table-v2.json](schemas/w-table-v2.json)            |
| `WEmpty`            | WinDesign   | 空状态，用于无数据占位展示          | [schemas/w-empty.json](schemas/w-empty.json)              |
| `WTableColumn`      | WinDesign   | 表格列，配合 WTable 使用            | [schemas/w-table.json](schemas/w-table.json)              |
| `WiCheckboxGroup`   | WinDesignAI | 数据驱动复选框组，通过 dataSource 自动渲染 | [schemas/wi-checkbox-group.json](schemas/wi-checkbox-group.json) |
| `WiRadioGroup`      | WinDesignAI | 数据驱动单选框组，通过 dataSource 自动渲染 | [schemas/wi-radio-group.json](schemas/wi-radio-group.json)    |
| `WiTag`             | WinDesignAI | 标签组件，用于标记和分类            | [schemas/wi-tag.json](schemas/wi-tag.json)               |
| `WiListTableSelect` | WinDesignAI | 列表选择器，用于表格数据选择        | [schemas/wi-list-table-select.json](schemas/wi-list-table-select.json) |

---

## 组件事件类型

支持 `action` 属性的组件在触发事件时会携带 `type` 字段：

| 组件                | 触发时机  | 默认 type 值 |
| ------------------- | --------- | ------------ |
| `WButton`           | 点击按钮  | `click`      |
| `WLink`             | 点击链接  | `click`      |
| `WInput`            | 输入内容  | `input`      |
| `WAutocomplete`     | 输入内容  | `input`      |
| `WAutocomplete`     | 选中建议  | `change`     |
| `WMention`          | 输入内容  | `input`      |
| `WMention`          | 选中提及  | `select`     |
| `WInputTag`         | 标签变化  | `change`     |
| `WInputNumber`      | 数值变化  | `change`     |
| `WSelect`           | 选择变化  | `change`     |
| `WSelectV2`         | 选择变化  | `change`     |
| `WTableSelect`      | 选择变化  | `change`     |
| `WTransfer`         | 选项移动  | `change`     |
| `WSwitch`           | 状态变化  | `change`     |
| `WRadioGroup`       | 选择变化  | `change`     |
| `WCheckboxGroup`    | 勾选变化  | `change`     |
| `WSegmented`        | 切换变化  | `change`     |
| `WTreeSelect`       | 选择变化  | `change`     |
| `WTree`             | 节点交互  | `node-click` / `check` / `current-change` |
| `WTreeV2`           | 节点交互  | `node-click` / `check` / `current-change` |
| `WCascader`         | 选择变化  | `change`     |
| `WDatePicker`       | 选择变化  | `change`     |
| `WTimePicker`       | 选择变化  | `change`     |
| `WTimeSelect`       | 选择变化  | `change`     |
| `WiCheckboxGroup`   | 勾选变化  | `change`     |
| `WiRadioGroup`      | 选择变化  | `change`     |
| `WiListTableSelect` | 选择变化  | `change`     |
| `WiListTableSelect` | 添加项    | `add`        |
| `WiListTableSelect` | 删除项    | `remove`     |
| `WSplitter`         | 拖拽结束  | `resize-end` |
| `WSplitter`         | 面板折叠  | `collapse`   |

> 详细事件监听说明请参考 [vue-setup/event-listener.md](../vue-setup/event-listener.md)。

---

## A2UI 标准属性

所有 WinDesign 组件的属性完全继承原组件库，新增以下 A2UI 标准属性：

| 属性名      | 类型       | 说明                 |
| ----------- | ---------- | -------------------- |
| `id`        | `string`   | 组件唯一标识（必填） |
| `component` | `string`   | 组件类型（必填）     |
| `children`  | `string[]` | 子组件 ID 列表       |
| `child`     | `string`   | 单个子组件 ID        |
| `action`    | `object`   | A2UI v0.9 事件定义   |

### action 结构

```typescript
interface Action {
  event: {
    name: string; // 事件名称
    type?: string; // 事件类型（可选，组件会自动补充默认值）
    context?: ActionContextItem[]; // 上下文数据
  };
}
```

示例：

```json
{
  "action": {
    "event": {
      "name": "submitForm",
      "type": "click",
      "context": [{ "key": "formId", "value": { "literalString": "form_001" } }]
    }
  }
}
```

---

## path 数据绑定速查

A2UI 通过 **DataBindingValue** 将组件属性与 `dataModel` 关联。常见写法：

| 写法 | 示例 | 适用场景 |
| --- | --- | --- |
| path 引用 | `{ "path": "/quantity" }` | 双向绑定（`modelValue`）或动态读取属性 |
| 字符串字面量 | `{ "literalString": "09:30" }` | 初始文本值 |
| 数字字面量 | `{ "literalNumber": 10 }` | 初始数值 |
| 数组字面量 | `{ "literalArray": ["a", "b"] }` | 初始数组（范围选择、级联路径等） |
| 对象字面量 | `{ "literalObject": { "multiple": true } }` | 初始对象（如级联 `props` 配置） |
| dataSource 路径 | `"dataSource": "/options"` | 字符串路径，加载选项/列表/表格数据 |
| 作用域路径 | `{ "path": "@row.name" }` | 列表/表格/单选模板内引用当前行 |

> 完整协议说明见 [protocol/json-format.md](../protocol/json-format.md#数据绑定格式)。

### 各组件 path 支持一览

| 组件 | 支持 path 的属性 | 文档 |
| --- | --- | --- |
| **表单输入** | | |
| `WInput` | `modelValue` | [WInput](schemas/w-input.json) |
| `WAutocomplete` | `modelValue`; `dataSource` | [WAutocomplete](schemas/w-autocomplete.json) |
| `WMention` | `modelValue`; `dataSource` | [WMention](schemas/w-mention.json) |
| `WInputTag` | `modelValue` | [WInputTag](schemas/w-input-tag.json) |
| `WInputNumber` | `modelValue`, `min`, `max`, `step`, `precision` | [WInputNumber](schemas/w-input-number.json) |
| `WSelect` | `modelValue`; `dataSource` | [WSelect](schemas/w-select.json) |
| `WSelectV2` | `modelValue`, `height`, `itemHeight`; `dataSource` | [WSelectV2](schemas/w-select-v2.json) |
| `WTableSelect` | `modelValue`, `props`, `tableWidth`, `tableMaxHeight`; `dataSource`, `columnsSource` | [WTableSelect](schemas/w-table-select.json) |
| `WTransfer` | `modelValue`, `props`; `dataSource` | [WTransfer](schemas/w-transfer.json) |
| `WSwitch` | `modelValue`, `activeValue`, `inactiveValue`, `activeText`, `inactiveText` | [WSwitch](schemas/w-switch.json) |
| `WRadioGroup` | `modelValue`; `dataSource`; 模板 `@row.*` | [WRadioGroup](schemas/w-radio-group.json) |
| `WCheckboxGroup` | `modelValue`; `dataSource`; 模板 `@row.*` | [WCheckboxGroup](schemas/w-checkbox-group.json) |
| `WSegmented` | `modelValue`, `props`; `dataSource` | [WSegmented](schemas/w-segmented.json) |
| `WTreeSelect` | `modelValue`, `props`; `dataSource` | [WTreeSelect](schemas/w-tree-select.json) |
| `WTree` | `dataSource`, `props`, `currentNodeKey`, `checkedKeys`, `emptyText` | [WTree](schemas/w-tree.json) |
| `WTreeV2` | `dataSource`, `props`, `currentNodeKey`, `checkedKeys`, `expandedKeys`, `height`, `itemSize`, `emptyText` | [WTreeV2](schemas/w-tree-v2.json) |
| `WCascader` | `modelValue`, `props`, `separator`; `dataSource` | [WCascader](schemas/w-cascader.json) |
| `WDatePicker` | `modelValue`, `type`, `format`, `valueFormat` | [WDatePicker](schemas/w-date-picker.json) |
| `WTimePicker` | `modelValue`, `format`, `valueFormat` | [WTimePicker](schemas/w-time-picker.json) |
| `WTimeSelect` | `modelValue`, `format`, `start`, `end`, `step`, `minTime`, `maxTime` | [WTimeSelect](schemas/w-time-select.json) |
| **选择与展示** | | |
| `WiRadioGroup` | `modelValue`; `dataSource`; 模板 `@row.*` | [WiRadioGroup](schemas/wi-radio-group.json) |
| `WiCheckboxGroup` | `modelValue`; `dataSource`; 模板 `@row.*` | [WiCheckboxGroup](schemas/wi-checkbox-group.json) |
| `WiListTableSelect` | `modelValue`; `dataSource` | [WiListTableSelect](schemas/wi-list-table-select.json) |
| `WCollapse` | `modelValue` | [WCollapse](schemas/w-collapse.json) |
| `WCollapseItem` | `title`, `name` | [WCollapse](schemas/w-collapse.json) |
| `WSplitterPanel` | `size`, `min`, `max`, `title` | [WSplitter](schemas/w-splitter.json) |
| `WTimelineItem` | `timestamp`, `type`, `color` | [WTimeline](schemas/w-timeline.json) |
| **文本与图标** | | |
| `Text` | `text` | [Text](schemas/text.json) |
| `WText` | `text`, `type` | [WText](schemas/w-text.json) |
| `WTag` / `WiTag` | `type` | [WTag](schemas/w-tag.json) / [WiTag](schemas/wi-tag.json) |
| `WStatus` | `type` | [WStatus](schemas/w-status.json) |
| `WProgress` | `percentage`, `type`, `status`, `strokeWidth`, `width`, `title` | [WProgress](schemas/w-progress.json) |
| `WLink` | `href`, `type` | [WLink](schemas/w-link.json) |
| `WEmpty` | `description`, `message` | [WEmpty](schemas/w-empty.json) |
| `WIcon` | `name`, `color`, `size` | [WIcon](schemas/w-icon.json) |
| **数据驱动** | | |
| `WList` | `dataSource`; 模板 `@row.*`, `@.$index` | [WList](schemas/w-list.json) |
| `WTable` | `dataSource`; 单元格 `@row.*` | [WTable](schemas/w-table.json) |
| `WTableV2` | `dataSource`, `columnsSource`, `width`, `height`, `maxHeight`, `rowHeight` | [WTableV2](schemas/w-table-v2.json) |
| **事件** | | |
| 带 `action` 的组件 | `action.event.context[].value` | 各组件文档 / [WButton](schemas/w-button.json) |
| 带 API 的 action | `action.event.api.constParams[].value` | [protocol/json-format.md](../protocol/json-format.md) |

### 不支持 path 的组件

以下组件属性均为静态配置，动态变更请使用 `updateDataModel` 或 `updateProp`：

`WRow`、`WCol`、`WSpace`、`WDivider`、`WTimeline`、`WCard`、`WForm`、`WFormItem`、`WTitle`、`WDescriptions`、`WDescriptionsItem`、`WSplitter`

### 作用域路径（@row）

在 `WList`、`WTable`、`WRadioGroup`、`WCheckboxGroup`、`WiRadioGroup`、`WiCheckboxGroup` 的数据驱动模板中，子组件可用作用域路径访问**当前行/当前选项**数据：

| 写法 | 含义 | 示例 |
| --- | --- | --- |
| `@row.xxx` | 当前行字段 | `@row.label` |
| `@row.a.b` | 嵌套字段 | `@row.user.name` |
| `@.$index` | 当前索引 | `@.$index` |
| `scope.row.xxx` | 同上（完整写法） | `scope.row.name` |

```json
{
  "id": "item-text",
  "component": "Text",
  "text": { "path": "@row.name" },
  "variant": "body"
}
```

---

## 使用方式

### JSON 消息驱动

通过 A2UI v0.9 协议消息驱动组件渲染：

```json
{
  "version": "v0.9",
  "updateComponents": {
    "surfaceId": "main",
    "components": [
      {
        "id": "row_001",
        "component": "WRow",
        "gutter": 20,
        "justify": "center",
        "children": ["col_001", "col_002"]
      },
      {
        "id": "col_001",
        "component": "WCol",
        "span": 6,
        "children": ["button_001"]
      },
      {
        "id": "button_001",
        "component": "WButton",
        "type": "primary",
        "child": "button_text_001",
        "action": {
          "event": {
            "name": "onClick",
            "type": "click"
          }
        }
      },
      {
        "id": "button_text_001",
        "component": "Text",
        "text": "点击按钮",
        "variant": "body"
      }
    ]
  }
}
```

### Vue 组件导入

直接作为 Vue 组件使用：

```vue
<script setup>
import { A2UIText } from 'win-design-a2ui-vue';
</script>

<template>
  <A2UIText text="Hello" variant="h1" />
</template>
```
