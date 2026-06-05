package com.winning.ihs.agentrt.core.resource;

import com.winning.ihs.agentrt.core.config.AgentRTProp;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Files;
import java.nio.file.Path;

import static org.assertj.core.api.Assertions.assertThat;

class ResourceServiceA2uiScanTest {

    @TempDir
    Path tempDir;

    private String originalRepoRoot;
    private String originalSystemUrl;

    @BeforeEach
    void saveConfig() {
        AgentRTProp props = AgentRTProp.INSTANCE;
        originalRepoRoot = props.getDigitalSpace().getRepoRoot();
        originalSystemUrl = props.getDigitalSpace().getSystem().getUrl();
        props.getDigitalSpace().getSystem().setUrl(null);
        props.getDigitalSpace().getAgents().setUrl(null);
        props.getDigitalSpace().getDoppel().setBaseUrl(null);
    }

    @AfterEach
    void restoreConfig() {
        AgentRTProp props = AgentRTProp.INSTANCE;
        props.getDigitalSpace().setRepoRoot(originalRepoRoot);
        props.getDigitalSpace().getSystem().setUrl(originalSystemUrl);
    }

    @Test
    void scanAllFindsA2uiUnderRepoRootWhenResourceDirExists() throws Exception {
        AgentRTProp props = AgentRTProp.INSTANCE;
        props.setRootDir(tempDir.toString());
        props.getDigitalSpace().setRepoRoot("dspace");

        Path system = tempDir.resolve("dspace/system");
        Files.createDirectories(system.resolve("resource/skills"));
        Path form = system.resolve("a2ui/4.排班确认.json");
        Files.createDirectories(form.getParent());
        Files.writeString(form, """
                {"surfaceId":"schedule_confirm","catalogMeta":{"mode":"blocking"}}
                """);

        ResourceService service = new ResourceService();
        service.scanAll();

        assertThat(service.getA2uiDirs()).isNotEmpty();
        assertThat(service.listByType(ResourceType.A2UI))
                .extracting(ResourceEntry::getName)
                .anyMatch(name -> name.contains("排班确认") || "4.排班确认".equals(name));
    }
}
