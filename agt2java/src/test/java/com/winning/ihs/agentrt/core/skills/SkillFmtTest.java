package com.winning.ihs.agentrt.core.skills;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;

import java.util.Arrays;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

@DisplayName("SkillFmt")
class SkillFmtTest {

    private static SkillInfo makeSkill(String name, String desc, String category, String trigger,
                                          List<String> tags, boolean hidden, List<String> agents) {
        return SkillInfo.builder()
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

    private static SkillInfo makeSkillWithMeta(String name, String desc, String category, String trigger,
                                                List<String> tags, boolean hidden, List<String> agents,
                                                String model, String modelFallback,
                                                List<String> modelCapability,
                                                List<String> requiresMcp, List<String> requiresSkill) {
        return SkillInfo.builder()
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
                        .model(model)
                        .modelFallback(modelFallback)
                        .modelCapability(modelCapability)
                        .requiresMcp(requiresMcp)
                        .requiresSkill(requiresSkill)
                        .build())
                .build();
    }

    @Nested
    @DisplayName("fmtVerbose")
    class FmtVerbose {

        @Test
        @DisplayName("正常输出含 category/trigger/tags")
        void verboseWithMetadata() {
            SkillInfo skill = makeSkill("mdt-admission", "MDT 入院", "clinical", "/mdt",
                    Arrays.asList("clinical", "mdt"), false, List.of("mdt"));
            String out = SkillFmt.fmtVerbose(List.of(skill));
            assertTrue(out.contains("<name>mdt-admission</name>"));
            assertTrue(out.contains("<category>clinical</category>"));
            assertTrue(out.contains("<trigger>/mdt</trigger>"));
            assertTrue(out.contains("<tags>clinical, mdt</tags>"));
        }

        @Test
        @DisplayName("空列表")
        void emptyList() {
            assertEquals("No skills are currently available.",
                    SkillFmt.fmtVerbose(Collections.emptyList()));
        }

        @Test
        @DisplayName("XML 特殊字符转义")
        void xmlEscape() {
            SkillInfo skill = makeSkill("test", "包含<特殊>字符&\"引号\"", null, null,
                    Collections.emptyList(), false, Collections.emptyList());
            String out = SkillFmt.fmtVerbose(List.of(skill));
            assertTrue(out.contains("&lt;"));
            assertTrue(out.contains("&gt;"));
            assertTrue(out.contains("&amp;"));
            assertTrue(out.contains("&quot;"));
        }

        @Test
        @DisplayName("完整元数据字段输出 — model/modelFallback/modelCapability/requiresMcp/requiresSkill")
        void verboseWithFullMetadata() {
            SkillInfo skill = makeSkillWithMeta("clinical-report", "临床报告生成", "clinical", "/report",
                    List.of("clinical", "report"), false, List.of("clinical-agent"),
                    "claude-sonnet", "deepseek-chat",
                    List.of("code", "vision"),
                    List.of("chrome-devtools", "searxng"),
                    List.of("agentrt-devctl"));
            String out = SkillFmt.fmtVerbose(List.of(skill));
            assertTrue(out.contains("<recommended_model>claude-sonnet</recommended_model>"));
            assertTrue(out.contains("<model_fallback>deepseek-chat</model_fallback>"));
            assertTrue(out.contains("<model_capability>code, vision</model_capability>"));
            assertTrue(out.contains("<requires_mcp>chrome-devtools, searxng</requires_mcp>"));
            assertTrue(out.contains("<requires_skill>agentrt-devctl</requires_skill>"));
        }

        @Test
        @DisplayName("元数据字段全空 → 不输出额外标签")
        void verboseWithNullMetadataFields() {
            SkillInfo skill = makeSkill("simple", "简单技能", null, null,
                    Collections.emptyList(), false, Collections.emptyList());
            String out = SkillFmt.fmtVerbose(List.of(skill));
            assertFalse(out.contains("<recommended_model>"));
            assertFalse(out.contains("<model_fallback>"));
            assertFalse(out.contains("<model_capability>"));
            assertFalse(out.contains("<requires_mcp>"));
            assertFalse(out.contains("<requires_skill>"));
        }

        @Test
        @DisplayName("部分元数据字段 — 有 model 无 fallback")
        void verboseWithPartialMetadata() {
            SkillInfo skill = makeSkillWithMeta("partial", "部分元数据", null, null,
                    Collections.emptyList(), false, Collections.emptyList(),
                    "claude-sonnet", null,
                    Collections.emptyList(), Collections.emptyList(), Collections.emptyList());
            String out = SkillFmt.fmtVerbose(List.of(skill));
            assertTrue(out.contains("<recommended_model>claude-sonnet</recommended_model>"));
            assertFalse(out.contains("<model_fallback>"));
            assertFalse(out.contains("<model_capability>"));
        }
    }

    @Nested
    @DisplayName("fmtBrief")
    class FmtBrief {

        @Test
        @DisplayName("Markdown 列表输出")
        void briefOutput() {
            SkillInfo skill = makeSkill("my-skill", "描述", null, null,
                    Collections.emptyList(), false, Collections.emptyList());
            String out = SkillFmt.fmtBrief(List.of(skill));
            assertTrue(out.contains("- **my-skill**: 描述"));
        }

        @Test
        @DisplayName("空列表")
        void emptyList() {
            assertEquals("No skills are currently available.",
                    SkillFmt.fmtBrief(Collections.emptyList()));
        }
    }

    @Nested
    @DisplayName("fmtByCategory")
    class FmtByCategory {

        @Test
        @DisplayName("分类分组输出")
        void categoryGrouped() {
            SkillInfo s1 = makeSkill("mdt-admission", "MDT 入院", "clinical", "/mdt",
                    List.of("clinical"), false, List.of("mdt"));
            SkillInfo s2 = makeSkill("symptom-check", "症状检查", "clinical", "/symptom",
                    List.of("clinical"), false, List.of("general"));
            SkillInfo s3 = makeSkill("general-tool", "通用工具", null, "/tool",
                    Collections.emptyList(), false, Collections.emptyList());

            String out = SkillFmt.fmtByCategory(Arrays.asList(s1, s2, s3));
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
                    SkillFmt.fmtByCategory(Collections.emptyList()));
        }
    }

    @Nested
    @DisplayName("fmtSearchResult")
    class FmtSearchResult {

        @Test
        @DisplayName("搜索结果含 relevance-score")
        void searchResultWithScore() {
            SkillInfo skill = makeSkill("mdt-admission", "MDT 入院", "clinical", "/mdt",
                    List.of("clinical"), false, List.of("mdt"));

            Map<String, Double> scores = new HashMap<>();
            scores.put("mdt-admission", 4.5);

            String out = SkillFmt.fmtSearchResult(List.of(skill), scores);
            assertTrue(out.contains("<skill_search_results>"));
            assertTrue(out.contains("name=\"mdt-admission\""));
            assertTrue(out.contains("category=\"clinical\""));
            assertTrue(out.contains("relevance-score=\"4.50\""));
        }

        @Test
        @DisplayName("空列表")
        void emptyList() {
            assertEquals("No matching skills found.",
                    SkillFmt.fmtSearchResult(Collections.emptyList(), new HashMap<>()));
        }

        @Test
        @DisplayName("缺失 score 默认为 0.00")
        void missingScoreDefault() {
            SkillInfo skill = makeSkill("test", "测试", null, null,
                    Collections.emptyList(), false, Collections.emptyList());
            String out = SkillFmt.fmtSearchResult(List.of(skill), new HashMap<>());
            assertTrue(out.contains("relevance-score=\"0.00\""));
        }
    }

    @Nested
    @DisplayName("filterByAgent")
    class FilterByAgent {

        @Test
        @DisplayName("按代理名过滤 — 保留匹配和空 agents")
        void filterKeepsMatchingAndEmpty() {
            SkillInfo s1 = makeSkill("mdt-skill", "MDT", "clinical", null,
                    Collections.emptyList(), false, List.of("mdt"));
            SkillInfo s2 = makeSkill("general-skill", "通用", null, null,
                    Collections.emptyList(), false, Collections.emptyList());
            SkillInfo s3 = makeSkill("other-skill", "其他", null, null,
                    Collections.emptyList(), false, List.of("other"));

            List<SkillInfo> filtered = SkillFmt.filterByAgent(Arrays.asList(s1, s2, s3), "mdt");
            assertEquals(2, filtered.size());
            assertTrue(filtered.stream().anyMatch(s -> s.getName().equals("mdt-skill")));
            assertTrue(filtered.stream().anyMatch(s -> s.getName().equals("general-skill")));
        }

        @Test
        @DisplayName("隐藏技能被过滤")
        void hiddenSkillsFiltered() {
            SkillInfo visible = makeSkill("visible", "可见", null, null,
                    Collections.emptyList(), false, Collections.emptyList());
            SkillInfo hidden = makeSkill("hidden", "隐藏", null, null,
                    Collections.emptyList(), true, Collections.emptyList());

            List<SkillInfo> filtered = SkillFmt.filterByAgent(Arrays.asList(visible, hidden), "any");
            assertEquals(1, filtered.size());
            assertEquals("visible", filtered.get(0).getName());
        }

        @Test
        @DisplayName("空列表")
        void emptyList() {
            assertEquals(0, SkillFmt.filterByAgent(Collections.emptyList(), "any").size());
        }
    }

    @Nested
    @DisplayName("filterForAgent")
    class FilterForAgent {

        @Test
        @DisplayName("skills.allow 白名单仅保留授权技能")
        void explicitAllowList() {
            SkillInfo allowed = makeSkill("mdt-admission", "入院", null, null,
                    Collections.emptyList(), false, Collections.emptyList());
            SkillInfo denied = makeSkill("other-skill", "其他", null, null,
                    Collections.emptyList(), false, Collections.emptyList());

            com.winning.ihs.agentrt.asset.agent.AgentInfo agent = new com.winning.ihs.agentrt.asset.agent.AgentInfo();
            agent.setName("nutrition_bot");
            agent.setSkills(com.winning.ihs.agentrt.asset.policy.SkillsPolicy.builder()
                    .allow(List.of("mdt-admission"))
                    .build());

            List<SkillInfo> filtered = SkillFmt.filterForAgent(List.of(allowed, denied), agent);
            assertEquals(1, filtered.size());
            assertEquals("mdt-admission", filtered.get(0).getName());
        }

        @Test
        @DisplayName("skills.allow 白名单优先于 deny 通配 *（五席 manifest 模式）")
        void explicitAllowOverridesWildcardDeny() {
            com.winning.ihs.agentrt.asset.agent.AgentInfo agent = new com.winning.ihs.agentrt.asset.agent.AgentInfo();
            agent.setName("seat-ldrone");
            agent.setSkills(com.winning.ihs.agentrt.asset.policy.SkillsPolicy.builder()
                    .allow(List.of("主线龙一"))
                    .deny(List.of("*"))
                    .build());

            assertEquals(
                    com.winning.ihs.agentrt.asset.policy.AgentResourceAllow.Action.ALLOW,
                    com.winning.ihs.agentrt.asset.policy.AgentResourceAllow.actionForSkill(agent, "主线龙一"));
            assertEquals(
                    com.winning.ihs.agentrt.asset.policy.AgentResourceAllow.Action.DENY,
                    com.winning.ihs.agentrt.asset.policy.AgentResourceAllow.actionForSkill(agent, "其他技能"));
        }

        @Test
        @DisplayName("skills.deny 排除指定技能")
        void denyList() {
            SkillInfo allowed = makeSkill("keep", "保留", null, null,
                    Collections.emptyList(), false, Collections.emptyList());
            SkillInfo denied = makeSkill("blocked", "禁止", null, null,
                    Collections.emptyList(), false, Collections.emptyList());

            com.winning.ihs.agentrt.asset.agent.AgentInfo agent = new com.winning.ihs.agentrt.asset.agent.AgentInfo();
            agent.setName("bot");
            agent.setSkills(com.winning.ihs.agentrt.asset.policy.SkillsPolicy.builder()
                    .deny(List.of("blocked"))
                    .build());

            List<SkillInfo> filtered = SkillFmt.filterForAgent(List.of(allowed, denied), agent);
            assertEquals(1, filtered.size());
            assertEquals("keep", filtered.get(0).getName());
        }
    }
}