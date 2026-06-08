package com.winning.ihs.agentrt.core.skills;

import com.winning.ihs.agentrt.core.config.AgentRTProp;
import com.winning.ihs.agentrt.tools.base.ToolDefintion;
import com.winning.ihs.agentrt.tools.base.ToolInfo;

import java.util.*;
import java.util.stream.Collectors;

/**
    * 技能搜索工具 — LLM 通过此工具按关键词/分类/标签搜索可用技能，返回 top-K 匹配结果
    * <p>
    * 搜索结果不含完整 SKILL.md 正文（仅元数据摘要），LLM 可据此决定是否通过 SkillTool 加载完整内容
    * <p>
    * <b>评分算法（6 项加权求和）：</b>
    * <ol>
    * <li>name 包含 query → 权重 {@value #W_NAME}（最高权重，名称匹配最相关）</li>
    * <li>tags 包含 query → 权重 {@value #W_TAGS}（标签匹配次之）</li>
    * <li>description 包含 query → 权重 {@value #W_DESC}（描述匹配最低）</li>
    * <li>priority 加权 → priority/100 * {@value #W_PRIORITY}（高优先级技能获得额外加分）</li>
    * <li>category 精确匹配 → bonus {@value #BONUS_CATEGORY}（分类过滤命中加分）</li>
    * <li>tags 精确包含 → bonus {@value #BONUS_TAG} per match（每个命中标签额外加分）</li>
    * </ol>
    * <p>
    * 硬性过滤（在评分之前执行）：
    * <ul>
    * <li>category 不为 null 时，技能 category 必须精确匹配（忽略大小写）</li>
    * <li>tags 不为空时，技能 tags 必须与过滤 tags 有交集（OR 逻辑，忽略大小写）</li>
    * </ul>
    * <p>
    * 工具定义通过 {@link #define()} 生成 JSON Schema，供 LLM 工具调用层注册
 */
public class SkillSearchUtil {

    /** 工具唯一标识 — 注册到 LLM 工具调用层的 tool name */
    public static final String TOOL_ID = "skill_search";

    // --- 评分权重常量
    /** name 包含 query 时的权重 — 最高权重，名称匹配是最强相关信号 */
    private static final double W_NAME = 3.0;
    /** tags 中任一标签包含 query 时的权重 */
    private static final double W_TAGS = 2.5;
    /** description 包含 query 时的权重 — 最低权重，描述匹配是弱相关信号 */
    private static final double W_DESC = 1.5;
    /** priority 加权系数 — priority/100 * W_PRIORITY，priority=100 时贡献 0.5 分 */
    private static final double W_PRIORITY = 0.5;
    /** category 精确匹配时的额外加分 */
    private static final double BONUS_CATEGORY = 1.0;
    /** 每个 tag 精确匹配时的额外加分（可叠加） */
    private static final double BONUS_TAG = 1.0;

    /**
        * 搜索技能 — 执行硬性过滤 → 评分计算 → 排序 → topK 截断的完整搜索管道
        * <p>
        * 执行流程：
        * <ol>
        * <li>硬性过滤：category 精确匹配（忽略大小写）+ tags 交集过滤（OR 逻辑）</li>
        * <li>评分计算：对通过过滤的技能调用 {@link #computeScore} 计算综合得分</li>
        * <li>过滤零分：score <= 0 的技能不纳入结果</li>
        * <li>排序：按评分降序排列</li>
        * <li>截断：取前 topK 个结果（topK <= 0 时不截断）</li>
        * </ol>
        * @param skills   全量技能列表（通常由 SkillService.listSkills() 提供）
        * @param query    搜索关键词（null 或空串时仅做 priority/category/tags 评分）
        * @param category 分类过滤（null 不过滤；非 null 时精确匹配，忽略大小写）
        * @param tags     标签过滤（null 或空列表不过滤；多标签 OR 逻辑，忽略大小写）
        * @param topK     返回数量上限（<= 0 时不截断）
        * @return 搜索结果（匹配技能列表 + 评分映射），技能列表按评分降序排列
     */
    public SearchResult execute(List<SkillInfo> skills, String query, String category,
                                List<String> tags, int topK) {
        // 空列表快速返回
        if (skills == null || skills.isEmpty()) {
            return new SearchResult(Collections.emptyList(), Collections.emptyMap());
        }

        // 预处理：统一转小写，避免重复转换
        String q = query != null ? query.toLowerCase() : "";
        List<String> tagFilters = tags != null ? tags.stream()
                .map(String::toLowerCase).collect(Collectors.toList()) : Collections.emptyList();

        Map<String, Double> scores = new HashMap<>();
        List<SkillInfo> matched = new ArrayList<>();

        for (SkillInfo skill : skills) {
            // === 硬性过滤 1：category 精确匹配（忽略大小写） ===
            if (category != null) {
                String cat = skill.getMetadata().getCategory();
                if (cat == null || !cat.equalsIgnoreCase(category)) continue;
            }
            // === 硬性过滤 2：tags 交集检查（OR 逻辑） ===
            if (!tagFilters.isEmpty()) {
                boolean hasIntersection = skill.getMetadata().getTags().stream()
                        .anyMatch(t -> tagFilters.stream().anyMatch(f -> t.equalsIgnoreCase(f)));
                if (!hasIntersection) continue;
            }

            // === 评分计算 ===
            double score = computeScore(skill, q, category, tagFilters);
            if (score > 0) {
                scores.put(skill.getName(), score);
                matched.add(skill);
            }
        }

        // === 排序：按评分降序 ===
        matched.sort((a, b) -> {
            double sa = scores.getOrDefault(a.getName(), 0.0);
            double sb = scores.getOrDefault(b.getName(), 0.0);
            return Double.compare(sb, sa);
        });

        // === topK 截断 ===
        if (topK > 0 && matched.size() > topK) {
            matched = matched.subList(0, topK);
        }

        return new SearchResult(matched, scores);
    }

    /**
        * 计算单个技能的综合评分 — 6 项加权求和
        * <p>
        * 评分组成：
        * <ol>
        * <li>关键词匹配（query 非空时）：name 包含 +{@value #W_NAME}，tags 包含 +{@value #W_TAGS}，desc 包含 +{@value #W_DESC}</li>
        * <li>priority 加权：priority/100 * {@value #W_PRIORITY}（始终计算，与 query 无关）</li>
        * <li>category 精确匹配 bonus：+{@value #BONUS_CATEGORY}（categoryFilter 非 null 且匹配时）</li>
        * <li>tags 精确包含 bonus：每个命中标签 +{@value #BONUS_TAG}（可叠加）</li>
        * </ol>
        * <p>
        * 所有字符串匹配均忽略大小写（调用方已预处理为小写）
        * @param skill         待评分的技能
        * @param query         搜索关键词（已转小写），空串时跳过关键词匹配
        * @param categoryFilter 分类过滤词（原始大小写），null 时不计算 category bonus
        * @param tagFilters    标签过滤词列表（已转小写），空列表时不计算 tag bonus
        * @return 综合评分（>= 0），0 表示完全不匹配
     */
    private double computeScore(SkillInfo skill, String query, String categoryFilter,
                                List<String> tagFilters) {
        double score = 0.0;
        SkillMetadata meta = skill.getMetadata();

        // === 评分项 1~3：关键词匹配（query 非空时） ===
        if (!query.isEmpty()) {
            // 统一转小写进行比较
            String nameLower = skill.getName().toLowerCase();
            String descLower = skill.getDescription() != null ? skill.getDescription().toLowerCase() : "";
            List<String> tagLower = meta.getTags().stream()
                    .map(String::toLowerCase).collect(Collectors.toList());

            if (nameLower.contains(query)) score += W_NAME;          // 名称匹配 +3.0
            if (tagLower.stream().anyMatch(t -> t.contains(query))) score += W_TAGS;  // 标签匹配 +2.5
            if (descLower.contains(query)) score += W_DESC;          // 描述匹配 +1.5
        }

        // === 评分项 4：priority 加权（始终计算） ===
        // priority 范围 1~100，除以 100 归一化后乘以权重系数
        score += (meta.getPriority() / 100.0) * W_PRIORITY;

        // === 评分项 5：category 精确匹配 bonus ===
        if (categoryFilter != null && meta.getCategory() != null
                && meta.getCategory().equalsIgnoreCase(categoryFilter)) {
            score += BONUS_CATEGORY;
        }

        // === 评分项 6：tags 精确包含 bonus（每个命中标签叠加） ===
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
        * 工具定义 — 生成 JSON Schema 参数定义 + 动态描述，供 LLM 工具调用层注册
        * <p>
        * JSON Schema 参数：
        * <ul>
        * <li>{@code query}（必填）— 搜索关键词，匹配 name/description/tags</li>
        * <li>{@code category}（可选）— 按分类过滤</li>
        * <li>{@code tags}（可选）— 按标签过滤（数组，OR 逻辑）</li>
        * <li>{@code top_k}（可选，默认 5）— 返回数量上限</li>
        * </ul>
        * @return ToolInfo 工具定义对象，包含 id/name/description/parameters/prompt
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

    /** 英文提示词 — 指导 LLM 如何有效使用 skill_search 工具 */
    private static final String PROMPT_EN =
            "Search available skills by keyword, category, or tags. "
            + "Returns matching skills with metadata summary (name, description, category, tags, trigger) without loading the full skill body. "
            + "Use this tool to discover which skills are relevant before loading them with the 'skill' tool.\n\n"
            + "Tips:\n"
            + "- Use 'query' for broad keyword search across skill names, descriptions, and tags.\n"
            + "- Use 'category' to narrow results to a specific domain.\n"
            + "- Use 'tags' to filter by specific labels.\n"
            + "- Start with a broad query, then refine with category/tags if needed.";

    /** 中文提示词 — 与 PROMPT_EN 语义等价，语言配置为 "zh" 时使用 */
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
        * 根据语言配置返回对应语言的提示词
        * 读取 {@link AgentRTProp#getLanguage()}，"zh" 返回中文提示，其余返回英文提示
        * @return 提示词文本（注入到 LLM 系统提示的工具说明区块）
     */
    public static String prompt() {
        return "zh".equals(AgentRTProp.INSTANCE.getLanguage()) ? PROMPT_ZH : PROMPT_EN;
    }

    /**
        * 搜索结果承载类 — 封装匹配的技能列表和对应的评分映射
        * <p>
        * skills 列表按评分降序排列（由 {@link #execute} 保证）
        * scores Map 以技能名称为键、评分为值，供 {@link SkillFmt#fmtSearchResult} 格式化输出
     */
    public static class SearchResult {
        /** 匹配的技能列表（已按评分降序排列，已截断 topK） */
        private final List<SkillInfo> skills;
        /** 技能名称 → 评分的映射（包含所有匹配技能的评分，含被 topK 截断的） */
        private final Map<String, Double> scores;

        public SearchResult(List<SkillInfo> skills, Map<String, Double> scores) {
            this.skills = skills;
            this.scores = scores;
        }

        public List<SkillInfo> getSkills() { return skills; }
        public Map<String, Double> getScores() { return scores; }

        /** 格式化为 XML 搜索结果 — 委托 {@link SkillFmt#fmtSearchResult} 生成带评分的 XML */
        public String toXml() {
            return SkillFmt.fmtSearchResult(skills, scores);
        }
    }
}