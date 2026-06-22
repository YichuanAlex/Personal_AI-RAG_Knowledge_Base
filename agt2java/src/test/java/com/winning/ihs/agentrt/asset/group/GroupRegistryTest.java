package com.winning.ihs.agentrt.asset.group;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;

import static org.assertj.core.api.Assertions.assertThat;

/** GroupRegistry.parse 解析校验 — 覆盖 agent / avatar / 席位三类成员。 */
class GroupRegistryTest {

    @TempDir
    Path tempDir;

    private static final String CLINICAL = """
            id: clinical-team
            display_name: 临床协作组
            description: 测试组
            coordinator:
              agent: mdtms
            goal:
              mode: until_complete
              max_rounds: 5
            members:
              - kind: agent
                id: emrqc
                role: 质控专员
                capabilities: [病历质控, 规则校验]
                tools_hint: [emrqc_*]
              - kind: avatar
                user_code: admin
                avatar_id: emrwrt
                role: 病历书写分身
            dispatch:
              strategy: capability_match
              max_parallel: 3
              default_timeout_ms: 300000
              routes:
                - when: "/质控|QC/"
                  assign: emrqc
                - when: "/书写/"
                  assign: "avatar:admin/emrwrt"
            discussion:
              enabled: true
              turn_taking:
                mode: coordinator
                intra_round: adaptive
                max_speakers_per_round: 3
              convergence:
                mode: hybrid
                max_rounds: 4
                quiet_rounds: 2
                require_no_objection: true
            """;

    private static final String SEAT = """
            id: stock-team
            display_name: 短线操盘圆桌
            coordinator:
              agent: stkhds
            goal:
              mode: until_complete
              max_rounds: 3
            members:
              - kind: avatar
                id: emolin
                user_code: admin
                avatar_id: emolin
                role: 情绪周期与主线分析师
                capabilities: [情绪阶段判定, 主线识别]
              - kind: avatar
                id: ldrone
                user_code: admin
                avatar_id: ldrone
                role: 龙一与中军研判师
            decision:
              priority: [资金验真, 主线贴合]
              veto_seats: [fundfl, riskct]
              disclaimer: 不构成投资建议
            """;

    @Test
    void parsesAgentAndAvatarMembers() throws IOException {
        GroupInfo g = GroupRegistry.parse("clinical-team", tempDir, CLINICAL);

        assertThat(g.getId()).isEqualTo("clinical-team");
        assertThat(g.getCoordinatorAgent()).isEqualTo("mdtms");
        assertThat(g.getGoal().getMaxRounds()).isEqualTo(5);
        assertThat(g.getMembers()).hasSize(2);

        GroupMember qc = g.findMember("emrqc");
        assertThat(qc).isNotNull();
        assertThat(qc.getKind()).isEqualTo(GroupSeatRef.Kind.AGENT);
        assertThat(qc.resolveExecutorAgent()).isEqualTo("emrqc");
        assertThat(qc.getAgent()).isEqualTo("emrqc");
        assertThat(qc.getCapabilities()).contains("病历质控");

        GroupMember avatar = g.findMember("avatar:admin/emrwrt");
        assertThat(avatar).isNotNull();
        assertThat(avatar.getKind()).isEqualTo(GroupSeatRef.Kind.AVATAR);
        assertThat(avatar.getAvatarUserCode()).isEqualTo("admin");
        assertThat(avatar.getAvatarId()).isEqualTo("emrwrt");

        assertThat(g.getDispatch().getRoutes()).hasSize(2);
        assertThat(g.getDiscussion().isEnabled()).isTrue();
        assertThat(g.getDiscussion().getConvergence().getQuietRounds()).isEqualTo(2);
    }

    @Test
    void parsesAvatarSeatMembers() {
        GroupInfo g = GroupRegistry.parse("stock-team", tempDir, SEAT);

        assertThat(g.getCoordinatorAgent()).isEqualTo("stkhds");
        assertThat(g.getMembers()).hasSize(2);
        GroupMember seat1 = g.findMember("emolin");
        GroupMember seat2 = g.findMember("ldrone");
        assertThat(seat1.getKind()).isEqualTo(GroupSeatRef.Kind.AVATAR);
        assertThat(seat2.getKind()).isEqualTo(GroupSeatRef.Kind.AVATAR);
        assertThat(seat1.getAvatarId()).isEqualTo("emolin");
        assertThat(seat2.getAvatarId()).isEqualTo("ldrone");

        assertThat(g.getDecision()).isNotNull();
        assertThat(g.getDecision().getPriority()).containsExactly("资金验真", "主线贴合");
        assertThat(g.getDecision().getVetoSeats()).contains("fundfl");
    }

    @Test
    void rosterMarkdownLoadedWhenPresent() throws IOException {
        Path dir = tempDir.resolve("clinical-team");
        Files.createDirectories(dir);
        Files.writeString(dir.resolve("roster.md"), "# 名册\n- emrqc");
        GroupInfo g = GroupRegistry.parse("clinical-team", dir, CLINICAL);
        assertThat(g.getRosterMarkdown()).contains("emrqc");
    }
}
