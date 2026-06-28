# Layout Components

Components for page layout and structure.

---

## WRow - Horizontal Layout

Arranges child components horizontally.

### Structure

```json
{
  "id": "row1",
  "component": "WRow",
  "gutter": 20,
  "justify": "start",
  "align": "middle",
  "children": ["col1", "col2"]
}
```

### Properties

| Property | Type | Default | Description |
|----------|------|---------|-------------|
| `gutter` | number | `0` | Grid spacing in pixels |
| `justify` | enum | `start` | Horizontal alignment |
| `align` | enum | - | Vertical alignment |
| `tag` | string | `div` | HTML tag |
| `children` | array | - | WCol component IDs |

### justify Values

| Value | Description |
|-------|-------------|
| `start` | Left aligned |
| `center` | Centered |
| `end` | Right aligned |
| `space-around` | Space around items |
| `space-between` | Space between items |
| `space-evenly` | Even spacing |

### align Values

| Value | Description |
|-------|-------------|
| `top` | Top aligned |
| `middle` | Middle aligned |
| `bottom` | Bottom aligned |

---

## WCol - Column Layout

Column container for use inside WRow.

### Structure

```json
{
  "id": "col1",
  "component": "WCol",
  "span": 12,
  "offset": 0,
  "push": 0,
  "pull": 0,
  "children": ["content1"]
}
```

### Properties

| Property | Type | Default | Description |
|----------|------|---------|-------------|
| `span` | number | `24` | Column width (1-24) |
| `offset` | number | `0` | Left offset columns |
| `push` | number | `0` | Move right by N columns |
| `pull` | number | `0` | Move left by N columns |
| `tag` | string | `div` | HTML tag |
| `children` | array | - | Child component IDs |

### Grid System

- Total width = 24 columns
- `span: 12` = 50% width
- `span: 8` = 33.3% width
- `span: 6` = 25% width

---

## WCard - Card Container

Container with card-like styling.

### Structure

```json
{
  "id": "card1",
  "component": "WCard",
  "header": "Card Title",
  "footer": "Card Footer",
  "shadow": "always",
  "interactive": false,
  "children": ["content1", "content2"]
}
```

### Properties

| Property | Type | Default | Description |
|----------|------|---------|-------------|
| `header` | string | - | Header text |
| `footer` | string | - | Footer text |
| `shadow` | enum | `always` | Shadow display |
| `interactive` | boolean | `false` | Enable hover effects |
| `bodyStyle` | object/string/array | - | Body CSS style |
| `headerClass` | string | - | Header CSS class |
| `bodyClass` | string | - | Body CSS class |
| `footerClass` | string | - | Footer CSS class |
| `children` | array | - | Child component IDs |

### shadow Values

| Value | Description |
|-------|-------------|
| `always` | Always show shadow |
| `hover` | Show on hover |
| `never` | Never show shadow |

---

## WSpace - Spacing

Adds consistent spacing between elements.

### Structure

```json
{
  "id": "space1",
  "component": "WSpace",
  "size": "default",
  "direction": "horizontal",
  "children": ["item1", "item2"]
}
```

### Properties

| Property | Type | Default | Description |
|----------|------|---------|-------------|
| `size` | enum/number | `default` | Spacing size |
| `direction` | enum | `horizontal` | Layout direction |
| `alignment` | string | - | Alignment |
| `wrap` | boolean | `true` | Wrap items |
| `fill` | boolean | `false` | Fill container |
| `children` | array | - | Child component IDs |

### size Values

| Value | Pixels |
|-------|--------|
| `mini` | 4px |
| `small` | 8px |
| `default` | 12px |
| `large` | 16px |

### direction Values

| Value | Description |
|-------|-------------|
| `horizontal` | Horizontal layout |
| `vertical` | Vertical layout |

---

## WCollapse - Collapse Panel

Expandable/collapsible content container.

### Structure

```json
{
  "id": "collapse1",
  "component": "WCollapse",
  "accordion": false,
  "children": ["item1", "item2"]
}
```

### Properties

| Property | Type | Default | Description |
|----------|------|---------|-------------|
| `accordion` | boolean | `false` | Only one panel open at a time |
| `modelValue` | array | - | Expanded panel names |
| `children` | array | - | WCollapseItem component IDs |

---

## WCollapseItem - Collapse Item

Individual collapsible section.

### Structure

```json
{
  "id": "item1",
  "component": "WCollapseItem",
  "title": "Section Title",
  "name": "section1",
  "disabled": false,
  "children": ["content1"]
}
```

### Properties

| Property | Type | Default | Description |
|----------|------|---------|-------------|
| `title` | string | - | Panel title |
| `name` | string | - | Panel identifier |
| `disabled` | boolean | `false` | Disable panel |
| `children` | array | - | Child component IDs |

---

## WSplitter - Split Panel

Resizable split layout container. Requires explicit height on the splitter or parent.

### Structure

```json
{
  "id": "splitter1",
  "component": "WSplitter",
  "layout": "horizontal",
  "style": { "height": "400px" },
  "children": ["panel_left", "panel_right"]
}
```

### Properties

| Property | Type | Default | Description |
|----------|------|---------|-------------|
| `layout` | enum | `horizontal` | `horizontal` or `vertical` |
| `lazy` | boolean | `false` | Lazy update while dragging |
| `children` | array | - | WSplitterPanel component IDs |
| `action` | object | - | Event on resize-end or collapse |

---

## WSplitterPanel - Split Panel Item

Individual panel inside WSplitter.

### Structure

```json
{
  "id": "panel_left",
  "component": "WSplitterPanel",
  "size": "30%",
  "min": "20%",
  "collapsible": true,
  "children": ["content1"]
}
```

### Properties

| Property | Type | Default | Description |
|----------|------|---------|-------------|
| `size` | string/number | - | Initial panel size |
| `min` / `max` | string/number | - | Min/max size constraints |
| `title` | string | - | Panel title |
| `resizable` | boolean | `true` | Allow resize |
| `collapsible` | boolean | `false` | Allow collapse |
| `children` | array | - | Child component IDs |

---

## WDescriptions - Description List

Displays key-value pairs in a structured format.

### Structure

```json
{
  "id": "desc1",
  "component": "WDescriptions",
  "title": "User Info",
  "column": 3,
  "border": true,
  "children": ["item1", "item2", "item3"]
}
```

### Properties

| Property | Type | Default | Description |
|----------|------|---------|-------------|
| `title` | string | - | Title text |
| `column` | number | `3` | Number of columns |
| `border` | boolean | `false` | Show borders |
| `size` | enum | - | Size |
| `labelPosition` | enum | `left` | Label position |
| `children` | array | - | WDescriptionsItem IDs |

---

## WDescriptionsItem - Description Item

Individual key-value pair in WDescriptions.

### Structure

```json
{
  "id": "item1",
  "component": "WDescriptionsItem",
  "label": "Name",
  "span": 1,
  "children": ["valueText"]
}
```

### Properties

| Property | Type | Default | Description |
|----------|------|---------|-------------|
| `label` | string | - | Label text |
| `span` | number | `1` | Column span |
| `width` | string/number | - | Label width |
| `className` | string | - | CSS class |
| `children` | array | - | Child component IDs |

---

## Layout Example

```json
[
  {
    "id": "root",
    "component": "WCard",
    "header": "Dashboard",
    "children": ["mainRow"]
  },
  {
    "id": "mainRow",
    "component": "WRow",
    "gutter": 20,
    "children": ["leftCol", "rightCol"]
  },
  {
    "id": "leftCol",
    "component": "WCol",
    "span": 16,
    "children": ["contentCard"]
  },
  {
    "id": "rightCol",
    "component": "WCol",
    "span": 8,
    "children": ["sideCard"]
  },
  {
    "id": "contentCard",
    "component": "WCard",
    "header": "Content",
    "children": ["contentText"]
  },
  {
    "id": "sideCard",
    "component": "WCard",
    "header": "Sidebar",
    "children": ["sideText"]
  },
  {
    "id": "contentText",
    "component": "WText",
    "text": "Main content area"
  },
  {
    "id": "sideText",
    "component": "WText",
    "text": "Sidebar content"
  }
]
```
