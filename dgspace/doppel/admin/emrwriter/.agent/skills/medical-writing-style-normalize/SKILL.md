---
name: medical-writing-style-normalize
description: 在不新增事实的前提下统一病历语言、段落结构、时间表达、术语和院内模板风格。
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

# 病历书写风格规范化

## 目标

对已生成或医生提供的病历草稿进行医学书写风格规范化，使其符合病历文书常见结构、术语和院内表达要求。

## 资源边界

本技能只能读取当前技能包内的 `references/...` 文件。不要读取 `master/...`、`fixtures/...`、`evaluation/...`、其他 Skill 的资源或外网资源。

必读资源：

- `references/style-guide.json`
- `references/terminology-policy.json`
- `references/document-type-map.json`
- `references/style-output-schema.json`

如果必读资源缺失，停止本技能执行并报告“技能资源缺失”，不要降级为自由润色。

## 适用范围

适用于所有病历草稿、段落改写、病历模板填充后的语言规范化。

- 规则数：0
- 文书类型：所有已支持文书类型
- 执行模式：事实保持型改写

## 输入

- 文书类型
- 草稿段落
- 来源映射
- 医生指定的风格要求
- 院内模板表达约束

## 输出

- 规范化后的段落
- 变更摘要
- 未改写原因
- 事实保持检查结果
- 仍需医生确认的内容

## 执行步骤

1. 读取 style-guide、terminology-policy、document-type-map 和 style-output-schema。
2. 保留原草稿的事实边界，不新增症状、体征、诊断、检查、治疗和医嘱。
3. 统一段落标题、时间表达、标点、否定表达、医学术语、缩写和单位。
4. 删除重复、口语化或模板占位表达，但不得删除有证据来源的关键事实。
5. 对可能改变医学含义的改写，保留原句并标记需医生确认。
6. 输出规范化草稿和变更摘要。

## 判定要求

- 只允许做表达、格式和结构规范化，不允许新增临床事实。
- 不得把“不详”“未提供”“无证据”改写为确定性阴性或阳性结论。
- 对诊断名称、检查结果、用药剂量、时间和医嘱不得擅自同义替换。
- 涉及医学含义变化时必须标记人工确认。
- 保持 sourceEvidence 映射，不得丢失事实来源。
