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

class DbSchemaToolTest {

    @TempDir
    Path repoRoot;

    private DbSchemaTool tool;

    @BeforeEach
    void setUp() throws Exception {
        tool = new DbSchemaTool();
        AgentRTProp props = AgentRTProp.INSTANCE;
        props.setRootDir(repoRoot.toString());
        props.getDgSpace().setRepoRoot("dspace");
        props.setModel("standalone");
        Path fixtureRoot = Path.of("src/test/resources/dgspace-dbs");
        copy(fixtureRoot.resolve("system/dbs/db_connection.yaml"), repoRoot.resolve("dspace/system/dbs/db_connection.yaml"));
        copy(fixtureRoot.resolve("system/dbs/primary/患者域.md"), repoRoot.resolve("dspace/system/dbs/primary/患者域.md"));
        copy(fixtureRoot.resolve("system/dbs/primary/就诊域.md"), repoRoot.resolve("dspace/system/dbs/primary/就诊域.md"));
        RequestCtx.setCurrent("ses_tool", "usr_test", null);
        SchemaIndex.Cache.invalidateAll();
    }

    @AfterEach
    void tearDown() {
        RequestCtx.clear();
        SchemaIndex.Cache.invalidateAll();
    }

    @Test
    void searchTablesActionReturnsHits() {
        Map<String, Object> result = tool.dbSchema("search_tables", "primary", null, "患者", null);
        assertThat(result).containsKey("output");
        assertThat(String.valueOf(result.get("output"))).contains("PATIENT_INFO");
    }

    private static void copy(Path src, Path dest) throws Exception {
        Files.createDirectories(dest.getParent());
        Files.copy(src, dest);
    }
}
