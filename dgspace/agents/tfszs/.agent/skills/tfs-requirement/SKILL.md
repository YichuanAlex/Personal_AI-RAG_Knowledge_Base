---
name: tfs-requirement
description: Use when 创建、查重、分析、流转、拆分、指派、关闭TFS需求，处理支持单，或检查违规需求 — 任何需求操作场景
keywords: [需求, 需求管理, 需求创建, 需求查重, 需求分析, 需求拆分, 需求指派, 需求关闭, 需求流转, 支持单, 违规需求, 需求状态, 需求生命周期, requirement]
requires_tools: [mcp__tfs2018]
---

# TFS 需求全生命周期管理

## 概述

本技能聚合了原 `tfs-requirement-*`、`tfs-support-*`、`tfs-auto-close-wrong-demands`、`tfs-status-to-analyzed`、`tfs-assign-requirement`、`tfs-demand-*`、`tfs-req-*` 等约 28 个碎片技能，统一为"需求全生命周期"一个入口。用户只需描述意图，AI 自动判断执行哪个子流程。

## 执行方式

```
/tfs-requirement <子流程> <参数>
```

**子流程**：
- `创建` — 创建新需求
- `查重` — 查询重复需求
- `分析` — 需求分析（AI 分析占 100%）
- `拆分` — 拆分需求为子任务
- `指派` — 指派需求给人员
- `流转 <目标状态>` — 状态流转（如 `流转 已分析`）
- `关闭` — 关闭支持单
- `违规检查` — 违规需求检查与自动关闭
- `信息 <需求ID>` — 查看需求详情

示例：
- `/tfs-requirement 分析 1569856`
- `/tfs-requirement 关闭 1580146 完成开发和测试`
- `/tfs-requirement 查重 1569856`
- `/tfs-requirement 违规检查`
- `/tfs-requirement 流转 已分析 1569856`

未指定子流程时，AI 根据需求当前状态推断下一步操作。

---

## TFS 需求字段映射表

```
中文标签           referenceName                    说明
───────────────  ───────────────────────────────  ──────────────
标题              System.Title                     需求标题
状态              System.State                     已建议/活动/已分析/已解决/已关闭
指派给            System.AssignedTo                WINNING\账号格式
需求类型          Microsoft.VSTS.CMMI.RequirementType  功能性的/支持单/接口等
软质分类          Winning.Demand.Classify          1-N分类
需要测试          Microsoft.VSTS.CMMI.RequiresTest  需要测试/不需要测试
产品分类          RaD.Center                       WiNEX HIS等
产品名称          Winning.Product.Name             如"02 智能自助服务系统"
模块名称          Winning.Module.name              模块归属
客户名称          Winning.Custom.Name              实施客户
需求人            Demand.People                    提出人
开发负责人        Winning.Dev.Leader               如 cjt(陈敬同)
产品负责人        Winning.Prod.Leader              产品负责人
测试负责人        Winning.Test.Leader              测试负责人
实施名            Pmis.User.Name                   如 z_kh(赵克涵)
实施邮箱          Pmis.User                       如 z_kh@winning.com.cn
实施电话          Pmis.User.Tel                    联系电话
期望日期          Demand.Expected.date             期望完成日期
开始日期          Microsoft.VSTS.Scheduling.StartDate
提交测试日期      Demand.Acceptance.DateTime
交付时间          Microsoft.VSTS.Scheduling.FinishDate
初始估计          Microsoft.VSTS.Scheduling.OriginalEstimate
专业              Microsoft.VSTS.Common.Discipline
需求评审          Microsoft.VSTS.Common.RequirementReview
需求自测          Microsoft.VSTS.Common.RequirementTest
标签              System.Tags                     分号+空格分隔
```

---

## 子流程详解

### 1. 需求分析（流转到已分析）

**操作步骤**：
1. 获取需求信息：`tfs_get_workitem(id=<需求ID>)`
2. 打标签 `[AI分析占100%]`（已有则跳过）：`tfs_add_tags(id=<需求ID>, tags=["AI分析占100%"])`
3. 状态改为 `已分析`：`tfs_change_state(id=<需求ID>, state="已分析")`
4. 创建分析子任务：
   - `tfs_create_workitem(type="task", title="【分析】{需求标题}", parent=<需求ID>)`
   - 子任务标签 `[AI分析占100%]`，专业=分析，初始估时=1
   - 子任务自动流转：已建议→活动→已解决→已关闭
5. 指派给 `Winning.Dev.Leader`（为空则跳过）
6. 完成日期为空→默认当前+7天

### 2. 支持单关闭

**前置校验**：
- 工作项类型必须是"需求"
- 期望日期校验：为空→跳过；<当前时间→终止；>=当前时间→继续

**字段修改规则**（条件→目标值）：
```
类型              ≠支持单 → 支持单
软质分类          ≠6.后端支持 → 6.后端支持
需要测试          ≠不需要测试 → 不需要测试
产品分类          ≠WiNEX HIS → WiNEX HIS
产品名称          空 → WiNEX HIS-公共
模块名称          空 → 00、HIS公共
需求评审          =未评审 → 无需评审
需求自测          =未自测 → 自测通过
开始时间          空 → 当前-1天
专业              ≠环境搭建/现场支持 → 环境搭建/现场支持
初始估计          空 → 3（任务）
```

**提交测试日期/交付时间逻辑**：
- 期望日期 > 当前+1天 → 当前+1天 00:00
- 期望日期 <= 当前+1天 → 期望日期-10分钟
- 期望日期为空 → 当前+1天 00:00

**状态流转顺序**：
- 任务先流转：已建议→活动→已解决→已关闭
- 需求后流转：已建议→活动→已分析→已解决→已关闭
- 流转到已解决必须同时填 FinishDate

**禁止操作**：不打标签、不设置 RemainingWork/CompletedWork

### 3. 需求查重

**查重维度与权重**：
- 标题关键词重叠（权重0.4）
- 需求分析/描述相似度（权重0.3）
- 标签/客户/类型元数据（权重0.3）

**重复判定阈值**：
- 核心词汇重叠 > 70% + 同客户 + 同功能模块 → 高置信度（建议合并）
- 50%-70% + 相似描述 → 中置信度（需确认）
- 30%-50% → 低置信度（仅供参考）

**排除词**：优化、改造、升级、新增

### 4. 违规需求检查

**四步流程**：
1. WIQL 查询获取"已建议"状态需求
2. 产品名称智能修正（关键词→产品映射）
3. 产品规则指派（02/10→liu_j(刘剑)）
4. 违规检查并直接关闭

**违规判定**（必须同时满足）：
- 日期违规：期望日期-创建日期<=1天 OR 期望日期<=当天
- 产品白名单：只检查 02 智能自助服务系统、10 自助机接口

**关闭后字段**：
- State=已关闭, Reason=错误登记（现场提交错误）
- AssignedTo=产品规则指定 > 实施名 > wuxy(武兴亚)
- FinishDate=当前日期, Tags+=AI检查
- Description追加说明文字

**产品名称修正规则**：
```
关键词                           修正为
───────────────────────────────  ──────────────────
排班大屏/全院信息发布              17 全院信息发布
住院服务                          19 住院服务
扫码付/一码付/对账/卫宁付          13 扫码付接口
三方自助机                        10 自助机接口
住院准备/入院准备/预入院           14 住院准备中心
银医通                            02 智能自助服务系统
```

### 5. 需求状态流转规则

**需求状态链**：已建议→活动→已分析→已解决→已关闭

**关键 Pitfall**：
- 只有"活动"可切到"已解决"；"已建议"/"已关闭"必须先切回"活动"再切"已解决"
- 需求切已解决必须同时填 FinishDate
- 关闭需求前必须先关闭所有子任务
- Winning.Demand.Classify 为空导致关闭失败时，先设置 RequirementType 为有效值（如"功能性的"），分类会自动同步

**任务状态链**：已建议→活动→已解决→已关闭

**任务关闭规则**：
- 有变更集→正常关闭
- 无变更集→先将专业改为"环境搭建/现场支持"，再关闭

---

## MCP 工具调用

所有操作通过智能体已内置的 TFS MCP 工具直接执行，无需外部脚本：

| MCP 工具 | 用途 |
|---------|------|
| `tfs_get_workitem` | 获取需求详情 |
| `tfs_get_work_items` | 批量获取 |
| `tfs_create_workitem` | 创建需求/任务 |
| `tfs_update_workitem` | 更新字段 |
| `tfs_change_state` | 状态流转 |
| `tfs_add_tags` | 打标签 |
| `tfs_assign` | 指派 |
| `tfs_get_relations` | 获取关联关系 |
| `tfs_query_wiql` | WIQL 查询 |
| `tfs_search_work_items` | 搜索 |
| `tfs_add_comment` | 添加注释 |
| `tfs_get_work_items_by_customer` | 按客户查询 |
| `tfs_get_work_item_commits` | 获取需求关联提交 |

---

## 按客户名称查询需求策略

用户按客户名称查询需求时（如"查XX医院所有需求/未关闭需求"），必须遵循以下策略：

### 客户名称模糊匹配

`tfs_get_work_items_by_customer(customerName)` 是**精确匹配** `Winning.Custom.Name` 字段，差一个字就返回 0 条。TFS 中客户名称可能有多种写法（如"天津市口腔医院" vs "天津口腔医院"、"天津医科大学口腔医院"），因此：

1. **优先用 WIQL `CONTAINS` 模糊搜索**：`tfs_custom_query(where="[Winning.Custom.Name] CONTAINS '关键词'", collection="集合名")`
2. **精确匹配仅用于确认**：先用模糊搜索找到实际客户名称，再用 `tfs_get_work_items_by_customer` 精确查询
3. **常见变体自动补全**：如果用户输入"XX医院"，自动尝试以下变体：
   - 加"市"：如"天津口腔医院" → 同时试"天津市口腔医院"
   - 加"医科大学"：如"天津口腔医院" → 同时试"天津医科大学口腔医院"
   - 去后缀：如"天津市口腔医院" → 同时试"天津口腔"

### 跨集合查询

TFS 有多个集合，需求可能分布在不同集合中（如 WINNING-6.0、WN_HIS、WN_TJ 等）。按客户查询时：

1. **`tfs_get_work_items_by_customer` 本身跨集合**，但精确匹配可能遗漏
2. **WIQL 查询默认只在指定集合执行**，必须逐集合查询或指定 `collection` 参数
3. **推荐流程**：
   - 第一步：`tfs_custom_query` 在 WINNING-6.0（主集合）模糊搜索，确认客户名称实际写法
   - 第二步：根据第一步结果，用精确客户名称调用 `tfs_get_work_items_by_customer` 跨集合查询
   - 第三步：如果第二步仍遗漏，在其他重要集合（WN_HIS、WN_TJ、WN_CQ 等）用 WIQL 补查

### 状态过滤

- **未关闭需求**：WIQL 条件加 `[System.State] <> '已关闭'`，或 `excludeStates="已关闭"`
- **已关闭需求**：`stateIn="已关闭"`，或 WIQL `[System.State] = '已关闭'`
- **未关闭 = 已建议 + 活动 + 已分析 + 已解决 + 已验证**（TFS 中已解决和已验证不算"已关闭"）

### MCP 工具调用规范

调用 MCP 工具前**必须先调用 `mcp_help`** 确认 inputSchema，再执行 `mcp_call`。批量调用（batch）中每个 `mcp_call` 前必须已有对应 `mcp_help`，否则会报错。

---

## 注意事项

1. 所有状态流转必须按链路顺序逐步执行，不可跳步
2. 软质分类必须单独优先设置（TFS 规则要求状态流转前必须有值）
3. 期望日期已过期时终止操作，提示用户手动处理
4. 违规检查只针对白名单产品（02/10），其他产品不受影响
5. 关闭需求前确保所有子任务已关闭
6. 按客户名称查询时必须先模糊搜索确认实际客户名称，不可直接精确匹配
7. 跨集合查询时必须在关键集合中分别执行 WIQL，不可只查默认集合
8. MCP 工具调用前必须先 mcp_help，batch 中也不例外
