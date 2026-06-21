package com.winning.ihs.agentrt.tools.web;

import org.jsoup.Jsoup;
import org.jsoup.nodes.Document;
import org.jsoup.select.Elements;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class So360EngineTest {

    @Test
    void parseHtml_fromMockSo360Response() {
        String mockHtml = """
            <html><body>
            <ul>
              <li class="res-list">
                <h3 class="res-title"><a href="https://example.com/1" data-mdurl="https://example.com/1">标题1</a></h3>
                <p class="res-desc">摘要1</p>
              </li>
              <li class="res-list">
                <h3 class="res-title"><a href="https://example.com/2">标题2</a></h3>
                <span class="res-list-summary">摘要2</span>
              </li>
            </ul>
            </body></html>
            """;

        Document doc = Jsoup.parse(mockHtml);
        Elements items = doc.select("li.res-list");
        assertThat(items).hasSize(2);

        // 验证选择器正确性
        var titleLink = items.get(0).selectFirst("h3.res-title a");
        assertThat(titleLink).isNotNull();
        assertThat(titleLink.text()).isEqualTo("标题1");
        assertThat(titleLink.attr("data-mdurl")).isEqualTo("https://example.com/1");

        var desc = items.get(0).selectFirst("p.res-desc");
        assertThat(desc).isNotNull();
        assertThat(desc.text()).isEqualTo("摘要1");

        // 第二条用 res-list-summary
        var desc2 = items.get(1).selectFirst("p.res-desc");
        assertThat(desc2).isNull();
        var desc2Alt = items.get(1).selectFirst("span.res-list-summary");
        assertThat(desc2Alt).isNotNull();
        assertThat(desc2Alt.text()).isEqualTo("摘要2");
    }

    @Test
    void engineIsSuspended_whenManagerSuspended() {
        EngineSuspendManager mgr = new EngineSuspendManager();
        So360Engine engine = new So360Engine(mgr);
        assertThat(engine.isSuspended()).isFalse();
        mgr.suspend("so360");
        assertThat(engine.isSuspended()).isTrue();
    }
}
