package com.winning.ihs.agentrt.tools.agent;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import com.winning.ihs.agentrt.base.server.RequestCtx;
import com.winning.ihs.agentrt.asset.agent.Agent;
import com.winning.ihs.agentrt.asset.agent.AgentInfo;
import com.winning.ihs.agentrt.asset.group.EffectiveAgentResolver;
import com.winning.ihs.agentrt.core.skills.SkillService;
import com.winning.ihs.agentrt.core.skills.SkillInfo;
import com.winning.ihs.agentrt.core.skills.SkillSearchUtil;
import com.winning.ihs.agentrt.core.skills.SkillFmt;
import org.springframework.ai.tool.annotation.Tool;
import org.springframework.ai.tool.annotation.ToolParam;
import com.winning.ihs.agentrt.tools.base.ContextHolder;

import java.util.*;
import java.util.stream.Collectors;

/**
 * SkillSearch 工具回调 — LLM 通过此工具搜索可用技能。
 * 包装 SkillSearchTool 搜索逻辑，从 SkillService 获取技能列表后执行搜索。
 */
public class SkillSearchTool {

    private static final Logger log = LoggerFactory.getLogger(SkillSearchTool.class);

    public static final String TOOL_ID = "skill_search";

    @Tool(name = "skill_search", description = "Search available skills by keyword, category, or tags. Returns matching skills with metadata summary without loading the full skill body. Use this tool to discover relevant skills before loading them with the 'skill' tool.")
    public Map<String, Object> execute(
            @ToolParam(description = "Search keyword to match against skill name, description, or tags") String query,
            @ToolParam(description = "Filter by category (e.g., clinical, general). Empty means no filter.") String category,
            @ToolParam(description = "Filter by tags, comma-separated (e.g., clinical,mdt). Empty means no filter.") String tags,
            @ToolParam(description = "Maximum number of results to return. Default 5.") String top_k) {
        log.info("=== Tool call: skill_search === query={}, category={}, tags={}, top_k={}", query, category, tags, top_k);

        if (query == null || query.isBlank()) {
            return Map.of("error", "query is required", "output", "Error: search keyword is required.");
        }

        if (SkillService.INSTANCE == null) {
            return Map.of("error", "Skill service not available",
                    "output", "No skills loaded — SkillService not initialized.");
        }

        // 获取技能列表（SkillService 已直接缓存 SkillInfo）
        List<SkillInfo> skills = SkillService.INSTANCE.listSkills();

        String agentName = ContextHolder.getAgentName();
        Agent runtime = EffectiveAgentResolver.resolveRuntime(agentName);
        AgentInfo agent = runtime != null ? runtime.info() : null;
        skills = SkillFmt.filterForAgent(skills, agent);

        // 解析 tags 参数（逗号分隔）
        List<String> tagList = null;
        if (tags != null && !tags.isBlank()) {
            tagList = Arrays.stream(tags.split(","))
                    .map(String::trim)
                    .filter(s -> !s.isEmpty())
                    .collect(Collectors.toList());
        }

        // 解析 top_k
        int topK = 5;
        if (top_k != null && !top_k.isBlank()) {
            try { topK = Integer.parseInt(top_k.trim()); } catch (NumberFormatException e) { topK = 5; }
        }
        if (topK <= 0) topK = 5;

        // 解析 category（空字符串视为无过滤）
        String categoryFilter = (category != null && !category.isBlank()) ? category.trim() : null;

        // 执行搜索
        SkillSearchUtil searchTool = new SkillSearchUtil();
        SkillSearchUtil.SearchResult result = searchTool.execute(skills, query, categoryFilter, tagList, topK);

        return Map.of(
                "title", "Skill search results for: " + query,
                "output", result.toXml(),
                "metadata", Map.of("query", query, "match_count", result.getSkills().size())
        );
    }

    /** 提示词 — 供 CallbackInvoke 包装使用，根据语言配置返回中英双语 */
    public static String prompt() {
        return SkillSearchUtil.prompt();
    }
}