---
name: query-hospital-requirements
description: 根据医院/客户名称查询TFS需求，支持模糊匹配、跨集合查询、状态过滤，自动汇总统计
---

# 按医院查询需求

# 按医院查询需求

根据医院名称（客户名称）查询 TFS 中的需求工作项，自动处理客户名称变体、跨集合分布和状态统计。

## 使用场景

用户说"查XX医院的需求"、"XX医院有多少需求"、"XX医院未关闭的需求"等，触发本技能。

## 执行流程

### 第一步：模糊搜索确认客户名称

TFS 中客户名称（`Winning.Custom.Name`）可能有多种写法，必须先模糊搜索确认实际写法。

**工具**：`tfs_custom_query`（WIQL 模糊搜索）

**WIQL 条件**：
```
[Winning.Custom.Name] CONTAINS '关键词'
```

**操作**：在 WINNING-6.0（主集合）执行模糊搜索，从返回结果中提取所有不同的 `Winning.Custom.Name` 值，确认客户名称的实际写法。

**常见变体自动补全规则**：
- 加"市"：如"天津口腔医院" → 同时试"天津市口腔医院"
- 加"医科大学"：如"天津口腔医院" → 同时试"天津医科大学口腔医院"
- 去后缀：如"天津市口腔医院" → 同时试"天津口腔"
- 加"省"：如"湖南人民医院" → 同时试"湖南省人民医院"

**关键 Pitfall**：不可直接用 `tfs_get_work_items_by_customer` 精确匹配，差一个字就返回 0 条。必须先模糊搜索。

### 第二步：精确查询各客户名称变体

对第一步确认的每个客户名称变体，分别调用 `tfs_get_work_items_by_customer` 跨集合查询。

**工具**：`tfs_get_work_items_by_customer`

**参数**：
- `customerName`：第一步确认的精确客户名称（每个变体分别调用）
- `stateIn`：用户指定了状态过滤时传入（如"已建议,活动,已分析,已解决"）
- `excludeStates`：用户要排除"已关闭"时传入（如"已关闭"）

### 第三步：汇总统计并输出

将所有变体的查询结果汇总，输出以下信息：

1. **各客户名称变体的需求数量**（含集合分布）
2. **状态分布统计**（已建议/活动/已分析/已解决/已关闭 各多少）
3. **总计需求数**

**输出格式**：

```
### XX医院需求总览

| 客户名称（TFS实际写法） | 需求总数 | 集合分布 |
|---|---|---|
| XX市XX医院 | N | 集合A(n), 集合B(n) |
| XX医院 | N | 集合C(n) |

**状态分布**：
- 已建议：N
- 活动：N
- 已分析：N
- 已解决：N
- 已关闭：N

**合计：N 条需求**
```

## 状态过滤规则

| 用户意图 | 参数设置 |
|---|---|
| 所有需求 | 不设 stateIn / excludeStates |
| 未关闭需求 | excludeStates="已关闭" |
| 已关闭需求 | stateIn="已关闭" |
| 进行中需求 | stateIn="活动,已分析" |
| 待处理需求 | stateIn="已建议" |
| 已解决需求 | stateIn="已解决" |

## MCP 工具调用规范

1. **调用前必须先 `mcp_help`** 确认 inputSchema
2. `tfs_custom_query` 参数：
   - `where`：WIQL WHERE 条件字符串
   - `collection`：集合名称（如 WINNING-6.0）
   - `fields`：返回字段，如 `[System.Id],[System.Title],[System.State],[Winning.Custom.Name]`
   - `top`：返回数量，默认 200
3. `tfs_get_work_items_by_customer` 参数：
   - `customerName`：精确客户名称（必须与 TFS 中完全一致）
   - `stateIn` / `excludeStates`：可选状态过滤
   - `outputDir`：可选 CSV 导出目录

## 注意事项

1. 模糊搜索只在主集合（WINNING-6.0）执行即可，因为主集合覆盖面最广
2. `tfs_get_work_items_by_customer` 自身跨集合，无需逐集合调用
3. 客户名称有多个变体时，必须分别查询每个变体，结果汇总后输出
4. 不要只查一个变体就结束，否则会遗漏大量需求
5. 查询结果导出的 CSV 文件路径可告知用户，方便进一步分析
