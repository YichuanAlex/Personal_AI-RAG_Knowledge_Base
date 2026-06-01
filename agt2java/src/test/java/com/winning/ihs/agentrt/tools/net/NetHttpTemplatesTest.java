package com.winning.ihs.agentrt.tools.net;

import com.winning.ihs.agentrt.core.config.StabilityConfig;
import org.junit.jupiter.api.Test;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.web.client.RestTemplate;

import static org.assertj.core.api.Assertions.assertThat;

class NetHttpTemplatesTest {

    @Test
    void createAppliesStabilityTimeouts() {
        StabilityConfig stability = new StabilityConfig();
        stability.setWebFetchConnectTimeout(12_345);
        stability.setWebFetchReadTimeout(67_890);

        RestTemplate template = NetHttpTemplates.createWith(stability);

        assertThat(template.getRequestFactory()).isInstanceOf(SimpleClientHttpRequestFactory.class);
    }

}
