package com.winning.ihs.agentrt.tools.net;

import com.winning.ihs.agentrt.core.config.AgentRTProp;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.web.client.RestTemplate;

import java.time.Duration;

/** 网络工具共用的 RestTemplate 工厂 — 统一 connect/read 超时，避免 webfetch 无限挂死会话。 */
public final class NetHttpTemplates {

    private NetHttpTemplates() {
    }

    /** 默认工厂 — 使用 StabilityConfig 中的超时（webFetchConnect/ReadTimeout） */
    public static RestTemplate create() {
        return createWith(AgentRTProp.INSTANCE.getStability());
    }

    public static RestTemplate createWith(com.winning.ihs.agentrt.core.config.StabilityConfig stability) {
        var factory = new SimpleClientHttpRequestFactory();
        factory.setConnectTimeout(Duration.ofMillis(stability.getWebFetchConnectTimeout()));
        factory.setReadTimeout(Duration.ofMillis(stability.getWebFetchReadTimeout()));
        return new RestTemplate(factory);
    }

    /** 搜索引擎专用 — 更短超时（5s connect / 8s read），与 Aggregator 5s 并行超时协调，
     *  避免 CompletableFuture 超时后底层线程仍在网络等待占用连接。 */
    public static RestTemplate createForSearch() {
        var factory = new SimpleClientHttpRequestFactory();
        factory.setConnectTimeout(Duration.ofSeconds(5));
        factory.setReadTimeout(Duration.ofSeconds(8));
        return new RestTemplate(factory);
    }
}
