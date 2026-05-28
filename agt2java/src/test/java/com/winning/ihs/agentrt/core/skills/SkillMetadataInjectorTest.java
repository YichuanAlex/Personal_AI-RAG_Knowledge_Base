package com.winning.ihs.agentrt.core.skills;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;

import java.util.Collections;
import java.util.List;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;

@DisplayName("SkillMetadataInjector")
class SkillMetadataInjectorTest {

    private SkillMetadata makeMeta(String model, String modelFallback,
                                    List<String> modelCapability,
                                    List<String> requiresMcp, List<String> requiresSkill) {
        return SkillMetadata.builder()
                .model(model)
                .modelFallback(modelFallback)
                .modelCapability(modelCapability)
                .requiresMcp(requiresMcp)
                .requiresSkill(requiresSkill)
                .build();
    }

    private SkillInfo makeInfoWithMeta(String name, SkillMetadata meta) {
        return SkillInfo.builder()
                .name(name)
                .description("测试技能")
                .content("正文")
                .metadata(meta)
                .build();
    }

    @Nested
    @DisplayName("modelHint()")
    class ModelHint {

        @Test
        @DisplayName("model 为 null → 空字符串")
        void nullModel_returnsEmpty() {
            SkillMetadata meta = makeMeta(null, null, Collections.emptyList(),
                    Collections.emptyList(), Collections.emptyList());
            assertEquals("", SkillMetadataInjector.modelHint(meta));
        }

        @Test
        @DisplayName("有 model → 输出 <model_hint> XML")
        void modelOnly_outputsXml() {
            SkillMetadata meta = makeMeta("claude-sonnet", null, Collections.emptyList(),
                    Collections.emptyList(), Collections.emptyList());
            String xml = SkillMetadataInjector.modelHint(meta);
            assertTrue(xml.contains("<model_hint>"));
            assertTrue(xml.contains("<recommended>claude-sonnet</recommended>"));
            assertTrue(xml.contains("</model_hint>"));
            assertFalse(xml.contains("<fallback>"));
        }

        @Test
        @DisplayName("有 model + fallback → 输出两个标签")
        void modelWithFallback() {
            SkillMetadata meta = makeMeta("claude-sonnet", "deepseek-chat",
                    Collections.emptyList(), Collections.emptyList(), Collections.emptyList());
            String xml = SkillMetadataInjector.modelHint(meta);
            assertTrue(xml.contains("<recommended>claude-sonnet</recommended>"));
            assertTrue(xml.contains("<fallback>deepseek-chat</fallback>"));
        }

        @Test
        @DisplayName("有 model + capability → 输出 capabilities 标签")
        void modelWithCapability() {
            SkillMetadata meta = makeMeta("claude-sonnet", null,
                    List.of("code", "vision"), Collections.emptyList(), Collections.emptyList());
            String xml = SkillMetadataInjector.modelHint(meta);
            assertTrue(xml.contains("<capabilities>code, vision</capabilities>"));
        }
    }

    @Nested
    @DisplayName("mcpDeclaration()")
    class McpDeclaration {

        @Test
        @DisplayName("requiresMcp 为空 → 空字符串")
        void emptyRequiresMcp_returnsEmpty() {
            SkillMetadata meta = makeMeta(null, null, Collections.emptyList(),
                    Collections.emptyList(), Collections.emptyList());
            assertEquals("", SkillMetadataInjector.mcpDeclaration(meta, Set.of()));
        }

        @Test
        @DisplayName("所有 MCP 已连接 → status=available")
        void allConnected() {
            SkillMetadata meta = makeMeta(null, null, Collections.emptyList(),
                    List.of("chrome-devtools", "searxng"), Collections.emptyList());
            String xml = SkillMetadataInjector.mcpDeclaration(meta, Set.of("chrome-devtools", "searxng"));
            assertTrue(xml.contains("<mcp_dependency>"));
            assertTrue(xml.contains("name=\"chrome-devtools\" status=\"available\""));
            assertTrue(xml.contains("name=\"searxng\" status=\"available\""));
        }

        @Test
        @DisplayName("部分 MCP 缺失 → status=missing")
        void partiallyMissing() {
            SkillMetadata meta = makeMeta(null, null, Collections.emptyList(),
                    List.of("chrome-devtools", "searxng", "unknown-mcp"), Collections.emptyList());
            String xml = SkillMetadataInjector.mcpDeclaration(meta, Set.of("chrome-devtools"));
            assertTrue(xml.contains("name=\"chrome-devtools\" status=\"available\""));
            assertTrue(xml.contains("name=\"searxng\" status=\"missing\""));
            assertTrue(xml.contains("name=\"unknown-mcp\" status=\"missing\""));
        }
    }

    @Nested
    @DisplayName("skillDeclaration()")
    class SkillDeclaration {

        @Test
        @DisplayName("requiresSkill 为空 → 空字符串")
        void emptyRequiresSkill_returnsEmpty() {
            SkillMetadata meta = makeMeta(null, null, Collections.emptyList(),
                    Collections.emptyList(), Collections.emptyList());
            assertEquals("", SkillMetadataInjector.skillDeclaration(meta, Set.of()));
        }

        @Test
        @DisplayName("技能已可用 → status=available")
        void skillAvailable() {
            SkillMetadata meta = makeMeta(null, null, Collections.emptyList(),
                    Collections.emptyList(), List.of("agentrt-devctl"));
            String xml = SkillMetadataInjector.skillDeclaration(meta, Set.of("agentrt-devctl"));
            assertTrue(xml.contains("<skill_dependency>"));
            assertTrue(xml.contains("name=\"agentrt-devctl\" status=\"available\""));
        }

        @Test
        @DisplayName("技能缺失 → status=missing")
        void skillMissing() {
            SkillMetadata meta = makeMeta(null, null, Collections.emptyList(),
                    Collections.emptyList(), List.of("agentrt-devctl", "missing-skill"));
            String xml = SkillMetadataInjector.skillDeclaration(meta, Set.of("agentrt-devctl"));
            assertTrue(xml.contains("name=\"agentrt-devctl\" status=\"available\""));
            assertTrue(xml.contains("name=\"missing-skill\" status=\"missing\""));
        }
    }

    @Nested
    @DisplayName("metadataSummary()")
    class MetadataSummary {

        @Test
        @DisplayName("全部为空 → 空字符串")
        void allEmpty_returnsEmpty() {
            SkillInfo info = makeInfoWithMeta("simple",
                    makeMeta(null, null, Collections.emptyList(),
                            Collections.emptyList(), Collections.emptyList()));
            assertEquals("", SkillMetadataInjector.metadataSummary(info, Set.of(), Set.of()));
        }

        @Test
        @DisplayName("全部有值 → 组合 <skill_metadata> XML")
        void fullMetadata_outputsCombined() {
            SkillInfo info = makeInfoWithMeta("clinical-report",
                    makeMeta("claude-sonnet", "deepseek-chat",
                            List.of("code", "vision"),
                            List.of("chrome-devtools"),
                            List.of("agentrt-devctl")));
            String xml = SkillMetadataInjector.metadataSummary(info,
                    Set.of("chrome-devtools"), Set.of("agentrt-devctl"));
            assertTrue(xml.contains("<skill_metadata>"));
            assertTrue(xml.contains("</skill_metadata>"));
            assertTrue(xml.contains("<model_hint>"));
            assertTrue(xml.contains("<mcp_dependency>"));
            assertTrue(xml.contains("<skill_dependency>"));
            assertTrue(xml.contains("name=\"chrome-devtools\" status=\"available\""));
            assertTrue(xml.contains("name=\"agentrt-devctl\" status=\"available\""));
        }

        @Test
        @DisplayName("只有 modelHint → 仅输出 <model_hint>")
        void onlyModelHint() {
            SkillInfo info = makeInfoWithMeta("simple-model",
                    makeMeta("claude-sonnet", null, Collections.emptyList(),
                            Collections.emptyList(), Collections.emptyList()));
            String xml = SkillMetadataInjector.metadataSummary(info, Set.of(), Set.of());
            assertTrue(xml.contains("<skill_metadata>"));
            assertTrue(xml.contains("<model_hint>"));
            assertFalse(xml.contains("<mcp_dependency>"));
            assertFalse(xml.contains("<skill_dependency>"));
        }
    }

    @Nested
    @DisplayName("fromCheckResult()")
    class FromCheckResult {

        @Test
        @DisplayName("空 DependencyCheckResult → 空字符串")
        void emptyResult_returnsEmpty() {
            DependencyCheckResult result = DependencyCheckResult.builder().build();
            assertEquals("", SkillMetadataInjector.fromCheckResult(result));
        }

        @Test
        @DisplayName("有 modelHint + mcpStatuses → 组合 <skill_metadata> XML")
        void withModelAndMcp() {
            DependencyCheckResult result = DependencyCheckResult.builder()
                    .modelHint("<model_hint>\n  <recommended>claude-sonnet</recommended>\n</model_hint>\n")
                    .mcpStatuses(List.of(
                            new DependencyStatus("chrome-devtools", "available", null),
                            new DependencyStatus("unknown-mcp", "missing", null)))
                    .build();
            String xml = SkillMetadataInjector.fromCheckResult(result);
            assertTrue(xml.contains("<skill_metadata>"));
            assertTrue(xml.contains("<model_hint>"));
            assertTrue(xml.contains("<mcp_dependency>"));
            assertTrue(xml.contains("name=\"chrome-devtools\" status=\"available\""));
            assertTrue(xml.contains("name=\"unknown-mcp\" status=\"missing\""));
        }

        @Test
        @DisplayName("有 skillStatuses 含 description → 输出 description 属性")
        void withSkillDescription() {
            DependencyCheckResult result = DependencyCheckResult.builder()
                    .skillStatuses(List.of(
                            new DependencyStatus("agentrt-devctl", "available", "启停、查端口、看日志"),
                            new DependencyStatus("missing-skill", "missing", null)))
                    .build();
            String xml = SkillMetadataInjector.fromCheckResult(result);
            assertTrue(xml.contains("<skill_dependency>"));
            assertTrue(xml.contains("name=\"agentrt-devctl\" status=\"available\" description=\"启停、查端口、看日志\""));
            assertTrue(xml.contains("name=\"missing-skill\" status=\"missing\""));
            // missing 技能没有 description 属性
            assertFalse(xml.contains("description=\"null\""));
        }

        @Test
        @DisplayName("只有 modelHint → 仅输出 modelHint，不含 dependency 标签")
        void onlyModelHint() {
            DependencyCheckResult result = DependencyCheckResult.builder()
                    .modelHint("<model_hint>\n  <recommended>claude-sonnet</recommended>\n</model_hint>\n")
                    .build();
            String xml = SkillMetadataInjector.fromCheckResult(result);
            assertTrue(xml.contains("<skill_metadata>"));
            assertTrue(xml.contains("<model_hint>"));
            assertFalse(xml.contains("<mcp_dependency>"));
            assertFalse(xml.contains("<skill_dependency>"));
        }
    }
}