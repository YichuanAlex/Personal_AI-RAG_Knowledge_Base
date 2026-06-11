package com.winning.ihs.agentrt.core.permiss;

import com.winning.ihs.agentrt.core.permiss.Rule;
import com.winning.ihs.agentrt.core.permiss.Ruleset;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;

import java.util.Arrays;
import java.util.List;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Mirrors TS test/permission-task.test.ts 1:1.
 *
 * TS Permission.evaluate for permission.task tests evaluate() and disabled()
 * specifically for the "task" tool permission domain.
 *
 * Java adaptation: uses PermissEvaluate.evaluate() and PermissEvaluate.disabled()
 * directly, with helper methods to build Ruleset matching the TS test structures.
 *
 * NOTE: TS integration tests that load permissions from real config files
 * (using Instance.provide and Config.get) are not translated here because
 * Java Permiss.fromConfig(AgentRTProperties) requires Spring Boot context.
 * The pure-function tests (evaluate/disabled with hand-built rulesets) are
 * fully translated.
 */
class PermissionTaskTest {

    // ===== Helper: createRuleset mirroring TS createRuleset =====

    /** Build a Ruleset for "task" permission from a map of pattern -> action */
    static Ruleset createRuleset(String... patternActionPairs) {
        List<Rule> rules = new java.util.ArrayList<>();
        for (int i = 0; i < patternActionPairs.length; i += 2) {
            String pattern = patternActionPairs[i];
            String action = patternActionPairs[i + 1];
            rules.add(new Rule("task", pattern, action));
        }
        return new Ruleset(rules);
    }

    // ===== Permission.evaluate for permission.task =====

    @Nested
    class EvaluateForTask {

        @Test
        void returnsAskWhenNoMatchDefault() {
            // TS: "returns ask when no match (default)"
            assertThat(PermissEvaluate.evaluate("task", "code-reviewer", new Ruleset()).getAction())
                    .isEqualTo("ask");
        }

        @Test
        void returnsDenyForExplicitDeny() {
            // TS: "returns deny for explicit deny"
            Ruleset ruleset = createRuleset("code-reviewer", "deny");
            assertThat(PermissEvaluate.evaluate("task", "code-reviewer", ruleset).getAction())
                    .isEqualTo("deny");
        }

        @Test
        void returnsAllowForExplicitAllow() {
            // TS: "returns allow for explicit allow"
            Ruleset ruleset = createRuleset("code-reviewer", "allow");
            assertThat(PermissEvaluate.evaluate("task", "code-reviewer", ruleset).getAction())
                    .isEqualTo("allow");
        }

        @Test
        void returnsAskForExplicitAsk() {
            // TS: "returns ask for explicit ask"
            Ruleset ruleset = createRuleset("code-reviewer", "ask");
            assertThat(PermissEvaluate.evaluate("task", "code-reviewer", ruleset).getAction())
                    .isEqualTo("ask");
        }

        @Test
        void matchesWildcardPatternsWithDeny() {
            // TS: "matches wildcard patterns with deny"
            Ruleset ruleset = createRuleset("orchestrator-*", "deny");
            assertThat(PermissEvaluate.evaluate("task", "orchestrator-fast", ruleset).getAction())
                    .isEqualTo("deny");
            assertThat(PermissEvaluate.evaluate("task", "orchestrator-slow", ruleset).getAction())
                    .isEqualTo("deny");
            assertThat(PermissEvaluate.evaluate("task", "general", ruleset).getAction())
                    .isEqualTo("ask");
        }

        @Test
        void matchesWildcardPatternsWithAllow() {
            // TS: "matches wildcard patterns with allow"
            Ruleset ruleset = createRuleset("orchestrator-*", "allow");
            assertThat(PermissEvaluate.evaluate("task", "orchestrator-fast", ruleset).getAction())
                    .isEqualTo("allow");
            assertThat(PermissEvaluate.evaluate("task", "orchestrator-slow", ruleset).getAction())
                    .isEqualTo("allow");
        }

        @Test
        void matchesWildcardPatternsWithAsk() {
            // TS: "matches wildcard patterns with ask"
            Ruleset ruleset = createRuleset("orchestrator-*", "ask");
            assertThat(PermissEvaluate.evaluate("task", "orchestrator-fast", ruleset).getAction())
                    .isEqualTo("ask");
            Ruleset globalRuleset = createRuleset("*", "ask");
            assertThat(PermissEvaluate.evaluate("task", "code-reviewer", globalRuleset).getAction())
                    .isEqualTo("ask");
        }

        @Test
        void laterRulesTakePrecedenceLastMatchWins() {
            // TS: "later rules take precedence (last match wins)"
            Ruleset ruleset = createRuleset(
                    "orchestrator-*", "deny",
                    "orchestrator-fast", "allow"
            );
            assertThat(PermissEvaluate.evaluate("task", "orchestrator-fast", ruleset).getAction())
                    .isEqualTo("allow");
            assertThat(PermissEvaluate.evaluate("task", "orchestrator-slow", ruleset).getAction())
                    .isEqualTo("deny");
        }

        @Test
        void matchesGlobalWildcard() {
            // TS: "matches global wildcard"
            assertThat(PermissEvaluate.evaluate("task", "any-agent", createRuleset("*", "allow")).getAction())
                    .isEqualTo("allow");
            assertThat(PermissEvaluate.evaluate("task", "any-agent", createRuleset("*", "deny")).getAction())
                    .isEqualTo("deny");
            assertThat(PermissEvaluate.evaluate("task", "any-agent", createRuleset("*", "ask")).getAction())
                    .isEqualTo("ask");
        }
    }

    // ===== Permission.disabled for task tool =====

    @Nested
    class DisabledForTask {

        @Test
        void taskToolIsDisabledWhenGlobalDenyPatternExistsEvenWithSpecificAllows() {
            // TS: "task tool is disabled when global deny pattern exists (even with specific allows)"
            // When "*": "deny" exists, the task tool is disabled because disabled() only checks
            // for wildcard deny patterns — it doesn't consider that specific subagents might be allowed
            Ruleset ruleset = createRuleset(
                    "orchestrator-*", "allow",
                    "*", "deny"
            );
            Set<String> disabled = PermissEvaluate.disabled(Arrays.asList("task", "bash", "read"), ruleset);
            // The task tool IS disabled because there's a pattern: "*" with action: "deny"
            assertThat(disabled).contains("task");
        }

        @Test
        void taskToolIsDisabledWhenGlobalDenyPatternExistsEvenWithAskOverrides() {
            // TS: "task tool is disabled when global deny pattern exists (even with ask overrides)"
            Ruleset ruleset = createRuleset(
                    "orchestrator-*", "ask",
                    "*", "deny"
            );
            Set<String> disabled = PermissEvaluate.disabled(List.of("task"), ruleset);
            assertThat(disabled).contains("task");
        }

        @Test
        void taskToolIsDisabledWhenGlobalDenyPatternExists() {
            // TS: "task tool is disabled when global deny pattern exists"
            Ruleset ruleset = createRuleset("*", "deny");
            Set<String> disabled = PermissEvaluate.disabled(List.of("task"), ruleset);
            assertThat(disabled).contains("task");
        }

        @Test
        void taskToolIsNotDisabledWhenOnlySpecificPatternsAreDenied() {
            // TS: "task tool is NOT disabled when only specific patterns are denied (no wildcard)"
            // disabled() only disables tools when pattern: "*" && action: "deny"
            // Specific subagent denies don't disable the task tool
            Ruleset ruleset = createRuleset(
                    "orchestrator-*", "deny",
                    "general", "deny"
            );
            Set<String> disabled = PermissEvaluate.disabled(List.of("task"), ruleset);
            assertThat(disabled).doesNotContain("task");
        }

        @Test
        void taskToolIsEnabledWhenNoTaskRulesExist() {
            // TS: "task tool is enabled when no task rules exist (default ask)"
            Set<String> disabled = PermissEvaluate.disabled(List.of("task"), new Ruleset());
            assertThat(disabled).doesNotContain("task");
        }

        @Test
        void taskToolIsNotDisabledWhenLastWildcardPatternIsAllow() {
            // TS: "task tool is NOT disabled when last wildcard pattern is allow"
            // Last matching rule wins — if wildcard allow comes after wildcard deny, tool is enabled
            Ruleset ruleset = createRuleset(
                    "*", "deny",
                    "orchestrator-coder", "allow"
            );
            Set<String> disabled = PermissEvaluate.disabled(List.of("task"), ruleset);
            // disabled() checks if the last matching rule has pattern: "*" and action: "deny"
            // In this case, the last rule matching "task" permission has pattern "orchestrator-coder", not "*"
            assertThat(disabled).doesNotContain("task");
        }

        @Test
        void taskToolDisabledWhenGlobalDenyComesLastInConfig() {
            // TS: "task tool disabled when global deny comes last in config"
            Ruleset ruleset = createRuleset(
                    "general", "allow",
                    "code-reviewer", "allow",
                    "*", "deny"
            );
            // Last matching rule wins — "*" deny is last, so all agents are denied
            assertThat(PermissEvaluate.evaluate("task", "general", ruleset).getAction())
                    .isEqualTo("deny");
            assertThat(PermissEvaluate.evaluate("task", "code-reviewer", ruleset).getAction())
                    .isEqualTo("deny");
            assertThat(PermissEvaluate.evaluate("task", "unknown", ruleset).getAction())
                    .isEqualTo("deny");

            // Since "*": "deny" is the last rule, disabled() finds it and sees
            // pattern: "*" with action: "deny", so task is disabled
            Set<String> disabled = PermissEvaluate.disabled(List.of("task"), ruleset);
            assertThat(disabled).contains("task");
        }

        @Test
        void taskToolNotDisabledWhenSpecificAllowComesLastInConfig() {
            // TS: "task tool NOT disabled when specific allow comes last in config"
            Ruleset ruleset = createRuleset(
                    "*", "deny",
                    "general", "allow"
            );

            // Evaluate uses last-match — "general" allow comes after "*" deny
            assertThat(PermissEvaluate.evaluate("task", "general", ruleset).getAction())
                    .isEqualTo("allow");
            // Other agents still denied by the earlier "*" deny
            assertThat(PermissEvaluate.evaluate("task", "code-reviewer", ruleset).getAction())
                    .isEqualTo("deny");

            // disabled() checks if the last rule has pattern: "*" with action: "deny"
            // In this case, the last rule is {pattern: "general", action: "allow"}, not pattern: "*"
            // So the task tool is NOT disabled (even though most subagents are denied)
            Set<String> disabled = PermissEvaluate.disabled(List.of("task"), ruleset);
            assertThat(disabled).doesNotContain("task");
        }
    }

    // ===== Mixed permission config tests =====

    @Nested
    class MixedPermissionConfig {

        @Test
        void mixedPermissionConfigWithTaskAndOtherTools() {
            // TS: "mixed permission config with task and other tools"
            // Build ruleset with task rules + bash/edit rules
            List<Rule> rules = new java.util.ArrayList<>();
            // bash: allow all
            rules.add(new Rule("bash", "*", "allow"));
            // edit: ask all
            rules.add(new Rule("edit", "*", "ask"));
            // task: deny all except general
            rules.add(new Rule("task", "*", "deny"));
            rules.add(new Rule("task", "general", "allow"));
            Ruleset ruleset = new Ruleset(rules);

            // Verify task permissions
            assertThat(PermissEvaluate.evaluate("task", "general", ruleset).getAction())
                    .isEqualTo("allow");
            assertThat(PermissEvaluate.evaluate("task", "code-reviewer", ruleset).getAction())
                    .isEqualTo("deny");

            // Verify other tool permissions
            assertThat(PermissEvaluate.evaluate("bash", "*", ruleset).getAction())
                    .isEqualTo("allow");
            assertThat(PermissEvaluate.evaluate("edit", "*", ruleset).getAction())
                    .isEqualTo("ask");

            // Verify disabled tools
            Set<String> disabled = PermissEvaluate.disabled(Arrays.asList("bash", "edit", "task"), ruleset);
            assertThat(disabled).doesNotContain("bash");
            assertThat(disabled).doesNotContain("edit");
            // task is NOT disabled because disabled() uses last-match, and the last rule
            // matching "task" permission is {pattern: "general", action: "allow"}, not pattern: "*"
            assertThat(disabled).doesNotContain("task");
        }
    }
}