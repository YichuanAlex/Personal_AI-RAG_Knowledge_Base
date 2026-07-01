package com.winning.ihs.agentic.modules.auth.config;

import lombok.Data;
import org.springframework.boot.context.properties.ConfigurationProperties;

@Data
@ConfigurationProperties(prefix = "agentic.auth")
public class AuthProperties {

    /** optional | required */
    private String mode = "optional";

    private Guest guest = new Guest();
    private Cookie cookie = new Cookie();

    @Data
    public static class Guest {
        private String userId = "1776648119377593";
        private String userCode = "admin";
        private String displayName = "访客";
    }

    @Data
    public static class Cookie {
        private String name = "lx_uid";
        private int maxAgeSeconds = 30 * 24 * 3600;
    }

    public boolean isOptional() {
        return !"required".equalsIgnoreCase(mode);
    }
}
