package com.winning.ihs.agentrt.chat.group;

import com.winning.ihs.agentrt.asset.group.GroupInfo;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/** GroupConvergence 三层收敛信号判定（纯函数）。 */
class GroupConvergenceTest {

    private GroupInfo.Convergence cfg(int maxRounds, long maxDuration, int quiet, boolean requireNoObj) {
        GroupInfo.Convergence c = new GroupInfo.Convergence();
        c.setMaxRounds(maxRounds);
        c.setMaxDurationMs(maxDuration);
        c.setQuietRounds(quiet);
        c.setRequireNoObjection(requireNoObj);
        return c;
    }

    @Test
    void hardLimitMaxRoundsForcesConverge() {
        var d = GroupConvergence.evaluate(List.of(
                new GroupConvergence.Signal(1, "agree", true, 0)
        ), 4, 1000, cfg(4, 600_000, 2, true));
        assertThat(d.shouldConverge()).isTrue();
        assertThat(d.reason()).isEqualTo("max_rounds");
    }

    @Test
    void hardLimitMaxDurationForcesConverge() {
        var d = GroupConvergence.evaluate(List.of(
                new GroupConvergence.Signal(1, "propose", true, 1)
        ), 1, 999_999, cfg(5, 600_000, 2, true));
        assertThat(d.shouldConverge()).isTrue();
        assertThat(d.reason()).isEqualTo("max_duration");
    }

    @Test
    void quietRoundsTriggerConvergeWhenNoObjection() {
        var d = GroupConvergence.evaluate(List.of(
                new GroupConvergence.Signal(1, "agree", false, 0),
                new GroupConvergence.Signal(2, "neutral", false, 0)
        ), 2, 1000, cfg(5, 600_000, 2, true));
        assertThat(d.shouldConverge()).isTrue();
        assertThat(d.reason()).isEqualTo("quiet_rounds");
    }

    @Test
    void quietButObjectionNeedsArbitration() {
        var d = GroupConvergence.evaluate(List.of(
                new GroupConvergence.Signal(1, "object", false, 1),
                new GroupConvergence.Signal(2, "neutral", false, 0)
        ), 2, 1000, cfg(5, 600_000, 2, true));
        assertThat(d.shouldConverge()).isFalse();
        assertThat(d.needsArbitration()).isTrue();
        assertThat(d.reason()).isEqualTo("quiet_but_objection");
    }

    @Test
    void consensusConvergesWhenAllAgreeNoConcerns() {
        var d = GroupConvergence.evaluate(List.of(
                new GroupConvergence.Signal(1, "agree", true, 0),
                new GroupConvergence.Signal(1, "agree", true, 0)
        ), 1, 1000, cfg(5, 600_000, 3, true));
        assertThat(d.shouldConverge()).isTrue();
        assertThat(d.reason()).isEqualTo("consensus");
    }

    @Test
    void pendingObjectionWithNewInfoContinuesButFlagsArbitration() {
        var d = GroupConvergence.evaluate(List.of(
                new GroupConvergence.Signal(1, "object", true, 2)
        ), 1, 1000, cfg(5, 600_000, 3, true));
        assertThat(d.shouldConverge()).isFalse();
        assertThat(d.needsArbitration()).isTrue();
        assertThat(d.reason()).isEqualTo("pending_objection");
    }
}
