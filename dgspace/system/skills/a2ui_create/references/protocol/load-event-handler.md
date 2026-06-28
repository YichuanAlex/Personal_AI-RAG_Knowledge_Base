# loadEventHandler

Auto-load data when page renders. Configure at the same level as `surfaceId` and `components`.

## Purpose

`loadEventHandler` automatically fetches initial data from backend after the page renders, eliminating the need for manual data loading.

---

## Configuration

### Structure

```json
{
  "surfaceId": "main",
  "components": [...],
  "data": {...},
  "loadEventHandler": {
    "url": "/api/data/load",
    "method": "POST",
    "headers": { "Authorization": "Bearer xxx" },
    "desc": "Load initial data",
    "constParams": [
      { "name": "type", "value": "init" }
    ]
  }
}
```

---

## Properties

| Property | Type | Required | Default | Description |
|----------|------|----------|---------|-------------|
| `url` | string | **Yes** | - | Backend API endpoint |
| `method` | string | No | `POST` | HTTP method |
| `headers` | object | No | `{ "Content-Type": "application/json" }` | Custom headers |
| `desc` | string | No | `初始数据加载` | Action description |
| `constParams` | array | No | `[]` | Fixed parameters |

---

## Request Behavior

### Automatic Parameters

Requests automatically include:

1. `sessionCtx` - Session context
2. `businessParams` - Business parameters
3. `constParams` - Fixed parameters from configuration

### Request Body Example (POST)

```json
{
  "sessionCtx": { "userId": "user_001", "role": "admin" },
  "businessParams": { "orderId": "ORD-001" },
  "constParams": { "type": "init" }
}
```

### HTTP Methods

| Method | Parameter Location |
|--------|-------------------|
| POST/PUT/DELETE/PATCH | JSON body |
| GET/HEAD | URL query string |

---

## vs action.event.api

| Feature | loadEventHandler | action.event.api |
|---------|-----------------|------------------|
| Trigger | Auto on page load | User action (click, etc.) |
| Parameters | `sessionCtx` + `businessParams` | `sessionCtx` + `formParams` |
| Purpose | Initial data loading | User interaction response |

---

## Examples

### Basic Data Loading

```json
{
  "surfaceId": "main",
  "components": [
    {"id": "root", "component": "WCard", "children": ["table1"]},
    {"id": "table1", "component": "WTable", "dataSource": "/userList", "children": ["col1", "col2"]}
  ],
  "loadEventHandler": {
    "url": "/api/user/list",
    "method": "POST"
  }
}
```

### With Custom Headers

```json
{
  "surfaceId": "main",
  "components": [...],
  "loadEventHandler": {
    "url": "/api/data/load",
    "method": "POST",
    "headers": {
      "Authorization": "Bearer token123",
      "X-Custom-Header": "value"
    }
  }
}
```

### With Fixed Parameters

```json
{
  "surfaceId": "main",
  "components": [...],
  "loadEventHandler": {
    "url": "/api/orders",
    "method": "POST",
    "desc": "Load order list",
    "constParams": [
      { "name": "status", "value": "pending" },
      { "name": "limit", "value": 20 }
    ]
  }
}
```

### With Dynamic Parameters

```json
{
  "surfaceId": "main",
  "components": [...],
  "loadEventHandler": {
    "url": "/api/patient/detail",
    "method": "POST",
    "constParams": [
      { "name": "patientId", "value": { "path": "/currentPatientId" } }
    ]
  }
}
```

### GET Request

```json
{
  "surfaceId": "main",
  "components": [...],
  "loadEventHandler": {
    "url": "/api/config",
    "method": "GET",
    "desc": "Load configuration"
  }
}
```

---

## Complete Example

```json
{
  "version": "v0.9",
  "updateComponents": {
    "surfaceId": "patientList",
    "components": [
      {
        "id": "root",
        "component": "WCard",
        "header": "Patient List",
        "children": ["searchForm", "patientTable"]
      },
      {
        "id": "searchForm",
        "component": "WForm",
        "inline": true,
        "children": ["formItem1", "formItem2", "formItem3"]
      },
      {
        "id": "formItem1",
        "component": "WFormItem",
        "label": "Name",
        "children": ["nameInput"]
      },
      {
        "id": "nameInput",
        "component": "WInput",
        "modelValue": { "path": "/searchParams/name" },
        "placeholder": "Search by name"
      },
      {
        "id": "formItem2",
        "component": "WFormItem",
        "label": "Department",
        "children": ["deptSelect"]
      },
      {
        "id": "deptSelect",
        "component": "WiRadioGroup",
        "modelValue": { "path": "/searchParams/deptId" },
        "dataSource": "/departments"
      },
      {
        "id": "formItem3",
        "component": "WFormItem",
        "children": ["searchBtn"]
      },
      {
        "id": "searchBtn",
        "component": "WButton",
        "type": "primary",
        "action": {
          "event": {
            "name": "search",
            "api": { "url": "/api/patient/search" }
          }
        },
        "child": "searchBtnText"
      },
      {
        "id": "searchBtnText",
        "component": "WText",
        "text": "Search"
      },
      {
        "id": "patientTable",
        "component": "WTable",
        "dataSource": "/patients",
        "border": true,
        "children": ["col1", "col2", "col3"]
      },
      {
        "id": "col1",
        "component": "WTableColumn",
        "prop": "name",
        "label": "Name"
      },
      {
        "id": "col2",
        "component": "WTableColumn",
        "prop": "department",
        "label": "Department"
      },
      {
        "id": "col3",
        "component": "WTableColumn",
        "prop": "status",
        "label": "Status"
      }
    ],
    "loadEventHandler": {
      "url": "/api/patient/list",
      "method": "POST",
      "desc": "Load patient list",
      "constParams": [
        { "name": "pageSize", "value": 20 }
      ]
    }
  }
}
```

---

## Best Practices

1. **Use for initial data** - Tables, dropdowns, lists that need data on page load
2. **Keep parameters minimal** - Only include necessary fixed parameters
3. **Handle loading states** - Consider showing loading indicators
4. **Error handling** - Backend should return meaningful error messages
5. **Cache consideration** - For frequently accessed data, consider caching strategies
