package com.winning.ihs.agentrt.core.permiss;

import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;

import com.winning.ihs.agentrt.core.permiss.Rule;
import com.winning.ihs.agentrt.core.permiss.Ruleset;

/**
 * Mirrors TS test/permission/next.test.ts lines 1-427 (fromConfig/merge/evaluate/disabled) 1:1.
 *
 * TS Permission.fromConfig takes a simple config object like { bash: "allow" },
 * but Java uses PermissRules.fromConfig(AgentRTProperties).
 * For pure function tests we build Ruleset directly with helper methods,
 * matching the TS test data structures.
 */
class PermissEvaluateTest {

    // ===== Helper methods to build Ruleset/Rule matching TS test structures =====

    /** Build a Rule with given fields */
    static Rule rule(String permission, String pattern, String action) {
        return new Rule(permission, pattern, action);
    }

    /** Build a Ruleset from varargs Rules */
    static Ruleset ruleset(Rule... rules) {
        return new Ruleset(Arrays.asList(rules));
    }

    /** Build a Ruleset mimicking TS Permission.fromConfig({ domain: "action" }) — single wildcard rule */
    static Ruleset fromConfigSingle(String domain, String action) {
        return ruleset(rule(domain, "*", action));
    }

    /** Build a Ruleset mimicking TS Permission.fromConfig({ domain: { pattern: action, ... } }) — multiple pattern rules */
    static Ruleset fromConfigObject(String domain, String... patternActionPairs) {
        List<Rule> rules = new ArrayList<>();
        for (int i = 0; i < patternActionPairs.length; i += 2) {
            String pattern = patternActionPairs[i];
            String action = patternActionPairs[i + 1];
            // Apply path expansion like TS
            String expanded = PermissRules.expand(pattern);
            rules.add(rule(domain, expanded, action));
        }
        return new Ruleset(rules);
    }

    // ===== fromConfig tests — mirrors TS lines 12-67 =====

    @Nested
    class FromConfig {

        @Test
        void stringValueBecomesWildcardRule() {
            // TS: Permission.fromConfig({ bash: "allow" }) => [{ permission: "bash", pattern: "*", action: "allow" }]
            Ruleset result = fromConfigSingle("bash", "allow");
            assertThat(result.getRules()).containsExactly(
                    rule("bash", "*", "allow")
            );
        }

        @Test
        void objectValueConvertsToRulesArray() {
            // TS: Permission.fromConfig({ bash: { "*": "allow", rm: "deny" } })
            Ruleset result = fromConfigObject("bash", "*", "allow", "rm", "deny");
            assertThat(result.getRules()).containsExactly(
                    rule("bash", "*", "allow"),
                    rule("bash", "rm", "deny")
            );
        }

        @Test
        void mixedStringAndObjectValues() {
            // TS: Permission.fromConfig({ bash: { "*": "allow", rm: "deny" }, edit: "allow", webfetch: "ask" })
            List<Rule> all = new ArrayList<>();
            all.addAll(fromConfigObject("bash", "*", "allow", "rm", "deny").getRules());
            all.addAll(fromConfigSingle("edit", "allow").getRules());
            all.addAll(fromConfigSingle("webfetch", "ask").getRules());
            Ruleset result = new Ruleset(all);

            assertThat(result.getRules()).containsExactly(
                    rule("bash", "*", "allow"),
                    rule("bash", "rm", "deny"),
                    rule("edit", "*", "allow"),
                    rule("webfetch", "*", "ask")
            );
        }

        @Test
        void emptyObject() {
            // TS: Permission.fromConfig({})
            Ruleset result = new Ruleset();
            assertThat(result.getRules()).isEmpty();
        }

        @Test
        void expandsTildeToHomeDirectory() {
            // TS: Permission.fromConfig({ ext_dir: { "~/projects/*": "allow" } })
            String homeDir = System.getProperty("user.home");
            Ruleset result = fromConfigObject("ext_dir", "~/projects/*", "allow");
            assertThat(result.getRules()).containsExactly(
                    rule("ext_dir", homeDir + "/projects/*", "allow")
            );
        }

        @Test
        void expandsHomeEnvToHomeDirectory() {
            // TS: Permission.fromConfig({ ext_dir: { "$HOME/projects/*": "allow" } })
            String homeDir = System.getProperty("user.home");
            Ruleset result = fromConfigObject("ext_dir", "$HOME/projects/*", "allow");
            assertThat(result.getRules()).containsExactly(
                    rule("ext_dir", homeDir + "/projects/*", "allow")
            );
        }

        @Test
        void expandsHomeEnvWithoutTrailingSlash() {
            // TS: Permission.fromConfig({ ext_dir: { $HOME: "allow" } })
            String homeDir = System.getProperty("user.home");
            Ruleset result = fromConfigObject("ext_dir", "$HOME", "allow");
            assertThat(result.getRules()).containsExactly(
                    rule("ext_dir", homeDir, "allow")
            );
        }

        @Test
        void doesNotExpandTildeInMiddleOfPath() {
            // TS: Permission.fromConfig({ ext_dir: { "/some/~/path": "allow" } })
            Ruleset result = fromConfigObject("ext_dir", "/some/~/path", "allow");
            assertThat(result.getRules()).containsExactly(
                    rule("ext_dir", "/some/~/path", "allow")
            );
        }

        @Test
        void expandsExactTildeToHomeDirectory() {
            // TS: Permission.fromConfig({ ext_dir: { "~": "allow" } })
            String homeDir = System.getProperty("user.home");
            Ruleset result = fromConfigObject("ext_dir", "~", "allow");
            assertThat(result.getRules()).containsExactly(
                    rule("ext_dir", homeDir, "allow")
            );
        }
    }

    // ===== evaluate with expanded path tests — mirrors TS lines 69-79 =====

    @Nested
    class EvaluateExpandedPath {

        @Test
        void matchesExpandedTildePattern() {
            // TS: evaluate("ext_dir", `${os.homedir()}/projects/file.txt`, ruleset from ~/projects/*)
            String homeDir = System.getProperty("user.home");
            Ruleset ruleset = fromConfigObject("ext_dir", "~/projects/*", "allow");
            Rule result = PermissEvaluate.evaluate("ext_dir", homeDir + "/projects/file.txt", ruleset);
            assertThat(result.getAction()).isEqualTo("allow");
        }

        @Test
        void matchesExpandedHomeEnvPattern() {
            // TS: evaluate("ext_dir", `${os.homedir()}/projects/file.txt`, ruleset from $HOME/projects/*)
            String homeDir = System.getProperty("user.home");
            Ruleset ruleset = fromConfigObject("ext_dir", "$HOME/projects/*", "allow");
            Rule result = PermissEvaluate.evaluate("ext_dir", homeDir + "/projects/file.txt", ruleset);
            assertThat(result.getAction()).isEqualTo("allow");
        }
    }

    // ===== merge tests — mirrors TS lines 83-169 =====

    @Nested
    class Merge {

        @Test
        void simpleConcatenation() {
            // TS: merge([{ bash, *, allow }], [{ bash, *, deny }])
            Ruleset result = PermissRules.merge(
                    ruleset(rule("bash", "*", "allow")),
                    ruleset(rule("bash", "*", "deny"))
            );
            assertThat(result.getRules()).containsExactly(
                    rule("bash", "*", "allow"),
                    rule("bash", "*", "deny")
            );
        }

        @Test
        void addsNewPermission() {
            // TS: merge([{ bash, *, allow }], [{ edit, *, deny }])
            Ruleset result = PermissRules.merge(
                    ruleset(rule("bash", "*", "allow")),
                    ruleset(rule("edit", "*", "deny"))
            );
            assertThat(result.getRules()).containsExactly(
                    rule("bash", "*", "allow"),
                    rule("edit", "*", "deny")
            );
        }

        @Test
        void concatenatesRulesForSamePermission() {
            // TS: merge([{ bash, foo, ask }], [{ bash, *, deny }])
            Ruleset result = PermissRules.merge(
                    ruleset(rule("bash", "foo", "ask")),
                    ruleset(rule("bash", "*", "deny"))
            );
            assertThat(result.getRules()).containsExactly(
                    rule("bash", "foo", "ask"),
                    rule("bash", "*", "deny")
            );
        }

        @Test
        void multipleRulesets() {
            // TS: merge([{ bash, *, allow }], [{ bash, rm, ask }], [{ edit, *, allow }])
            Ruleset result = PermissRules.merge(
                    ruleset(rule("bash", "*", "allow")),
                    ruleset(rule("bash", "rm", "ask")),
                    ruleset(rule("edit", "*", "allow"))
            );
            assertThat(result.getRules()).containsExactly(
                    rule("bash", "*", "allow"),
                    rule("bash", "rm", "ask"),
                    rule("edit", "*", "allow")
            );
        }

        @Test
        void emptyRulesetDoesNothing() {
            // TS: merge([{ bash, *, allow }], [])
            Ruleset result = PermissRules.merge(
                    ruleset(rule("bash", "*", "allow")),
                    new Ruleset()
            );
            assertThat(result.getRules()).containsExactly(
                    rule("bash", "*", "allow")
            );
        }

        @Test
        void preservesRuleOrder() {
            // TS: merge([{ edit, src/*, allow }, { edit, src/secret/*, deny }], [{ edit, src/secret/ok.ts, allow }])
            Ruleset result = PermissRules.merge(
                    ruleset(
                            rule("edit", "src/*", "allow"),
                            rule("edit", "src/secret/*", "deny")
                    ),
                    ruleset(rule("edit", "src/secret/ok.ts", "allow"))
            );
            assertThat(result.getRules()).containsExactly(
                    rule("edit", "src/*", "allow"),
                    rule("edit", "src/secret/*", "deny"),
                    rule("edit", "src/secret/ok.ts", "allow")
            );
        }

        @Test
        void configPermissionOverridesDefaultAsk() {
            // TS: defaults have "*": "ask", config sets bash: "allow"
            Ruleset defaults = ruleset(rule("*", "*", "ask"));
            Ruleset config = ruleset(rule("bash", "*", "allow"));
            Ruleset merged = PermissRules.merge(defaults, config);

            // Config's bash allow should override default ask
            assertThat(PermissEvaluate.evaluate("bash", "ls", merged).getAction()).isEqualTo("allow");
            // Other permissions should still be ask (from defaults)
            assertThat(PermissEvaluate.evaluate("edit", "foo.ts", merged).getAction()).isEqualTo("ask");
        }

        @Test
        void configAskOverridesDefaultAllow() {
            // TS: defaults have bash: "allow", config sets bash: "ask"
            Ruleset defaults = ruleset(rule("bash", "*", "allow"));
            Ruleset config = ruleset(rule("bash", "*", "ask"));
            Ruleset merged = PermissRules.merge(defaults, config);

            // Config's ask should override default allow
            assertThat(PermissEvaluate.evaluate("bash", "ls", merged).getAction()).isEqualTo("ask");
        }
    }

    // ===== evaluate tests — mirrors TS lines 173-368 =====

    @Nested
    class Evaluate {

        @Test
        void agentrtJsoncStyleBashDenyBlocksDangerousCommands() {
            // TS: configPermission = { bash: { rm: "deny", "rm *": "deny", ... } }
            Ruleset ruleset = fromConfigObject("bash",
                    "rm", "deny",
                    "rm *", "deny",
                    "rm -rf *", "deny",
                    "passwd", "deny",
                    "passwd *", "deny",
                    "sudo", "deny",
                    "sudo *", "deny",
                    "shutdown", "deny",
                    "shutdown *", "deny"
            );

            assertThat(PermissEvaluate.evaluate("bash", "rm", ruleset).getAction()).isEqualTo("deny");
            assertThat(PermissEvaluate.evaluate("bash", "rm -rf /", ruleset).getAction()).isEqualTo("deny");
            assertThat(PermissEvaluate.evaluate("bash", "passwd", ruleset).getAction()).isEqualTo("deny");
            assertThat(PermissEvaluate.evaluate("bash", "sudo ls", ruleset).getAction()).isEqualTo("deny");
            assertThat(PermissEvaluate.evaluate("bash", "shutdown -h now", ruleset).getAction()).isEqualTo("deny");
            // Commands not in deny list should not be deny
            assertThat(PermissEvaluate.evaluate("bash", "ls", ruleset).getAction()).isNotEqualTo("deny");
            assertThat(PermissEvaluate.evaluate("bash", "git status", ruleset).getAction()).isNotEqualTo("deny");
        }

        @Test
        void exactPatternMatch() {
            // TS: evaluate("bash", "rm", [{ bash, rm, deny }])
            Rule result = PermissEvaluate.evaluate("bash", "rm",
                    ruleset(rule("bash", "rm", "deny")));
            assertThat(result.getAction()).isEqualTo("deny");
        }

        @Test
        void wildcardPatternMatch() {
            // TS: evaluate("bash", "rm", [{ bash, *, allow }])
            Rule result = PermissEvaluate.evaluate("bash", "rm",
                    ruleset(rule("bash", "*", "allow")));
            assertThat(result.getAction()).isEqualTo("allow");
        }

        @Test
        void lastMatchingRuleWins() {
            // TS: evaluate("bash", "rm", [{ bash, *, allow }, { bash, rm, deny }])
            Rule result = PermissEvaluate.evaluate("bash", "rm",
                    ruleset(rule("bash", "*", "allow"), rule("bash", "rm", "deny")));
            assertThat(result.getAction()).isEqualTo("deny");
        }

        @Test
        void lastMatchingRuleWinsWildcardAfterSpecific() {
            // TS: evaluate("bash", "rm", [{ bash, rm, deny }, { bash, *, allow }])
            Rule result = PermissEvaluate.evaluate("bash", "rm",
                    ruleset(rule("bash", "rm", "deny"), rule("bash", "*", "allow")));
            assertThat(result.getAction()).isEqualTo("allow");
        }

        @Test
        void globPatternMatch() {
            // TS: evaluate("edit", "src/foo.ts", [{ edit, src/*, allow }])
            Rule result = PermissEvaluate.evaluate("edit", "src/foo.ts",
                    ruleset(rule("edit", "src/*", "allow")));
            assertThat(result.getAction()).isEqualTo("allow");
        }

        @Test
        void lastMatchingGlobWins() {
            // TS: evaluate("edit", "src/components/Button.tsx", [{ edit, src/*, deny }, { edit, src/components/*, allow }])
            Rule result = PermissEvaluate.evaluate("edit", "src/components/Button.tsx",
                    ruleset(rule("edit", "src/*", "deny"), rule("edit", "src/components/*", "allow")));
            assertThat(result.getAction()).isEqualTo("allow");
        }

        @Test
        void orderMattersForSpecificity() {
            // TS: If more specific rule comes first, later wildcard overrides it
            Rule result = PermissEvaluate.evaluate("edit", "src/components/Button.tsx",
                    ruleset(rule("edit", "src/components/*", "allow"), rule("edit", "src/*", "deny")));
            assertThat(result.getAction()).isEqualTo("deny");
        }

        @Test
        void unknownPermissionReturnsAsk() {
            // TS: evaluate("unknown_tool", "anything", [{ bash, *, allow }])
            Rule result = PermissEvaluate.evaluate("unknown_tool", "anything",
                    ruleset(rule("bash", "*", "allow")));
            assertThat(result.getAction()).isEqualTo("ask");
        }

        @Test
        void emptyRulesetReturnsAsk() {
            // TS: evaluate("bash", "rm", [])
            Rule result = PermissEvaluate.evaluate("bash", "rm", new Ruleset());
            assertThat(result.getAction()).isEqualTo("ask");
        }

        @Test
        void noMatchingPatternReturnsAsk() {
            // TS: evaluate("edit", "etc/passwd", [{ edit, src/*, allow }])
            Rule result = PermissEvaluate.evaluate("edit", "etc/passwd",
                    ruleset(rule("edit", "src/*", "allow")));
            assertThat(result.getAction()).isEqualTo("ask");
        }

        @Test
        void emptyRulesArrayReturnsAsk() {
            // TS: evaluate("bash", "rm", [])
            Rule result = PermissEvaluate.evaluate("bash", "rm", new Ruleset());
            assertThat(result.getAction()).isEqualTo("ask");
        }

        @Test
        void multipleMatchingPatternsLastWins() {
            // TS: evaluate("edit", "src/secret.ts", [{ edit, *, ask }, { edit, src/*, allow }, { edit, src/secret.ts, deny }])
            Rule result = PermissEvaluate.evaluate("edit", "src/secret.ts",
                    ruleset(
                            rule("edit", "*", "ask"),
                            rule("edit", "src/*", "allow"),
                            rule("edit", "src/secret.ts", "deny")
                    ));
            assertThat(result.getAction()).isEqualTo("deny");
        }

        @Test
        void nonMatchingPatternsAreSkipped() {
            // TS: evaluate("edit", "src/foo.ts", [{ edit, *, ask }, { edit, test/*, deny }, { edit, src/*, allow }])
            Rule result = PermissEvaluate.evaluate("edit", "src/foo.ts",
                    ruleset(
                            rule("edit", "*", "ask"),
                            rule("edit", "test/*", "deny"),
                            rule("edit", "src/*", "allow")
                    ));
            assertThat(result.getAction()).isEqualTo("allow");
        }

        @Test
        void exactMatchAtEndWinsOverEarlierWildcard() {
            // TS: evaluate("bash", "/bin/rm", [{ bash, *, allow }, { bash, /bin/rm, deny }])
            Rule result = PermissEvaluate.evaluate("bash", "/bin/rm",
                    ruleset(rule("bash", "*", "allow"), rule("bash", "/bin/rm", "deny")));
            assertThat(result.getAction()).isEqualTo("deny");
        }

        @Test
        void wildcardAtEndOverridesEarlierExactMatch() {
            // TS: evaluate("bash", "/bin/rm", [{ bash, /bin/rm, deny }, { bash, *, allow }])
            Rule result = PermissEvaluate.evaluate("bash", "/bin/rm",
                    ruleset(rule("bash", "/bin/rm", "deny"), rule("bash", "*", "allow")));
            assertThat(result.getAction()).isEqualTo("allow");
        }
    }

    // ===== wildcard permission tests — mirrors TS lines 309-368 =====

    @Nested
    class EvaluateWildcardPermission {

        @Test
        void wildcardPermissionMatchesAnyPermission() {
            // TS: evaluate("bash", "rm", [{ *, *, deny }])
            Rule result = PermissEvaluate.evaluate("bash", "rm",
                    ruleset(rule("*", "*", "deny")));
            assertThat(result.getAction()).isEqualTo("deny");
        }

        @Test
        void wildcardPermissionWithSpecificPattern() {
            // TS: evaluate("bash", "rm", [{ *, rm, deny }])
            Rule result = PermissEvaluate.evaluate("bash", "rm",
                    ruleset(rule("*", "rm", "deny")));
            assertThat(result.getAction()).isEqualTo("deny");
        }

        @Test
        void globPermissionPattern() {
            // TS: evaluate("mcp_server_tool", "anything", [{ mcp_*, *, allow }])
            Rule result = PermissEvaluate.evaluate("mcp_server_tool", "anything",
                    ruleset(rule("mcp_*", "*", "allow")));
            assertThat(result.getAction()).isEqualTo("allow");
        }

        @Test
        void specificPermissionAndWildcardPermissionCombined() {
            // TS: evaluate("bash", "rm", [{ *, *, deny }, { bash, *, allow }])
            Rule result = PermissEvaluate.evaluate("bash", "rm",
                    ruleset(rule("*", "*", "deny"), rule("bash", "*", "allow")));
            assertThat(result.getAction()).isEqualTo("allow");
        }

        @Test
        void wildcardPermissionDoesNotMatchWhenSpecificExists() {
            // TS: evaluate("edit", "src/foo.ts", [{ *, *, deny }, { edit, src/*, allow }])
            Rule result = PermissEvaluate.evaluate("edit", "src/foo.ts",
                    ruleset(rule("*", "*", "deny"), rule("edit", "src/*", "allow")));
            assertThat(result.getAction()).isEqualTo("allow");
        }

        @Test
        void multipleMatchingPermissionPatternsCombineRules() {
            // TS: evaluate("mcp_dangerous", "anything", [{ *, *, ask }, { mcp_*, *, allow }, { mcp_dangerous, *, deny }])
            Rule result = PermissEvaluate.evaluate("mcp_dangerous", "anything",
                    ruleset(
                            rule("*", "*", "ask"),
                            rule("mcp_*", "*", "allow"),
                            rule("mcp_dangerous", "*", "deny")
                    ));
            assertThat(result.getAction()).isEqualTo("deny");
        }

        @Test
        void wildcardPermissionFallbackForUnknownTool() {
            // TS: evaluate("unknown_tool", "anything", [{ *, *, ask }, { bash, *, allow }])
            Rule result = PermissEvaluate.evaluate("unknown_tool", "anything",
                    ruleset(rule("*", "*", "ask"), rule("bash", "*", "allow")));
            assertThat(result.getAction()).isEqualTo("ask");
        }

        @Test
        void permissionPatternsSortedByLengthRegardlessOfObjectOrder() {
            // TS: With flat list, last matching rule wins
            Rule result = PermissEvaluate.evaluate("bash", "rm",
                    ruleset(rule("bash", "*", "allow"), rule("*", "*", "deny")));
            assertThat(result.getAction()).isEqualTo("deny");
        }

        @Test
        void mergesMultipleRulesets() {
            // TS: evaluate("bash", "rm", config, approved) — approved comes after
            Ruleset config = ruleset(rule("bash", "*", "allow"));
            Ruleset approved = ruleset(rule("bash", "rm", "deny"));
            Rule result = PermissEvaluate.evaluate("bash", "rm", config, approved);
            assertThat(result.getAction()).isEqualTo("deny");
        }
    }

    // ===== disabled tests — mirrors TS lines 379-426 =====

    @Nested
    class Disabled {

        @Test
        void returnsEmptySetWhenAllToolsAllowed() {
            // TS: disabled(["bash", "edit", "read"], [{ *, *, allow }])
            Set<String> result = PermissEvaluate.disabled(
                    List.of("bash", "edit", "read"),
                    ruleset(rule("*", "*", "allow"))
            );
            assertThat(result).isEmpty();
        }

        @Test
        void disablesToolWhenDenied() {
            // TS: disabled(["bash", "edit", "read"], [{ *, *, allow }, { bash, *, deny }])
            Set<String> result = PermissEvaluate.disabled(
                    List.of("bash", "edit", "read"),
                    ruleset(rule("*", "*", "allow"), rule("bash", "*", "deny"))
            );
            assertThat(result).containsExactly("bash");
            assertThat(result).doesNotContain("edit", "read");
        }

        @Test
        void disablesEditWritePatchMultieditWhenEditDenied() {
            // TS: disabled(["edit", "write", "patch", "multiedit", "bash"], [{ *, *, allow }, { edit, *, deny }])
            Set<String> result = PermissEvaluate.disabled(
                    List.of("edit", "write", "patch", "multiedit", "bash"),
                    ruleset(rule("*", "*", "allow"), rule("edit", "*", "deny"))
            );
            assertThat(result).containsExactlyInAnyOrder("edit", "write", "patch", "multiedit");
            assertThat(result).doesNotContain("bash");
        }

        @Test
        void doesNotDisableWhenPartiallyDenied() {
            // TS: disabled(["bash"], [{ bash, *, allow }, { bash, "rm *", deny }])
            Set<String> result = PermissEvaluate.disabled(
                    List.of("bash"),
                    ruleset(rule("bash", "*", "allow"), rule("bash", "rm *", "deny"))
            );
            assertThat(result).doesNotContain("bash");
        }

        @Test
        void doesNotDisableWhenActionIsAsk() {
            // TS: disabled(["bash", "edit"], [{ *, *, ask }])
            Set<String> result = PermissEvaluate.disabled(
                    List.of("bash", "edit"),
                    ruleset(rule("*", "*", "ask"))
            );
            assertThat(result).isEmpty();
        }
    }
}