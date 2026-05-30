---
name: PPT_skill
description: >
  使用 PptxGenJS 从零创建 .pptx 演示文稿，基于 MCP 患者数据生成 MDT 病例讨论 PPT。
  包含封面、患者小结、关键数据、治疗情况、重点摘要等页面。
---

# MDT 病例讨论 PPT 生成（PPTX）

## 执行原则

- 直接生成完整 PPTX，不询问风格偏好
- 内容来源于 MCP 患者画像数据，有则展示，无则标注"待补充"
- 使用预编译的 `scripts/generate_pptx.js` 脚本，避免每次动态生成代码

## 前置依赖

```bash
npm install -g pptxgenjs
```

字体使用 Windows 系统内置宋体（SimSun），无需额外安装。

## 执行流程

### 1. 获取数据

通过 MCP 工具获取患者数据：

| MCP 工具 | 获取数据 |
|---------|---------|
| `consultation_application_page` / `consultation_application_find_by_patient` | 患者基本信息（姓名、性别、年龄）、初步诊断、会诊目的、紧急程度 |
| `consultation_patient_profile_find_by_patient` | 病情摘要、检验结果、检查结果、治疗情况 |
| `query_medtech_report_list` | 医技报告列表（类型+日期） |
| `query_medtech_lis_report_detail` / `query_medtech_ris_report_detail` | 报告明细（按需） |

### 2. 构建输入 JSON

按 `scripts/data_schema.json` 格式将数据组织为 JSON 文件，保存到临时路径。
数据格式参考: [scripts/data_schema.json](scripts/data_schema.json)

关键规则:
- 有数据则填入，无数据则字段置 `null` 或省略，脚本会自动标注"待补充"
- `examinations[].findings` 每条为一句结论，每条 1 行
- `labResults[].items[].status` 取 `"normal"` / `"high"` / `"low"`，异常项自动标橙色
- `discussionPoints` 每类 `items` 不超过 6 条，超出自动拆页
- `missingData[].urgency` 取 `"emergency"` / `"recommended"` / `"optional"`
- 完整报告原文放 `detailText` 字段，脚本自动写入幻灯片备注
- 病情摘要长文本放 `conditionSummary`，超过 500 字自动入备注

### 3. 运行脚本

```bash
node mdt-agt/skills/PPT_skill/scripts/generate_pptx.js --data <临时JSON路径> [--output <输出目录>]
```

脚本自动完成:
- 封面页生成（多患者时每人独立封面）
- 患者小结（双卡片布局，超 400 字自动拆分）
- 关键数据（检查+检验双卡片，内容多时按类型拆页）
- 治疗情况（单卡片布局，详细经过入备注）
- 重点摘要（三列卡片，超过 3 类自动续页）
- 资料补充提醒（按紧急/建议/可选分层）
- 附录页（检验数据表自动分页，每页 ≤11 行）
- 内容超限自动转入备注/附录

### 4. 输出

脚本 stdout 自动包含 `===AGENTRT_OUTPUT_FILE:{path}===` 标记，前端识别后展示下载链接。

Chat 输出格式：

```
【MDT病例讨论PPT】
PPT状态: 草稿 ✓
病例总数: {N}例
生成时间: {时间}
文件路径: {文件路径}
```

## 配置文件

样式、字号、坐标、内容阈值等参数统一由 [pptx_config.json](pptx_config.json) 管理。脚本运行时自动读取。

| 配置块 | 内容 |
|--------|------|
| `theme.colors` | 配色方案（navy/accent/orange/green 等 9 色） |
| `theme.shadow` | 卡片阴影参数 |
| `font` | 字体族 + 各场景字号（封面/标题/卡片/附录） |
| `slide` | 幻灯片尺寸 + 页边距 |
| `layout` | 各页面元素坐标（封面/双卡/单卡/三列/附录） |
| `contentLimits` | 内容分页阈值（3000 字/400 字/14 行/11 行表格） |
| `output` | 输出目录 + 文件名模式 |
| `appendix` | 附录分页规则（拆分类别 + 页码标记格式） |

## 页面结构（参考）

| 页面 | 内容 |
|------|------|
| 封面 | "MDT 病例讨论" + 患者 + 生成时间 + 病例总数 |
| 患者小结 | 诊断、TNM分期、转移情况、合并症（双卡片布局） |
| 关键数据 | 检查结果（CT/病理/基因）+ 检验结果（双卡片布局） |
| 治疗情况 | 当前方案、已完成周期、疗效评估 |
| 重点摘要 | 三列卡片：诊断要点 / 关键发现 / 待讨论事项 |

## 大量内容处理策略（脚本自动执行）

- 总字数 > 3000 字 → 自动启用"摘要+分层"模式
- 单页 > 400 字 → 自动拆页，禁止缩小字号
- 检验数据 > 8 项 → 自动生成附录表格
- 讨论点 > 12 条 → 超出部分入附录
- 长报告/病史 → 自动写入幻灯片备注（演示者视图可查看）

## PptxGenJS 注意事项

- 颜色禁止带 `#` 前缀（PptxGenJS 会损坏文件）
- 字体统一 `SimSun`（宋体），英文/数字回退 Arial
- 禁止共用 option 对象（PptxGenJS 会就地修改）
- 禁止为缺失数据编造内容，脚本自动标注"待补充"