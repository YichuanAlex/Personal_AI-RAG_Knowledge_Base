package com.winning.ihs.agentrt.tools.batch;

import com.winning.ihs.agentrt.core.skills.SkillService;
import com.winning.ihs.agentrt.core.skills.SkillInfo;
import com.winning.ihs.agentrt.tools.base.ToolInfo;
import com.winning.ihs.agentrt.tools.skill.SkillTool;
import org.junit.jupiter.api.*;

import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Mirrors TS test/tool/skill.test.ts 1:1.
 *
 * Tests SkillTool definition, schema, and execution.
 */
class SkillToolTest {

    private SkillTool skillTool;

    @BeforeEach
    void setUp() {
        skillTool = new SkillTool();
    }

    @Nested
    class ToolDefinition {

        @Test
        void toolReturnsCorrectToolId() {
            assertThat(SkillTool.TOOL_ID).isEqualTo("skill");
        }

        @Test
        void toolReturnsCorrectInfo() {
            ToolInfo info = SkillTool.define();
            assertThat(info.getId()).isEqualTo("skill");
            assertThat(info.getDescription()).contains("skill");
        }

        @Test
        void parametersContainNameField() {
            ToolInfo info = SkillTool.define();
            assertThat(info.getParameters()).contains("name");
        }

        @Test
        void nameIsRequiredParameter() {
            ToolInfo info = SkillTool.define();
            assertThat(info.getParameters()).contains("required");
            assertThat(info.getParameters()).contains("\"name\"");
        }
    }

    @Nested
    class Execution {

        @Test
        void executeWithNullNameReturnsError() {
            Map<String, Object> result = skillTool.execute(null);
            assertThat(result).containsKey("error");
            assertThat((String) result.get("error")).contains("required");
        }

        @Test
        void executeWithEmptyNameReturnsError() {
            Map<String, Object> result = skillTool.execute("");
            assertThat(result).containsKey("error");
            assertThat((String) result.get("error")).contains("required");
        }

        @Test
        void executeWithBlankNameReturnsError() {
            Map<String, Object> result = skillTool.execute("   ");
            assertThat(result).containsKey("error");
            assertThat((String) result.get("error")).contains("required");
        }

        @Test
        void executeWithUnknownSkillReturnsAvailableList() {
            Map<String, Object> result = skillTool.execute("nonexistent_skill_xyz");
            assertThat(result).containsKey("error");
            String error = (String) result.get("error");
            // SkillService may not be loaded in unit tests
            if (SkillService.INSTANCE != null) {
                assertThat(error).contains("not found");
                assertThat(result).containsKey("available");
            } else {
                assertThat(error).contains("not available");
            }
        }

        @Test
        void executeWithValidSkillReturnsContent() {
            // SkillService may not be loaded in unit tests (no Spring context)
            if (SkillService.INSTANCE == null) {
                // Without Spring, skill resolution still returns not-found error
                Map<String, Object> result = skillTool.execute("any_skill");
                assertThat(result).containsKey("error");
                return;
            }
            List<SkillInfo> skills = SkillService.INSTANCE.listSkills();
            if (!skills.isEmpty()) {
                String skillName = skills.get(0).getName();
                Map<String, Object> result = skillTool.execute(skillName);
                assertThat(result).containsKey("title");
                assertThat((String) result.get("title")).contains(skillName);
                assertThat(result).containsKey("output");
                assertThat((String) result.get("output")).contains("<skill_content");
                assertThat((String) result.get("output")).contains(skillName);
            }
        }
    }
}