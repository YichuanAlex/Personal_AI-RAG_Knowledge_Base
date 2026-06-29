---
name: query-hospital-requirements
description: 根据医院/客户名称查询TFS需求，支持模糊匹配、跨集合查询、状态过滤，自动汇总统计
---

# 按医院查询需求

根据医院名称查询 TFS 需求，自动处理客户名称变体和跨集合分布。

## 执行流程（一步到位）

### 1. 生成客户名称变体并批量查询

根据用户输入的医院名称，自动生成可能的变体，对每个变体调用 `tfs_get_work_items_by_customer` 跨集合查询，然后汇总输出。

**变体生成规则**（按优先级依次生成，去重）：

| 用户输入 | 自动生成的变体 |
|---|---|
| XX医院 | XX医院、XX市XX医院、XX省XX医院 |
| XX市XX医院 | XX市XX医院、XX医院、XX省XX医院 |
| XX医科大学XX医院 | XX医科大学XX医院、XX医院、XX市XX医院 |

**通用规则**：
- 去掉"市"或加上"市"
- 去掉"省"或加上"省"  
- 去掉"大学"/"医科大学"前缀
- 保留原始输入作为第一个变体

**调用示例**（用户输入"白求恩医院"，生成3个变体，并行调用）：

```
mcp_call: tfs_get_work_items_by_customer(customerName="白求恩医院")
mcp_call: tfs_get_work_items_by_customer(customerName="白求恩国际和平医院")
mcp_call: tfs_get_work_items_by_customer(customerName="山西白求恩医院")
```

**不需要先做 WIQL 模糊搜索**：`tfs_get_work_items_by_customer` 是精确匹配但跨集合，直接对每个变体调用即可。精确匹配返回 0 的变体说明 TFS 中不存在该写法，直接忽略。

### 2. 汇总输出

汇总所有返回 totalCount > 0 的变体结果，输出格式：

```
### XX医院需求总览

| 客户名称（TFS实际写法） | 需求总数 | 集合分布 |
|---|---|---|
| XX市XX医院 | N | 集合A(n), 集合B(n) |
| XX医院 | N | 集合C(n) |

**合计：N 条需求**
```

返回 totalCount=0 的变体不展示。只有一个变体有结果时直接输出那一行，无需表格。

## 状态过滤

根据用户意图自动设置参数：

| 用户意图 | 参数 |
|---|---|
| 所有需求（默认） | 不设过滤 |
| 未关闭需求 | excludeStates="已关闭" |
| 已关闭需求 | stateIn="已关闭" |
| 进行中 | stateIn="活动,已分析" |

## MCP 调用规范

**只需用两个 MCP 工具，调用前必须先 mcp_help**：

1. **`tfs_tfs_get_work_items_by_customer`**（主力查询）
   - customerName：精确客户名称
   - stateIn / excludeStates：可选状态过滤
   - 多个变体时并行调用（batch）

2. **`tfs_tfs_custom_query`**（仅在需要查看具体需求列表时使用）
   - where：WIQL WHERE 条件
   - collection：集合名
   - fields：`[System.Id],[System.Title],[System.State],[Winning.Custom.Name],[Winning.Product.Name]`
   - top：最大 500

## 关键规则

1. **不做 WIQL 模糊搜索作为前置步骤**，直接用 `tfs_get_work_items_by_customer` 对变体并行查询
2. **变体去重**：相同字符串只调用一次
3. **totalCount=0 的变体直接忽略**，不展示
4. **汇总只输出有结果的变体**，格式简洁
5. **用户要看具体需求列表时**，再用 WIQL 查详情（第二步可选）
