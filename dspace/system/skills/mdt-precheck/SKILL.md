---
name: mdt-precheck
description: >
  MDT会诊资料管理：资料完整性检查 → 讨论问题清单生成 → 清单审核落库。
  当用户需要对MDT会诊患者进行资料管理时触发，包括：(1) 检查患者会诊资料是否完整、是否过期，
  (2) 资料完整时生成待讨论问题清单。
---

# MDT 会诊资料管理

## 执行原则

- 禁止臆造患者信息，必须从 HIS 系统获取数据
- 禁止手写检查逻辑，必须按 SWRL 规则推理
- 缺失资料提醒发给秘书（不直接通知医生）
- 资料不完整时禁止生成讨论问题清单
- **本 Skill 不更新 `mdtStatus`**（资料准备仅阻塞会诊开始，不影响排期状态）

## 流程

```
数据获取 → 资料检查
  ├─ 缺失/超期 → 提醒秘书 → 秘书通知医生补充 → 重新检查
  └─ 完整 → 生成讨论问题清单(草稿) → [秘书审核] → 落库到 MDT_DISCUSSION_QUESTION_LIST
```

方括号内为人工操作（秘书），AI 在交接点输出结果后等待。

## 参考文件

| 文件 | 何时读取 |
|------|---------|
| [交付物模板](references/templates.md) | 输出结果时 |
| [讨论问题推导规则](references/discussion_rules.md) | 生成讨论问题清单时 |
| [MCP工具参数](references/mcp_tools.md) | 调用MCP工具时 |
| [SWRL规则摘要](references/swrl_rules.md) | 资料检查时（时效阈值+病种资料要求） |

## Step 1: 数据获取

从用户消息提取 `patient_name` 或 `patient_id`，按优先级调用 MCP 工具：

1. 获取会诊申请：`consultation_application_page`（按姓名模糊搜索）或 `consultation_application_find_by_patient`（按患者ID）
2. **状态校验**：筛选 `mdtStatus` 为以下之一的申请，其余状态拒绝执行并提示当前状态
   - `399825202`（待审查）— 准入审核与会诊资料管理可并行
   - `399825203`（待排期）
   - `399825205`（待准备）
3. 若多条符合条件的申请，按申请时间倒序取最新的一条
4. 获取患者画像：`consultation_patient_profile_find_by_patient`
5. 获取医技报告：`query_medtech_report_list`（含报告日期）
6. 可选获取报告明细：`query_medtech_lis_report_detail` / `query_medtech_ris_report_detail`

> **状态约束**：本 Skill 只处理待审查（399825202）、待排期（399825203）和待准备（399825205）的申请，不修改任何状态。
> MCP 工具完整参数参见 [references/mcp_tools.md](references/mcp_tools.md)。

## Step 2: 资料完整性检查

读取 [swrl_rules.md](references/swrl_rules.md) 中的规则摘要，按条件逻辑做结构化判断（非调用推理引擎）：

1. **时效性检查**（6.1节，规则1-4）：逐项计算报告日期距今天数，与规则阈值对比
2. **完整性检查**（6.2节，规则5-7）：根据诊断匹配病种，按必需资料列表逐项核查
3. 计算评分：`通过项数 / 总检查项数`（0.0 ~ 1.0）


## Step 3a: 资料缺失 → 输出提醒

按 [templates.md](references/templates.md) 中的"资料检查结果模板"输出，提醒秘书联系接诊医生补充资料。

### A2UI 补充交互

资料缺失时，若需要向秘书追问具体缺失项或补充细节，使用 `ask_question` 工具：
- 场景：某项资料状态不明（如"CT报告是否已更新？"、"病理报告是否在本院？"）
- 用法：`ask_question` 发送简短选择题或确认题，答案仅用于推理，不写入数据库
- 约束：不得使用 preset A2UI 表单替代 ask_question（本 Skill 无对应 preset 表单）

## Step 3b: 资料完整 → 生成讨论问题清单

按 [discussion_rules.md](references/discussion_rules.md) 中的推导规则生成问题，按 [templates.md](references/templates.md) 中的"待讨论问题清单模板"输出草稿。

输出后等待秘书审核确认。

## Step 4: 讨论问题清单落库

秘书确认清单后，调用 MCP 工具 `consultation_session_record_save` 将清单持久化到 **MDT_DISCUSSION_QUESTION_LIST** 表。

### 落库参数映射

| MCP 字段 | 值 | 说明 |
|---------|-----|------|
| `sessionRecordId` | 自动生成 UUID | 讨论问题清单唯一标识 |
| `arrangementId` | 从 Step 1 获取的会诊安排 ID | 关联会诊安排 |
| `sessionType` | `2`（讨论问题清单） | 会诊类型枚举值 |
| `sessionContent` | 讨论问题清单 JSON | 结构见下方 |
| `modifierBy` | 秘书用户 ID | 落库操作人 |

### sessionContent 结构

```json
{
  "applicationId": "会诊申请ID",
  "patientId": "患者ID",
  "patientName": "患者姓名",
  "diagnosis": "初步诊断",
  "discussionItems": [
    {
      "order": 1,
      "question": "讨论问题内容",
      "source": "推导依据（会诊目的/资料发现/推导规则）",
      "priority": "高/中/低"
    }
  ],
  "generatedBy": "AI",
  "generatedAt": "生成时间ISO格式"
}
```

### 落库成功后输出

```
【待讨论问题清单 · 已落库】
清单ID: {sessionRecordId}
关联申请: {applicationId}
病例: {患者姓名}
讨论问题数: {N}条
落库时间: {时间}
数据表: MDT_DISCUSSION_QUESTION_LIST
```

### 落库失败处理

- MCP 调用异常 → 提示秘书手动落库，输出完整清单内容供复制
- 重复落库（同 applicationId 已存在） → `consultation_session_record_save` 会自动更新

## 异常处理

| 场景 | 处理 |
|------|------|
| MCP 工具调用失败 | 提示系统暂不可用，建议稍后重试；不编造数据 |
| 患者不存在 | 提示"未找到该患者的会诊记录" |
| 诊断无法匹配病种 | 标记 NeedVerification，提示秘书人工确认 |
| 申请状态不匹配 | 提示"该申请当前状态为 {mdtStatus}（{状态名}），会诊资料管理仅支持待审查（399825202）、待排期（399825203）和待准备（399825205）状态" |
| 规则文件读取失败 | 使用 [swrl_rules.md](references/swrl_rules.md) 中的降级方案：实验室30天、CT 90天、病理180天、基因365天；SCLC需CT+病理+基因，NSCLC需CT+病理，良性肿瘤需CT+病理 |

## 批量处理

批量检查多患者时：通过 `consultation_application_page` 分页查询，**筛选 `mdtStatus` 为 399825202（待审查）、399825203（待排期）或 399825205（待准备）的申请**，逐个执行 Step 1-2，按 Complete/Incomplete 分组汇总输出。

## MCP 工具白名单

| 工具 | 用途 | 权限 |
|------|------|------|
| `consultation_application_page` | 分页查询申请 | 只读 |
| `consultation_application_find_by_patient` | 按患者ID查询申请 | 只读 |
| `consultation_patient_profile_find_by_patient` | 获取患者画像 | 只读 |
| `query_medtech_report_list` | 获取医技报告列表 | 只读 |
| `query_medtech_lis_report_detail` | 获取LIS报告明细 | 只读 |
| `query_medtech_ris_report_detail` | 获取RIS报告明细 | 只读 |
| `consultation_session_record_save` | **讨论问题清单落库** | **写入** |

> `consultation_session_record_save` 仅在 Step 4（秘书确认后落库）时调用，其他步骤不写入任何数据。
