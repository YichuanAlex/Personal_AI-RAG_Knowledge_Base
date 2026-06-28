# Generation Guidelines

Guidelines for generating valid A2UI v0.9 JSON.

---

## Critical Rules

### 1. Version Field

**Always include `version: "v0.9"`** at the top level of every message.

```json
{
  "version": "v0.9",
  "createSurface": {...}
}
```

### 2. Root Component

**One root component required** - A component with `id: "root"` must exist.

```json
{
  "components": [
    { "id": "root", "component": "WCard", "children": [...] },
    ...
  ]
}
```

### 3. Flat Component List

**Never nest components inline** - Always use ID references.

❌ **Wrong:**
```json
{
  "id": "card1",
  "component": "WCard",
  "children": [
    { "id": "text1", "component": "WText", "text": "Hello" }
  ]
}
```

✅ **Correct:**
```json
[
  { "id": "card1", "component": "WCard", "children": ["text1"] },
  { "id": "text1", "component": "WText", "text": "Hello" }
]
```

### 4. Valid ID References

**All `children` and `child` values must reference existing component IDs.**

```json
[
  { "id": "root", "component": "WCard", "children": ["text1", "btn1"] },
  { "id": "text1", "component": "WText", "text": "Hello" },
  { "id": "btn1", "component": "WButton", "child": "btnText" },
  { "id": "btnText", "component": "WText", "text": "Click" }
]
```

### 5. Button Text via child

**WButton text comes from a referenced Text component**, not a direct property.

❌ **Wrong:**
```json
{
  "id": "btn1",
  "component": "WButton",
  "text": "Submit"
}
```

✅ **Correct:**
```json
[
  { "id": "btn1", "component": "WButton", "child": "btnText" },
  { "id": "btnText", "component": "WText", "text": "Submit" }
]
```

### 6. Data Binding Format

**Use `{ "path": "/xxx" }` for data bindings**, not raw strings for dynamic values.

❌ **Wrong:**
```json
{
  "id": "input1",
  "component": "WInput",
  "modelValue": "/formData/name"
}
```

✅ **Correct:**
```json
{
  "id": "input1",
  "component": "WInput",
  "modelValue": { "path": "/formData/name" }
}
```

### 7. Event Structure

**Use `action.event.name`** (required), not just `action.name`.

❌ **Wrong:**
```json
{
  "action": {
    "name": "submit"
  }
}
```

✅ **Correct:**
```json
{
  "action": {
    "event": {
      "name": "submit"
    }
  }
}
```

---

## Best Practices

### 1. Semantic IDs

Use descriptive IDs that reflect the component's purpose.

```json
{ "id": "submitBtn", ... }
{ "id": "userNameInput", ... }
{ "id": "userTable", ... }
{ "id": "searchForm", ... }
```

### 2. Logical Grouping

Group related components with consistent ID prefixes.

```json
{ "id": "form1", ... }
{ "id": "form1_nameItem", ... }
{ "id": "form1_nameInput", ... }
{ "id": "form1_emailItem", ... }
{ "id": "form1_emailInput", ... }
```

### 3. Form Validation

Add `validateForm: true` to submit buttons inside forms.

```json
{
  "id": "submitBtn",
  "component": "WButton",
  "type": "primary",
  "validateForm": true,
  "action": { ... }
}
```

### 4. Loading States

Use `loading` property for async operations.

```json
{
  "id": "submitBtn",
  "component": "WButton",
  "loading": { "path": "/submitting" }
}
```

### 5. Accessibility

Add `ariaLabel` for interactive components.

```json
{
  "id": "closeBtn",
  "component": "WButton",
  "ariaLabel": "Close dialog"
}
```

### 6. Error Handling

Provide meaningful `emptyText` for tables and lists.

```json
{
  "id": "userTable",
  "component": "WTable",
  "emptyText": "No users found"
}
```

---

## Common Mistakes to Avoid

| Mistake | Issue | Fix |
|---------|-------|-----|
| Missing `version` | Protocol version not specified | Add `"version": "v0.9"` |
| Missing `root` | No root component | Add component with `id: "root"` |
| Inline nesting | Components nested inline | Use flat list with ID references |
| Button text direct | Text as button property | Use `child` to reference Text component |
| Invalid component type | Unknown component name | Use valid component names from catalog |
| Missing `id`/`component` | Required properties missing | Add both properties |
| Circular references | Components reference each other | Ensure acyclic reference graph |
| Non-existent IDs | References to undefined components | Ensure all IDs exist |

---

## Component Naming Convention

### WinDesignNext Components

Prefix: `W`

| Component | Name |
|-----------|------|
| Button | `WButton` |
| Link | `WLink` |
| Input | `WInput` |
| Autocomplete | `WAutocomplete` |
| Mention | `WMention` |
| InputTag | `WInputTag` |
| InputNumber | `WInputNumber` |
| Select | `WSelect` |
| SelectV2 / Virtualized Select | `WSelectV2` |
| TableSelect / 下拉表格 | `WTableSelect` |
| Transfer / 穿梭框 | `WTransfer` |
| Switch | `WSwitch` |
| RadioGroup | `WRadioGroup` |
| CheckboxGroup | `WCheckboxGroup` |
| Segmented | `WSegmented` |
| TreeSelect | `WTreeSelect` |
| Tree | `WTree` |
| TreeV2 / Virtualized Tree | `WTreeV2` |
| Cascader | `WCascader` |
| DatePicker | `WDatePicker` |
| TimePicker | `WTimePicker` |
| TimeSelect | `WTimeSelect` |
| Form | `WForm` |
| Table | `WTable` |
| TableV2 / Virtualized Table | `WTableV2` |
| Card | `WCard` |
| Row | `WRow` |
| Col | `WCol` |
| Text | `WText` |
| Title | `WTitle` |
| Tag | `WTag` |
| Status | `WStatus` |
| Progress | `WProgress` |
| Icon | `WIcon` |
| List | `WList` |
| Space | `WSpace` |
| Divider | `WDivider` |
| Collapse | `WCollapse` |
| CollapseItem | `WCollapseItem` |
| Splitter | `WSplitter` |
| SplitterPanel | `WSplitterPanel` |
| Timeline | `WTimeline` |
| TimelineItem | `WTimelineItem` |
| Descriptions | `WDescriptions` |
| DescriptionsItem | `WDescriptionsItem` |
| FormItem | `WFormItem` |
| TableColumn | `WTableColumn` |

### WinDesignAI Components

Prefix: `Wi`

| Component | Name |
|-----------|------|
| RadioGroup | `WiRadioGroup` |
| CheckboxGroup | `WiCheckboxGroup` |
| Tag | `WiTag` |
| ListTableSelect | `WiListTableSelect` |

---

## Size Values

Common size property values:

| Value | Description |
|-------|-------------|
| `extra-large` | Extra large |
| `large` | Large |
| `default` | Default (medium) |
| `small` | Small |
| `mini` | Mini (extra small) |

---

## Type Values

### Button Types

| Value | Description |
|-------|-------------|
| `default` | Default button |
| `primary` | Primary action |
| `success` | Success state |
| `warning` | Warning state |
| `info` | Info state |
| `danger` | Danger state |
| `error` | Error state |
| `text` | Text button |

### Input Types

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

---

## Validation Checklist

Before submitting JSON, verify:

- [ ] `version: "v0.9"` present
- [ ] `createSurface` sent before other messages
- [ ] Component with `id: "root"` exists
- [ ] All components have `id` and `component` properties
- [ ] All `children`/`child` references point to existing IDs
- [ ] Button text uses `child` reference
- [ ] Data bindings use `{ "path": "..." }` format
- [ ] Events use `action.event.name` structure
- [ ] No inline nested components
- [ ] Valid component type names
