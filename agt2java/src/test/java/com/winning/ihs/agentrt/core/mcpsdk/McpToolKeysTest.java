package com.winning.ihs.agentrt.core.mcpsdk;

import org.junit.jupiter.api.Test;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

class McpToolKeysTest {

    @Test
    void hyphenatedServerMatchesSanitizedRuntimePrefix() {
        assertThat(McpToolKeys.belongsToServer("mdt_clinical_consultation_application_get", "mdt-clinical"))
                .isTrue();
        assertThat(McpToolKeys.belongsToServer("mdt_clinical_foo", "other-server")).isFalse();
    }

    @Test
    void resolveServerNamePrefersConfiguredKey() {
        String server = McpToolKeys.resolveServerName(
                "mdt_clinical_consultation_application_get",
                List.of("mdt-clinical", "mdt"));
        assertThat(server).isEqualTo("mdt-clinical");
    }
}
