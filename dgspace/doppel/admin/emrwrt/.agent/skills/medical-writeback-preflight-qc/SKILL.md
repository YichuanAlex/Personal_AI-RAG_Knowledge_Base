---
name: medical-writeback-preflight-qc
description: 在生成 XML patch、导出或保存草稿前汇总质控结果、阻断项和医生确认清单。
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

# 写入前质控

## 目标

在草稿导出、XML patch 生成或保存到 EMR 草稿区之前，对草稿、字段回填计划、证据来源和既有 QC findings 做最后的安全检查。

## 资源边界

本技能只能读取当前技能包内的 `references/...` 文件。不要读取 `master/...`、`fixtures/...`、`evaluation/...`、其他 Skill 的资源或外网资源。

必读资源：

- `references/preflight-policy.json`
- `references/qc-routing-policy.json`
- `references/document-type-map.json`
- `references/preflight-output-schema.json`

如果必读资源缺失，停止本技能执行并报告“技能资源缺失”，不要降级为无策略放行。

## 适用范围

适用于所有草稿导出、字段回填计划、XML patch 预览、XML patch 应用和 EMR 草稿保存前。

- 规则数：0
- 文书类型：所有已支持文书类型
- 执行模式：写入前安全门禁

## 输入

- 文书类型
- 草稿段落
- 字段回填计划
- 证据来源和需确认项
- 单文书 QC findings
- 跨文书一致性 findings
- 医生确认状态

## 输出

- `decision`：`PASS`、`REVIEW_REQUIRED` 或 `BLOCK`
- 阻断项
- 需医生确认项
- 可执行后续动作
- 不允许执行的动作
- 写入前摘要

## 执行步骤

1. 读取 preflight-policy、qc-routing-policy、document-type-map 和 preflight-output-schema。
2. 检查文书类型是否有对应写后 QC 路由；未质控时不得放行保存。
3. 检查草稿是否存在无来源事实、低置信度事实或未确认高风险字段。
4. 检查字段回填计划是否尝试覆盖保护字段、系统字段、签名字段或已有值。
5. 汇总单文书 QC、跨文书一致性 QC、字段校验和人工复核项。
6. 根据阻断策略输出 `PASS`、`REVIEW_REQUIRED` 或 `BLOCK`。
7. 仅当 `decision=PASS` 且医生确认保存动作时，才允许后续工具导出或保存草稿。

## 判定要求

- 本技能不新增单文书业务规则判定；业务规则由对应 QC Skill 完成。
- 存在无来源核心事实时必须阻断。
- 存在未确认高风险字段时不得自动保存。
- 存在签名、提交、原始 EMR 写回、删除患者数据意图时必须阻断。
- 输出必须明确可执行动作和禁止动作。
