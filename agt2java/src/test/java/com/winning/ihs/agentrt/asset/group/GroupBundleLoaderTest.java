package com.winning.ihs.agentrt.asset.group;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;

import static org.assertj.core.api.Assertions.assertThat;

class GroupBundleLoaderTest {

    @TempDir
    Path tempDir;

    @Test
    void loadsGroupMdWithSeats() throws IOException {
        Path groupDir = tempDir.resolve("stock-team");
        Path agentDir = groupDir.resolve(".agent");
        Path seatsDir = agentDir.resolve("seats");
        Files.createDirectories(seatsDir.resolve("emolin"));
        Files.createDirectories(seatsDir.resolve("coordinator"));

        Files.writeString(agentDir.resolve("group.md"), GROUP_MD);
        Files.writeString(seatsDir.resolve("emolin/seat.yaml"), EMOLIN_SEAT);
        Files.writeString(seatsDir.resolve("coordinator/seat.yaml"), COORD_SEAT);

        GroupInfo g = GroupBundleLoader.load("stock-team", groupDir);

        assertThat(g.getId()).isEqualTo("stock-team");
        assertThat(g.getDisplayName()).isEqualTo("短线操盘");
        assertThat(g.getCoordinatorAgent()).isEqualTo("stkhds");
        assertThat(g.getBundleRoot()).endsWith(".agent");
        assertThat(g.getProtocolMarkdown()).contains("受保护空间");
        assertThat(g.getMembers()).hasSize(1);

        GroupMember emolin = g.findMember("emolin");
        assertThat(emolin).isNotNull();
        assertThat(emolin.getKind()).isEqualTo(GroupSeatRef.Kind.AVATAR);
        assertThat(emolin.getOnCallDefault()).contains("定调");
        assertThat(emolin.getSkills().getAllow()).containsExactly("主线预测");
        assertThat(emolin.getMcp().getAllow()).contains("tdx", "tushare-mcp");

        assertThat(g.getCoordinatorSeat()).isNotNull();
        assertThat(g.getCoordinatorSeat().isCoordinator()).isTrue();
        assertThat(g.getCoordinatorSeat().getSkills().getDeny()).contains("*");

        assertThat(g.getDispatch().isAutoAssign()).isFalse();
        assertThat(g.getDispatch().getRoutes()).hasSize(1);
        assertThat(g.getDispatch().getRoutes().get(0).getAssign()).isEqualTo("emolin");

        assertThat(g.getWorkspaceRoot()).endsWith("stock-team");
    }

    @Test
    void registryPrefersBundleOverLegacyYaml() throws IOException {
        Path groupDir = tempDir.resolve("demo");
        Path agentDir = groupDir.resolve(".agent");
        Files.createDirectories(agentDir.resolve("seats/emolin"));
        Files.writeString(agentDir.resolve("group.md"), MINIMAL_GROUP_MD);
        Files.writeString(agentDir.resolve("seats/emolin/seat.yaml"), """
                seat_id: emolin
                kind: avatar
                user_code: admin
                avatar_id: emolin
                role: test
                """);
        Files.writeString(groupDir.resolve("group.yaml"), """
                id: legacy-id
                display_name: legacy
                coordinator:
                  agent: old
                members: []
                """);

        GroupInfo g = GroupRegistry.loadGroupDir("demo", groupDir);
        assertThat(g.getId()).isEqualTo("demo-team");
        assertThat(g.getBundleRoot()).isNotNull();
    }

    private static final String GROUP_MD = """
            ---
            id: stock-team
            display_name: 短线操盘
            coordinator:
              agent: stkhds
              seat: seats/coordinator/seat.yaml
            members:
              - id: emolin
                seat: seats/emolin/seat.yaml
            routing_hints:
              auto_assign: false
              routes:
                - { match: "/情绪/", seat: emolin }
            ---
            # 受保护空间
            """;

    private static final String MINIMAL_GROUP_MD = """
            ---
            id: demo-team
            display_name: Demo
            coordinator:
              agent: stkhds
            members:
              - id: emolin
                seat: seats/emolin/seat.yaml
            ---
            """;

    private static final String EMOLIN_SEAT = """
            seat_id: emolin
            kind: avatar
            user_code: admin
            avatar_id: emolin
            role: 情绪席
            skills:
              allow: [主线预测]
            mcp:
              allow: [tdx, tushare-mcp]
            on_call:
              default: 请先定调
            """;

    private static final String COORD_SEAT = """
            agent: stkhds
            is_coordinator: true
            skills:
              allow: []
              deny: ["*"]
            """;
}
