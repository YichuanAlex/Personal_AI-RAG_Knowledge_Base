---
name: mdt-precheck
description: >
  MDT会诊资料管理：资料完整性检查、缺失提醒、资料完整后的讨论问题清单草稿生成与确认保存。
  当用户需要检查资料完整性、补充资料提醒、生成待讨论问题清单时触发。
---

# MDT 会诊资料管理

## 执行原则

1. 禁止臆造患者资料，必须使用上下文快照或 MCP/tool 返回数据。
2. 禁止手写检查逻辑，必须按 `references/swrl_rules.md` 的规则摘要做结构化判断。
3. 缺失资料提醒发给秘书，不直接通知医生。
4. **用户意图优先**：根据用户意图决定是否生成讨论问题清单：
   - 用户只说"检查资料完整性"、"调出资格审核单"等 → 仅输出资料检查结果，不生成讨论问题清单
   - 用户明确说"生成讨论问题"、"待讨论问题清单" → 输出资料检查结果 + 生成讨论问题清单草稿
   - 用户意图不明确时 → 输出资料检查结果后询问是否需要生成讨论问题清单
5. 本 Skill 不自动更新 `mdtStatus`。资料检查可在任何前置阶段执行，不改变状态。
6. Skill 文档和输出不得描述物理表名，也不得把保存动作描述成面向数据表的操作。所有保存动作只能表述为调用 MCP/tool 保存业务对象。
7. **以提醒为主，不强制禁止**：资料缺失时提醒用户，可询问用户是否确认生成清单，但用户明确说"忽略/生成"时直接生成，不强制阻断。
8. 快路径执行：不要回放 admission/scheduling 的病种、准入规则、团队或状态推进推理；只围绕资料完整性检查做判断。
9. 最终结论前保持静默；每轮工具后内部只保留 1-3 行短结论和下一步 tool。
10. 医技报告查询必须使用 application 的 `patientRoleId` 作为 `query_medtech_report_list.personId`，不得使用 `patientId`；`encounterId` 有值时一并传入。
11. 常规资料检查最多读取 `references/swrl_rules.md`、`references/templates.md`、`references/discussion_rules.md` 三个 reference。

## 输入

优先使用 coordinator 传入的 `SkillContextSnapshot` 或 `StageHandoff.context`。

必需：
- `applicationId`

可选：
- `modifierBy`
- application 摘要
- patientProfile 摘要
- arrangement 摘要

没有 `applicationId` 时，不执行资料检查；请用户提供申请 ID 或从前端上下文补齐。

## 参考文件

| 文件 | 何时读取 |
|---|---|
| `references/swrl_rules.md` | 资料完整性检查 |
| `references/templates.md` | 输出缺失提醒或清单草稿 |
| `references/discussion_rules.md` | 生成讨论问题清单（用户明确要求时） |
| `references/mcp_tools.md` | 需要核对 MCP 参数时 |

**重要**：资料检查完成后，根据用户意图决定下一步：
- 用户只要求"检查资料完整性" → 仅输出检查结果，不读取 `discussion_rules.md`
- 用户明确要求"生成讨论问题清单" → 读取 `discussion_rules.md` 生成清单草稿
- 用户意图不明确 → 输出检查结果后询问是否需要生成讨论问题清单

## MCP/tool 白名单

| 工具 | 用途 |
|---|---|
| `consultation_application_get_by_id` | 按申请获取上下文 |
| `consultation_application_find_by_stage` | 批量处理时按状态获取申请 |
| `consultation_patient_profile_find_by_application` | 按申请获取患者画像 |
| `consultation_pending_problem_find_by_application` | 查询既有待讨论问题 |
| `consultation_pending_problem_save` | 仅在资料全部 Pass 且秘书确认后保存待讨论问题 |
| `query_medtech_report_list` | 获取医技报告列表 |
| `query_medtech_lis_report_detail` | 获取 LIS 报告明细 |
| `query_medtech_ris_report_detail` | 获取 RIS 报告明细 |

禁止使用仅按 patientId 查询画像的路径查询会诊画像。禁止把 `patientId` 传给 `query_medtech_report_list.personId`。禁止通过全量 page 后自行筛选批量申请。

## 流程

```text
输入装载 -> 状态校验 -> 资料检查 -> 输出检查结果
  ├─ 用户只要求检查资料 → 停止（输出检查结果）
  └─ 用户要求讨论问题清单 → 生成清单草稿 -> 秘书确认 -> MCP 保存
```

## 用户意图识别

在执行资料检查前，先识别用户意图：

| 用户表达 | 意图判定 | 执行动作 |
|---|---|---|
| "检查资料完整性"、"调出资格审核单"、"看看资料齐不齐" | **仅检查资料** | 输出资料检查结果后停止，不生成讨论问题清单 |
| "生成讨论问题清单"、"待讨论问题"、"讨论问题草稿" | **生成清单** | 输出资料检查结果 + 生成讨论问题清单草稿 |
| "资料检查并生成问题"、"检查资料和讨论问题" | **组合意图** | 输出资料检查结果 + 生成讨论问题清单草稿 |
| 模糊表达（如"处理这个申请"） | **意图不明确** | 输出资料检查结果后询问是否需要生成讨论问题清单 |

**关键原则**：不要过度执行。用户只要求资料检查时，不要自动生成讨论问题清单。

## Step1: 输入装载与状态校验

1. 读取 `SkillContextSnapshot` 或 `StageHandoff`。
2. 缺 application 时调用 `consultation_application_get_by_id(applicationId)`。
3. 只处理以下状态：
   - `399825202` 待审查
   - `399825203` 待排期
   - `399825206` 已延期
   - `399825207` 待开始
4. `399825201` 时提示申请尚未接收，请先完成准入入口处理；不得推进状态。
5. `399825209/399825210/399825211` 时提示已进入总结或归档阶段，不生成新的诊前清单。
6. `399825208` 时提示会诊已取消。
7. 缺 patientProfile 时调用 `consultation_patient_profile_find_by_application(applicationId)`。
8. 获取医技报告列表：若 application 有 `patientRoleId`，调用 `query_medtech_report_list(personId=patientRoleId, encounterId=encounterId, pageType="A")`；缺 `patientRoleId` 时不要用 `patientId` 代替，直接按患者画像做保守判定。
9. 医技报告查询失败时，不展开错误堆栈、不重试；标记报告源不可用。患者画像有资料但无报告日期时判 NeedVerification，完全无资料证据时判 Missing。

### 用户意图识别与阶段响应

若 coordinator 传入的 `normalizedIntent` 为 `phase_transition_precheck` 或 `precheck_action`，按以下逻辑响应：

**核心规则**：
- 本 Skill 不自动更新 `mdtStatus`
- 资料检查可在待审查(202)、待排期(203)、已延期(206)、待开始(207)状态下执行，不推进状态

**响应策略**：

| 意图类型 | 当前状态 | 响应 |
|---|---|---|
| `phase_transition_precheck` | **399825203 待排期** | 直接执行资料检查，不推进状态 |
| `phase_transition_precheck` | **399825206 已延期** | 直接执行资料检查，不推进状态 |
| `phase_transition_precheck` | **399825207 待开始** | 直接执行资料检查 |
| `phase_transition_precheck` | **其他状态** | 按状态阻断规则处理 |
| `precheck_action`（如"检查资料"） | **399825202 待审查** | 直接执行资料检查，不推进状态 |
| `precheck_action` | **399825203 待排期** | 直接执行资料检查，不推进状态 |
| `precheck_action` | **399825206 已延期** | 直接执行资料检查，不推进状态 |
| `precheck_action` | **399825207 待开始** | 直接执行资料检查 |

**说明**：
- 资料检查是通用操作，可在任何前置阶段执行
- 本 Skill 不负责状态推进，状态由排期流程或用户"开始会诊"操作推进

批量处理只使用 `consultation_application_find_by_stage(mdtStatus)` 分状态获取，不使用无筛选的 page 全量读取。

## Step2: 资料完整性检查

读取 `references/swrl_rules.md`，按规则摘要执行：

1. 时效性检查：逐项计算报告日期距当前日期的天数，与规则阈值对比。
2. 完整性检查：优先使用快照里的 `diseaseType`；缺失时仅用诊断名和患者摘要关键词做一次轻量匹配，不读取 admission reference、不展开 ICD 匹配过程。
3. 判定值只允许 Pass / Missing / NeedVerification。
4. 评分公式固定：Pass=1，NeedVerification=0.5，Missing=0；评分仅用于摘要。

**处理流程**：
- 资料检查完成后，根据用户意图决定下一步
- 用户只要求检查资料 → 输出检查结果后停止
- 用户要求讨论问题清单 → 输出检查结果 + 生成清单草稿

## Step3: 输出检查结果

**首先输出资料检查结果**：

按 `templates.md` 以表格形式输出资料检查结果：
- Pass 项目：正常展示
- Missing 项目：标注缺失，提醒补充
- NeedVerification 项目：标注需核实，提醒确认

**然后根据用户意图决定下一步**：

| 用户意图 | 下一步动作 |
|---|---|---|
| 仅检查资料 | 输出检查结果后**停止**，询问用户是否需要其他帮助 |
| 生成讨论问题清单 | 继续执行 Step4 生成清单草稿 |
| 意图不明确 | 输出检查结果后询问"是否需要生成待讨论问题清单？" |

### 用户只要求资料检查时的输出示例

```
【资料检查结果】
| 检查项 | 状态 | 说明 |
|---|---|---|
| 病理报告 | Pass | 有效期内（报告日期：2026-05-10） |
| CT报告 | Missing | 需补充 |
| 基因检测 | NeedVerification | 报告日期需核实 |

【检查结论】
完整度评分：0.5/1.0
缺失项目：CT报告
需核实项目：基因检测报告日期

建议：请联系接诊医生补充缺失资料。
```

### 用户要求生成讨论问题清单时（进入 Step4）

## Step4: 生成讨论问题清单草稿（仅当用户明确要求时）

读取 `references/discussion_rules.md` 和 `references/templates.md`：
1. **基于已有资料**生成 1 到 5 条讨论问题草稿
2. 每条问题包含：问题内容、来源、优先级和需要回应的议题
3. 缺失资料对应的问题可标注为”待补充资料后确认”
4. 输出草稿后等待秘书确认

**资料缺失时的处理原则**：
- **以提醒为主，不强制禁止**
- 缺失资料时先输出提醒，然后生成讨论问题清单草稿
- 用户明确说”忽略缺失资料”/”先生成清单”时，直接生成清单草稿，不阻断
- 可使用 `ask_question` 询问用户是否确认生成，但不强制要求用户回答

**用户明确要求忽略缺失资料时**：
- 用户说”忽略缺失资料”、”先生成清单”、”不管缺失项直接生成”等
- 直接生成讨论问题清单草稿
- 在清单中标注缺失项对应的问题为”待补充资料后确认”
- 不阻断，不强制要求补充资料

**输出格式示例**：

```
【资料检查结果】
| 检查项 | 状态 | 说明 |
|---|---|---|
| 病理报告 | Pass | 有效期内 |
| CT报告 | Missing | 需补充 |

【待讨论问题清单草稿】
1. 病理分期确认（来源：病理报告，优先级：高）
2. 治疗方案选择（来源：诊断结论，优先级：高）
3. CT影像评估（来源：CT报告，优先级：中）- 待补充资料后确认
```

## Step5: 确认后保存（仅当用户明确要求保存时）

秘书确认后调用 `consultation_pending_problem_save`：

**重要：ID 格式要求**

`pendingProblemId` 必须是**纯数字格式**（Long 类型），不接受字符串格式如 "54-problem-1"。

生成 ID 的方法：
1. **新建记录**：先调用 `consultation_pending_problem_find_by_application(applicationId)` 查询既有记录
2. **若已有记录**：使用既有记录的 ID 进行更新，不创建新 ID
3. **若无既有记录**：使用以下方式生成新 ID：
   - 方式一：使用雪花 ID 生成器（推荐，格式如 `500452610839957504`）
   - 方式二：使用较大数字序列避免冲突（如 `1001`、`1002`、`1003`...）
   - **禁止使用**：字符串格式如 `"{applicationId}-problem-{序号}"`

保存前：
1. 调用 `consultation_pending_problem_find_by_application(applicationId)` 查询既有待讨论问题。
2. 若已有同义或相同问题，进入更新确认，使用既有 ID，不重复创建。
3. 若无法确认是新增还是更新，只输出草稿和阻断原因，不保存。

保存参数：

| MCP 字段 | 值 | 格式说明 |
|---|---|---|
| `pendingProblemId` | 纯数字 ID | **必须是 Long 格式**，如 `1001` 或雪花 ID `500452610839957504`，禁止字符串格式 |
| `applicationId` | 会诊申请 ID | 纯数字，如 `54` |
| `problem` | 单条讨论问题内容 | 文本 |
| `solution` | 空或既有解决方案 | 文本 |
| `modifierBy` | 操作人 ID | 纯数字 |

**错误示例**：`pendingProblemId: "54-problem-1"` ❌（字符串格式，会报错）
**正确示例**：`pendingProblemId: "1001"` ✓（纯数字格式）

保存成功后，只输出业务摘要、记录 ID、问题数量和下一步动作，不输出物理表名。

## 异常处理

| 场景 | 处理 |
|---|---|
| MCP/tool 调用失败 | 不编造数据；关键上下文获取失败时提示系统暂不可用，医技报告查询失败时按“报告源不可用”保守判定 |
| 未找到申请 | 提示未找到该申请 |
| 画像为空 | 输出数据不足，停止规则推理 |
| 诊断无法匹配病种 | 标记 NeedVerification，提示秘书人工确认 |
| 申请状态不匹配 | 输出当前状态、阻断原因和下一步动作 |
| 待讨论问题保存目标不明确 | 输出草稿但不保存，提示需人工确认新增或更新 |

## 输出要求

面向用户只输出资料检查结论、缺失提醒、清单草稿或保存摘要。不要输出内部规则过程、规则 ID、表名、工具日志、错误堆栈、状态码或未脱敏原始数据。
