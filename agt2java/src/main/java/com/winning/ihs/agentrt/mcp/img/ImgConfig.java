package com.winning.ihs.agentrt.mcp.img;

import com.winning.ihs.agentrt.mcp.conn.McpBuiltinConfigResolver;
import org.springframework.stereotype.Component;

/** 图片识别配置 — 从内置 MCP 连接器默认 + 会话覆盖解析。 */
@Component
public class ImgConfig {

    public ImgRuntimeConfig current() {
        return McpBuiltinConfigResolver.img();
    }

    public String getBaseUrl() {
        return current().baseUrl();
    }

    public String getApiKey() {
        return current().apiKey();
    }

    public String getModel() {
        return current().model();
    }

    public String getImageDetail() {
        return current().imageDetail();
    }

    public boolean isImageFirst() {
        return current().isImageFirst();
    }

    public boolean isDebug() {
        return current().debug();
    }

    public boolean isFilepathMode() {
        return current().isFilepathMode();
    }
}
