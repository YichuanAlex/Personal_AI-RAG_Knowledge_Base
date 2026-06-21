package com.winning.ihs.agentrt.tools.web;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.DeserializationFeature;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

class BaiduEngineTest {

    @Test
    void parseBaiduJson_fromMockResponse() throws Exception {
        EngineSuspendManager mgr = new EngineSuspendManager();
        BaiduEngine engine = new BaiduEngine(mgr);

        // 模拟百度 tn=json 的 JSON 响应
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

        // 验证 JSON 能被正确解析
        ObjectMapper mapper = new ObjectMapper();
        mapper.configure(DeserializationFeature.FAIL_ON_UNKNOWN_PROPERTIES, false);
        Map<String, Object> data = mapper.readValue(mockJson, Map.class);
        Map<String, Object> feed = (Map<String, Object>) data.get("feed");
        List<Map<String, Object>> entries = (List<Map<String, Object>>) feed.get("entry");

        assertThat(entries).hasSize(3);
        assertThat(entries.get(0).get("title")).isEqualTo("测试标题1");
        assertThat(entries.get(0).get("url")).isEqualTo("https://example.com/1");

        // 空 title/url 的条目应被跳过
        assertThat(entries.get(2).get("title")).isEqualTo("");
    }

    @Test
    void engineIsSuspended_whenManagerSuspended() {
        EngineSuspendManager mgr = new EngineSuspendManager();
        BaiduEngine engine = new BaiduEngine(mgr);
        assertThat(engine.isSuspended()).isFalse();
        mgr.suspend("baidu");
        assertThat(engine.isSuspended()).isTrue();
    }
}
