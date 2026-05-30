"""MDT Record 工具定义

将 tool_common + 7 个业务工具定义合并为单文件。
每个工具对应一个 section，按 TOOL-01 ~ TOOL-07 编号排列。

工具清单：
  REC_TOOL_001  会诊任务查询
  REC_TOOL_002  诊前信息读取
  REC_TOOL_003  语音识别文字转写
  REC_TOOL_004  语音人声识别/对应修改
  REC_TOOL_005  医学术语本体与专科词库校准
  REC_TOOL_006  MDT文书模板生成
  REC_TOOL_007  外部会话文本导入
"""

from __future__ import annotations

import os
import re
from dataclasses import dataclass, field
from datetime import datetime
from pathlib import Path
from typing import Any, Callable, Dict, List, Literal, Optional
from xml.etree import ElementTree as ET


# ═══════════════════════════════════════════════════════════════════════════════
# 公共类型 (原 tool_common.py)
# ═══════════════════════════════════════════════════════════════════════════════

JsonSchema = Dict[str, Any]


@dataclass
class ToolExecutionContext:
    request_id: Optional[str] = None
    actor: Optional[Dict[str, str]] = None
    now: Optional[str] = None
    adapters: Optional[Dict[str, Callable[..., Any]]] = None


@dataclass
class McpToolBinding:
    """MCP Server 中的工具绑定"""
    mcp_tool: str
    purpose: str
    required: bool
    requires_description_lookup: bool = False


@dataclass
class McpInvocationStep:
    order: int
    gateway_tool: Literal["mcp_get_tool_description", "mcp_call_tool"]
    target_mcp_tool: str
    purpose: str
    parameter_source: str


@dataclass
class ToolDefinition:
    name: str
    tool_id: str
    display_name: str
    description: str
    atomic: bool
    source_skills: List[str]
    mcp_bindings: List[McpToolBinding]
    trigger: List[str]
    input_schema: JsonSchema
    output_schema: JsonSchema
    compliance: List[str]
    execute: Callable[..., Any]
    mcp_invocation_plan: List[McpInvocationStep] = field(default_factory=list)


def make_executor(adapter_name: str, extra_adapters: Optional[Dict[str, Any]] = None) -> Callable[..., Any]:
    """通用执行器工厂，自动将调用委托给对应的 adapter"""
    async def _execute(input_data: Any, context: Optional[ToolExecutionContext] = None) -> Any:
        ctx = context or ToolExecutionContext()
        adapter = (ctx.adapters or {}).get(adapter_name)
        if adapter is None:
            raise RuntimeError(f"Missing adapter for {adapter_name}.")
        if extra_adapters:
            enriched = dict(ctx.adapters or {})
            enriched.update(extra_adapters)
            ctx = ToolExecutionContext(
                request_id=ctx.request_id, actor=ctx.actor, now=ctx.now, adapters=enriched
            )
        return await adapter(input_data, ctx)
    return _execute


# ═══════════════════════════════════════════════════════════════════════════════
# TOOL-01  诊前信息读取 (REC_TOOL_002)
# ═══════════════════════════════════════════════════════════════════════════════

MaterialType = Literal[
    "medical_record", "lab_result", "imaging_summary", "pathology_summary",
    "treatment_history", "pre_mdt_summary", "discussion_question", "document_template",
]
PurposeType = Literal["pre_meeting_context", "in_meeting_evidence_linking", "document_generation"]


@dataclass
class ConsultationMaterialReadInput:
    consultation_id: str
    patient_id: str
    material_types: List[MaterialType]
    purpose: PurposeType
    application_id: Optional[str] = None
    schedule_file: Optional[str] = None
    evidence_window: Optional[Dict[str, str]] = None


@dataclass
class PatientSummary:
    patient_id: str
    chief_problem: Optional[str] = None
    diagnosis_summary: Optional[str] = None
    treatment_history: Optional[str] = None
    pre_mdt_summary: Optional[str] = None


@dataclass
class Evidence:
    evidence_id: str
    type: str
    title: str
    summary: str
    source_system: str
    occurred_at: Optional[str] = None
    confidence: Optional[float] = None


@dataclass
class DocumentTemplate:
    template_id: str
    template_name: str
    document_type: str
    required_fields: List[str] = field(default_factory=list)


@dataclass
class ConsultationMaterialReadOutput:
    patient_summary: PatientSummary
    evidences: List[Evidence]
    discussion_questions: List[str]
    document_templates: List[DocumentTemplate]
    missing_fields: List[str]
    audit_ref: str


consultation_material_read_tool = ToolDefinition(
    name="consultation_material_read",
    tool_id="REC_TOOL_002",
    display_name="诊前信息读取工具",
    description=(
        "主要按MCP协议获取会前精炼病情摘要和\"MDT会诊待讨论问题清单\"。"
        "精炼病情摘要优先来自患者画像工具，待讨论问题来自待讨论问题工具；"
        "每次MCP查询必须先调用 mcp_get_tool_description 获取目标工具详细参数，"
        "再调用 mcp_call_tool 执行工具。"
    ),
    atomic=True,
    source_skills=["MDT-REC-SKILL-01", "MDT-REC-SKILL-05"],
    mcp_bindings=[
        McpToolBinding("read_schedule_json", "可读取项目 Case 排期文件作为会诊、患者和申请上下文补充；不得替代 MCP 服务作为精炼病情摘要和待讨论问题的主要来源。", False),
        McpToolBinding("consultation_patient_profile_find_by_patient", "根据患者ID获取患者画像，主要提取 conditionSummary、initialDiagnosis、mdtPurpose、treatmentSituation 等字段形成会前精炼病情摘要。调用前必须先通过 mcp_get_tool_description 获取该工具的实时参数描述，再通过 mcp_call_tool 执行。", True, True),
        McpToolBinding("consultation_patient_profile_find_by_application", "根据会诊申请ID获取患者画像（当 patientId 不可用、精炼病情摘要为空或患者身份需二次核实时的备用路径）。调用前必须先通过 mcp_get_tool_description 获取该工具的实时参数描述，再通过 mcp_call_tool 执行。", False, True),
        McpToolBinding("consultation_discussion_questions_get", "从MCP服务中获取\"MDT会诊待讨论问题清单\"，作为会中议题跟踪与记录的基准点。调用前必须先通过 mcp_get_tool_description 获取该工具的实时参数描述，再通过 mcp_call_tool 执行。", True, True),
        McpToolBinding("consultation_session_record_find_by_arrangement", "获取历史会诊记录，提取既往讨论问题和文书模板引用。", False),
    ],
    trigger=[
        "会诊开始前构建精炼病情摘要和待讨论问题",
        "会中需要将专家发言与待讨论问题关联",
        "会后文书生成前补齐患者摘要和议题清单",
    ],
    input_schema={
        "type": "object", "additionalProperties": False,
        "required": ["consultationId", "patientId", "materialTypes", "purpose"],
        "properties": {
            "consultationId": {"type": "string"},
            "patientId": {"type": "string"},
            "applicationId": {"type": "string", "description": "会诊申请ID。patientId 不可用、患者画像为空或身份需二次核实时，用于 consultation_patient_profile_find_by_application 备用查询。"},
            "scheduleFile": {"type": "string", "description": "项目 Case 目录中的 SCHED_*.json 排期文件路径，仅用于补充会诊、患者或申请上下文。"},
            "materialTypes": {"type": "array", "description": "主要请求 pre_mdt_summary 和 discussion_question；其他材料类型仅作为精炼病情摘要的证据补充。", "minItems": 1, "items": {"type": "string", "enum": ["medical_record", "lab_result", "imaging_summary", "pathology_summary", "treatment_history", "pre_mdt_summary", "discussion_question", "document_template"]}},
            "evidenceWindow": {"type": "object", "additionalProperties": False, "properties": {"from": {"type": "string", "format": "date-time"}, "to": {"type": "string", "format": "date-time"}}},
            "purpose": {"type": "string", "enum": ["pre_meeting_context", "in_meeting_evidence_linking", "document_generation"]},
        },
    },
    output_schema={
        "type": "object", "additionalProperties": False,
        "required": ["patientSummary", "evidences", "discussionQuestions", "documentTemplates", "missingFields", "auditRef"],
        "properties": {
            "patientSummary": {"type": "object", "required": ["patientId"], "properties": {"patientId": {"type": "string"}, "chiefProblem": {"type": "string"}, "diagnosisSummary": {"type": "string"}, "treatmentHistory": {"type": "string"}, "preMdtSummary": {"type": "string"}}},
            "evidences": {"type": "array", "items": {"type": "object", "required": ["evidenceId", "type", "title", "summary", "sourceSystem"], "properties": {"evidenceId": {"type": "string"}, "type": {"type": "string"}, "title": {"type": "string"}, "occurredAt": {"type": "string", "format": "date-time"}, "summary": {"type": "string"}, "sourceSystem": {"type": "string"}, "confidence": {"type": "number", "minimum": 0, "maximum": 1}}}},
            "discussionQuestions": {"type": "array", "items": {"type": "string"}},
            "documentTemplates": {"type": "array", "items": {"type": "object", "required": ["templateId", "templateName", "documentType", "requiredFields"], "properties": {"templateId": {"type": "string"}, "templateName": {"type": "string"}, "documentType": {"type": "string"}, "requiredFields": {"type": "array", "items": {"type": "string"}}}}},
            "missingFields": {"type": "array", "items": {"type": "string"}},
            "auditRef": {"type": "string"},
        },
    },
    compliance=[
        "精炼病情摘要和待讨论问题必须主要通过 MCP 服务获取；本地排期文件只能作为会诊、患者或申请上下文补充。",
        "精炼病情摘要必须通过 MCP 患者画像工具查询获得：先调用 mcp_get_tool_description 获取 consultation_patient_profile_find_by_patient 或 consultation_patient_profile_find_by_application 的详细参数，再调用 mcp_call_tool 执行查询。",
        "MDT会诊待讨论问题清单必须通过 MCP 待讨论问题工具查询获得：先调用 mcp_get_tool_description 获取 consultation_discussion_questions_get 的详细参数，再调用 mcp_call_tool 执行查询。",
        "不得使用本地排期文件、模型记忆或人工推测替代 MCP 返回的精炼病情摘要和待讨论问题。",
        "只能读取本次会诊授权范围内的病历和资料。",
        "资料缺失时必须显式返回缺失字段，不能用推测内容补齐。",
        "患者病历、检查检验、影像病理和会诊资料不得写入未授权外部系统。",
    ],
    execute=make_executor("consultation_material_read"),
    mcp_invocation_plan=[
        McpInvocationStep(1, "mcp_get_tool_description", "consultation_patient_profile_find_by_patient", "获取患者画像查询工具的详细参数、必填字段和返回结构，用于提炼会前病情摘要。", "固定传入目标工具名 consultation_patient_profile_find_by_patient。"),
        McpInvocationStep(2, "mcp_call_tool", "consultation_patient_profile_find_by_patient", "按 patientId 查询患者画像信息，并提取精炼病情摘要所需字段。", "使用会诊任务查询工具已校验的 input.patientId，并按照第 1 步返回的参数描述组装调用参数。"),
        McpInvocationStep(3, "mcp_get_tool_description", "consultation_patient_profile_find_by_application", "当 patientId 不可用、精炼病情摘要为空或身份需二次核实时，获取按申请ID查询患者画像工具的详细参数。", "仅在需要备用路径时触发，固定传入目标工具名 consultation_patient_profile_find_by_application。"),
        McpInvocationStep(4, "mcp_call_tool", "consultation_patient_profile_find_by_application", "按 applicationId 查询患者画像信息，补齐精炼病情摘要，并记录备用查询路径用于审计。", "使用 input.applicationId 或从已校验会诊任务中取得的 applicationId，并按照第 3 步返回的参数描述组装调用参数。"),
        McpInvocationStep(5, "mcp_get_tool_description", "consultation_discussion_questions_get", "获取待讨论问题工具的详细参数、必填字段和返回结构。", "固定传入目标工具名 consultation_discussion_questions_get。"),
        McpInvocationStep(6, "mcp_call_tool", "consultation_discussion_questions_get", "查询 MDT 会诊待讨论问题清单，作为会中议题跟踪与记录基准点。", "使用 input.consultationId、input.applicationId、input.patientId 或排期上下文，并按照第 5 步返回的参数描述组装调用参数。"),
    ],
)


# ═══════════════════════════════════════════════════════════════════════════════
# TOOL-02  诊疗任务查询 (REC_TOOL_001)
# ═══════════════════════════════════════════════════════════════════════════════

@dataclass
class Requester:
    user_id: str
    role: Literal["host_expert", "consultation_secretary", "attending_doctor", "system"]


@dataclass
class ConsultationTaskQueryInput:
    requester: Requester
    consultation_id: Optional[str] = None
    consultation_no: Optional[str] = None
    patient_id: Optional[str] = None
    case_directory: Optional[str] = None
    schedule_file: Optional[str] = None
    meeting_status_hint: Optional[Literal["scheduled", "ready", "in_progress", "paused", "ended"]] = None


@dataclass
class Participant:
    expert_id: str
    name: str
    department: str
    role: str
    seat_no: Optional[str] = None
    online_account: Optional[str] = None
    availability_status: Optional[str] = None


@dataclass
class Warning:
    message: str
    warning_type: Optional[str] = None
    department: Optional[str] = None
    impact: Optional[str] = None


@dataclass
class AlternativeOption:
    date: str
    time_slot: str
    option_id: Optional[str] = None
    period: Optional[str] = None
    availability: Optional[str] = None


@dataclass
class ConsultationTask:
    consultation_id: str
    consultation_no: str
    source_schedule_file: str
    patient_id: str
    topic: str
    scheduled_at: str
    status: str
    departments: List[str]
    participants: List[Participant]
    patient_name: Optional[str] = None
    disease: Optional[str] = None
    disease_code: Optional[str] = None
    location: Optional[str] = None
    meeting_link: Optional[str] = None
    warnings: List[Warning] = field(default_factory=list)
    alternative_options: List[AlternativeOption] = field(default_factory=list)


@dataclass
class UniquenessCheck:
    patient_unique: bool
    task_unique: bool
    conflict_reasons: List[str] = field(default_factory=list)


@dataclass
class ConsultationTaskQueryOutput:
    consultation_task: ConsultationTask
    uniqueness_check: UniquenessCheck
    record_allowed: bool
    missing_fields: List[str]
    audit_ref: str


consultation_task_query_tool = ToolDefinition(
    name="consultation_task_query",
    tool_id="REC_TOOL_001",
    display_name="会诊任务查询工具",
    description="从项目 Case 目录 assets/cases/SCHED_*.json 相关排期文件读取本次MDT会诊信息，包括患者基本信息、会诊编号、会诊主题、会诊时间、地点、参会科室、参会专家名单、会议状态、排期风险和备选时间。",
    atomic=True,
    source_skills=["MDT-REC-SKILL-01"],
    mcp_bindings=[
        McpToolBinding("read_schedule_json", "必须读取项目 Case 目录 assets/cases/SCHED_*.json 排期文件，解析 schedule_result 以获取 MDT 会诊时间、地点、患者展示信息、科室、专家、排期状态、风险和备选时间。", True),
        McpToolBinding("consultation_application_find_by_patient", "根据患者ID查找关联的会诊申请单，仅用于补充核验；不得替代 Case 排期文件作为 MDT 会诊信息来源。", False),
        McpToolBinding("consultation_discussion_questions_get", "从MCP服务中获取\"MDT会诊待讨论问题清单\"，仅用于补充前置议题；不得替代 Case 排期文件作为 MDT 会诊信息来源。", False),
        McpToolBinding("consultation_arrangement_find_by_application", "根据申请ID获取会诊安排信息，仅用于与 Case 排期结果交叉核验；不得覆盖 schedule_result 中的会诊时间、地点、科室和专家。", False),
        McpToolBinding("consultation_participant_find_by_arrangement", "获取参与会诊的专家列表，仅用于补充线上账号等附加信息；不得覆盖 schedule_result.departments 中的参会科室和专家安排。", False),
        McpToolBinding("consultation_application_get_by_id", "根据 ID 直接获取单条申请单详情（已知 consultationId 时的快速路径）。", False),
    ],
    trigger=["Agent被唤醒接手诊中记录任务", "执行会前上下文装载与记录任务绑定", "会诊秘书或主持专家要求重新绑定会诊上下文"],
    input_schema={
        "type": "object", "additionalProperties": False,
        "properties": {
            "consultationId": {"type": "string", "description": "院内MDT会诊任务ID。"},
            "consultationNo": {"type": "string", "description": "院内会诊编号。"},
            "patientId": {"type": "string", "description": "患者主索引或病案号。"},
            "caseDirectory": {"type": "string", "description": "Case 排期文件目录，默认使用 assets/cases。", "default": "assets/cases"},
            "scheduleFile": {"type": "string", "description": "项目 Case 目录中的 SCHED_*.json 排期文件路径，例如 assets/cases/SCHED_SCLC_20260505_001_20260428_171000.json。"},
            "meetingStatusHint": {"type": "string", "enum": ["scheduled", "ready", "in_progress", "paused", "ended"]},
            "requester": {"type": "object", "additionalProperties": False, "required": ["userId", "role"], "properties": {"userId": {"type": "string"}, "role": {"type": "string", "enum": ["host_expert", "consultation_secretary", "attending_doctor", "system"]}}},
        },
        "required": ["requester"],
        "anyOf": [{"required": ["consultationId"]}, {"required": ["consultationNo"]}, {"required": ["patientId"]}, {"required": ["scheduleFile"]}],
    },
    output_schema={
        "type": "object", "additionalProperties": False,
        "required": ["consultationTask", "uniquenessCheck", "recordAllowed", "missingFields", "auditRef"],
        "properties": {
            "consultationTask": {"type": "object", "required": ["consultationId", "consultationNo", "sourceScheduleFile", "patientId", "topic", "scheduledAt", "status", "departments", "participants"], "properties": {"consultationId": {"type": "string"}, "consultationNo": {"type": "string"}, "sourceScheduleFile": {"type": "string", "description": "实际读取并完成上下文绑定的 Case 排期文件路径。"}, "patientId": {"type": "string"}, "patientName": {"type": "string"}, "disease": {"type": "string"}, "diseaseCode": {"type": "string"}, "topic": {"type": "string"}, "scheduledAt": {"type": "string", "format": "date-time"}, "location": {"type": "string"}, "meetingLink": {"type": "string"}, "status": {"type": "string"}, "departments": {"type": "array", "items": {"type": "string"}}, "participants": {"type": "array", "items": {"type": "object", "required": ["expertId", "name", "department", "role"], "properties": {"expertId": {"type": "string"}, "name": {"type": "string"}, "department": {"type": "string"}, "role": {"type": "string"}, "seatNo": {"type": "string"}, "onlineAccount": {"type": "string"}, "availabilityStatus": {"type": "string"}}}}, "warnings": {"type": "array", "items": {"type": "object", "required": ["message"], "properties": {"warningType": {"type": "string"}, "department": {"type": "string"}, "message": {"type": "string"}, "impact": {"type": "string"}}}}, "alternativeOptions": {"type": "array", "items": {"type": "object", "required": ["date", "timeSlot"], "properties": {"optionId": {"type": "string"}, "date": {"type": "string"}, "timeSlot": {"type": "string"}, "period": {"type": "string"}, "availability": {"type": "string"}}}}}},
            "uniquenessCheck": {"type": "object", "required": ["patientUnique", "taskUnique", "conflictReasons"], "properties": {"patientUnique": {"type": "boolean"}, "taskUnique": {"type": "boolean"}, "conflictReasons": {"type": "array", "items": {"type": "string"}}}},
            "recordAllowed": {"type": "boolean"},
            "missingFields": {"type": "array", "items": {"type": "string"}},
            "auditRef": {"type": "string"},
        },
    },
    compliance=[
        "必须从项目 Case 目录 assets/cases/SCHED_*.json 相关文件获取 MDT 会诊信息，并将实际读取文件写入 sourceScheduleFile。",
        "必须解析 JSON 根节点 schedule_result；若 Case 目录不存在、未匹配到 SCHED_*.json、匹配到多个候选文件且无法唯一确定、JSON 无法解析或 schedule_result 缺失，必须返回缺失字段或冲突原因，不能生成会诊任务信息。",
        "必须将 schedule_result.schedule_id、schedule_status、patient_info、schedule_time、departments、venue、warnings、alternative_options 和 metadata 映射为会诊上下文。",
        "只能查询本次会诊授权范围内的任务与患者信息。",
        "患者身份、病历资料和会诊任务信息属于敏感医疗数据，不得写入未授权外部系统。",
        "未确认唯一患者和唯一会诊任务前，不得进入正式记录流程。",
    ],
    execute=make_executor("consultation_task_query"),
)


# ═══════════════════════════════════════════════════════════════════════════════
# TOOL-03  外部会话文本导入 (REC_TOOL_007)
# ═══════════════════════════════════════════════════════════════════════════════

SKILL_ROOT = Path(__file__).resolve().parent.parent
FILE_SOURCE_RELATIVE_DIR = os.path.join("assets", "cases")
FILE_SOURCE_DIR = str(SKILL_ROOT / FILE_SOURCE_RELATIVE_DIR)


@dataclass
class SourceMetadata:
    meeting_id: Optional[str] = None
    exported_at: Optional[str] = None
    language: Optional[str] = None


@dataclass
class ExternalSessionTextImportInput:
    consultation_id: str
    source_platform: Literal["tencent_meeting", "doubao", "manual_upload", "other"]
    imported_by: str
    imported_at: str
    text_content: Optional[str] = None
    file_ref: Optional[str] = None
    source_metadata: Optional[SourceMetadata] = None


@dataclass
class ParsedSegment:
    segment_id: str
    text: str
    paragraph_index: int
    start_time: Optional[str] = None
    end_time: Optional[str] = None
    role_label: Optional[str] = None
    speaker_label: Optional[str] = None


@dataclass
class DetectedRole:
    role_label: str
    confidence: float
    matched_participant_id: Optional[str] = None


@dataclass
class SourceTrace:
    imported_by: str
    imported_at: str
    file_ref: Optional[str] = None
    raw_text_hash: Optional[str] = None


@dataclass
class ExternalSessionTextImportOutput:
    import_batch_id: str
    source_platform: str
    parsed_segments: List[ParsedSegment]
    detected_roles: List[DetectedRole]
    missing_fields: List[Literal["timestamp", "role_label", "paragraph_boundary", "text_content"]]
    source_trace: SourceTrace


external_session_text_import_tool = ToolDefinition(
    name="external_session_text_import",
    tool_id="REC_TOOL_007",
    display_name="外部会话文本导入工具",
    description=f"将腾讯会议、豆包等外部语音会话记录文本导入到 Agent 中进行解析与处理，作为诊中记录的文本来源。文件需预先放置到统一来源目录：{FILE_SOURCE_DIR}。",
    atomic=True,
    source_skills=["MDT-REC-SKILL-02", "MDT-REC-SKILL-03", "MDT-REC-SKILL-04"],
    mcp_bindings=[
        McpToolBinding("consultation_session_record_save", "将解析后的外部会话文本作为会诊记录保存到 MDT 业务系统。", True),
        McpToolBinding("consultation_arrangement_get_by_id", "获取会诊安排信息，用于校验导入的会诊内容与安排一致性。", False),
    ],
    trigger=["无法直接接入会议实时音频流", "通过第三方平台完成会诊后需要离线导入已有转写记录", "会后补录或解析外部会话文本"],
    input_schema={
        "type": "object", "additionalProperties": False,
        "required": ["consultationId", "sourcePlatform", "importedBy", "importedAt"],
        "properties": {
            "consultationId": {"type": "string"},
            "sourcePlatform": {"type": "string", "enum": ["tencent_meeting", "doubao", "manual_upload", "other"]},
            "importedBy": {"type": "string"},
            "importedAt": {"type": "string", "format": "date-time"},
            "textContent": {"type": "string"},
            "fileRef": {"type": "string", "description": f"相对于 FILE_SOURCE_DIR ({FILE_SOURCE_DIR}) 的文件名。"},
            "sourceMetadata": {"type": "object", "additionalProperties": False, "properties": {"meetingId": {"type": "string"}, "exportedAt": {"type": "string", "format": "date-time"}, "language": {"type": "string"}}},
        },
        "anyOf": [{"required": ["textContent"]}, {"required": ["fileRef"]}],
    },
    output_schema={
        "type": "object", "additionalProperties": False,
        "required": ["importBatchId", "sourcePlatform", "parsedSegments", "detectedRoles", "missingFields", "sourceTrace"],
        "properties": {
            "importBatchId": {"type": "string"}, "sourcePlatform": {"type": "string"},
            "parsedSegments": {"type": "array", "items": {"type": "object", "required": ["segmentId", "text", "paragraphIndex"], "properties": {"segmentId": {"type": "string"}, "startTime": {"type": "string"}, "endTime": {"type": "string"}, "roleLabel": {"type": "string"}, "speakerLabel": {"type": "string"}, "text": {"type": "string"}, "paragraphIndex": {"type": "number"}}}},
            "detectedRoles": {"type": "array", "items": {"type": "object", "required": ["roleLabel", "confidence"], "properties": {"roleLabel": {"type": "string"}, "matchedParticipantId": {"type": "string"}, "confidence": {"type": "number", "minimum": 0, "maximum": 1}}}},
            "missingFields": {"type": "array", "items": {"type": "string", "enum": ["timestamp", "role_label", "paragraph_boundary", "text_content"]}},
            "sourceTrace": {"type": "object", "required": ["importedBy", "importedAt"], "properties": {"importedBy": {"type": "string"}, "importedAt": {"type": "string", "format": "date-time"}, "fileRef": {"type": "string"}, "rawTextHash": {"type": "string"}}},
        },
    },
    compliance=[
        "离线导入文本必须标记来源平台、导入人和导入时间。",
        f"待导入的文件必须预先放置到统一来源目录：{FILE_SOURCE_DIR}，工具不接受该目录以外路径的文件。",
        "第三方转写文本属于敏感医疗数据，需按院内数据安全策略处理。",
        "角色标签无法识别时必须进入后续身份映射流程进行人工确认。",
    ],
    execute=make_executor("external_session_text_import", {"__file_source_dir": lambda: FILE_SOURCE_DIR}),
)


# ═══════════════════════════════════════════════════════════════════════════════
# TOOL-07  语音转录 (REC_TOOL_003)
# ═══════════════════════════════════════════════════════════════════════════════

@dataclass
class AudioSource:
    type: Literal["room_microphone_array", "recording_device", "online_meeting_stream"]
    source_label: str
    source_id: Optional[str] = None
    stream_uri: Optional[str] = None


@dataclass
class SpeechMedicalContext:
    disease_type: Optional[str] = None
    departments: List[str] = field(default_factory=list)
    expected_terms: List[str] = field(default_factory=list)


@dataclass
class SpeechTranscriptionInput:
    consultation_id: str
    mode: Literal["realtime", "batch"]
    audio_source: AudioSource
    consent_confirmed: bool
    medical_context: Optional[SpeechMedicalContext] = None


@dataclass
class TranscriptionSegment:
    segment_id: str
    start_time: str
    text: str
    confidence: float
    source_label: str
    end_time: Optional[str] = None
    raw_audio_ref: Optional[str] = None


@dataclass
class AudioQuality:
    level: Literal["good", "unstable", "poor"]
    issues: List[str] = field(default_factory=list)


@dataclass
class SpeechTranscriptionOutput:
    transcription_stream_id: str
    source_label: str
    segments: List[TranscriptionSegment]
    audio_quality: AudioQuality
    raw_stream_cache_ref: Optional[str] = None


speech_transcription_tool = ToolDefinition(
    name="speech_transcription",
    tool_id="REC_TOOL_003",
    display_name="语音识别文字转写工具",
    description="接入会议室麦克风阵列或线上会议音频流，进行实时语音识别、医学术语增强转写、时间戳标记和原始转写流缓存。",
    atomic=True,
    source_skills=["MDT-REC-SKILL-02", "MDT-REC-SKILL-03"],
    mcp_bindings=[
        McpToolBinding("consultation_arrangement_get_by_id", "转录开始前获取会诊安排详情，提取疾病类型、参与科室和预期术语用于 ASR 医学增强。", False),
        McpToolBinding("consultation_participant_find_by_arrangement", "获取参与专家名单，作为 ASR 医学术语增强的参与人名词典。", False),
    ],
    trigger=["主持人点击开始记录", "主持专家口述开始讨论", "实时音频片段需要生成医学转写文本"],
    input_schema={
        "type": "object", "additionalProperties": False,
        "required": ["consultationId", "mode", "audioSource", "consentConfirmed"],
        "properties": {
            "consultationId": {"type": "string"}, "mode": {"type": "string", "enum": ["realtime", "batch"]},
            "audioSource": {"type": "object", "additionalProperties": False, "required": ["type", "sourceLabel"], "properties": {"type": {"type": "string", "enum": ["room_microphone_array", "recording_device", "online_meeting_stream"]}, "sourceId": {"type": "string"}, "streamUri": {"type": "string"}, "sourceLabel": {"type": "string"}}},
            "medicalContext": {"type": "object", "additionalProperties": False, "properties": {"diseaseType": {"type": "string"}, "departments": {"type": "array", "items": {"type": "string"}}, "expectedTerms": {"type": "array", "items": {"type": "string"}}}},
            "consentConfirmed": {"type": "boolean", "const": True},
        },
    },
    output_schema={
        "type": "object", "additionalProperties": False,
        "required": ["transcriptionStreamId", "sourceLabel", "segments", "audioQuality"],
        "properties": {
            "transcriptionStreamId": {"type": "string"}, "sourceLabel": {"type": "string"},
            "segments": {"type": "array", "items": {"type": "object", "required": ["segmentId", "startTime", "text", "confidence", "sourceLabel"], "properties": {"segmentId": {"type": "string"}, "startTime": {"type": "string", "format": "date-time"}, "endTime": {"type": "string", "format": "date-time"}, "text": {"type": "string"}, "confidence": {"type": "number", "minimum": 0, "maximum": 1}, "sourceLabel": {"type": "string"}, "rawAudioRef": {"type": "string"}}}},
            "audioQuality": {"type": "object", "required": ["level", "issues"], "properties": {"level": {"type": "string", "enum": ["good", "unstable", "poor"]}, "issues": {"type": "array", "items": {"type": "string"}}}},
            "rawStreamCacheRef": {"type": "string"},
        },
    },
    compliance=["接入实时音频前必须确认录音录像授权和患者隐私合规。", "未脱敏原始音视频不得上传至未经医院安全认证的第三方开放模型接口。", "音频质量异常时必须返回质量问题，供人工确认或切换备用输入源。"],
    execute=make_executor("speech_transcription"),
)


# ═══════════════════════════════════════════════════════════════════════════════
# TOOL-06  说话人识别 (REC_TOOL_004)
# ═══════════════════════════════════════════════════════════════════════════════

@dataclass
class Segment:
    segment_id: str
    start_time: str
    text: str
    source_label: Optional[str] = None
    audio_feature_ref: Optional[str] = None
    imported_role_label: Optional[str] = None


@dataclass
class ParticipantInfo:
    expert_id: str
    name: str
    department: str
    role: str
    voiceprint_ref: Optional[str] = None
    seat_no: Optional[str] = None
    online_account: Optional[str] = None


@dataclass
class ManualHint:
    segment_id: str
    reason: str
    expert_id: Optional[str] = None
    temporary_speaker_label: Optional[str] = None


@dataclass
class SpeakerIdentificationInput:
    consultation_id: str
    segments: List[Segment]
    participants: List[ParticipantInfo]
    manual_hints: List[ManualHint] = field(default_factory=list)


MatchMethod = Literal["voiceprint", "seat", "online_account", "manual_hint", "imported_role"]


@dataclass
class MappedSegment:
    segment_id: str
    speaker_type: Literal["expert", "temporary", "unknown"]
    confidence: float
    needs_manual_confirmation: bool
    expert_id: Optional[str] = None
    speaker_name: Optional[str] = None
    department: Optional[str] = None
    role: Optional[str] = None
    temporary_speaker_label: Optional[str] = None


@dataclass
class IdentityMapping:
    expert_id: str
    matched_by: List[MatchMethod]
    confidence: float


@dataclass
class CorrectionTask:
    task_id: str
    segment_id: str
    reason: str
    assignee_role: Literal["consultation_secretary", "host_expert"]


@dataclass
class SpeakerAuditTracePatchEntry:
    segment_id: str
    reason: str
    before_speaker: Optional[str] = None
    after_speaker: Optional[str] = None


@dataclass
class SpeakerIdentificationOutput:
    mapped_segments: List[MappedSegment]
    identity_mappings: List[IdentityMapping]
    low_confidence_segments: List[str]
    correction_tasks: List[CorrectionTask]
    audit_trace_patch: List[SpeakerAuditTracePatchEntry]


speaker_identification_tool = ToolDefinition(
    name="speaker_identification",
    tool_id="REC_TOOL_004",
    display_name="语音人声识别/对应修改工具",
    description="根据专家声纹档案、会议室座席麦克风编号、线上会议账号或人工点名结果，将发言文本映射到具体专家身份与科室角色。",
    atomic=True,
    source_skills=["MDT-REC-SKILL-03", "MDT-REC-SKILL-06"],
    mcp_bindings=[
        McpToolBinding("consultation_participant_find_by_arrangement", "获取安排中所有参与专家列表，作为声纹匹配和身份映射的候选人群。", True),
        McpToolBinding("consultation_participant_find_by_doctor", "根据医生ID查询参与信息，用于单独确认某一专家的身份。", False),
        McpToolBinding("query_doctor_list", "查询医生列表，用于临时标注或匹配非预登记的临时参与人员。", False),
    ],
    trigger=["自动语音识别输出转写片段后同步调用", "外部导入文本需要补全发言人身份", "身份无法确定时触发人工确认或临时身份标注"],
    input_schema={
        "type": "object", "additionalProperties": False,
        "required": ["consultationId", "segments", "participants"],
        "properties": {
            "consultationId": {"type": "string"},
            "segments": {"type": "array", "minItems": 1, "items": {"type": "object", "required": ["segmentId", "startTime", "text"], "properties": {"segmentId": {"type": "string"}, "startTime": {"type": "string", "format": "date-time"}, "text": {"type": "string"}, "sourceLabel": {"type": "string"}, "audioFeatureRef": {"type": "string"}, "importedRoleLabel": {"type": "string"}}}},
            "participants": {"type": "array", "minItems": 1, "items": {"type": "object", "required": ["expertId", "name", "department", "role"], "properties": {"expertId": {"type": "string"}, "name": {"type": "string"}, "department": {"type": "string"}, "role": {"type": "string"}, "voiceprintRef": {"type": "string"}, "seatNo": {"type": "string"}, "onlineAccount": {"type": "string"}}}},
            "manualHints": {"type": "array", "items": {"type": "object", "required": ["segmentId", "reason"], "properties": {"segmentId": {"type": "string"}, "expertId": {"type": "string"}, "temporarySpeakerLabel": {"type": "string"}, "reason": {"type": "string"}}}},
        },
    },
    output_schema={
        "type": "object", "additionalProperties": False,
        "required": ["mappedSegments", "identityMappings", "lowConfidenceSegments", "correctionTasks", "auditTracePatch"],
        "properties": {
            "mappedSegments": {"type": "array", "items": {"type": "object", "required": ["segmentId", "speakerType", "confidence", "needsManualConfirmation"], "properties": {"segmentId": {"type": "string"}, "speakerType": {"type": "string", "enum": ["expert", "temporary", "unknown"]}, "expertId": {"type": "string"}, "speakerName": {"type": "string"}, "department": {"type": "string"}, "role": {"type": "string"}, "temporarySpeakerLabel": {"type": "string"}, "confidence": {"type": "number", "minimum": 0, "maximum": 1}, "needsManualConfirmation": {"type": "boolean"}}}},
            "identityMappings": {"type": "array", "items": {"type": "object", "required": ["expertId", "matchedBy", "confidence"], "properties": {"expertId": {"type": "string"}, "matchedBy": {"type": "array", "items": {"type": "string", "enum": ["voiceprint", "seat", "online_account", "manual_hint", "imported_role"]}}, "confidence": {"type": "number", "minimum": 0, "maximum": 1}}}},
            "lowConfidenceSegments": {"type": "array", "items": {"type": "string"}},
            "correctionTasks": {"type": "array", "items": {"type": "object", "required": ["taskId", "segmentId", "reason", "assigneeRole"], "properties": {"taskId": {"type": "string"}, "segmentId": {"type": "string"}, "reason": {"type": "string"}, "assigneeRole": {"type": "string", "enum": ["consultation_secretary", "host_expert"]}}}},
            "auditTracePatch": {"type": "array", "items": {"type": "object", "required": ["segmentId", "reason"], "properties": {"segmentId": {"type": "string"}, "beforeSpeaker": {"type": "string"}, "afterSpeaker": {"type": "string"}, "reason": {"type": "string"}}}},
        },
    },
    compliance=["声纹档案和专家身份映射属于敏感身份数据，必须按院内权限使用。", "低置信度身份片段不得直接归属到具体专家名下。", "发言人身份修正必须记录修改人、修改时间、修改前后身份和修改理由。"],
    execute=make_executor("speaker_identification"),
)


# ═══════════════════════════════════════════════════════════════════════════════
# TOOL-05  医学术语规范化 (REC_TOOL_005)
# ═══════════════════════════════════════════════════════════════════════════════

DictionaryType = Literal["disease", "drug", "lab_indicator", "procedure", "imaging", "pathology", "abbreviation"]


@dataclass
class TextItem:
    item_id: str
    text: str
    speaker_id: Optional[str] = None
    timestamp: Optional[str] = None


@dataclass
class NormMedicalContext:
    departments: List[str]
    disease_type: Optional[str] = None
    dictionaries: List[DictionaryType] = field(default_factory=list)
    expected_terms: List[str] = field(default_factory=list)


@dataclass
class ManualCorrection:
    original_text: str
    normalized_text: str
    corrected_by: str
    reason: str


@dataclass
class MedicalTermNormalizationInput:
    consultation_id: str
    mode: Literal["segment", "full_document"]
    text_items: List[TextItem]
    medical_context: NormMedicalContext
    manual_corrections: List[ManualCorrection] = field(default_factory=list)


@dataclass
class NormalizedItem:
    item_id: str
    original_text: str
    normalized_text: str
    changed: bool


@dataclass
class EntityMapping:
    item_id: str
    original_mention: str
    normalized_term: str
    entity_type: str
    confidence: float
    ontology_id: Optional[str] = None


@dataclass
class CandidateTerm:
    term: str
    entity_type: str
    confidence: float


@dataclass
class Candidate:
    item_id: str
    original_mention: str
    candidate_terms: List[CandidateTerm] = field(default_factory=list)


@dataclass
class LowConfidenceTerm:
    item_id: str
    mention: str
    reason: str


@dataclass
class NormAuditTracePatchEntry:
    item_id: str
    original_text: str
    normalized_text: str
    reason: str


@dataclass
class MedicalTermNormalizationOutput:
    normalized_items: List[NormalizedItem]
    entity_mappings: List[EntityMapping]
    candidates: List[Candidate]
    low_confidence_terms: List[LowConfidenceTerm]
    correction_suggestions: List[str]
    audit_trace_patch: List[NormAuditTracePatchEntry]


medical_term_normalization_tool = ToolDefinition(
    name="medical_term_normalization",
    tool_id="REC_TOOL_005",
    display_name="医学术语本体与专科词库校准工具",
    description="结合疾病类型、专科词库、药物目录、检查指标、手术术式和英文缩写，对转写结果中的医学术语进行纠错与标准化。",
    atomic=True,
    source_skills=["MDT-REC-SKILL-04", "MDT-REC-SKILL-05", "MDT-REC-SKILL-06", "MDT-REC-SKILL-07"],
    mcp_bindings=[
        McpToolBinding("ontology_match_disease_type", "根据诊断文本或 ICD 编码匹配病种类型，确定术语校准所需的专科词库范围。", True),
        McpToolBinding("ontology_get_disease_type_rules", "获取病种关联的准入规则和事实类定义，为术语校准提供专科语境。", True),
        McpToolBinding("ontology_list_disease_types", "获取所有 MDT 病种类型列表，包含 ICD 编码和诊断关键词，用于匹配病种上下文。", False),
        McpToolBinding("ontology_search", "按关键词检索本体中的类、属性、个体，支持未知术语的语义消歧。", False),
    ],
    trigger=["实时转写完成后进行术语校准", "外部会话文本导入后进行术语归一化", "生成纪要草稿前执行全文术语归一化", "人工术语修正后回写统一表达"],
    input_schema={
        "type": "object", "additionalProperties": False,
        "required": ["consultationId", "mode", "textItems", "medicalContext"],
        "properties": {
            "consultationId": {"type": "string"}, "mode": {"type": "string", "enum": ["segment", "full_document"]},
            "textItems": {"type": "array", "minItems": 1, "items": {"type": "object", "required": ["itemId", "text"], "properties": {"itemId": {"type": "string"}, "text": {"type": "string"}, "speakerId": {"type": "string"}, "timestamp": {"type": "string", "format": "date-time"}}}},
            "medicalContext": {"type": "object", "additionalProperties": False, "required": ["departments"], "properties": {"diseaseType": {"type": "string"}, "departments": {"type": "array", "minItems": 1, "items": {"type": "string"}}, "dictionaries": {"type": "array", "items": {"type": "string", "enum": ["disease", "drug", "lab_indicator", "procedure", "imaging", "pathology", "abbreviation"]}}, "expectedTerms": {"type": "array", "items": {"type": "string"}}}},
            "manualCorrections": {"type": "array", "items": {"type": "object", "required": ["originalText", "normalizedText", "correctedBy", "reason"], "properties": {"originalText": {"type": "string"}, "normalizedText": {"type": "string"}, "correctedBy": {"type": "string"}, "reason": {"type": "string"}}}},
        },
    },
    output_schema={
        "type": "object", "additionalProperties": False,
        "required": ["normalizedItems", "entityMappings", "candidates", "lowConfidenceTerms", "correctionSuggestions", "auditTracePatch"],
        "properties": {
            "normalizedItems": {"type": "array", "items": {"type": "object", "required": ["itemId", "originalText", "normalizedText", "changed"], "properties": {"itemId": {"type": "string"}, "originalText": {"type": "string"}, "normalizedText": {"type": "string"}, "changed": {"type": "boolean"}}}},
            "entityMappings": {"type": "array", "items": {"type": "object", "required": ["itemId", "originalMention", "normalizedTerm", "entityType", "confidence"], "properties": {"itemId": {"type": "string"}, "originalMention": {"type": "string"}, "normalizedTerm": {"type": "string"}, "entityType": {"type": "string"}, "ontologyId": {"type": "string"}, "confidence": {"type": "number", "minimum": 0, "maximum": 1}}}},
            "candidates": {"type": "array", "items": {"type": "object", "required": ["itemId", "originalMention", "candidateTerms"], "properties": {"itemId": {"type": "string"}, "originalMention": {"type": "string"}, "candidateTerms": {"type": "array", "items": {"type": "object", "required": ["term", "entityType", "confidence"], "properties": {"term": {"type": "string"}, "entityType": {"type": "string"}, "confidence": {"type": "number", "minimum": 0, "maximum": 1}}}}}}},
            "lowConfidenceTerms": {"type": "array", "items": {"type": "object", "required": ["itemId", "mention", "reason"], "properties": {"itemId": {"type": "string"}, "mention": {"type": "string"}, "reason": {"type": "string"}}}},
            "correctionSuggestions": {"type": "array", "items": {"type": "string"}},
            "auditTracePatch": {"type": "array", "items": {"type": "object", "required": ["itemId", "originalText", "normalizedText", "reason"], "properties": {"itemId": {"type": "string"}, "originalText": {"type": "string"}, "normalizedText": {"type": "string"}, "reason": {"type": "string"}}}},
        },
    },
    compliance=["医学术语校准不得改变专家原始发言的诊疗含义。", "低置信度关键医学实体不得在未确认情况下进入最终诊疗建议。", "原始转写、术语校准结果和人工修正记录均需保留。"],
    execute=make_executor("medical_term_normalization"),
)


# ═══════════════════════════════════════════════════════════════════════════════
# TOOL-04  MDT 文档模板生成 (REC_TOOL_006)
# ═══════════════════════════════════════════════════════════════════════════════

TEMPLATE_RELATIVE_PATH = os.path.join("assets", "templates", "多学科协作诊治MDT病例讨论意见书.docx")
CASE_RELATIVE_DIR = os.path.join("assets", "cases")
GENERATED_DOCX_MIME_TYPE = "application/vnd.openxmlformats-officedocument.wordprocessingml.document"
AI_GENERATED_NOTICE = "AI生成，仅供人工修正与审核，未签发前不得作为临床执行依据。"


@dataclass
class ConsultationOpinionSavePayload:
    opinion_id: str
    arrangement_id: str
    encounter_id: str
    encounter_dept_id: str
    mdt_opinion: str
    opinion_type: int
    mdt_date: str
    modifier_by: str


@dataclass
class DocPatientInfo:
    department: Optional[str] = None
    encounter_no: Optional[str] = None
    bed_no: Optional[str] = None
    patient_name: Optional[str] = None
    gender: Optional[str] = None
    age: Optional[str] = None
    ethnicity: Optional[str] = None
    allergy_history: Optional[str] = None
    home_address: Optional[str] = None
    contact_and_phone: Optional[str] = None
    pre_consultation_diagnosis: Optional[str] = None


@dataclass
class MeetingInfo:
    treatment_time: Optional[str] = None
    treatment_location: Optional[str] = None
    recorder: Optional[str] = None


@dataclass
class DepartmentOpinion:
    department: str
    opinion: str
    speaker_refs: List[str] = field(default_factory=list)


@dataclass
class ContentBlock:
    patient_summary: str
    evidence_summary: List[str]
    discussion_questions: List[str]
    discussion_summary: str
    department_opinions: List[DepartmentOpinion]
    disputes: List[str]
    risks: List[str]
    consensus: List[str]
    pending_items: List[str]
    action_plan: List[str] = field(default_factory=list)


@dataclass
class Reviewer:
    user_id: str
    role: Literal["consultation_secretary", "host_expert", "attending_doctor"]


@dataclass
class ReviewRouting:
    reviewers: List[Reviewer]


@dataclass
class MDTDocumentTemplateGenerationInput:
    consultation_id: str
    document_type: Literal["mdt_consultation_opinion", "meeting_minutes", "department_opinion_summary"]
    template: Dict[str, Any]
    content: ContentBlock
    review_routing: ReviewRouting
    opinion_save: ConsultationOpinionSavePayload
    patient_info: Optional[DocPatientInfo] = None
    meeting_info: Optional[MeetingInfo] = None


@dataclass
class DraftSection:
    section_key: str
    title: str
    content: str
    source_refs: List[str]
    requires_confirmation: bool


@dataclass
class MDTDocumentTemplateGenerationOutput:
    draft_document: Dict[str, Any]
    validation: Dict[str, Any]
    review_workflow: Dict[str, Any]
    generated_file: Dict[str, Any]
    opinion_persistence: Dict[str, Any]
    archive_record: Optional[Dict[str, Any]] = None


# -- 辅助函数 ----------------------------------------------------------------

def _trim(value: Optional[str]) -> str:
    return (value or "").strip()


def _format_list(title: str, items: List[str]) -> str:
    if not items:
        return f"{title}：无"
    return f"{title}：\n" + "\n".join(f"{i+1}. {item}" for i, item in enumerate(items))


def _format_department_opinions(opinions: List[DepartmentOpinion]) -> str:
    if not opinions:
        return "各科意见：无"
    lines = ["各科意见："]
    for i, op in enumerate(opinions):
        refs = f"（来源发言：{'、'.join(op.speaker_refs)}）" if op.speaker_refs else ""
        lines.append(f"{i+1}. {op.department}：{op.opinion}{refs}")
    return "\n".join(lines)


def _join_blocks(blocks: List[str]) -> str:
    return "\n".join(b for b in (_trim(b) for b in blocks) if b)


def _sanitize_filename(value: str) -> str:
    s = re.sub(r'[<>:"/\\|?*\x00-\x1f]', "_", value.strip())
    s = re.sub(r"\s+", "_", s)
    s = re.sub(r"_+", "_", s)
    return s.strip("_") or "unknown-consultation"


def _format_timestamp(dt: datetime) -> str:
    return dt.strftime("%Y%m%d%H%M%S")


def _normalize_date(value: Optional[str]) -> datetime:
    if not value:
        return datetime.now()
    normalized = value[:-1] + "+00:00" if value.endswith("Z") else value
    return datetime.fromisoformat(normalized)


def _resolve_project_root() -> str:
    if os.path.exists(os.path.join(os.getcwd(), TEMPLATE_RELATIVE_PATH)):
        return os.getcwd()
    return str(Path(__file__).resolve().parent.parent)


def _validate_opinion_save_payload(payload: ConsultationOpinionSavePayload) -> None:
    required = ["opinion_id", "arrangement_id", "encounter_id", "encounter_dept_id", "mdt_opinion", "opinion_type", "mdt_date", "modifier_by"]
    missing = [f for f in required if not getattr(payload, f, None) and getattr(payload, f, None) != 0]
    if missing:
        raise ValueError(f"Missing required consultation_opinion_save parameter(s): {', '.join(missing)}.")
    if not isinstance(payload.opinion_type, int):
        raise ValueError("Invalid consultation_opinion_save parameter: opinionType must be an integer.")


def _build_draft_sections(inp: MDTDocumentTemplateGenerationInput) -> List[DraftSection]:
    source_refs = [r for op in inp.content.department_opinions for r in op.speaker_refs]
    pre_diag = _trim(inp.patient_info.pre_consultation_diagnosis if inp.patient_info else None) or inp.content.patient_summary
    discussion_opinion = _join_blocks([
        AI_GENERATED_NOTICE, f"患者摘要：\n{inp.content.patient_summary}",
        _format_list("证据摘要", inp.content.evidence_summary),
        _format_list("待讨论问题清单", inp.content.discussion_questions),
        f"讨论摘要：\n{inp.content.discussion_summary}",
        _format_department_opinions(inp.content.department_opinions),
        _format_list("争议焦点", inp.content.disputes),
        _format_list("风险提示", inp.content.risks),
        _format_list("待确认事项", inp.content.pending_items),
    ])
    final_parts = [_format_list("共识结论", inp.content.consensus), _format_list("执行计划", inp.content.action_plan)]
    if inp.content.pending_items:
        final_parts.append(_format_list("仍需主持专家确认的事项", inp.content.pending_items))
    final_opinion = _join_blocks(final_parts)
    return [
        DraftSection("pre_consultation_diagnosis", "会诊前诊断", pre_diag, [], False),
        DraftSection("multidisciplinary_discussion_opinion", "多学科讨论意见", discussion_opinion, source_refs, bool(inp.content.disputes or inp.content.pending_items)),
        DraftSection("final_opinion", "最终意见", final_opinion, source_refs, bool(inp.content.pending_items)),
    ]


async def _save_consultation_opinion(payload: ConsultationOpinionSavePayload, context: ToolExecutionContext) -> Dict[str, Any]:
    required_params = ["opinionId", "arrangementId", "encounterId", "encounterDeptId", "mdtOpinion", "opinionType", "mdtDate", "modifierBy"]
    adapters = context.adapters or {}
    mcp_call, direct = adapters.get("mcp_call_tool"), adapters.get("consultation_opinion_save")
    if not mcp_call and not direct:
        raise RuntimeError("Missing MCP adapter for consultation_opinion_save.")
    payload_dict = {"opinionId": payload.opinion_id, "arrangementId": payload.arrangement_id, "encounterId": payload.encounter_id, "encounterDeptId": payload.encounter_dept_id, "mdtOpinion": payload.mdt_opinion, "opinionType": payload.opinion_type, "mdtDate": payload.mdt_date, "modifierBy": payload.modifier_by}
    mcp_response = await mcp_call({"serverName": "mdt-mcp-server", "toolName": "consultation_opinion_save", "arguments": payload_dict}, context) if mcp_call else await direct(payload_dict, context)
    return {"mcpTool": "consultation_opinion_save", "tableName": "MDT_OPINION", "operation": "create_or_update", "saved": True, "requiredParameters": required_params, "auditRef": f"mcp-consultation_opinion_save-{payload.opinion_id}", "mcpResponse": mcp_response}


W_NS = "http://schemas.openxmlformats.org/wordprocessingml/2006/main"
XML_NS = "http://www.w3.org/XML/1998/namespace"


def _w(tag: str) -> str:
    return f"{{{W_NS}}}{tag}"


def _add_text_run(paragraph, text: str, bold: bool = False) -> None:
    run = ET.SubElement(paragraph, _w("r"))
    if bold:
        run_props = ET.SubElement(run, _w("rPr"))
        ET.SubElement(run_props, _w("b"))
    lines = text.splitlines() or [""]
    for i, line in enumerate(lines):
        if i:
            ET.SubElement(run, _w("br"))
        node = ET.SubElement(run, _w("t"))
        node.set(f"{{{XML_NS}}}space", "preserve")
        node.text = line


def _make_paragraph(text: str = "", bold: bool = False):
    paragraph = ET.Element(_w("p"))
    _add_text_run(paragraph, text, bold)
    return paragraph


def _fill_docx_template(root, inp: MDTDocumentTemplateGenerationInput, sections: List[DraftSection]) -> None:
    patient = inp.patient_info or DocPatientInfo()
    meeting = inp.meeting_info or MeetingInfo()

    def get_full_text(element):
        return "".join(t.text for t in element.iter(_w("t")) if t.text).strip()

    def clear_tc(tc):
        for p in tc.findall(_w("p")):
            for r in p.findall(_w("r")):
                for t in r.findall(_w("t")):
                    t.text = ""

    def set_tc_text(tc, text):
        clear_tc(tc)
        p = tc.find(_w("p"))
        if p is None:
            p = ET.SubElement(tc, _w("p"))
        _add_text_run(p, text)

    sec_map = {s.section_key: s.content for s in sections}

    table_mapping = {
        "患者姓名": patient.patient_name,
        "性别": patient.gender,
        "年龄": patient.age,
        "民族": patient.ethnicity,
        "过敏史": patient.allergy_history,
        "家庭住址": patient.home_address,
        "联系人及电话": patient.contact_and_phone,
        "会诊前诊断": sec_map.get("pre_consultation_diagnosis", ""),
        "多学科讨论意见（可电子打印）": sec_map.get("multidisciplinary_discussion_opinion", ""),
        "最终意见（可电子打印）": sec_map.get("final_opinion", ""),
        "诊疗时间": meeting.treatment_time,
        "诊疗地点": meeting.treatment_location,
        "记录人": meeting.recorder
    }

    for tbl in root.iter(_w("tbl")):
        for tr in tbl.findall(_w("tr")):
            tcs = tr.findall(_w("tc"))
            for i, tc in enumerate(tcs):
                text = get_full_text(tc).strip()
                text_norm = text.replace(" ", "").replace("　", "")
                for k, v in table_mapping.items():
                    if k.replace(" ", "") == text_norm and i + 1 < len(tcs):
                        if v:
                            set_tc_text(tcs[i+1], _trim(v))
                        break

    para_mapping = [
        ("科别", patient.department),
        ("住院号/门诊号", patient.encounter_no),
        ("床号", patient.bed_no)
    ]

    for p in root.iter(_w("p")):
        text = get_full_text(p)
        if "科别" in text and "住院号" in text:
            found_key = None
            for r in p.findall(_w("r")):
                r_text = get_full_text(r).strip()
                if r_text in ["科别", "住院号/门诊号", "床号"]:
                    found_key = r_text
                elif found_key:
                    rPr = r.find(_w("rPr"))
                    if rPr is not None and rPr.find(_w("u")) is not None:
                        val = next((v for k, v in para_mapping if k == found_key), "")
                        for t in r.findall(_w("t")):
                            if t.text:
                                spaces = len(t.text)
                                val_str = f" {val} " if val else " "
                                if len(val_str) < spaces:
                                    t.text = val_str.center(spaces)
                                else:
                                    t.text = val_str
                        found_key = None


async def _generate_docx(inp, sections, template_path, output_path):
    """基于 Word 模板生成 DOCX，并将结构化草稿追加到正文。"""
    import zipfile
    ET.register_namespace("w", W_NS)
    ET.register_namespace("xml", XML_NS)
    with zipfile.ZipFile(template_path, "r") as zin:
        doc_xml = zin.read("word/document.xml")
    root = ET.fromstring(doc_xml)
    if not root.findall(f".//{_w('tbl')}"):
        raise RuntimeError("Invalid MDT opinion template: missing primary table.")
    _fill_docx_template(root, inp, sections)
    os.makedirs(os.path.dirname(output_path), exist_ok=True)
    with zipfile.ZipFile(output_path, "w", zipfile.ZIP_DEFLATED) as zout:
        with zipfile.ZipFile(template_path, "r") as zin:
            for item in zin.infolist():
                if item.filename == "word/document.xml":
                    zout.writestr(item, ET.tostring(root, encoding="unicode", xml_declaration=True))
                else:
                    zout.writestr(item, zin.read(item.filename))


async def _execute_document_generation(inp, context=None):
    if inp.document_type != "mdt_consultation_opinion":
        raise ValueError(f'Unsupported documentType "{inp.document_type}". 当前仅支持 mdt_consultation_opinion。')
    ctx = context or ToolExecutionContext()
    generated_at = _normalize_date(ctx.now)
    project_root = _resolve_project_root()
    template_path = os.path.join(project_root, TEMPLATE_RELATIVE_PATH)
    case_dir = os.path.join(project_root, CASE_RELATIVE_DIR)
    if not os.path.exists(template_path):
        raise FileNotFoundError(f"Missing MDT document template: {template_path}")
    _validate_opinion_save_payload(inp.opinion_save)
    draft_sections = _build_draft_sections(inp)
    p_name = _sanitize_filename(inp.patient_info.patient_name) if inp.patient_info and inp.patient_info.patient_name else "匿名患者"
    file_name = f"MDT病例讨论意见书_{p_name}_{_sanitize_filename(inp.consultation_id)}_{_format_timestamp(generated_at)}.docx"
    file_path, relative_path = os.path.join(case_dir, file_name), os.path.join(CASE_RELATIVE_DIR, file_name)
    os.makedirs(case_dir, exist_ok=True)
    await _generate_docx(inp, draft_sections, template_path, file_path)
    opinion_persistence = await _save_consultation_opinion(inp.opinion_save, ctx)
    avail = {s.section_key for s in draft_sections} | {s.title for s in draft_sections}
    missing_required_sections = [r for r in inp.template.get("requiredSections", []) if r not in avail]
    draft_id = f"draft-{_sanitize_filename(inp.consultation_id)}-{_format_timestamp(generated_at)}"
    has_pending = bool(inp.content.pending_items)
    return MDTDocumentTemplateGenerationOutput(
        draft_document={"draftId": draft_id, "documentType": inp.document_type, "title": "多学科协作诊治（MDT）病例讨论意见书", "status": "pending_host_confirmation" if has_pending else "pending_review", "aiGeneratedNotice": AI_GENERATED_NOTICE, "sections": [{"sectionKey": s.section_key, "title": s.title, "content": s.content, "sourceRefs": s.source_refs, "requiresConfirmation": s.requires_confirmation} for s in draft_sections]},
        validation={"templateMatched": True, "missingRequiredSections": missing_required_sections, "blockedForClinicalExecution": True, "reasons": ["已基于院内MDT病例讨论意见书模板生成AI草稿。", "未签发前阻断临床执行链路，不进入病历归档、医嘱、处方、检查申请或治疗申请流程。", *(["存在待确认事项，需主持专家确认后方可形成正式意见。"] if has_pending else [])]},
        review_workflow={"workflowId": f"workflow-{draft_id}", "currentStatus": "pending_review", "assignedReviewers": [r.user_id for r in inp.review_routing.reviewers]},
        generated_file={"fileName": file_name, "filePath": file_path, "relativePath": relative_path, "templatePath": template_path, "mimeType": GENERATED_DOCX_MIME_TYPE, "generatedAt": generated_at.isoformat()},
        opinion_persistence=opinion_persistence,
    )


mdt_document_template_generation_tool = ToolDefinition(
    name="mdt_document_template_generation",
    tool_id="REC_TOOL_006",
    display_name="MDT文书模板生成工具",
    description="按照本院MDT综合会诊意见书或会议纪要模板生成标准草稿，并必须通过 MCP 服务 mdt-mcp-server 的 consultation_opinion_save 工具将会诊意见写入或更新到 MDT_OPINION 库表。",
    atomic=True,
    source_skills=["MDT-REC-SKILL-07"],
    mcp_bindings=[
        McpToolBinding("consultation_opinion_save", "保存会诊意见（存在则更新，不存在则创建），将 opinionId、arrangementId、encounterId、encounterDeptId、mdtOpinion、opinionType、mdtDate、modifierBy 写入 MDT_OPINION 库表。", True, True),
        McpToolBinding("consultation_session_record_save", "将文书草稿内容作为会诊记录进行归档存储。", True),
        McpToolBinding("consultation_arrangement_get_by_id", "获取会诊安排信息，用于填充文书标题、时间和封面信息。", True),
        McpToolBinding("consultation_opinion_find_by_arrangement", "查询已存在的科室意见，防止重复生成或实现增量合并。", False),
    ],
    trigger=["主持专家宣布讨论结束", "核心议题均已有明确或待确认结论", "会诊秘书发起MDT意见书或会议纪要草稿生成"],
    input_schema={
        "type": "object", "additionalProperties": False,
        "required": ["consultationId", "documentType", "template", "content", "reviewRouting", "opinionSave"],
        "properties": {
            "consultationId": {"type": "string"},
            "documentType": {"type": "string", "enum": ["mdt_consultation_opinion", "meeting_minutes", "department_opinion_summary"]},
            "template": {"type": "object", "additionalProperties": False, "required": ["templateId", "templateName", "requiredSections"], "properties": {"templateId": {"type": "string"}, "templateName": {"type": "string"}, "requiredSections": {"type": "array", "minItems": 1, "items": {"type": "string"}}}},
            "patientInfo": {"type": "object", "additionalProperties": False, "properties": {"department": {"type": "string"}, "encounterNo": {"type": "string"}, "bedNo": {"type": "string"}, "patientName": {"type": "string"}, "gender": {"type": "string"}, "age": {"type": "string"}, "ethnicity": {"type": "string"}, "allergyHistory": {"type": "string"}, "homeAddress": {"type": "string"}, "contactAndPhone": {"type": "string"}, "preConsultationDiagnosis": {"type": "string"}}},
            "meetingInfo": {"type": "object", "additionalProperties": False, "properties": {"treatmentTime": {"type": "string"}, "treatmentLocation": {"type": "string"}, "recorder": {"type": "string"}}},
            "content": {"type": "object", "additionalProperties": False, "required": ["patientSummary", "evidenceSummary", "discussionQuestions", "discussionSummary", "departmentOpinions", "disputes", "risks", "consensus", "pendingItems"], "properties": {"patientSummary": {"type": "string"}, "evidenceSummary": {"type": "array", "items": {"type": "string"}}, "discussionQuestions": {"type": "array", "items": {"type": "string"}}, "discussionSummary": {"type": "string"}, "departmentOpinions": {"type": "array", "items": {"type": "object", "required": ["department", "opinion", "speakerRefs"], "properties": {"department": {"type": "string"}, "opinion": {"type": "string"}, "speakerRefs": {"type": "array", "items": {"type": "string"}}}}}, "disputes": {"type": "array", "items": {"type": "string"}}, "risks": {"type": "array", "items": {"type": "string"}}, "consensus": {"type": "array", "items": {"type": "string"}}, "pendingItems": {"type": "array", "items": {"type": "string"}}, "actionPlan": {"type": "array", "items": {"type": "string"}}}},
            "reviewRouting": {"type": "object", "additionalProperties": False, "required": ["reviewers"], "properties": {"reviewers": {"type": "array", "minItems": 1, "items": {"type": "object", "required": ["userId", "role"], "properties": {"userId": {"type": "string"}, "role": {"type": "string", "enum": ["consultation_secretary", "host_expert", "attending_doctor"]}}}}}},
            "opinionSave": {"type": "object", "additionalProperties": False, "description": "调用 MCP 服务 consultation_opinion_save 写入 MDT_OPINION 库表所需参数；8 个字段均为必填。", "required": ["opinionId", "arrangementId", "encounterId", "encounterDeptId", "mdtOpinion", "opinionType", "mdtDate", "modifierBy"], "properties": {"opinionId": {"type": "string"}, "arrangementId": {"type": "string"}, "encounterId": {"type": "string"}, "encounterDeptId": {"type": "string"}, "mdtOpinion": {"type": "string"}, "opinionType": {"type": "integer"}, "mdtDate": {"type": "string"}, "modifierBy": {"type": "string"}}},
        },
    },
    output_schema={
        "type": "object", "additionalProperties": False,
        "required": ["draftDocument", "validation", "reviewWorkflow", "generatedFile", "opinionPersistence"],
        "properties": {
            "draftDocument": {"type": "object", "required": ["draftId", "documentType", "title", "status", "aiGeneratedNotice", "sections"]},
            "validation": {"type": "object", "required": ["templateMatched", "missingRequiredSections", "blockedForClinicalExecution", "reasons"]},
            "reviewWorkflow": {"type": "object", "required": ["workflowId", "currentStatus", "assignedReviewers"]},
            "generatedFile": {"type": "object", "required": ["fileName", "filePath", "relativePath", "templatePath", "mimeType", "generatedAt"]},
            "opinionPersistence": {"type": "object", "required": ["mcpTool", "tableName", "operation", "saved", "requiredParameters", "auditRef"]},
            "archiveRecord": {"type": "object", "required": ["archiveId", "archivedAt"]},
        },
    },
    compliance=[
        "文书草稿必须明确标注AI生成，仅供人工修正与审核。",
        "生成会诊意见书草稿后，必须通过 MCP 服务 mdt-mcp-server 的 consultation_opinion_save 工具写入或更新 MDT_OPINION 库表。",
        "调用 consultation_opinion_save 时必须提供 opinionId、arrangementId、encounterId、encounterDeptId、mdtOpinion、opinionType、mdtDate、modifierBy，任何字段缺失或为空都不得执行写库。",
        "未签发AI初稿不得作为临床执行依据。",
        "人工审核签发前，不得自动进入病历归档、治疗申请、处方、检查申请或其他医嘱执行链路。",
    ],
    execute=_execute_document_generation,
    mcp_invocation_plan=[
        McpInvocationStep(1, "mcp_get_tool_description", "consultation_opinion_save", "获取保存会诊意见工具的实时参数描述，确认 8 个必填参数。", "固定传入目标工具名 consultation_opinion_save。"),
        McpInvocationStep(2, "mcp_call_tool", "consultation_opinion_save", "将会诊意见写入或更新到 MDT_OPINION 库表。", "使用 input.opinionSave 中的 opinionId、arrangementId、encounterId、encounterDeptId、mdtOpinion、opinionType、mdtDate、modifierBy。"),
    ],
)


# ═══════════════════════════════════════════════════════════════════════════════
# 工具注册表
# ═══════════════════════════════════════════════════════════════════════════════

ALL_TOOLS: Dict[str, ToolDefinition] = {
    t.tool_id: t
    for t in [
        consultation_task_query_tool,         # REC_TOOL_001
        consultation_material_read_tool,       # REC_TOOL_002
        speech_transcription_tool,             # REC_TOOL_003
        speaker_identification_tool,           # REC_TOOL_004
        medical_term_normalization_tool,       # REC_TOOL_005
        mdt_document_template_generation_tool, # REC_TOOL_006
        external_session_text_import_tool,     # REC_TOOL_007
    ]
}
