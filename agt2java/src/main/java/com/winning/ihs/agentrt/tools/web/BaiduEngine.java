package com.winning.ihs.agentrt.tools.web;

import com.winning.ihs.agentrt.tools.net.NetHttpTemplates;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.client.RestTemplate;

import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/** 百度搜索引擎 — tn=json JSON 接口，无需 HTML 解析。 */
public class BaiduEngine implements SearchEngine {

    private static final Logger log = LoggerFactory.getLogger(BaiduEngine.class);
    private static final String NAME = "baidu";
    private static final String BASE_URL = "https://www.baidu.com/s";

    private final RestTemplate restTemplate;
    private final EngineSuspendManager suspendManager;

    public BaiduEngine(EngineSuspendManager suspendManager) {
        this.suspendManager = suspendManager;
        this.restTemplate = NetHttpTemplates.create();
    }

    @Override
    public String name() { return NAME; }

    @Override
    public boolean isSuspended() { return suspendManager.isSuspended(NAME); }

    @Override
    public List<SearchResult> search(String query, int count) {
        if (isSuspended()) {
            log.info("[baidu] 暂停中，跳过搜索");
            return List.of();
        }
        try {
            String url = BASE_URL + "?wd=" + URLEncoder.encode(query, StandardCharsets.UTF_8)
                    + "&rn=" + count + "&tn=json";

            HttpHeaders headers = new HttpHeaders();
            headers.setAccept(List.of(MediaType.APPLICATION_JSON, MediaType.TEXT_HTML));
            headers.set("User-Agent", "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36");
            HttpEntity<String> entity = new HttpEntity<>(headers);

            ResponseEntity<String> response = restTemplate.exchange(url, org.springframework.http.HttpMethod.GET, entity, String.class);

            // 验证码检测 — 百度会 302 重定向到 wappass.baidu.com/static/captcha
            String location = response.getHeaders().getFirst("Location");
            if (location != null && location.contains("wappass.baidu.com/static/captcha")) {
                log.warn("[baidu] 检测到验证码，暂停 24h");
                suspendManager.suspend(NAME);
                return List.of();
            }

            if (!response.getStatusCode().is2xxSuccessful() || response.getBody() == null) {
                log.warn("[baidu] HTTP {}", response.getStatusCode());
                return List.of();
            }

            return parseBaiduJson(response.getBody());
        } catch (Exception e) {
            log.error("[baidu] 搜索异常: {}", e.getMessage());
            return List.of();
        }
    }

    private List<SearchResult> parseBaiduJson(String json) {
        List<SearchResult> results = new ArrayList<>();
        try {
            // 简易 JSON 解析（无需引入额外 JSON 库，Spring Boot 已自带 Jackson）
            com.fasterxml.jackson.databind.ObjectMapper mapper = new com.fasterxml.jackson.databind.ObjectMapper();
            mapper.configure(com.fasterxml.jackson.databind.DeserializationFeature.FAIL_ON_UNKNOWN_PROPERTIES, false);
            Map<String, Object> data = mapper.readValue(json, Map.class);

            Map<String, Object> feed = (Map<String, Object>) data.get("feed");
            if (feed == null) {
                log.warn("[baidu] JSON 响应缺少 feed 字段");
                return List.of();
            }

            List<Map<String, Object>> entries = (List<Map<String, Object>>) feed.get("entry");
            if (entries == null) return List.of();

            for (Map<String, Object> entry : entries) {
                String title = String.valueOf(entry.getOrDefault("title", ""));
                String url = String.valueOf(entry.getOrDefault("url", ""));
                String content = String.valueOf(entry.getOrDefault("abs", ""));

                if (title.isEmpty() || url.isEmpty()) continue;

                // HTML 实体解码
                title = org.jsoup.parser.Parser.unescapeEntities(title, true);
                content = org.jsoup.parser.Parser.unescapeEntities(content, true);

                results.add(new SearchResult(title, url, content, NAME));
            }
        } catch (Exception e) {
            log.error("[baidu] JSON 解析失败: {}", e.getMessage());
        }
        return results;
    }
}
