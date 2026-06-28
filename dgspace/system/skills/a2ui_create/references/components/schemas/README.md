# A2UI 协议规范 (v0.9)

本目录包含 A2UI v0.9 协议的所有组件 JSON Schema 定义文件，用于描述 AI Agent 与前端渲染器之间的 UI 结构化消息格式。

## 协议文件列表

### 基础组件

| 文件名      | 组件名 | 说明                           |
| ----------- | ------ | ------------------------------ |
| `text.json` | Text   | 文本组件，用于显示基础文本内容 |

### WinDesignNext 组件

| 文件名                     | 组件名            | 说明                                 |
| -------------------------- | ----------------- | ------------------------------------ |
| `w-button.json`            | WButton           | 按钮组件，用于触发提交/重置等动作    |
| `w-link.json`              | WLink             | 链接组件，用于跳转或触发点击事件     |
| `w-radio-group.json`       | WRadioGroup       | 单选框组，数据驱动模式，通过 dataSource 自动渲染 |
| `w-checkbox-group.json`    | WCheckboxGroup    | 复选框组，数据驱动模式，通过 dataSource 自动渲染 |
| `w-card.json`              | WCard             | 卡片组件，用于内容容器展示           |
| `w-col.json`               | WCol              | 列布局组件，配合 WRow 使用           |
| `w-row.json`               | WRow              | 行布局组件，用于栅格布局             |
| `w-collapse.json`          | WCollapse         | 折叠面板组件，用于展示可折叠内容     |
| `w-collapse-item.json`     | WCollapseItem     | 折叠项组件，WCollapse 子组件         |
| `w-splitter.json`          | WSplitter         | 分隔面板组件，可拖拽调整区域大小     |
| `w-splitter-panel.json`    | WSplitterPanel    | 分隔面板项，WSplitter 子组件         |
| `w-timeline.json`          | WTimeline         | 时间线组件，用于展示时间流信息       |
| `w-timeline-item.json`     | WTimelineItem     | 时间线节点，WTimeline 子组件         |
| `w-descriptions.json`      | WDescriptions     | 描述列表组件，用于展示键值对信息     |
| `w-descriptions-item.json` | WDescriptionsItem | 描述列表项组件，WDescriptions 子组件 |
| `w-form.json`              | WForm             | 表单组件，用于表单容器               |
| `w-form-item.json`         | WFormItem         | 表单项组件，WForm 子组件             |
| `w-icon.json`              | WIcon             | 图标组件，用于显示图标               |
| `w-input.json`             | WInput            | 输入框组件，用于文本输入             |
| `w-autocomplete.json`      | WAutocomplete     | 自动补全输入框，输入时匹配建议列表   |
| `w-mention.json`           | WMention          | 提及输入框，@ 触发人员/对象提及      |
| `w-input-tag.json`         | WInputTag         | 标签输入框，输入回车生成多值标签     |
| `w-input-number.json`      | WInputNumber      | 数字输入框，用于数值输入与步进控制   |
| `w-select.json`              | WSelect           | 下拉选择组件，用于单选/多选/搜索     |
| `w-select-v2.json`           | WSelectV2         | 虚拟化下拉选择，适合大数据量选项     |
| `w-table-select.json`        | WTableSelect      | 下拉表格选择，展示多列选项信息       |
| `w-transfer.json`            | WTransfer         | 穿梭框，左右栏移动多选数据           |
| `w-switch.json`              | WSwitch           | 开关组件，用于两种状态切换           |
| `w-segmented.json`           | WSegmented        | 分段控制器，多选项互斥切换           |
| `w-tree-select.json`         | WTreeSelect       | 树形选择组件，适用于层级数据选取     |
| `w-tree.json`                | WTree             | 树形控件，展示与操作层级数据         |
| `w-tree-v2.json`             | WTreeV2           | 虚拟化树形控件，适合大规模层级数据   |
| `w-cascader.json`            | WCascader         | 级联选择器，用于多级数据选择         |
| `w-date-picker.json`       | WDatePicker       | 日期选择器，用于日期/日期时间/范围选择 |
| `w-time-picker.json`       | WTimePicker       | 时间选择器，用于时刻/时刻范围选择    |
| `w-time-select.json`       | WTimeSelect       | 时间选择，从固定时间点列表中选择     |
| `w-list.json`              | WList             | 数据驱动列表组件，通过模板自动循环渲染 |
| `w-space.json`             | WSpace            | 间距组件，用于组件间距布局           |
| `w-divider.json`           | WDivider          | 分割线组件，用于内容区域分隔         |
| `w-table.json`             | WTable            | 表格组件，用于数据表格展示           |
| `w-table-v2.json`          | WTableV2          | 虚拟化表格，适合大数据量列表         |
| `w-empty.json`             | WEmpty            | 空状态组件，用于无数据占位展示       |
| `w-table-column.json`      | WTableColumn      | 表格列组件，WTable 子组件            |
| `w-tag.json`               | WTag              | 标签组件，用于标记和分类             |
| `w-status.json`            | WStatus           | 状态组件，带圆点标识的状态文字展示   |
| `w-progress.json`          | WProgress         | 进度条组件，展示任务或加载进度       |
| `w-text.json`              | WText             | 文本组件，用于带样式的文本展示       |
| `w-title.json`             | WTitle            | 标题组件，用于页面或区块标题展示     |

### WinDesignAI 组件

| 文件名                   | 组件名          | 说明                                                  |
| ------------------------ | --------------- | ----------------------------------------------------- |
| `wi-radio-group.json`         | WiRadioGroup         | 单选框组组件，数据驱动模式，通过 dataSource 自动渲染 |
| `wi-checkbox-group.json`      | WiCheckboxGroup      | 复选框组组件，数据驱动模式，通过 dataSource 自动渲染 |
| `wi-tag.json`                 | WiTag                | 标签组件，用于标记和分类                             |
| `wi-list-table-select.json`   | WiListTableSelect    | 列表选择器组件，用于表格数据选择                     |

## 文件格式说明

每个协议文件遵循 JSON Schema Draft-07 规范，包含以下标准字段：

```json
{
  "$schema": "http://json-schema.org/draft-07/schema#",
  "title": "组件名称",
  "description": "组件描述--详细说明组件用途。",
  "type": "object",
  "properties": {
    "id": {
      "type": "string",
      "description": "标识--组件唯一标识。"
    },
    "component": {
      "type": "string",
      "enum": ["组件名"],
      "description": "类型--固定为组件名。"
    }
    // ... 其他属性
  },
  "required": ["id", "component"]
}
```

### 属性描述规范

所有属性描述遵循统一格式：`"前缀--详细描述。"`

- 前缀：不超过 6 个汉字的简洁标识
- 分隔符：固定使用 `--`
- 详细描述：清晰说明属性用途，以句号结尾

### 必填字段

每个组件必须包含：

- `id`：组件唯一标识符
- `component`：组件类型名称

## 数据绑定格式

A2UI v0.9 使用统一的数据绑定格式，支持以下字段：

```json
{
  "literalString": "字符串字面量",
  "literalNumber": 123,
  "literalBoolean": true,
  "path": "/data/path"
}
```

用于 `modelValue`、`text` 等需要动态数据的属性。

## 事件定义格式

组件通过 `action.event` 属性定义用户交互事件。`action` 支持三种行为：**调用后端 API**（`api`）、**本地操作**（`actions`）、**仅派发事件**（不配 `api` 和 `actions`），三者可以同时配置。

### action.event 完整结构

```json
{
  "action": {
    "event": {
      "name": "submitOrder",
      "type": "click",
      "desc": "提交订单",
      "api": {
        "url": "/api/order/submit",
        "method": "POST",
        "headers": { "Authorization": "Bearer xxx" },
        "constParams": [
          { "name": "orderType", "value": "urgent" }
        ]
      },
      "actions": [
        { "type": "updateData", "path": "/submitting", "value": true }
      ],
      "context": [
        { "key": "userName", "value": { "path": "/userName" } },
        { "key": "orderId", "value": { "literalString": "ORD-001" } }
      ]
    }
  }
}
```

### action.event 字段说明

| 字段       | 类型     | 必填 | 说明                                                                                 |
| ---------- | -------- | :--: | ------------------------------------------------------------------------------------ |
| `name`     | `string` |  是  | 事件名称，用于回调中识别（`callback` 的 `actionInfo.actionName`）                    |
| `type`     | `string` |  否  | 事件类型：`click`（按钮）、`change`（选择/勾选）、`input`（输入）、`submit` 等       |
| `desc`     | `string` |  否  | 动作描述，用于回调中识别（`callback` 的 `actionInfo.actionDesc`），默认 `'事件触发'` |
| `api`      | `object` |  否  | 后端 API 配置，配置后触发时自动调用后端接口，详见下方                                |
| `actions`  | `array`  |  否  | 本地操作规则数组，触发时直接在前端执行（不调 API），详见下方                         |
| `context`  | `array`  |  否  | 上下文参数数组，用于传递额外的键值对信息                                             |

### api — 后端 API 调用配置

配置后，事件触发时渲染器会自动向后端发送请求。请求参数自动包含 `sessionCtx`（会话上下文）和 `formParams`（表单中绑定了 `path` 的组件值），无需手动添加。

```json
{
  "api": {
    "url": "/api/order/submit",
    "method": "POST",
    "headers": { "Authorization": "Bearer xxx" },
    "constParams": [
      { "name": "orderType", "value": "urgent" },
      { "name": "patientId", "value": { "path": "/selectedPatientId" } }
    ]
  }
}
```

| 字段          | 类型                     | 必填 | 默认值                                | 说明                                                                                       |
| ------------- | ------------------------ | :--: | ------------------------------------- | ------------------------------------------------------------------------------------------ |
| `url`         | `string`                 |  是  | —                                     | 后端接口地址                                                                               |
| `method`      | `string`                 |  否  | `'POST'`                              | 请求方法，支持 `POST`、`GET`、`PUT`、`DELETE`、`PATCH`、`HEAD` 等                         |
| `headers`     | `object`                 |  否  | `{ "Content-Type": "application/json" }` | 自定义请求头，会与默认值 **合并**（同名键覆盖默认值）                                  |
| `constParams` | `Array<{ name, value }>` |  否  | `[]`                                  | 固定参数，每次请求都会携带。`value` 可以是字面量，也可以是 `{ "path": "/xxx" }` 数据绑定 |

**请求行为说明：**

- **POST / PUT / DELETE / PATCH**：参数以 JSON 格式放在请求 `body` 中，默认带 `Content-Type: application/json` 请求头
- **GET / HEAD**：参数自动拼到 URL 的 query string 中（因为浏览器不允许 GET/HEAD 携带 body），且默认不设置 `Content-Type`

**实际发出的请求体示例（POST 时）：**

```json
{
  "sessionCtx": { "userId": "user_001", "role": "admin" },
  "formParams": { "userName": "张三", "phone": "13800138000" },
  "constParams": { "orderType": "urgent", "patientId": "P001" }
}
```

### actions — 本地操作规则

本地操作规则在触发时直接在前端执行，不需要调用后端 API。支持三种操作类型：

```json
{
  "actions": [
    { "type": "updateData", "path": "/dialogVisible", "value": true },
    { "type": "updateProp", "componentId": "input_name", "prop": "disabled", "value": true },
    { "type": "updatePangoEditor", "value": "reset", "componentId": "editor_1" }
  ]
}
```

| 字段          | 类型   | 必填 | 说明                                                     |
| ------------- | ------ | :--: | -------------------------------------------------------- |
| `type`        | `string` |  是  | `updateData` / `updateProp` / `updatePangoEditor`        |
| `surfaceId`   | `string` |  否  | 目标 Surface ID，默认为触发事件所在的 surface            |
| `componentId` | `string` | 否*  | 目标组件 ID（`updateProp` 时必填，`updatePangoEditor` 时可选） |
| `path`        | `string` | 否*  | 数据模型路径（`updateData` 时必填），如 `/formData/name` |
| `prop`        | `string` | 否*  | 属性名（`updateProp` 时必填），如 `disabled`、`visible`  |
| `value`       | `any`    |  是  | 设置的值（`updatePangoEditor` 时传 `'reset'` 重置编辑器）|

> **执行顺序**：当 `api` 和 `actions` 同时配置时，先同步执行 `actions`（立即生效），再异步调用 `api`。

### context — 上下文参数

```json
{
  "context": [
    { "key": "userName", "value": { "path": "/formData/name" } },
    { "key": "source", "value": { "literalString": "web" } }
  ]
}
```

| 字段    | 类型   | 必填 | 说明                                          |
| ------- | ------ | :--: | --------------------------------------------- |
| `key`   | `string` |  是  | 参数键名                                      |
| `value` | `object` |  是  | 参数值，支持数据绑定格式（`path` 或字面量）   |

## 使用示例

### 基础文本组件

```json
{
  "id": "text_001",
  "component": "Text",
  "text": "Hello World",
  "variant": "body"
}
```

### 按钮组件（带 API 调用和本地操作）

```json
{
  "id": "btn_submit",
  "component": "WButton",
  "type": "primary",
  "size": "default",
  "action": {
    "event": {
      "name": "handleSubmit",
      "desc": "提交表单",
      "api": {
        "url": "/api/form/submit",
        "method": "POST",
        "constParams": [
          { "name": "source", "value": "web" }
        ]
      },
      "actions": [
        { "type": "updateData", "path": "/submitting", "value": true }
      ]
    }
  },
  "child": "btn_text"
}
```

### 列表组件

```json
{
  "id": "list_001",
  "component": "WList",
  "header": "患者列表",
  "split": true,
  "border": true,
  "dataSource": "/patients",
  "child": "patient-template"
}
```

## loadEventHandler 配置

`loadEventHandler` 用于页面渲染完成后**自动**从后端加载初始数据。它配置在 `processMessages2` 的 json 参数中（与 `surfaceId`、`components`、`data` 同级），不是某个组件的属性。

### 配置位置

```json
{
  "surfaceId": "main",
  "components": [ ... ],
  "data": { ... },
  "loadEventHandler": {
    "url": "/api/patient/list",
    "method": "POST",
    "headers": { "Authorization": "Bearer xxx" },
    "desc": "加载患者列表",
    "constParams": [
      { "name": "departmentId", "value": "1001" }
    ]
  }
}
```

### 字段说明

| 字段          | 类型                     | 必填 | 默认值                                | 说明                                                                                       |
| ------------- | ------------------------ | :--: | ------------------------------------- | ------------------------------------------------------------------------------------------ |
| `url`         | `string`                 |  是  | —                                     | 后端接口地址                                                                               |
| `method`      | `string`                 |  否  | `'POST'`                              | 请求方法，支持 `POST`、`GET`、`PUT`、`DELETE`、`PATCH`、`HEAD` 等                         |
| `headers`     | `object`                 |  否  | `{ "Content-Type": "application/json" }` | 自定义请求头，会与默认值 **合并**（同名键覆盖默认值）                                  |
| `desc`        | `string`                 |  否  | `'初始数据加载'`                       | 动作描述，用于回调中识别（`callback` 的 `actionInfo.actionDesc`）                        |
| `constParams` | `Array<{ name, value }>` |  否  | `[]`                                  | 固定参数，每次请求都会携带                                                                 |

**请求行为说明：**

- **POST / PUT / DELETE / PATCH**：参数以 JSON 格式放在请求 `body` 中，默认带 `Content-Type: application/json` 请求头
- **GET / HEAD**：参数自动拼到 URL 的 query string 中（因为浏览器不允许 GET/HEAD 携带 body），且默认不设置 `Content-Type`

**实际发出的请求体示例（POST 时）：**

```json
{
  "sessionCtx": { "userId": "user_001", "role": "admin" },
  "businessParams": { "orderId": "ORD-001" },
  "constParams": { "departmentId": "1001" }
}
```

> **与 action.event.api 的区别**：`loadEventHandler` 自动携带 `sessionCtx` + `businessParams`；`action.event.api` 自动携带 `sessionCtx` + `formParams`（表单绑定了 `path` 的组件值）。

---

## 相关链接

- [A2UI 协议官方文档](https://google.github.io/A2UI/)
- [WinDesignNext 组件库](http://wued.winning-health.com.cn:8088/win-design-next/)
- [WinDesignAI 组件库](http://wued.winning-health.com.cn:8088/win-design-ai/)
