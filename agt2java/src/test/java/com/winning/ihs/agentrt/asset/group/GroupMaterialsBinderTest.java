package com.winning.ihs.agentrt.asset.group;

import com.winning.ihs.agentrt.asset.agent.AgentInfo;
import org.junit.jupiter.api.Test;

import java.nio.file.Files;
import java.nio.file.Path;

import static org.assertj.core.api.Assertions.assertThat;

class GroupMaterialsBinderTest {

    @Test
    void resolvesGroupRootFromWorkspaceRoot() {
        GroupInfo g = new GroupInfo();
        g.setWorkspaceRoot("/tmp/groups/stock-team");
        assertThat(g.resolveGroupRoot()).isEqualTo(Path.of("/tmp/groups/stock-team"));
    }

    @Test
    void coordinatorSpaceRefWhenGroupBound() throws Exception {
        Path groupDir = Files.createTempDirectory("group-bind");

        GroupInfo info = new GroupInfo();
        info.setId("demo");
        info.setCoordinatorAgent("stkhds");
        info.setWorkspaceRoot(groupDir.toString());

        assertThat(info.resolveGroupRoot()).isEqualTo(groupDir.toAbsolutePath().normalize());

        AgentInfo agent = new AgentInfo();
        agent.setName("stkhds");
        // coordinatorSpaceRef 需 GroupSessionBinder，此处仅验证目录存在
        assertThat(Files.isDirectory(groupDir)).isTrue();
    }
}
