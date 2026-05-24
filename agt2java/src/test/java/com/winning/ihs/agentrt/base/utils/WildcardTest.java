package com.winning.ihs.agentrt.base.utils;

import org.junit.jupiter.api.Test;

import java.util.LinkedHashMap;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Mirrors TS test/util/wildcard.test.ts 1:1.
 *
 * NOTE: Java Wildcard.all() returns Object (not String), and
 * allStructured() takes Wildcard.StructuredInput (not raw head/tail args).
 * Maps are Map<String, Object>.
 */
class WildcardTest {

    @Test
    void matchHandlesGlobTokens() {
        assertThat(Wildcard.match("file1.txt", "file?.txt")).isTrue();
        assertThat(Wildcard.match("file12.txt", "file?.txt")).isFalse();
        assertThat(Wildcard.match("foo+bar", "foo+bar")).isTrue();
    }

    @Test
    void matchWithTrailingSpacePlusWildcardMatchesCommandWithOrWithoutArgs() {
        // "ls *" should match "ls" (no args) and "ls -la" (with args)
        assertThat(Wildcard.match("ls", "ls *")).isTrue();
        assertThat(Wildcard.match("ls -la", "ls *")).isTrue();
        assertThat(Wildcard.match("ls foo bar", "ls *")).isTrue();

        // "ls*" (no space) should match "ls" and "lstmeval"
        assertThat(Wildcard.match("ls", "ls*")).isTrue();
        assertThat(Wildcard.match("lstmeval", "ls*")).isTrue();

        // "ls *" (with space) should NOT match "lstmeval"
        assertThat(Wildcard.match("lstmeval", "ls *")).isFalse();

        // multi-word commands
        assertThat(Wildcard.match("git status", "git *")).isTrue();
        assertThat(Wildcard.match("git", "git *")).isTrue();
        assertThat(Wildcard.match("git commit -m foo", "git *")).isTrue();
    }

    @Test
    void allPicksTheMostSpecificPattern() {
        Map<String, Object> rules = new LinkedHashMap<>();
        rules.put("*", "deny");
        rules.put("git *", "ask");
        rules.put("git status", "allow");

        assertThat(Wildcard.all("git status", rules)).isEqualTo("allow");
        assertThat(Wildcard.all("git log", rules)).isEqualTo("ask");
        assertThat(Wildcard.all("echo hi", rules)).isEqualTo("deny");
    }

    @Test
    void allStructuredMatchesCommandSequences() {
        Map<String, Object> rules = new LinkedHashMap<>();
        rules.put("git *", "ask");
        rules.put("git status*", "allow");

        assertThat(Wildcard.allStructured(
                new Wildcard.StructuredInput("git", new String[]{"status", "--short"}), rules))
                .isEqualTo("allow");

        Map<String, Object> npmRules = new LinkedHashMap<>();
        npmRules.put("npm run *", "allow");
        assertThat(Wildcard.allStructured(
                new Wildcard.StructuredInput("npm", new String[]{"run", "build", "--watch"}), npmRules))
                .isEqualTo("allow");

        assertThat(Wildcard.allStructured(
                new Wildcard.StructuredInput("ls", new String[]{"-la"}), rules))
                .isNull();
    }

    @Test
    void allStructuredPrioritizesFlagSpecificPatterns() {
        Map<String, Object> rules = new LinkedHashMap<>();
        rules.put("find *", "allow");
        rules.put("find * -delete*", "ask");
        rules.put("sort*", "allow");
        rules.put("sort -o *", "ask");

        assertThat(Wildcard.allStructured(
                new Wildcard.StructuredInput("find", new String[]{"src", "-delete"}), rules))
                .isEqualTo("ask");
        assertThat(Wildcard.allStructured(
                new Wildcard.StructuredInput("find", new String[]{"src", "-print"}), rules))
                .isEqualTo("allow");
        assertThat(Wildcard.allStructured(
                new Wildcard.StructuredInput("sort", new String[]{"-o", "out.txt"}), rules))
                .isEqualTo("ask");
        assertThat(Wildcard.allStructured(
                new Wildcard.StructuredInput("sort", new String[]{"--reverse"}), rules))
                .isEqualTo("allow");
    }

    @Test
    void allStructuredHandlesSedFlags() {
        Map<String, Object> rules = new LinkedHashMap<>();
        rules.put("sed * -i*", "ask");
        rules.put("sed -n*", "allow");

        assertThat(Wildcard.allStructured(
                new Wildcard.StructuredInput("sed", new String[]{"-i", "file"}), rules))
                .isEqualTo("ask");
        assertThat(Wildcard.allStructured(
                new Wildcard.StructuredInput("sed", new String[]{"-i.bak", "file"}), rules))
                .isEqualTo("ask");
        assertThat(Wildcard.allStructured(
                new Wildcard.StructuredInput("sed", new String[]{"-n", "1p", "file"}), rules))
                .isEqualTo("allow");
        assertThat(Wildcard.allStructured(
                new Wildcard.StructuredInput("sed", new String[]{"-i", "-n", "/./p", "myfile.txt"}), rules))
                .isEqualTo("ask");
    }
}