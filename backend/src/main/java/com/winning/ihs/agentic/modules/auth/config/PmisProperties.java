package com.winning.ihs.agentic.modules.auth.config;

import lombok.Data;
import org.springframework.boot.context.properties.ConfigurationProperties;

@Data
@ConfigurationProperties(prefix = "agentic.pmis")
public class PmisProperties {

    private String lbrestBaseUrl = "https://weberp.winning.com.cn:8185";
    private String wsUser = "sszhb";
    private String wsPassword = "";
    private boolean adloginUseRest = true;
    private int adloginTimeoutMs = 30_000;
    private boolean adloginSkip = false;

    public String resolveLbrestBaseUrl() {
        if (lbrestBaseUrl == null || lbrestBaseUrl.isBlank()) {
            return "https://weberp.winning.com.cn:8185";
        }
        return lbrestBaseUrl.replaceAll("/$", "");
    }
}
