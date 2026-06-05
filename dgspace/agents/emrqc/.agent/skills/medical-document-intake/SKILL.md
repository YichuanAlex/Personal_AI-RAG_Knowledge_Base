---
name: medical-document-intake
description: 接收 XML 病历包，完成脱敏边界、文书分类、正文和字段标准化。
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

# 病历文书接收与分类

## 目标

接收 XML 病历包，完成脱敏边界、文书分类、正文和字段标准化。

## 资源边界

本技能只能读取当前技能包内的 `references/...` 文件。不要读取 `master/...`、`fixtures/...`、`evaluation/...`、其他 Skill 的资源或外网资源。

必读资源：

- `references/classification-policy.json`
- `references/redaction-policy.json`
- `references/document-type-map.json`
- `references/xml-field-normalization.json`
- `references/output-schema.json`

如果必读资源缺失，停止本技能执行并报告“技能资源缺失”，不要降级为无规则推断。

## 适用范围

适用于所有病历文书进入质控前的解析、分类、脱敏检查和标准化准备。

- 规则数：0
- 文书类型：无固定文书类型
- 执行模式：无规则执行模式

## 输入

- 原始 XML 或 XML 病历包
- 文件名、病历名称字段、BodyText、XInputField

## 输出

- 标准文书类型
- 结构化字段列表
- 正文段落列表
- 脱敏风险提示

## 执行步骤

1. 读取 references/classification-policy.json、references/redaction-policy.json、references/document-type-map.json 和 references/xml-field-normalization.json。
2. 按病历名称字段、BodyText 标题、关键段落特征、文件名的优先级分类。
3. 识别“入院记录（癫痫）.xml”这类文件名误导场景；正文为会诊申请、会诊目的、会诊意见时归为 CONSULTATION_RECORD。
4. 提取 BodyText、XInputField、字段名、字段值、数据元编码、控件类型和可空属性。
5. 输出分类结果和标准化结构，不对具体质控规则作最终判定。

## 判定要求

- 每个 finding 必须能追溯到 `references/rules.json` 中的规则；无规则依据时只输出观察或证据摘要，不输出质控问题。
- 证据必须给出字段路径或段落路径，并输出脱敏证据片段。
- `semantic`、`knowledge`、诊疗合理性、高风险或低置信度结论必须标记人工复核。
- 不得输出未脱敏患者身份信息，不得修改或写回原始病历。
