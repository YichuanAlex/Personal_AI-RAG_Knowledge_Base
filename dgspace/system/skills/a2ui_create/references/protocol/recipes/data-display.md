# Data Display Components

Components for displaying data in tables and lists.

---

## WTable - Data Table

Displays data in a tabular format.

### Structure

```json
{
  "id": "table1",
  "component": "WTable",
  "dataSource": "/tableData",
  "border": true,
  "stripe": true,
  "height": 400,
  "size": "default",
  "rowKey": "id",
  "emptyText": "No data",
  "children": ["col1", "col2", "col3"]
}
```

### Properties

| Property | Type | Default | Description |
|----------|------|---------|-------------|
| `dataSource` | string | - | Data path reference (A2UI) |
| `data` | array | `[]` | Direct data array |
| `border` | boolean | `true` | Show borders |
| `stripe` | boolean | `false` | Zebra stripes |
| `height` | string/number | - | Fixed height |
| `maxHeight` | string/number | - | Max height |
| `size` | enum | `default` | Table size |
| `rowKey` | string | - | Row unique key field |
| `showHeader` | boolean | `true` | Show header |
| `showSummary` | boolean | `false` | Show summary row |
| `sumText` | string | - | Summary label |
| `highlightCurrentRow` | boolean | `false` | Highlight selected row |
| `currentRowKey` | string/number | - | Selected row key |
| `emptyText` | string | - | Empty data message |
| `defaultSort` | object | - | Default sort `{ prop, order }` |
| `fit` | boolean | `true` | Auto-fit column width |
| `children` | array | - | WTableColumn component IDs |

### size Values

| Value | Description |
|-------|-------------|
| `extra-large` | Extra large |
| `large` | Large |
| `default` | Default |
| `small` | Small |
| `mini` | Mini |

---

## WTableColumn - Table Column

Defines a column in WTable.

### Structure

```json
{
  "id": "col1",
  "component": "WTableColumn",
  "prop": "name",
  "label": "Name",
  "width": 150,
  "sortable": true,
  "align": "center",
  "fixed": false,
  "children": ["cellContent"]
}
```

### Properties

| Property | Type | Default | Description |
|----------|------|---------|-------------|
| `type` | enum | `default` | Column type |
| `prop` | string | - | Data field name |
| `label` | string | - | Column header text |
| `width` | string/number | - | Column width |
| `minWidth` | string/number | - | Min width |
| `sortable` | boolean/enum | `false` | Enable sorting |
| `align` | enum | - | Content alignment |
| `headerAlign` | enum | - | Header alignment |
| `fixed` | boolean/enum | - | Fixed column |
| `resizable` | boolean | `true` | Allow resize |
| `showOverflowTooltip` | boolean | - | Show tooltip for overflow |
| `columnKey` | string | - | Column key |
| `className` | string | - | CSS class |
| `children` | array | - | Custom cell content IDs |

### type Values

| Value | Description |
|-------|-------------|
| `default` | Standard column |
| `selection` | Checkbox column |
| `index` | Row number column |
| `expand` | Expandable row column |

### sortable Values

| Value | Description |
|-------|-------------|
| `false` | No sorting |
| `true` | Client-side sorting |
| `custom` | Custom sorting (server-side) |

### align Values

| Value | Description |
|-------|-------------|
| `left` | Left aligned |
| `center` | Centered |
| `right` | Right aligned |

### fixed Values

| Value | Description |
|-------|-------------|
| `false` | Not fixed |
| `true` / `left` | Fixed left |
| `right` | Fixed right |

---

## WList - Data List

Displays data in a list format with template rendering.

### Structure

```json
{
  "id": "list1",
  "component": "WList",
  "dataSource": "/items",
  "header": "Item List",
  "footer": "End of list",
  "split": true,
  "border": true,
  "size": "default",
  "child": "itemTemplate"
}
```

### Properties

| Property | Type | Default | Description |
|----------|------|---------|-------------|
| `dataSource` | string | - | Data path reference |
| `header` | string | - | Header text |
| `footer` | string | - | Footer text |
| `split` | boolean | `false` | Show dividers |
| `border` | boolean | `false` | Show border |
| `size` | enum | - | List size |
| `child` | string | - | Template component ID |

### Template Data Access

Inside the template, use `@row.xxx` to access current item data:

```json
{
  "id": "itemTemplate",
  "component": "WText",
  "text": { "path": "@row.name" }
}
```

---

## Table Example

```json
[
  {
    "id": "root",
    "component": "WCard",
    "header": "User Management",
    "children": ["userTable"]
  },
  {
    "id": "userTable",
    "component": "WTable",
    "dataSource": "/users",
    "border": true,
    "stripe": true,
    "height": 400,
    "rowKey": "id",
    "emptyText": "No users found",
    "children": ["indexCol", "nameCol", "emailCol", "roleCol", "statusCol", "actionCol"]
  },
  {
    "id": "indexCol",
    "component": "WTableColumn",
    "type": "index",
    "label": "#",
    "width": 60,
    "align": "center"
  },
  {
    "id": "nameCol",
    "component": "WTableColumn",
    "prop": "name",
    "label": "Name",
    "sortable": true,
    "minWidth": 120
  },
  {
    "id": "emailCol",
    "component": "WTableColumn",
    "prop": "email",
    "label": "Email",
    "minWidth": 180
  },
  {
    "id": "roleCol",
    "component": "WTableColumn",
    "prop": "role",
    "label": "Role",
    "width": 100
  },
  {
    "id": "statusCol",
    "component": "WTableColumn",
    "prop": "status",
    "label": "Status",
    "width": 100,
    "children": ["statusTag"]
  },
  {
    "id": "statusTag",
    "component": "WTag",
    "type": "success",
    "text": { "path": "@row.status" }
  },
  {
    "id": "actionCol",
    "component": "WTableColumn",
    "label": "Actions",
    "width": 150,
    "fixed": "right",
    "children": ["actionBtns"]
  },
  {
    "id": "actionBtns",
    "component": "WSpace",
    "children": ["editBtn", "deleteBtn"]
  },
  {
    "id": "editBtn",
    "component": "WButton",
    "type": "primary",
    "text": true,
    "action": {
      "event": {
        "name": "edit",
        "context": [
          { "key": "id", "value": { "path": "@row.id" } }
        ]
      }
    },
    "child": "editBtnText"
  },
  {
    "id": "editBtnText",
    "component": "WText",
    "text": "Edit"
  },
  {
    "id": "deleteBtn",
    "component": "WButton",
    "type": "danger",
    "text": true,
    "action": {
      "event": {
        "name": "delete",
        "context": [
          { "key": "id", "value": { "path": "@row.id" } }
        ],
        "api": { "url": "/api/user/delete", "method": "DELETE" }
      }
    },
    "child": "deleteBtnText"
  },
  {
    "id": "deleteBtnText",
    "component": "WText",
    "text": "Delete"
  }
]
```

---

## List Example

```json
[
  {
    "id": "root",
    "component": "WCard",
    "header": "Task List",
    "children": ["taskList"]
  },
  {
    "id": "taskList",
    "component": "WList",
    "dataSource": "/tasks",
    "split": true,
    "border": true,
    "child": "taskTemplate"
  },
  {
    "id": "taskTemplate",
    "component": "WRow",
    "justify": "space-between",
    "align": "middle",
    "children": ["taskInfo", "taskActions"]
  },
  {
    "id": "taskInfo",
    "component": "WCol",
    "children": ["taskTitle", "taskDesc"]
  },
  {
    "id": "taskTitle",
    "component": "WText",
    "text": { "path": "@row.title" },
    "type": "primary"
  },
  {
    "id": "taskDesc",
    "component": "WText",
    "text": { "path": "@row.description" },
    "size": "small"
  },
  {
    "id": "taskActions",
    "component": "WCol",
    "children": ["completeBtn"]
  },
  {
    "id": "completeBtn",
    "component": "WButton",
    "type": "success",
    "size": "small",
    "action": {
      "event": {
        "name": "complete",
        "context": [
          { "key": "taskId", "value": { "path": "@row.id" } }
        ],
        "api": { "url": "/api/task/complete" }
      }
    },
    "child": "completeBtnText"
  },
  {
    "id": "completeBtnText",
    "component": "WText",
    "text": "Complete"
  }
]
```
