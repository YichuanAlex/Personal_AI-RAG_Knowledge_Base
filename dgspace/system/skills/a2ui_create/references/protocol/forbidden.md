# 禁用清单

## 绝对禁止（JSON 任务）

- 在 **A2UI JSON 任务** 中输出 Vue 模板替代协议消息
- 组件 **内联嵌套**（必须扁平 `id` + `children`/`child` 引用）
- 用 **标准消息格式**（`version`/`createSurface`/`updateComponents` 包裹）落盘——a2ui_create 落盘用**简化格式**（`{surfaceId, catalogMeta, components}` 直接顶层，**不要 `version` 字段**）
- 无 `id: "root"` 根组件
- **使用渲染器未实现的组件**（见下方"渲染器实际支持组件"，catalog.md 列的 54 个里只有一部分被渲染器实现，用未实现的组件会渲染空白）
- **臆造 schema 未声明的属性**（须对照 [components/schemas/](../components/schemas/)）

## 渲染器实际支持组件（硬白名单，只用这些）

> 渲染器 `win-design-a2ui-vue` 实际只实现了下列组件。`catalog.md` 列的 54 个里有很多（如 `WDatePicker`/`WTimePicker`/`WSwitch`/`WTimeSelect`/`WTimeline` 等）**渲染器尚未实现**，用了会渲染空白。生成 JSON 时**只能用下表组件**。

| 类别 | 支持的 component 名 |
| --- | --- |
| 基础文本 | `Text`、`WText`、`WTitle` |
| 布局容器 | `WSpace`、`WCard`、`WRow`、`WCol`、`WForm`、`WFormItem` |
| 表单输入 | `WInput`、`WSelect`、`WButton` |
| 数据展示 | `WTable`、`WTableColumn`、`WList`、`WTag`、`WDescriptions`、`WDescriptionsItem`、`WIcon` |
| 折叠 | `WCollapse`、`WCollapseItem` |
| 国际版（i 前缀） | `WiCheckboxGroup`、`WiRadioGroup`、`WiListTableSelect`、`WiTag` |

**未实现（禁止使用，用了渲染空白）**：`WDatePicker`、`WTimePicker`、`WTimeSelect`、`WSwitch`、`WTimeline`、`WTimelineItem`、`WCheckbox`、`WCheckboxGroup`、`WRadio`、`WRadioGroup`、`WInputNumber`、`WInputTag`、`WUpload`、`WSlider`、`WRate`、`WColorPicker`、`WTransfer`、`WCascader`、`WMentions`、`WTree`、`WTreeV2`、`WPagination`、`WEmpty`、`WResult`、`WSkeleton`、`WAnchor`、`WSteps`、`WDialog`、`WDrawer`、`WPopconfirm`、`WImage`、`WAvatar`、`WCarousel`、`WInfinite`、`WProgress`、`WStatistic`、`WCountdown`、`WDivider`、`WSplitter`、`WPangoEditor` 等。

> 日期/时间选择、开关、数字输入等需求，目前需用 `WInput`（手输）或 `WSelect`（选项）替代，等渲染器实现对应组件后再用。

## WSelect 选项配置（写错下拉空）

`WSelect` 的选项有两种提供方式，**必须二选一且数据要到位**，否则下拉"无数据"：

| 方式 | 写法 | 适用 | 要求 |
| --- | --- | --- | --- |
| **静态选项（推荐固定选项）** | 组件内 `options` 数组 | 婚姻/性别/民族/是否等固定枚举 | 每项 `{ "value": ..., "label": "显示文本" }` |
| **动态数据源** | 组件 `dataSource: "/xxx"` + 顶层 `data` 字段提供该路径数组 | 选项需后端加载或共享 | 顶层 `data` 必须含对应路径的数组，**否则下拉空** |

### 静态选项示例（推荐）

```json
{
  "id": "selMarriage",
  "component": "WSelect",
  "modelValue": { "path": "/formData/marriage" },
  "placeholder": "请选择婚姻状况",
  "options": [
    { "value": "single", "label": "未婚" },
    { "value": "married", "label": "已婚" },
    { "value": "divorced", "label": "离异" }
  ]
}
```

> ⚠️ `options` 每项的 `value` 直接用**字符串/数字**（如 `"single"`），**不要**用 `{ "literalString": "single" }` 对象包裹，否则渲染器读不到值，下拉空。

### 动态数据源示例（必须在顶层 data 提供数据）

```json
{
  "surfaceId": "demo",
  "catalogMeta": { "mode": "blocking" },
  "data": {
    "options": {
      "marriageOptions": [
        { "value": "single", "label": "未婚" },
        { "value": "married", "label": "已婚" }
      ]
    }
  },
  "components": [
    { "id": "root", "component": "WSpace", "children": ["sel1"] },
    {
      "id": "sel1",
      "component": "WSelect",
      "modelValue": { "path": "/formData/marriage" },
      "dataSource": "/options/marriageOptions"
    }
  ]
}
```

> ⚠️ 用 `dataSource` 却不在顶层 `data` 提供对应路径数据、也不配 `loadEventHandler` 后端加载 → 下拉必然空。固定选项一律用 `options` 静态数组，最简单可靠。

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
