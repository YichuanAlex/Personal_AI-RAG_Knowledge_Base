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
    void parseWorkspaceScopeWithColons() {
        JobKey key = JobKey.parse("dialog:workspace:default:daily-job");
        assertThat(key.getSource()).isEqualTo("dialog");
        assertThat(key.getScope()).isEqualTo("workspace:default");
        assertThat(key.getName()).isEqualTo("daily-job");
        assertThat(key.canonical()).isEqualTo("dialog:workspace:default:daily-job");
    }

    @Test
    void rejectsInvalidKey() {
        assertThatThrownBy(() -> JobKey.parse("no-colons"))
                .isInstanceOf(IllegalArgumentException.class);
    }
}
