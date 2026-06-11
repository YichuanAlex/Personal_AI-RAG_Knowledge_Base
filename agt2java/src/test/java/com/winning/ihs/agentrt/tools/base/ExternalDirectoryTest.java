package com.winning.ihs.agentrt.tools.base;

import com.winning.ihs.agentrt.core.config.PermissionConfig;
import org.junit.jupiter.api.*;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Mirrors TS test/tool/external-directory.test.ts 1:1.
 *
 * Tests ExternalDirectory.isAllowed for path permission checking.
 */
class ExternalDirectoryTest {

    @Nested
    class IsAllowed {

        @Test
        void nullPathIsAlwaysAllowed() {
            PermissionConfig config = new PermissionConfig();
            assertThat(ExtDirectory.isAllowed(null, config)).isTrue();
        }

        @Test
        void toolOutputDirectoryIsAlwaysAllowed() {
            PermissionConfig config = new PermissionConfig();
            assertThat(ExtDirectory.isAllowed("data/tool-output/some-file.txt", config)).isTrue();
        }

        @Test
        void projectPathsAreAllowedByDefault() {
            PermissionConfig config = new PermissionConfig();
            assertThat(ExtDirectory.isAllowed("/tmp/project/file.txt", config)).isTrue();
        }

        @Test
        void externalPathsAreAllowedByDefault() {
            PermissionConfig config = new PermissionConfig();
            // Java implementation currently defaults to allow all until permission system is fully integrated
            assertThat(ExtDirectory.isAllowed("/etc/passwd", config)).isTrue();
        }
    }
}