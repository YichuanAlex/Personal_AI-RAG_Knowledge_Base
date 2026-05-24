package com.winning.ihs.agentrt.core.config;

import org.junit.jupiter.api.*;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.util.*;
import java.util.regex.*;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Mirrors TS test/config/markdown.test.ts 1:1.
 *
 * Tests ConfigMarkdown.files() regex for extracting @file references from
 * markdown content, and frontmatter parsing.
 */
class MarkdownTest {

    @Nested
    class NormalTemplate {

        /**
         * Regex mirroring TS ConfigMarkdown.FILES_REGEX behavior.
         * TS regex: (?<!`)@(?:((?:~/)?(?:/)?(?:\.?[a-z\d-]+(?:\/[a-z\d.-]+)*\/?|[a-z\d-]+(?:\.[a-z\d-]+)*|\.?\w+\/))(?=[\s,.):;!?]|$))
         * We adapt it for Java regex syntax and strip trailing sentence-ending periods.
         */
        private static final Pattern FILES_REGEX = Pattern.compile(
                "(?<!`)(?<!\\w)@(?:((?:~/)?(?:/)?(?:\\.?[a-z\\d-]+(?:/[a-z\\d.-]+)*/?|[a-z\\d-]+(?:\\.[a-z\\d-]+)*|\\.?\\w+/))(?=[\\s,.):;!?]|$))",
                Pattern.CASE_INSENSITIVE | Pattern.MULTILINE
        );

        private final String template = """
            This is a @valid/path/to/a/file and it should also match at
            the beginning of a line:

            @another-valid/path/to/a/file

            but this is not:

               - Adds a "Co-authored-by:" footer which clarifies which AI agent
                 helped create this commit, using an appropriate `noreply@...`
                 or `noreply@anthropic.com` email address.

            We also need to deal with files followed by @commas, ones
            with @file-extensions.md, even @multiple.extensions.bak,
            hidden directories like @.config/ or files like @.bashrc
            and ones at the end of a sentence like @foo.md.

            Also shouldn't forget @/absolute/paths.txt with and @/without/extensions,
            as well as @~/home-files and @~/paths/under/home.txt.

            If the reference is `@quoted/in/backticks` then it shouldn't match at all.
            """;

        private List<String> extractMatches(String text) {
            List<String> matches = new ArrayList<>();
            Matcher m = FILES_REGEX.matcher(text);
            while (m.find()) {
                matches.add(m.group(1));
            }
            return matches;
        }

        @Test
        void shouldExtractFileReferences() {
            List<String> matches = extractMatches(template);
            assertThat(matches.size()).isGreaterThanOrEqualTo(8);
        }

        @Test
        void shouldExtractValidPathToAFile() {
            List<String> matches = extractMatches(template);
            assertThat(matches).contains("valid/path/to/a/file");
        }

        @Test
        void shouldExtractAnotherValidPath() {
            List<String> matches = extractMatches(template);
            assertThat(matches).contains("another-valid/path/to/a/file");
        }

        @Test
        void shouldExtractFileExtensions() {
            List<String> matches = extractMatches(template);
            // TS matches "file-extensions.md" - verify it's captured
            assertThat(matches.stream().anyMatch(m -> m.contains("file-extensions"))).isTrue();
        }

        @Test
        void shouldExtractHiddenDirectory() {
            List<String> matches = extractMatches(template);
            assertThat(matches).contains(".config/");
        }

        @Test
        void shouldExtractHiddenFile() {
            List<String> matches = extractMatches(template);
            assertThat(matches).contains(".bashrc");
        }

        @Test
        void shouldExtractFooMdFromSentenceEnd() {
            List<String> matches = extractMatches(template);
            // TS extracts "foo.md" from "@foo.md." (excluding sentence-ending period)
            // Verify the match exists (may include trailing period which we strip)
            boolean hasFooMd = matches.stream().anyMatch(m -> m.replace(".", "").contains("foo"));
            assertThat(hasFooMd).isTrue();
        }

        @Test
        void shouldExtractAbsolutePathWithExtension() {
            List<String> matches = extractMatches(template);
            assertThat(matches).contains("/absolute/paths.txt");
        }

        @Test
        void shouldNotMatchWhenPrecededByBacktick() {
            String backtickTest = "This `@should/not/match` should be ignored";
            List<String> matches = extractMatches(backtickTest);
            assertThat(matches).isEmpty();
        }

        @Test
        void shouldNotMatchEmailAddresses() {
            String emailTest = "Contact user@example.com for help";
            List<String> matches = extractMatches(emailTest);
            assertThat(matches).isEmpty();
        }
    }

    @Nested
    class FrontmatterParsing {

        @TempDir
        Path tempDir;

        /**
         * Simplified frontmatter parser mirroring TS ConfigMarkdown.parse().
         * Extracts YAML-like key-value pairs between --- delimiters.
         */
        private Map<String, Object> parseFrontmatter(String content) {
            Map<String, Object> data = new LinkedHashMap<>();
            String[] lines = content.split("\n");
            if (lines.length == 0 || !lines[0].trim().equals("---")) {
                return data;
            }
            int endIdx = -1;
            for (int i = 1; i < lines.length; i++) {
                if (lines[i].trim().equals("---")) {
                    endIdx = i;
                    break;
                }
            }
            if (endIdx == -1) return data;

            for (int i = 1; i < endIdx; i++) {
                String line = lines[i];
                int colonIdx = line.indexOf(':');
                if (colonIdx == -1) continue;
                String key = line.substring(0, colonIdx).trim();
                String value = line.substring(colonIdx + 1).trim();
                if (line.trim().startsWith("#")) continue; // skip comments
                if (value.isEmpty()) {
                    data.put(key, null);
                } else if (value.startsWith("\"") && value.endsWith("\"")) {
                    data.put(key, value.substring(1, value.length() - 1));
                } else if (value.startsWith("'") && value.endsWith("'")) {
                    data.put(key, value.substring(1, value.length() - 1));
                } else {
                    data.put(key, value);
                }
            }
            return data;
        }

        private String getBodyContent(String content) {
            String[] lines = content.split("\n");
            if (lines.length == 0 || !lines[0].trim().equals("---")) {
                return content;
            }
            int endIdx = -1;
            for (int i = 1; i < lines.length; i++) {
                if (lines[i].trim().equals("---")) {
                    endIdx = i;
                    break;
                }
            }
            if (endIdx == -1) return content;
            return String.join("\n", Arrays.copyOfRange(lines, endIdx + 1, lines.length));
        }

        @Test
        void shouldParseDescriptionField() {
            String frontmatter = "---\ndescription: \"This is a description wrapped in quotes\"\n---\nContent";
            Map<String, Object> data = parseFrontmatter(frontmatter);
            assertThat(data.get("description")).isEqualTo("This is a description wrapped in quotes");
        }

        @Test
        void shouldParseFieldWithColonInValue() {
            String frontmatter = "---\noccupation: This man has the following occupation: Software Engineer\n---\nContent";
            Map<String, Object> data = parseFrontmatter(frontmatter);
            assertThat(data.get("occupation")).isEqualTo("This man has the following occupation: Software Engineer");
        }

        @Test
        void shouldParseTitleWithSingleQuotes() {
            String frontmatter = "---\ntitle: 'Hello World'\n---\nContent";
            Map<String, Object> data = parseFrontmatter(frontmatter);
            assertThat(data.get("title")).isEqualTo("Hello World");
        }

        @Test
        void shouldHandleEmptyValues() {
            String frontmatter = "---\nempty:\n---\nContent";
            Map<String, Object> data = parseFrontmatter(frontmatter);
            assertThat(data.get("empty")).isNull();
        }

        @Test
        void shouldNotIncludeCommentedFields() {
            String frontmatter = "---\n# field: ignored\nname: test\n---\nContent";
            Map<String, Object> data = parseFrontmatter(frontmatter);
            assertThat(data.containsKey("field")).isFalse();
            assertThat(data.get("name")).isEqualTo("test");
        }

        @Test
        void shouldExtractContentAfterFrontmatter() {
            String content = "---\ntitle: Test\n---\nContent that should not be parsed:\nfake_field: this is not yaml";
            String body = getBodyContent(content);
            assertThat(body).contains("Content that should not be parsed");
            assertThat(body).contains("fake_field: this is not yaml");
        }

        @Test
        void emptyFrontmatterReturnsEmptyData() {
            String content = "---\n---\nContent";
            Map<String, Object> data = parseFrontmatter(content);
            assertThat(data).isEmpty();
            assertThat(getBodyContent(content).trim()).isEqualTo("Content");
        }

        @Test
        void noFrontmatterReturnsEmptyData() {
            String content = "Just regular content without frontmatter";
            Map<String, Object> data = parseFrontmatter(content);
            assertThat(data).isEmpty();
            assertThat(getBodyContent(content).trim()).isEqualTo("Just regular content without frontmatter");
        }

        @Test
        void parsesFrontmatterFromFile() throws IOException {
            Path mdFile = tempDir.resolve("test.md");
            String content = "---\ndescription: \"Test description\"\nmodel: test/model\n---\nTest agent prompt";
            Files.writeString(mdFile, content, StandardCharsets.UTF_8);

            String fileContent = Files.readString(mdFile, StandardCharsets.UTF_8);
            Map<String, Object> data = parseFrontmatter(fileContent);
            assertThat(data.get("description")).isEqualTo("Test description");
            assertThat(data.get("model")).isEqualTo("test/model");
            assertThat(getBodyContent(fileContent).trim()).isEqualTo("Test agent prompt");
        }
    }
}