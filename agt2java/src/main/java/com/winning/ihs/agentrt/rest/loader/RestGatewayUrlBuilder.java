package com.winning.ihs.agentrt.rest.loader;

import com.winning.ihs.agentrt.rest.model.RestPartition;

import java.util.Optional;

/** 拼接 winex 网关 URL：{host}{gatewayPrefix}{apiPath}（gateway 与 /base 同级，不含 loginUrl 的 /base 段） */
public final class RestGatewayUrlBuilder {

    private RestGatewayUrlBuilder() {}

    public static String build(String hostRoot, String gatewayPrefix, String apiPath) {
        String root = trimTrailingSlash(hostRoot);
        String prefix = normalizePrefix(gatewayPrefix);
        String path = apiPath.startsWith("/") ? apiPath : "/" + apiPath;
        if (prefix.isEmpty()) {
            return root + path;
        }
        return root + prefix + path;
    }

    /** loginUrl 形如 http://host/base 时，网关前缀挂在 host 根路径下 */
    public static String buildFromLoginUrl(String loginUrl, String gatewayPrefix, String apiPath) {
        return build(stripLoginBaseSuffix(loginUrl), gatewayPrefix, apiPath);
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
                    stripLoginBaseSuffix(loginUrl), apiPath);
            if (inferred.isPresent()) {
                return trimTrailingSlash(inferred.get()) + (apiPath.startsWith("/") ? apiPath : "/" + apiPath);
            }
        }
        return buildFromLoginUrl(loginUrl, prefix, apiPath);
    }

    static String stripLoginBaseSuffix(String loginUrl) {
        String base = trimTrailingSlash(loginUrl);
        if (base.endsWith("/base")) {
            return base.substring(0, base.length() - "/base".length());
        }
        return base;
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
