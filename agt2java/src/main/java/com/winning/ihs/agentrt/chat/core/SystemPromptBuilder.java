package com.winning.ihs.agentrt.chat.core;

import com.winning.ihs.agentrt.core.skills.SkillInfo;
import com.winning.ihs.agentrt.core.skills.SkillMetadata;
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
import com.winning.ihs.agentrt.core.config.DatasourceConfig;
import com.winning.ihs.agentrt.tools.db.DbDialect;
import com.winning.ihs.agentrt.tools.db.DbScopeResolver;
import com.winning.ihs.agentrt.tools.db.DbScopeResult;
import com.winning.ihs.agentrt.rest.loader.RestToolService;

import java.util.ArrayList;
import java.util.Date;
import java.util.List;
import java.util.stream.Collectors;

/**
    * 系统提示构建器 — 组装 LLM 系统提示内容
    * 从 LoopTurn.java 提取：buildSystemPrompt()、buildReminder()、loadInstructionPrompt()
 */
public class SystemPromptBuilder {

    private static final Logger log = LoggerFactory.getLogger(SystemPromptBuilder.class); // 日志器

    /**
        * 构建完整的系统提示字符串
        * @param template          PromptTemplate（含 agent 和系统提示基础）
        * @param modelId           模型 ID
        * @param extraSystemPrompt 额外的系统提示内容
        * @return 完整的系统提示字符串
     */
    public static String buildSystemPrompt(PromptTemplate template, String modelId, String extraSystemPrompt) {
        return String.join("\n\n", buildSystemPromptSegments(template, modelId, extraSystemPrompt, null));
    }

    /**
        * 分段构建 system prompt — 身份段与环境/指令段分离
     */
    public static List<String> buildSystemPromptSegments(PromptTemplate template, String modelId, String extraSystemPrompt) {
        return buildSystemPromptSegments(template, modelId, extraSystemPrompt, null);
    }

    /**
        * 分段构建 system prompt — 可传入 ToolResolveResult 以避免重复 MCP 工具发现
     */
    public static List<String> buildSystemPromptSegments(PromptTemplate template, String modelId,
                                                         String extraSystemPrompt, ToolResolveResult toolContext) {
        List<String> segments = new ArrayList<>();
        AgentInfo agent = AgentService.INSTANCE.getAgent(template.getAgentName());

        String identity = buildIdentitySegment(template, modelId, agent);
        if (identity != null && !identity.isBlank()) {
            log.info("system-prompt-source agent={} length={}", template.getAgentName(), identity.length());
            segments.add(identity);
        }

        String context = buildContextSegment(template, modelId, extraSystemPrompt, agent, toolContext);
        if (context != null && !context.isBlank()) {
            segments.add(context);
        }

        // A2UI 通道规则 + 表单 catalog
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

    private static String buildContextSegment(PromptTemplate template, String modelId, String extraSystemPrompt,
                                              AgentInfo agent, ToolResolveResult toolContext) {
        StringBuilder sb = new StringBuilder();
        sb.append(String.join("\n\n", SystemPrompt.provider(modelId)));
        sb.append("\n\n");
        sb.append(template.getSystemPrompt());
        sb.append("\n\n");
        sb.append(buildAgentIdentityGuard(template.getAgentName()));

        String instructionContent = loadInstructionPrompt();
        if (instructionContent != null && !instructionContent.isEmpty()) {
            sb.append("\n\n<instructions>\n").append(instructionContent).append("\n</instructions>");
        }

        sb.append("\n\n<env>\n");
        sb.append("  model: ").append(modelId).append("\n");
        sb.append("  cwd: ").append(Instance.directory()).append("\n");
        sb.append("  platform: ").append(System.getProperty("os.name").toLowerCase()).append("\n");
        sb.append("  date: ").append(new Date()).append("\n");
        sb.append("</env>");
        sb.append(buildDgSpaceBlock());
        sb.append(buildDatasourcesBlock());
        sb.append(buildAvatarConflictPolicyBlock(agent));
        sb.append(buildMcpUsageBlock(toolContext));
        sb.append(buildRestUsageBlock());

        if (extraSystemPrompt != null && !extraSystemPrompt.isBlank()) {
            sb.append("\n\n<patient-context>\n").append(extraSystemPrompt).append("\n</patient-context>");
        }

        // 注入可用 skills
        List<SkillInfo> filtered = List.of();
        if (SkillService.INSTANCE != null) {
            List<SkillInfo> skills = SkillService.INSTANCE.listSkills();
            filtered = SkillFmt.filterForAgent(skills, agent);
            if (!filtered.isEmpty()) {
                sb.append("\n\nSkills provide specialized instructions and workflows for specific tasks.");
                sb.append("\nUse the skill tool to load a skill when a task matches its description.");
                sb.append("\n\n").append(SkillFmt.fmtVerbose(filtered));
            }
        }

        // 注入可见技能的 systemPrompt 片段（始终生效层）
        if (!filtered.isEmpty()) {
            List<String> systemPrompts = filtered.stream()
                    .map(SkillInfo::getMetadata)
                    .map(SkillMetadata::getSystemPrompt)
                    .filter(sp -> sp != null && !sp.isBlank())
                    .collect(Collectors.toList());
            if (!systemPrompts.isEmpty()) {
                sb.append("\n\n<skill_system_prompts>\n");
                for (String sp : systemPrompts) {
                    sb.append(sp).append("\n");
                }
                sb.append("</skill_system_prompts>");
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
        if ("zh".equalsIgnoreCase(com.winning.ihs.agentrt.core.config.AgentRTProp.INSTANCE.getLanguage())) {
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

    static String buildDatasourcesBlock() {
        DbScopeResult scope = DbScopeResolver.resolveForRequest();
        if (!scope.hasAny()) {
            return "";
        }
        boolean zh = "zh".equalsIgnoreCase(AgentRTProp.INSTANCE.getLanguage());
        StringBuilder sb = new StringBuilder("\n\n<datasources>\n");
        sb.append("  count: ").append(scope.datasources().size()).append("\n");
        sb.append("  default: ").append(scope.defaultName()).append("\n");
        sb.append("  selected: ").append(scope.effectiveName()).append("\n");
        sb.append("  scope: ").append(scope.scopeKey()).append("\n");
        if (zh) {
            sb.append("  note: db_query 默认使用 selected 数据源；用户可在前台切换或口头要求切换；")
                    .append("同名数据源按 avatar > doppel-shared > agent > system 覆盖。\n");
        } else {
            sb.append("  note: db_query uses the selected datasource by default; user may switch in UI or by asking; ")
                    .append("same-name entries override in order avatar > doppel-shared > agent > system.\n");
        }
        for (var entry : scope.datasources().entrySet()) {
            String name = entry.getKey();
            DatasourceConfig config = entry.getValue();
            DbDialect.Type dialect = DbDialect.detect(config);
            sb.append("  - name: ").append(name).append("\n");
            sb.append("    dialect: ").append(DbDialect.label(dialect)).append("\n");
            if (config.getDatabase() != null && !config.getDatabase().isBlank()) {
                sb.append("    database: ").append(config.getDatabase()).append("\n");
            }
            String purpose = scope.purposes().get(name);
            if (purpose != null && !purpose.isBlank()) {
                sb.append("    purpose: ").append(purpose).append("\n");
            }
            sb.append("    sql_hint: ").append(DbDialect.sqlHint(dialect, zh)).append("\n");
        }
        sb.append("</datasources>");
        return sb.toString();
    }

    static String buildAvatarConflictPolicyBlock(AgentInfo agent) {
        if (!AvatarHelper.isAvatar(agent)) {
            return "";
        }
        return "\n\n" + com.winning.ihs.agentrt.core.avatar.AvatarMemoryConflictPolicy.promptBlock();
    }

    /** MCP 连接与调用说明 — 搜索模式下注入 server 概要 + mcp_search/mcp_call 工作流 */
    static String buildMcpUsageBlock() {
        return buildMcpUsageBlock(null);
    }

    static String buildMcpUsageBlock(ToolResolveResult toolContext) {
        if (McpClientService.INSTANCE == null) {
            return "";
        }
        int mcpToolCount;
        boolean mcpSearchMode;
        if (toolContext != null) {
            mcpToolCount = toolContext.mcpToolCount();
            mcpSearchMode = toolContext.mcpSearchMode();
        } else {
            try {
                mcpToolCount = McpClientService.INSTANCE.getToolCount();
            } catch (Exception e) {
                return "";
            }
            int threshold = AgentRTProp.INSTANCE.getMcpSearchThreshold();
            mcpSearchMode = mcpToolCount >= threshold;
        }
        return buildMcpUsageBlock(mcpToolCount, mcpSearchMode);
    }

    private static String buildMcpUsageBlock(int mcpToolCount, boolean mcpSearchMode) {
        if (mcpToolCount <= 0) {
            return "";
        }
        if (mcpSearchMode) {
            return "\n\n" + McpClientService.INSTANCE.buildServerSummary();
        }
        boolean zh = "zh".equalsIgnoreCase(AgentRTProp.INSTANCE.getLanguage());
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

    /** Rest Catalog 分区概要 — 搜索模式下注入，对齐 MCP buildServerSummary */
    static String buildRestUsageBlock() {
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
        boolean zh = "zh".equalsIgnoreCase(AgentRTProp.INSTANCE.getLanguage());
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

    private static String buildAgentIdentityGuard(String agentName) {
        String normalized = (agentName == null || agentName.isBlank()) ? "unknown" : agentName.trim();
        if ("zh".equalsIgnoreCase(com.winning.ihs.agentrt.core.config.AgentRTProp.INSTANCE.getLanguage())) {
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
        * 构建周期性提醒消息
        * @param modelId 模型 ID
        * @return 提醒消息字符串
     */
    public static String buildReminder(String modelId) {
        return "<reminder>\nCurrent environment:\n  model: " + modelId +
                "\n  cwd: " + Instance.directory() +
                "\n  platform: " + System.getProperty("os.name").toLowerCase() +
                "\n  date: " + new Date() +
                "\nRemember to use appropriate tools for your task.\n</reminder>";
    }

    /**
        * 从工作目录加载指令文件（AGENTS.md、CLAUDE.md 等）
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