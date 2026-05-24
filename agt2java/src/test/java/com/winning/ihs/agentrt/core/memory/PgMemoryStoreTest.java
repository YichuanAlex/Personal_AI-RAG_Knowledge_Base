package com.winning.ihs.agentrt.core.memory;

import com.winning.ihs.agentrt.base.mapper.MemoryMapper;
import com.winning.ihs.agentrt.base.model.Memory;
import com.winning.ihs.agentrt.base.service.EmbeddingService;
import org.junit.jupiter.api.*;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Mirrors TS test/memory/pg-memory-store.test.ts 1:1.
 *
 * Tests PgMemoryStore with PostgreSQL backend.
 * Marked as @Disabled because it requires an active PostgreSQL connection.
 */
@Disabled("Requires PostgreSQL connection with pgvector extension")
class PgMemoryStoreTest {

    private PgMemoryStore store;
    private MemoryMapper memoryMapper;
    private EmbeddingService embeddingService;

    private static final String DIR = "pg-test-project";
    private static final String USER = "pg-user-001";

    @BeforeEach
    void setUp() {
        // These would be initialized with real PostgreSQL connection
        // store = new PgMemoryStore(memoryMapper, embeddingService);
    }

    @Nested
    class ConnectionAndMigration {

        @Test
        void tableChatbiMemoryExistsAfterInit() {
            // Verify chatbi_memory table exists after store initialization
            // This requires a real database connection
        }

        @Test
        void uniqueIndexOnDirectoryUserIdPathExists() {
            // Verify unique index on (directory, user_id, path)
        }

        @Test
        void contentTokensColumnExists() {
            // Verify content_tokens column exists in chatbi_memory
        }
    }

    @Nested
    class WriteAndGet {

        @Test
        void writesAndReadsBackContent() {
            store.write(DIR, USER, "MEMORY", "# PG Test\n- fact one");
            Memory entry = store.get(DIR, USER, "MEMORY");

            assertThat(entry).isNotNull();
            assertThat(entry.getContent()).isEqualTo("# PG Test\n- fact one");
            assertThat(entry.getPath()).isEqualTo("MEMORY");
            assertThat(entry.getDirectory()).isEqualTo(DIR);
            assertThat(entry.getUserId()).isEqualTo(USER);
            assertThat(entry.getContentHash()).isNotEmpty();
            assertThat(entry.getId()).isNotEmpty();
            assertThat(entry.getCreatedAt()).isGreaterThan(0);
            assertThat(entry.getUpdatedAt()).isGreaterThan(0);
        }

        @Test
        void returnsNullForNonExistentPath() {
            Memory entry = store.get(DIR, USER, "memory/2099-12-31");
            assertThat(entry).isNull();
        }

        @Test
        void overwritesExistingContent() {
            store.write(DIR, USER, "MEMORY", "first version");
            store.write(DIR, USER, "MEMORY", "second version");
            Memory entry = store.get(DIR, USER, "MEMORY");
            assertThat(entry.getContent()).isEqualTo("second version");
        }
    }

    @Nested
    class Append {

        @Test
        void createsEntryIfNotExists() {
            store.append(DIR, USER, "memory/2025-04-01", "first line");
            Memory entry = store.get(DIR, USER, "memory/2025-04-01");
            assertThat(entry.getContent()).isEqualTo("first line");
        }

        @Test
        void appendsToExistingContentWithNewline() {
            store.write(DIR, USER, "memory/2025-04-02", "line one");
            store.append(DIR, USER, "memory/2025-04-02", "line two");
            Memory entry = store.get(DIR, USER, "memory/2025-04-02");
            assertThat(entry.getContent()).isEqualTo("line one\nline two");
        }

        @Test
        void multipleAppendsAccumulate() {
            store.append(DIR, USER, "memory/2025-04-03", "a");
            store.append(DIR, USER, "memory/2025-04-03", "b");
            store.append(DIR, USER, "memory/2025-04-03", "c");
            Memory entry = store.get(DIR, USER, "memory/2025-04-03");
            assertThat(entry.getContent()).isEqualTo("a\nb\nc");
        }
    }

    @Nested
    class SearchFTS {

        @Test
        void findsEntriesByKeyword() {
            store.write(DIR, USER, "memory/2025-05-01", "PostgreSQL database migration completed successfully");
            store.write(DIR, USER, "memory/2025-05-02", "Frontend React component was refactored today");

            List<Memory> results = store.search("database migration", DIR, USER, 10, 0.0);
            assertThat(results.size()).isGreaterThan(0);
            assertThat(results.get(0).getPath()).isEqualTo("memory/2025-05-01");
        }

        @Test
        void returnsEmptyForNoMatch() {
            store.write(DIR, USER, "memory/2025-05-03", "hello world");
            List<Memory> results = store.search("xyznonexistentqueryzyx", DIR, USER, 10, 0.0);
            assertThat(results.size()).isEqualTo(0);
        }

        @Test
        void respectsMaxResults() {
            for (int i = 1; i <= 5; i++) {
                store.write(DIR, USER, "memory/2025-06-0" + i, "common keyword item number " + i);
            }
            List<Memory> results = store.search("common keyword", DIR, USER, 2, 0.0);
            assertThat(results.size()).isLessThanOrEqualTo(2);
        }

        @Test
        void chineseContentSearchWorks() {
            store.write(DIR, USER, "memory/2025-08-01", "今天和供应商讨论了定价方案");
            store.write(DIR, USER, "memory/2025-08-02", "前端组件重构工作已完成");

            List<Memory> results = store.search("供应商定价", DIR, USER, 10, 0.0);
            assertThat(results.size()).isGreaterThan(0);
        }
    }

    @Nested
    class ListPaths {

        @Test
        void listsAllPathsForAUser() {
            store.write(DIR, USER, "MEMORY", "a");
            store.write(DIR, USER, "memory/2025-09-01", "b");
            store.write(DIR, USER, "memory/2025-09-02", "c");

            List<String> paths = store.listPaths(DIR, USER);
            assertThat(paths).contains("MEMORY");
            assertThat(paths).contains("memory/2025-09-01");
            assertThat(paths).contains("memory/2025-09-02");
        }
    }

    @Nested
    class Remove {

        @Test
        void removesAnExistingEntry() {
            store.write(DIR, USER, "memory/2025-10-01", "to be deleted");
            store.remove(DIR, USER, "memory/2025-10-01");

            Memory entry = store.get(DIR, USER, "memory/2025-10-01");
            assertThat(entry).isNull();
        }
    }

    @Nested
    class MultiTenantIsolation {

        @Test
        void differentUsersSeeDifferentData() {
            store.write(DIR, "pg-alice", "MEMORY", "alice pg data");
            store.write(DIR, "pg-bob", "MEMORY", "bob pg data");

            Memory alice = store.get(DIR, "pg-alice", "MEMORY");
            Memory bob = store.get(DIR, "pg-bob", "MEMORY");

            assertThat(alice.getContent()).isEqualTo("alice pg data");
            assertThat(bob.getContent()).isEqualTo("bob pg data");
        }

        @Test
        void differentDirectoriesAreIsolated() {
            store.write("pg-test-a", USER, "MEMORY", "project a");
            store.write("pg-test-b", USER, "MEMORY", "project b");

            Memory a = store.get("pg-test-a", USER, "MEMORY");
            Memory b = store.get("pg-test-b", USER, "MEMORY");

            assertThat(a.getContent()).isEqualTo("project a");
            assertThat(b.getContent()).isEqualTo("project b");
        }

        @Test
        void searchIsScopedToUser() {
            store.write(DIR, "pg-charlie", "memory/2025-11-01", "charlie likes PostgreSQL");
            store.write(DIR, "pg-dave", "memory/2025-11-01", "dave likes MongoDB");

            List<Memory> charlieResults = store.search("likes", DIR, "pg-charlie", 10, 0.0);
            assertThat(charlieResults.size()).isEqualTo(1);
        }
    }

    @Nested
    class ContentHash {

        @Test
        void hashIsComputedOnWrite() {
            Memory entry = store.write(DIR, USER, "memory/2025-12-01", "hash test content");
            assertThat(entry.getContentHash()).isNotEmpty();
        }
    }

    @Nested
    class EmbeddingFallback {

        @Test
        void whenEmbeddingServiceThrowsSearchReturnsFTSResultsOnly() {
            // This test would use a mock EmbeddingService that throws
            // and verify that search falls back to FTS-only results
        }
    }
}