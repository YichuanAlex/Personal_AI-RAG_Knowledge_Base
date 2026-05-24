package com.winning.ihs.agentrt.base.utils;

import org.junit.jupiter.api.Test;

import java.time.LocalDateTime;
import java.time.ZoneId;

import static org.assertj.core.api.Assertions.assertThat;

class AgentRtTimeTest {

    @Test
    void formatAndParseRoundTrip() {
        long millis = LocalDateTime.of(2026, 5, 2, 11, 44, 55)
                .atZone(ZoneId.of("Asia/Shanghai"))
                .toInstant()
                .toEpochMilli();
        String formatted = AgentRtTime.format(millis);
        assertThat(formatted).isEqualTo("2026-05-02 11:44:55");
        assertThat(AgentRtTime.parse(formatted)).isEqualTo(millis);
    }

    @Test
    void parseLegacyMillisString() {
        assertThat(AgentRtTime.parse("1779165159860")).isEqualTo(1779165159860L);
    }
}
