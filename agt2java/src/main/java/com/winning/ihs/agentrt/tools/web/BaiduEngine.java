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

import java.net.URI;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/** 百度搜索引擎 — HTML 解析为主，tn=json 为降级备选。
 *  当前因 Java RestTemplate TLS 指纹被百度识别为 bot（触发"安全验证"），暂不可用。
 *  代码保留，待后续引入 TLS 指纹伪装库后可重新启用。 */
public class BaiduEngine implements SearchEngine {

    private static final Logger log = LoggerFactory.getLogger(BaiduEngine.class);
    private static final String NAME = "baidu";
    private static final String BASE_URL = "https://www.baidu.com/s";
    private static final String HOME_URL = "https://www.baidu.com/";

    /** 百度引擎当前是否启用 — TLS 指纹问题待解决，默认禁用 */
    private static final boolean ENABLED = false;

    private final RestTemplate restTemplate;
    private final EngineSuspendManager suspendManager;
    private final Cache<String, String> cookieCache = Caffeine.newBuilder()
            .expireAfterWrite(Duration.ofHours(1))
            .maximumSize(5)
            .build();

    public BaiduEngine(EngineSuspendManager suspendManager) {
        this.suspendManager = suspendManager;
        this.restTemplate = NetHttpTemplates.createForSearch();
    }

    @Override
    public String name() { return NAME; }

    @Override
    public boolean isSuspended() {
        if (!ENABLED) return true;
        return suspendManager.isSuspended(NAME);
    }

    @Override
    public List<SearchResult> search(String query, int count) {
        if (isSuspended()) {
            log.info("[baidu] 暂停中，跳过搜索");
            return List.of();
        }
        try {
            ensureCookie();

            // 优先 HTML 解析
            String url = BASE_URL + "?wd=" + URLEncoder.encode(query, StandardCharsets.UTF_8)
                    + "&rn=" + count;

            HttpHeaders headers = buildBrowserHeaders();
            String cachedCookie = cookieCache.getIfPresent("baidu");
            if (cachedCookie != null && !cachedCookie.isEmpty()) {
                headers.set("Cookie", cachedCookie);
            }
            HttpEntity<String> entity = new HttpEntity<>(headers);

            URI uri = new URI(url);
            ResponseEntity<String> response = restTemplate.exchange(uri, org.springframework.http.HttpMethod.GET, entity, String.class);
            mergeResponseCookies(response);

            // 验证码检测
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

            String html = response.getBody();
            // HTML 中验证码标识 — 百度安全验证页面
            if (html.contains("百度安全验证") || html.contains("安全验证")
                    || html.contains("wappass.baidu.com/static/captcha") || html.contains("验证码")) {
                log.warn("[baidu] 检测到验证码/安全验证，暂停 24h");
                suspendManager.suspend(NAME);
                return List.of();
            }

            // 判断响应类型 — JSON 则走 JSON 解析，HTML 则走 HTML 解析
            if (html.trim().startsWith("{")) {
                return parseBaiduJson(html);
            }
            List<SearchResult> htmlResults = parseBaiduHtml(html);
            if (htmlResults.isEmpty()) {
                log.debug("[baidu] HTML 解析 0 结果，页面长度={}, 前200字符={}",
                        html.length(), html.substring(0, Math.min(200, html.length())));
            }
            return htmlResults;
        } catch (Exception e) {
            log.error("[baidu] 搜索异常: {}", e.getMessage());
            return List.of();
        }
    }

    /** 访问百度首页获取 Cookie — Caffeine get() 自带并发保护 */
    private void ensureCookie() {
        cookieCache.get("baidu", key -> {
            try {
                HttpHeaders headers = buildBrowserHeaders();
                HttpEntity<String> entity = new HttpEntity<>(headers);
                URI homeUri = new URI(HOME_URL);
                ResponseEntity<String> response = restTemplate.exchange(homeUri, org.springframework.http.HttpMethod.GET, entity, String.class);
                String cookie = extractCookiesFromResponse(response);
                log.debug("[baidu] 首页 Cookie 已获取");
                return cookie != null ? cookie : "";
            } catch (Exception e) {
                log.warn("[baidu] 获取首页 Cookie 失败: {}", e.getMessage());
                return "";
            }
        });
    }

    private void mergeResponseCookies(ResponseEntity<String> response) {
        String cookie = extractCookiesFromResponse(response);
        if (cookie != null && !cookie.isEmpty()) {
            String existing = cookieCache.getIfPresent("baidu");
            if (existing != null && !existing.isEmpty()) {
                cookieCache.put("baidu", existing + "; " + cookie);
            } else {
                cookieCache.put("baidu", cookie);
            }
        }
    }

    /** 从响应中提取 Set-Cookie，合并为单条 Cookie 字符串 */
    private String extractCookiesFromResponse(ResponseEntity<String> response) {
        List<String> setCookies = response.getHeaders().get("Set-Cookie");
        if (setCookies == null || setCookies.isEmpty()) return null;

        StringBuilder sb = new StringBuilder();
        for (String sc : setCookies) {
            String cookiePart = sc.split(";")[0].trim();
            if (!cookiePart.isEmpty()) {
                if (!sb.isEmpty()) sb.append("; ");
                sb.append(cookiePart);
            }
        }
        return sb.toString();
    }

    private HttpHeaders buildBrowserHeaders() {
        HttpHeaders headers = new HttpHeaders();
        headers.setAccept(List.of(MediaType.TEXT_HTML, MediaType.APPLICATION_JSON));
        headers.set("Accept-Language", "zh-CN,zh;q=0.9,en;q=0.3");
        headers.set("Accept-Encoding", "gzip, deflate, br");
        headers.set("User-Agent", "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/120.0.0.0 Safari/537.36");
        headers.set("sec-ch-ua", "\"Not_A Brand\";v=\"8\", \"Chromium\";v=\"120\", \"Google Chrome\";v=\"120\"");
        headers.set("sec-ch-ua-mobile", "?0");
        headers.set("sec-ch-ua-platform", "\"Windows\"");
        headers.set("Sec-Fetch-Dest", "document");
        headers.set("Sec-Fetch-Mode", "navigate");
        headers.set("Sec-Fetch-Site", "same-site");
        headers.set("Sec-Fetch-User", "?1");
        headers.set("Upgrade-Insecure-Requests", "1");
        headers.set("Referer", HOME_URL);
        return headers;
    }

    /** HTML 解析 — 百度搜索结果页 */
    private List<SearchResult> parseBaiduHtml(String html) {
        Document doc = Jsoup.parse(html);
        List<SearchResult> results = new ArrayList<>();

        // 百度结果容器：div.result / div.c-container
        Elements items = doc.select("div.result, div.c-container");
        for (Element item : items) {
            // 标题：h3 a 或 h3.t a
            Element titleLink = item.selectFirst("h3 a");
            if (titleLink == null) titleLink = item.selectFirst("h3.t a");
            if (titleLink == null) continue;

            String title = titleLink.text();
            String href = titleLink.attr("href");

            // 百度跳转链接需要取真实 URL — 优先取 data-url 或 mu 属性
            String realUrl = item.attr("mu");
            if (realUrl != null && !realUrl.isEmpty() && realUrl.startsWith("http")) {
                href = realUrl;
            }
            // data-url 属性
            String dataUrl = titleLink.attr("data-url");
            if (dataUrl != null && !dataUrl.isEmpty() && dataUrl.startsWith("http")) {
                href = dataUrl;
            }

            // 摘要：div.c-abstract / span.content-right_8Zs40 / div.c-span9 p
            Element desc = item.selectFirst("div.c-abstract");
            if (desc == null) desc = item.selectFirst("span.content-right_8Zs40");
            if (desc == null) desc = item.selectFirst("div.c-span-last p");
            String snippet = desc != null ? desc.text() : "";

            // HTML 实体解码
            title = org.jsoup.parser.Parser.unescapeEntities(title, true);
            snippet = org.jsoup.parser.Parser.unescapeEntities(snippet, true);

            if (title.isEmpty() || href.isEmpty()) continue;

            // 百度 href 可能是 /baidu.php?url= 跳转链接，拼接完整 URL
            if (href.startsWith("/")) href = "https://www.baidu.com" + href;

            results.add(new SearchResult(title, href, snippet, NAME));
        }

        log.debug("[baidu] HTML 解析得到 {} 条结果", results.size());
        return results;
    }

    /** JSON 解析 — tn=json 降级备选 */
    private List<SearchResult> parseBaiduJson(String json) {
        List<SearchResult> results = new ArrayList<>();
        try {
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
