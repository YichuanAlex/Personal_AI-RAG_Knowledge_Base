package com.winning.ihs.agentrt.core.skillsnew;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;

import java.util.Arrays;
import java.util.Collections;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

@DisplayName("SkillSearchTool")
class SkillSearchToolTest {

    private static SkillInfoV2 makeSkill(String name, String desc, String category,
                                          List<String> tags, int priority, String trigger) {
        return SkillInfoV2.builder()
                .name(name)
                .description(desc)
                .content("正文")
                .directory("/skills/" + name)
                .bundleId("test")
                .metadata(SkillMetadata.builder()
                        .category(category)
                        .trigger(trigger)
                        .tags(tags)
                        .priority(priority)
                        .build())
                .build();
    }

    private final SkillSearchTool tool = new SkillSearchTool();

    @Nested
    @DisplayName("评分算法")
    class Scoring {

        @Test
        @DisplayName("name 包含 query → 权重 3.0")
        void nameMatchWeight() {
            SkillInfoV2 s = makeSkill("mdt-admission", "其他描述", null, Collections.emptyList(), 10, null);
            SkillSearchTool.SearchResult result = tool.execute(List.of(s), "mdt", null, null, 10);
            double score = result.getScores().get("mdt-admission");
            assertTrue(score >= 3.0, "name 匹配应至少得 3.0 分，实际 " + score);
        }

        @Test
        @DisplayName("tags 包含 query → 权重 2.5")
        void tagsMatchWeight() {
            SkillInfoV2 s = makeSkill("other-skill", "描述", null, List.of("clinical", "mdt"), 10, null);
            SkillSearchTool.SearchResult result = tool.execute(List.of(s), "mdt", null, null, 10);
            double score = result.getScores().get("other-skill");
            assertTrue(score >= 2.5, "tags 匹配应至少得 2.5 分，实际 " + score);
        }

        @Test
        @DisplayName("description 包含 query → 权重 1.5")
        void descMatchWeight() {
            SkillInfoV2 s = makeSkill("tool", "MDT 入院流程", null, Collections.emptyList(), 10, null);
            SkillSearchTool.SearchResult result = tool.execute(List.of(s), "mdt", null, null, 10);
            double score = result.getScores().get("tool");
            assertTrue(score >= 1.5, "description 匹配应至少得 1.5 分，实际 " + score);
        }

        @Test
        @DisplayName("priority 加权 → priority/100 * 0.5")
        void priorityWeight() {
            SkillInfoV2 s = makeSkill("x", "描述", null, Collections.emptyList(), 5, null);
            SkillSearchTool.SearchResult result = tool.execute(List.of(s), "不匹配关键词", null, null, 10);
            double score = result.getScores().get("x");
            assertEquals(5.0 / 100.0 * 0.5, score, 0.01);
        }

        @Test
        @DisplayName("category 精确匹配 → bonus 1.0")
        void categoryExactBonus() {
            SkillInfoV2 s = makeSkill("s1", "描述", "clinical", Collections.emptyList(), 10, null);
            SkillSearchTool.SearchResult result = tool.execute(List.of(s), "s1", "clinical", null, 10);
            double score = result.getScores().get("s1");
            assertTrue(score >= 4.0, "name + category 应至少得 4.0 分，实际 " + score);
        }

        @Test
        @DisplayName("tags 精确包含 → bonus 1.0 per match")
        void tagExactBonus() {
            SkillInfoV2 s = makeSkill("skill", "描述", null, List.of("clinical", "mdt"), 10, null);
            SkillSearchTool.SearchResult result = tool.execute(List.of(s), "skill", null, List.of("clinical"), 10);
            double score = result.getScores().get("skill");
            assertTrue(score >= 4.0, "name + tag bonus 应至少得 4.0 分，实际 " + score);
        }

        @Test
        @DisplayName("多标签 bonus 累加")
        void multipleTagBonuses() {
            SkillInfoV2 s = makeSkill("skill", "描述", null, List.of("clinical", "mdt"), 10, null);
            SkillSearchTool.SearchResult result = tool.execute(List.of(s), "skill", null, List.of("clinical", "mdt"), 10);
            double score = result.getScores().get("skill");
            assertTrue(score >= 5.0, "多标签应累加 bonus，实际 " + score);
        }
    }

    @Nested
    @DisplayName("分类/标签过滤")
    class Filtering {

        @Test
        @DisplayName("category 过滤 — 不匹配不返回")
        void categoryFilter() {
            SkillInfoV2 clinical = makeSkill("s1", "临床", "clinical", Collections.emptyList(), 10, null);
            SkillInfoV2 general = makeSkill("s2", "通用", "general", Collections.emptyList(), 10, null);

            SkillSearchTool.SearchResult result = tool.execute(Arrays.asList(clinical, general), "s", "clinical", null, 10);
            assertEquals(1, result.getSkills().size());
            assertEquals("s1", result.getSkills().get(0).getName());
        }

        @Test
        @DisplayName("tags 过滤 — OR 逻辑")
        void tagsFilterOrLogic() {
            SkillInfoV2 s1 = makeSkill("a", "描述", null, List.of("clinical"), 10, null);
            SkillInfoV2 s2 = makeSkill("b", "描述", null, List.of("mdt"), 10, null);
            SkillInfoV2 s3 = makeSkill("c", "描述", null, List.of("other"), 10, null);

            SkillSearchTool.SearchResult result = tool.execute(Arrays.asList(s1, s2, s3),
                    "a", null, List.of("clinical", "mdt"), 10);
            assertTrue(result.getSkills().size() >= 2);
        }
    }

    @Nested
    @DisplayName("topK 截断")
    class TopK {

        @Test
        @DisplayName("topK 截断 — 只返回前 K 个")
        void topKTruncation() {
            List<SkillInfoV2> skills = Arrays.asList(
                    makeSkill("skill-1", "描述1", null, Collections.emptyList(), 1, null),
                    makeSkill("skill-2", "描述2", null, Collections.emptyList(), 2, null),
                    makeSkill("skill-3", "描述3", null, Collections.emptyList(), 3, null),
                    makeSkill("skill-4", "描述4", null, Collections.emptyList(), 4, null)
            );

            SkillSearchTool.SearchResult result = tool.execute(skills, "skill", null, null, 2);
            assertEquals(2, result.getSkills().size());
        }

        @Test
        @DisplayName("topK 大于匹配数 — 返回全部")
        void topKLargerThanMatches() {
            SkillInfoV2 s = makeSkill("only-one", "描述", null, Collections.emptyList(), 10, null);
            SkillSearchTool.SearchResult result = tool.execute(List.of(s), "one", null, null, 10);
            assertEquals(1, result.getSkills().size());
        }
    }

    @Nested
    @DisplayName("define schema")
    class Define {

        @Test
        @DisplayName("define 返回 ToolInfo 含 JSON Schema")
        void defineReturnsToolInfo() {
            var info = SkillSearchTool.define();
            assertEquals("skill_search", info.getId());
            assertNotNull(info.getParameters());
            assertTrue(info.getParameters().contains("query"));
            assertTrue(info.getParameters().contains("category"));
            assertTrue(info.getParameters().contains("tags"));
            assertTrue(info.getParameters().contains("top_k"));
            assertNotNull(info.getPromptEn());
            assertNotNull(info.getPromptZh());
        }
    }

    @Nested
    @DisplayName("空列表与边界")
    class EdgeCases {

        @Test
        @DisplayName("空技能列表")
        void emptySkills() {
            SkillSearchTool.SearchResult result = tool.execute(Collections.emptyList(), "query", null, null, 5);
            assertEquals(0, result.getSkills().size());
            assertEquals(0, result.getScores().size());
        }

        @Test
        @DisplayName("null query — 仅按 category/tags 过滤")
        void nullQuery() {
            SkillInfoV2 s = makeSkill("test", "描述", "clinical", List.of("mdt"), 10, null);
            SkillSearchTool.SearchResult result = tool.execute(List.of(s), null, "clinical", null, 10);
            assertEquals(1, result.getSkills().size());
        }

        @Test
        @DisplayName("搜索结果 toXml 格式化")
        void searchResultToXml() {
            SkillInfoV2 s = makeSkill("mdt-admission", "MDT 入院", "clinical", List.of("mdt"), 5, "/mdt");
            SkillSearchTool.SearchResult result = tool.execute(List.of(s), "mdt", null, null, 5);
            String xml = result.toXml();
            assertTrue(xml.contains("<skill_search_results>"));
            assertTrue(xml.contains("mdt-admission"));
            assertTrue(xml.contains("relevance-score"));
        }
    }
}