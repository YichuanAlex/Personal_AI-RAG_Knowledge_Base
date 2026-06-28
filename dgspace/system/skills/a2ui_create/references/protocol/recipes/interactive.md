# Interactive Components

Data-driven interactive components for user selection.

---

## WiRadioGroup - Radio Group (Data-driven)

Single selection from a list of options.

### Structure

```json
{
  "id": "radioGroup1",
  "component": "WiRadioGroup",
  "modelValue": { "path": "/selectedOption" },
  "dataSource": "/options",
  "disabled": false,
  "allowDeselect": true,
  "action": {
    "event": {
      "name": "selectChange",
      "type": "change"
    }
  }
}
```

### Properties

| Property | Type | Default | Description |
|----------|------|---------|-------------|
| `modelValue` | object | - | Selected value binding |
| `dataSource` | string | - | Options data path |
| `disabled` | boolean | `false` | Disable all radios |
| `allowDeselect` | boolean | `true` | Allow deselecting |
| `name` | string | - | Native name attribute |
| `ariaLabel` | string | - | ARIA label |
| `child` | string | - | Custom template component ID |
| `action` | object | - | Event configuration |

### dataSource Format

The data source should be an array of objects with:

```json
[
  { "value": "option1", "label": "Option 1" },
  { "value": "option2", "label": "Option 2", "disabled": true }
]
```

---

## WiCheckboxGroup - Checkbox Group (Data-driven)

Multiple selection from a list of options.

### Structure

```json
{
  "id": "checkboxGroup1",
  "component": "WiCheckboxGroup",
  "modelValue": { "path": "/selectedItems" },
  "dataSource": "/options",
  "disabled": false,
  "min": 0,
  "max": 10
}
```

### Properties

| Property | Type | Default | Description |
|----------|------|---------|-------------|
| `modelValue` | object | - | Selected values array binding |
| `dataSource` | string | - | Options data path |
| `disabled` | boolean | `false` | Disable all checkboxes |
| `min` | number | - | Minimum selections |
| `max` | number | - | Maximum selections |
| `action` | object | - | Event configuration |

### dataSource Format

Same as WiRadioGroup:

```json
[
  { "value": "item1", "label": "Item 1" },
  { "value": "item2", "label": "Item 2" }
]
```

---

## WRadioGroup - Radio Group (WinDesign, Data-driven)

Same as WiRadioGroup, but renders `<w-radio-group>` with `<w-radio>` internally.

### Structure

```json
{
  "id": "radioGroup1",
  "component": "WRadioGroup",
  "modelValue": { "path": "/selectedOption" },
  "dataSource": "/options",
  "child": "radio-template",
  "action": {
    "event": {
      "name": "selectChange",
      "type": "change"
    }
  }
}
```

### Properties

Same as WiRadioGroup.

---

## WCheckboxGroup - Checkbox Group (WinDesign, Data-driven)

Same as WiCheckboxGroup, but renders `<w-checkbox-group>` with `<w-checkbox>` internally.

### Structure

```json
{
  "id": "checkboxGroup1",
  "component": "WCheckboxGroup",
  "modelValue": { "path": "/selectedItems" },
  "dataSource": "/options",
  "child": "checkbox-template",
  "action": {
    "event": {
      "name": "selectChange",
      "type": "change"
    }
  }
}
```

### Properties

Same as WiCheckboxGroup.

---

## WiTag - Interactive Tag

Clickable/selectable tag.

### Structure

```json
{
  "id": "wiTag1",
  "component": "WiTag",
  "text": "Tag",
  "type": "primary",
  "size": "default",
  "checkable": true,
  "checked": { "path": "/tagChecked" }
}
```

### Properties

| Property | Type | Default | Description |
|----------|------|---------|-------------|
| `text` | string | - | Tag text |
| `type` | enum | `default` | Tag style type |
| `size` | enum | `default` | Tag size |
| `checkable` | boolean | `false` | Enable selection |
| `checked` | object | - | Checked state binding |
| `disabled` | boolean | `false` | Disable tag |

---

## WiListTableSelect - List Table Selector

Select from a table-like list.

### Structure

```json
{
  "id": "selector1",
  "component": "WiListTableSelect",
  "modelValue": { "path": "/selectedRow" },
  "dataSource": "/tableData",
  "disabled": false
}
```

### Properties

| Property | Type | Default | Description |
|----------|------|---------|-------------|
| `modelValue` | object | - | Selected row binding |
| `dataSource` | string | - | Table data path |
| `disabled` | boolean | `false` | Disable selector |

---

## Interactive Example: Settings Form

```json
[
  {
    "id": "root",
    "component": "WCard",
    "header": "Settings",
    "children": ["settingsForm"]
  },
  {
    "id": "settingsForm",
    "component": "WForm",
    "labelPosition": "top",
    "children": ["themeItem", "langItem", "notifyItem", "saveItem"]
  },
  {
    "id": "themeItem",
    "component": "WFormItem",
    "label": "Theme",
    "children": ["themeGroup"]
  },
  {
    "id": "themeGroup",
    "component": "WiRadioGroup",
    "modelValue": { "path": "/settings/theme" },
    "dataSource": "/themeOptions",
    "action": {
      "event": {
        "name": "themeChange",
        "type": "change"
      }
    }
  },
  {
    "id": "langItem",
    "component": "WFormItem",
    "label": "Language",
    "children": ["langGroup"]
  },
  {
    "id": "langGroup",
    "component": "WiRadioGroup",
    "modelValue": { "path": "/settings/language" },
    "dataSource": "/languageOptions"
  },
  {
    "id": "notifyItem",
    "component": "WFormItem",
    "label": "Notifications",
    "children": ["notifyGroup"]
  },
  {
    "id": "notifyGroup",
    "component": "WiCheckboxGroup",
    "modelValue": { "path": "/settings/notifications" },
    "dataSource": "/notifyOptions"
  },
  {
    "id": "saveItem",
    "component": "WFormItem",
    "children": ["saveBtn"]
  },
  {
    "id": "saveBtn",
    "component": "WButton",
    "type": "primary",
    "action": {
      "event": {
        "name": "saveSettings",
        "api": { "url": "/api/settings/save" }
      }
    },
    "child": "saveBtnText"
  },
  {
    "id": "saveBtnText",
    "component": "WText",
    "text": "Save Settings"
  }
]
```

---

## Interactive Example: Filter Panel

```json
[
  {
    "id": "root",
    "component": "WCard",
    "header": "Filters",
    "children": ["filterForm"]
  },
  {
    "id": "filterForm",
    "component": "WForm",
    "inline": true,
    "children": ["statusItem", "categoryItem", "dateItem", "applyItem"]
  },
  {
    "id": "statusItem",
    "component": "WFormItem",
    "label": "Status",
    "children": ["statusGroup"]
  },
  {
    "id": "statusGroup",
    "component": "WiRadioGroup",
    "modelValue": { "path": "/filters/status" },
    "dataSource": "/statusOptions"
  },
  {
    "id": "categoryItem",
    "component": "WFormItem",
    "label": "Categories",
    "children": ["categoryGroup"]
  },
  {
    "id": "categoryGroup",
    "component": "WiCheckboxGroup",
    "modelValue": { "path": "/filters/categories" },
    "dataSource": "/categoryOptions"
  },
  {
    "id": "dateItem",
    "component": "WFormItem",
    "label": "Date Range",
    "children": ["dateInput"]
  },
  {
    "id": "dateInput",
    "component": "WInput",
    "modelValue": { "path": "/filters/dateRange" },
    "placeholder": "Select date range"
  },
  {
    "id": "applyItem",
    "component": "WFormItem",
    "children": ["applyBtn", "resetBtn"]
  },
  {
    "id": "applyBtn",
    "component": "WButton",
    "type": "primary",
    "action": {
      "event": {
        "name": "applyFilters",
        "api": { "url": "/api/data/filter" }
      }
    },
    "child": "applyBtnText"
  },
  {
    "id": "applyBtnText",
    "component": "WText",
    "text": "Apply"
  },
  {
    "id": "resetBtn",
    "component": "WButton",
    "action": {
      "event": {
        "name": "resetFilters",
        "actions": [
          { "type": "updateData", "path": "/filters", "value": {} }
        ]
      }
    },
    "child": "resetBtnText"
  },
  {
    "id": "resetBtnText",
    "component": "WText",
    "text": "Reset"
  }
]
```

---

## Data Source Examples

### Radio Options

```json
{
  "/themeOptions": [
    { "value": "light", "label": "Light" },
    { "value": "dark", "label": "Dark" },
    { "value": "auto", "label": "Auto" }
  ]
}
```

### Checkbox Options

```json
{
  "/notifyOptions": [
    { "value": "email", "label": "Email Notifications" },
    { "value": "push", "label": "Push Notifications" },
    { "value": "sms", "label": "SMS Notifications" },
    { "value": "inapp", "label": "In-App Notifications" }
  ]
}
```

### Status Options

```json
{
  "/statusOptions": [
    { "value": "all", "label": "All" },
    { "value": "active", "label": "Active" },
    { "value": "pending", "label": "Pending" },
    { "value": "completed", "label": "Completed" }
  ]
}
```
