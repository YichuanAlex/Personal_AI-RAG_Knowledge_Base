package com.winning.ihs.agentrt.tools.agent;

import com.winning.ihs.agentrt.asset.space.AvatarCreateService;
import com.winning.ihs.agentrt.tools.base.AbstractAgentTool;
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
 * avatar_create 工具 — 创建新的数字分身。仅 BuildAgent 可用。
 *
 * <p>实际写入由 {@link AvatarCreateService} 完成（校验 + 原子写 avatar agent.md + 骨架目录 + 热加载）。
 */
public class AvatarCreateTool extends OtherTool {
    private static final Logger log = LoggerFactory.getLogger(AvatarCreateTool.class);
    public static volatile AvatarCreateTool INSTANCE;
    public static final String TOOL_ID = "avatar_create";

    public AvatarCreateTool() {
        INSTANCE = this;
    }

    @Override
    public ToolInfo info() {
        return define();
    }

    public static ToolInfo define() {
        String desc = "Create a new digital avatar (doppel) under dgspace/doppel/{userCode}/{avatarId}/. "
                + "Generates .agent/agent.md (with instance_id and avatar metadata) and skeleton resource dirs, "
                + "then hot-reloads the owning user's avatar assets. "
                + "Only the built-in build agent may call this tool. "
                + "Do NOT manually write avatar agent.md with the write tool — always use avatar_create.";
        return ToolDefintion.define(TOOL_ID, desc, """
                {
                  "type": "object",
                  "properties": {
                    "userId": {"type": "string", "description": "Owning user id. Resolved to userCode to locate doppel/{userCode}/."},
                    "avatarId": {"type": "string", "description": "Avatar directory name. Lowercase letters/digits/hyphens, 1–32 chars, first char not hyphen. Must not duplicate an existing avatar of the same user."},
                    "displayName": {"type": "string", "description": "UI display name / persona name."},
                    "description": {"type": "string", "description": "One-line description."},
                    "mode": {"type": "string", "description": "primary | subagent. Default primary.", "default": "primary"},
                    "prompt": {"type": "string", "description": "System prompt defining the avatar's persona and duties."},
                    "model": {"type": "string", "description": "Optional model id."},
                    "steps": {"type": "integer", "description": "Optional max reasoning steps."},
                    "hidden": {"type": "boolean", "description": "Optional, hide from UI. Default false."},
                    "toolsAllow": {"type": "array", "items": {"type": "string"}, "description": "Default [\"*\"]."},
                    "toolsDeny": {"type": "array", "items": {"type": "string"}},
                    "skillsAllow": {"type": "array", "items": {"type": "string"}, "description": "Default [\"*\"]."},
                    "skillsDeny": {"type": "array", "items": {"type": "string"}},
                    "mcpAllow": {"type": "array", "items": {"type": "string"}, "description": "Default [\"*\"]."},
                    "mcpDeny": {"type": "array", "items": {"type": "string"}},
                    "a2uiAllow": {"type": "array", "items": {"type": "string"}, "description": "Default [\"*\"]."},
                    "a2uiDeny": {"type": "array", "items": {"type": "string"}}
                  },
                  "required": ["userId", "avatarId", "displayName", "description", "mode", "prompt"]
                }
                """);
    }

    @Tool(name = "avatar_create", description = "Create a new digital avatar (doppel). Only the built-in build agent may call this.")
    public Map<String, Object> execute(
            @ToolParam(description = "Owning user id") String userId,
            @ToolParam(description = "Avatar directory name (lowercase/digits/hyphens, 1–32)") String avatarId,
            @ToolParam(description = "UI display name / persona name") String displayName,
            @ToolParam(description = "One-line description") String description,
            @ToolParam(description = "primary | subagent") String mode,
            @ToolParam(description = "System prompt defining persona and duties") String prompt,
            @ToolParam(description = "Optional model id", required = false) String model,
            @ToolParam(description = "Optional max reasoning steps", required = false) Integer steps,
            @ToolParam(description = "Optional, hide from UI", required = false) Boolean hidden,
            @ToolParam(description = "Allowed tools, default [*]", required = false) List<String> toolsAllow,
            @ToolParam(description = "Denied tools, default []", required = false) List<String> toolsDeny,
            @ToolParam(description = "Allowed skills, default [*]", required = false) List<String> skillsAllow,
            @ToolParam(description = "Denied skills, default []", required = false) List<String> skillsDeny,
            @ToolParam(description = "Allowed mcp, default [*]", required = false) List<String> mcpAllow,
            @ToolParam(description = "Denied mcp, default []", required = false) List<String> mcpDeny,
            @ToolParam(description = "Allowed a2ui, default [*]", required = false) List<String> a2uiAllow,
            @ToolParam(description = "Denied a2ui, default []", required = false) List<String> a2uiDeny) {
        log.info("=== Tool call: avatar_create === user={} avatarId={}", userId, avatarId);

        Map<String, Object> denied = AgentCreateTool.checkCallerIsBuild();
        if (denied != null) {
            return denied;
        }
        if (AvatarCreateService.INSTANCE == null) {
            return Map.of("error", "AvatarCreateService not available");
        }

        AvatarCreateService.AvatarCreateRequest req = new AvatarCreateService.AvatarCreateRequest();
        req.userId = userId;
        req.avatarId = avatarId;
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

        AvatarCreateService.CreateResult result = AvatarCreateService.INSTANCE.create(req);
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("success", result.success);
        out.put("message", result.message);
        if (result.avatarId != null) {
            out.put("avatarId", result.avatarId);
        }
        if (result.path != null) {
            out.put("path", result.path);
        }
        return out;
    }
}
