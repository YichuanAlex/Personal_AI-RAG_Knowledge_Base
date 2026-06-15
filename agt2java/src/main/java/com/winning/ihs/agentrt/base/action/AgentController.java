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
import com.winning.ihs.agentrt.base.service.AgentService;
import com.winning.ihs.agentrt.core.agt2ui.A2uiResourceIndex;
import com.winning.ihs.agentrt.core.agt2ui.A2uiResourceService;
import com.winning.ihs.agentrt.core.agents.AgentInfo;
import com.winning.ihs.agentrt.core.skills.SkillFmt;
import com.winning.ihs.agentrt.core.skills.SkillInfo;
import com.winning.ihs.agentrt.core.skills.SkillService;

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
    public Result<List<Map<String, Object>>> listAgents() {
        // 获取所有可用 Agent 列表
        var agents = AgentService.INSTANCE.listAgents();
        // 将每个 Agent 转换为前端友好的 Map 结构
        List<Map<String, Object>> result = agents.stream()
                .map(a -> {
                    Map<String, Object> info = new LinkedHashMap<>();
                    info.put("name", a.getName());
                    info.put("display_name", a.getDisplayName());
                    info.put("description", a.getDescription());
                    info.put("default", a.isDefault());
                    info.put("mode", a.getMode());
                    info.put("hidden", a.getHidden());
                    info.put("native", a.getNative());
                    info.put("model", a.getModel() != null ? Map.of(
                            "providerID", a.getModel().getProviderID() != null ? a.getModel().getProviderID() : "",
                            "modelID", a.getModel().getModelID() != null ? a.getModel().getModelID() : ""
                    ) : null);
                    info.put("prompt", a.getPrompt());
                    info.put("steps", a.getSteps());
                    info.put("options", a.getOptions());
                    if (a.getOptions() != null && a.getOptions().get("__avatar") != null) {
                        info.put("__avatar", a.getOptions().get("__avatar"));
                    }
                    info.put("variant", a.getVariant());
                    info.put("temperature", a.getTemperature());
                    info.put("topP", a.getTopP());
                    info.put("color", a.getColor());
                    info.put("tools", PolicyJsonSerializer.policyToMap(a.getTools()));
                    info.put("skills", PolicyJsonSerializer.policyToMap(a.getSkills()));
                    info.put("a2ui", PolicyJsonSerializer.policyToMap(a.getA2ui()));
                    info.put("mcp", PolicyJsonSerializer.mcpPolicyToMap(a.getMcp()));
                    info.put("permission", PolicyJsonSerializer.permissionToList(a));
                    return info;
                })
                .toList();
        return Result.success(result);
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
        AgentInfo agentInfo = null;
        if (agent != null && !agent.isBlank()) {
            agentInfo = AgentService.INSTANCE.getAgent(agent);
            if (agentInfo == null) {
                return Result.error(400, "Agent '" + agent + "' not found");
            }
        }
        List<SkillInfo> skills = agentInfo != null
                ? SkillService.INSTANCE.listSkillsForAgent(agentInfo)
                : SkillService.INSTANCE.listSkills();
        if (agentInfo != null) {
            skills = SkillFmt.filterForAgent(skills, agentInfo);
        }
        List<Map<String, Object>> result = skills.stream()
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

        if (agent != null && !agent.isBlank()) {
            AgentInfo agentInfo = AgentService.INSTANCE.getAgent(agent);
            if (agentInfo == null) {
                return Result.error(400, "Agent '" + agent + "' not found");
            }
        }

        A2uiResourceIndex.Index index = A2uiResourceService.filteredIndex(resolvedBundleId);
        if (agent != null && !agent.isBlank()) {
            AgentInfo agentInfo = AgentService.INSTANCE.getAgent(agent);
            index = A2uiResourceService.filterIndexByAgent(index, agentInfo);
        }

        Map<String, Object> result = useSummary
                ? A2uiResourceService.toSummary(index)
                : A2uiResourceService.toDetail(index);
        result = A2uiResourceService.withFilterMeta(result, resolvedBundleId);
        result.put("agent", agent);
        return Result.success(result);
    }
}