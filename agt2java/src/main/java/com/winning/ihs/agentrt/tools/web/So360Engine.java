package com.winning.ihs.agentrt.tools.web;

import com.github.benmanes.caffeine.cache.Cache;
import com.github.benmanes.caffeine.cache.Caffeine;
import com.winning.ihs.agentrt.tools.net.NetHttpTemplates;
import org.jsoup.Jsoup;
import org.jsoup.nodes.Document;
import org.jsoup.nodes.Element;
import org.jsoup.select.Elements;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.client.RestTemplate;

import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;

/** 360搜索引擎 — so.com，HTML 解析 + Cookie 缓存（1h TTL）。 */
public class So360Engine implements SearchEngine {

    private static final Logger log = LoggerFactory.getLogger(So360Engine.class);
    private static final String NAME = "so360";
    private static final String BASE_URL = "https://www.so.com/s";
    private static final String HOME_URL = "https://www.so.com/";

    private final RestTemplate restTemplate;
    private final EngineSuspendManager suspendManager;

    /** Cookie 缓存 — 从首页获取后缓存 1 小时 */
    private final Cache<String, String> cookieCache = Caffeine.newBuilder()
            .expireAfterWrite(Duration.ofHours(1))
            .maximumSize(5)
            .build();

    public So360Engine(EngineSuspendManager suspendManager) {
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
            log.info("[so360] 暂停中，跳过搜索");
            return List.of();
        }
        try {
            // 获取/缓存 Cookie
            String cookie = getCookie();
            if (cookie == null) {
                log.warn("[so360] 无法获取 Cookie");
                return List.of();
            }

            String url = BASE_URL + "?q=" + URLEncoder.encode(query, StandardCharsets.UTF_8)
                    + "&pn=1&ps=" + count;

            HttpHeaders headers = new HttpHeaders();
            headers.setAccept(List.of(MediaType.TEXT_HTML));
            headers.set("Cookie", cookie);
            headers.set("User-Agent", "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36");
            HttpEntity<String> entity = new HttpEntity<>(headers);

            ResponseEntity<String> response = restTemplate.exchange(url, org.springframework.http.HttpMethod.GET, entity, String.class);

            if (!response.getStatusCode().is2xxSuccessful() || response.getBody() == null) {
                log.warn("[so360] HTTP {}", response.getStatusCode());
                return List.of();
            }

            return parseSo360Results(response.getBody());
        } catch (Exception e) {
            log.error("[so360] 搜索异常: {}", e.getMessage());
            return List.of();
        }
    }

    /** 从首页获取 Cookie 并缓存 */
    private String getCookie() {
        String cached = cookieCache.getIfPresent("cookie");
        if (cached != null) return cached;

        try {
            HttpHeaders headers = new HttpHeaders();
            headers.set("User-Agent", "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36");
            HttpEntity<String> entity = new HttpEntity<>(headers);

            ResponseEntity<String> response = restTemplate.exchange(HOME_URL, org.springframework.http.HttpMethod.GET, entity, String.class);
            List<String> cookies = response.getHeaders().get("Set-Cookie");
            if (cookies == null || cookies.isEmpty()) return null;

            // 合成 Cookie 字符串（取 name=value 部分）
            StringBuilder sb = new StringBuilder();
            for (String c : cookies) {
                String nameValue = c.split(";")[0];
                if (!sb.isEmpty()) sb.append("; ");
                sb.append(nameValue);
            }
            String cookieStr = sb.toString();
            cookieCache.put("cookie", cookieStr);
            return cookieStr;
        } catch (Exception e) {
            log.error("[so360] Cookie 获取失败: {}", e.getMessage());
            return null;
        }
    }

    private List<SearchResult> parseSo360Results(String html) {
        Document doc = Jsoup.parse(html);
        Elements items = doc.select("li.res-list");
        List<SearchResult> results = new ArrayList<>();

        for (Element item : items) {
            Element titleLink = item.selectFirst("h3.res-title a");
            if (titleLink == null) continue;

            String title = titleLink.text();
            // 优先取 data-mdurl（原始 URL），否则取 href
            String url = titleLink.attr("data-mdurl");
            if (url.isEmpty()) url = titleLink.attr("href");

            // 摘要 — res-desc 或 res-list-summary
            Element desc = item.selectFirst("p.res-desc");
            if (desc == null) desc = item.selectFirst("span.res-list-summary");
            String snippet = desc != null ? desc.text() : "";

            if (title.isEmpty() || url.isEmpty()) continue;
            results.add(new SearchResult(title, url, snippet, NAME));
        }
        return results;
    }
}
