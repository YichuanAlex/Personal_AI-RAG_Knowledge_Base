package com.winning.ihs.agentrt.tools.file;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

class FsPathFuzzyResolverTest {

    @TempDir
    Path tempDir;

    private ReadTool readTool;

    @BeforeEach
    void setUp() {
        readTool = new ReadTool();
    }

    @Nested
    class NormalizeForComparison {

        @Test
        void treatsAsciiAndCurlyQuotesAsEquivalent() {
            String ascii = "153_【病历质控】设想一下\"主观病例记录\"书写的质控工作如何来做.md";
            String curly = "153_【病历质控】设想一下\u201c主观病例记录\u201d书写的质控工作如何来做.md";
            assertThat(FsPathFuzzyResolver.normalizeForComparison(ascii))
                    .isEqualTo(FsPathFuzzyResolver.normalizeForComparison(curly));
        }

        @Test
        void treatsMissingFullwidthQuestionMarkAsEquivalent() {
            String without = "086_病案书写中的单项否决项目你了解吗.md";
            String withQ = "086_病案书写中的单项否决项目你了解吗\uFF1F.md";
            assertThat(FsPathFuzzyResolver.normalizeForComparison(without))
                    .isEqualTo(FsPathFuzzyResolver.normalizeForComparison(withQ));
        }
    }

    @Nested
    class ReadWithFuzzyFilename {

        @Test
        void resolvesAsciiQuotesToCurlyQuoteFilename() throws Exception {
            Path articles = tempDir.resolve("articles");
            Files.createDirectories(articles);
            String actualName = "153_【病历质控】设想一下\u201c主观病例记录\u201d书写的质控工作如何来做.md";
            Path actual = articles.resolve(actualName);
            Files.writeString(actual, "质控正文", StandardCharsets.UTF_8);

            String requested = articles.resolve(
                    "153_【病历质控】设想一下\"主观病例记录\"书写的质控工作如何来做.md").toString();
            Map<String, Object> result = readTool.read(requested, null);

            assertThat(result).doesNotContainKey("error");
            assertThat((String) result.get("content")).contains("质控正文");
            assertThat((String) result.get("path")).isEqualTo(actual.toString());
        }

        @Test
        void resolvesMissingFullwidthQuestionMark() throws Exception {
            Path articles = tempDir.resolve("articles");
            Files.createDirectories(articles);
            String actualName = "086_病案书写中的单项否决项目你了解吗\uFF1F.md";
            Path actual = articles.resolve(actualName);
            Files.writeString(actual, "否决项目", StandardCharsets.UTF_8);

            String requested = articles.resolve("086_病案书写中的单项否决项目你了解吗.md").toString();
            Map<String, Object> result = readTool.read(requested, null);

            assertThat(result).doesNotContainKey("error");
            assertThat((String) result.get("content")).contains("否决项目");
            assertThat((String) result.get("path")).isEqualTo(actual.toString());
        }

        @Test
        void stillRejectsAmbiguousNumericPrefix() throws Exception {
            Path articles = tempDir.resolve("articles");
            Files.createDirectories(articles);
            Files.writeString(articles.resolve("153_a.md"), "a", StandardCharsets.UTF_8);
            Files.writeString(articles.resolve("153_b.md"), "b", StandardCharsets.UTF_8);

            Map<String, Object> result = readTool.read(articles.resolve("153_wrong.md").toString(), null);

            assertThat(result.get("error")).isNotNull();
            assertThat((String) result.get("error")).contains("Not a file");
        }
    }
}
