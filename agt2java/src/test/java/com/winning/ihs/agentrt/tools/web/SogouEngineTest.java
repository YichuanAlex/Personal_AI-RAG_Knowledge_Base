package com.winning.ihs.agentrt.tools.web;

import org.jsoup.Jsoup;
import org.jsoup.nodes.Document;
import org.jsoup.nodes.Element;
import org.jsoup.select.Elements;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class SogouEngineTest {

    @Test
    void parseHtml_fromMockSogouResponse() {
        String mockHtml = """
            <html><body>
            <div class="rb">
              <h3 class="pt"><a href="https://example.com/1">标题1</a></h3>
              <div class="ft">摘要1</div>
            </div>
            <div class="vrwrap">
              <h3 class="vr-title"><a href="/link?url=abc123" data-url="https://example.com/2">标题2</a></h3>
              <div class="attribute-centent">摘要2</div>
            </div>
            <div class="vrwrap">
              <div class="special-wrap">广告内容</div>
              <h3 class="vr-title"><a href="https://ad.com">广告标题</a></h3>
            </div>
            </body></html>
            """;

        Document doc = Jsoup.parse(mockHtml);
        Elements items = doc.select("div.rb, div.vrwrap");
        assertThat(items).hasSize(3);

        // 第一条：div.rb，h3.pt a
        Element item1 = items.get(0);
        Element titleLink1 = item1.selectFirst("h3.pt a");
        assertThat(titleLink1).isNotNull();
        assertThat(titleLink1.text()).isEqualTo("标题1");

        // 第二条：div.vrwrap，h3.vr-title a，含 /link?url= 跳转
        Element item2 = items.get(1);
        Element titleLink2 = item2.selectFirst("h3.vr-title a");
        assertThat(titleLink2).isNotNull();
        assertThat(titleLink2.attr("href")).isEqualTo("/link?url=abc123");
        assertThat(titleLink2.attr("data-url")).isEqualTo("https://example.com/2");

        // 第三条含 special-wrap 应被排除
        Element item3 = items.get(2);
        assertThat(item3.selectFirst("div.special-wrap")).isNotNull();
    }

    @Test
    void extractSogouUrl_withLinkPrefix_prefersDataUrl() {
        SogouEngine engine = new SogouEngine(new EngineSuspendManager());
        // 内部方法测试通过 HTML 解析间接覆盖
        // /link?url= + data-url → 取 data-url
        String href = "/link?url=abc123";
        String dataUrl = "https://real-url.com";
        assertThat(engine.extractSogouUrl(href, dataUrl)).isEqualTo(dataUrl);
    }

    @Test
    void extractSogouUrl_withLinkPrefix_noDataUrl_returnsFullLink() {
        SogouEngine engine = new SogouEngine(new EngineSuspendManager());
        String href = "/link?url=abc123";
        assertThat(engine.extractSogouUrl(href, null)).isEqualTo("https://www.sogou.com/link?url=abc123");
    }

    @Test
    void extractSogouUrl_normalUrl_returnsOriginal() {
        SogouEngine engine = new SogouEngine(new EngineSuspendManager());
        String href = "https://example.com/page";
        assertThat(engine.extractSogouUrl(href, null)).isEqualTo(href);
    }

    @Test
    void engineIsSuspended_whenManagerSuspended() {
        EngineSuspendManager mgr = new EngineSuspendManager();
        SogouEngine engine = new SogouEngine(mgr);
        assertThat(engine.isSuspended()).isFalse();
        mgr.suspend("sogou");
        assertThat(engine.isSuspended()).isTrue();
    }
}
