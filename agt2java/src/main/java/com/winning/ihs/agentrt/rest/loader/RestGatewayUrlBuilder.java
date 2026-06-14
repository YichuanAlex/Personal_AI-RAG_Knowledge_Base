package com.winning.ihs.agentrt.rest.loader;

import com.winning.ihs.agentrt.rest.model.RestPartition;

import java.util.Optional;

/**
 * WiNEX URL 拼接：loginUrl 配置为 host 根（{@code http://host}），Portal 接口经 {@link #resolvePortalBase} 挂 /base。
 */
public final class RestGatewayUrlBuilder {

    private static final String PORTAL_BASE_SUFFIX = "/base";

    private RestGatewayUrlBuilder() {}

    /** 规范化 loginUrl：去空白、去尾斜杠、修正 {@code http:///host} 三斜杠。 */
    public static String normalizeLoginUrl(String loginUrl) {
        if (loginUrl == null) {
            return "";
        }
        String trimmed = loginUrl.trim();
        if (trimmed.isEmpty()) {
            return "";
        }
        return trimmed.replaceFirst("^(https?):///+", "$1://");
    }

    /** host 根地址；兼容旧配置 {@code http://host/base}。 */
    public static String resolveHostRoot(String loginUrl) {
        String base = trimTrailingSlash(normalizeLoginUrl(loginUrl));
        if (base.endsWith(PORTAL_BASE_SUFFIX)) {
            return base.substring(0, base.length() - PORTAL_BASE_SUFFIX.length());
        }
        return base;
    }

    /** Portal 入口根（confusion_login、get_information 等）：{@code {host}/base}。 */
    public static String resolvePortalBase(String loginUrl) {
        String hostRoot = resolveHostRoot(loginUrl);
        if (hostRoot.isEmpty()) {
            return "";
        }
        return hostRoot + PORTAL_BASE_SUFFIX;
    }

    public static String build(String hostRoot, String gatewayPrefix, String apiPath) {
        String root = trimTrailingSlash(hostRoot);
        String prefix = normalizePrefix(gatewayPrefix);
        String path = apiPath.startsWith("/") ? apiPath : "/" + apiPath;
        if (prefix.isEmpty()) {
            return root + path;
        }
        return root + prefix + path;
    }

    /** 业务网关 URL：gateway 与 /base 同级，挂在 host 根下。 */
    public static String buildFromLoginUrl(String loginUrl, String gatewayPrefix, String apiPath) {
        return build(resolveHostRoot(loginUrl), gatewayPrefix, apiPath);
    }

    public static String buildForPartition(String loginUrl, RestPartition partition, String apiPath) {
        if (partition == null) {
            return buildFromLoginUrl(loginUrl, "", apiPath);
        }
        String prefix = partition.gatewayPrefix();
        if (prefix == null || prefix.isBlank()) {
            prefix = partition.gatewayPrefixes() == null || partition.gatewayPrefixes().isEmpty()
                    ? ""
                    : partition.gatewayPrefixes().get(0);
        }
        if (prefix.isBlank()) {
            Optional<String> inferred = RestGatewayResolver.resolveBaseUrl(
                    resolveHostRoot(loginUrl), apiPath);
            if (inferred.isPresent()) {
                return trimTrailingSlash(inferred.get()) + (apiPath.startsWith("/") ? apiPath : "/" + apiPath);
            }
        }
        return buildFromLoginUrl(loginUrl, prefix, apiPath);
    }

    private static String normalizePrefix(String gatewayPrefix) {
        if (gatewayPrefix == null || gatewayPrefix.isBlank()) {
            return "";
        }
        String trimmed = gatewayPrefix.trim();
        return trimmed.startsWith("/") ? trimmed : "/" + trimmed;
    }

    private static String trimTrailingSlash(String url) {
        String trimmed = url == null ? "" : url.trim();
        while (trimmed.endsWith("/")) {
            trimmed = trimmed.substring(0, trimmed.length() - 1);
        }
        return trimmed;
    }
}
