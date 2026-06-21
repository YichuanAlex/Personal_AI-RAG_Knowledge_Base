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
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;

/** 搜狗搜索引擎 — sogou.com/web，HTML 解析 + 验证码 302 检测。 */
public class SogouEngine implements SearchEngine {

    private static final Logger log = LoggerFactory.getLogger(SogouEngine.class);
    private static final String NAME = "sogou";
    private static final String BASE_URL = "https://www.sogou.com/web";
    private static final String HOME_URL = "https://www.sogou.com/";

    private final RestTemplate restTemplate;
    private final EngineSuspendManager suspendManager;

    public SogouEngine(EngineSuspendManager suspendManager) {
        this.suspendManager = suspendManager;
        this.restTemplate = NetHttpTemplates.createForSearch();
    }

    @Override
    public String name() { return NAME; }

    @Override
    public boolean isSuspended() { return suspendManager.isSuspended(NAME); }

    @Override
    public List<SearchResult> search(String query, int count) {
        if (isSuspended()) {
            log.info("[sogou] 暂停中，跳过搜索");
            return List.of();
        }
        try {
            String url = BASE_URL + "?query=" + URLEncoder.encode(query, StandardCharsets.UTF_8)
                    + "&num=" + count;

            HttpHeaders headers = new HttpHeaders();
            headers.setAccept(List.of(MediaType.TEXT_HTML));
            headers.set("User-Agent", "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36");
            HttpEntity<String> entity = new HttpEntity<>(headers);

            URI uri = new URI(url);
            ResponseEntity<String> response = restTemplate.exchange(uri, org.springframework.http.HttpMethod.GET, entity, String.class);

            // 验证码检测 — 302 重定向到 sogou.com/antispider
            String location = response.getHeaders().getFirst("Location");
            if (location != null && location.contains("sogou.com/antispider")) {
                log.warn("[sogou] 检测到验证码，暂停 24h");
                suspendManager.suspend(NAME);
                return List.of();
            }

            if (!response.getStatusCode().is2xxSuccessful() || response.getBody() == null) {
                log.warn("[sogou] HTTP {}", response.getStatusCode());
                return List.of();
            }

            // HTML 中也可能含验证码标识
            String html = response.getBody();
            if (html.contains("antispider") || html.contains("验证码")) {
                log.warn("[sogou] HTML 含验证码标识，暂停 24h");
                suspendManager.suspend(NAME);
                return List.of();
            }

            return parseSogouResults(html);
        } catch (Exception e) {
            log.error("[sogou] 搜索异常: {}", e.getMessage());
            return List.of();
        }
    }

    private List<SearchResult> parseSogouResults(String html) {
        Document doc = Jsoup.parse(html);
        List<SearchResult> results = new ArrayList<>();

        // 搜狗结果容器：div.rb 或 div.vrwrap（排除 special-wrap）
        Elements items = doc.select("div.rb, div.vrwrap");
        for (Element item : items) {
            // 排除特殊内容块
            if (item.selectFirst("div.special-wrap") != null) continue;

            // 两种标题格式：h3.pt a 或 h3.vr-title a
            Element titleLink = item.selectFirst("h3.pt a");
            if (titleLink == null) titleLink = item.selectFirst("h3.vr-title a");
            if (titleLink == null) continue;

            String title = titleLink.text();
            String href = titleLink.attr("href");
            String url = extractSogouUrl(href, titleLink.attr("data-url"));

            // 摘要 — 多种格式：div.ft / div.attribute-centent / div.fz-mid.space-txt
            Element desc = item.selectFirst("div.ft");
            if (desc == null) desc = item.selectFirst("div.attribute-centent");
            if (desc == null) desc = item.selectFirst("div.fz-mid.space-txt");
            String snippet = desc != null ? desc.text() : "";

            if (title.isEmpty() || url.isEmpty()) continue;
            results.add(new SearchResult(title, url, snippet, NAME));
        }
        return results;
    }

    /** 处理搜狗的 /link?url= 跳转链接 — 优先取 data-url 属性 */
    String extractSogouUrl(String href, String dataUrl) {
        if (href != null && href.startsWith("/link?url=")) {
            // 优先取 data-url 属性中的真实 URL
            if (dataUrl != null && !dataUrl.isEmpty()) {
                return dataUrl;
            }
            // 否则拼成完整搜狗跳转链接
            return "https://www.sogou.com" + href;
        }
        return href != null ? href : "";
    }
}
