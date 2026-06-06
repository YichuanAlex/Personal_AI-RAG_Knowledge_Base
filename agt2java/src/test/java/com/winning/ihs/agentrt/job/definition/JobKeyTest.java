package com.winning.ihs.agentrt.job.definition;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class JobKeyTest {

    @Test
    void formatsCanonicalKey() {
        assertThat(JobKey.of("resource", "workspace:mdt", "opd-scan").canonical())
                .isEqualTo("resource:workspace:mdt:opd-scan");
    }

    @Test
    void parseRoundTrip() {
        String key = "builtin:global:memory.daily";
        assertThat(JobKey.parse(key).canonical()).isEqualTo(key);
    }

    @Test
    void rejectsInvalidKey() {
        assertThatThrownBy(() -> JobKey.parse("no-colons"))
                .isInstanceOf(IllegalArgumentException.class);
    }
}
