# MCP 工具参考

## 数据获取工具（Step 1）

| 工具 | 用途 | 关键参数 |
|------|------|---------|
| `consultation_application_page` | 分页查询会诊申请列表（支持按患者姓名模糊搜索） | page, size, patientName(可选) |
| `consultation_application_find_by_patient` | 按患者ID查询会诊申请 | patientId |
| `consultation_patient_profile_find_by_patient` | 查询患者画像（含病情摘要、检查结果摘要、诊疗情况） | patientId |
| `query_medtech_report_list` | 查询医技报告列表（LIS/RIS，含报告日期用于时效性判断） | personId, encounterId, pageType |
| `query_medtech_lis_report_detail` | 查询LIS检验报告明细 | reportId |
| `query_medtech_ris_report_detail` | 查询RIS检查报告明细 | reportId |

## 辅助工具

| 工具 | 用途 | 关键参数 |
|------|------|---------|
| `consultation_participant_find_by_arrangement` | 查询会诊参与者（获取专家信息） | arrangementId |
