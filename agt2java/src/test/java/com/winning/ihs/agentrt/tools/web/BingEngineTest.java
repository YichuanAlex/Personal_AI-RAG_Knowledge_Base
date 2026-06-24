package com.winning.ihs.agentrt.tools.web;

import org.jsoup.Jsoup;
import org.jsoup.nodes.Document;
import org.jsoup.nodes.Element;
import org.jsoup.select.Elements;
import org.junit.jupiter.api.Test;

import java.nio.charset.StandardCharsets;
import java.util.Base64;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

class BingEngineTest {

    @Test
    void decodeBingUrl_withBase64EncodedLink_decodesCorrectly() {
        String originalUrl = "https://example.com/page";
        String encoded = Base64.getUrlEncoder().withoutPadding()
                .encodeToString(originalUrl.getBytes(StandardCharsets.UTF_8));
        String bingLink = "https://www.bing.com/ck/a?u=a1" + encoded;
        assertThat(BingEngine.decodeBingUrl(bingLink)).isEqualTo(originalUrl);
    }

    @Test
    void decodeBingUrl_withNormalHref_returnsOriginal() {
        String normalUrl = "https://example.com/page";
        assertThat(BingEngine.decodeBingUrl(normalUrl)).isEqualTo(normalUrl);
    }

    @Test
    void decodeBingUrl_withInvalidBase64_returnsOriginal() {
        String badLink = "https://www.bing.com/ck/a?u=a1!!!invalid!!!";
        assertThat(BingEngine.decodeBingUrl(badLink)).isEqualTo(badLink);
    }

    @Test
    void engineIsSuspended_whenManagerSuspended() {
        EngineSuspendManager mgr = new EngineSuspendManager();
        BingEngine engine = new BingEngine(mgr);
        assertThat(engine.isSuspended()).isFalse();
        mgr.suspend("bing");
        assertThat(engine.isSuspended()).isTrue();
    }

    @Test
    void searchReturnsEmpty_whenSuspended() {
        EngineSuspendManager mgr = new EngineSuspendManager();
        mgr.suspend("bing");
        BingEngine engine = new BingEngine(mgr);
        List<SearchResult> results = engine.search("test", 5);
        assertThat(results).isEmpty();
    }

    @Test
    void parseBingResults_fromMockHtml() {
        String mockHtml = """
            <html><body>
            <ol id="b_results">
              <li class="b_algo">
                <h2><a href="https://www.winning.com.cn/">Winning - 卫宁健康科技集团</a></h2>
                <div class="b_caption"><p>卫宁健康科技集团股份有限公司是国内专注于医疗健康</p></div>
              </li>
              <li class="b_algo">
                <h2><a href="https://example.com/result2">Result Title 2</a></h2>
                <p>Snippet text 2</p>
              </li>
            </ol>
            </body></html>
            """;

        Document doc = Jsoup.parse(mockHtml);
        Elements items = doc.select("#b_results li.b_algo");
        assertThat(items).hasSize(2);

        Element link1 = items.get(0).selectFirst("h2 a");
        assertThat(link1).isNotNull();
        assertThat(link1.text()).isEqualTo("Winning - 卫宁健康科技集团");
        assertThat(link1.attr("href")).isEqualTo("https://www.winning.com.cn/");

        Element caption1 = items.get(0).selectFirst(".b_caption p");
        assertThat(caption1).isNotNull();
        assertThat(caption1.text()).isEqualTo("卫宁健康科技集团股份有限公司是国内专注于医疗健康");

        // 第二条没有 b_caption，回退到普通 p
        Element caption2 = items.get(1).selectFirst(".b_caption p");
        assertThat(caption2).isNull();
        Element p2 = items.get(1).selectFirst("p");
        assertThat(p2).isNotNull();
        assertThat(p2.text()).isEqualTo("Snippet text 2");
    }
}
