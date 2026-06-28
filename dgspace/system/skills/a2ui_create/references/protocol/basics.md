# Protocol Basics

A2UI v0.9 protocol defines four core message types for server-to-client communication.

## Message Structure

Every message MUST include `version: "v0.9"` at the top level.

---

## 1. createSurface

Creates a new UI surface. Must be sent before any other messages.

### Structure

```json
{
  "version": "v0.9",
  "createSurface": {
    "surfaceId": "main",
    "catalogId": "https://a2ui.org/specification/v0_9/basic_catalog.json",
    "theme": {
      "primaryColor": "#00BFFF",
      "iconUrl": "https://example.com/icon.png",
      "agentDisplayName": "My Agent"
    },
    "sendDataModel": true
  }
}
```

### Properties

| Property | Type | Required | Description |
|----------|------|----------|-------------|
| `surfaceId` | string | Yes | Unique identifier for the UI surface |
| `catalogId` | string | Yes | Catalog identifier URL |
| `theme` | object | No | Theme configuration |
| `sendDataModel` | boolean | No | If true, client sends data model with every action |

### Theme Properties

| Property | Type | Description |
|----------|------|-------------|
| `primaryColor` | string | Primary brand color (hex format, e.g., `#00BFFF`) |
| `iconUrl` | string | URL for agent/tool icon |
| `agentDisplayName` | string | Display name for the agent |

---

## 2. updateComponents

Provides component definitions to be added/updated in a surface.

### Structure

```json
{
  "version": "v0.9",
  "updateComponents": {
    "surfaceId": "main",
    "components": [
      {
        "id": "root",
        "component": "WCard",
        "children": ["title", "button"]
      },
      {
        "id": "title",
        "component": "WText",
        "text": "Hello World"
      },
      {
        "id": "button",
        "component": "WButton",
        "type": "primary",
        "child": "btnText"
      },
      {
        "id": "btnText",
        "component": "WText",
        "text": "Click Me"
      }
    ]
  }
}
```

### Properties

| Property | Type | Required | Description |
|----------|------|----------|-------------|
| `surfaceId` | string | Yes | Target surface ID |
| `components` | array | Yes | Array of component objects |

### Critical Rules

1. **One root component required** - A component with `id: "root"` must exist
2. **Flat component list** - Never nest components inline
3. **ID references** - Use `children` or `child` to reference other component IDs
4. **Adjacency list model** - Components are flat, relationships defined by ID references

### Component Object Structure

Every component MUST have:

```json
{
  "id": "uniqueId",
  "component": "ComponentName",
  "...otherProperties": "values"
}
```

| Property | Type | Required | Description |
|----------|------|----------|-------------|
| `id` | string | Yes | Unique component identifier |
| `component` | string | Yes | Component type name |

---

## 3. updateDataModel

Updates data in the surface's data model.

### Structure

```json
{
  "version": "v0.9",
  "updateDataModel": {
    "surfaceId": "main",
    "path": "/user/name",
    "value": "Alice"
  }
}
```

### Properties

| Property | Type | Required | Description |
|----------|------|----------|-------------|
| `surfaceId` | string | Yes | Target surface ID |
| `path` | string | No | JSON Pointer path (default: `/`) |
| `value` | any | No | New value (omit to remove) |

### Path Examples

| Path | Description |
|------|-------------|
| `/` | Replace entire data model |
| `/user` | Replace user object |
| `/user/name` | Set specific field |
| `/items/0` | Set first array item |

### Upsert Semantics

- If path exists → value is updated
- If path doesn't exist → value is created
- If value is omitted → key is removed

---

## 4. deleteSurface

Removes a surface and all its contents.

### Structure

```json
{
  "version": "v0.9",
  "deleteSurface": {
    "surfaceId": "main"
  }
}
```

### Properties

| Property | Type | Required | Description |
|----------|------|----------|-------------|
| `surfaceId` | string | Yes | Surface ID to delete |

---

## Message Flow

```
1. createSurface → Initialize surface
2. updateComponents → Define UI structure
3. updateDataModel → Populate data (optional)
4. [User interactions...]
5. updateComponents/updateDataModel → Dynamic updates
6. deleteSurface → Clean up (optional)
```

### Typical Sequence

```jsonl
{"version": "v0.9", "createSurface": {"surfaceId": "main", "catalogId": "..."}}
{"version": "v0.9", "updateComponents": {"surfaceId": "main", "components": [...]}}
{"version": "v0.9", "updateDataModel": {"surfaceId": "main", "path": "/data", "value": {...}}}
```
