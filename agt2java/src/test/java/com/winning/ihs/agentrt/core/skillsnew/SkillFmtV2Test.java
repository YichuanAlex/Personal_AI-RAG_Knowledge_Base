package com.winning.ihs.agentrt.core.skillsnew;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;

import java.util.Arrays;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

@DisplayName("SkillFmtV2")
class SkillFmtV2Test {

    private static SkillInfoV2 makeSkill(String name, String desc, String category, String trigger,
                                          List<String> tags, boolean hidden, List<String> agents) {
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
                        .hidden(hidden)
                        .agents(agents)
                        .build())
                .build();
    }

    @Nested
    @DisplayName("fmtVerbose")
    class FmtVerbose {

        @Test
        @DisplayName("正常输出含 category/trigger/tags")
        void verboseWithMetadata() {
            SkillInfoV2 skill = makeSkill("mdt-admission", "MDT 入院", "clinical", "/mdt",
                    Arrays.asList("clinical", "mdt"), false, List.of("mdt"));
            String out = SkillFmtV2.fmtVerbose(List.of(skill));
            assertTrue(out.contains("<name>mdt-admission</name>"));
            assertTrue(out.contains("<category>clinical</category>"));
            assertTrue(out.contains("<trigger>/mdt</trigger>"));
            assertTrue(out.contains("<tags>clinical, mdt</tags>"));
        }

        @Test
        @DisplayName("空列表")
        void emptyList() {
            assertEquals("No skills are currently available.",
                    SkillFmtV2.fmtVerbose(Collections.emptyList()));
        }

        @Test
        @DisplayName("XML 特殊字符转义")
        void xmlEscape() {
            SkillInfoV2 skill = makeSkill("test", "包含<特殊>字符&\"引号\"", null, null,
                    Collections.emptyList(), false, Collections.emptyList());
            String out = SkillFmtV2.fmtVerbose(List.of(skill));
            assertTrue(out.contains("&lt;"));
            assertTrue(out.contains("&gt;"));
            assertTrue(out.contains("&amp;"));
            assertTrue(out.contains("&quot;"));
        }
    }

    @Nested
    @DisplayName("fmtBrief")
    class FmtBrief {

        @Test
        @DisplayName("Markdown 列表输出")
        void briefOutput() {
            SkillInfoV2 skill = makeSkill("my-skill", "描述", null, null,
                    Collections.emptyList(), false, Collections.emptyList());
            String out = SkillFmtV2.fmtBrief(List.of(skill));
            assertTrue(out.contains("- **my-skill**: 描述"));
        }

        @Test
        @DisplayName("空列表")
        void emptyList() {
            assertEquals("No skills are currently available.",
                    SkillFmtV2.fmtBrief(Collections.emptyList()));
        }
    }

    @Nested
    @DisplayName("fmtByCategory")
    class FmtByCategory {

        @Test
        @DisplayName("分类分组输出")
        void categoryGrouped() {
            SkillInfoV2 s1 = makeSkill("mdt-admission", "MDT 入院", "clinical", "/mdt",
                    List.of("clinical"), false, List.of("mdt"));
            SkillInfoV2 s2 = makeSkill("symptom-check", "症状检查", "clinical", "/symptom",
                    List.of("clinical"), false, List.of("general"));
            SkillInfoV2 s3 = makeSkill("general-tool", "通用工具", null, "/tool",
                    Collections.emptyList(), false, Collections.emptyList());

            String out = SkillFmtV2.fmtByCategory(Arrays.asList(s1, s2, s3));
            assertTrue(out.contains("<category name=\"clinical\">"));
            assertTrue(out.contains("mdt-admission"));
            assertTrue(out.contains("symptom-check"));
            assertTrue(out.contains("<category name=\"uncategorized\">"));
            assertTrue(out.contains("general-tool"));
        }

        @Test
        @DisplayName("空列表")
        void emptyList() {
            assertEquals("No skills are currently available.",
                    SkillFmtV2.fmtByCategory(Collections.emptyList()));
        }
    }

    @Nested
    @DisplayName("fmtSearchResult")
    class FmtSearchResult {

        @Test
        @DisplayName("搜索结果含 relevance-score")
        void searchResultWithScore() {
            SkillInfoV2 skill = makeSkill("mdt-admission", "MDT 入院", "clinical", "/mdt",
                    List.of("clinical"), false, List.of("mdt"));

            Map<String, Double> scores = new HashMap<>();
            scores.put("mdt-admission", 4.5);

            String out = SkillFmtV2.fmtSearchResult(List.of(skill), scores);
            assertTrue(out.contains("<skill_search_results>"));
            assertTrue(out.contains("name=\"mdt-admission\""));
            assertTrue(out.contains("category=\"clinical\""));
            assertTrue(out.contains("relevance-score=\"4.50\""));
        }

        @Test
        @DisplayName("空列表")
        void emptyList() {
            assertEquals("No matching skills found.",
                    SkillFmtV2.fmtSearchResult(Collections.emptyList(), new HashMap<>()));
        }

        @Test
        @DisplayName("缺失 score 默认为 0.00")
        void missingScoreDefault() {
            SkillInfoV2 skill = makeSkill("test", "测试", null, null,
                    Collections.emptyList(), false, Collections.emptyList());
            String out = SkillFmtV2.fmtSearchResult(List.of(skill), new HashMap<>());
            assertTrue(out.contains("relevance-score=\"0.00\""));
        }
    }

    @Nested
    @DisplayName("filterByAgent")
    class FilterByAgent {

        @Test
        @DisplayName("按代理名过滤 — 保留匹配和空 agents")
        void filterKeepsMatchingAndEmpty() {
            SkillInfoV2 s1 = makeSkill("mdt-skill", "MDT", "clinical", null,
                    Collections.emptyList(), false, List.of("mdt"));
            SkillInfoV2 s2 = makeSkill("general-skill", "通用", null, null,
                    Collections.emptyList(), false, Collections.emptyList());
            SkillInfoV2 s3 = makeSkill("other-skill", "其他", null, null,
                    Collections.emptyList(), false, List.of("other"));

            List<SkillInfoV2> filtered = SkillFmtV2.filterByAgent(Arrays.asList(s1, s2, s3), "mdt");
            assertEquals(2, filtered.size());
            assertTrue(filtered.stream().anyMatch(s -> s.getName().equals("mdt-skill")));
            assertTrue(filtered.stream().anyMatch(s -> s.getName().equals("general-skill")));
        }

        @Test
        @DisplayName("隐藏技能被过滤")
        void hiddenSkillsFiltered() {
            SkillInfoV2 visible = makeSkill("visible", "可见", null, null,
                    Collections.emptyList(), false, Collections.emptyList());
            SkillInfoV2 hidden = makeSkill("hidden", "隐藏", null, null,
                    Collections.emptyList(), true, Collections.emptyList());

            List<SkillInfoV2> filtered = SkillFmtV2.filterByAgent(Arrays.asList(visible, hidden), "any");
            assertEquals(1, filtered.size());
            assertEquals("visible", filtered.get(0).getName());
        }

        @Test
        @DisplayName("空列表")
        void emptyList() {
            assertEquals(0, SkillFmtV2.filterByAgent(Collections.emptyList(), "any").size());
        }
    }
}