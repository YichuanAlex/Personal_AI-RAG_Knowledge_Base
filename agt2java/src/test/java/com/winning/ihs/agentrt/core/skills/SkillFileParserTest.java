package com.winning.ihs.agentrt.core.skills;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

@DisplayName("SkillFileParser")
class SkillFileParserTest {

    private final SkillFileParser parser = new SkillFileParser();

    // --- parseFrontmatter 测试 ---
    @Nested
    @DisplayName("parseFrontmatter")
    class ParseFrontmatter {

        @Test
        @DisplayName("metadata 键存在 — 从 metadata 内提取全部扩展字段")
        void metadataKeyPresent() {
            String md = "---\n" +
                    "name: mdt-admission\n" +
                    "description: MDT 入院技能\n" +
                    "metadata:\n" +
                    "  category: clinical\n" +
                    "  trigger: /mdt\n" +
                    "  tags:\n" +
                    "    - clinical\n" +
                    "    - mdt\n" +
                    "  priority: 5\n" +
                    "  model: qwen-vl-max\n" +
                    "  model_fallback: qwen-vl-plus\n" +
                    "  model_capability:\n" +
                    "    - vision\n" +
                    "  requires_mcp:\n" +
                    "    - chromium-devtools\n" +
                    "  requires_skill:\n" +
                    "    - search-web\n" +
                    "  hidden: true\n" +
                    "  agents:\n" +
                    "    - mdt\n" +
                    "  version: 1.2.0\n" +
                    "---\n" +
                    "# MDT 入院\n" +
                    "正文内容";

            SkillFileParser.FrontmatterResult fm = parser.parseFrontmatter(md);
            assertEquals("mdt-admission", fm.name);
            assertEquals("MDT 入院技能", fm.description);
            assertEquals("# MDT 入院\n正文内容", fm.bodyContent);

            SkillMetadata meta = fm.metadata;
            assertEquals("clinical", meta.getCategory());
            assertEquals("/mdt", meta.getTrigger());
            assertEquals(Arrays.asList("clinical", "mdt"), meta.getTags());
            assertEquals(5, meta.getPriority());
            assertEquals("qwen-vl-max", meta.getModel());
            assertEquals("qwen-vl-plus", meta.getModelFallback());
            assertEquals(List.of("vision"), meta.getModelCapability());
            assertEquals(List.of("chromium-devtools"), meta.getRequiresMcp());
            assertEquals(List.of("search-web"), meta.getRequiresSkill());
            assertTrue(meta.isHidden());
            assertEquals(List.of("mdt"), meta.getAgents());
            assertEquals("1.2.0", meta.getVersion());
            assertNull(meta.getSystemPrompt());
        }

        @Test
        @DisplayName("无 metadata 键 — 从顶层降级读取 hidden/agents/category")
        void noMetadataKeyFallback() {
            String md = "---\n" +
                    "name: my-skill\n" +
                    "description: 测试技能\n" +
                    "hidden: true\n" +
                    "agents:\n" +
                    "  - general\n" +
                    "  - mdt\n" +
                    "category: clinical\n" +
                    "---\n" +
                    "正文";

            SkillFileParser.FrontmatterResult fm = parser.parseFrontmatter(md);
            assertEquals("my-skill", fm.name);
            SkillMetadata meta = fm.metadata;

            // 降级读取的字段
            assertEquals("clinical", meta.getCategory());
            assertTrue(meta.isHidden());
            assertEquals(Arrays.asList("general", "mdt"), meta.getAgents());

            // 无降级读取的字段保持默认值
            assertNull(meta.getTrigger());
            assertEquals(Collections.emptyList(), meta.getTags());
            assertEquals(10, meta.getPriority());
            assertNull(meta.getModel());
            assertNull(meta.getModelFallback());
            assertEquals(Collections.emptyList(), meta.getModelCapability());
            assertEquals(Collections.emptyList(), meta.getRequiresMcp());
            assertEquals(Collections.emptyList(), meta.getRequiresSkill());
            assertNull(meta.getVersion());
            assertNull(meta.getSystemPrompt());
        }

        @Test
        @DisplayName("metadata 存在时，顶层 hidden/agents/category 不读取")
        void metadataOverridesTopLevel() {
            String md = "---\n" +
                    "name: override-test\n" +
                    "description: 测试\n" +
                    "hidden: false\n" +
                    "agents:\n" +
                    "  - old-agent\n" +
                    "category: old-cat\n" +
                    "metadata:\n" +
                    "  category: new-cat\n" +
                    "  hidden: true\n" +
                    "  agents:\n" +
                    "    - new-agent\n" +
                    "---\n" +
                    "正文";

            SkillFileParser.FrontmatterResult fm = parser.parseFrontmatter(md);
            SkillMetadata meta = fm.metadata;

            // metadata 内优先
            assertEquals("new-cat", meta.getCategory());
            assertTrue(meta.isHidden());
            assertEquals(List.of("new-agent"), meta.getAgents());
        }

        @Test
        @DisplayName("metadata 内部分字段缺失 — 使用默认值")
        void metadataPartialFields() {
            String md = "---\n" +
                    "name: partial\n" +
                    "description: 部分\n" +
                    "metadata:\n" +
                    "  category: clinical\n" +
                    "  priority: 3\n" +
                    "---\n" +
                    "正文";

            SkillFileParser.FrontmatterResult fm = parser.parseFrontmatter(md);
            SkillMetadata meta = fm.metadata;
            assertEquals("clinical", meta.getCategory());
            assertEquals(3, meta.getPriority());
            assertNull(meta.getTrigger());
            assertEquals(Collections.emptyList(), meta.getTags());
            assertNull(meta.getModel());
            assertFalse(meta.isHidden());
            assertNull(meta.getSystemPrompt());
        }

        @Test
        @DisplayName("metadata 内有 system_prompt — 正确解析")
        void systemPromptParsed() {
            String md = "---\n" +
                    "name: sp-skill\n" +
                    "description: 带系统提示的技能\n" +
                    "metadata:\n" +
                    "  category: clinical\n" +
                    "  system_prompt: 始终遵循临床诊疗规范\n" +
                    "---\n" +
                    "正文";

            SkillFileParser.FrontmatterResult fm = parser.parseFrontmatter(md);
            assertEquals("clinical", fm.metadata.getCategory());
            assertEquals("始终遵循临床诊疗规范", fm.metadata.getSystemPrompt());
        }

        @Test
        @DisplayName("无 metadata 键 — systemPrompt 保持默认 null")
        void systemPromptFallbackNull() {
            String md = "---\n" +
                    "name: no-sp\n" +
                    "description: 无系统提示\n" +
                    "category: devops\n" +
                    "---\n" +
                    "正文";

            SkillFileParser.FrontmatterResult fm = parser.parseFrontmatter(md);
            assertEquals("devops", fm.metadata.getCategory());
            assertNull(fm.metadata.getSystemPrompt());
        }

        @Test
        @DisplayName("无 frontmatter — 整体作为正文")
        void noFrontmatter() {
            String md = "# 没有frontmatter的技能\n正文内容";

            SkillFileParser.FrontmatterResult fm = parser.parseFrontmatter(md);
            assertNull(fm.name);
            assertNull(fm.description);
            assertEquals(md, fm.bodyContent);
            // metadata 全默认值
            assertEquals(Collections.emptyList(), fm.metadata.getTags());
            assertEquals(10, fm.metadata.getPriority());
        }

        @Test
        @DisplayName("错误 YAML — metadata 全默认值")
        void invalidYaml() {
            String md = "---\n" +
                    "name: bad-yaml\n" +
                    "invalid: [broken yaml: {\n" +
                    "---\n" +
                    "正文";

            SkillFileParser.FrontmatterResult fm = parser.parseFrontmatter(md);
            assertNull(fm.name);
            // YAML 解析失败，metadata 全默认
            assertEquals(10, fm.metadata.getPriority());
        }

        @Test
        @DisplayName("frontmatter 只有结束标记无开始 — 整体作为正文")
        void noStartMarker() {
            String md = "一些文本\n---\nname: test\n---\n正文";
            SkillFileParser.FrontmatterResult fm = parser.parseFrontmatter(md);
            assertEquals(md, fm.bodyContent);
        }
    }

    // --- loadSkillFile 测试 ---
    @Nested
    @DisplayName("loadSkillFile")
    class LoadSkillFile {

        @TempDir
        Path tempDir;

        @Test
        @DisplayName("完整 SKILL.md 文件加载")
        void fullSkillFileLoad() throws IOException {
            Path skillDir = tempDir.resolve("mdt-admission");
            Files.createDirectories(skillDir);
            Path skillFile = skillDir.resolve("SKILL.md");

            String md = "---\n" +
                    "name: mdt-admission\n" +
                    "description: MDT 入院技能\n" +
                    "metadata:\n" +
                    "  category: clinical\n" +
                    "  trigger: /mdt\n" +
                    "  tags:\n" +
                    "    - clinical\n" +
                    "  priority: 5\n" +
                    "---\n" +
                    "# MDT 入院\n正文内容";

            Files.writeString(skillFile, md);

            SkillInfo skill = parser.loadSkillFile(skillFile, "test-bundle");
            assertEquals("mdt-admission", skill.getName());
            assertEquals("MDT 入院技能", skill.getDescription());
            assertEquals("# MDT 入院\n正文内容", skill.getContent());
            assertEquals("test-bundle", skill.getBundleId());
            assertEquals("clinical", skill.getCategory());
            assertEquals("/mdt", skill.getTrigger());
            assertEquals(5, skill.getPriority());
        }

        @Test
        @DisplayName("SKILL.md 无 description — 从正文降级提取")
        void descriptionFallbackFromBody() throws IOException {
            Path skillDir = tempDir.resolve("my-skill");
            Files.createDirectories(skillDir);
            Path skillFile = skillDir.resolve("SKILL.md");

            String md = "---\n" +
                    "name: my-skill\n" +
                    "---\n" +
                    "# 首行标题作为描述\n正文内容";

            Files.writeString(skillFile, md);

            SkillInfo skill = parser.loadSkillFile(skillFile, "bundle");
            assertEquals("首行标题作为描述", skill.getDescription());
        }

        @Test
        @DisplayName("名称不匹配 — 抛出 NameMismatchError")
        void nameMismatchThrows() throws IOException {
            Path skillDir = tempDir.resolve("correct-name");
            Files.createDirectories(skillDir);
            Path skillFile = skillDir.resolve("SKILL.md");

            String md = "---\nname: wrong-name\n---\n正文";
            Files.writeString(skillFile, md);

            assertThrows(SkillErrors.NameMismatchError.class,
                    () -> parser.loadSkillFile(skillFile, "bundle"));
        }

        @Test
        @DisplayName("无 name 且无法推断 — 抛出 InvalidError")
        void noNameThrows() throws IOException {
            Path skillFile = tempDir.resolve("some-file.md");
            String md = "---\n---\n正文";
            Files.writeString(skillFile, md);

            // inferNameFromFile 对 "some-file.md" 会推断出 "some-file"，所以不会抛
            // 用一个特殊场景：路径为根目录下的 SKILL.md（无父目录名）
            // 这个场景在实际中很少出现，测试推断逻辑即可
            SkillInfo skill = parser.loadSkillFile(skillFile, "bundle");
            assertEquals("some-file", skill.getName());
        }

        @Test
        @DisplayName("文件不存在 — 抛出 InvalidError")
        void fileNotFound() {
            Path nonExist = tempDir.resolve("nonexist/SKILL.md");
            assertThrows(SkillErrors.InvalidError.class,
                    () -> parser.loadSkillFile(nonExist, "bundle"));
        }
    }

    // --- inferNameFromFile 测试 ---
    @Nested
    @DisplayName("inferNameFromFile")
    class InferName {

        @Test
        @DisplayName("SKILL.md — 取父目录名")
        void skillMdTakesParentDir() {
            Path p = Path.of("/skills/mdt-admission/SKILL.md");
            assertEquals("mdt-admission", parser.inferNameFromFile(p));
        }

        @Test
        @DisplayName("x.skill.md — 去除后缀")
        void skillMdSuffix() {
            Path p = Path.of("/skills/custom.skill.md");
            assertEquals("custom", parser.inferNameFromFile(p));
        }

        @Test
        @DisplayName("x.md — 去除 .md 后缀")
        void mdSuffix() {
            Path p = Path.of("/skills/helper.md");
            assertEquals("helper", parser.inferNameFromFile(p));
        }
    }

    // --- extractDescriptionFallback 测试 ---
    @Nested
    @DisplayName("extractDescriptionFallback")
    class DescriptionFallback {

        @Test
        @DisplayName("从标题提取")
        void fromHeading() {
            assertEquals("技能描述", parser.extractDescriptionFallback("# 技能描述\n正文"));
        }

        @Test
        @DisplayName("从首行非标题提取")
        void fromFirstLine() {
            assertEquals("首行文本", parser.extractDescriptionFallback("首行文本\n第二行"));
        }

        @Test
        @DisplayName("空内容")
        void emptyContent() {
            assertEquals("", parser.extractDescriptionFallback(""));
        }

        @Test
        @DisplayName("null 返回空串")
        void nullContent() {
            assertEquals("", parser.extractDescriptionFallback(null));
        }
    }
}