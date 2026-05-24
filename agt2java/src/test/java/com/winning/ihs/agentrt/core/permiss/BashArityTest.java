package com.winning.ihs.agentrt.core.permiss;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Mirrors TS test/permission/arity.test.ts 1:1.
 */
class BashArityTest {

    @Test
    void arity1_unknownCommandsDefaultToFirstToken() {
        assertThat(BashArity.prefix(new String[]{"unknown", "command", "subcommand"}))
                .containsExactly("unknown");
        assertThat(BashArity.prefix(new String[]{"touch", "foo.txt"}))
                .containsExactly("touch");
    }

    @Test
    void arity2_twoTokenCommands() {
        assertThat(BashArity.prefix(new String[]{"git", "checkout", "main"}))
                .containsExactly("git", "checkout");
        assertThat(BashArity.prefix(new String[]{"docker", "run", "nginx"}))
                .containsExactly("docker", "run");
    }

    @Test
    void arity3_threeTokenCommands() {
        assertThat(BashArity.prefix(new String[]{"aws", "s3", "ls", "my-bucket"}))
                .containsExactly("aws", "s3", "ls");
        assertThat(BashArity.prefix(new String[]{"npm", "run", "dev", "script"}))
                .containsExactly("npm", "run", "dev");
    }

    @Test
    void longestMatchWins_nestedPrefixes() {
        assertThat(BashArity.prefix(new String[]{"docker", "compose", "up", "service"}))
                .containsExactly("docker", "compose", "up");
        assertThat(BashArity.prefix(new String[]{"consul", "kv", "get", "config"}))
                .containsExactly("consul", "kv", "get");
    }

    @Test
    void exactLengthMatches() {
        assertThat(BashArity.prefix(new String[]{"git", "checkout"}))
                .containsExactly("git", "checkout");
        assertThat(BashArity.prefix(new String[]{"npm", "run", "dev"}))
                .containsExactly("npm", "run", "dev");
    }

    @Test
    void edgeCases() {
        assertThat(BashArity.prefix(new String[]{}))
                .isEmpty();
        assertThat(BashArity.prefix(new String[]{"single"}))
                .containsExactly("single");
        assertThat(BashArity.prefix(new String[]{"git"}))
                .containsExactly("git");
    }
}