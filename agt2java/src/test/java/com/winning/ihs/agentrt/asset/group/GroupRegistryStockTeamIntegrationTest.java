package com.winning.ihs.agentrt.asset.group;

import com.winning.ihs.agentrt.asset.dgspace.DgspaceTestSupport;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIf;

import static org.assertj.core.api.Assertions.assertThat;

/** 加载仓库内真实 stock-team bundle（需 dgspace 路径存在）。 */
@EnabledIf("com.winning.ihs.agentrt.asset.dgspace.DgspaceTestSupport#isRepoPresent")
class GroupRegistryStockTeamIntegrationTest {

    @Test
    void loadsStockTeamFromDgspace() {
        try (DgspaceTestSupport.Session ignored = DgspaceTestSupport.open()) {
            GroupInfo g = GroupRegistry.get("stock-team");
            assertThat(g).isNotNull();
            assertThat(g.getCoordinatorAgent()).isEqualTo("stkhds");
            assertThat(g.getMembers()).hasSizeGreaterThanOrEqualTo(5);
            assertThat(g.getBundleRoot()).contains(".agent");
            assertThat(g.getDispatch().isAutoAssign()).isFalse();

            GroupMember emolin = g.findMember("emolin");
            assertThat(emolin).isNotNull();
            assertThat(emolin.getOnCallDefault()).isNotBlank();
            assertThat(emolin.getSkills().getAllow()).contains("主线预测");

            assertThat(g.resolveMemberIdByAgent("seat-emolin")).isEqualTo("emolin");
            assertThat(GroupRegistry.findByCoordinatorAgent("stkhds")).isNotNull();
        }
    }
}
