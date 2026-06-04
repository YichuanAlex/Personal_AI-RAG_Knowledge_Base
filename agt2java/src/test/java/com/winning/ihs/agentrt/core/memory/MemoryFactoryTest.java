package com.winning.ihs.agentrt.core.memory;

import com.winning.ihs.agentrt.core.config.AgentRTProp;
import com.winning.ihs.agentrt.core.config.StoreConfig;
import com.winning.ihs.agentrt.core.config.MemoryConfig;
import org.junit.jupiter.api.*;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Files;
import java.nio.file.Path;

import static org.assertj.core.api.Assertions.assertThat;

class MemoryFactoryTest {

    @TempDir
    Path tmpDir;

    private String savedStoreMode;
    private String savedRootDir;
    private boolean savedEnabled;

    @BeforeEach
    void captureConfig() {
        var props = AgentRTProp.INSTANCE;
        savedStoreMode = props.getStore().getModeName();
        savedRootDir = props.getRootDir();
        savedEnabled = props.getMemory().isEnabled();
    }

    @AfterEach
    void restoreConfig() {
        MemoryFactory.reset();
        var props = AgentRTProp.INSTANCE;
        props.getStore().setMode(savedStoreMode);
        props.getDeployment().setMode(props.getStore().legacyDeploymentMode());
        props.setRootDir(savedRootDir);
        props.getMemory().setEnabled(savedEnabled);
    }

    @Test
    void resolveMemoryBaseDirUsesStandaloneConfig() {
        var props = AgentRTProp.INSTANCE;
        // rootDir 控制所有运行路径的根，memory 目录为 {rootDir}/data/memory
        props.setRootDir(tmpDir.resolve("custom-memory").toString());

        Path resolved = MemoryFactory.resolveMemoryBaseDir(props);
        assertThat(resolved).isEqualTo(tmpDir.resolve("custom-memory/data/memory").normalize());
    }

    @Test
    void standaloneCreatesFileStoreUnderMemoryDir() throws Exception {
        Path memoryRoot = tmpDir.resolve("mem-root");
        var props = AgentRTProp.INSTANCE;
        props.getStore().setMode("disk");
        // rootDir 控制运行路径根，memory 目录为 {rootDir}/data/memory
        props.setRootDir(memoryRoot.toString());
        props.getMemory().setEnabled(true);

        MemoryFactory.reset();
        var store = MemoryFactory.create(props, null);
        store.write("my-project", "usr_default", "MEMORY", "hello disk");

        Path file = memoryRoot.resolve("data/memory/my-project/usr_default/_global/MEMORY.md");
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
