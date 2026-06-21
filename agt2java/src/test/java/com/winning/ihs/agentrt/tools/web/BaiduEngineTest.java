package com.winning.ihs.agentrt.tools.web;

import org.jsoup.Jsoup;
import org.jsoup.nodes.Document;
import org.jsoup.nodes.Element;
import org.jsoup.select.Elements;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

class BaiduEngineTest {

    @Test
    void parseBaiduHtml_fromMockResponse() {
        String mockHtml = """
            <html><body>
            <div class="result" mu="https://www.winning.com.cn/">
              <h3><a href="https://www.baidu.com/link?url=abc" data-url="https://www.winning.com.cn/">卫宁健康科技集团</a></h3>
              <div class="c-abstract">卫宁健康是国内专注于医疗健康和卫生领域整体数字化解决方案的高新技术企业</div>
            </div>
            <div class="c-container" mu="https://quote.eastmoney.com/sz300253.html">
              <h3><a href="/baidu.php?url=xyz">卫宁健康(300253)_东方财富网</a></h3>
              <span class="content-right_8Zs40">提供卫宁健康股票行情走势</span>
            </div>
            </body></html>
            """;

        Document doc = Jsoup.parse(mockHtml);
        Elements items = doc.select("div.result, div.c-container");
        assertThat(items).hasSize(2);

        // 第一条：mu 属性作为真实 URL
        Element item1 = items.get(0);
        assertThat(item1.attr("mu")).isEqualTo("https://www.winning.com.cn/");
        Element link1 = item1.selectFirst("h3 a");
        assertThat(link1).isNotNull();
        assertThat(link1.text()).isEqualTo("卫宁健康科技集团");
        assertThat(link1.attr("data-url")).isEqualTo("https://www.winning.com.cn/");

        Element desc1 = item1.selectFirst("div.c-abstract");
        assertThat(desc1).isNotNull();
        assertThat(desc1.text()).contains("卫宁健康");

        // 第二条：content-right 作为摘要
        Element item2 = items.get(1);
        Element desc2 = item2.selectFirst("div.c-abstract");
        assertThat(desc2).isNull();
        Element desc2Alt = item2.selectFirst("span.content-right_8Zs40");
        assertThat(desc2Alt).isNotNull();
        assertThat(desc2Alt.text()).contains("行情走势");
    }

    @Test
    void parseBaiduJson_fromMockResponse() throws Exception {
        EngineSuspendManager mgr = new EngineSuspendManager();
        BaiduEngine engine = new BaiduEngine(mgr);

        String mockJson = """
            {
              "feed": {
                "entry": [
                  {"title": "测试标题1", "url": "https://example.com/1", "abs": "摘要内容1"},
                  {"title": "测试标题2", "url": "https://example.com/2", "abs": "摘要内容2"},
                  {"title": "", "url": "", "abs": ""}
                ]
              }
            }
            """;

        com.fasterxml.jackson.databind.ObjectMapper mapper = new com.fasterxml.jackson.databind.ObjectMapper();
        mapper.configure(com.fasterxml.jackson.databind.DeserializationFeature.FAIL_ON_UNKNOWN_PROPERTIES, false);
        Map<String, Object> data = mapper.readValue(mockJson, Map.class);
        Map<String, Object> feed = (Map<String, Object>) data.get("feed");
        List<Map<String, Object>> entries = (List<Map<String, Object>>) feed.get("entry");

        assertThat(entries).hasSize(3);
        assertThat(entries.get(0).get("title")).isEqualTo("测试标题1");
        assertThat(entries.get(2).get("title")).isEqualTo("");
    }

    @Test
    void engineIsSuspended_whenDisabled() {
        // ENABLED=false 时 isSuspended() 始终返回 true，无论 suspendManager 状态
        EngineSuspendManager mgr = new EngineSuspendManager();
        BaiduEngine engine = new BaiduEngine(mgr);
        assertThat(engine.isSuspended()).isTrue();  // ENABLED=false → always suspended
    }
}
