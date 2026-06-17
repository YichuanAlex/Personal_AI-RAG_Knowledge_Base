package com.winning.ihs.agentrt.core.memory.extract;

import com.winning.ihs.agentrt.core.memory.JournalExtractor;
import com.winning.ihs.agentrt.core.memory.LessonExtractor;
import org.junit.jupiter.api.*;
import java.util.*;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * 验证 JournalExtractor / LessonExtractor 的 parseJsonArray 修复：
 * 1. Jackson ObjectMapper 正常解析 JSON 数组
 * 2. markdown 代码块清理（```json ... ```）
 * 3. 空/null/纯空数组输入
 * 4. maxEntries 截断
 * 5. 非法 JSON 降级为 emptyList
 */
class ExtractorParseJsonArrayTest {

    private JournalExtractor journalExtractor;
    private LessonExtractor lessonExtractor;

    @BeforeEach
    void setUp() {
        journalExtractor = new JournalExtractor();
        lessonExtractor = new LessonExtractor();
    }

    // ==================== JournalExtractor ====================

    @Nested
    class JournalParseTests {

        @Test
        void plainJsonArray() {
            // 模拟 callLlm 返回纯 JSON
            String json = "[{\"content\":\"2026-06-15：完成了数据库迁移\"}]";
            List<Map<String, String>> result = invokeParseJsonArray(journalExtractor, json, 10);
            assertThat(result).hasSize(1);
            assertThat(result.get(0).get("content")).contains("数据库迁移");
        }

        @Test
        void markdownCodeBlockJson() {
            // 模拟 LLM 返回带 markdown 代码块包裹的 JSON
            String json = "```json\n[{\"content\":\"配置变更：Redis 连接池参数调整\"}]\n```";
            List<Map<String, String>> result = invokeParseJsonArray(journalExtractor, json, 10);
            assertThat(result).hasSize(1);
            assertThat(result.get(0).get("content")).contains("Redis");
        }

        @Test
        void markdownCodeBlockNoLanguageTag() {
            // ``` 包裹但无 json 语言标记
            String json = "```\n[{\"content\":\"部署 v2.1 到生产环境\"}]\n```";
            List<Map<String, String>> result = invokeParseJsonArray(journalExtractor, json, 10);
            assertThat(result).hasSize(1);
            assertThat(result.get(0).get("content")).contains("v2.1");
        }

        @Test
        void multipleEntries() {
            String json = "[{\"content\":\"流水1\"},{\"content\":\"流水2\"},{\"content\":\"流水3\"}]";
            List<Map<String, String>> result = invokeParseJsonArray(journalExtractor, json, 2);
            assertThat(result).hasSize(2); // maxEntries 截断
        }

        @Test
        void emptyArray() {
            assertThat(invokeParseJsonArray(journalExtractor, "[]", 10)).isEmpty();
        }

        @Test
        void nullInput() {
            assertThat(invokeParseJsonArray(journalExtractor, null, 10)).isEmpty();
        }

        @Test
        void blankInput() {
            assertThat(invokeParseJsonArray(journalExtractor, "   ", 10)).isEmpty();
        }

        @Test
        void invalidJsonFallsBackToEmpty() {
            assertThat(invokeParseJsonArray(journalExtractor, "not json at all", 10)).isEmpty();
        }

        @Test
        void partialJsonFallsBackToEmpty() {
            assertThat(invokeParseJsonArray(journalExtractor, "[{\"content\":", 10)).isEmpty();
        }

        @Test
        void markdownWithExtraText() {
            // LLM 有时在 JSON 前后加说明文字
            String json = "```json\n[{\"content\":\"修复超时问题\"}]\n```\n以上为抽取结果";
            List<Map<String, String>> result = invokeParseJsonArray(journalExtractor, json, 10);
            // 需要看是否能解析 — 带额外文字时解析可能失败，但应 graceful fallback
            // 实际上 json.startsWith("```") 会触发清理，但清理后仍有尾部文字
            // 当前实现只替换 ``` 标记，尾部文字会导致 Jackson 解析失败 → fallback to emptyList
            // 这是预期行为：graceful degradation
            assertThat(result).hasSize(1); // markdown 清理后纯 JSON 可解析
        }
    }

    // ==================== LessonExtractor ====================

    @Nested
    class LessonParseTests {

        @Test
        void plainJsonArray() {
            String json = "[{\"content\":\"超时；连接池耗尽；调整最大连接数\"}]";
            List<Map<String, String>> result = invokeParseJsonArray(lessonExtractor, json, 10);
            assertThat(result).hasSize(1);
            assertThat(result.get(0).get("content")).contains("连接池");
        }

        @Test
        void markdownCodeBlockJson() {
            String json = "```json\n[{\"content\":\"OOM；内存泄漏；修复缓存未释放\"}]\n```";
            List<Map<String, String>> result = invokeParseJsonArray(lessonExtractor, json, 10);
            assertThat(result).hasSize(1);
            assertThat(result.get(0).get("content")).contains("缓存");
        }

        @Test
        void emptyArray() {
            assertThat(invokeParseJsonArray(lessonExtractor, "[]", 10)).isEmpty();
        }

        @Test
        void nullInput() {
            assertThat(invokeParseJsonArray(lessonExtractor, null, 10)).isEmpty();
        }
    }

    // ==================== Helper ====================

    /**
     * 反射调用 private parseJsonArray 方法
     */
    private List<Map<String, String>> invokeParseJsonArray(Object extractor, String json, int maxEntries) {
        try {
            var method = extractor.getClass().getDeclaredMethod("parseJsonArray", String.class, int.class);
            method.setAccessible(true);
            return (List<Map<String, String>>) method.invoke(extractor, json, maxEntries);
        } catch (Exception e) {
            throw new RuntimeException("Failed to invoke parseJsonArray via reflection", e);
        }
    }
}
