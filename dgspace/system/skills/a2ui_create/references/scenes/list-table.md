# 列表表格 JSON 场景

## 选型

| 数据量 | 组件 |
| --- | --- |
| 常规 | `WTable` + `dataSource` |
| 大数据 | `WTableV2` + `dataSource` / `columnsSource` |

## 要点

- 列定义通过 `columnsSource` 或静态 children
- 单元格模板用 `@row.xxx` 作用域路径
- 操作列 `WButton` + `action.event`

```json
{
  "id": "table1",
  "component": "WTable",
  "border": true,
  "dataSource": "/list",
  "children": ["col_name", "col_action"]
}
```

详见 [protocol/recipes/data-display.md](../protocol/recipes/data-display.md)、[components/catalog.md](../components/catalog.md)。
