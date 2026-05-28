package com.winning.ihs.agentrt.core.skills;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;

import java.util.Arrays;
import java.util.Collections;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

@DisplayName("SkillMetadata")
class SkillMetadataTest {

    @Nested
    @DisplayName("默认值")
    class Defaults {

        @Test
        @DisplayName("全部默认值构建")
        void allDefaults() {
            SkillMetadata meta = SkillMetadata.builder().build();
            assertNull(meta.getCategory());
            assertNull(meta.getTrigger());
            assertEquals(Collections.emptyList(), meta.getTags());
            assertEquals(10, meta.getPriority());
            assertNull(meta.getModel());
            assertNull(meta.getModelFallback());
            assertEquals(Collections.emptyList(), meta.getModelCapability());
            assertEquals(Collections.emptyList(), meta.getRequiresMcp());
            assertEquals(Collections.emptyList(), meta.getRequiresSkill());
            assertFalse(meta.isHidden());
            assertEquals(Collections.emptyList(), meta.getAgents());
            assertNull(meta.getVersion());
            assertNull(meta.getSystemPrompt());
        }
    }

    @Nested
    @DisplayName("Builder 构建")
    class BuilderConstruction {

        @Test
        @DisplayName("全字段设置")
        void fullBuild() {
            List<String> tags = Arrays.asList("clinical", "mdt");
            List<String> caps = Arrays.asList("vision", "text");
            List<String> mcps = Arrays.asList("chromium-devtools");
            List<String> skills = Arrays.asList("search-web");
            List<String> agents = Arrays.asList("mdt", "general");

            SkillMetadata meta = SkillMetadata.builder()
                    .category("clinical")
                    .trigger("/mdt")
                    .tags(tags)
                    .priority(5)
                    .model("qwen-vl-max")
                    .modelFallback("qwen-vl-plus")
                    .modelCapability(caps)
                    .requiresMcp(mcps)
                    .requiresSkill(skills)
                    .hidden(true)
                    .agents(agents)
                    .version("1.2.0")
                    .build();

            assertEquals("clinical", meta.getCategory());
            assertEquals("/mdt", meta.getTrigger());
            assertEquals(tags, meta.getTags());
            assertEquals(5, meta.getPriority());
            assertEquals("qwen-vl-max", meta.getModel());
            assertEquals("qwen-vl-plus", meta.getModelFallback());
            assertEquals(caps, meta.getModelCapability());
            assertEquals(mcps, meta.getRequiresMcp());
            assertEquals(skills, meta.getRequiresSkill());
            assertTrue(meta.isHidden());
            assertEquals(agents, meta.getAgents());
            assertEquals("1.2.0", meta.getVersion());
            assertNull(meta.getSystemPrompt());
        }

        @Test
        @DisplayName("Builder 链式调用")
        void builderChaining() {
            SkillMetadata.Builder b = SkillMetadata.builder();
            assertSame(b, b.category("x"));
            assertSame(b, b.trigger("y"));
            assertSame(b, b.tags(Collections.emptyList()));
            assertSame(b, b.priority(1));
            assertSame(b, b.model("m"));
            assertSame(b, b.modelFallback("f"));
            assertSame(b, b.modelCapability(Collections.emptyList()));
            assertSame(b, b.requiresMcp(Collections.emptyList()));
            assertSame(b, b.requiresSkill(Collections.emptyList()));
            assertSame(b, b.hidden(true));
            assertSame(b, b.agents(Collections.emptyList()));
            assertSame(b, b.version("v"));
            assertSame(b, b.systemPrompt("sp"));
        }

        @Test
        @DisplayName("systemPrompt 设置和获取")
        void systemPromptField() {
            SkillMetadata meta = SkillMetadata.builder()
                    .systemPrompt("始终遵循临床诊疗规范")
                    .build();
            assertEquals("始终遵循临床诊疗规范", meta.getSystemPrompt());
        }
    }

    @Nested
    @DisplayName("不可变性")
    class Immutability {

        @Test
        @DisplayName("tags 列表不可修改")
        void tagsImmutable() {
            List<String> mutable = Arrays.asList("a", "b");
            SkillMetadata meta = SkillMetadata.builder().tags(mutable).build();

            List<String> tags = meta.getTags();
            assertThrows(UnsupportedOperationException.class, () -> tags.add("c"));
        }

        @Test
        @DisplayName("原始列表修改不影响 metadata")
        void originalListModificationSafe() {
            List<String> mutable = new java.util.ArrayList<>(Arrays.asList("a"));
            SkillMetadata meta = SkillMetadata.builder().tags(mutable).build();

            mutable.add("b");
            assertEquals(1, meta.getTags().size());
            assertEquals("a", meta.getTags().get(0));
        }

        @Test
        @DisplayName("null 列表转为 emptyList")
        void nullListBecomesEmpty() {
            SkillMetadata meta = SkillMetadata.builder()
                    .tags(null)
                    .modelCapability(null)
                    .requiresMcp(null)
                    .requiresSkill(null)
                    .agents(null)
                    .build();

            assertEquals(Collections.emptyList(), meta.getTags());
            assertEquals(Collections.emptyList(), meta.getModelCapability());
            assertEquals(Collections.emptyList(), meta.getRequiresMcp());
            assertEquals(Collections.emptyList(), meta.getRequiresSkill());
            assertEquals(Collections.emptyList(), meta.getAgents());
        }

        @Test
        @DisplayName("空列表不可修改")
        void emptyListImmutable() {
            SkillMetadata meta = SkillMetadata.builder().build();
            assertThrows(UnsupportedOperationException.class, () -> meta.getTags().add("x"));
            assertThrows(UnsupportedOperationException.class, () -> meta.getModelCapability().add("x"));
            assertThrows(UnsupportedOperationException.class, () -> meta.getRequiresMcp().add("x"));
            assertThrows(UnsupportedOperationException.class, () -> meta.getRequiresSkill().add("x"));
            assertThrows(UnsupportedOperationException.class, () -> meta.getAgents().add("x"));
        }
    }

    @Nested
    @DisplayName("toString")
    class ToString {

        @Test
        @DisplayName("包含核心字段")
        void toStringContainsFields() {
            SkillMetadata meta = SkillMetadata.builder()
                    .category("clinical")
                    .trigger("/mdt")
                    .hidden(true)
                    .version("1.0")
                    .build();

            String s = meta.toString();
            assertTrue(s.contains("clinical"));
            assertTrue(s.contains("/mdt"));
            assertTrue(s.contains("true"));
            assertTrue(s.contains("1.0"));
        }

        @Test
        @DisplayName("systemPrompt 显示为 present/null")
        void systemPromptToString() {
            SkillMetadata withSp = SkillMetadata.builder().systemPrompt("some prompt").build();
            assertTrue(withSp.toString().contains("systemPrompt=present"));

            SkillMetadata noSp = SkillMetadata.builder().build();
            assertTrue(noSp.toString().contains("systemPrompt=null"));
        }
    }
}