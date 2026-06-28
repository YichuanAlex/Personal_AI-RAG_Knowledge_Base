# Form Components

Components for building forms and user input.

---

## WForm - Form Container

Container for form fields with validation support.

### Structure

```json
{
  "id": "form1",
  "component": "WForm",
  "labelPosition": "right",
  "labelWidth": "100px",
  "inline": false,
  "disabled": false,
  "rules": {
    "name": [{ "required": true, "message": "Name is required" }]
  },
  "children": ["formItem1", "formItem2"]
}
```

### Properties

| Property | Type | Default | Description |
|----------|------|---------|-------------|
| `labelPosition` | enum | `right` | Label position |
| `labelWidth` | string/number | - | Label width |
| `labelSuffix` | string | - | Label suffix |
| `inline` | boolean | `false` | Inline form mode |
| `disabled` | boolean | `false` | Disable all fields |
| `size` | enum | - | Form size |
| `rules` | object | - | Validation rules |
| `model` | object | - | Form data (auto-built) |
| `hideRequiredAsterisk` | boolean | `false` | Hide required asterisk |
| `showMessage` | boolean | `true` | Show error messages |
| `scrollToError` | boolean | `false` | Scroll to error on validation fail |
| `children` | array | - | WFormItem component IDs |

### labelPosition Values

| Value | Description |
|-------|-------------|
| `left` | Labels left-aligned |
| `right` | Labels right-aligned |
| `top` | Labels above fields |

---

## WFormItem - Form Item

Container for a single form field.

### Structure

```json
{
  "id": "formItem1",
  "component": "WFormItem",
  "label": "Username",
  "prop": "username",
  "required": true,
  "rules": [...],
  "children": ["input1"]
}
```

### Properties

| Property | Type | Default | Description |
|----------|------|---------|-------------|
| `label` | string | - | Field label |
| `prop` | string/array | - | Field name (for validation) |
| `required` | boolean | `false` | Show required asterisk |
| `rules` | object/array | - | Field validation rules |
| `labelWidth` | string/number | - | Override form label width |
| `labelPosition` | enum | - | Override form label position |
| `error` | string | - | Manual error message |
| `validateStatus` | enum | - | Validation status |
| `showMessage` | boolean | `true` | Show error message |
| `inlineMessage` | string/boolean | - | Inline error message |
| `size` | enum | - | Override form size |
| `children` | array | - | Form control component IDs |

### validateStatus Values

| Value | Description |
|-------|-------------|
| `""` | No status |
| `error` | Validation failed |
| `validating` | Validating |
| `success` | Validation passed |

---

## WInput - Text Input

Text input field with various types.

### Structure

```json
{
  "id": "input1",
  "component": "WInput",
  "modelValue": { "path": "/formData/name" },
  "type": "text",
  "placeholder": "Enter name",
  "size": "default",
  "disabled": false,
  "readonly": false,
  "clearable": true,
  "maxlength": 100,
  "showWordLimit": true
}
```

### Properties

| Property | Type | Default | Description |
|----------|------|---------|-------------|
| `modelValue` | object | - | Data binding |
| `type` | enum | `text` | Input type |
| `placeholder` | string | - | Placeholder text |
| `size` | enum | `default` | Input size |
| `disabled` | boolean | `false` | Disable input |
| `readonly` | boolean | `false` | Read-only mode |
| `clearable` | boolean | `false` | Show clear button |
| `showPassword` | boolean | `false` | Show password toggle |
| `maxlength` | number | - | Max characters |
| `minlength` | number | - | Min characters |
| `showWordLimit` | boolean | `false` | Show character count |
| `rows` | number | `2` | Textarea rows |
| `autosize` | boolean/object | `false` | Auto-resize textarea |
| `prefixIcon` | string/object | - | Prefix icon |
| `suffixIcon` | string/object | - | Suffix icon |
| `status` | enum | - | Validation status style |
| `tips` | string | - | Helper text |
| `action` | object | - | Event configuration |

### type Values

| Value | Description |
|-------|-------------|
| `text` | Single line text |
| `textarea` | Multi-line text |
| `password` | Password input |
| `number` | Number input |
| `email` | Email input |
| `search` | Search input |
| `tel` | Telephone input |
| `url` | URL input |

### path Support

| Property | path | Notes |
|----------|:----:|-------|
| `modelValue` | ✅ | Primary data binding |
| Other props | ❌ | Use literals |

---

## WInputNumber - Number Input

Numeric input with step controls, precision, and min/max constraints.

### Structure

```json
{
  "id": "number1",
  "component": "WInputNumber",
  "min": 1,
  "max": 100,
  "step": 1,
  "precision": 0,
  "placeholder": "Enter quantity",
  "modelValue": { "path": "/formData/quantity" },
  "action": {
    "event": { "name": "onQuantityChange" }
  }
}
```

### Properties

| Property | Type | Default | Description |
|----------|------|---------|-------------|
| `modelValue` | object | - | Data binding (**path supported**, number value) |
| `min` | number/object | - | Minimum value (**path supported**) |
| `max` | number/object | - | Maximum value (**path supported**) |
| `step` | number/object | `1` | Step increment (**path supported**) |
| `precision` | number/object | - | Decimal precision (**path supported**) |
| `controls` | boolean | `true` | Show step buttons |
| `controlsPosition` | enum | `right` | Button position |
| `stepStrictly` | boolean | `false` | Only allow step multiples |
| `disabled` | boolean | `false` | Disable input |
| `readonly` | boolean | `false` | Read-only mode |
| `placeholder` | string | - | Placeholder text |
| `size` | enum | `default` | Input size |
| `action` | object | - | Event configuration |

### path Support

| Property | path | Notes |
|----------|:----:|-------|
| `modelValue` | ✅ | Number value binding |
| `min` / `max` / `step` / `precision` | ✅ | Dynamic numeric constraints |
| Other props | ❌ | Use literals |

---

## WCascader - Cascader

Multi-level cascader for hierarchical data selection (e.g., region, department tree).

### Structure

```json
{
  "id": "cascader1",
  "component": "WCascader",
  "placeholder": "Select region",
  "clearable": true,
  "filterable": true,
  "options": [
    {
      "value": "zhejiang",
      "label": "Zhejiang",
      "children": [
        {
          "value": "hangzhou",
          "label": "Hangzhou",
          "children": [
            { "value": "xihu", "label": "Xihu" }
          ]
        }
      ]
    }
  ],
  "modelValue": { "path": "/formData/region" },
  "action": {
    "event": { "name": "onRegionChange" }
  }
}
```

### Properties

| Property | Type | Default | Description |
|----------|------|---------|-------------|
| `modelValue` | object | - | Data binding (**path supported**) |
| `options` | array | `[]` | Static option tree |
| `dataSource` | string | - | Data model path for dynamic options |
| `props` | object | - | Panel config (multiple, emitPath, etc.) |
| `separator` | string | ` / ` | Level separator in display |
| `placeholder` | string | - | Placeholder text |
| `clearable` | boolean | `false` | Show clear button |
| `filterable` | boolean | `false` | Enable search |
| `showAllLevels` | boolean | `true` | Show full path in input |
| `collapseTags` | boolean | `false` | Collapse tags in multiple mode |
| `disabled` | boolean | `false` | Disable cascader |
| `size` | enum | `default` | Input size |
| `action` | object | - | Event configuration |

### path Support

| Property | path | Notes |
|----------|:----:|-------|
| `modelValue` | ✅ | Path array or leaf value (depends on emitPath) |
| `props` | ✅ | Dynamic panel configuration |
| `separator` | ✅ | Dynamic display separator |
| `dataSource` | ✅ | String path to load options tree |
| Other props | ❌ | Use literals |

---

## WDatePicker - Date Picker

Date/date-time/range picker for selecting dates.

### Structure

```json
{
  "id": "date1",
  "component": "WDatePicker",
  "type": "date",
  "valueFormat": "YYYY-MM-DD",
  "placeholder": "Select date",
  "clearable": true,
  "modelValue": { "path": "/formData/birthday" },
  "action": {
    "event": { "name": "onDateChange" }
  }
}
```

### Properties

| Property | Type | Default | Description |
|----------|------|---------|-------------|
| `modelValue` | object | - | Data binding (**path supported**) |
| `type` | enum | `date` | Display type (date, datetime, daterange, etc.) |
| `valueFormat` | string | - | Binding value format (recommended: `YYYY-MM-DD`) |
| `format` | string | `YYYY-MM-DD` | Display format |
| `placeholder` | string | - | Placeholder text |
| `startPlaceholder` | string | - | Range start placeholder |
| `endPlaceholder` | string | - | Range end placeholder |
| `clearable` | boolean | `true` | Show clear button |
| `disabled` | boolean | `false` | Disable picker |
| `readonly` | boolean | `false` | Read-only mode |
| `size` | enum | `default` | Input size |
| `action` | object | - | Event configuration |

### path Support

| Property | path | Notes |
|----------|:----:|-------|
| `modelValue` | ✅ | Primary data binding |
| `type` | ✅ | Dynamic display type |
| `format` | ✅ | Dynamic display format |
| `valueFormat` | ✅ | Dynamic binding value format |
| Other props | ❌ | Use literals |

---

## WTimePicker - Time Picker

Time picker for selecting time or time range.

### Structure

```json
{
  "id": "time1",
  "component": "WTimePicker",
  "valueFormat": "HH:mm:ss",
  "placeholder": "Select time",
  "clearable": true,
  "modelValue": { "path": "/formData/startTime" },
  "action": {
    "event": { "name": "onTimeChange" }
  }
}
```

### Properties

| Property | Type | Default | Description |
|----------|------|---------|-------------|
| `modelValue` | object | - | Data binding (**path supported**) |
| `isRange` | boolean | `false` | Time range mode |
| `valueFormat` | string | - | Binding value format (recommended: `HH:mm:ss`) |
| `format` | string | - | Display format |
| `arrowControl` | boolean | `false` | Use arrow controls |
| `placeholder` | string | - | Placeholder text |
| `clearable` | boolean | `true` | Show clear button |
| `disabled` | boolean | `false` | Disable picker |
| `size` | enum | `default` | Input size |
| `action` | object | - | Event configuration |

### path Support

| Property | path | Notes |
|----------|:----:|-------|
| `modelValue` | ✅ | Single value or array (when `isRange: true`) |
| `format` | ✅ | Dynamic display format |
| `valueFormat` | ✅ | Dynamic binding value format |
| Other props | ❌ | Use literals |

---

## WTimeSelect - Fixed Time Select

Select from a fixed list of time points (e.g., appointment slots).

### Structure

```json
{
  "id": "timeSelect1",
  "component": "WTimeSelect",
  "start": "09:00",
  "end": "18:00",
  "step": "00:30",
  "placeholder": "Select time slot",
  "clearable": true,
  "modelValue": { "path": "/formData/appointmentTime" },
  "action": {
    "event": { "name": "onTimeSelect" }
  }
}
```

### Properties

| Property | Type | Default | Description |
|----------|------|---------|-------------|
| `modelValue` | object | - | Data binding (**path supported**, string `HH:mm`) |
| `start` | string | `09:00` | Start time of available range |
| `end` | string | `18:00` | End time of available range |
| `step` | string | `00:30` | Interval between options |
| `minTime` | string | - | Earliest selectable time |
| `maxTime` | string | - | Latest selectable time |
| `format` | string | `HH:mm` | Display format |
| `includeEndTime` | boolean | `false` | Include end time in options |
| `placeholder` | string | - | Placeholder text |
| `clearable` | boolean | `true` | Show clear button |
| `disabled` | boolean | `false` | Disable select |
| `action` | object | - | Event configuration |

### path Support

| Property | path | Notes |
|----------|:----:|-------|
| `modelValue` | ✅ | String value (`HH:mm` format) |
| `format` | ✅ | Dynamic display format |
| `start` / `end` / `step` | ✅ | Dynamic time range configuration |
| `minTime` / `maxTime` | ✅ | Dynamic selectable time constraints |
| Other props | ❌ | Use literals |

---

## WButton - Button

Clickable button with various styles.

### Structure

```json
{
  "id": "btn1",
  "component": "WButton",
  "type": "primary",
  "size": "default",
  "disabled": false,
  "loading": false,
  "validateForm": true,
  "action": {
    "event": {
      "name": "submit",
      "desc": "Submit form",
      "api": { "url": "/api/submit" }
    }
  },
  "child": "btnText1"
}
```

### Properties

| Property | Type | Default | Description |
|----------|------|---------|-------------|
| `type` | enum | `default` | Button style type |
| `size` | enum | `default` | Button size |
| `disabled` | boolean | `false` | Disable button |
| `loading` | boolean | `false` | Show loading state |
| `plain` | boolean | `false` | Plain style |
| `text` | boolean | `false` | Text button style |
| `link` | boolean | `false` | Link button style |
| `round` | boolean | `false` | Round corners |
| `circle` | boolean | `false` | Circle shape |
| `icon` | string/object | - | Button icon |
| `nativeType` | enum | `button` | Native button type |
| `validateForm` | boolean | `false` | Validate form before action |
| `debounce` | boolean | `false` | Enable click debounce |
| `debounceTime` | number | - | Debounce time (ms) |
| `action` | object | - | Event configuration |
| `child` | string | - | Text component ID for button text |

### type Values

| Value | Description |
|-------|-------------|
| `default` | Default button |
| `primary` | Primary action (blue) |
| `success` | Success (green) |
| `warning` | Warning (orange) |
| `info` | Info (gray) |
| `danger` | Danger (red) |
| `error` | Error (red) |
| `text` | Text button |

### nativeType Values

| Value | Description |
|-------|-------------|
| `button` | Standard button |
| `submit` | Form submit |
| `reset` | Form reset |

### Important

**Button text is NOT a direct property.** Use `child` to reference a Text component:

```json
[
  { "id": "btn1", "component": "WButton", "child": "btnText" },
  { "id": "btnText", "component": "WText", "text": "Submit" }
]
```

---

## Form Example

```json
[
  {
    "id": "root",
    "component": "WCard",
    "header": "Login Form",
    "children": ["loginForm"]
  },
  {
    "id": "loginForm",
    "component": "WForm",
    "labelPosition": "top",
    "rules": {
      "username": [{ "required": true, "message": "Username required" }],
      "password": [{ "required": true, "message": "Password required" }]
    },
    "children": ["userItem", "passItem", "btnItem"]
  },
  {
    "id": "userItem",
    "component": "WFormItem",
    "label": "Username",
    "prop": "username",
    "required": true,
    "children": ["userInput"]
  },
  {
    "id": "userInput",
    "component": "WInput",
    "modelValue": { "path": "/formData/username" },
    "placeholder": "Enter username",
    "clearable": true,
    "prefixIcon": "User"
  },
  {
    "id": "passItem",
    "component": "WFormItem",
    "label": "Password",
    "prop": "password",
    "required": true,
    "children": ["passInput"]
  },
  {
    "id": "passInput",
    "component": "WInput",
    "modelValue": { "path": "/formData/password" },
    "type": "password",
    "placeholder": "Enter password",
    "showPassword": true,
    "prefixIcon": "Lock"
  },
  {
    "id": "btnItem",
    "component": "WFormItem",
    "children": ["loginBtn"]
  },
  {
    "id": "loginBtn",
    "component": "WButton",
    "type": "primary",
    "validateForm": true,
    "action": {
      "event": {
        "name": "login",
        "api": { "url": "/api/login", "method": "POST" }
      }
    },
    "child": "loginBtnText"
  },
  {
    "id": "loginBtnText",
    "component": "WText",
    "text": "Login"
  }
]
```
