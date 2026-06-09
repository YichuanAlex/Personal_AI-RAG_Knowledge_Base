package com.winning.ihs.agentrt.tools.rest;

import com.winning.ihs.agentrt.core.config.AgentRTProp;
import com.winning.ihs.agentrt.rest.loader.RestToolService;
import com.winning.ihs.agentrt.rest.model.RestPartition;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.ai.tool.annotation.Tool;
import org.springframework.ai.tool.annotation.ToolParam;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/** Rest 分区列表 — 30+ 微服务场景下先选分区再 search */
public class RestListServicesTool {

    private static final Logger log = LoggerFactory.getLogger(RestListServicesTool.class);

    public static volatile RestListServicesTool INSTANCE;

    public RestListServicesTool() {
        INSTANCE = this;
    }

    private static final String PROMPT_EN =
            "List Akso REST partitions (deployed microservice JVMs) with endpoint and Consul service names.\n"
                    + "Use before rest_search when you need to pick the right partition/service.";

    private static final String PROMPT_ZH =
            "列出 Akso REST 分区（部署的微服务 JVM）及其 endpoint 与 Consul 服务名。\n"
                    + "在 rest_search 之前先选分区时使用。";

    public static String prompt() {
        return "zh".equals(AgentRTProp.INSTANCE.getLanguage()) ? PROMPT_ZH : PROMPT_EN;
    }

    @Tool(name = "rest_list_services", description = "List REST partitions with endpoint, summary, and consul service names")
    public Map<String, Object> restListServices(
            @ToolParam(description = "Optional keyword filter on partition code/summary", required = false) String keyword) {
        log.debug("rest_list_services keyword={}", keyword);
        RestToolService svc = RestToolService.INSTANCE;
        if (svc == null || !svc.isActive()) {
            return Map.of("code", 503, "message", "Rest tools not active", "partitions", List.of());
        }
        String kw = keyword == null ? "" : keyword.trim().toLowerCase(Locale.ROOT);
        List<Map<String, Object>> rows = new ArrayList<>();
        for (RestPartition p : svc.listPartitions()) {
            if (!kw.isEmpty()) {
                String hay = (p.code() + " " + p.summary() + " " + String.join(" ", p.consulServices()))
                        .toLowerCase(Locale.ROOT);
                if (!hay.contains(kw)) {
                    continue;
                }
            }
            Map<String, Object> row = new LinkedHashMap<>();
            row.put("code", p.code());
            row.put("summary", p.summary());
            row.put("gatewayPrefix", p.gatewayPrefix());
            row.put("callable", p.isCallable(AgentRTProp.INSTANCE));
            row.put("consulLookup", p.consulLookupKey());
            row.put("endpoint", p.hasStaticEndpoint() ? p.endpoint().baseUrl() : null);
            row.put("consulServices", p.consulServices());
            row.put("enabled", p.enabled());
            rows.add(row);
        }
        return Map.of("code", 200, "count", rows.size(), "partitions", rows);
    }
}
