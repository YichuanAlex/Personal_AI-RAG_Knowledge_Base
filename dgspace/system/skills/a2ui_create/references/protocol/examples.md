# Examples

> ⚠️ 本页示例用的是**标准消息格式**（`version`+`createSurface`/`updateComponents` 包裹），那是**渲染器运行时消息格式**，不是 a2ui_create 落盘格式。
> **a2ui_create 落盘用简化格式**：`{surfaceId, catalogMeta, components}` 直接顶层，**无 `version`/`createSurface`/`updateComponents` 包裹**。参考 SKILL.md 顶层结构示例。
> 本页只取**组件结构与字段写法**参考，落盘时把 `updateComponents.components` 的内容提到顶层 `components`，并补 `catalogMeta`。

Complete examples demonstrating A2UI JSON generation patterns.

---

## Example 1: User Registration Form

### createSurface

```json
{
  "version": "v0.9",
  "createSurface": {
    "surfaceId": "form_demo",
    "catalogId": "https://a2ui.org/specification/v0_9/basic_catalog.json"
  }
}
```

### updateComponents

```json
{
  "version": "v0.9",
  "updateComponents": {
    "surfaceId": "form_demo",
    "components": [
      {
        "id": "root",
        "component": "WCard",
        "header": "User Registration",
        "children": ["form1"]
      },
      {
        "id": "form1",
        "component": "WForm",
        "labelPosition": "right",
        "labelWidth": "100px",
        "children": ["formItem1", "formItem2", "formItem3", "formItem4"]
      },
      {
        "id": "formItem1",
        "component": "WFormItem",
        "label": "Username",
        "prop": "username",
        "required": true,
        "children": ["input1"]
      },
      {
        "id": "input1",
        "component": "WInput",
        "modelValue": { "path": "/formData/username" },
        "placeholder": "Enter username",
        "clearable": true
      },
      {
        "id": "formItem2",
        "component": "WFormItem",
        "label": "Email",
        "prop": "email",
        "required": true,
        "children": ["input2"]
      },
      {
        "id": "input2",
        "component": "WInput",
        "modelValue": { "path": "/formData/email" },
        "placeholder": "Enter email",
        "type": "email"
      },
      {
        "id": "formItem3",
        "component": "WFormItem",
        "label": "Password",
        "prop": "password",
        "required": true,
        "children": ["input3"]
      },
      {
        "id": "input3",
        "component": "WInput",
        "modelValue": { "path": "/formData/password" },
        "placeholder": "Enter password",
        "type": "password",
        "showPassword": true
      },
      {
        "id": "formItem4",
        "component": "WFormItem",
        "children": ["btnRow"]
      },
      {
        "id": "btnRow",
        "component": "WRow",
        "justify": "center",
        "children": ["colBtn1", "colBtn2"]
      },
      {
        "id": "colBtn1",
        "component": "WCol",
        "span": 6,
        "children": ["submitBtn"]
      },
      {
        "id": "colBtn2",
        "component": "WCol",
        "span": 6,
        "children": ["resetBtn"]
      },
      {
        "id": "submitBtn",
        "component": "WButton",
        "type": "primary",
        "validateForm": true,
        "action": {
          "event": {
            "name": "submit",
            "desc": "Submit registration",
            "api": { "url": "/api/register", "method": "POST" }
          }
        },
        "child": "submitBtnText"
      },
      {
        "id": "submitBtnText",
        "component": "WText",
        "text": "Submit"
      },
      {
        "id": "resetBtn",
        "component": "WButton",
        "nativeType": "reset",
        "child": "resetBtnText"
      },
      {
        "id": "resetBtnText",
        "component": "WText",
        "text": "Reset"
      }
    ]
  }
}
```

---

## Example 2: Data Table

```json
{
  "version": "v0.9",
  "updateComponents": {
    "surfaceId": "table_demo",
    "components": [
      {
        "id": "root",
        "component": "WCard",
        "header": "User List",
        "children": ["table1"]
      },
      {
        "id": "table1",
        "component": "WTable",
        "dataSource": "/userList",
        "border": true,
        "stripe": true,
        "height": 400,
        "children": ["col1", "col2", "col3", "col4", "col5"]
      },
      {
        "id": "col1",
        "component": "WTableColumn",
        "type": "index",
        "label": "#",
        "width": 60
      },
      {
        "id": "col2",
        "component": "WTableColumn",
        "prop": "name",
        "label": "Name",
        "sortable": true
      },
      {
        "id": "col3",
        "component": "WTableColumn",
        "prop": "email",
        "label": "Email"
      },
      {
        "id": "col4",
        "component": "WTableColumn",
        "prop": "role",
        "label": "Role"
      },
      {
        "id": "col5",
        "component": "WTableColumn",
        "prop": "status",
        "label": "Status",
        "children": ["statusTag"]
      },
      {
        "id": "statusTag",
        "component": "WTag",
        "type": "success",
        "text": { "path": "@row.status" }
      }
    ]
  }
}
```

---

## Example 3: Search Form with Table

```json
{
  "version": "v0.9",
  "updateComponents": {
    "surfaceId": "search_demo",
    "components": [
      {
        "id": "root",
        "component": "WCard",
        "children": ["searchForm", "resultTable"]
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
        "label": "Keyword",
        "children": ["keywordInput"]
      },
      {
        "id": "keywordInput",
        "component": "WInput",
        "modelValue": { "path": "/searchParams/keyword" },
        "placeholder": "Search...",
        "clearable": true
      },
      {
        "id": "formItem2",
        "component": "WFormItem",
        "label": "Status",
        "children": ["statusSelect"]
      },
      {
        "id": "statusSelect",
        "component": "WiRadioGroup",
        "modelValue": { "path": "/searchParams/status" },
        "dataSource": "/statusOptions"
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
        "icon": "Search",
        "action": {
          "event": {
            "name": "search",
            "api": { "url": "/api/search", "method": "POST" }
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
        "id": "resultTable",
        "component": "WTable",
        "dataSource": "/searchResults",
        "border": true,
        "children": ["resultCol1", "resultCol2", "resultCol3"]
      },
      {
        "id": "resultCol1",
        "component": "WTableColumn",
        "prop": "title",
        "label": "Title"
      },
      {
        "id": "resultCol2",
        "component": "WTableColumn",
        "prop": "author",
        "label": "Author"
      },
      {
        "id": "resultCol3",
        "component": "WTableColumn",
        "prop": "date",
        "label": "Date"
      }
    ]
  }
}
```

---

## Example 4: Patient Info Card

```json
{
  "version": "v0.9",
  "updateComponents": {
    "surfaceId": "patient_info",
    "components": [
      {
        "id": "root",
        "component": "WCard",
        "header": "Patient Information",
        "children": ["infoRow", "detailCollapse"]
      },
      {
        "id": "infoRow",
        "component": "WRow",
        "gutter": 20,
        "children": ["avatarCol", "basicCol"]
      },
      {
        "id": "avatarCol",
        "component": "WCol",
        "span": 6,
        "children": ["avatar"]
      },
      {
        "id": "avatar",
        "component": "WIcon",
        "name": "User",
        "size": 80
      },
      {
        "id": "basicCol",
        "component": "WCol",
        "span": 18,
        "children": ["basicInfo"]
      },
      {
        "id": "basicInfo",
        "component": "WDescriptions",
        "column": 2,
        "border": true,
        "children": ["nameItem", "genderItem", "ageItem", "deptItem"]
      },
      {
        "id": "nameItem",
        "component": "WDescriptionsItem",
        "label": "Name",
        "children": ["nameText"]
      },
      {
        "id": "nameText",
        "component": "WText",
        "text": { "path": "/patient/name" }
      },
      {
        "id": "genderItem",
        "component": "WDescriptionsItem",
        "label": "Gender",
        "children": ["genderText"]
      },
      {
        "id": "genderText",
        "component": "WText",
        "text": { "path": "/patient/gender" }
      },
      {
        "id": "ageItem",
        "component": "WDescriptionsItem",
        "label": "Age",
        "children": ["ageText"]
      },
      {
        "id": "ageText",
        "component": "WText",
        "text": { "path": "/patient/age" }
      },
      {
        "id": "deptItem",
        "component": "WDescriptionsItem",
        "label": "Department",
        "children": ["deptText"]
      },
      {
        "id": "deptText",
        "component": "WText",
        "text": { "path": "/patient/department" }
      },
      {
        "id": "detailCollapse",
        "component": "WCollapse",
        "children": ["diagnosisItem", "historyItem"]
      },
      {
        "id": "diagnosisItem",
        "component": "WCollapseItem",
        "title": "Diagnosis",
        "name": "diagnosis",
        "children": ["diagnosisText"]
      },
      {
        "id": "diagnosisText",
        "component": "WText",
        "text": { "path": "/patient/diagnosis" }
      },
      {
        "id": "historyItem",
        "component": "WCollapseItem",
        "title": "Medical History",
        "name": "history",
        "children": ["historyText"]
      },
      {
        "id": "historyText",
        "component": "WText",
        "text": { "path": "/patient/history" }
      }
    ]
  }
}
```

---

## Example 5: Settings Form with Radio Groups

```json
{
  "version": "v0.9",
  "updateComponents": {
    "surfaceId": "settings",
    "components": [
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
        "children": ["themeItem", "langItem", "notifyItem", "btnItem"]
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
        "dataSource": "/themeOptions"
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
        "id": "btnItem",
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
  }
}
```

---

## Example 6: Complete CRUD Page

```json
{
  "version": "v0.9",
  "updateComponents": {
    "surfaceId": "crud_page",
    "components": [
      {
        "id": "root",
        "component": "WCard",
        "children": ["headerRow", "dataTable", "paginationRow"]
      },
      {
        "id": "headerRow",
        "component": "WRow",
        "justify": "space-between",
        "children": ["titleCol", "actionCol"]
      },
      {
        "id": "titleCol",
        "component": "WCol",
        "children": ["pageTitle"]
      },
      {
        "id": "pageTitle",
        "component": "WTitle",
        "text": "User Management",
        "level": 3
      },
      {
        "id": "actionCol",
        "component": "WCol",
        "children": ["addBtn"]
      },
      {
        "id": "addBtn",
        "component": "WButton",
        "type": "primary",
        "icon": "Plus",
        "action": {
          "event": {
            "name": "add",
            "actions": [
              { "type": "updateData", "path": "/dialogVisible", "value": true },
              { "type": "updateData", "path": "/editMode", "value": false }
            ]
          }
        },
        "child": "addBtnText"
      },
      {
        "id": "addBtnText",
        "component": "WText",
        "text": "Add User"
      },
      {
        "id": "dataTable",
        "component": "WTable",
        "dataSource": "/users",
        "border": true,
        "stripe": true,
        "children": ["indexCol", "nameCol", "emailCol", "roleCol", "statusCol", "actionCol2"]
      },
      {
        "id": "indexCol",
        "component": "WTableColumn",
        "type": "index",
        "label": "#",
        "width": 60
      },
      {
        "id": "nameCol",
        "component": "WTableColumn",
        "prop": "name",
        "label": "Name",
        "sortable": true
      },
      {
        "id": "emailCol",
        "component": "WTableColumn",
        "prop": "email",
        "label": "Email"
      },
      {
        "id": "roleCol",
        "component": "WTableColumn",
        "prop": "role",
        "label": "Role"
      },
      {
        "id": "statusCol",
        "component": "WTableColumn",
        "prop": "status",
        "label": "Status",
        "children": ["statusTag2"]
      },
      {
        "id": "statusTag2",
        "component": "WTag",
        "type": "success",
        "text": { "path": "@row.status" }
      },
      {
        "id": "actionCol2",
        "component": "WTableColumn",
        "label": "Actions",
        "width": 150,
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
        "icon": "Edit",
        "action": {
          "event": {
            "name": "edit",
            "context": [
              { "key": "userId", "value": { "path": "@row.id" } }
            ],
            "actions": [
              { "type": "updateData", "path": "/editMode", "value": true },
              { "type": "updateData", "path": "/dialogVisible", "value": true }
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
        "icon": "Delete",
        "action": {
          "event": {
            "name": "delete",
            "context": [
              { "key": "userId", "value": { "path": "@row.id" } }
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
      },
      {
        "id": "paginationRow",
        "component": "WRow",
        "justify": "end",
        "children": ["paginationCol"]
      },
      {
        "id": "paginationCol",
        "component": "WCol",
        "children": ["paginationInfo"]
      },
      {
        "id": "paginationInfo",
        "component": "WText",
        "text": "Total: 100 items"
      }
    ]
  }
}
```
