package com.winning.ihs.agentrt.core.memory;

import com.winning.ihs.agentrt.base.model.Memory;
import org.junit.jupiter.api.*;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Mirrors TS test/memory/memory-tools.test.ts 1:1.
 *
 * Tests memory tool logic by calling FileMemoryStore directly with the same
 * patterns the tools use. Uses mock替代 for MemoryFacade where needed.
 */
class MemoryToolsTest {

    @TempDir
    Path tmpDir;

    private FileMemoryStore store;

    private static final String DIR = "tool-test-project";
    private static final String USER = "tool-user";

    @BeforeEach
    void setUp() {
        store = new FileMemoryStore(tmpDir);
    }

    @Nested
    class MemoryWriteBehavior {

        @Test
        void writesContentToValidPath() {
            Memory entry = store.write(DIR, USER, "MEMORY", "# Facts\n- test fact");
            assertThat(entry.getContent()).isEqualTo("# Facts\n- test fact");
            assertThat(entry.getPath()).isEqualTo("MEMORY");
        }

        @Test
        void overwritesExistingContent() {
            store.write(DIR, USER, "memory/2025-03-09", "old");
            Memory entry = store.write(DIR, USER, "memory/2025-03-09", "new");
            assertThat(entry.getContent()).isEqualTo("new");
        }
    }

    @Nested
    class MemoryGetBehavior {

        @Test
        void readsWrittenContent() {
            store.write(DIR, USER, "memory/2025-03-20", "Today's note");
            Memory entry = store.get(DIR, USER, "memory/2025-03-20");
            assertThat(entry).isNotNull();
            assertThat(entry.getContent()).isEqualTo("Today's note");
        }

        @Test
        void returnsNullForMissingPath() {
            Memory entry = store.get(DIR, USER, "memory/2099-01-01");
            assertThat(entry).isNull();
        }
    }

    @Nested
    class MemoryAppendBehavior {

        @Test
        void appendsToExistingContent() {
            store.write(DIR, USER, "memory/2025-03-22", "first");
            store.append(DIR, USER, "memory/2025-03-22", "second");
            Memory entry = store.get(DIR, USER, "memory/2025-03-22");
            assertThat(entry.getContent()).isEqualTo("first\nsecond");
        }

        @Test
        void createsNewEntryIfNotExists() {
            store.append(DIR, USER, "memory/2025-03-23", "brand new");
            Memory entry = store.get(DIR, USER, "memory/2025-03-23");
            assertThat(entry.getContent()).isEqualTo("brand new");
        }
    }

    @Nested
    class MemoryRemoveBehavior {

        @Test
        void removesExistingPath() {
            store.write(DIR, USER, "memory/2025-09-01", "to delete");
            store.remove(DIR, USER, "memory/2025-09-01");
            Memory entry = store.get(DIR, USER, "memory/2025-09-01");
            assertThat(entry).isNull();
        }

        @Test
        void returnsGracefullyWhenPathMissing() {
            // Java FileMemoryStore.remove uses deleteIfExists, so it's safe
            store.remove(DIR, USER, "memory/2099-12-31");
            // No exception should be thrown
        }
    }

    @Nested
    class MemorySearchBehavior {

        @Test
        void findsMatchingEntries() {
            store.write(DIR, USER, "memory/2025-04-01", "PostgreSQL database migration completed");
            store.write(DIR, USER, "memory/2025-04-02", "Frontend React component refactored");

            List<Memory> results = store.search("database migration", DIR, USER, 10, 0.3);
            assertThat(results.size()).isGreaterThan(0);
        }

        @Test
        void returnsEmptyForNoMatch() {
            List<Memory> results = store.search("xyznonexistentquery", DIR, USER, 10, 0.3);
            assertThat(results).isEmpty();
        }

        @Test
        void respectsMaxResults() {
            for (int i = 1; i <= 5; i++) {
                store.write(DIR, USER, "memory/2025-05-0" + i, "common keyword entry " + i);
            }
            List<Memory> results = store.search("common keyword", DIR, USER, 2, 0.3);
            assertThat(results.size()).isEqualTo(2);
        }
    }

    @Nested
    class PathValidation {

        @Test
        void validPathsPass() {
            assertThat(Memory.validatePath("MEMORY")).isTrue();
            assertThat(Memory.validatePath("memory/2025-03-09")).isTrue();
            assertThat(Memory.validatePath("memory/2025-03-09-slug")).isTrue();
        }

        @Test
        void invalidPathsAreRejected() {
            assertThat(Memory.validatePath("../escape")).isFalse();
            assertThat(Memory.validatePath("random-path")).isFalse();
            assertThat(Memory.validatePath("")).isFalse();
            assertThat(Memory.validatePath("MEMORY/sub")).isFalse();
        }
    }

    @Nested
    class MultiTenantIsolation {

        @Test
        void differentUserIdSeesDifferentMemories() {
            store.write(DIR, "alice", "MEMORY", "alice's secret");
            store.write(DIR, "bob", "MEMORY", "bob's secret");

            Memory alice = store.get(DIR, "alice", "MEMORY");
            Memory bob = store.get(DIR, "bob", "MEMORY");

            assertThat(alice.getContent()).isEqualTo("alice's secret");
            assertThat(bob.getContent()).isEqualTo("bob's secret");
        }

        @Test
        void searchIsScopedToUser() {
            store.write(DIR, "charlie", "memory/2025-08-01", "charlie likes pizza");
            store.write(DIR, "dave", "memory/2025-08-01", "dave likes sushi");

            List<Memory> charlieResults = store.search("likes", DIR, "charlie", 10, 0.3);
            assertThat(charlieResults.size()).isGreaterThan(0);
        }
    }
}