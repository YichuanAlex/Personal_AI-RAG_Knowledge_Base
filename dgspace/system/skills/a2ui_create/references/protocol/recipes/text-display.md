# Text & Display Components

Components for displaying text and visual elements.

---

## WText - Styled Text

Displays text with styling options.

### Structure

```json
{
  "id": "text1",
  "component": "WText",
  "text": "Hello World",
  "type": "primary",
  "size": "default",
  "tag": "span"
}
```

### Properties

| Property | Type | Default | Description |
|----------|------|---------|-------------|
| `text` | string/object | - | Text content or data binding |
| `type` | enum | - | Text style type |
| `size` | enum | - | Text size |
| `tag` | string | `span` | HTML tag |
| `truncated` | boolean | `false` | Truncate overflow |
| `lineClamp` | number | - | Multi-line truncation |

### type Values

| Value | Description |
|-------|-------------|
| `primary` | Primary color |
| `success` | Success color (green) |
| `warning` | Warning color (orange) |
| `info` | Info color (gray) |
| `danger` | Danger color (red) |

### size Values

| Value | Description |
|-------|-------------|
| `extra-large` | Extra large |
| `large` | Large |
| `default` | Default |
| `small` | Small |
| `mini` | Mini |

---

## WTitle - Title

Displays a page or section title.

### Structure

```json
{
  "id": "title1",
  "component": "WTitle",
  "text": "Page Title",
  "level": 1,
  "align": "left"
}
```

### Properties

| Property | Type | Default | Description |
|----------|------|---------|-------------|
| `text` | string | - | Title text |
| `level` | number | `1` | Heading level (1-6) |
| `align` | enum | `left` | Text alignment |

### align Values

| Value | Description |
|-------|-------------|
| `left` | Left aligned |
| `center` | Centered |
| `right` | Right aligned |

---

## WTag - Tag

Displays a tag or label.

### Structure

```json
{
  "id": "tag1",
  "component": "WTag",
  "text": "Label",
  "type": "primary",
  "size": "default",
  "effect": "dark",
  "closable": false,
  "round": false
}
```

### Properties

| Property | Type | Default | Description |
|----------|------|---------|-------------|
| `text` | string | - | Tag text |
| `type` | enum | `default` | Tag style type |
| `size` | enum | `default` | Tag size |
| `effect` | enum | `dark` | Visual effect |
| `closable` | boolean | `false` | Show close button |
| `round` | boolean | `false` | Round corners |
| `hit` | boolean | `false` | Show border |
| `color` | string | - | Custom color |

### type Values

| Value | Description |
|-------|-------------|
| `default` | Default (gray) |
| `primary` | Primary (blue) |
| `success` | Success (green) |
| `warning` | Warning (orange) |
| `info` | Info (gray) |
| `danger` | Danger (red) |

### effect Values

| Value | Description |
|-------|-------------|
| `dark` | Solid background |
| `light` | Light background |
| `plain` | Plain style |

---

## WIcon - Icon

Displays an icon.

### Structure

```json
{
  "id": "icon1",
  "component": "WIcon",
  "name": "Edit",
  "size": 20,
  "color": "#409EFC"
}
```

### Properties

| Property | Type | Default | Description |
|----------|------|---------|-------------|
| `name` | string | - | Icon name |
| `size` | number/string | - | Icon size |
| `color` | string | - | Icon color |

### Common Icon Names

| Icon | Name |
|------|------|
| Edit | `Edit` |
| Delete | `Delete` |
| Search | `Search` |
| Plus | `Plus` |
| Close | `Close` |
| Check | `Check` |
| User | `User` |
| Lock | `Lock` |
| Mail | `Mail` |
| Phone | `Phone` |
| Calendar | `Calendar` |
| Setting | `Setting` |
| Download | `Download` |
| Upload | `Upload` |
| View | `View` |
| Hide | `Hide` |

---

## Text Display Example

```json
[
  {
    "id": "root",
    "component": "WCard",
    "children": ["pageTitle", "infoSection", "tagsSection"]
  },
  {
    "id": "pageTitle",
    "component": "WTitle",
    "text": "User Profile",
    "level": 2,
    "align": "center"
  },
  {
    "id": "infoSection",
    "component": "WRow",
    "gutter": 20,
    "children": ["nameCol", "emailCol"]
  },
  {
    "id": "nameCol",
    "component": "WCol",
    "span": 12,
    "children": ["nameLabel", "nameValue"]
  },
  {
    "id": "nameLabel",
    "component": "WText",
    "text": "Name:",
    "type": "info",
    "size": "small"
  },
  {
    "id": "nameValue",
    "component": "WText",
    "text": { "path": "/user/name" }
  },
  {
    "id": "emailCol",
    "component": "WCol",
    "span": 12,
    "children": ["emailLabel", "emailValue"]
  },
  {
    "id": "emailLabel",
    "component": "WText",
    "text": "Email:",
    "type": "info",
    "size": "small"
  },
  {
    "id": "emailValue",
    "component": "WText",
    "text": { "path": "/user/email" }
  },
  {
    "id": "tagsSection",
    "component": "WSpace",
    "children": ["tag1", "tag2", "tag3"]
  },
  {
    "id": "tag1",
    "component": "WTag",
    "text": "Admin",
    "type": "primary"
  },
  {
    "id": "tag2",
    "component": "WTag",
    "text": "Active",
    "type": "success"
  },
  {
    "id": "tag3",
    "component": "WTag",
    "text": "Verified",
    "type": "info"
  }
]
```

---

## Status Display Example

```json
[
  {
    "id": "root",
    "component": "WCard",
    "header": "System Status",
    "children": ["statusList"]
  },
  {
    "id": "statusList",
    "component": "WList",
    "dataSource": "/systemStatus",
    "split": true,
    "child": "statusItem"
  },
  {
    "id": "statusItem",
    "component": "WRow",
    "justify": "space-between",
    "align": "middle",
    "children": ["statusName", "statusTag"]
  },
  {
    "id": "statusName",
    "component": "WCol",
    "children": ["statusNameText"]
  },
  {
    "id": "statusNameText",
    "component": "WText",
    "text": { "path": "@row.name" }
  },
  {
    "id": "statusTag",
    "component": "WCol",
    "children": ["statusTagValue"]
  },
  {
    "id": "statusTagValue",
    "component": "WTag",
    "type": "success",
    "text": { "path": "@row.status" }
  }
]
```
