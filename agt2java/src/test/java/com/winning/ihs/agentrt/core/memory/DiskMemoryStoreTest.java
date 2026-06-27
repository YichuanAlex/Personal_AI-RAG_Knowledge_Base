package com.winning.ihs.agentrt.core.memory;

import com.winning.ihs.agentrt.base.model.Memory;
import com.winning.ihs.agentrt.core.config.AgentRTProp;
import com.winning.ihs.agentrt.core.project.StorageTestSupport;
import org.junit.jupiter.api.*;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * DiskMemoryStore 单元测试 — 验证 JSON 文件存储的 Memory 公开接口功能。
 */
class DiskMemoryStoreTest {

    private DiskMemoryStore store;
    private Path tempDir;
    private AutoCloseable isolated;

    @BeforeEach
    void setUp() throws IOException {
        tempDir = Files.createTempDirectory("disk-memory-test");
        AgentRTProp.INSTANCE.getStore().setMode("disk");
        isolated = StorageTestSupport.isolate(tempDir);
        store = new DiskMemoryStore();
    }

    @AfterEach
    void tearDown() throws Exception {
        if (isolated != null) isolated.close();
        AgentRTProp.INSTANCE.getStore().setMode("db");
        deleteRecursive(tempDir);
    }

    // ==================== 基础 CRUD ====================

    @Nested
    class BasicCRUD {

        @Test
        void insertAndFindActiveByScope() {
            Memory m = createMemory("mem001", "user1", "IDENTITY", "I am a software engineer");
            store.insert(m);

            List<Memory> result = store.findActiveByScope("user1", "", 10);
            assertThat(result).hasSize(1);
            assertThat(result.get(0).getId()).isEqualTo("mem001");
            assertThat(result.get(0).getContent()).isEqualTo("I am a software engineer");
        }

        @Test
        void insertAssignsDefaultsWhenNull() {
            Memory m = new Memory();
            m.setId("mem002");
            m.setUserId("user1");
            m.setMemoryType("PREFERENCE");
            m.setContent("Likes dark mode");
            store.insert(m);

            List<Memory> result = store.findActiveByScope("user1", "", 10);
            assertThat(result).hasSize(1);
            Memory found = result.get(0);
            assertThat(found.getCreatedAt()).isNotNull();
            assertThat(found.getStatus()).isEqualTo("ACTIVE");
            assertThat(found.getConfidence()).isEqualTo(1.0);
            assertThat(found.getWorkspaceScope()).isEqualTo("");
        }

        @Test
        void updateChangesContent() {
            Memory m = createMemory("mem003", "user1", "PREFERENCE", "Likes Python");
            store.insert(m);
            m.setContent("Likes Java");
            store.update(m);

            List<Memory> result = store.findActiveByScope("user1", "", 10);
            assertThat(result).hasSize(1);
            assertThat(result.get(0).getContent()).isEqualTo("Likes Java");
        }

        @Test
        void deleteByIdRemovesMemory() {
            store.insert(createMemory("mem004", "user1", "IDENTITY", "I work at IHS"));
            store.deleteById("mem004");
            assertThat(store.findActiveByScope("user1", "", 10)).isEmpty();
        }

        @Test
        void insertMultipleUsers() {
            store.insert(createMemory("m1", "userA", "IDENTITY", "User A identity"));
            store.insert(createMemory("m2", "userB", "IDENTITY", "User B identity"));
            assertThat(store.findActiveByScope("userA", "", 10)).hasSize(1);
            assertThat(store.findActiveByScope("userB", "", 10)).hasSize(1);
        }
    }

    // ==================== Pin 加载 ====================

    @Nested
    class PinLoading {

        @Test
        void findPinReturnsIdentityAndPreference() {
            store.insert(createMemory("pin1", "user1", "IDENTITY", "I am a developer"));
            store.insert(createMemory("pin2", "user1", "PREFERENCE", "Likes coffee"));
            store.insert(createMemory("pin3", "user1", "PRACTICE", "Uses TDD"));
            store.insert(createMemory("pin4", "user1", "PROJECT_JOURNAL", "Sprint 3 notes"));

            List<Memory> pins = store.findPin("user1", 10);
            assertThat(pins).hasSize(2);
            assertThat(pins.stream().map(Memory::getMemoryType).toList())
                .containsExactlyInAnyOrder("IDENTITY", "PREFERENCE");
        }

        @Test
        void findPinRespectsLimit() {
            for (int i = 0; i < 5; i++) {
                store.insert(createMemory("pin_i" + i, "user1", "IDENTITY", "Identity " + i));
            }
            assertThat(store.findPin("user1", 3)).hasSize(3);
        }
    }

    // ==================== 向量搜索 ====================

    @Nested
    class VectorSearch {

        @Test
        void searchByVectorReturnsTopResults() {
            float[] vec1 = {0.1f, 0.2f, 0.3f, 0.4f};
            float[] vec2 = {0.9f, 0.8f, 0.7f, 0.6f};
            float[] query = {0.1f, 0.2f, 0.3f, 0.4f};

            Memory m1 = createMemory("vec1", "user1", "PRACTICE", "Practice 1");
            m1.setEmbeddingVector(vec1);
            store.insert(m1);

            Memory m2 = createMemory("vec2", "user1", "PRACTICE", "Practice 2");
            m2.setEmbeddingVector(vec2);
            store.insert(m2);

            List<Memory> results = store.searchByVector("user1", "", query, 10);
            assertThat(results).hasSize(2);
            assertThat(results.get(0).getId()).isEqualTo("vec1");
        }

        @Test
        void searchByVectorFiltersNullEmbedding() {
            store.insert(createMemory("vnull", "user1", "PRACTICE", "No embedding"));
            assertThat(store.searchByVector("user1", "", new float[]{0.1f, 0.2f}, 10)).isEmpty();
        }
    }

    // ==================== 文本搜索 ====================

    @Nested
    class TextSearch {

        @Test
        void searchByTextMatchesKeywords() {
            store.insert(createMemory("txt1", "user1", "PRACTICE", "I use Java for backend development"));
            store.insert(createMemory("txt2", "user1", "PRACTICE", "Python is my scripting language"));

            List<Memory> results = store.searchByText("user1", "", "Java backend", 10);
            assertThat(results).hasSize(1);
            assertThat(results.get(0).getId()).isEqualTo("txt1");
        }
    }

    // ==================== 按作用域列出 ====================

    @Nested
    class ScopeListing {

        @Test
        void findActiveByScopeReturnsScopedMemories() {
            store.insert(createMemory("s1", "user1", "IDENTITY", "Global identity"));
            Memory m2 = createMemory("s2", "user1", "PRACTICE", "Workspace practice");
            m2.setWorkspaceScope("wspace1");
            store.insert(m2);

            assertThat(store.findActiveByScope("user1", "wspace1", 10)).hasSize(2);
        }

        @Test
        void findActiveByScopeRespectsLimit() {
            for (int i = 0; i < 5; i++) {
                store.insert(createMemory("s_l" + i, "user1", "IDENTITY", "Memory " + i));
            }
            assertThat(store.findActiveByScope("user1", "", 3)).hasSize(3);
        }
    }

    // ==================== 衰减 / 归档 ====================

    @Nested
    class DecayAndArchive {

        @Test
        void batchDecayReducesConfidence() {
            Memory m = createMemory("decay1", "user1", "PRACTICE", "Old practice");
            m.setConfidence(0.8);
            m.setUpdatedAt(Instant.now().minus(10, java.time.temporal.ChronoUnit.DAYS));
            store.insert(m);

            int decayed = store.batchDecay("PRACTICE", 0.01);
            assertThat(decayed).isEqualTo(1);

            List<Memory> result = store.findActiveByScope("user1", "", 10);
            assertThat(result.get(0).getConfidence()).isCloseTo(0.72, org.assertj.core.data.Offset.offset(0.01));
        }

        @Test
        void archiveByIdArchivesMemory() {
            store.insert(createMemory("archid1", "user1", "IDENTITY", "Archive me"));
            store.archiveById("archid1");

            // Archived memory should not appear in findActiveByScope
            assertThat(store.findActiveByScope("user1", "", 10)).isEmpty();
        }

        @Test
        void touchAccessedBumpsConfidence() {
            Memory m = createMemory("touch1", "user1", "IDENTITY", "Touch me");
            m.setConfidence(0.5);
            store.insert(m);

            store.touchAccessed(List.of("touch1"));

            List<Memory> result = store.findActiveByScope("user1", "", 10);
            assertThat(result.get(0).getConfidence()).isCloseTo(0.6, org.assertj.core.data.Offset.offset(0.01));
        }
    }

    // ==================== 计数 ====================

    @Nested
    class Counting {

        @Test
        void countTodayByTypeCountsCorrectly() {
            store.insert(createMemory("cnt1", "user1", "IDENTITY", "Today identity"));
            assertThat(store.countTodayByType("user1", "", MemoryType.IDENTITY)).isEqualTo(1);
        }

        @Test
        void countBySourceSessionCountsActiveFromMetadata() {
            Memory j1 = createMemory("j1", "user1", "PROJECT_JOURNAL", "Journal one");
            j1.setWorkspaceScope("wspace:demo");
            j1.setMetadata("{\"sourceSessionId\":\"ses_a\",\"date\":\"2026-06-25\"}");
            store.insert(j1);

            Memory j2 = createMemory("j2", "user1", "PROJECT_JOURNAL", "Journal two");
            j2.setWorkspaceScope("wspace:demo");
            j2.setMetadata("{\"sourceSessionId\":\"ses_a\",\"date\":\"2026-06-25\"}");
            store.insert(j2);

            Memory other = createMemory("j3", "user1", "PROJECT_JOURNAL", "Other session");
            other.setWorkspaceScope("wspace:demo");
            other.setMetadata("{\"sourceSessionId\":\"ses_b\",\"date\":\"2026-06-25\"}");
            store.insert(other);

            assertThat(store.countBySourceSession("user1", "wspace:demo", MemoryType.PROJECT_JOURNAL, "ses_a"))
                    .isEqualTo(2);
            assertThat(store.countBySourceSession("user1", "wspace:demo", MemoryType.PROJECT_JOURNAL, "ses_b"))
                    .isEqualTo(1);
        }
    }

    // ==================== 画像 ====================

    @Nested
    class Portrait {

        @Test
        void findPortraitReturnsProjectPortrait() {
            store.insert(createMemory("port1", "user1", "IDENTITY", "Not portrait"));
            Memory portrait = createMemory("port2", "user1", "PROJECT_PORTRAIT", "Project description");
            portrait.setWorkspaceScope("wspace1");
            store.insert(portrait);

            Memory found = store.findPortrait("user1", "wspace1");
            assertThat(found).isNotNull();
            assertThat(found.getId()).isEqualTo("port2");
        }
    }

    // ==================== 去重 ====================

    @Nested
    class Dedup {

        @Test
        void findSimilarReturnsMostSimilar() {
            float[] vec1 = {1.0f, 0.0f, 0.0f};
            float[] vec2 = {0.0f, 1.0f, 0.0f};
            float[] query = {0.9f, 0.1f, 0.0f};

            Memory m1 = createMemory("dedup1", "user1", "PRACTICE", "Practice 1");
            m1.setEmbeddingVector(vec1);
            store.insert(m1);

            Memory m2 = createMemory("dedup2", "user1", "PRACTICE", "Practice 2");
            m2.setEmbeddingVector(vec2);
            store.insert(m2);

            Memory found = store.findSimilar("user1", "", MemoryType.PRACTICE, query);
            assertThat(found).isNotNull();
            assertThat(found.getId()).isEqualTo("dedup1");
        }
    }

    // ==================== Workspace 分组 ====================

    @Nested
    class WorkspaceGroups {

        @Test
        void findAllActiveWorkspaceGroups() {
            Memory m1 = createMemory("wg1", "user1", "IDENTITY", "Global");
            m1.setWorkspaceScope("");
            store.insert(m1);

            Memory m2 = createMemory("wg2", "user1", "PRACTICE", "Scoped");
            m2.setWorkspaceScope("wspace1");
            store.insert(m2);

            List<String[]> groups = store.findAllActiveWorkspaceGroups();
            assertThat(groups).hasSize(2);
        }
    }

    // ==================== 辅助方法 ====================

    private Memory createMemory(String id, String userId, String type, String content) {
        Memory m = new Memory();
        m.setId(id);
        m.setUserId(userId);
        m.setMemoryType(type);
        m.setContent(content);
        m.setStatus("ACTIVE");
        m.setConfidence(1.0);
        m.setWorkspaceScope("");
        m.setCreatedAt(Instant.now());
        m.setUpdatedAt(Instant.now());
        return m;
    }

    private void deleteRecursive(Path dir) throws IOException {
        if (Files.exists(dir)) {
            Files.walk(dir).sorted(java.util.Comparator.reverseOrder())
                .forEach(p -> { try { Files.deleteIfExists(p); } catch (IOException ignored) {} });
        }
    }
}
