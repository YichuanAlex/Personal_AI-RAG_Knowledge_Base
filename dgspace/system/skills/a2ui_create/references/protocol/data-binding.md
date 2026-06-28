# Data Binding

> ⚠️ 用 `dataSource`/`path` 引用数据模型前，必须先初始化数据模型，否则引用路径为空（下拉"无数据"、表格空）。初始化方式见下方「数据模型初始化」。

A2UI uses a unified data binding format supporting literal values and path references.

## 数据模型初始化（重要，否则 dataSource 引用全空）

组件用 `dataSource`/`path` 引用数据模型路径（如 `/options/genderOptions`、`/userList`），但数据模型不会凭空有数据。**必须通过下列方式之一初始化**：

### 方式 1：顶层 `data` 字段静态初始化（简化格式落盘推荐）

简化格式 JSON 顶层可带 `data` 字段，渲染时作为数据模型初始值：

```json
{
  "surfaceId": "demo",
  "catalogMeta": { "mode": "blocking" },
  "data": {
    "options": {
      "genderOptions": [
        { "value": "M", "label": "男" },
        { "value": "F", "label": "女" }
      ]
    },
    "formData": { "name": "" }
  },
  "components": [
    { "id": "root", "component": "WSpace", "children": ["sel1"] },
    { "id": "sel1", "component": "WSelect", "modelValue": { "path": "/formData/gender" }, "dataSource": "/options/genderOptions" }
  ]
}
```

### 方式 2：loadEventHandler 后端动态加载

选项需从后端拉取时，配 `loadEventHandler` 在表单加载时调后端接口填充数据模型。详见 [load-event-handler.md](load-event-handler.md)。

### 方式 3：固定选项直接用组件静态字段（最简单）

- `WSelect` 用 `options` 静态数组（见 [forbidden.md](forbidden.md) "WSelect 选项配置"）
- 不走数据模型，无需 data/loadEventHandler

> ⚠️ 常见错误：只写 `dataSource: "/options/xxx"` 却不提供 data 也不配 loadEventHandler → 下拉空。固定选项优先用 `options` 静态数组。

---

## Binding Types

### Complete Binding Object

```json
{
  "literalString": "Hello World",
  "literalNumber": 123,
  "literalBoolean": true,
  "literalObject": { "key": "value" },
  "path": "/data/path"
}
```

### Type Reference

| Type | Property | Example |
|------|----------|---------|
| String | `literalString` | `{ "literalString": "text" }` |
| Number | `literalNumber` | `{ "literalNumber": 42 }` |
| Boolean | `literalBoolean` | `{ "literalBoolean": true }` |
| Object | `literalObject` | `{ "literalObject": { "key": "value" } }` |
| Path Reference | `path` | `{ "path": "/user/name" }` |

---

## Usage Patterns

### 1. Static Values (Shorthand)

For simple static values, use the value directly:

```json
{
  "id": "text1",
  "component": "WText",
  "text": "Static text"
}
```

### 2. Data-Bound Values

Use `path` to reference data model:

```json
{
  "id": "text1",
  "component": "WText",
  "text": { "path": "/user/name" }
}
```

### 3. Two-Way Binding (Input Components)

Input components use `modelValue` for two-way binding:

```json
{
  "id": "input1",
  "component": "WInput",
  "modelValue": { "path": "/formData/name" }
}
```

---

## Path Resolution

### Absolute Paths

Paths starting with `/` resolve from the data model root:

| Path | Resolves To |
|------|-------------|
| `/user` | `dataModel.user` |
| `/user/name` | `dataModel.user.name` |
| `/items/0` | `dataModel.items[0]` |

### Relative Paths (In Templates)

Inside list templates, paths without leading `/` are relative to current item:

```json
{
  "id": "listTemplate",
  "component": "WText",
  "text": { "path": "name" }
}
```

If list iterates over `/users`, `name` resolves to `/users/N/name`.

### Template Row Data

Use `@row.xxx` syntax in list/table templates:

```json
{
  "id": "cellText",
  "component": "WText",
  "text": { "path": "@row.status" }
}
```

---

## Binding Examples

### Text Display

```json
{
  "id": "greeting",
  "component": "WText",
  "text": { "path": "/user/firstName" }
}
```

### Input Field

```json
{
  "id": "nameInput",
  "component": "WInput",
  "modelValue": { "path": "/formData/name" },
  "placeholder": "Enter name"
}
```

### Radio Group

```json
{
  "id": "genderSelect",
  "component": "WRadioGroup",
  "modelValue": { "path": "/formData/gender" },
  "dataSource": "/genderOptions"
}
```

WinDesignAI variant: use `WiRadioGroup` with the same binding shape.

### Checkbox Group

```json
{
  "id": "hobbySelect",
  "component": "WCheckboxGroup",
  "modelValue": { "path": "/formData/hobbies" },
  "dataSource": "/hobbyOptions"
}
```

WinDesignAI variant: use `WiCheckboxGroup` with the same binding shape.

### Table Data Source

```json
{
  "id": "userTable",
  "component": "WTable",
  "dataSource": "/userList"
}
```

### List Data Source

```json
{
  "id": "itemList",
  "component": "WList",
  "dataSource": "/items"
}
```

---

## Two-Way Binding Behavior

### Read (Model → View)

When component renders, it reads value from bound `path`.

### Write (View → Model)

When user interacts (types, selects), client immediately updates local data model.

### Reactivity

- Updates are reactive across all components bound to same path
- Changes do NOT automatically sync to server
- Server sync only happens on explicit action (e.g., button click)

### Example Flow

1. User types "Alice" in input bound to `/formData/name`
2. Local data model updates: `{ "formData": { "name": "Alice" } }`
3. Any other component bound to `/formData/name` shows "Alice"
4. User clicks Submit button
5. Action event includes current value from data model

---

## Context Parameters

Use data binding in event context:

```json
{
  "action": {
    "event": {
      "name": "submit",
      "context": [
        { "key": "userName", "value": { "path": "/formData/name" } },
        { "key": "source", "value": { "literalString": "web" } },
        { "key": "count", "value": { "literalNumber": 1 } }
      ]
    }
  }
}
```

---

## Type Conversion

When non-string values are interpolated:

| Type | Conversion |
|------|------------|
| Number | Standard string representation |
| Boolean | `"true"` or `"false"` |
| null/undefined | Empty string `""` |
| Object/Array | JSON stringified |
