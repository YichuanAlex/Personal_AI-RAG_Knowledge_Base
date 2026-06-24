package com.winning.ihs.agentrt.chat.group;

import com.winning.ihs.agentrt.asset.group.GroupInfo;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class GroupConvergenceTest {

    private GroupInfo.Convergence cfg(int maxRounds, long maxDuration) {
        GroupInfo.Convergence c = new GroupInfo.Convergence();
        c.setMaxRounds(maxRounds);
        c.setMaxDurationMs(maxDuration);
        return c;
    }

    @Test
    void hardLimitMaxRoundsForcesConverge() {
        var d = GroupConvergence.evaluateHardLimits(4, 1000, cfg(4, 600_000));
        assertThat(d.shouldConverge()).isTrue();
        assertThat(d.reason()).isEqualTo("max_rounds");
    }

    @Test
    void hardLimitMaxDurationForcesConverge() {
        var d = GroupConvergence.evaluateHardLimits(1, 999_999, cfg(5, 600_000));
        assertThat(d.shouldConverge()).isTrue();
        assertThat(d.reason()).isEqualTo("max_duration");
    }

    @Test
    void underLimitsContinues() {
        var d = GroupConvergence.evaluateHardLimits(2, 1000, cfg(5, 600_000));
        assertThat(d.shouldConverge()).isFalse();
        assertThat(d.reason()).isEqualTo("continue");
    }
}
