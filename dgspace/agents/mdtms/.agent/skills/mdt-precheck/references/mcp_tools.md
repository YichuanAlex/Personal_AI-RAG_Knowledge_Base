# MCP 工具参考

## 数据获取工具

| 工具 | 用途 | 关键参数 |
|---|---|---|
| `consultation_application_get_by_id` | 按申请 ID 查询会诊申请 | `applicationId` |
| `consultation_application_find_by_stage` | 批量处理时按状态查询申请 | `mdtStatus` |
| `consultation_patient_profile_find_by_application` | 按申请查询患者画像 | `applicationId` |
| `consultation_arrangement_find_by_application` | 按申请查询会诊安排 | `applicationId` |
| `query_medtech_report_list` | 查询医技报告列表，含报告日期用于时效性判断 | `personId=application.patientRoleId`, `encounterId`, `pageType` |
| `query_medtech_lis_report_detail` | 查询 LIS 检验报告明细 | `tabId`, `medtechRptId` |
| `query_medtech_ris_report_detail` | 查询 RIS 检查报告明细 | `tabId` |

## 讨论问题清单工具

| 工具 | 用途 | 关键参数 |
|---|---|---|
| `consultation_pending_problem_find_by_application` | 查询既有待讨论问题 | `applicationId` |
| `consultation_pending_problem_save` | 保存秘书确认后的待讨论问题 | `pendingProblemId`, `applicationId`, `problem`, `solution`, `modifierBy` |

### ID 格式要求

**重要**：`pendingProblemId` 必须是**纯数字格式**（Long 类型）。

| 参数 | 格式要求 | 正确示例 | 错误示例 |
|---|---|---|---|
| `pendingProblemId` | 纯数字 Long | `"1001"`, `"500452610839957504"` | `"54-problem-1"` ❌ |
| `applicationId` | 纯数字 Long | `"54"` | `"app-54"` ❌ |
| `modifierBy` | 纯数字 Long | `"1"` | `"user-1"` ❌ |

**ID 生成方法**：
1. 先调用 `consultation_pending_problem_find_by_application(applicationId)` 查询既有记录
2. 若有既有记录：使用既有 ID 进行更新
3. 若无既有记录：使用雪花 ID 或较大数字序列（如 `1001`、`1002`）生成新 ID
4. **禁止使用字符串组合格式**（如 `{applicationId}-problem-{序号}`）

## 使用约束

- 会诊画像查询优先且只能使用 `consultation_patient_profile_find_by_application(applicationId)`。
- 不使用仅按 patientId 查询画像的路径作为会诊画像主路径。
- `query_medtech_report_list.personId` 实际映射外部接口 `bizRoleId`，必须使用 application 的 `patientRoleId`；不得使用 `patientId`。缺少 `patientRoleId` 时不要调用该工具。
- 不使用无筛选分页查询后自行筛选批量申请；批量处理按状态调用 `consultation_application_find_by_stage`。
- 所有保存动作都必须通过 MCP/tool，不描述物理表名。
