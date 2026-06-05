---
name: medical-homepage-coding-assist
description: 辅助生成病案首页诊断、手术操作和 ICD 候选建议，所有编码结果必须人工确认。
metadata:
  category: null
  trigger: null
  tags: []
  priority: 10
  model: null
  model_fallback: null
  model_capability: []
  requires_mcp: []
  requires_skill: []
  system_prompt: null
  hidden: false
  agents: []
  version: 1.0.0
---

# 病案首页编码辅助

## 目标

根据病案首页、出院记录、手术记录、检查检验和诊疗经过证据，辅助生成诊断名称、主要诊断排序和 ICD 候选建议。

## 资源边界

本技能只能读取当前技能包内的 `references/...` 文件。不要读取 `master/...`、`fixtures/...`、`evaluation/...`、其他 Skill 的资源或外网资源。

必读资源：

- `references/homepage-coding-policy.json`
- `references/diagnosis-coding-policy.json`
- `references/document-type-map.json`
- `references/coding-output-schema.json`

如果必读资源缺失，停止本技能执行并报告“技能资源缺失”，不要降级为自由编码。

## 适用范围

适用于病案首页诊断、手术操作、ICD 候选和编码复核提示。

- 规则数：0
- 文书类型：`MEDICAL_RECORD_HOME`
- 执行模式：编码辅助与人工复核

## 输入

- 病案首页字段
- 出院诊断、入院诊断、手术操作、诊疗经过
- 检查检验和会诊证据
- 本地诊断术语和 ICD 候选查询结果
- 已有编码，可为空

## 输出

- 诊断候选和标准名称建议
- ICD 候选，不作为最终编码
- 主要诊断排序建议
- 手术操作编码候选
- 证据来源和置信度
- 人工确认清单

## 执行步骤

1. 读取 homepage-coding-policy、diagnosis-coding-policy、document-type-map 和 coding-output-schema。
2. 只处理 `MEDICAL_RECORD_HOME`；其他文书类型返回“不适用”。
3. 从出院记录、病案首页和诊疗经过中提取诊断、手术操作和转归证据。
4. 查询本地诊断术语和 ICD 候选，输出候选列表和证据，不做最终编码决定。
5. 对主要诊断排序给出依据、置信度和人工确认要求。
6. 对诊断冲突、证据不足、疑似并发症/合并症、手术操作不完整等情况输出复核项。
7. 输出符合 coding-output-schema 的结构化建议。

## 判定要求

- 不得输出“最终编码”“已编码完成”等表述。
- ICD 和主要诊断排序必须人工确认。
- 不得根据单一模板或模型常识新增诊断。
- 诊断、操作、并发症、合并症必须有病历证据。
- 与出院记录或首页现有字段不一致时，必须标记人工复核。
