# MDT会诊记录与文书生成Skill 执行指南 (统一参考手册)

本手册整合了 `mdt-record/references` 目录下的所有规范，定义了在执行 MDT 记录与文书生成任务时必须遵守的字段结构、审计契约以及合规边界。

---

## 1. 核心字段定义 (Field Definitions)

所有 Tool 输出及上下文对象必须严格遵循以下字段结构（基于 `record_context.schema.json`）：

### 1.1 基础元数据
- `schema_version`: 事实结构与文书模板版本（必填）。
- `skill_version`: Skill 执行规范版本。
- `ruleset_version`: 术语规则包版本。

### 1.2 会诊与患者上下文 (`consultation`, `patient`)
- **会诊信息**: `consultationId`, `applicationId`, `arrangementId`, `topic`, `mdtDate`（必填）；`venue`（地点）, `sourceScheduleFile`（来源排期文件）。
- **患者信息**: `patientId`, `displayName`（必填）；`gender`, `age`, `summary`（病情摘要）。

### 1.3 讨论内容与结构化产物
- **讨论议题 (`discussion_questions`)**: `questionId`, `questionText`, `source` (mcp/manual), `answered` (是否已回答)。
- **讨论记录 (`discussion_records`)**: `recordId`, `speaker`, `content` (原文), `normalized_content` (规范化文本), `speakerConfidence` (置信度)。
- **术语报告 (`terminology_report`)**: `status` (passed/need_manual_review/failed), `items` (包含原文、规范文本及置信度)。
- **文书草稿 (`opinion`)**: `mdtOpinion` (意见正文), `opinionType`, `aiGeneratedNotice` (AI 生成标识), `reviewStatus` (draft/approved/rejected)。
- **意见录入与参诊上下文 (`opinion_entry`)** (在 `opinion_entry` 模式下自动映射):
    - `arrangementId`/`consultationId` -> 会诊 ID（必填）
    - `modifierBy`/`expertId` -> 专家 ID（必填）
    - `encounterDeptId`/`expertDeptId` -> 专家科室（必填）
    - `mdtDate`/`recordTime` -> 录入时间（必填，默认系统当前时间）
    - `opinionType`/`mdtStage` -> 会诊阶段/意见类型（必填）

---

## 2. 审计要求 (Audit Requirements)

执行过程必须生成审计日志，满足以下契约：

### 2.1 审计契约字段 (`audit_contract.yaml`)
- **必须字段**: `run_id`, `consultation_id`, `patient_id`, `execution_mode` (realtime/batch), `final_status`, `schema_version`, `ruleset_version`。
- **可选字段**: `terminology_mapping_log` (校准日志), `generated_document_ref` (文书存储引用), `error_code` (阻断错误码)。

### 2.2 写入与存储策略 (`audit_write_policy.yaml`)
- **写入模式**: 开发环境全量 (`full`)，生产环境建议仅记录失败 (`fail_only`) 或关闭。
- **采样策略**: 建议抽样率 `0.2` (`sample`)。
- **保留期限**: 自动清理周期为 `7` 天。
- **存储路径**: `.workbuddy/audit/mdt-record`。

---

## 3. 安全合规与执行边界 (Compliance & Boundaries)

### 3.1 验证策略 (`validation_policy.yaml`)
- **严格模式**: 开启。
- **黄灯门控 (触发人工审核)**：
    - 缺失必填字段。
    - 检测到讨论记录为空（要求人工补充）。
    - 待讨论问题清单与会中讨论回应数量不匹配。
    - 议题存在明显分歧且未形成共识结论。
- **阻断行为**: 字段类型非法直接 `reject`。

### 3.2 合规红线 (Security Boundaries)
- **数据不可见性**: 最终生成的文书严禁透出：
    - 内部工具调用日志、原始转录底稿。
    - 未经术语规范化的口语化交流记录。
    - 非脱敏的系统调试信息。
- **存储限制**: 患者病历、检查检验及音视频资料不得写入未授权的外部系统。
- **AI 声明**: 所有生成的初稿必须包含：“AI生成，仅供人工修正与审核，未签发前不得作为临床执行依据。”

### 3.3 触发模式约束 (`trigger_modes.md`)
- **实时模式**: 关注语音流持续处理，推送阶段性总结。
- **批量模式**: 关注全局结构化抽取及完整的门控校验。
- **补跑模式**: 仅执行推理和填充逻辑，禁止重复请求外部音频处理服务。
- **意见录入模式 (`opinion_entry`)**:
    - **拦截规则**: 拦截常规 AI 问答、推理、分析，输入内容直接判定为专家会诊意见本身。
    - **无损入库**: 提取和解析用户输入为 `mdtOpinion`，自动关联 `arrangementId`, `modifierBy`, `encounterDeptId`, `mdtDate`, `opinionType` 必填参数，直接调用 `consultation_opinion_save` 进行实时写库。
    - **免除部分校验**: 绕过复杂的共识提炼和议题对比校验（不强制要求回应全部议题），只专注于该专家意见的完整录入与确认状态返回。
