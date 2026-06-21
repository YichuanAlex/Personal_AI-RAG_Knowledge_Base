package com.winning.ihs.agentrt.tools.web;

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

import java.net.URI;
import java.net.URLDecoder;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Base64;
import java.util.List;
import java.util.Map;

/** Bing 搜索引擎 — cn.bing.com，HTML 解析 + base64 URL 解码。 */
public class BingEngine implements SearchEngine {

    private static final Logger log = LoggerFactory.getLogger(BingEngine.class);
    private static final String NAME = "bing";
    private static final String BASE_URL = "https://cn.bing.com/search";

    private final RestTemplate restTemplate;
    private final EngineSuspendManager suspendManager;

    public BingEngine(EngineSuspendManager suspendManager) {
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
            log.info("[bing] 暂停中，跳过搜索");
            return List.of();
        }
        try {
            String url = BASE_URL + "?q=" + URLEncoder.encode(query, StandardCharsets.UTF_8)
                    + "&count=" + count + "&mkt=zh-CN";

            HttpHeaders headers = new HttpHeaders();
            headers.setAccept(List.of(MediaType.TEXT_HTML, MediaType.APPLICATION_JSON));
            headers.set("Accept-Language", "zh-CN,zh;q=0.9,en;q=0.3");
            headers.set("User-Agent", "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/120.0.0.0 Safari/537.36");
            HttpEntity<String> entity = new HttpEntity<>(headers);

            ResponseEntity<String> response = restTemplate.exchange(url, org.springframework.http.HttpMethod.GET, entity, String.class);

            if (!response.getStatusCode().is2xxSuccessful() || response.getBody() == null) {
                log.warn("[bing] HTTP {}", response.getStatusCode());
                return List.of();
            }

            String html = response.getBody();
            // 验证码检测
            if (html.contains("captcha") || html.contains("verify") && html.contains("challenge")) {
                log.warn("[bing] 检测到验证码，暂停 24h");
                suspendManager.suspend(NAME);
                return List.of();
            }

            return parseBingResults(html);
        } catch (Exception e) {
            log.error("[bing] 搜索异常: {}", e.getMessage());
            return List.of();
        }
    }

    private List<SearchResult> parseBingResults(String html) {
        Document doc = Jsoup.parse(html);
        Elements items = doc.select("#b_results li.b_algo");
        List<SearchResult> results = new ArrayList<>();

        for (Element item : items) {
            Element link = item.selectFirst("h2 a");
            if (link == null) continue;

            String title = link.text();
            String href = link.attr("href");
            if (title.isEmpty() || href.isEmpty()) continue;

            // Bing cn 可能用 base64 编码的跳转链接
            href = decodeBingUrl(href);

            // 摘要 — 取 .b_caption p 或 item 内所有 p 文本
            Element caption = item.selectFirst(".b_caption p");
            String snippet = caption != null ? caption.text() : "";
            if (snippet.isEmpty()) {
                Elements ps = item.select("p");
                snippet = ps.stream().map(Element::text).filter(t -> !t.isEmpty()).findFirst().orElse("");
            }

            results.add(new SearchResult(title, href, snippet, NAME));
        }
        return results;
    }

    /** 解码 Bing 的 base64url 跳转链接 — /ck/a?u=a1xxxxxx 格式 */
    static String decodeBingUrl(String href) {
        try {
            URI uri = new URI(href);
            if (!uri.getHost().contains("bing.com") || !uri.getPath().startsWith("/ck/a")) {
                return href;
            }
            String query = uri.getQuery();
            if (query == null) return href;
            // 解析 u 参数
            for (String param : query.split("&")) {
                String[] kv = param.split("=", 2);
                if (kv.length == 2 && "u".equals(kv[0])) {
                    String uVal = URLDecoder.decode(kv[1], StandardCharsets.UTF_8);
                    if (uVal.startsWith("a1")) {
                        String encoded = uVal.substring(2);
                        // base64url without padding → 补齐 padding
                        int pad = (4 - encoded.length() % 4) % 4;
                        encoded += "=".repeat(pad);
                        byte[] decoded = Base64.getUrlDecoder().decode(encoded);
                        return new String(decoded, StandardCharsets.UTF_8);
                    }
                }
            }
        } catch (Exception e) {
            log.debug("[bing] URL 解码失败，使用原始 URL: {}", e.getMessage());
        }
        return href;
    }
}
