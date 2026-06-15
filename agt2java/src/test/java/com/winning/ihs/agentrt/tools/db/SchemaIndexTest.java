package com.winning.ihs.agentrt.tools.db;

import com.winning.ihs.agentrt.base.server.RequestCtx;
import com.winning.ihs.agentrt.core.config.AgentRTProp;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Files;
import java.nio.file.Path;

import static org.assertj.core.api.Assertions.assertThat;

class SchemaIndexTest {

    @TempDir
    Path repoRoot;

    private String originalRootDir;
    private String originalRepoRoot;

    @BeforeEach
    void setUp() throws Exception {
        AgentRTProp props = AgentRTProp.INSTANCE;
        originalRootDir = props.getRootDir();
        originalRepoRoot = props.getDgSpace().getRepoRoot();
        props.setRootDir(repoRoot.toString());
        props.getDgSpace().setRepoRoot("dspace");
        props.setModel("standalone");

        Path fixtureRoot = Path.of("src/test/resources/dgspace-dbs");
        copyFixture(fixtureRoot.resolve("system/dbs/db_connection.yaml"),
                repoRoot.resolve("dspace/system/dbs/db_connection.yaml"));
        copyFixture(fixtureRoot.resolve("system/dbs/primary/患者域.md"),
                repoRoot.resolve("dspace/system/dbs/primary/患者域.md"));
        copyFixture(fixtureRoot.resolve("system/dbs/primary/就诊域.md"),
                repoRoot.resolve("dspace/system/dbs/primary/就诊域.md"));

        RequestCtx.setCurrent("ses_schema", "usr_test", null);
        SchemaIndex.Cache.invalidateAll();
    }

    @AfterEach
    void tearDown() {
        RequestCtx.clear();
        SchemaIndex.Cache.invalidateAll();
        AgentRTProp props = AgentRTProp.INSTANCE;
        props.setRootDir(originalRootDir);
        props.getDgSpace().setRepoRoot(originalRepoRoot);
    }

    @Test
    void buildsIndexAndSearchTables() {
        DbScopeResult scope = DbScopeResolver.resolve(null);
        SchemaIndex index = SchemaIndex.build(scope);
        assertThat(index.hasAny()).isTrue();
        assertThat(index.tableCount("primary")).isEqualTo(4);
        var hits = index.search("primary", "门诊挂号", 5);
        assertThat(hits).isNotEmpty();
        assertThat(hits.get(0).entry().tableName()).isEqualTo("OUTPATIENT_REG");
    }

    @Test
    void detectsDuplicateTableAcrossDomains() {
        DbScopeResult scope = DbScopeResolver.resolve(null);
        SchemaIndex index = SchemaIndex.build(scope);
        assertThat(index.findTable("primary", "SHARED_DUP")).isNull();
        assertThat(index.findTableAnyDatasource("PATIENT_INFO")).isNotNull();
    }

    private static void copyFixture(Path src, Path dest) throws Exception {
        Files.createDirectories(dest.getParent());
        Files.copy(src, dest);
    }
}
