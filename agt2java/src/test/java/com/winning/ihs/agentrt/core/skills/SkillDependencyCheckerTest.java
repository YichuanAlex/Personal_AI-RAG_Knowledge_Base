package com.winning.ihs.agentrt.core.skills;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;

import java.util.Collections;
import java.util.List;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;

@DisplayName("SkillDependencyChecker")
class SkillDependencyCheckerTest {

    private SkillDependencyChecker checker;

    @BeforeEach
    void setUp() {
        checker = new SkillDependencyChecker();
        // McpClientService.INSTANCE 和 SkillService.INSTANCE 在单元测试中为 null
    }

    private SkillInfo makeInfoWithMcp(String name, List<String> requiresMcp) {
        return SkillInfo.builder()
                .name(name)
                .description("测试技能 " + name)
                .metadata(SkillMetadata.builder()
                        .requiresMcp(requiresMcp)
                        .build())
                .build();
    }

    private SkillInfo makeInfoWithSkill(String name, List<String> requiresSkill) {
        return SkillInfo.builder()
                .name(name)
                .description("测试技能 " + name)
                .metadata(SkillMetadata.builder()
                        .requiresSkill(requiresSkill)
                        .build())
                .build();
    }

    private SkillInfo makeInfoWithAll(String name, List<String> requiresMcp, List<String> requiresSkill) {
        return SkillInfo.builder()
                .name(name)
                .description("测试技能 " + name)
                .metadata(SkillMetadata.builder()
                        .model("claude-sonnet")
                        .requiresMcp(requiresMcp)
                        .requiresSkill(requiresSkill)
                        .build())
                .build();
    }

    @Nested
    @DisplayName("checkMcpDependencies()")
    class CheckMcp {

        @Test
        @DisplayName("无 requiresMcp → 空列表")
        void noRequiresMcp_returnsEmpty() {
            SkillInfo info = makeInfoWithMcp("simple", Collections.emptyList());
            List<DependencyStatus> result = checker.checkMcpDependencies(info);
            assertTrue(result.isEmpty());
        }

        @Test
        @DisplayName("McpClientService 为 null → 全 missing")
        void mcpServiceNull_allMissing() {
            SkillInfo info = makeInfoWithMcp("skill1", List.of("chrome-devtools", "searxng"));
            // McpClientService.INSTANCE 在单元测试中为 null
            List<DependencyStatus> result = checker.checkMcpDependencies(info);
            assertEquals(2, result.size());
            assertTrue(result.stream().allMatch(ds -> "missing".equals(ds.getStatus())));
        }
    }

    @Nested
    @DisplayName("checkSkillDependencies()")
    class CheckSkill {

        @Test
        @DisplayName("无 requiresSkill → 空列表")
        void noRequiresSkill_returnsEmpty() {
            SkillInfo info = makeInfoWithSkill("simple", Collections.emptyList());
            List<DependencyStatus> result = checker.checkSkillDependencies(info);
            assertTrue(result.isEmpty());
        }

        @Test
        @DisplayName("SkillService 为 null → 全 missing")
        void skillServiceNull_allMissing() {
            SkillInfo info = makeInfoWithSkill("skill1", List.of("agentrt-devctl"));
            // SkillService.INSTANCE 在单元测试中为 null
            List<DependencyStatus> result = checker.checkSkillDependencies(info);
            assertEquals(1, result.size());
            assertEquals("missing", result.get(0).getStatus());
            assertNull(result.get(0).getDescription());
        }
    }

    @Nested
    @DisplayName("checkAll()")
    class CheckAll {

        @Test
        @DisplayName("综合检查 — 返回 DependencyCheckResult")
        void checkAll_returnsResult() {
            SkillInfo info = makeInfoWithAll("full-skill",
                    List.of("chrome-devtools"),
                    List.of("agentrt-devctl"));
            DependencyCheckResult result = checker.checkAll(info);

            // McpClientService/SkillService 为 null → 全 missing
            assertEquals(1, result.getMcpStatuses().size());
            assertEquals(1, result.getSkillStatuses().size());
            assertNotNull(result.getModelHint()); // model="claude-sonnet"
        }

        @Test
        @DisplayName("无依赖无 model → 空结果")
        void noDependencies_noModel() {
            SkillInfo info = SkillInfo.builder()
                    .name("minimal")
                    .description("最小技能")
                    .metadata(SkillMetadata.builder().build())
                    .build();
            DependencyCheckResult result = checker.checkAll(info);
            assertTrue(result.getMcpStatuses().isEmpty());
            assertTrue(result.getSkillStatuses().isEmpty());
            assertEquals("", result.getModelHint());
        }
    }
}