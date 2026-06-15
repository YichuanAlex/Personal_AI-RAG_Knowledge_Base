package com.winning.ihs.agentrt.tools.db;

import com.winning.ihs.agentrt.base.server.RequestCtx;
import com.winning.ihs.agentrt.core.config.AgentRTProp;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

class DbHelpToolTest {

    @TempDir
    Path repoRoot;

    private DbHelpTool tool;

    @BeforeEach
    void setUp() throws Exception {
        tool = new DbHelpTool();
        AgentRTProp props = AgentRTProp.INSTANCE;
        props.setRootDir(repoRoot.toString());
        props.getDgSpace().setRepoRoot("dspace");
        props.setModel("standalone");
        Path fixtureRoot = Path.of("src/test/resources/dgspace-dbs");
        copy(fixtureRoot.resolve("system/dbs/db_connection.yaml"), repoRoot.resolve("dspace/system/dbs/db_connection.yaml"));
        copy(fixtureRoot.resolve("system/dbs/primary/患者域.md"), repoRoot.resolve("dspace/system/dbs/primary/患者域.md"));
        copy(fixtureRoot.resolve("system/dbs/primary/就诊域.md"), repoRoot.resolve("dspace/system/dbs/primary/就诊域.md"));
        RequestCtx.setCurrent("ses_help", "usr_test", null);
        SchemaIndex.Cache.invalidateAll();
    }

    @AfterEach
    void tearDown() {
        RequestCtx.clear();
        SchemaIndex.Cache.invalidateAll();
    }

    @Test
    void returnsTableSection() {
        Map<String, Object> result = tool.dbHelp("PATIENT_INFO", "primary", null);
        assertThat(result).containsKey("output");
        assertThat(String.valueOf(result.get("output"))).contains("PATIENT_NAME");
    }

    @Test
    void requiresDomainWhenAmbiguous() {
        Map<String, Object> result = tool.dbHelp("SHARED_DUP", "primary", null);
        assertThat(result).containsKey("error");
        assertThat(String.valueOf(result.get("error"))).contains("domain");
    }

    private static void copy(Path src, Path dest) throws Exception {
        Files.createDirectories(dest.getParent());
        Files.copy(src, dest);
    }
}
