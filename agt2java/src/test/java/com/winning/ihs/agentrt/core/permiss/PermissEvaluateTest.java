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
    * takes a simple config object like { bash: "allow" }
    * but Java uses PermissRules.fromConfig(AgentRTProperties)
    * For pure function tests we build Ruleset directly with helper methods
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

    // ===== fromConfig tests

    @Nested
    class FromConfig {

        @Test
        void stringValueBecomesWildcardRule() {
            // Permission.fromConfig({ bash: "allow" }) => [{ permission: "bash", pattern: "*", action: "allow" }]
            Ruleset result = fromConfigSingle("bash", "allow");
            assertThat(result.getRules()).containsExactly(
                    rule("bash", "*", "allow")
            );
        }

        @Test
        void objectValueConvertsToRulesArray() {
            // Permission.fromConfig({ bash: { "*": "allow", rm: "deny" } })
            Ruleset result = fromConfigObject("bash", "*", "allow", "rm", "deny");
            assertThat(result.getRules()).containsExactly(
                    rule("bash", "*", "allow"),
                    rule("bash", "rm", "deny")
            );
        }

        @Test
        void mixedStringAndObjectValues() {
            // Permission.fromConfig({ bash: { "*": "allow", rm: "deny" }, edit: "allow", webfetch: "ask" })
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
            // Permission.fromConfig({})
            Ruleset result = new Ruleset();
            assertThat(result.getRules()).isEmpty();
        }

        @Test
        void expandsTildeToHomeDirectory() {
            // Permission.fromConfig({ ext_dir: { "~/projects/*": "allow" } })
            String homeDir = System.getProperty("user.home");
            Ruleset result = fromConfigObject("ext_dir", "~/projects/*", "allow");
            assertThat(result.getRules()).containsExactly(
                    rule("ext_dir", homeDir + "/projects/*", "allow")
            );
        }

        @Test
        void expandsHomeEnvToHomeDirectory() {
            // Permission.fromConfig({ ext_dir: { "$HOME/projects/*": "allow" } })
            String homeDir = System.getProperty("user.home");
            Ruleset result = fromConfigObject("ext_dir", "$HOME/projects/*", "allow");
            assertThat(result.getRules()).containsExactly(
                    rule("ext_dir", homeDir + "/projects/*", "allow")
            );
        }

        @Test
        void expandsHomeEnvWithoutTrailingSlash() {
            // Permission.fromConfig({ ext_dir: { $HOME: "allow" } })
            String homeDir = System.getProperty("user.home");
            Ruleset result = fromConfigObject("ext_dir", "$HOME", "allow");
            assertThat(result.getRules()).containsExactly(
                    rule("ext_dir", homeDir, "allow")
            );
        }

        @Test
        void doesNotExpandTildeInMiddleOfPath() {
            // Permission.fromConfig({ ext_dir: { "/some/~/path": "allow" } })
            Ruleset result = fromConfigObject("ext_dir", "/some/~/path", "allow");
            assertThat(result.getRules()).containsExactly(
                    rule("ext_dir", "/some/~/path", "allow")
            );
        }

        @Test
        void expandsExactTildeToHomeDirectory() {
            // Permission.fromConfig({ ext_dir: { "~": "allow" } })
            String homeDir = System.getProperty("user.home");
            Ruleset result = fromConfigObject("ext_dir", "~", "allow");
            assertThat(result.getRules()).containsExactly(
                    rule("ext_dir", homeDir, "allow")
            );
        }
    }

    // ===== evaluate with expanded path tests

    @Nested
    class EvaluateExpandedPath {

        @Test
        void matchesExpandedTildePattern() {
            // evaluate("ext_dir", `${os.homedir()}/projects/file.txt`, ruleset from ~/projects/*)
            String homeDir = System.getProperty("user.home");
            Ruleset ruleset = fromConfigObject("ext_dir", "~/projects/*", "allow");
            Rule result = PermissEvaluate.evaluate("ext_dir", homeDir + "/projects/file.txt", ruleset);
            assertThat(result.getAction()).isEqualTo("allow");
        }

        @Test
        void matchesExpandedHomeEnvPattern() {
            // evaluate("ext_dir", `${os.homedir()}/projects/file.txt`, ruleset from $HOME/projects/*)
            String homeDir = System.getProperty("user.home");
            Ruleset ruleset = fromConfigObject("ext_dir", "$HOME/projects/*", "allow");
            Rule result = PermissEvaluate.evaluate("ext_dir", homeDir + "/projects/file.txt", ruleset);
            assertThat(result.getAction()).isEqualTo("allow");
        }
    }

    // ===== merge tests

    @Nested
    class Merge {

        @Test
        void simpleConcatenation() {
            // merge([{ bash, *, allow }], [{ bash, *, deny }])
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
            // merge([{ bash, *, allow }], [{ edit, *, deny }])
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
            // merge([{ bash, foo, ask }], [{ bash, *, deny }])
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
            // merge([{ bash, *, allow }], [{ bash, rm, ask }], [{ edit, *, allow }])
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
            // merge([{ bash, *, allow }], [])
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
            // merge([{ edit, src/*, allow }, { edit, src/secret/*, deny }], [{ edit, src/secret/ok.ts, allow }])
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
            // defaults have "*": "ask", config sets bash: "allow"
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
            // defaults have bash: "allow", config sets bash: "ask"
            Ruleset defaults = ruleset(rule("bash", "*", "allow"));
            Ruleset config = ruleset(rule("bash", "*", "ask"));
            Ruleset merged = PermissRules.merge(defaults, config);

            // Config's ask should override default allow
            assertThat(PermissEvaluate.evaluate("bash", "ls", merged).getAction()).isEqualTo("ask");
        }
    }

    // ===== evaluate tests

    @Nested
    class Evaluate {

        @Test
        void agentrtJsoncStyleBashDenyBlocksDangerousCommands() {
            // configPermission = { bash: { rm: "deny", "rm *": "deny", ... } }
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
            // evaluate("bash", "rm", [{ bash, rm, deny }])
            Rule result = PermissEvaluate.evaluate("bash", "rm",
                    ruleset(rule("bash", "rm", "deny")));
            assertThat(result.getAction()).isEqualTo("deny");
        }

        @Test
        void wildcardPatternMatch() {
            // evaluate("bash", "rm", [{ bash, *, allow }])
            Rule result = PermissEvaluate.evaluate("bash", "rm",
                    ruleset(rule("bash", "*", "allow")));
            assertThat(result.getAction()).isEqualTo("allow");
        }

        @Test
        void lastMatchingRuleWins() {
            // evaluate("bash", "rm", [{ bash, *, allow }, { bash, rm, deny }])
            Rule result = PermissEvaluate.evaluate("bash", "rm",
                    ruleset(rule("bash", "*", "allow"), rule("bash", "rm", "deny")));
            assertThat(result.getAction()).isEqualTo("deny");
        }

        @Test
        void lastMatchingRuleWinsWildcardAfterSpecific() {
            // evaluate("bash", "rm", [{ bash, rm, deny }, { bash, *, allow }])
            Rule result = PermissEvaluate.evaluate("bash", "rm",
                    ruleset(rule("bash", "rm", "deny"), rule("bash", "*", "allow")));
            assertThat(result.getAction()).isEqualTo("allow");
        }

        @Test
        void globPatternMatch() {
            // evaluate("edit", "src/foo.ts", [{ edit, src/*, allow }])
            Rule result = PermissEvaluate.evaluate("edit", "src/foo.ts",
                    ruleset(rule("edit", "src/*", "allow")));
            assertThat(result.getAction()).isEqualTo("allow");
        }

        @Test
        void lastMatchingGlobWins() {
            // evaluate("edit", "src/components/Button.tsx", [{ edit, src/*, deny }, { edit, src/components/*, allow }])
            Rule result = PermissEvaluate.evaluate("edit", "src/components/Button.tsx",
                    ruleset(rule("edit", "src/*", "deny"), rule("edit", "src/components/*", "allow")));
            assertThat(result.getAction()).isEqualTo("allow");
        }

        @Test
        void orderMattersForSpecificity() {
            // If more specific rule comes first, later wildcard overrides it
            Rule result = PermissEvaluate.evaluate("edit", "src/components/Button.tsx",
                    ruleset(rule("edit", "src/components/*", "allow"), rule("edit", "src/*", "deny")));
            assertThat(result.getAction()).isEqualTo("deny");
        }

        @Test
        void unknownPermissionReturnsAsk() {
            // evaluate("unknown_tool", "anything", [{ bash, *, allow }])
            Rule result = PermissEvaluate.evaluate("unknown_tool", "anything",
                    ruleset(rule("bash", "*", "allow")));
            assertThat(result.getAction()).isEqualTo("ask");
        }

        @Test
        void emptyRulesetReturnsAsk() {
            // evaluate("bash", "rm", [])
            Rule result = PermissEvaluate.evaluate("bash", "rm", new Ruleset());
            assertThat(result.getAction()).isEqualTo("ask");
        }

        @Test
        void noMatchingPatternReturnsAsk() {
            // evaluate("edit", "etc/passwd", [{ edit, src/*, allow }])
            Rule result = PermissEvaluate.evaluate("edit", "etc/passwd",
                    ruleset(rule("edit", "src/*", "allow")));
            assertThat(result.getAction()).isEqualTo("ask");
        }

        @Test
        void emptyRulesArrayReturnsAsk() {
            // evaluate("bash", "rm", [])
            Rule result = PermissEvaluate.evaluate("bash", "rm", new Ruleset());
            assertThat(result.getAction()).isEqualTo("ask");
        }

        @Test
        void multipleMatchingPatternsLastWins() {
            // evaluate("edit", "src/secret.ts", [{ edit, *, ask }, { edit, src/*, allow }, { edit, src/secret.ts, deny }])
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
            // evaluate("edit", "src/foo.ts", [{ edit, *, ask }, { edit, test/*, deny }, { edit, src/*, allow }])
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
            // evaluate("bash", "/bin/rm", [{ bash, *, allow }, { bash, /bin/rm, deny }])
            Rule result = PermissEvaluate.evaluate("bash", "/bin/rm",
                    ruleset(rule("bash", "*", "allow"), rule("bash", "/bin/rm", "deny")));
            assertThat(result.getAction()).isEqualTo("deny");
        }

        @Test
        void wildcardAtEndOverridesEarlierExactMatch() {
            // evaluate("bash", "/bin/rm", [{ bash, /bin/rm, deny }, { bash, *, allow }])
            Rule result = PermissEvaluate.evaluate("bash", "/bin/rm",
                    ruleset(rule("bash", "/bin/rm", "deny"), rule("bash", "*", "allow")));
            assertThat(result.getAction()).isEqualTo("allow");
        }
    }

    // ===== wildcard permission tests

    @Nested
    class EvaluateWildcardPermission {

        @Test
        void wildcardPermissionMatchesAnyPermission() {
            // evaluate("bash", "rm", [{ *, *, deny }])
            Rule result = PermissEvaluate.evaluate("bash", "rm",
                    ruleset(rule("*", "*", "deny")));
            assertThat(result.getAction()).isEqualTo("deny");
        }

        @Test
        void wildcardPermissionWithSpecificPattern() {
            // evaluate("bash", "rm", [{ *, rm, deny }])
            Rule result = PermissEvaluate.evaluate("bash", "rm",
                    ruleset(rule("*", "rm", "deny")));
            assertThat(result.getAction()).isEqualTo("deny");
        }

        @Test
        void globPermissionPattern() {
            // evaluate("mcp_server_tool", "anything", [{ mcp_*, *, allow }])
            Rule result = PermissEvaluate.evaluate("mcp_server_tool", "anything",
                    ruleset(rule("mcp_*", "*", "allow")));
            assertThat(result.getAction()).isEqualTo("allow");
        }

        @Test
        void specificPermissionAndWildcardPermissionCombined() {
            // evaluate("bash", "rm", [{ *, *, deny }, { bash, *, allow }])
            Rule result = PermissEvaluate.evaluate("bash", "rm",
                    ruleset(rule("*", "*", "deny"), rule("bash", "*", "allow")));
            assertThat(result.getAction()).isEqualTo("allow");
        }

        @Test
        void wildcardPermissionDoesNotMatchWhenSpecificExists() {
            // evaluate("edit", "src/foo.ts", [{ *, *, deny }, { edit, src/*, allow }])
            Rule result = PermissEvaluate.evaluate("edit", "src/foo.ts",
                    ruleset(rule("*", "*", "deny"), rule("edit", "src/*", "allow")));
            assertThat(result.getAction()).isEqualTo("allow");
        }

        @Test
        void multipleMatchingPermissionPatternsCombineRules() {
            // evaluate("mcp_dangerous", "anything", [{ *, *, ask }, { mcp_*, *, allow }, { mcp_dangerous, *, deny }])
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
            // evaluate("unknown_tool", "anything", [{ *, *, ask }, { bash, *, allow }])
            Rule result = PermissEvaluate.evaluate("unknown_tool", "anything",
                    ruleset(rule("*", "*", "ask"), rule("bash", "*", "allow")));
            assertThat(result.getAction()).isEqualTo("ask");
        }

        @Test
        void permissionPatternsSortedByLengthRegardlessOfObjectOrder() {
            // With flat list, last matching rule wins
            Rule result = PermissEvaluate.evaluate("bash", "rm",
                    ruleset(rule("bash", "*", "allow"), rule("*", "*", "deny")));
            assertThat(result.getAction()).isEqualTo("deny");
        }

        @Test
        void mergesMultipleRulesets() {
            // evaluate("bash", "rm", config, approved) — approved comes after
            Ruleset config = ruleset(rule("bash", "*", "allow"));
            Ruleset approved = ruleset(rule("bash", "rm", "deny"));
            Rule result = PermissEvaluate.evaluate("bash", "rm", config, approved);
            assertThat(result.getAction()).isEqualTo("deny");
        }
    }

    // ===== disabled tests

    @Nested
    class Disabled {

        @Test
        void returnsEmptySetWhenAllToolsAllowed() {
            // disabled(["bash", "edit", "read"], [{ *, *, allow }])
            Set<String> result = PermissEvaluate.disabled(
                    List.of("bash", "edit", "read"),
                    ruleset(rule("*", "*", "allow"))
            );
            assertThat(result).isEmpty();
        }

        @Test
        void disablesToolWhenDenied() {
            // disabled(["bash", "edit", "read"], [{ *, *, allow }, { bash, *, deny }])
            Set<String> result = PermissEvaluate.disabled(
                    List.of("bash", "edit", "read"),
                    ruleset(rule("*", "*", "allow"), rule("bash", "*", "deny"))
            );
            assertThat(result).containsExactly("bash");
            assertThat(result).doesNotContain("edit", "read");
        }

        @Test
        void disablesEditWritePatchMultieditWhenEditDenied() {
            // disabled(["edit", "write", "patch", "multiedit", "bash"], [{ *, *, allow }, { edit, *, deny }])
            Set<String> result = PermissEvaluate.disabled(
                    List.of("edit", "write", "patch", "multiedit", "bash"),
                    ruleset(rule("*", "*", "allow"), rule("edit", "*", "deny"))
            );
            assertThat(result).containsExactlyInAnyOrder("edit", "write", "patch", "multiedit");
            assertThat(result).doesNotContain("bash");
        }

        @Test
        void doesNotDisableWhenPartiallyDenied() {
            // disabled(["bash"], [{ bash, *, allow }, { bash, "rm *", deny }])
            Set<String> result = PermissEvaluate.disabled(
                    List.of("bash"),
                    ruleset(rule("bash", "*", "allow"), rule("bash", "rm *", "deny"))
            );
            assertThat(result).doesNotContain("bash");
        }

        @Test
        void doesNotDisableWhenActionIsAsk() {
            // disabled(["bash", "edit"], [{ *, *, ask }])
            Set<String> result = PermissEvaluate.disabled(
                    List.of("bash", "edit"),
                    ruleset(rule("*", "*", "ask"))
            );
            assertThat(result).isEmpty();
        }
    }
}