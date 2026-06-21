package com.winning.ihs.agentrt.tools.net;

import com.winning.ihs.agentrt.core.config.AgentRTProp;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.web.client.RestTemplate;

import java.time.Duration;

/** 网络工具共用的 RestTemplate 工厂 — 统一 connect/read 超时，避免 webfetch 无限挂死会话。 */
public final class NetHttpTemplates {

    private NetHttpTemplates() {
    }

    public static RestTemplate create() {
        return createWith(AgentRTProp.INSTANCE.getStability());
    }

    public static RestTemplate createWith(com.winning.ihs.agentrt.core.config.StabilityConfig stability) {
        var factory = new SimpleClientHttpRequestFactory();
        factory.setConnectTimeout(Duration.ofMillis(stability.getWebFetchConnectTimeout()));
        factory.setReadTimeout(Duration.ofMillis(stability.getWebFetchReadTimeout()));
        return new RestTemplate(factory);
    }
}
