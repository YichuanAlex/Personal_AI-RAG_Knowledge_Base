---
name: tfs-dev-workflow
description: Use when 开发TFS HIS需求(拉基线→拆仓→建分支→编码→提交→建PR)、批量黑灯自治开发、或Bug修复流程 — 任何需求开发场景
keywords: [开发, 流水线, HIS, 需求开发, 拆仓, 建分支, 提交, PR, 黑灯, darklight, 开发流程, pipeline, workflow]
requires_tools: [mcp__tfs2018]
---

# TFS HIS 需求开发流水线

## 概述

本技能聚合了原 `tfs-his-workflow`、`tfs-requirement-development-dev`、tfs 需求分析等约 20 个碎片技能，统一为"HIS 开发流水线"一个入口。覆盖从拉取需求到提交推送的全流程，支持黑灯批量自治开发模式。

## 执行方式

```
/tfs-dev-workflow <子流程> <参数>
```

**子流程**：
- `流水线 <需求ID>` — 全流程编排（A→B→E→G→I→J）
- `黑灯 [需求ID列表]` — 黑灯批量自治开发
- `基线 <需求ID>` — 仅执行基线准备(A)
- `拆仓 <需求ID>` — 仅执行拆仓(B)
- `提交 <需求ID>` — 仅执行提交推送(I)
- `信息 <需求ID>` — 查看流水线状态

示例：
- `/tfs-dev-workflow 流水线 1569856`
- `/tfs-dev-workflow 黑灯`
- `/tfs-dev-workflow 黑灯 1569856,1580146`
- `/tfs-dev-workflow 拆仓 1569856`

---

## 流水线节点定义

```
prep:     A → B → E → G  （默认在 G 中断，交给开发者编码）
delivery: pre-I? → I(commit-push) → post-I? → H?(可选UI自测) → J(建PR) → L?(评审) → K?(排队)
```

| 节点 | 职责 | 关键操作 |
|:----:|------|---------|
| **A** | 需求/Bug + 各仓基线 | 读需求详情、客户覆盖、基线分支 |
| **B** | 拆仓 | 需求标题+分析 → 拆解到哪些仓库 |
| **E** | 开发任务 + 远端分支 | 建子任务、建 feature 分支、本地检出 |
| **G** | 编码交接 | 输出代码改动计划，交给开发者 |
| **pre-I** | 提交前检查 | Java SQL审计（暂存区含.java时强制） |
| **I** | 提交推送 | git add → commit → push，打AI编程标签 |
| **post-I** | 推送后提示 | 询问是否UI自测 |
| **H** | UI自测（可选） | webapp-testing验证 |
| **J** | 建PR | 创建Pull Request |
| **L** | 评审 | PR评审 |
| **K** | 排队 | 推送到sr-rc分支排队 |

---

## 迭代与基线规则

**定义态（0225）vs 现场交付**：

```
概念              迭代示例                  基线示例                            何时用
────────────────  ──────────────────────   ───────────────────────────────────  ──────────
定义态(0225)      6.0.2502.25.his          branch-from/V6.0-20250225-it        默认基线
现场交付          6.0.2412.15.his+丽水     feature/branch-from/V6.0-20241215-it 客户override
```

**客户Override规则**：
- 丽水、重儿（重医）、泰康（除仙林）等在**现场迭代**上走 override
- 泰康：迭代 6.0.2403.15.his → TAIKANG/TAIKANG2.0
- 泰康仙林：在 `customerNameExcludesAny` 中排除
- 本地长期停在定义态分支时，跑现场需求前必须以 A 的 `baseBranchByRepo` 检出

**节点 A 获取的关键信息**：
- 需求标题 + 需求分析 + 子任务描述
- `Winning.Custom.Name` → `_customerOverrides` 解析
- 各仓基线分支 `baseBranchByRepo`

---

## Agent 编排骨架（必守）

G 之前必须按顺序执行，避免错仓：

```
顺序   动作                    说明
────   ──────────────────────  ──────────────────────────────────
1      A                       读需求详情、客户Override、基线分支
2      子任务/后端任务          优先读已解决后端任务的描述（API路径、字段）
3      B                       以B输出为准，勿用IDE当前打开文件猜仓库
4      E                       仅对B/A确认的仓建分支
5      编码                    grep 新需求专有词零命中≤1次即可，勿反复扫
```

---

## 提交前门禁

### Java SQL 审计（pre-I，强制）

```
触发条件：git diff --cached 含任一 .java 文件
执行：java-sql-audit 检查 SQL 注入风险
结果：Critical/High未解决 → 阻断提交
      通过 → --javaSqlAuditPassed 1 续跑
无Java暂存 → 跳过，直接进入I
```

### 改动量防护（pre-I）

```
默认上限：max_files=20, max_insertions=500
超限 → 打标签"改动量超限"，提示用户确认
用户可 --changeLimits 覆盖阈值
```

### 需求校验（pre-I，非黑灯）

```
读取需求分析 → 对照改动内容校验
输出 .verify-status
fail → 阻断I
pass → --reqVerifyPassed 1
```

---

## Bug 修复特殊流程

```
--bug 1 开启Bug模式
bugfix/<Bug号> 分支命名
I 打标在Bug本体
G 后编码前须 systematic-debugging（根因调查Phase 1-3）
改代码前完成根因调查并书面结论
禁止未验证根因的症状补丁
```

---

## 黑灯模式（批量自治开发）

**做什么**：批量低人工干预地把「黑灯待开发」需求开发到提交推送（节点I）即止。

**入口**：用户调用 `/tfs-dev-workflow 黑灯`

**不传需求ID** → WIQL查询：指派给我 + 含「黑灯待开发」标签 + 不含「排队中」 + 类型=需求/任务/Bug + 未关闭

**传需求ID** → 拉取详情后自动判定类型：

```
类型      处理方式
────────  ──────────────────────────────────────────
需求      现有流程 --requirement <需求号>
任务      解析父需求；标题含"后端"→后端仓；含"前端"→前端；两者→全栈；均未明确→默认仅前端
Bug       --bug 1 走Bug流程；编码前须systematic-debugging
```

**Agent编排（严格串行·硬性要求）**：

```
⚠️ 一次只派发一个需求，必须等完成后再派发下一个。禁止并发。

步   阶段            动作
───  ──────────────  ──────────────────────────────────────────
1    基线准备         A拉取→B拆解→布局判定→全量B.repos基线对齐
2    代码分析         只读（Read/Grep）；isolated工作区仅读analysisRoot
3    开发准备         E建远端分支 + G交接（planOnlyCheckout，不实际checkout feature）
4    本地检出分支     执行G的localCheckoutPlan。⚠️ 未检出前不得改码
5    代码改动         确认当前分支==featureBranch后再实现
6    提交             git add → commit → push（跑到I即止）
7    写报告           组装报告数据，写报告文件
8    换标签           +黑灯开发 / -黑灯待开发
9    回报             done/blocked/skipped + reportPath + commitMessage
```

**决策与防护**：
- 需确认 → 最优默认执行（--autoDev/--silentDev）
- 确定不了 → blocked（基线无法解析/对齐失败/需人工选仓/跨迭代读码/java-sql-audit Critical）
- 超时/卡死 → skipped（单需求20min软超时、单步5min无进展、每需求最多1次重试）
- 标签交换时机：仅I成功且报告已写才交换
- 防死循环：候选清单只快照一次，已done/blocked/skipped的需求不得再次派发

**报告必含明细**：
- 需求分析（B的demandAnalysisPlain与要点）
- 实现逻辑（需求点→改动映射：point/approach/files/note）
- 改动文件明细（repo/path/note/changes）

---

## 需求分析（流转到已分析）

**操作步骤**：
1. 获取需求信息：`tfs_get_workitem(id=<需求ID>)`
2. 打标签 `[AI分析占100%]`：`tfs_add_tags(id=<需求ID>, tags=["AI分析占100%"])`
3. 状态改为已分析：`tfs_change_state(id=<需求ID>, state="已分析")`
4. 创建分析子任务：
   - `tfs_create_workitem(type="task", title="【分析】{需求标题}", parent=<需求ID>)`
   - 子任务标签 `[AI分析占100%]`，专业=分析，初始估时=1
   - 子任务流转：已建议→活动→已解决→已关闭
5. 指派给 Winning.Dev.Leader（为空则跳过）
6. 完成日期为空→默认当前+7天

---

## 需求状态流转规则

```
需求状态链：已建议→活动→已分析→已解决→已关闭
任务状态链：已建议→活动→已解决→已关闭

关键Pitfall：
- 只有"活动"可切到"已解决"；"已建议"/"已关闭"须先切回"活动"
- 需求切已解决必须同时填FinishDate
- 关闭需求前必须先关闭所有子任务
- Winning.Demand.Classify为空导致关闭失败时，先设RequirementType为有效值
- 软质分类必须单独优先设置（TFS规则要求流转前必须有值）
```

---

## MCP 工具调用

| MCP 工具 | 用途 |
|---------|------|
| `tfs_get_workitem` | 获取需求详情 |
| `tfs_get_work_items` | 批量获取 |
| `tfs_create_workitem` | 创建任务 |
| `tfs_update_workitem` | 更新字段 |
| `tfs_change_state` | 状态流转 |
| `tfs_add_tags` | 打标签 |
| `tfs_assign` | 指派 |
| `tfs_add_comment` | 添加注释 |
| `tfs_get_relations` | 获取关联 |
| `tfs_query_wiql` | WIQL查询 |
| `tfs_search_work_items` | 搜索 |
| `tfs_list_repos` | 获取Git仓库 |
| `tfs_list_branches` | 列出仓库分支 |
| `tfs_get_branch` | 获取分支详情 |
| `tfs_get_commits` | 获取提交 |
| `tfs_create_pr` | 创建PR |
| `tfs_check_commit_work_items` | 检查提交关联工作项 |
| `tfs_get_work_items_by_customer` | 按客户查询需求 |

---

## 注意事项

1. 流水线节点必须按链路顺序执行，不可跳步
2. B 的拆仓结果为准，勿凭直觉或 IDE 当前文件猜仓
3. 暂存区含 .java 时 I 前必须完成 Java SQL 审计
4. 黑灯模式严格串行，一次只处理一个需求
5. Bug 流程编码前必须完成 systematic-debugging 根因调查
6. 本地基线必须与 A 的 baseBranchByRepo 对齐，避免"版本描述符无法解析"
7. 提交推送必须走节点 I，不可手动 git push
8. AI 占比标签格式：`AI编程` / `AI占比N%`
