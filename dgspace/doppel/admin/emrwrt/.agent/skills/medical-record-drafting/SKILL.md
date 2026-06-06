---
name: medical-record-drafting
description: 基于已授权证据、模板和文书类型生成病历草稿，并输出事实来源、置信度和需医生确认项。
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

# 病历草稿书写

## 目标

在不新增病历事实的前提下，根据已解析病历、院内授权查询结果、医生输入和本地模板生成病历草稿。

## 资源边界

本技能只能读取当前技能包内的 `references/...` 文件。不要读取 `master/...`、`fixtures/...`、`evaluation/...`、其他 Skill 的资源或外网资源。

必读资源：

- `references/writing-policy.json`
- `references/document-type-map.json`
- `references/section-template-map.json`
- `references/evidence-policy.json`
- `references/draft-output-schema.json`

如果必读资源缺失，停止本技能执行并报告“技能资源缺失”，不要降级为无模板、无证据约束的自由书写。

## 适用范围

适用于入院记录、首次病程记录、出院记录、会诊意见记录和门诊病历的草稿生成、续写和改写。

- 规则数：0
- 文书类型：`ADMISSION_RECORD`、`FIRST_COURSE_RECORD`、`DISCHARGE_RECORD`、`CONSULTATION_RECORD`、`OUTPATIENT_RECORD`
- 执行模式：证据约束生成

## 输入

- 标准文书类型
- 已解析字段、正文段落和文书标题
- 医生输入的补充事实或书写要求
- 检查、检验、会诊、医嘱、既往文书等证据摘要
- 本地模板或段落模板
- 已有草稿，可为空

## 输出

- 按段落组织的病历草稿
- 每段事实来源 `sourceEvidence`
- 置信度 `confidence`
- 无证据或低置信度的 `needsConfirm`
- 不应写入的排除项 `excludedFacts`

## 执行步骤

1. 读取 writing-policy、document-type-map、section-template-map、evidence-policy 和 draft-output-schema。
2. 校验文书类型是否在本技能适用范围内；病案首页只输出“不适用”，交给编码辅助 Skill。
3. 汇总输入证据，按来源分为医生明确输入、当前病历字段、既往文书、检查检验、医嘱、会诊和模板。
4. 对每个目标段落选择对应模板，只填入已有证据支持的事实。
5. 对时间、诊断、检查结果、治疗经过、医嘱和转归等高风险事实，必须绑定来源；来源不足时放入 `needsConfirm`。
6. 对用户要求“美化、扩写、补全”的内容，只做医学书写表达整理，不补充新事实。
7. 输出符合 draft-output-schema 的结构化草稿。

## 判定要求

- 不得编造病史、诊断、检查结果、治疗经过、手术、医嘱、转归或随访要求。
- 每个核心医学事实必须有来源；无法定位来源时必须标记 `requiresDoctorConfirmation=true`。
- 不把模板占位句当作患者事实。
- 不输出可被误认为已经提交或签名的表述。
- 不直接修改 XML，不生成 patch，不保存文件；这些动作交给字段回填和工具，并必须确认。
