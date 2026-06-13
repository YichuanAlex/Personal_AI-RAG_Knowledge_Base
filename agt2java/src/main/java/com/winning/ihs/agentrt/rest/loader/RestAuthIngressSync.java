package com.winning.ihs.agentrt.rest.loader;

import jakarta.servlet.http.HttpServletRequest;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * 将会话 API 请求中的 Cookie/Header 登录态同步到 {@link SessionRestAuthService} 内存 cache。
 * 供 Filter 与 prompt_async 等入口在异步 submit 前调用。
 */
public final class RestAuthIngressSync {

    private static final Logger log = LoggerFactory.getLogger(RestAuthIngressSync.class);

    private RestAuthIngressSync() {}

    public static boolean syncIfPresent(HttpServletRequest request, String sessionId) {
        if (request == null || sessionId == null || sessionId.isBlank()) {
            return false;
        }
        if (SessionRestAuthService.INSTANCE == null) {
            return false;
        }
        RestAuthIngressPayload payload = RestAuthIngressParser.parse(request);
        if (!payload.hasToken()) {
            return false;
        }
        try {
            boolean updated = SessionRestAuthService.INSTANCE.syncFromIngress(sessionId, payload);
            if (updated) {
                log.debug("REST auth ingress synced for session {}", sessionId);
            }
            return updated;
        } catch (Exception e) {
            log.warn("REST auth ingress sync failed sessionId={}: {}", sessionId, e.getMessage());
            return false;
        }
    }
}
