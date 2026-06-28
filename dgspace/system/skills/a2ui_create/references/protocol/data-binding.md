# Data Binding

A2UI uses a unified data binding format supporting literal values and path references.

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
