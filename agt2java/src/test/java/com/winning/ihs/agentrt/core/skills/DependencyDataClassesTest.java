package com.winning.ihs.agentrt.core.skills;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;

import java.util.Collections;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

@DisplayName("DependencyStatus + DependencyCheckResult")
class DependencyDataClassesTest {

    @Nested
    @DisplayName("DependencyStatus")
    class StatusTests {

        @Test
        @DisplayName("构建 + Getter")
        void buildAndGet() {
            DependencyStatus ds = new DependencyStatus("chrome-devtools", "available", "浏览器工具");
            assertEquals("chrome-devtools", ds.getName());
            assertEquals("available", ds.getStatus());
            assertEquals("浏览器工具", ds.getDescription());
        }

        @Test
        @DisplayName("description 为 null")
        void nullDescription() {
            DependencyStatus ds = new DependencyStatus("missing-mcp", "missing", null);
            assertNull(ds.getDescription());
        }

        @Test
        @DisplayName("equals 基于 name+status")
        void equalsBasedOnNameAndStatus() {
            DependencyStatus a = new DependencyStatus("x", "available", "desc1");
            DependencyStatus b = new DependencyStatus("x", "available", "desc2");
            assertEquals(a, b); // description 不参与 equals
        }

        @Test
        @DisplayName("toString 含关键字段")
        void toStringContainsFields() {
            DependencyStatus ds = new DependencyStatus("test", "missing", null);
            assertTrue(ds.toString().contains("test"));
            assertTrue(ds.toString().contains("missing"));
        }
    }

    @Nested
    @DisplayName("DependencyCheckResult")
    class ResultTests {

        @Test
        @DisplayName("Builder 构建 + Getter")
        void buildAndGet() {
            DependencyCheckResult result = DependencyCheckResult.builder()
                    .mcpStatuses(List.of(new DependencyStatus("mcp1", "available", null)))
                    .skillStatuses(List.of(new DependencyStatus("skill1", "missing", null)))
                    .modelHint("<model_hint>\n  <recommended>claude-sonnet</recommended>\n</model_hint>\n")
                    .build();
            assertEquals(1, result.getMcpStatuses().size());
            assertEquals(1, result.getSkillStatuses().size());
            assertTrue(result.getModelHint().contains("claude-sonnet"));
        }

        @Test
        @DisplayName("空列表默认值")
        void emptyDefaults() {
            DependencyCheckResult result = DependencyCheckResult.builder().build();
            assertTrue(result.getMcpStatuses().isEmpty());
            assertTrue(result.getSkillStatuses().isEmpty());
            assertNull(result.getModelHint());
        }

        @Test
        @DisplayName("mcpStatuses 列表不可变")
        void immutableMcpStatuses() {
            DependencyCheckResult result = DependencyCheckResult.builder()
                    .mcpStatuses(List.of(new DependencyStatus("x", "available", null)))
                    .build();
            assertThrows(UnsupportedOperationException.class,
                    () -> result.getMcpStatuses().add(new DependencyStatus("y", "missing", null)));
        }
    }
}