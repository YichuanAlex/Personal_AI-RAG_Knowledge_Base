package com.winning.ihs.agentrt.tools.db;

import com.winning.ihs.agentrt.base.server.RequestCtx;
import com.winning.ihs.agentrt.core.agents.AgentInfo;
import com.winning.ihs.agentrt.core.config.AgentRTProp;
import com.winning.ihs.agentrt.core.dgspace.DgSpaceRuntimeBinder;
import com.winning.ihs.agentrt.base.server.RequestCtx;
import com.winning.ihs.agentrt.core.memory.MemoryWorkspaceScope;
import com.winning.ihs.agentrt.core.project.InstanceContext;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.LinkedHashMap;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

class DbScopeResolverTest {

    @TempDir
    Path repoRoot;

    private String originalRootDir;
    private String originalRepoRoot;

    @BeforeEach
    void setUp() {
        AgentRTProp props = AgentRTProp.INSTANCE;
        originalRootDir = props.getRootDir();
        originalRepoRoot = props.getDgSpace().getRepoRoot();
        props.setRootDir(repoRoot.toString());
        props.getDgSpace().setRepoRoot("dspace");
        props.getDgSpace().getSystem().setUrl("http://example/system.git");
        props.getDgSpace().getAgents().setUrl("http://example/agents.git");
        props.getDeployment().setMode("standalone");
        RequestCtx.setCurrent("ses_test", "usr_test", null);
    }

    @AfterEach
    void tearDown() {
        RequestCtx.clear();
        InstanceContext.clear();
        AgentRTProp props = AgentRTProp.INSTANCE;
        props.setRootDir(originalRootDir);
        props.getDgSpace().setRepoRoot(originalRepoRoot);
    }

    @Test
    void mergesAgentDatasourceOverSystem() throws Exception {
        writeConfig(repoRoot.resolve("dspace/system/dbs/db_connection.yaml"), """
                default: primary
                datasources:
                  primary:
                    purpose: system primary
                    url: jdbc:oracle:thin:@//127.0.0.1:8098/system
                    username: SYS
                    password: sys
                """);
        writeConfig(repoRoot.resolve("dspace/agents/mdt/.agent/dbs/db_connection.yaml"), """
                default: primary
                datasources:
                  primary:
                    purpose: agent primary
                    url: jdbc:oracle:thin:@//127.0.0.1:8098/agent
                    username: AGENT
                    password: agent
                  readonly:
                    purpose: agent readonly
                    url: jdbc:oracle:thin:@//127.0.0.1:8098/readonly
                    username: RO
                    password: ro
                """);

        Map<String, Object> opts = new LinkedHashMap<>();
        opts.put(MemoryWorkspaceScope.OPTION_DGSPACE_AGENT_ID, "mdt");
        AgentInfo agent = AgentInfo.builder().name("mdt").options(opts).build();
        DgSpaceRuntimeBinder.bindForAgent(agent);

        DbScopeResult scope = DbScopeResolver.resolve(null);
        assertThat(scope.datasources()).containsKeys("primary", "readonly");
        assertThat(scope.purposes().get("primary")).isEqualTo("agent primary");
        assertThat(scope.defaultName()).isEqualTo("primary");
        assertThat(scope.datasources().get("primary").getUser()).isEqualTo("AGENT");
    }

    @Test
    void usesSessionSelectedWhenValid() throws Exception {
        writeConfig(repoRoot.resolve("dspace/system/dbs/db_connection.yaml"), """
                default: primary
                datasources:
                  primary:
                    url: jdbc:oracle:thin:@//127.0.0.1:8098/system
                    username: SYS
                    password: sys
                  analytics:
                    url: jdbc:oracle:thin:@//127.0.0.1:8098/analytics
                    username: AN
                    password: an
                """);

        DbScopeResult scope = DbScopeResolver.resolve("analytics");
        assertThat(scope.effectiveName()).isEqualTo("analytics");
        assertThat(scope.resolveName(null)).isEqualTo("analytics");
    }

    private static void writeConfig(Path path, String yaml) throws Exception {
        Files.createDirectories(path.getParent());
        Files.writeString(path, yaml);
    }
}
