package com.winning.ihs.agentrt.core.memory;

import com.winning.ihs.agentrt.base.model.Memory;
import org.junit.jupiter.api.*;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Mirrors TS test/memory/file-memory-store.test.ts 1:1.
 *
 * Java FileMemoryStore is synchronous (no init/close lifecycle needed).
 * Tests are adapted to the Java API (synchronous calls, void remove, different search params).
 */
class FileMemoryStoreTest {

    @TempDir
    Path tmpDir;

    private FileMemoryStore store;

    private static final String DIR = "test-project";
    private static final String USER = "user-001";

    @BeforeEach
    void setUp() {
        store = new FileMemoryStore(tmpDir);
    }

    @Nested
    class WriteAndGet {

        @Test
        void writesAndReadsBackContent() {
            store.write(DIR, USER, "MEMORY", "# Preferences\n- dark mode");
            Memory entry = store.get(DIR, USER, "MEMORY");

            assertThat(entry).isNotNull();
            assertThat(entry.getContent()).isEqualTo("# Preferences\n- dark mode");
            assertThat(entry.getPath()).isEqualTo("MEMORY");
            assertThat(entry.getDirectory()).isEqualTo(DIR);
            assertThat(entry.getUserId()).isEqualTo(USER);
        }

        @Test
        void returnsNullForNonExistentPath() {
            Memory entry = store.get(DIR, USER, "MEMORY");
            assertThat(entry).isNull();
        }

        @Test
        void overwritesExistingContent() {
            store.write(DIR, USER, "MEMORY", "first");
            store.write(DIR, USER, "MEMORY", "second");
            Memory entry = store.get(DIR, USER, "MEMORY");
            assertThat(entry.getContent()).isEqualTo("second");
        }
    }

    @Nested
    class Append {

        @Test
        void createsEntryIfNotExists() {
            store.append(DIR, USER, "memory/2025-03-09", "line one");
            Memory entry = store.get(DIR, USER, "memory/2025-03-09");
            assertThat(entry.getContent()).isEqualTo("line one");
        }

        @Test
        void appendsToExistingContent() {
            store.append(DIR, USER, "memory/2025-03-09", "line one");
            store.append(DIR, USER, "memory/2025-03-09", "line two");
            Memory entry = store.get(DIR, USER, "memory/2025-03-09");
            assertThat(entry.getContent()).isEqualTo("line one\nline two");
        }
    }

    @Nested
    class Search {

        @Test
        void findsEntriesByKeyword() {
            store.write(DIR, USER, "MEMORY", "I prefer dark mode for coding");
            store.write(DIR, USER, "memory/2025-03-09", "Meeting with vendor about pricing");
            store.write(DIR, USER, "memory/2025-03-08", "Discussed project timeline");

            List<Memory> results = store.search("vendor pricing", DIR, USER, 10, 0.3);
            assertThat(results.size()).isGreaterThan(0);
            assertThat(results.get(0).getPath()).isEqualTo("memory/2025-03-09");
        }

        @Test
        void returnsEmptyForNoMatch() {
            store.write(DIR, USER, "MEMORY", "hello world");
            List<Memory> results = store.search("zzzznonexistent", DIR, USER, 10, 0.3);
            assertThat(results).isEmpty();
        }

        @Test
        void respectsMaxResults() {
            store.write(DIR, USER, "memory/2025-03-01", "test content alpha");
            store.write(DIR, USER, "memory/2025-03-02", "test content beta");
            store.write(DIR, USER, "memory/2025-03-03", "test content gamma");

            List<Memory> results = store.search("test content", DIR, USER, 2, 0.3);
            assertThat(results.size()).isEqualTo(2);
        }
    }

    @Nested
    class ListPaths {

        @Test
        void listsAllPathsForAUser() {
            store.write(DIR, USER, "MEMORY", "a");
            store.write(DIR, USER, "memory/2025-03-09", "b");
            store.write(DIR, USER, "memory/2025-03-08", "c");

            List<String> paths = store.listPaths(DIR, USER);
            assertThat(paths).containsExactlyInAnyOrder("MEMORY", "memory/2025-03-08", "memory/2025-03-09");
        }

        @Test
        void returnsEmptyForUnknownUser() {
            List<String> paths = store.listPaths(DIR, "unknown");
            assertThat(paths).isEmpty();
        }
    }

    @Nested
    class Remove {

        @Test
        void removesAnExistingEntry() {
            store.write(DIR, USER, "MEMORY", "to be deleted");
            store.remove(DIR, USER, "MEMORY");

            Memory entry = store.get(DIR, USER, "MEMORY");
            assertThat(entry).isNull();
        }
    }

    @Nested
    class MultiTenantIsolation {

        @Test
        void differentUsersSeeDifferentData() {
            store.write(DIR, "alice", "MEMORY", "alice data");
            store.write(DIR, "bob", "MEMORY", "bob data");

            Memory alice = store.get(DIR, "alice", "MEMORY");
            Memory bob = store.get(DIR, "bob", "MEMORY");

            assertThat(alice.getContent()).isEqualTo("alice data");
            assertThat(bob.getContent()).isEqualTo("bob data");
        }

        @Test
        void differentDirectoriesAreIsolated() {
            store.write("project-a", USER, "MEMORY", "project a");
            store.write("project-b", USER, "MEMORY", "project b");

            Memory a = store.get("project-a", USER, "MEMORY");
            Memory b = store.get("project-b", USER, "MEMORY");

            assertThat(a.getContent()).isEqualTo("project a");
            assertThat(b.getContent()).isEqualTo("project b");
        }
    }

    @Nested
    class FilePersistence {

        @Test
        void dataSurvivesStoreReCreation() {
            store.write(DIR, USER, "MEMORY", "persistent data");

            FileMemoryStore store2 = new FileMemoryStore(tmpDir);
            Memory entry = store2.get(DIR, USER, "MEMORY");
            assertThat(entry.getContent()).isEqualTo("persistent data");
        }
    }
}