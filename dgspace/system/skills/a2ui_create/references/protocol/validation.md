# Validation Rules

Form validation rules can be defined at WForm or WFormItem level.

## Rule Structure

### Single Rule

```json
{
  "required": true,
  "message": "This field is required",
  "trigger": "blur",
  "min": 3,
  "max": 10,
  "pattern": "^[a-zA-Z]+$"
}
```

### Rule Properties

| Property | Type | Description |
|----------|------|-------------|
| `required` | boolean | Field is required |
| `message` | string | Error message |
| `trigger` | string | When to validate: `blur`, `change` |
| `min` | number | Minimum length/value |
| `max` | number | Maximum length/value |
| `pattern` | string | Regex pattern |
| `type` | string | Built-in type: `email`, `url`, `number` |
| `validator` | string/function | Custom validator |

---

## Defining Rules

### At WForm Level

```json
{
  "id": "form1",
  "component": "WForm",
  "rules": {
    "username": [
      { "required": true, "message": "Username is required", "trigger": "blur" },
      { "min": 3, "max": 20, "message": "Username must be 3-20 characters" }
    ],
    "email": [
      { "required": true, "message": "Email is required" },
      { "type": "email", "message": "Invalid email format" }
    ]
  },
  "children": ["formItem1", "formItem2"]
}
```

### At WFormItem Level

```json
{
  "id": "formItem1",
  "component": "WFormItem",
  "label": "Username",
  "prop": "username",
  "rules": [
    { "required": true, "message": "Username is required" }
  ],
  "children": ["input1"]
}
```

---

## Common Validation Patterns

### Required Field

```json
{ "required": true, "message": "This field is required", "trigger": "blur" }
```

### Length Constraints

```json
{ "min": 2, "max": 20, "message": "Must be 2-20 characters" }
```

### Email Validation

```json
{ "type": "email", "message": "Please enter a valid email address" }
```

### Phone Number (Chinese)

```json
{ "pattern": "^1[3-9]\\d{9}$", "message": "Invalid phone number" }
```

### URL Validation

```json
{ "type": "url", "message": "Please enter a valid URL" }
```

### Number Range

```json
{ "type": "number", "min": 0, "max": 100, "message": "Must be between 0 and 100" }
```

### Pattern Match

```json
{ "pattern": "^[a-zA-Z][a-zA-Z0-9_]*$", "message": "Must start with letter, contain only letters, numbers, underscores" }
```

---

## Complete Form Validation Example

```json
{
  "id": "form1",
  "component": "WForm",
  "labelPosition": "right",
  "labelWidth": "100px",
  "rules": {
    "name": [
      { "required": true, "message": "Name is required", "trigger": "blur" },
      { "min": 2, "max": 50, "message": "Name must be 2-50 characters" }
    ],
    "email": [
      { "required": true, "message": "Email is required", "trigger": "blur" },
      { "type": "email", "message": "Invalid email format" }
    ],
    "phone": [
      { "required": true, "message": "Phone is required" },
      { "pattern": "^1[3-9]\\d{9}$", "message": "Invalid phone number" }
    ],
    "password": [
      { "required": true, "message": "Password is required" },
      { "min": 8, "message": "Password must be at least 8 characters" },
      { "pattern": "^(?=.*[a-z])(?=.*[A-Z])(?=.*\\d).+$", "message": "Must contain uppercase, lowercase, and number" }
    ],
    "confirmPassword": [
      { "required": true, "message": "Please confirm password" }
    ],
    "age": [
      { "type": "number", "min": 18, "max": 120, "message": "Age must be 18-120" }
    ]
  },
  "children": ["formItem1", "formItem2", "formItem3", "formItem4", "formItem5", "formItem6"]
}
```

---

## Triggering Validation

### Automatic Validation

Set `validateForm: true` on submit button:

```json
{
  "id": "submitBtn",
  "component": "WButton",
  "type": "primary",
  "validateForm": true,
  "action": {
    "event": {
      "name": "submit",
      "api": { "url": "/api/submit" }
    }
  },
  "child": "submitBtnText"
}
```

When clicked:
1. Form validation runs first
2. If validation fails → show errors, prevent submission
3. If validation passes → trigger action event

### Validation Flow

```
User clicks button with validateForm: true
    ↓
WForm validates all fields
    ↓
┌─────────────────┬─────────────────┐
│ Validation FAIL │ Validation PASS │
├─────────────────┼─────────────────┤
│ Show errors     │ Trigger action  │
│ Block action    │ Submit form     │
└─────────────────┴─────────────────┘
```

---

## WFormItem Validation Properties

```json
{
  "id": "formItem1",
  "component": "WFormItem",
  "label": "Field",
  "prop": "fieldName",
  "required": true,
  "rules": [...],
  "error": "Custom error",
  "validateStatus": "error",
  "showMessage": true
}
```

| Property | Type | Description |
|----------|------|-------------|
| `required` | boolean | Show required asterisk |
| `rules` | array/object | Validation rules |
| `error` | string | Manual error message |
| `validateStatus` | string | Status: ``, `error`, `validating`, `success` |
| `showMessage` | boolean | Show error message (default: true) |
| `inlineMessage` | string/boolean | Inline error message |

---

## Validation Status

| Status | Description |
|--------|-------------|
| `""` | No validation |
| `validating` | Validation in progress |
| `error` | Validation failed |
| `success` | Validation passed |

---

## Best Practices

1. **Use `validateForm: true`** on submit buttons inside forms
2. **Set `trigger: "blur"`** for required fields
3. **Provide clear error messages** that explain what's expected
4. **Match `prop` with `modelValue.path`** for proper validation binding
5. **Group related validations** at WForm level for consistency
6. **Use built-in types** (`email`, `url`, `number`) when possible
