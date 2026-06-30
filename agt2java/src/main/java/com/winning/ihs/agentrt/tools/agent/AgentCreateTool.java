package com.winning.ihs.agentrt.tools.agent;

import com.winning.ihs.agentrt.asset.agent.AgentInfo;
import com.winning.ihs.agentrt.asset.agent.AgentRegistry;
import com.winning.ihs.agentrt.asset.space.AgentCreateService;
import com.winning.ihs.agentrt.tools.base.ContextHolder;
import com.winning.ihs.agentrt.tools.base.OtherTool;
import com.winning.ihs.agentrt.tools.base.ToolDefintion;
import com.winning.ihs.agentrt.tools.base.ToolInfo;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.ai.tool.annotation.Tool;
import org.springframework.ai.tool.annotation.ToolParam;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * agent_create 工具 — 创建新的数字空间智能体。仅 BuildAgent 可用。
 *
 * <p>工具内部校验调用方为 build 且 fullAccess，否则拒绝；
 * 实际写入由 {@link AgentCreateService} 完成（校验 + 原子写 agent.md + 骨架目录 + 热加载）。
 */
public class AgentCreateTool extends OtherTool {
    private static final Logger log = LoggerFactory.getLogger(AgentCreateTool.class);
    public static volatile AgentCreateTool INSTANCE;
    public static final String TOOL_ID = "agent_create";

    public AgentCreateTool() {
        INSTANCE = this;
    }

    @Override
    public ToolInfo info() {
        return define();
    }

    public static ToolInfo define() {
        String desc = "Create a new digital-space agent under dgspace/agents/{agentId}/. "
                + "Generates .agent/agent.md (YAML frontmatter + prompt) and skeleton resource dirs, "
                + "then hot-reloads so the new agent is immediately visible. "
                + "Only the built-in build agent may call this tool. "
                + "Do NOT manually write agent.md with the write tool — always use agent_create.";
        return ToolDefintion.define(TOOL_ID, desc, """
                {
                  "type": "object",
                  "properties": {
                    "agentId": {"type": "string", "description": "Agent directory name. Lowercase letters/digits/hyphens, 1–32 chars, first char not hyphen. Must not be a reserved name (build/plan/ask/explore/general/summary/compaction/title) or an existing agent."},
                    "displayName": {"type": "string", "description": "UI display name."},
                    "description": {"type": "string", "description": "One-line description."},
                    "mode": {"type": "string", "description": "primary (default, shown in session agent picker) | coordinator (group host). Do not use subagent for dgspace/agents — backend normalizes subagent to primary.", "default": "primary"},
                    "prompt": {"type": "string", "description": "System prompt defining the agent's role and hard constraints."},
                    "model": {"type": "string", "description": "Optional model id, e.g. wxp-dashscope/glm-5.1."},
                    "steps": {"type": "integer", "description": "Optional max reasoning steps."},
                    "hidden": {"type": "boolean", "description": "Optional, hide from UI. Default false."},
                    "toolsAllow": {"type": "array", "items": {"type": "string"}, "description": "Allowed tool ids. Default [\"*\"]."},
                    "toolsDeny": {"type": "array", "items": {"type": "string"}, "description": "Denied tool ids. Default []."},
                    "skillsAllow": {"type": "array", "items": {"type": "string"}, "description": "Default [\"*\"]."},
                    "skillsDeny": {"type": "array", "items": {"type": "string"}},
                    "mcpAllow": {"type": "array", "items": {"type": "string"}, "description": "Default [\"*\"]."},
                    "mcpDeny": {"type": "array", "items": {"type": "string"}},
                    "a2uiAllow": {"type": "array", "items": {"type": "string"}, "description": "Default [\"*\"]."},
                    "a2uiDeny": {"type": "array", "items": {"type": "string"}}
                  },
                  "required": ["agentId", "displayName", "description", "mode", "prompt"]
                }
                """);
    }

    @Tool(name = "agent_create", description = "Create a new digital-space agent. Only the built-in build agent may call this.")
    public Map<String, Object> execute(
            @ToolParam(description = "Agent directory name (lowercase/digits/hyphens, 1–32)") String agentId,
            @ToolParam(description = "UI display name") String displayName,
            @ToolParam(description = "One-line description") String description,
            @ToolParam(description = "primary (default) or coordinator; subagent is normalized to primary") String mode,
            @ToolParam(description = "System prompt defining role and constraints") String prompt,
            @ToolParam(description = "Optional model id", required = false) String model,
            @ToolParam(description = "Optional max reasoning steps", required = false) Integer steps,
            @ToolParam(description = "Optional, hide from UI", required = false) Boolean hidden,
            @ToolParam(description = "Allowed tool ids, default [*]", required = false) List<String> toolsAllow,
            @ToolParam(description = "Denied tool ids, default []", required = false) List<String> toolsDeny,
            @ToolParam(description = "Allowed skills, default [*]", required = false) List<String> skillsAllow,
            @ToolParam(description = "Denied skills, default []", required = false) List<String> skillsDeny,
            @ToolParam(description = "Allowed mcp, default [*]", required = false) List<String> mcpAllow,
            @ToolParam(description = "Denied mcp, default []", required = false) List<String> mcpDeny,
            @ToolParam(description = "Allowed a2ui, default [*]", required = false) List<String> a2uiAllow,
            @ToolParam(description = "Denied a2ui, default []", required = false) List<String> a2uiDeny) {
        log.info("=== Tool call: agent_create === agentId={}", agentId);

        Map<String, Object> denied = checkCallerIsBuild();
        if (denied != null) {
            return denied;
        }
        if (AgentCreateService.INSTANCE == null) {
            return Map.of("error", "AgentCreateService not available");
        }

        AgentCreateService.AgentCreateRequest req = new AgentCreateService.AgentCreateRequest();
        req.agentId = agentId;
        req.displayName = displayName;
        req.description = description;
        req.mode = mode;
        req.prompt = prompt;
        req.model = model;
        req.steps = steps;
        req.hidden = hidden;
        req.toolsAllow = toolsAllow;
        req.toolsDeny = toolsDeny;
        req.skillsAllow = skillsAllow;
        req.skillsDeny = skillsDeny;
        req.mcpAllow = mcpAllow;
        req.mcpDeny = mcpDeny;
        req.a2uiAllow = a2uiAllow;
        req.a2uiDeny = a2uiDeny;

        AgentCreateService.CreateResult result = AgentCreateService.INSTANCE.create(req);
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("success", result.success);
        out.put("message", result.message);
        if (result.agentId != null) {
            out.put("agentId", result.agentId);
        }
        if (result.path != null) {
            out.put("path", result.path);
        }
        return out;
    }

    /** 校验调用方是 build 且 fullAccess；非 build 返回拒绝 Map，通过返回 null。 */
    static Map<String, Object> checkCallerIsBuild() {
        String caller = ContextHolder.getAgentName();
        AgentInfo info = (caller != null && !caller.isBlank()) ? AgentRegistry.get(caller.trim()) : null;
        if (info == null || !info.isFullAccess() || !"build".equals(info.getName())) {
            return Map.of(
                    "success", false,
                    "error", "agent_create 仅 BuildAgent 可用（当前调用方: " + caller + "）"
            );
        }
        return null;
    }
}
