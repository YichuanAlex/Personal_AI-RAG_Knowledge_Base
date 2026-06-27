---
name: tfs-bug-handling
description: Use when 登记、分流、根因分析(5Why)、修复验证、关闭TFS Bug，或统计Bug数量 — 任何Bug操作场景
keywords: [Bug, Bug登记, Bug分流, Bug严重度, Bug根因, 5Why, Bug修复, Bug验证, Bug关闭, Bug统计, severity, 根因分析]
requires_tools: [mcp__tfs2018]
---

# TFS Bug 全流程管理

## 概述

本技能聚合了原 `tfs-bug-*`、`tfs-qa-triage`、`tfs-bug-root-cause-analysis` 等约 15 个碎片技能，统一为"Bug 全流程"一个入口。用户只需描述意图，AI 自动判断执行哪个子流程。

## 执行方式

```
/tfs-bug-handling <子流程> <参数>
```

**子流程**：
- `登记` — 登记 Bug 并评估严重度
- `分流 <BugID>` — Bug 分流决策（修复/不修复/延期）
- `根因 <BugID>` — 5 Why 根因分析
- `修复 <BugID>` — Bug 修复验证
- `关闭 <BugID>` — 关闭 Bug
- `统计` — Bug 超量统计报告
- `信息 <BugID>` — 查看 Bug 详情

示例：
- `/tfs-bug-handling 根因 1569856`
- `/tfs-bug-handling 分流 1580146`
- `/tfs-bug-handling 登记`

未指定子流程时，AI 根据 Bug 当前状态推断下一步操作。

---

## Bug 字段映射表

```
中文标签           referenceName                    说明
───────────────  ───────────────────────────────  ──────────────
标题              System.Title                     Bug标题
状态              System.State                     已建议/活动/已解决/已关闭
指派给            System.AssignedTo                WINNING\账号格式
严重程度          Microsoft.VSTS.Common.Severity    1-严重/2-高/3-中/4-低
优先级            Microsoft.VSTS.Common.Priority    1-4
发现于版本         Microsoft.VSTS.Build.FoundIn     发现版本
集成版本           Microsoft.VSTS.Build.IntegrationIn  修复目标版本
原因              System.Reason                    Bug原因
描述              System.Description               Bug描述（HTML）
复现步骤          Microsoft.VSTS.TCM.ReproSteps     复现步骤（HTML）
系统信息          Microsoft.VSTS.TCM.SystemInfo     系统环境信息
标签              System.Tags                      分号+空格分隔
```

---

## 子流程详解

### 1. Bug 登记与严重度评估

**操作步骤**：
1. 用户描述 Bug 现象
2. AI 评估严重度（1-4级）
3. 创建 Bug 工作项：`tfs_create_workitem(type="Bug", title=<标题>)`
4. 填写描述、复现步骤、严重度等字段

**严重度评估标准**：

```
等级  严重程度     判定条件
────  ──────────  ──────────────────────────────────────
1     严重(Critical)  数据丢失/安全漏洞/核心流程完全阻断/影响患者安全
2     高(High)        重要功能受损但可绕行/性能严重下降/多处报错
3     中(Medium)      非核心功能异常/偶发问题/有替代方案
4     低(Low)          UI瑕疵/文案错误/体验优化/不影响业务
```

**Bug 描述模板**：

```
## 现象
[Bug 表现描述]

## 复现步骤
1. [前置条件]
2. [操作步骤]
3. [预期结果] vs [实际结果]

## 环境
- 版本：[发现版本]
- 客户/医院：[客户名称]
- 模块：[涉及模块]

## 影响
- 影响范围：[影响哪些用户/场景]
- 业务阻断程度：[完全阻断/可绕行/轻微]

## 严重度评估
[AI 根据上述标准给出严重度等级及理由]
```

### 2. Bug 分流决策

**分流决策树**：

```
Bug 报告 → 严重度评估 → 分流决策
                         │
        ┌────────────────┼────────────────┐
        │                │                │
    严重度1-2         严重度3           严重度4
    立即修复          评估后决定        低优先级
        │                │                │
   ┌────┴────┐     ┌────┴────┐      ┌────┴────┐
   │         │     │         │      │         │
 核心流程   安全   核心模块   边缘   文案     UI
 阻断      漏洞   受损      功能   错误     瑕疵
 立即排    立即排  本迭代排  下迭代  记录     记录
 优先级1   优先级1 优先级2  优先级3 优先级4  优先级4
```

**分流结果字段更新**：
- 严重度1-2 → 优先级=1，指派给开发负责人
- 严重度3+核心模块 → 优先级=2，指派给对应开发
- 严重度3+边缘 → 优先级=3，记录待排
- 严重度4 → 优先级=4，不修复/记录

**不修复判定**：
- 严重度4 + 非安全 + 非阻断 → 标记为"不修复"，State=已关闭，Reason=不修复
- 需要用户确认后才执行不修复

### 3. Bug 根因分析（5 Why）

**触发条件**：Bug 严重度 1-3，或用户主动要求根因分析

**分析深度与严重度挂钩**：

```
严重度    最少Why层数    是否需要模板    是否需要置信度评分
────────  ────────────  ──────────────  ──────────────────
1(严重)   ≥5层          必须            必须（A/B/C级）
2(高)     ≥4层          必须            必须（A/B级）
3(中)     ≥3层          可选            可选（B级）
4(低)     ≥2层          不需要          不需要
```

**7 种根因分析模板**：

```
模板1：流程缺陷型
  Why链：症状→操作错误→流程缺失→流程设计→管理机制→组织文化

模板2：设计缺陷型
  Why链：症状→设计错误→需求遗漏→评审缺失→评审标准→质量体系

模板3：编码错误型
  Why链：症状→代码错误→理解偏差→沟通断裂→知识传承→培训体系

模板4：配置/环境型
  Why链：症状→配置差异→配置管理→部署流程→变更控制→运维体系

模板5：数据问题型
  Why链：症状→数据异常→校验缺失→数据治理→数据架构→数据战略

模板6：集成/接口型
  Why链：症状→接口异常→契约缺失→协作机制→接口治理→架构体系

模板7：性能/容量型
  Why链：症状→性能瓶颈→架构限制→需求低估→容量规划→技术战略
```

**分析步骤**：
1. 获取 Bug 详情：`tfs_get_workitem(id=<BugID>)`
2. 分析 Bug 描述和复现步骤
3. 选择最匹配的模板类型
4. 逐层追问 Why，直到根因
5. 对根因进行分类标签标记
6. 输出分析结果并添加注释

**8 种根因分类标签**：

```
RC-流程     流程缺陷（缺少步骤/审批/校验）
RC-设计     设计缺陷（需求遗漏/架构不合理）
RC-编码     编码错误（逻辑错误/边界遗漏）
RC-配置     配置/环境（环境差异/配置不一致）
RC-数据     数据问题（脏数据/校验缺失）
RC-集成     集成/接口（接口契约/协作机制）
RC-性能     性能/容量（架构限制/资源不足）
RC-培训     培训/知识（认知偏差/知识传承不足）
```

**置信度评分**：

```
A级(高置信)：有日志/代码/数据直接佐证根因
B级(中置信)：有间接证据推断，逻辑链完整
C级(低置信)：仅基于推理，需进一步验证
```

**分析结果输出**：
- 添加注释到 Bug：`tfs_add_comment(id=<BugID>, comment=<分析结果>)`
- 打标签：`tfs_add_tags(id=<BugID>, tags=["5Why分析", "RC-xxx", "置信度-A/B/C"])`

### 4. Bug 修复验证

**验证步骤**：
1. 获取 Bug 详情和修复人信息
2. 确认修复内容（代码变更集或修复说明）
3. 用 Bug 的复现步骤重新验证
4. 判断是否通过验证

**验证结果处理**：
- 通过 → 流转 Bug 到已解决，Reason=已修复
- 未通过 → 添加注释说明验证失败原因，指派回修复人

**Bug 状态流转规则**：

```
Bug 状态链：已建议→活动→已解决→已关闭

关键规则：
- Bug 切已解决必须填写 IntegrationIn（修复目标版本）
- Bug 切已关闭前确认修复已在目标版本中验证
- 验证失败时将 Bug 状态改为活动并指派回修复人
```

### 5. Bug 关闭

**关闭前置条件**：
- Bug 状态为已解决
- 修复已在目标版本验证通过
- 所有相关任务已关闭

**关闭操作**：
1. 确认验证通过
2. 流转状态：`tfs_change_state(id=<BugID>, state="已关闭")`
3. 添加关闭注释说明验证结论

### 6. Bug 超量统计

**统计维度**：
- 按严重度分组统计 Bug 数量
- 按指派人分组统计未关闭 Bug
- 按模块/产品分组统计
- 长期未解决 Bug（超过 30 天仍在活动的）

**WIQL 查询模板**：

```
-- 未关闭Bug统计
SELECT [System.Id], [System.Title], [System.State], [System.AssignedTo],
       [Microsoft.VSTS.Common.Severity], [Microsoft.VSTS.Common.Priority]
FROM workitems
WHERE [System.WorkItemType] = 'Bug'
  AND [System.State] NOT IN ('已关闭', '已解决')
ORDER BY [Microsoft.VSTS.Common.Severity], [Microsoft.VSTS.Common.Priority]

-- 长期未解决Bug
WHERE [System.WorkItemType] = 'Bug'
  AND [System.State] = '活动'
  AND [System.CreatedDate] < @Today - 30
```

---

## MCP 工具调用

所有操作通过智能体已内置的 TFS MCP 工具直接执行，无需外部脚本：

| MCP 工具 | 用途 |
|---------|------|
| `tfs_get_workitem` | 获取 Bug 详情 |
| `tfs_get_work_items` | 批量获取 |
| `tfs_create_workitem` | 创建 Bug |
| `tfs_update_workitem` | 更新字段 |
| `tfs_change_state` | 状态流转 |
| `tfs_add_tags` | 打标签 |
| `tfs_assign` | 指派 |
| `tfs_add_comment` | 添加注释 |
| `tfs_query_wiql` | WIQL 查询 |
| `tfs_search_work_items` | 搜索 |
| `tfs_get_bugs` | 获取Bug列表 |

---

## 注意事项

1. Bug 严重度评估直接影响分流决策和分析深度，务必准确
2. 5 Why 分析必须追问到系统性根因，不可停在"操作错误"层面
3. Bug 关闭前必须确认修复已在目标版本验证通过
4. 根因分类标签使用 `RC-xxx` 格式，便于后续统计
5. 严重度1的 Bug 必须 AI 分析且达到 A 级置信度才能建议修复方案
