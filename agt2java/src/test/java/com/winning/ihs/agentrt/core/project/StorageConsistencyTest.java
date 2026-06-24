package com.winning.ihs.agentrt.core.project;

import com.winning.ihs.agentrt.base.model.Memory;
import com.winning.ihs.agentrt.base.model.JobDef;
import com.winning.ihs.agentrt.core.config.AgentRTProp;
import org.junit.jupiter.api.*;

import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Storage 读写一致性测试 — 验证 Storage.write/read/list 对不同模型类型的兼容性。
 */
class StorageConsistencyTest {

    private Path tempDir;
    private AutoCloseable isolated;

    @BeforeEach
    void setUp() throws Exception {
        tempDir = Files.createTempDirectory("storage-consistency-test");
        AgentRTProp.INSTANCE.getStore().setMode("disk");
        isolated = StorageTestSupport.isolate(tempDir);
    }

    @AfterEach
    void tearDown() throws Exception {
        if (isolated != null) isolated.close();
        AgentRTProp.INSTANCE.getStore().setMode("db");
        deleteRecursive(tempDir);
    }

    @Test
    void jobDefWriteReadConsistency() {
        JobDef def = new JobDef();
        def.setJobKey("test:scope:job1");
        def.setSource("test");
        def.setScope("scope");
        def.setName("job1");
        def.setHandler("handler1");
        def.setRunMode("BEAN");
        def.setTriggerType("fixed_delay");
        def.setTriggerExpr("fixed_delay:5m");
        def.setRouteStrategy("any");
        def.setMisfireStrategy("IGNORE");
        def.setBlockStrategy("SERIAL");
        def.setTimeoutSec(3600);
        def.setMaxRetries(0);
        def.setRetryIntervalSec(0);
        def.setEnabled(1);
        def.setVersion(1);
        def.setNextFireAt(System.currentTimeMillis());
        def.setCreatedAt(System.currentTimeMillis());
        def.setUpdatedAt(System.currentTimeMillis());

        String[] key = new String[]{"jobdef", "scope", "test:scope:job1"};
        Storage.write(key, def);

        // Read back directly
        JobDef read = Storage.read(key, JobDef.class);
        assertThat(read).isNotNull();
        assertThat(read.getJobKey()).isEqualTo("test:scope:job1");
        assertThat(read.getName()).isEqualTo("job1");
    }

    @Test
    void memoryWriteReadConsistency() throws java.io.IOException {
        Memory m = new Memory();
        m.setId("mem_test1");
        m.setUserId("user1");
        m.setMemoryType("IDENTITY");
        m.setContent("Test content for storage");
        m.setStatus("ACTIVE");
        m.setConfidence(1.0);
        m.setWorkspaceScope("");
        m.setCreatedAt(Instant.now());
        m.setUpdatedAt(Instant.now());

        String[] key = new String[]{"memory", "user1", "mem_test1"};
        Storage.write(key, m);

        // Check file on disk
        Path filePath = Path.of(Storage.state().dir(), "memory", "user1", "mem_test1.json");
        assertThat(Files.exists(filePath)).isTrue();

        // Read back via Storage.read (uses Storage's ObjectMapper with FAIL_ON_UNKNOWN_PROPERTIES disabled)
        Memory read = Storage.read(key, Memory.class);
        assertThat(read).isNotNull();
        assertThat(read.getId()).isEqualTo("mem_test1");
        assertThat(read.getContent()).isEqualTo("Test content for storage");
    }

    @Test
    void stringWriteAndReadViaList() {
        String[] key = new String[]{"test", "sub", "test_key"};
        Storage.write(key, "test_value");

        List<String[]> keys = Storage.list(new String[]{"test", "sub"});
        assertThat(keys).isNotEmpty();

        // Read back using list-found key
        String read = Storage.read(keys.get(0), String.class);
        // Note: Storage.read for String.class returns raw file content (JSON-quoted)
        assertThat(read).contains("test_value");
    }

    // ==================== 辅助方法 ====================

    private void deleteRecursive(Path dir) throws java.io.IOException {
        if (Files.exists(dir)) {
            Files.walk(dir).sorted(java.util.Comparator.reverseOrder())
                .forEach(p -> { try { Files.deleteIfExists(p); } catch (java.io.IOException ignored) {} });
        }
    }
}
