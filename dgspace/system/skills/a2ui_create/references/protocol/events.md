# Events

Components support `action.event` for user interactions. Events can trigger API calls, local actions, or both.

## Event Structure

### Complete Example

```json
{
  "action": {
    "event": {
      "name": "submitOrder",
      "type": "click",
      "desc": "Submit order",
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
        { "key": "source", "value": { "literalString": "web" } }
      ]
    }
  }
}
```

---

## Event Fields

| Field | Type | Required | Description |
|-------|------|----------|-------------|
| `name` | string | **Yes** | Event name for callback identification |
| `type` | string | No | Event type: `click`, `change`, `submit`, `input` |
| `desc` | string | No | Action description (default: `事件触发`) |
| `api` | object | No | Backend API configuration |
| `actions` | array | No | Local action rules |
| `context` | array | No | Context parameters |

---

## API Configuration

### Structure

```json
{
  "api": {
    "url": "/api/submit",
    "method": "POST",
    "headers": { "Content-Type": "application/json" },
    "constParams": [
      { "name": "key", "value": "value" },
      { "name": "dynamicKey", "value": { "path": "/data/path" } }
    ]
  }
}
```

### Properties

| Property | Type | Required | Default | Description |
|----------|------|----------|---------|-------------|
| `url` | string | **Yes** | - | Backend API endpoint |
| `method` | string | No | `POST` | HTTP method |
| `headers` | object | No | `{ "Content-Type": "application/json" }` | Custom headers |
| `constParams` | array | No | `[]` | Fixed parameters |

### HTTP Methods

Supported: `POST`, `GET`, `PUT`, `DELETE`, `PATCH`, `HEAD`

### Request Behavior

| Method | Parameter Location |
|--------|-------------------|
| POST/PUT/DELETE/PATCH | JSON body |
| GET/HEAD | URL query string |

### Automatic Parameters

API requests automatically include:

1. `sessionCtx` - Session context
2. `formParams` - Form field values (components with `modelValue.path`)
3. `constParams` - Fixed parameters from configuration

### Request Body Example (POST)

```json
{
  "sessionCtx": { "userId": "user_001", "role": "admin" },
  "formParams": { "userName": "张三", "phone": "13800138000" },
  "constParams": { "orderType": "urgent" }
}
```

---

## Local Actions

Actions executed immediately on the client without API calls.

### Structure

```json
{
  "actions": [
    { "type": "updateData", "path": "/dialogVisible", "value": true },
    { "type": "updateProp", "componentId": "input1", "prop": "disabled", "value": true },
    { "type": "updatePangoEditor", "componentId": "editor1", "value": "reset" }
  ]
}
```

### Action Types

#### updateData

Update data model value.

```json
{ "type": "updateData", "path": "/dialogVisible", "value": true }
```

| Property | Type | Required | Description |
|----------|------|----------|-------------|
| `type` | string | Yes | Must be `updateData` |
| `path` | string | Yes | Data model path |
| `value` | any | Yes | New value |
| `surfaceId` | string | No | Target surface (default: current) |

#### updateProp

Update component property.

```json
{ "type": "updateProp", "componentId": "input1", "prop": "disabled", "value": true }
```

| Property | Type | Required | Description |
|----------|------|----------|-------------|
| `type` | string | Yes | Must be `updateProp` |
| `componentId` | string | Yes | Target component ID |
| `prop` | string | Yes | Property name |
| `value` | any | Yes | New value |
| `surfaceId` | string | No | Target surface |

#### updatePangoEditor

Reset Pango editor.

```json
{ "type": "updatePangoEditor", "componentId": "editor1", "value": "reset" }
```

| Property | Type | Required | Description |
|----------|------|----------|-------------|
| `type` | string | Yes | Must be `updatePangoEditor` |
| `componentId` | string | No | Editor component ID |
| `value` | string | Yes | Use `"reset"` to reset |
| `surfaceId` | string | No | Target surface |

### Execution Order

When both `api` and `actions` are configured:
1. `actions` execute first (synchronous, immediate)
2. `api` call follows (asynchronous)

---

## Context Parameters

Pass additional data with events.

### Structure

```json
{
  "context": [
    { "key": "userName", "value": { "path": "/formData/name" } },
    { "key": "source", "value": { "literalString": "web" } },
    { "key": "count", "value": { "literalNumber": 1 } },
    { "key": "enabled", "value": { "literalBoolean": true } }
  ]
}
```

### Properties

| Property | Type | Required | Description |
|----------|------|----------|-------------|
| `key` | string | Yes | Parameter key name |
| `value` | object | Yes | Parameter value (supports data binding) |

---

## Event Types

| Type | When Triggered | Common Components |
|------|----------------|-------------------|
| `click` | User clicks | WButton, WLink |
| `change` | Value changes | WInputNumber, WInputTag, WAutocomplete, WSelect, WSelectV2, WTableSelect, WTransfer, WSwitch, WRadioGroup, WCheckboxGroup, WSegmented, WTreeSelect, WCascader, WDatePicker, WTimePicker, WTimeSelect, WiRadioGroup, WiCheckboxGroup |
| `input` | Input changes | WInput, WAutocomplete, WMention |
| `input` | User types | WInput, WAutocomplete, WMention |
| `select` | Option selected | WMention |
| `resize-end` | Drag resize finished | WSplitter |
| `collapse` | Panel collapsed | WSplitter |
| `submit` | Form submitted | WButton (inside WForm) |

---

## Examples

### Simple Click Event

```json
{
  "id": "btn1",
  "component": "WButton",
  "action": {
    "event": {
      "name": "handleClick"
    }
  },
  "child": "btnText"
}
```

### Button with API Call

```json
{
  "id": "submitBtn",
  "component": "WButton",
  "type": "primary",
  "action": {
    "event": {
      "name": "submit",
      "desc": "Submit form",
      "api": {
        "url": "/api/form/submit",
        "method": "POST"
      }
    }
  },
  "child": "submitBtnText"
}
```

### Button with Local Actions

```json
{
  "id": "toggleBtn",
  "component": "WButton",
  "action": {
    "event": {
      "name": "toggle",
      "actions": [
        { "type": "updateData", "path": "/dialogVisible", "value": true }
      ]
    }
  },
  "child": "toggleBtnText"
}
```

### Combined API + Actions

```json
{
  "id": "saveBtn",
  "component": "WButton",
  "type": "primary",
  "action": {
    "event": {
      "name": "save",
      "api": { "url": "/api/save" },
      "actions": [
        { "type": "updateData", "path": "/saving", "value": true }
      ]
    }
  },
  "child": "saveBtnText"
}
```

### Input Change Event

```json
{
  "id": "searchInput",
  "component": "WInput",
  "modelValue": { "path": "/searchKeyword" },
  "action": {
    "event": {
      "name": "search",
      "type": "input",
      "api": { "url": "/api/search" }
    }
  }
}
```

### Radio Group Change

```json
{
  "id": "statusSelect",
  "component": "WiRadioGroup",
  "modelValue": { "path": "/selectedStatus" },
  "dataSource": "/statusOptions",
  "action": {
    "event": {
      "name": "statusChange",
      "type": "change",
      "actions": [
        { "type": "updateData", "path": "/needsRefresh", "value": true }
      ]
    }
  }
}
```
