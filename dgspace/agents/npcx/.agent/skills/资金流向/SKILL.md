---
name: 资金流向
description: "A股资金流向分析：主力净额（大单净额）与主买净额（主动买卖净额）的查询和计算。支持实时和历史数据。"
---

# 资金流向分析

用于查询 A 股个股的**主力净额**和**主买净额**，区分两个不同维度的资金流向指标。

## 核心概念

### 主力净额（大单净额）

**定义**：按订单金额大小区分的资金净流入。

```
主力净额 = (超大单买入额 + 大单买入额) - (超大单卖出额 + 大单卖出额)
```

- 超大单：单笔成交额 ≥ 100万元
- 大单：单笔成交额 20万~100万元
- 反映**大资金的净买卖方向**

### 主买净额（主动买卖净额）

**定义**：按成交发起方向区分的资金净流入。

```
主买净额 = 外盘成交额 - 内盘成交额
```

- 外盘（Outside）：买方主动发起的成交（以卖价成交）
- 内盘（Inside）：卖方主动发起的成交（以买价成交）
- 反映**市场主动买卖意愿**

### 两者关系

| 场景 | 主力净额 | 主买净额 | 含义 |
|------|---------|---------|------|
| 强势拉升 | + | + | 大单主动扫货 |
| 被动承接 | + | - | 大单挂单接盘，抛压仍大 |
| 主力出货 | - | + | 散户追涨，大单派发 |
| 恐慌抛售 | - | - | 大单主动砸盘 |

## 数据获取方法

### 1. 实时数据（当天最新）

使用 `tdx_quotes` 获取实时主力净额和主买净额：

```
工具：mcp__tdx-finance__tdx_quotes
参数：
  code: "300408"          # 股票代码（不含后缀）
  setcode: "0"            # 0=深市, 1=沪市, 2=北交所
  hasProInfo: "1"         # 必须
  hasCalcInfo: "1"        # 必须
  hasExtInfo: "1"         # 必须
  hasHQInfo: "1"          # 必须
  hasStatInfo: "1"        # 可选，获取多日汇总
  statParam: "5"          # 获取近5日统计
```

**关键字段解读**：

| 字段 | 含义 | 示例 |
|------|------|------|
| `ProInfo.InOut` | **主买净额**（外盘-内盘） | -408666624（即-4.09亿） |
| `ProInfo.InOutHB` | **主力净额**（大单净额） | 957153792（即9.57亿） |
| `StatInfo.Mainlx` | 主力净额（同 InOutHB） | 957153792 |
| `StatInfo.Zjlx` | 主买净额（同 InOut） | -408666624 |
| `StatInfo.Mainlx3day` | 近3日主力净额合计 | 1353105410 |
| `StatInfo.Mainlx5day` | 近5日主力净额合计 | 1551857660 |
| `StatInfo.Mainlx10day` | 近10日主力净额合计 | 2050871300 |
| `StatInfo.DDX` | 大单动向指标 | 0.386 |
| `StatInfo.DDY` | 大单差分指标 | 20.484 |
| `StatInfo.DDZ` | 大单差分增幅 | 0.394 |

### 2. 历史主买净额（指定日期）

使用 `tdx_indicator_select` 查询历史日期的主买净额：

```
工具：mcp__tdx-finance__tdx_indicator_select
参数：
  message: "三环集团5月27日主买净额"
```

返回格式：
```json
{
  "主力资金净流入额(主动买卖)(交易日:20260527)": "209321216.0000"
}
```

**注意**：这里返回的字段名虽然叫"主力资金净流入额"，但标注了"(主动买卖)"，实际是**主买净额**。

### 3. 历史主力净额明细（tushare）

使用 tushare `moneyflow` 获取大单明细拆分：

```
工具：mcp__tushareMcp__moneyflow
参数：
  ts_code: "300408.SZ"    # 股票代码（含后缀 .SZ/.SH/.BJ）
  start_date: "20260526"
  end_date: "20260528"
```

返回字段说明：

| 字段 | 含义 |
|------|------|
| `buy_elg_amount` | 超大单买入额（万元） |
| `sell_elg_amount` | 超大单卖出额（万元） |
| `buy_lg_amount` | 大单买入额（万元） |
| `sell_lg_amount` | 大单卖出额（万元） |
| `buy_md_amount` | 中单买入额（万元） |
| `sell_md_amount` | 中单卖出额（万元） |
| `buy_sm_amount` | 小单买入额（万元） |
| `sell_sm_amount` | 小单卖出额（万元） |
| `net_mf_amount` | 主力净额（万元）= 超大单+大单净额 |

**计算主力净额**：
```
主力净额 = (buy_elg_amount - sell_elg_amount) + (buy_lg_amount - sell_lg_amount)
         = net_mf_amount
```

## 使用流程

### 场景1：查今天的资金流向

```
1. 调用 tdx_quotes（参数如上）
2. 读取 ProInfo.InOut → 今天的主买净额
3. 读取 ProInfo.InOutHB → 今天的主力净额
4. 转换为亿元：值 / 100000000
```

### 场景2：查昨天/历史某天的资金流向

```
1. 主买净额：调用 tdx_indicator_select
   message: "{股票名}{M}月{D}日主买净额"
   
2. 主力净额：调用 tushare moneyflow
   start_date/end_date 设为目标日期
   读取 net_mf_amount 字段
```

### 场景3：批量对比多日数据

```
1. tushare moneyflow 设置 start_date/end_date 区间
2. 逐日读取 net_mf_amount → 每日主力净额
3. 逐日调用 tdx_indicator_select → 每日主买净额
4. 汇总制表对比
```

## 注意事项

1. **单位转换**：
   - tdx 返回值的单位是**元**，转亿元除以 1亿
   - tushare moneyflow 的 amount 字段单位是**万元**

2. **数据时效**：
   - tdx_quotes 只能获取最新交易日数据（盘中实时更新）
   - tushare moneyflow 收盘后更新，当天数据需次日查询
   - tdx_indicator_select 可查历史任意交易日

3. **主力净额 vs 主买净额 不要混淆**：
   - 主力净额看的是**订单大小**（大单 vs 小单）
   - 主买净额看的是**成交方向**（外盘 vs 内盘）
   - 两者可以背离，需结合分析

4. **setcode 判断**：
   - 6开头 → 沪市 setcode=1
   - 0/3开头 → 深市 setcode=0
   - 4/8开头 → 北交所 setcode=2
