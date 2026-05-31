package com.winning.ihs.agentrt.core.memory;

import com.winning.ihs.agentrt.core.config.AgentRTProp;
import com.winning.ihs.agentrt.core.config.DeploymentConfig;
import com.winning.ihs.agentrt.core.config.MemoryConfig;
import org.junit.jupiter.api.*;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

class MemoryFactoryTest {

    @TempDir
    Path tmpDir;

    private String savedMode;
    private Map<String, Object> savedStandalone;
    private boolean savedEnabled;

    @BeforeEach
    void captureConfig() {
        var props = AgentRTProp.INSTANCE;
        savedMode = props.getDeployment().getMode();
        savedStandalone = props.getDeployment().getStandalone();
        savedEnabled = props.getMemory().isEnabled();
    }

    @AfterEach
    void restoreConfig() {
        MemoryFactory.reset();
        var props = AgentRTProp.INSTANCE;
        props.getDeployment().setMode(savedMode);
        props.getDeployment().setStandalone(savedStandalone);
        props.getMemory().setEnabled(savedEnabled);
    }

    @Test
    void resolveMemoryBaseDirUsesStandaloneConfig() {
        var props = AgentRTProp.INSTANCE;
        props.getDeployment().setStandalone(Map.of("memoryDir", tmpDir.resolve("custom-memory").toString()));

        Path resolved = MemoryFactory.resolveMemoryBaseDir(props);
        assertThat(resolved).isEqualTo(tmpDir.resolve("custom-memory").normalize());
    }

    @Test
    void standaloneCreatesFileStoreUnderMemoryDir() throws Exception {
        Path memoryRoot = tmpDir.resolve("mem-root");
        var props = AgentRTProp.INSTANCE;
        props.getDeployment().setMode("standalone");
        props.getDeployment().setStandalone(Map.of("memoryDir", memoryRoot.toString()));
        props.getMemory().setEnabled(true);

        MemoryFactory.reset();
        var store = MemoryFactory.create(props, null);
        store.write("my-project", "usr_default", "MEMORY", "hello disk");

        Path file = memoryRoot.resolve("my-project/usr_default/_global/MEMORY.md");
        assertThat(Files.exists(file)).isTrue();
        assertThat(Files.readString(file)).isEqualTo("hello disk");
    }

    @Test
    void disabledMemoryReturnsNullStore() {
        var props = AgentRTProp.INSTANCE;
        props.getMemory().setEnabled(false);
        MemoryFactory.reset();

        var store = MemoryFactory.create(props, null);
        assertThat(store.get("d", "u", "p")).isNull();
        assertThat(store.write("d", "u", "p", "c")).isNull();
    }
}
