---
name: mdt-autoflow
description: >
  MDT 会诊工作流自动化执行器。根据会诊申请当前状态，自动执行对应的 workflow action。
  用于 CLI 手动触发、Job 批处理、后端定时任务等场景。
  前端自动触发机制（Vue Watch）不受影响，两者并存。
---

# MDT 会诊工作流自动化执行器

## 执行原则

1. **只执行当前 action，不要无限循环，不要等待未来时间。**
2. **执行前必须调用 `consultation_application_get_by_id` 重拉 application，并校验当前 mdtStatus。**
3. **幂等性要求**：所有写库动作必须幂等，写库前重拉状态；如果状态不匹配，输出阻断原因，不要强行写库。
4. **遇到 await_surface/A2UI 后立即停止**，并向用户说明当前等待确认；不要假设用户已经提交。
5. **参数化执行**：支持显式传入 applicationId 和可选 actionName，不依赖前端 Vue 状态。

## 输入参数

| 参数 | 必填 | 说明 |
|------|------|------|
| `$1` (applicationId) | ✅ 必填 | 会诊申请 ID |
| `$2` (actionName) | ❌ 可选 | 指定要执行的 action；若不填则根据 mdtStatus 自动推断 |

### actionName 可选值

| actionName | 对应 mdtStatus | 说明 |
|------------|----------------|------|
| `accept_and_qualification_precheck` | 399825201 | 接收申请并进行资格初审 |
| `qualification_precheck` | 399825202 | 资格审核初判 |
| `schedule_plan` | 399825203/399825206 | 生成排期方案；方案保存后、排班确认表单前完成会诊准备并保存待讨论问题 |
| `schedule_request_transit` | 399825202 | coordinator 202→203 状态迁移（无 A2UI） |
| `pre_consultation_prepare` | 399825203/399825206/399825207 | 补偿执行二次资料核验并幂等保存待讨论问题 |
| `start_consultation` | 399825203/399825206 | 推进至 399825207；可选会诊签到 A2UI |
| `consultation_record` | 399825207 | mdt-record 会诊记录；可选签到 A2UI |
| `generate_opinion_transit` | 399825207 | coordinator 207→209 状态迁移（无 A2UI） |
| `generate_opinion_doc` | 399825209 | 生成会诊意见书草稿 |
| `opinion_publish` | 399825209 | 发布意见书→399825210；需意见书 A2UI 确认 |

## 调用方式

### CLI 调用（手动触发）

```bash
# 自动推断 action（根据 mdtStatus）
/mdt-autoflow 123

# 指定 action
/mdt-autoflow 123 schedule_plan
```

### Job 批处理调用

Job 系统可通过 MCP 或 AgentRT API 调用此 skill，传入参数：
- `applicationId`: 会诊申请 ID
- `actionName`: 可选，指定 action

## 执行流程

```text
Step1: 参数解析 → 获取 applicationId 和 actionName（可选）
Step2: 状态查询 → 调用 consultation_application_get_by_id(applicationId)
Step3: actionName 确定 → 参数传入 or 根据 mdtStatus 推断
Step4: 构建提示词 → 生成 workflow action 提示词
Step5: 执行 action → 调用对应 MCP/tools
Step6: 输出结果 → 返回执行摘要或等待确认提示
```

## Step1: 参数解析

解析输入参数：
- `$1` → applicationId（必填）
- `$2` → actionName（可选）

**校验**：
- 若 `$1` 为空或非数字，提示"请提供有效的会诊申请 ID"
- 若 `$2` 已指定，校验是否为有效 actionName

## Step2: 状态查询

调用 MCP 获取当前申请状态：

```
consultation_application_get_by_id(applicationId=$1)
```

获取关键字段：
- `mdtStatus` - 当前会诊状态码
- `encounterId` - 就诊 ID
- `patientName` - 患者姓名
- `diseaseType` - 病种
- `patientRoleId` - 患者角色 ID

**异常处理**：
- 若查询失败或未找到申请，输出"未找到会诊申请 ID: $1"并停止

## Step3: actionName 确定

**优先级**：
1. 若 `$2` 已指定 → 直接使用（需校验与 mdtStatus 兼容性）
2. 若 `$2` 未指定 → 根据 mdtStatus 自动推断

### mdtStatus → actionName 映射规则

```text
mdtStatus === '399825201' → accept_and_qualification_precheck
mdtStatus === '399825202' → qualification_precheck（若需 transit 则 schedule_request_transit）
mdtStatus === '399825203' or '399825206' → schedule_plan（无 arrangement）；已有 arrangement 则 pre_consultation_prepare；准备完成后输出【等待会诊】，禁止自动 start_consultation。⚠️ 注意：A2UI 资格审核单"通过"按钮已将状态推进至 399825203，此时不应再触发 qualification_precheck
mdtStatus === '399825207' → consultation_record 或 generate_opinion_transit（视用户目标）
mdtStatus === '399825209' → generate_opinion_doc（草稿已生成则 opinion_publish）
mdtStatus === '399825205' → schedule_wait（等待会诊开始，无需执行）
mdtStatus === '399825208' → 已取消，不执行
mdtStatus === '399825210' → 输出【流程完成】，不执行
mdtStatus === '399825211' → 已归档，不执行
其他 → 输出"当前状态无对应 action"并停止
```

### 硬约束（自动推进）

1. **单轮单 action**：每次 `/mdt-autoflow` 调用只执行一个 actionName，禁止 skill 内多阶段循环。
2. **A2UI 即停**：`await_surface` 后输出 `【等待确认】` 前缀。
3. **开始会诊门控**：`start_consultation` 禁止由 mdtStatus 自动推断触发；仅当用户显式指定 `$2=start_consultation`、点击「开始会诊」或输入「开始会诊」时才允许执行；排期与诊前准备完成后输出 `【等待会诊】` 并停止。
4. **禁止终态写回**：不退回（399825204）、不取消（399825208）、不归档（399825211）。
5. **状态写回**：凡改 `mdtStatus` 必须经 coordinator 状态机矩阵。
6. **幂等续跑**：`schedule_plan` 已有 arrangement 时跳过选择表单。

### actionName 与 mdtStatus 兼容性校验

若用户显式指定 `$2`，需校验：
- 若 actionName 与当前 mdtStatus 不匹配，输出阻断原因并停止
- 例如：mdtStatus=399825201 但 actionName=schedule_plan → 提示"当前状态为待接收，需先完成资格初审"

## Step4: 构建提示词

根据 actionName 和上下文构建执行提示词：

```text
【MDT Workflow 自动执行】
mode: workflow_action
applicationId: {appId}
encounterId: {encounterId}
patientName: {patientName}
currentMdtStatus: {mdtStatus}
actionName: {actionName}

执行要求：
1. 这是自动推进验证流；只执行当前 action，不要无限循环，不要等待未来时间。
2. 执行前必须调用 consultation_application_get_by_id 重拉 application，并校验当前 mdtStatus。
3. 如果 actionName=accept_and_qualification_precheck：当前为 399825201 时先按 coordinator 状态机推进到待审查，再执行资格审核初判；需要人工确认时调用资格审核 A2UI 后停止。
4. 如果 actionName=qualification_precheck：执行资格审核初判；需要人工确认时调用资格审核 A2UI 后停止。
5. 如果 actionName=schedule_plan：按 schedule_request 处理；当前 399825202 时先推进到 399825203，再加载 mdt-scheduling；当前 399825203/399825206 直接加载 mdt-scheduling。排期方案选择表单保存 arrangement/participants 后，必须先加载 mdt-precheck，以 `normalizedIntent=post_schedule_precheck_and_persist` 二次核验资料、生成并幂等保存待讨论问题；成功后才允许调出排班确认表单。
6. 待排期时先查 consultation_arrangement_find_by_application 和对应 participants：已有有效排期时从排期确认前自动准备步骤续跑，不重复调出选择表单；明确没有已保存排期时，才查 consultation_teams_query_by_application。teams 非空走团队排期选择 A2UI；teams 为空或病种无固定团队时，走推荐科室组合模式，调用"6.推荐科室组合模式"A2UI，等待用户确认科室组合后再进入科室组合排班。
7. 如果 actionName=pre_consultation_prepare：这是补偿动作，表示已有有效 arrangement/participants，但排期确认前自动准备尚未成功完成，或待开始阶段需要重新核验。加载 mdt-precheck，以 `normalizedIntent=post_schedule_precheck_and_persist` 二次核验资料完整度和资料有效期，生成并幂等保存本次会诊待讨论问题；不得自动开始会诊，不得推进 mdtStatus，不要求用户再次确认保存。
8. 如果 actionName=generate_opinion_doc：只生成意见书草稿或调出发布确认 A2UI，不要自动发布。
9. 遇到 await_surface/A2UI 后立即停止，并向用户说明当前等待确认；不要假设用户已经提交。
10. 所有写库动作必须幂等，写库前重拉状态；如果状态不匹配，输出阻断原因，不要强行写库。
11. pre_consultation_prepare 完成后，请以"【会诊准备已完成】"开头输出摘要，说明资料完整性复核结果和待讨论问题是否已保存；并追加 `【等待会诊】` 提示，说明需用户点击或输入「开始会诊」后才可推进至会诊开始阶段。
```

## Step5: 执行 action

根据 actionName 执行对应流程：

### accept_and_qualification_precheck（接收申请 + 资格初审）

1. 校验 mdtStatus === 399825201
2. 推进状态至 399825202（调用 coordinator MCP）
3. 加载 mdt-admission skill
4. 执行资格审核初判
5. 需人工确认时调用资格审核 A2UI 后停止

### qualification_precheck（资格审核初判）

1. 校验 mdtStatus === 399825202
2. 加载 mdt-admission skill
3. 执行资格审核初判
4. 需人工确认时调用资格审核 A2UI 后停止

### schedule_plan（生成排期方案）

1. 校验 mdtStatus === 399825203 或 399825206
2. 先查询 `consultation_arrangement_find_by_application(applicationId)`；若已有有效 arrangement，再查询 participants，并从自动准备步骤续跑，不重复调出选择表单
3. 只有没有已保存排期时，才查询 `consultation_teams_query_by_application(applicationId)`
4. 若 teams 非空 → 调用团队排期选择 A2UI
5. 若 teams 为空 → 调用推荐科室组合模式 A2UI
6. 等待用户确认后进入排班流程
7. 加载 mdt-scheduling skill
8. arrangement/participants 保存后，加载 mdt-precheck，以 `normalizedIntent=post_schedule_precheck_and_persist` 完成二次资料核验、生成并幂等保存待讨论问题
9. 仅在自动准备成功后推进状态并调用排班确认表单

### pre_consultation_prepare（会诊准备）

1. 校验 mdtStatus === 399825203、399825206 或 399825207
2. 查询已有 arrangement/participants；若尚未完成专家排期，输出阻断，不生成准备结果
3. 加载 mdt-precheck skill
4. 二次核验资料完整度
5. 查询既有待讨论问题，生成并幂等保存本次待讨论问题
6. 不推进状态
7. 输出"【会诊准备已完成】"摘要并明确待讨论问题已保存
8. 追加 `【等待会诊】` 前缀，提示用户点击或输入「开始会诊」后继续

### generate_opinion_doc（生成意见书）

1. 校验 mdtStatus === 399825209
2. 加载 mdt-record skill
3. 生成意见书草稿
4. 需发布确认时调出发布确认 A2UI
5. 不要自动发布

### schedule_request_transit（排期意图 transit）

1. 校验 mdtStatus === 399825202
2. 委托 coordinator 状态机将 399825202 → 399825203
3. 无 A2UI，输出【执行完成】

### start_consultation（开始会诊）

**禁止由 auto-flow 自动推断触发**；仅当用户显式指定 actionName 或在前端点击/输入「开始会诊」时执行。

1. 校验 mdtStatus === 399825203 或 399825206，且已有有效 arrangement
2. 委托 coordinator 推进至 399825207
3. 可选调出会诊签到 A2UI；遇 A2UI 输出【等待确认】

### consultation_record（会诊记录）

1. 校验 mdtStatus === 399825207
2. 加载 mdt-record skill 生成会诊记录
3. 可选签到 A2UI；遇 A2UI 输出【等待确认】

### generate_opinion_transit（意见 transit）

1. 校验 mdtStatus === 399825207
2. 委托 coordinator 207→209
3. 无 A2UI，输出【执行完成】

### opinion_publish（发布意见书）

1. 校验 mdtStatus === 399825209，且草稿已生成
2. 委托 coordinator 发布至 399825210
3. 需意见书 A2UI 确认；遇 A2UI 输出【等待确认】
4. 到达 399825210 后输出【流程完成】

## Step6: 输出结果

### 执行成功

```text
【执行完成】
申请 ID: {applicationId}
执行动作: {actionName}
当前状态: {mdtStatus}
下一步: {nextAction}
```

### 需等待确认

```text
【等待确认】
申请 ID: {applicationId}
当前状态: {mdtStatus}
等待内容: {surfaceDescription}
请在前端完成确认后继续。
```

### 等待开始会诊

```text
【等待会诊】
申请 ID: {applicationId}
当前状态: {mdtStatus}
排期与诊前准备已完成，请点击「开始会诊」或输入「开始会诊」后继续自动推进。
```

### 状态阻断

```text
【执行阻断】
申请 ID: {applicationId}
当前状态: {mdtStatus}
阻断原因: {reason}
建议: {suggestion}
```

## MCP/tool 白名单

| 工具 | 用途 |
|------|------|
| `consultation_application_get_by_id` | 查询会诊申请 |
| `consultation_application_update_status` | 推进状态（通过 coordinator） |
| `consultation_teams_query_by_application` | 查询团队排期 |
| `consultation_patient_profile_find_by_application` | 查询患者画像 |
| `consultation_arrangement_find_by_application` | 查询并校验已有排期 |
| `consultation_participant_find_by_arrangement` | 查询并校验已有参会人 |
| `consultation_pending_problem_find_by_application` | 查询既有待讨论问题 |
| `consultation_pending_problem_save` | 幂等保存待讨论问题 |
| `query_medtech_report_list` | 查询医技报告 |
| `await_surface` | 调出 A2UI 表单等待确认 |

## 异常处理

| 场景 | 处理 |
|------|------|
| 申请不存在 | 输出"未找到会诊申请 ID: $1"并停止 |
| 状态不匹配 | 输出阻断原因、当前状态和建议 |
| MCP 调用失败 | 输出错误摘要，不编造数据 |
| 无对应 action | 输出"当前状态无对应自动执行动作"并停止 |

## 与前端自动触发的关系

**两者并存，互不干扰**：

| 入口 | 触发方式 | 使用场景 |
|------|----------|----------|
| 前端 Vue Watch | 自动触发 | 用户点击患者进入会话 |
| 本 Skill (mdt-autoflow) | 手动/Job 调用 | CLI 调试、Job 批处理、系统集成 |

**前端自动触发机制保留不变**，本 Skill 作为额外调用入口供后端和 CLI 使用。
