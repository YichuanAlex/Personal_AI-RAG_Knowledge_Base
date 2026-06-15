package com.winning.ihs.agentrt.chat.core;

import com.winning.ihs.agentrt.core.skills.SkillInfo;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import com.winning.ihs.agentrt.base.server.RequestCtx;
import com.winning.ihs.agentrt.core.dgspace.DgSpaceMaterialsLister;
import com.winning.ihs.agentrt.core.dgspace.DgSpaceSpaceRef;
import com.winning.ihs.agentrt.core.project.Instance;
import com.winning.ihs.agentrt.base.service.AgentService;
import com.winning.ihs.agentrt.core.agents.AgentInfo;
import com.winning.ihs.agentrt.core.avatar.AvatarHelper;
import com.winning.ihs.agentrt.core.skills.SkillService;
import com.winning.ihs.agentrt.core.skills.SkillFmt;
import com.winning.ihs.agentrt.chat.resolve.A2uiPrompt;
import com.winning.ihs.agentrt.chat.resolve.SystemPrompt;
import com.winning.ihs.agentrt.core.config.AgentRTProp;
import com.winning.ihs.agentrt.core.mcpsdk.McpClientService;
import com.winning.ihs.agentrt.rest.loader.RestToolService;
import com.winning.ihs.agentrt.rest.loader.SessionRestAuthGate;
import com.winning.ihs.agentrt.tools.cli.CliToolService;
import com.winning.ihs.agentrt.tools.db.DbDialect;
import com.winning.ihs.agentrt.tools.db.DbQueryTool;
import com.winning.ihs.agentrt.tools.db.DbScopeResolver;
import com.winning.ihs.agentrt.tools.db.DbScopeResult;
import com.winning.ihs.agentrt.tools.db.SchemaIndex;
import com.winning.ihs.agentrt.tools.db.WorkspaceDbGate;
import com.winning.ihs.agentrt.tools.srch.ToolDiscoverySupport;

import java.util.ArrayList;
import java.util.Date;
import java.util.List;

/**
 * 系统提示构建器 — 组装 LLM 系统提示内容。
 *
 * 从 LoopTurn.java 提取：buildSystemPrompt()、buildReminder()、loadInstructionPrompt()。
 */
public class SystemPromptBuilder {

    private static final Logger log = LoggerFactory.getLogger(SystemPromptBuilder.class); // 日志器

    /**
     * 构建完整的系统提示字符串。
     *
     * @param template          PromptTemplate（含 agent 和系统提示基础）
     * @param modelId           模型 ID
     * @param extraSystemPrompt 额外的系统提示内容
     * @return 完整的系统提示字符串
     */
    public static String buildSystemPrompt(PromptTemplate template, String modelId, String extraSystemPrompt) {
        return String.join("\n\n", buildSystemPromptSegments(template, modelId, extraSystemPrompt));
    }

    /**
     * 分段构建 system prompt — 身份段与环境/指令段分离，对齐 TS LlmClientCore。
     */
    public static List<String> buildSystemPromptSegments(PromptTemplate template, String modelId, String extraSystemPrompt) {
        List<String> segments = new ArrayList<>();
        AgentInfo agent = AgentService.INSTANCE.getAgent(template.getAgentName());

        String identity = buildIdentitySegment(template, modelId, agent);
        if (identity != null && !identity.isBlank()) {
            log.info("system-prompt-source agent={} length={}", template.getAgentName(), identity.length());
            segments.add(identity);
        }

        String instructions = buildInstructionsSegment();
        if (instructions != null && !instructions.isBlank()) {
            segments.add(instructions);
        }

        String context = buildContextSegment(template, modelId, extraSystemPrompt, agent);
        if (context != null && !context.isBlank()) {
            segments.add(context);
        }

        // A2UI 通道规则 + 表单 catalog（对齐 TS LoopTurn systemA2ui）
        for (String a2uiSegment : A2uiPrompt.instructions(agent)) {
            if (a2uiSegment != null && !a2uiSegment.isBlank()) {
                segments.add(a2uiSegment);
            }
        }
        return segments;
    }

    private static String buildIdentitySegment(PromptTemplate template, String modelId, AgentInfo agent) {
        if (agent != null && agent.getPrompt() != null && !agent.getPrompt().isBlank()) {
            return agent.getPrompt();
        }
        if (AvatarHelper.isAvatar(agent)) {
            String avatarName = AvatarHelper.avatarDisplayName(agent);
            log.info("system-prompt-source avatar-fallback name={}", avatarName);
            if (AgentRTProp.INSTANCE.isZh()) {
                return "你是 " + avatarName + "，一名 AI 助手。请按照以下说明协助用户。";
            }
            return "You are " + avatarName + ", an AI assistant. Follow the instructions below to assist the user.";
        }
        if (template.getSystemPrompt() != null && !template.getSystemPrompt().isBlank()) {
            return template.getSystemPrompt();
        }
        List<String> providerPrompt = SystemPrompt.provider(modelId);
        if (providerPrompt == null || providerPrompt.isEmpty()) {
            return null;
        }
        return String.join("\n\n", providerPrompt);
    }

    /** 项目级指令文件 — 独立 segment，与运行时环境块分离。 */
    static String buildInstructionsSegment() {
        String instructionContent = loadInstructionPrompt();
        if (instructionContent == null || instructionContent.isEmpty()) {
            return "";
        }
        return "<instructions>\n" + instructionContent + "\n</instructions>";
    }

    private static String buildContextSegment(PromptTemplate template, String modelId, String extraSystemPrompt, AgentInfo agent) {
        StringBuilder sb = new StringBuilder();
        sb.append(buildAgentIdentityGuard(template.getAgentName()));

        sb.append("\n\n<env>\n");
        sb.append("  model: ").append(modelId).append("\n");
        sb.append("  cwd: ").append(Instance.directory()).append("\n");
        sb.append("  platform: ").append(System.getProperty("os.name").toLowerCase()).append("\n");
        sb.append("  date: ").append(new Date()).append("\n");
        sb.append("</env>");
        sb.append(buildDgSpaceBlock());
        sb.append(buildAvatarConflictPolicyBlock(agent));
        if (ToolDiscoverySupport.isFederatedDiscoveryActive(agent)) {
            sb.append(buildToolDiscoveryBlock(agent));
            sb.append(buildDeferredCatalogSummaries(agent));
        } else {
            sb.append(buildMcpUsageBlock());
            sb.append(buildRestUsageBlock());
        }
        sb.append(buildCapabilityRoutingBlock(agent));
        sb.append(buildRestContextBlock());
        sb.append(buildDbToolsBlock());

        if (extraSystemPrompt != null && !extraSystemPrompt.isBlank()) {
            sb.append("\n\n<patient-context>\n").append(extraSystemPrompt).append("\n</patient-context>");
        }

        // 注入可用 skills（摘要列表；详情通过 skill 工具按需加载）
        if (SkillService.INSTANCE != null) {
            List<SkillInfo> skills = SkillService.INSTANCE.listSkills();
            List<SkillInfo> filtered = SkillFmt.filterForAgent(skills, agent);
            if (!filtered.isEmpty()) {
                boolean zh = AgentRTProp.INSTANCE.isZh();
                sb.append("\n\n<available_skills>\n");
                if (zh) {
                    sb.append("任务匹配时用 skill 工具加载完整说明。\n");
                } else {
                    sb.append("Use the skill tool to load full instructions when a task matches.\n");
                }
                sb.append(SkillFmt.fmtBrief(filtered));
                sb.append("\n</available_skills>");
            }
        }

        return sb.toString();
    }

    static String buildDgSpaceBlock() {
        DgSpaceSpaceRef ref = RequestCtx.currentDgSpaceRef();
        if (ref == null) {
            return "";
        }
        List<String> files = DgSpaceMaterialsLister.listTopLevel(ref.materialsRoot());
        StringBuilder sb = new StringBuilder("\n\n<dgspace>\n");
        sb.append("  type: ").append(ref.type().name().toLowerCase()).append("\n");
        sb.append("  runtime_id: ").append(ref.runtimeId()).append("\n");
        sb.append("  materials_root: ").append(ref.materialsRoot()).append("\n");
        if (AgentRTProp.INSTANCE.isZh()) {
            sb.append("  note: 用户业务资料在 materials_root。read/list/grep/glob/write/edit 未指定路径时以此目录为根；")
                    .append("write/edit 仅可在此目录内创建或修改文件，禁止写到 materials_root 之外。")
                    .append("不可访问其他分身或 shared/ 只读区。")
                    .append(".agent/ 为系统运行时配置（已通过身份段加载，fs 工具不可读不可写）；")
                    .append("用户询问数字空间有哪些文件/内容时，只依据 files 或 list 工具结果回答，")
                    .append("不得列举 .agent/ 下文件，不得声称 read 读到了 .agent 内容。\n");
        } else {
            sb.append("  note: User materials live under materials_root. read/list/grep/glob/write/edit default to this directory; ")
                    .append("writes must stay under materials_root (no paths outside this workspace). ")
                    .append(".agent/ and system bundle asset dirs are not readable or writable via fs tools. ")
                    .append("When asked what is in the dgspace, answer only from files or successful list output; ")
                    .append("do not enumerate .agent/ or claim read access to it.\n");
        }
        sb.append("  files: ").append(files).append("\n");
        sb.append("</dgspace>");
        return sb.toString();
    }

    static String buildAvatarConflictPolicyBlock(AgentInfo agent) {
        if (!AvatarHelper.isAvatar(agent)) {
            return "";
        }
        return "\n\n" + com.winning.ihs.agentrt.core.avatar.AvatarMemoryConflictPolicy.promptBlock();
    }

    /** 统一工具发现 workflow — federated 模式下注入 */
    static String buildToolDiscoveryBlock(AgentInfo agent) {
        if (!ToolDiscoverySupport.isFederatedDiscoveryActive(agent)) {
            return "";
        }
        boolean zh = AgentRTProp.INSTANCE.isZh();
        StringBuilder sb = new StringBuilder("\n\n<tool_discovery>\n");
        if (zh) {
            sb.append("外部工具（REST/MCP/CLI）未全量注入。统一流程：\n");
            sb.append("1. tool_search(query) → 返回 family + tool_key + invoke\n");
            sb.append("2. 参数不清楚 → rest_help（REST）、mcp_help（MCP）或 cli_tool(mode=help)（CLI）\n");
            sb.append("3. 按 family 执行 rest_call / mcp_call / cli_tool\n");
            sb.append("业务数据（科室/医生/患者/医嘱/Winex/Akso）优先选 family=rest 的结果。\n");
            sb.append("用户指定 REST/MCP/CLI 时，可用 tool_search(query, family=rest|mcp|cli)。\n");
        } else {
            sb.append("External tools (REST/MCP/CLI) are not fully injected. Unified workflow:\n");
            sb.append("1. tool_search(query) → family + tool_key + invoke\n");
            sb.append("2. If params unclear → rest_help (REST), mcp_help (MCP), or cli_tool(mode=help) (CLI)\n");
            sb.append("3. Execute via rest_call / mcp_call / cli_tool by family\n");
            sb.append("For business data (departments, doctors, patients, orders, Winex/Akso), prefer family=rest.\n");
            sb.append("When user specifies REST/MCP/CLI, use tool_search(query, family=rest|mcp|cli).\n");
        }
        sb.append("</tool_discovery>");
        return sb.toString();
    }

    /** Federated 模式下注入 MCP/REST 目录概要（不含族级 search workflow） */
    static String buildDeferredCatalogSummaries(AgentInfo agent) {
        StringBuilder sb = new StringBuilder();
        if (ToolDiscoverySupport.isMcpSearchMode() && McpClientService.INSTANCE != null) {
            sb.append("\n\n").append(McpClientService.INSTANCE.buildServerCatalogSummary());
        }
        if (ToolDiscoverySupport.isRestSearchMode() && RestToolService.INSTANCE != null && RestToolService.INSTANCE.isActive()) {
            sb.append("\n\n").append(RestToolService.INSTANCE.buildPartitionCatalogSummary());
        }
        return sb.toString();
    }

    /** MCP 连接与调用说明 — 非 federated 搜索模式下注入 server 概要 + mcp_search/mcp_call 工作流 */
    static String buildMcpUsageBlock() {
        if (McpClientService.INSTANCE == null) {
            return "";
        }
        int mcpToolCount;
        try {
            mcpToolCount = McpClientService.INSTANCE.getToolCallbacks().size();
        } catch (Exception e) {
            return "";
        }
        if (mcpToolCount <= 0) {
            return "";
        }
        int threshold = AgentRTProp.INSTANCE.getMcpSearchThreshold();
        if (mcpToolCount >= threshold) {
            return "\n\n" + McpClientService.INSTANCE.buildServerSummary();
        }
        boolean zh = AgentRTProp.INSTANCE.isZh();
        if (zh) {
            return "\n\n<mcp_tools>\n"
                    + "已连接 MCP，工具以 {服务器名}_{工具名} 注册在你的工具列表中（例如 mdt_clinical_xxx）。\n"
                    + "请直接调用带前缀的工具名，不要假设存在无前缀的 consultation_* 函数。\n"
                    + "可用 mcp_status 查看连接状态。\n"
                    + "</mcp_tools>";
        }
        return "\n\n<mcp_tools>\n"
                + "MCP is connected. Tools appear in your tool list as {server}_{tool_name} "
                + "(e.g. mdt_clinical_consultation_application_get_by_id).\n"
                + "Invoke the prefixed name directly; bare names like consultation_* are not registered.\n"
                + "Use mcp_status for connection health.\n"
                + "</mcp_tools>";
    }

    /** Rest Catalog 分区概要 — 搜索模式下注入，对齐 MCP buildServerSummary。 */
    static String buildRestUsageBlock() {
        if (!SessionRestAuthGate.isRestAvailableForCurrentSession()) {
            return "";
        }
        if (RestToolService.INSTANCE == null || !RestToolService.INSTANCE.isActive()) {
            return "";
        }
        int restToolCount = RestToolService.INSTANCE.getEstimatedToolCount();
        if (restToolCount <= 0) {
            return "";
        }
        int threshold = AgentRTProp.INSTANCE.getRestSearchThreshold();
        if (restToolCount >= threshold) {
            return "\n\n" + RestToolService.INSTANCE.buildPartitionSummary();
        }
        boolean zh = AgentRTProp.INSTANCE.isZh();
        if (zh) {
            return "\n\n<rest_tools>\n"
                    + "Akso REST Catalog 已加载（约 " + restToolCount + " 个操作），工具以 {partition}__{group}__{operationId} 注册。\n"
                    + "请直接调用 tool_key，或使用 rest_status 查看状态。\n"
                    + "</rest_tools>";
        }
        return "\n\n<rest_tools>\n"
                + "Akso REST catalog loaded (~" + restToolCount + " operations). Tools use {partition}__{group}__{operationId}.\n"
                + "Invoke tool_key directly, or use rest_status for health.\n"
                + "</rest_tools>";
    }

    /** DB 工具工作流 — 有 db_connection.yaml 时注入 */
    static String buildDbToolsBlock() {
        if (!DbQueryTool.hasConfig() || !WorkspaceDbGate.isDbAvailableForCurrentSession()) {
            return "";
        }
        DbScopeResult scope = DbScopeResolver.resolveForRequest();
        if (!scope.hasAny() || scope.effectiveName() == null || scope.effectiveName().isBlank()) {
            return "";
        }
        String ds = scope.effectiveName();
        DbDialect.Type dialect = scope.datasources().containsKey(ds)
                ? DbDialect.detect(scope.datasources().get(ds))
                : DbDialect.Type.UNKNOWN;
        SchemaIndex index = SchemaIndex.Cache.getOrBuild(scope);
        boolean hasSchema = index.hasAny();
        boolean zh = AgentRTProp.INSTANCE.isZh();
        StringBuilder sb = new StringBuilder("\n\n<db_tools>\n");
        if (zh) {
            sb.append("数据库工具：db_status（状态）→ db_schema（搜表/索引）→ db_help（字段）→ db_query（SELECT）。\n");
            sb.append("db_query 只能查询 db_schema/db_help 中已登记的表；未登记表名会被拒绝。\n");
            sb.append("当前数据源: ").append(ds).append("，方言: ").append(DbDialect.label(dialect)).append("。\n");
            if (hasSchema) {
                sb.append("sql_hint: ").append(DbDialect.sqlHint(dialect, true)).append("\n");
            } else {
                sb.append("（未加载表模型 MD，db_schema/db_help 不可用）\n");
            }
        } else {
            sb.append("DB tools: db_status → db_schema → db_help → db_query (SELECT only).\n");
            sb.append("db_query may only use tables listed in db_schema/db_help; unknown names are rejected.\n");
            sb.append("Current datasource: ").append(ds).append(", dialect: ").append(DbDialect.label(dialect)).append(".\n");
            if (hasSchema) {
                sb.append("sql_hint: ").append(DbDialect.sqlHint(dialect, false)).append("\n");
            } else {
                sb.append("(Schema MD not loaded; db_schema/db_help unavailable.)\n");
            }
        }
        sb.append("</db_tools>");
        return sb.toString();
    }

    /**
     * 能力路由 — 告诉模型 REST / MCP / CLI / 本地文件 各自适用场景，减少误选工具族。
     * plan 智能体不注入（其回合不执行桥接工具）。
     */
    static String buildCapabilityRoutingBlock(AgentInfo agent) {
        if (isPlanAgent(agent)) {
            return "";
        }
        return wrapCapabilityRouting(agent, false);
    }

    private static String wrapCapabilityRouting(AgentInfo agent, boolean compact) {
        boolean restAvailable = isRestCatalogAvailable();
        boolean mcpAvailable = isMcpConnected();
        boolean cliAvailable = isCliAvailable(agent);
        boolean federated = ToolDiscoverySupport.isFederatedDiscoveryActive(agent);
        boolean zh = AgentRTProp.INSTANCE.isZh();
        String tag = compact ? "reminder" : "capability_routing";
        StringBuilder sb = new StringBuilder(compact ? "<" + tag + ">\n" : "\n\n<" + tag + ">\n");
        if (zh) {
            sb.append(compact ? "工具路由提醒：\n" : "按任务类型选择工具，不要混用或通过 bash/扫目录猜测 API：\n");
            if (federated) {
                appendRoutingLine(sb, true,
                        "不确定外部工具 → tool_search；按结果 family 执行 rest_call / mcp_call / cli_tool");
                appendRoutingLine(sb, restAvailable,
                        "业务数据（科室、医生、患者、医嘱、Winex/Akso）→ 优先 family=rest");
            } else {
                appendRoutingLine(sb, restAvailable,
                        "业务数据（科室、医生、患者、医嘱、Winex/Akso）→ rest_search + rest_call");
                appendRoutingLine(sb, mcpAvailable,
                        "外部集成（Tushare、浏览器、Datadog 等）→ mcp_search + mcp_call");
                appendRoutingLine(sb, cliAvailable,
                        "数字空间 CLI 包（邮件、TFS 等）→ cli_search + cli_tool");
            }
            appendRoutingLine(sb, true,
                    "本地文件与代码 → read/grep/glob/list（必要时 write/edit），勿用 bash 扫目录");
            if (!compact) {
                sb.append("用户明确要求 REST/MCP/CLI 时，必须按指定路径执行。");
            }
        } else {
            sb.append(compact ? "Tool routing reminder:\n" : "Route by task type; do not mix tool families or guess APIs via bash/directory scans:\n");
            if (federated) {
                appendRoutingLine(sb, true,
                        "Unsure which external tool → tool_search; invoke rest_call / mcp_call / cli_tool by family");
                appendRoutingLine(sb, restAvailable,
                        "Business data → prefer family=rest in tool_search results");
            } else {
                appendRoutingLine(sb, restAvailable,
                        "Business data → rest_search + rest_call");
                appendRoutingLine(sb, mcpAvailable,
                        "External MCP integrations → mcp_search + mcp_call");
                appendRoutingLine(sb, cliAvailable,
                        "DgSpace CLI packages → cli_search + cli_tool");
            }
            appendRoutingLine(sb, true,
                    "Local files/code → read/grep/glob/list; avoid bash directory scans");
            if (!compact) {
                sb.append("When the user explicitly requests REST, MCP, or CLI, follow that path only.");
            }
        }
        sb.append("\n</").append(tag).append(">");
        return sb.toString();
    }

    private static void appendRoutingLine(StringBuilder sb, boolean enabled, String line) {
        if (!enabled) {
            return;
        }
        sb.append("- ").append(line).append('\n');
    }

    private static boolean isPlanAgent(AgentInfo agent) {
        return agent != null && "plan".equalsIgnoreCase(agent.getName());
    }

    private static boolean isMcpConnected() {
        if (McpClientService.INSTANCE == null) {
            return false;
        }
        try {
            return McpClientService.INSTANCE.getToolCallbacks().size() > 0;
        } catch (Exception e) {
            return false;
        }
    }

    private static boolean isRestCatalogAvailable() {
        if (!SessionRestAuthGate.isRestAvailableForCurrentSession()) {
            return false;
        }
        if (RestToolService.INSTANCE == null || !RestToolService.INSTANCE.isActive()) {
            return false;
        }
        return RestToolService.INSTANCE.getEstimatedToolCount() > 0;
    }

    private static boolean isCliAvailable(AgentInfo agent) {
        if (CliToolService.INSTANCE == null) {
            return false;
        }
        try {
            return !CliToolService.INSTANCE.getToolCallbacksForAgent(agent).isEmpty();
        } catch (Exception e) {
            return false;
        }
    }

    /** REST 登录上下文 — 自动注入 userCode、orgName、hospitalSoid 等租户字段，不含 token */
    static String buildRestContextBlock() {
        com.winning.ihs.agentrt.rest.loader.SessionRestAuthContext ctx = SessionRestAuthGate.currentContext();
        if (ctx == null || !ctx.hasValidAuth()) {
            return "";
        }
        StringBuilder sb = new StringBuilder("\n\n<rest-context>\n");
        if (!ctx.getUserCode().isBlank()) {
            sb.append("  userCode: ").append(ctx.getUserCode()).append("\n");
        }
        if (!ctx.getOrgName().isBlank()) {
            sb.append("  orgName: ").append(ctx.getOrgName()).append("\n");
        }
        if (!ctx.getCurrentOrgId().isBlank()) {
            sb.append("  currentOrgId: ").append(ctx.getCurrentOrgId()).append("\n");
        }
        if (!ctx.getHospitalSoid().isBlank()) {
            sb.append("  hospitalSoid: ").append(ctx.getHospitalSoid()).append("\n");
        }
        if (!ctx.getHospitalAreaId().isBlank()) {
            sb.append("  hospitalAreaId: ").append(ctx.getHospitalAreaId()).append("\n");
        }
        sb.append("</rest-context>");
        return sb.toString();
    }

    private static String buildAgentIdentityGuard(String agentName) {
        String normalized = (agentName == null || agentName.isBlank()) ? "unknown" : agentName.trim();
        if (AgentRTProp.INSTANCE.isZh()) {
            return String.join("\n",
                    "<agent-identity>",
                    "当前回合必须以智能体 '" + normalized + "' 的身份执行与回答。",
                    "若用户询问“你是哪个智能体/当前是谁在处理”，必须明确回答 '" + normalized + "'。",
                    "除非当前智能体就是 coordinator，否则不要自称 coordinator。",
                    "</agent-identity>"
            );
        }
        return String.join("\n",
                "<agent-identity>",
                "This turn must execute and answer as agent '" + normalized + "'.",
                "If asked which agent is handling the request, explicitly answer '" + normalized + "'.",
                "Do not claim to be coordinator unless the current agent is coordinator.",
                "</agent-identity>"
        );
    }

    /**
     * 构建周期性提醒 — 仅重复工具路由要点，不再复读 env（env 已在 system prompt 主段）。
     */
    public static String buildReminder(String modelId, AgentInfo agent) {
        if (isPlanAgent(agent)) {
            return buildPlanReminder();
        }
        return wrapCapabilityRouting(agent, true);
    }

    /** 兼容旧签名 — 无 agent 上下文时使用通用路由提醒。 */
    public static String buildReminder(String modelId) {
        return buildReminder(modelId, null);
    }

    private static String buildPlanReminder() {
        if (AgentRTProp.INSTANCE.isZh()) {
            return "<reminder>\n当前为 plan 模式：用 todo_add 维护待办，用 plan_exit 结束规划；本模式不执行业务 REST/MCP 调用。\n</reminder>";
        }
        return "<reminder>\nPlan mode: use todo_add for todos and plan_exit when done; do not invoke REST/MCP bridges in this mode.\n</reminder>";
    }

    /**
     * 从工作目录加载指令文件（AGENTS.md、CLAUDE.md 等）。
     *
     * @return 指令文件内容，没有找到则返回空字符串
     */
    public static String loadInstructionPrompt() {
        String cwd = Instance.directory();
        StringBuilder content = new StringBuilder();
        String[] instructionFiles = {"AGENTS.md", "CLAUDE.md", ".llmbrain/instructions.md"};
        for (String fileName : instructionFiles) {
            java.nio.file.Path filePath = java.nio.file.Path.of(cwd, fileName);
            if (java.nio.file.Files.exists(filePath)) {
                try {
                    String fileContent = java.nio.file.Files.readString(filePath);
                    if (!fileContent.isEmpty()) {
                        content.append("=== ").append(fileName).append(" ===\n").append(fileContent).append("\n\n");
                    }
                } catch (Exception e) {
                    log.warn("Failed to read instruction file {}: {}", fileName, e.getMessage());
                }
            }
        }
        return content.toString();
    }
}