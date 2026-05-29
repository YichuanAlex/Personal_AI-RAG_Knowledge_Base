package com.winning.ihs.agentrt.base.action;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import com.winning.ihs.agentrt.base.model.Result;
import com.winning.ihs.agentrt.base.service.AgentService;
import com.winning.ihs.agentrt.core.agt2ui.A2ui;
import com.winning.ihs.agentrt.core.agt2ui.A2uiSchema;
import com.winning.ihs.agentrt.core.agents.AgentInfo;
import com.winning.ihs.agentrt.core.config.AgentRTProp;
import com.winning.ihs.agentrt.core.config.BundleConfig;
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
     * GET /skill — 获取所有可用 Skill 列表
     * 对齐 TS: Skill.all() → Skill.Info[]
     */
    @GetMapping("/skill")
    public Result<List<Map<String, Object>>> listSkills() {
        // 获取所有可用 Skill 列表
        var skills = SkillService.INSTANCE.listSkills();
        // 将每个 Skill 转换为前端友好的 Map 结构
        List<Map<String, Object>> result = skills.stream()
                .map(s -> {
                    Map<String, Object> info = new LinkedHashMap<>();
                    info.put("name", s.getName());
                    info.put("bundleId", s.getBundleId());
                    info.put("description", s.getDescription());
                    return info;
                })
                .toList();
        return Result.success(result);
    }

    /**
     * GET /a2ui — 获取 A2UI 资源索引
     * 对齐 TS: A2uiResource.filteredIndex(bundleId) + filterIndexByAgent + toSummary/withFilterMeta
     */
    @GetMapping("/a2ui")
    public Result<Map<String, Object>> getA2ui(@RequestParam(required = false) String summary,
                                                 @RequestParam(required = false) String bundle,
                                                 @RequestParam(required = false) String agent) {
        // 判断是否使用摘要模式
        boolean useSummary = summary != null && ("1".equals(summary) || "true".equals(summary));

        // 解析目标 Agent 名称
        String scanAgent = agent != null ? agent : AgentRTProp.INSTANCE.getDefaultAgent();
        List<A2uiSchema.A2uiResource> resources = A2ui.INSTANCE.scanResources(scanAgent);

        // 验证指定的 Agent 是否存在
        if (agent != null) {
            AgentInfo agentInfo = AgentService.INSTANCE.getAgent(agent);
            if (agentInfo == null) {
                return Result.error(400, "Agent '" + agent + "' not found");
            }
        }

        // 构建 A2UI 资源索引结果（摘要模式或详情模式）
        Map<String, Object> result = new LinkedHashMap<>();
        if (useSummary) {
            result.put("rootsCount", 0);
            result.put("schemasCount", resources.stream().filter(r -> "schema".equals(r.getType())).count());
            result.put("templatesCount", resources.stream().filter(r -> "template".equals(r.getType())).count());
            result.put("examplesCount", resources.stream().filter(r -> "example".equals(r.getType())).count());
            result.put("invalidJsonFilesCount", 0);
        } else {
            result.put("roots", resources.stream().map(A2uiSchema.A2uiResource::getPath).toList());
            result.put("schemas", resources.stream().filter(r -> "schema".equals(r.getType())).map(A2uiSchema.A2uiResource::getPath).toList());
            result.put("templates", resources.stream().filter(r -> "template".equals(r.getType())).map(A2uiSchema.A2uiResource::getPath).toList());
            result.put("examples", resources.stream().filter(r -> "example".equals(r.getType())).map(A2uiSchema.A2uiResource::getPath).toList());
            result.put("invalidJsonFiles", List.of());
        }

        result.put("bundleId", bundle);
        result.put("agent", agent);
        result.put("matchedBundles", bundle != null ? 1 : AgentRTProp.INSTANCE.getBundles().size());

        // 构建每个 Bundle 的资源统计信息
        List<Map<String, Object>> bundles = new ArrayList<>();
        for (BundleConfig bc : AgentRTProp.INSTANCE.getBundles()) {
            // 跳过已禁用的 Bundle 和不匹配的 Bundle
            if (!bc.isEnabled()) continue;
            if (bundle != null && !bundle.equals(bc.getId())) continue;
            Map<String, Object> b = new LinkedHashMap<>();
            b.put("id", bc.getId());
            b.put("root", bc.getPath());
            if (useSummary) {
                b.put("schemasCount", 0);
                b.put("templatesCount", 0);
                b.put("examplesCount", 0);
                b.put("invalidJsonFilesCount", 0);
            } else {
                b.put("schemas", List.of());
                b.put("templates", List.of());
                b.put("examples", List.of());
                b.put("invalidJsonFiles", List.of());
            }
            bundles.add(b);
        }
        result.put("bundles", bundles);

        return Result.success(result);
    }
}