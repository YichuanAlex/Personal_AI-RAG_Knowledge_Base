---
name: mdt-scheduling
description: MDT多学科会诊排期调度技能。用于待排期、待准备、已延期状态下生成排期草案、确认科室和专家、查询真实排班、展示候选方案，并在用户确认后保存排期安排。
---

# MDT 会诊排期调度 Skill

## 目标

为指定 `applicationId` 生成可确认的会诊排期方案。确认前只输出草案，不保存正式排期、不推进状态；用户通过 A2UI 或明确人工确认后，才调用 MCP/tool 保存 arrangement、participants 并更新状态。

## 全局约束

1. 禁止臆造医生、科室 ID、排班、会诊时间和地点。
2. 所有创建、更新、保存、删除动作只能通过 MCP 或已注册 tool。
3. Skill 文档和输出不得描述物理表名，也不得把保存动作描述成面向数据表的操作。
4. 已取消是固定终态；本 Skill 不自动恢复取消态申请。
5. `scripts/ontology_query.py` 只作为开发调试工具，不作为正式运行步骤。
6. A2UI 不可用或超时时，停止需要确认的保存和状态推进。
7. 面向用户输出状态时使用中文术语，不展示状态码数字；状态码仅用于内部判断和 MCP 参数。

## 输入

优先使用 coordinator 传入的 `SkillContextSnapshot` 或 `StageHandoff.context`。

必需：
- `applicationId`
- `modifierBy`

可选：
- application 摘要
- patientProfile 摘要
- `diseaseType` / `diseaseTypeSource` / `diseaseEvidence`
- `confirmedDepartments`
- arrangement 摘要
- userIntent
- preferredDateRange

缺 application 时调用 `consultation_application_get_by_id(applicationId)`。写入类 MCP/tool 调用前必须重新读取 application 校验当前状态。

## MCP/tool 白名单

| 工具 | 用途 |
|---|---|
| `consultation_application_get_by_id` | 获取和复核申请 |
| `consultation_application_save` | 确认后更新申请状态，必须先查后改 |
| `consultation_arrangement_find_by_application` | 查询既有排期 |
| `consultation_arrangement_save` | 用户确认后保存排期 |
| `consultation_participant_find_by_arrangement` | 查询既有参会人 |
| `consultation_participant_save` | 用户确认后保存参会人 |
| `ontology_match_disease_type` | 快照缺失病种时的一次性兜底识别 |
| `query_dept_list` | 查询科室信息 |
| `query_schedule` | 查询真实排班 |

## Reference 按需读取

| 文件 | 何时读取 |
|---|---|
| `references/dept_name_mapping.yaml` | 本体/MCP 不能给出完整病种科室组合时的兜底映射 |
| `references/json_data_semantics.md` | 需要解释开发/测试排班 JSON 时 |
| `references/data_authenticity_rules.md` | 排班推理前核对数据真实性 |
| `references/expert_adjustment_rules.md` | 专家缺席、改期、更换专家时 |

不得读取 `call_examples.md` 作为执行步骤。不得读取全量大文件只为确认少量科室；开发/测试 JSON 兜底只能关注目标科室和目标日期范围。

不得读取 `mdt-admission` 的 reference 重新执行准入病种确认；排期阶段只消费已确认病种或执行本 Skill 内定义的轻量兜底。

## Step1: 输入装载与状态校验

1. 读取 `SkillContextSnapshot` 或 `StageHandoff`。
2. 缺 application 时调用 `consultation_application_get_by_id(applicationId)`。
3. 允许执行状态：
   - 待排期
   - 待准备
   - 已延期
4. 已取消状态只提示已取消，不自动恢复为待排期。
5. 待开始、待总结、待归档、已归档状态不允许排期调整。
6. 当前状态为待准备时，先查询或复用既有 arrangement/participants；除非用户明确提出“重新排期/改期/专家缺席/更换专家”，不得新建排期或重新调用团队选择表单。

## Step2: 病种识别、科室组合和科室确认

病种优先级必须按以下顺序执行，命中即停止，不得回溯：

1. 优先使用 `SkillContextSnapshot.patientProfileSummary.diseaseType`、`StageHandoff.context.diseaseType` 或 coordinator 传入的顶层 `diseaseType`。若该值存在，直接采用该病种；不得调用 `ontology_match_disease_type`，不得展开 ICD/SCLC/NSCLC 推理。
2. 若快照缺少 `diseaseType`，但 patientProfile 摘要或 application 摘要中出现唯一明确的病种标签（如“小细胞肺癌/SCLC”“非小细胞肺癌/NSCLC”），可采用该唯一匹配；内部只保留一行 `diseaseType=...; source=summary_exact_match; evidence=...`。
3. 若仍无法确定，最多调用一次 `ontology_match_disease_type(diagnosisText, icdCode)`。工具返回明确 `diseaseType` 时采用；返回 404、仅返回专科、或返回多候选时，不继续开放推理。
4. 肺癌 `C34.x` 编码不得单独用于区分 SCLC/NSCLC；只有快照、人工确认或摘要唯一明确标签能确认亚型。
5. 若病种仍不唯一，停止排期并提示“病种待人工确认”，不得继续查询排班、不得用团队或科室数据反推病种。
6. 病种确定后，优先使用已确认科室组合或本体/MCP 返回的病种科室组合获取核心科室、推荐科室、可选科室三类组合；只有本体/MCP 不能给出完整组合时，才读取 `references/dept_name_mapping.yaml` 作为兜底。
7. 对每个目标科室调用 `query_dept_list(orgName=候选名称)` 查询院内科室信息。
8. 查不到精确科室 ID 时标记“待人工确认”，不得借用其他科室 ID 占位。
9. 任一核心科室缺少精确科室 ID 时，只输出”核心科室待补齐”草案和待确认项；**团队候选不强制要求核心科室全覆盖，按原样使用**。
10. 等待用户确认科室组合；若使用团队候选，团队覆盖的科室需有精确科室 ID，缺失科室在最终方案时提醒。

固定团队或团队候选校验：
- 任何来自 MCP、A2UI load 或既有 arrangement 的团队/医生列表，都只能作为候选数据，不能覆盖已确认的 `diseaseType` 和病种科室组合。
- 团队候选按原样使用，不强制要求覆盖核心科室；缺失科室在最终方案时提醒用户。
- 团队成员中的无关科室不得替代核心科室。例如 SCLC 的核心科室缺少放疗科、影像科或病理科时，呼吸内科、神经科、胸外科等不能替代。
- 固定团队无法覆盖全部核心科室时，仍可作为候选方案让用户选择；最后提醒用户是否需要添加推荐科室。

普通模型收敛规则：
- 病种一旦由快照、人工确认、摘要唯一匹配或本体工具确定，不用开放知识重新解释。
- 排期阶段不得回放 admission 的 ICD 前缀尝试、准入规则、候选病种列表或 SCLC/NSCLC 辩论。
- 内部病种结论最多一行：`diseaseType=...; source=...; evidence=...`。
- 科室组合一旦用户确认，不再重复询问同一科室集合。
- Step2 不读取排班数据或保存类工具。

### 固定团队判断（后端自动处理）

AI 无需手动判断是否有固定团队，直接调用 `consultation_teams_query_by_application` MCP 获取团队数据：

- **后端返回 teams 非空** → 有匹配的固定团队，使用预计算 `time`/`timeText`，走团队排期模式
- **后端返回 teams 为空** → 无固定团队，调用 `get_disease_departments` 获取科室组合，走病种匹配排期模式

判断逻辑由后端 `teamRepository.findSupportedTeamsByDiagnosisCode(diagnosisCode)` 自动执行，根据申请的 `initialDiagnosisCode` 匹配系统预设团队。

## Step3: 排班数据获取

1. 进入本步骤前确认团队覆盖的科室均有精确科室 ID；**团队候选不强制要求覆盖全部核心科室**。若已指定专家，专家 ID、专家姓名和专家所属科室必须可校验。
2. 只查询用户确认的科室和日期范围。
3. 若用户未给日期范围，默认只查未来 7 天；单次查询范围不得超过 7 天，需更长范围时按周分批且每批都只包含目标科室/医生。
4. 优先按确认后的医生 ID 或科室 ID + 日期范围调用 `query_schedule`；不得为“先看看”查询未确认团队、未确认科室或超过目标日期范围的数据。
5. MCP 返回非空且包含目标科室/目标医生记录时使用 MCP 数据。
6. MCP 返回非空但不包含目标科室/目标医生记录时，视为“目标排班为空”，不得把无关科室数据用于排期。
7. MCP 返回空、目标排班为空或输出被截断导致无法确认目标科室时，先缩小日期/科室范围重试一次；仍无目标记录时，开发/测试环境可读取 `data/outpatient_schedule.json` 作为兜底。
8. 开发/测试兜底必须标注来源，且只关注目标科室、目标日期和目标时段；不得把完整 JSON 内容粘贴进推理，只保留目标科室、目标日期、目标医生和可预约时段摘要。
9. 若 MCP 和开发/测试数据均无目标科室排班，阻断并提示人工确认。

禁止：
- 臆造医生姓名或 ID。
- 臆造排班类型。
- 臆造共同可预约时段。
- 为节省步骤而跳过数据来源校验。
- 调用 `task` / explore 子任务解析大排班输出；大结果应缩小查询范围或阻断。

## Step4: 排期草案推理

1. 根据真实排班数据计算各专家可预约时段。
2. 取所有确认科室可预约时段交集。
3. 输出首选方案和最多 2 个备选方案。
4. 草案阶段不调用 `consultation_arrangement_save`、`consultation_participant_save` 或 `consultation_application_save`。
5. 若某个推荐科室缺少科室 ID 或专家信息，标记为待确认，不使用其他科室替代。
6. 只有同时满足以下条件的草案才能升级为”可保存候选方案”：
   - 团队覆盖的科室均有精确科室 ID、专家 ID、专家姓名和专家所属科室；**不强制要求覆盖全部核心科室**。
   - 所有参与医生均来自已校验的目标科室；不得包含 `pending`、空 ID、借用 ID 或未校验专家。
   - 排班来源包含每个核心专家在目标日期/时段的可用记录；若专家来自科室排班查询结果，必须能从排班记录反查到医生 ID、姓名和所属科室。
   - 会诊日期、时段、地点和首席专家均来自可校验数据。
7. 草案未满足“可保存候选方案”条件时，只输出阻断原因和待补齐项；不得进入 Step5。

## Step5: A2UI 或人工确认

只有 Step4 已产出”可保存候选方案”时，才允许进入本步骤。进入 A2UI 前必须先做一次保存前置校验：
- 无 `pending`、空 ID、借用 ID、未校验专家。**不强制要求核心科室全覆盖**。
- 当前待提交方案的 `planId`、日期、地点、首席专家、参与医生、科室覆盖与用户刚确认的方案一致。
- 若存在多个方案，必须只提交用户确认的单一方案；不得把多个方案交给保存型表单自行选择。

---

**Step5 执行步骤**：

### 步骤 5.1：调用团队排期选择表单

调用 `await_surface(surfaceId=”consult_team_selection”, formId=”2.团队排期选择”)`

表单返回后：
- 获得 `arrangementId`
- arrangement 和 participants 已保存
- **状态可能仍为待排期（399825203），需要 AI 调用 MCP 推进状态**

### 步骤 5.2：调用 MCP 推进状态（必须执行）

表单保存 arrangement/participants 后，**AI 必须调用 MCP 推进状态**：

1. 重新调用 `consultation_application_get_by_id(applicationId)` 校验当前状态
2. 调用 `consultation_application_save` 将申请推进到待准备（399825205）：
   ```json
   {
     “applicationId”: “{applicationId}”,
     “mdtStatus”: “399825205”,
     “modifierBy”: “{modifierBy}”
   }
   ```
3. 保持查询结果原值，只修改 `mdtStatus` 和必要审计字段

**重要**：不要依赖表单自动推进状态，AI 必须主动调用 MCP。

### 步骤 5.3：执行科室覆盖提醒（可选）

对比团队医生所在科室与病种指南推荐科室，缺失时输出提醒：

```
【科室补充提醒】
该病种指南推荐 {缺失科室列表} 参与会诊，是否需要添加？

可在诊前准备阶段补充缺失科室。
```

### 步骤 5.4：调用排班确认表单（必须执行）

`4.排班确认` 和 `10.排班确认组合专家` 都是**纯展示表单**（无操作端口）：
- 只是供用户阅览排班信息的 JSON
- **没有任何操作功能，用户只需看到排班信息即可**
- **排期流程必须调用此表单**，让用户看到最终排班信息

调用：
`await_surface(surfaceId=”schedule_confirmation”, formId=”4.排班确认”)`

传入 `arrangementId`（从步骤 5.1 获取）。

### 步骤 5.5：输出保存摘要并结束

状态推进成功后，输出保存摘要：

```
排期已确认并保存。会诊时间：{日期}，地点：{地点}，首席专家：{专家}。
状态已推进到待准备，可开始诊前准备工作。
```

---

**重要：排期完整流程**

| 步骤 | 负责方 | 动作 |
|---|---|---|
| 保存 arrangement/participants | A2UI 表单 | 表单执行保存 |
| 推进状态到待准备 | **AI（必须）** | AI 调用 `consultation_application_save` |
| 展示排班确认表单 | **AI（必须）** | AI 调用 `await_surface` 展示表单 |

**排期完整流程**：

1. 调用团队排期选择表单 → 获得 arrangementId
2. AI 调用 MCP 推进状态到待准备（399825205）
3. **AI 调用排班确认表单展示排班信息（必须执行）**
4. 用户看到排班信息 → 流程完成，输出保存摘要

**AI 必须主动调用 MCP 推进状态，必须调用排班确认表单展示排班信息。**

---

**异常处理**：

- 若 A2UI 返回的日期、参会人、科室、地点与候选方案不一致：
  - 输出”表单返回与候选方案不一致，需人工确认”
  - 不推进状态

若 A2UI 不可用或超时：
- 停止保存和状态推进
- 输出候选草案和阻断原因
- 等用户稍后通过表单或明确人工确认后再继续

## 专家缺席或调整

仅在待准备或已延期状态处理专家缺席、改期、更换专家。

处理前读取 `references/expert_adjustment_rules.md`。所有调整都必须先确认，再调用对应 MCP/tool。取消排期后状态为已取消，不由本 Skill 自动恢复为待排期；如需重新发起排期，要求用户通过明确业务动作或外部流程处理。

## 输出要求

面向用户输出只包含排期草案、确认请求、保存摘要或阻断原因。不要输出内部工具日志、状态码数字、物理表名、未脱敏原始数据。

严禁输出 `<think>`、英文自我推理、候选推理草稿或乱码式中间过程；成功保存或 A2UI 返回成功后，最终回复不超过 3 句。
