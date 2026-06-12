# MDT 会诊状态码映射表

## 状态码定义

| mdtStatus | 状态名称 | 说明 |
|-----------|----------|------|
| 399825201 | 待接收 | 申请已提交，等待接收审核 |
| 399825202 | 待审查 | 已接收，等待资格审核通过 |
| 399825203 | 待排期 | 审核通过，等待安排会诊时间 |
| 399825205 | 等待会诊 | 排期已确认，等待会诊开始 |
| 399825206 | 已延期 | 会诊时间已延期 |
| 399825207 | 待开始 | 会诊准备完成，等待正式开始 |
| 399825208 | 已取消 | 会诊已取消 |
| 399825209 | 待总结 | 会诊进行中/已完成，等待生成意见书 |
| 399825210 | 待归档 | 意见书已发布，等待归档（**auto-flow 终态**） |
| 399825211 | 已归档 | 会诊流程结束 |

## mdtStatus → actionName 映射

```text
mdtStatus          → actionName
─────────────────────────────────────────────────────────
399825201          → accept_and_qualification_precheck
399825202          → qualification_precheck / schedule_request_transit
399825203          → schedule_plan / start_consultation / pre_consultation_prepare
399825206          → schedule_plan / start_consultation / pre_consultation_prepare
399825207          → consultation_record / generate_opinion_transit / pre_consultation_prepare
399825209          → generate_opinion_doc / opinion_publish
─────────────────────────────────────────────────────────
399825205          → schedule_wait（等待会诊开始，无需执行）
399825208          → 已取消，不执行
399825210          → 【流程完成】，不执行
399825211          → 已归档，不执行
```

## 新增 action 说明

| actionName | 说明 | A2UI 暂停点 |
|------------|------|-------------|
| schedule_request_transit | coordinator 202→203 | 无 |
| start_consultation | 推进至 399825207 | 会诊签到单（可选） |
| consultation_record | mdt-record 会诊记录 | 会诊签到单（可选） |
| generate_opinion_transit | coordinator 207→209 | 无 |
| opinion_publish | 发布→399825210 | mdt 意见书 |

## 状态流转图

```text
399825201(待接收)
    ↓ accept_and_qualification_precheck
399825202(待审查)
    ↓ qualification_precheck / schedule_request_transit
399825203(待排期)
    ↓ schedule_plan / start_consultation
399825205(等待会诊) / 399825206(已延期)
    ↓ pre_consultation_prepare（补偿）
399825207(待开始)
    ↓ consultation_record / generate_opinion_transit
399825209(待总结)
    ↓ generate_opinion_doc / opinion_publish
399825210(待归档) ← auto-flow 终态
    ↓ 人工 archive_complete
399825211(已归档)
```

## 兼容性校验规则

当用户显式指定 actionName 时，需校验与当前 mdtStatus 的兼容性：

| actionName | 允许的 mdtStatus |
|------------|------------------|
| accept_and_qualification_precheck | 399825201 |
| qualification_precheck | 399825202 |
| schedule_request_transit | 399825202 |
| schedule_plan | 399825203, 399825206 |
| pre_consultation_prepare | 399825203, 399825206, 399825207（需已有有效排期） |
| start_consultation | 399825203, 399825206（需已有有效排期） |
| consultation_record | 399825207 |
| generate_opinion_transit | 399825207 |
| generate_opinion_doc | 399825209 |
| opinion_publish | 399825209 |

**不匹配时的阻断提示**：

```text
【执行阻断】
申请 ID: {applicationId}
当前状态: {mdtStatus}
阻断原因: {reason}
建议: {suggestion}
```

## 输出哨兵（Orchestrator 解析）

| 前缀 | AUTO_STATUS |
|------|-------------|
| `【等待确认】` | waiting_user (2) |
| `【执行阻断】` | failed (4) |
| `【流程完成】` | completed (3) |
| `【执行完成】` + mdtStatus=399825210 | completed (3) |
