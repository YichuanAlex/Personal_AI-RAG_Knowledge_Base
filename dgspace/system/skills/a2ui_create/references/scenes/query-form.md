# 查询表单 JSON 场景

> ⚠️ 下方"消息示例"用的是**标准消息格式**（`version`+`updateComponents` 包裹），那是渲染器运行时消息格式。**a2ui_create 落盘用简化格式**（`{surfaceId, catalogMeta, components}` 直接顶层，无 `version`/`updateComponents` 包裹）。参考 SKILL.md 顶层结构示例。本页只取**组件结构骨架**参考，落盘时去掉 `version`/`updateComponents` 包裹。

扁平组件列表 + `updateDataModel` 绑定查询字段。

## 结构示意

```
root (WCard)
└ row (WRow)
    ├ col1 → form-item → WInput (path: /query.keyword)
    ├ col2 → form-item → WSelect (path: /query.status, dataSource: /options/status)
    └ col3 → WButton(查询) + WButton(重置)
```

## 消息示例

```json
{"version":"v0.9","createSurface":{"surfaceId":"main","catalogId":"https://a2ui.org/specification/v0_9/basic_catalog.json"}}
```

```json
{
  "version": "v0.9",
  "updateComponents": {
    "surfaceId": "main",
    "components": [
      {"id":"root","component":"WCard","children":["row1"]},
      {"id":"row1","component":"WRow","gutter":16,"children":["col1","col2"]},
      {"id":"col1","component":"WCol","span":6,"children":["input1"]},
      {"id":"input1","component":"WInput","placeholder":"请输入","modelValue":{"path":"/query.keyword"}},
      {"id":"col2","component":"WCol","span":6,"children":["btn1"]},
      {"id":"btn1","component":"WButton","type":"primary","child":"btn1_text","action":{"event":{"name":"search","type":"click"}}},
      {"id":"btn1_text","component":"Text","text":"查询","variant":"body"}
    ]
  }
}
```

查询区布局与 label 对齐等视觉规则见 **win-design-next-vue** Skill 的 `design-patterns/form.md`（JSON 中由 `WForm` 的 `labelPosition` 等属性表达）。

完整示例见 [protocol/examples.md](../protocol/examples.md)。
