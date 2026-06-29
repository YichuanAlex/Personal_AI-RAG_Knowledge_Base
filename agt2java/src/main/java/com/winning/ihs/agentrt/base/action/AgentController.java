package com.winning.ihs.agentrt.base.action;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import com.winning.ihs.agentrt.base.model.Result;
import com.winning.ihs.agentrt.base.server.RequestCtx;
import com.winning.ihs.agentrt.asset.agent.AgentService;
import com.winning.ihs.agentrt.asset.avatar.AvatarInfo;
import com.winning.ihs.agentrt.asset.avatar.AvatarRegistry;
import com.winning.ihs.agentrt.asset.space.UserCodeResolver;
import com.winning.ihs.agentrt.asset.group.EffectiveAgentResolver;
import com.winning.ihs.agentrt.core.agt2ui.A2uiResourceIndex;
import com.winning.ihs.agentrt.core.agt2ui.A2uiResourceService;
import com.winning.ihs.agentrt.asset.agent.Agent;
import com.winning.ihs.agentrt.asset.agent.AgentInfo;
import com.winning.ihs.agentrt.core.skills.SkillFmt;
import com.winning.ihs.agentrt.core.skills.SkillInfo;
import com.winning.ihs.agentrt.core.skills.SkillService;

import java.util.ArrayList;

/**
 * Agent/Skill/A2UI 路由 — 从 RootController 拆分。
 *
 * 挂载在 /agentrt，提供 Agent 列表、Skill 列表及 A2UI 资源索引。
 */
@RestController
@RequestMapping("/")
public class AgentController {
    /** 服务端统一日志记录器 */
    private static final Logger log = LoggerFactory.getLogger(AgentController.class);

    /**
     * GET /agent — 获取所有可用 Agent 列表
     * 对齐 TS: Agent.list() → Agent.Info[]
     */
    @GetMapping("/agent")
    public Result<List<Map<String, Object>>> listAgents(
            @RequestParam(required = false) String directory) {
        // 主下拉框统一过滤 hidden=true：智能体与分身均按实体 hidden 判定，hidden=true 不进主下拉框；
        // hidden=true 的实体仍可被群组席位引用（席位 hidden 可覆盖实体 hidden，控制圆桌展示）
        List<Map<String, Object>> result = new ArrayList<>(AgentService.INSTANCE.listAgents().stream()
                .filter(runtime -> !Boolean.TRUE.equals(runtime.info().getHidden()))
                .map(runtime -> agentInfoToMap(runtime.info()))
                .toList());

        String userId = RequestCtx.currentUserId();
        if (userId != null && !userId.isBlank()) {
            // AvatarRegistry 按 userCode（doppel/{userCode}/ 目录名）索引，
            // 前端传的 userId 可能是数字 ID，需映射为 userCode。
            // 多级 fallback 确保分身能被查到：
            //   1. UserCodeResolver（数据库映射）→ 2. 原始 userId（可能本身就是 userCode）→ 3. 全量遍历
            String userCode = UserCodeResolver.resolveUserCode(userId);
            List<AvatarInfo> avatars = AvatarRegistry.list(userCode);
            if (avatars.isEmpty()) {
                avatars = AvatarRegistry.list(userId);
            }
            if (avatars.isEmpty()) {
                // 兜底：遍历所有已注册用户，合并全部分身
                for (String uc : AvatarRegistry.snapshotCachedUserIds()) {
                    for (AvatarInfo av : AvatarRegistry.list(uc)) {
                        if (av.getHidden() == null || !av.getHidden()) {
                            result.add(agentInfoToMap(av));
                        }
                    }
                }
            } else {
                for (AvatarInfo av : avatars) {
                    if (av.getHidden() == null || !av.getHidden()) {
                        result.add(agentInfoToMap(av));
                    }
                }
            }
        }
        return Result.success(result);
    }

    /** 将 AgentInfo/AvatarInfo 序列化为前端 AgentOption 结构（含 __avatar 元信息）。 */
    private static Map<String, Object> agentInfoToMap(AgentInfo agent) {
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("name", agent.getName());
        body.put("display_name", agent.getDisplayName());
        body.put("description", agent.getDescription());
        body.put("default", agent.isDefault());
        body.put("mode", agent.getMode());
        body.put("hidden", agent.getHidden());
        body.put("native", agent.getNative());
        body.put("model", agent.getModel() != null ? Map.of(
                "providerID", agent.getModel().getProviderID() != null ? agent.getModel().getProviderID() : "",
                "modelID", agent.getModel().getModelID() != null ? agent.getModel().getModelID() : ""
        ) : null);
        body.put("prompt", agent.getPrompt());
        body.put("steps", agent.getSteps());
        body.put("options", agent.getOptions());
        if (agent.getOptions() != null && agent.getOptions().get("__avatar") != null) {
            body.put("__avatar", agent.getOptions().get("__avatar"));
        }
        body.put("variant", agent.getVariant());
        body.put("temperature", agent.getTemperature());
        body.put("topP", agent.getTopP());
        body.put("color", agent.getColor());
        body.put("tools", PolicyJsonSerializer.policyToMap(agent.getTools()));
        body.put("skills", PolicyJsonSerializer.policyToMap(agent.getSkills()));
        body.put("a2ui", PolicyJsonSerializer.policyToMap(agent.getA2ui()));
        body.put("mcp", PolicyJsonSerializer.mcpPolicyToMap(agent.getMcp()));
        body.put("permission", PolicyJsonSerializer.permissionToList(agent));
        return body;
    }

    /**
     * GET /skill — 获取 Skill 列表；传 agent 时按智能体/分身策略过滤（与 a2ui?agent= 一致）。
     */
    @GetMapping("/skill")
    public Result<List<Map<String, Object>>> listSkills(
            @RequestParam(required = false) String agent,
            @RequestParam(required = false) String sessionId) {
        if (sessionId != null && !sessionId.isBlank()) {
            RequestCtx.setCurrent(sessionId, RequestCtx.currentUserId(), RequestCtx.currentProviderId());
        }
        List<SkillInfo> skills;
        if (agent != null && !agent.isBlank()) {
            AgentInfo effective = EffectiveAgentResolver.resolveEffectiveAgent(sessionId, agent);
            if (effective == null) {
                return Result.error(400, "Agent '" + agent + "' not found");
            }
            skills = SkillService.INSTANCE.listSkillsForAgent(effective);
        } else {
            skills = SkillService.INSTANCE.listSkills();
        }
        List<Map<String, Object>> result = skills.stream()
                .filter(s -> !s.isUiHidden())   // ui_hidden 技能不在前端下拉框/列表显示（系统提示仍注入，AI 可用）
                .map(AgentController::skillToMap)
                .toList();
        return Result.success(result);
    }

    private static Map<String, Object> skillToMap(SkillInfo s) {
        Map<String, Object> info = new LinkedHashMap<>();
        info.put("name", s.getName());
        info.put("bundleId", s.getBundleId());
        info.put("description", s.getDescription());
        if (s.getCategory() != null) {
            info.put("category", s.getCategory());
        }
        if (s.getTrigger() != null) {
            info.put("trigger", s.getTrigger());
        }
        info.put("priority", s.getPriority());
        return info;
    }

    /**
     * GET /a2ui — 获取 A2UI 资源索引
     * 对齐 TS: A2uiResource.filteredIndex(bundleId) + filterIndexByAgent + toSummary/withFilterMeta
     */
    @GetMapping("/a2ui")
    public Result<Map<String, Object>> getA2ui(@RequestParam(required = false) String summary,
                                                 @RequestParam(required = false) String bundle,
                                                 @RequestParam(required = false) String bundleId,
                                                 @RequestParam(required = false) String agent) {
        boolean useSummary = summary != null && ("1".equals(summary) || "true".equals(summary));
        String resolvedBundleId = bundleId != null && !bundleId.isBlank() ? bundleId : bundle;

        A2uiResourceIndex.Index index = A2uiResourceService.filteredIndex(resolvedBundleId);
        if (agent != null && !agent.isBlank()) {
            Agent runtime = EffectiveAgentResolver.resolveRuntime(agent);
            if (runtime == null) {
                return Result.error(400, "Agent '" + agent + "' not found");
            }
            index = A2uiResourceService.filterIndexByAgent(index, runtime.info());
        }

        Map<String, Object> result = useSummary
                ? A2uiResourceService.toSummary(index)
                : A2uiResourceService.toDetail(index);
        result = A2uiResourceService.withFilterMeta(result, resolvedBundleId);
        result.put("agent", agent);
        return Result.success(result);
    }
}