package com.winning.ihs.agentrt.core.skillsnew;

import com.winning.ihs.agentrt.core.config.AgentRTProp;
import com.winning.ihs.agentrt.tools.base.ToolDefintion;
import com.winning.ihs.agentrt.tools.base.ToolInfo;

import java.util.*;
import java.util.stream.Collectors;

/**
 * 技能搜索工具 — LLM 通过此工具搜索可用技能，返回 top-K 匹配结果（不含完整 SKILL.md 正文）。
 *
 * 评分算法：
 * - name 包含 query → 权重 3.0
 * - tags 包含 query → 权重 2.5
 * - description 包含 query → 权重 1.5
 * - priority 加权 → priority/100 * 0.5
 * - category 精确匹配 → bonus 1.0
 * - tags 精确包含 → bonus 1.0 per match
 */
public class SkillSearchTool {

    public static final String TOOL_ID = "skill_search";

    // 评分权重
    private static final double W_NAME = 3.0;
    private static final double W_TAGS = 2.5;
    private static final double W_DESC = 1.5;
    private static final double W_PRIORITY = 0.5;
    private static final double BONUS_CATEGORY = 1.0;
    private static final double BONUS_TAG = 1.0;

    /**
     * 搜索技能 — 返回匹配的技能列表 + 评分。
     *
     * @param skills    全量技能列表
     * @param query     搜索关键词
     * @param category  分类过滤（可选，null 不过滤）
     * @param tags      标签过滤（可选，null 不过滤，多标签 OR 逻辑）
     * @param topK      返回数量上限
     * @return 搜索结果列表（按评分降序）+ 评分映射
     */
    public SearchResult execute(List<SkillInfoV2> skills, String query, String category,
                                List<String> tags, int topK) {
        if (skills == null || skills.isEmpty()) {
            return new SearchResult(Collections.emptyList(), Collections.emptyMap());
        }

        String q = query != null ? query.toLowerCase() : "";
        List<String> tagFilters = tags != null ? tags.stream()
                .map(String::toLowerCase).collect(Collectors.toList()) : Collections.emptyList();

        Map<String, Double> scores = new HashMap<>();
        List<SkillInfoV2> matched = new ArrayList<>();

        for (SkillInfoV2 skill : skills) {
            // 硬性过滤：category 不匹配时排除
            if (category != null) {
                String cat = skill.getMetadata().getCategory();
                if (cat == null || !cat.equalsIgnoreCase(category)) continue;
            }
            // 硬性过滤：tags 无交集时排除
            if (!tagFilters.isEmpty()) {
                boolean hasIntersection = skill.getMetadata().getTags().stream()
                        .anyMatch(t -> tagFilters.stream().anyMatch(f -> t.equalsIgnoreCase(f)));
                if (!hasIntersection) continue;
            }

            double score = computeScore(skill, q, category, tagFilters);
            if (score > 0) {
                scores.put(skill.getName(), score);
                matched.add(skill);
            }
        }

        // 按评分降序排序
        matched.sort((a, b) -> {
            double sa = scores.getOrDefault(a.getName(), 0.0);
            double sb = scores.getOrDefault(b.getName(), 0.0);
            return Double.compare(sb, sa);
        });

        // topK 截断
        if (topK > 0 && matched.size() > topK) {
            matched = matched.subList(0, topK);
        }

        return new SearchResult(matched, scores);
    }

    private double computeScore(SkillInfoV2 skill, String query, String categoryFilter,
                                List<String> tagFilters) {
        double score = 0.0;
        SkillMetadata meta = skill.getMetadata();

        // 关键词匹配评分
        if (!query.isEmpty()) {
            String nameLower = skill.getName().toLowerCase();
            String descLower = skill.getDescription() != null ? skill.getDescription().toLowerCase() : "";
            List<String> tagLower = meta.getTags().stream()
                    .map(String::toLowerCase).collect(Collectors.toList());

            if (nameLower.contains(query)) score += W_NAME;
            if (tagLower.stream().anyMatch(t -> t.contains(query))) score += W_TAGS;
            if (descLower.contains(query)) score += W_DESC;
        }

        // priority 加权
        score += (meta.getPriority() / 100.0) * W_PRIORITY;

        // category 精确匹配 bonus
        if (categoryFilter != null && meta.getCategory() != null
                && meta.getCategory().equalsIgnoreCase(categoryFilter)) {
            score += BONUS_CATEGORY;
        }

        // tags 精确包含 bonus
        if (!tagFilters.isEmpty() && !meta.getTags().isEmpty()) {
            for (String tf : tagFilters) {
                if (meta.getTags().stream().anyMatch(t -> t.equalsIgnoreCase(tf))) {
                    score += BONUS_TAG;
                }
            }
        }

        return score;
    }

    /**
     * 工具定义 — JSON Schema 参数 + 动态描述（含可用技能列表）。
     */
    public static ToolInfo define() {
        StringBuilder desc = new StringBuilder();
        desc.append("Search available skills by keyword, category, or tags. ");
        desc.append("Returns top matching skills with metadata (name, description, category, tags, trigger) without loading the full skill body. ");
        desc.append("Use this tool to discover relevant skills before loading them with the skill tool.");

        return ToolDefintion.define(TOOL_ID, desc.toString(),
                """
                {
                  "type": "object",
                  "properties": {
                    "query": {
                      "type": "string",
                      "description": "Search keyword to match against skill name, description, or tags"
                    },
                    "category": {
                      "type": "string",
                      "description": "Filter by category (e.g., clinical, general)"
                    },
                    "tags": {
                      "type": "array",
                      "items": { "type": "string" },
                      "description": "Filter by tags (OR logic, matches any tag)"
                    },
                    "top_k": {
                      "type": "integer",
                      "description": "Maximum number of results to return (default 5)",
                      "default": 5
                    }
                  },
                  "required": ["query"]
                }
                """,
                PROMPT_EN, PROMPT_ZH);
    }

    private static final String PROMPT_EN =
            "Search available skills by keyword, category, or tags. "
            + "Returns matching skills with metadata summary (name, description, category, tags, trigger) without loading the full skill body. "
            + "Use this tool to discover which skills are relevant before loading them with the 'skill' tool.\n\n"
            + "Tips:\n"
            + "- Use 'query' for broad keyword search across skill names, descriptions, and tags.\n"
            + "- Use 'category' to narrow results to a specific domain.\n"
            + "- Use 'tags' to filter by specific labels.\n"
            + "- Start with a broad query, then refine with category/tags if needed.";

    private static final String PROMPT_ZH =
            "通过关键词、分类或标签搜索可用技能。"
            + "返回匹配技能的元数据摘要（名称、描述、分类、标签、触发词），不含完整技能正文。"
            + "使用此工具发现相关技能，再用 'skill' 工具加载完整内容。\n\n"
            + "提示：\n"
            + "- 用 query 进行关键词搜索，匹配技能名称、描述和标签。\n"
            + "- 用 category 按特定领域过滤。\n"
            + "- 用 tags 按特定标签过滤。\n"
            + "- 先用宽泛关键词搜索，再通过分类/标签缩小范围。";

    /**
     * 根据语言配置返回提示词。
     */
    public static String prompt() {
        return "zh".equals(AgentRTProp.INSTANCE.getLanguage()) ? PROMPT_ZH : PROMPT_EN;
    }

    /**
     * 搜索结果 — 匹配的技能列表 + 评分映射。
     */
    public static class SearchResult {
        private final List<SkillInfoV2> skills;
        private final Map<String, Double> scores;

        public SearchResult(List<SkillInfoV2> skills, Map<String, Double> scores) {
            this.skills = skills;
            this.scores = scores;
        }

        public List<SkillInfoV2> getSkills() { return skills; }
        public Map<String, Double> getScores() { return scores; }

        /** 格式化为 XML 搜索结果 */
        public String toXml() {
            return SkillFmtV2.fmtSearchResult(skills, scores);
        }
    }
}