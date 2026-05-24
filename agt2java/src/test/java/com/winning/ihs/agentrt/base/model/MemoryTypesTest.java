package com.winning.ihs.agentrt.base.model;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Nested;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Mirrors TS test/memory/memory-types.test.ts 1:1.
 *
 * Tests Memory.validatePath() -- assumes this static method will be added
 * to the Java Memory class by another agent, matching the TS API:
 *   static boolean validatePath(String p)
 *   Pattern: ^(MEMORY|memory/\d{4}-\d{2}-\d{2}(-[a-z0-9-]+)?)$
 */
class MemoryTypesTest {

    @Nested
    class ValidatePath {

        @Test
        void acceptsMEMORY() {
            assertThat(Memory.validatePath("MEMORY")).isTrue();
        }

        @Test
        void acceptsMemoryWithDate() {
            assertThat(Memory.validatePath("memory/2025-03-09")).isTrue();
            assertThat(Memory.validatePath("memory/2024-12-31")).isTrue();
        }

        @Test
        void acceptsMemoryWithDateAndSlug() {
            assertThat(Memory.validatePath("memory/2025-03-09-meeting")).isTrue();
            assertThat(Memory.validatePath("memory/2025-01-01-vendor-pitch")).isTrue();
            assertThat(Memory.validatePath("memory/2025-03-09-a")).isTrue();
        }

        @Test
        void rejectsInvalidPaths() {
            assertThat(Memory.validatePath("")).isFalse();
            assertThat(Memory.validatePath("random")).isFalse();
            assertThat(Memory.validatePath("memory")).isFalse();
            assertThat(Memory.validatePath("MEMORY/extra")).isFalse();
            assertThat(Memory.validatePath("memory/not-a-date")).isFalse();
            assertThat(Memory.validatePath("memory/2025-3-9")).isFalse();
            assertThat(Memory.validatePath("memory/2025-03-09/nested")).isFalse();
            assertThat(Memory.validatePath("memory/2025-03-09-UPPER")).isFalse();
            assertThat(Memory.validatePath("../escape")).isFalse();
            assertThat(Memory.validatePath("sessions/2025-03-09")).isFalse();
        }
    }
}