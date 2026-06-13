package com.winning.ihs.agentrt.rest.sync;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** 从 nginx location 配置块解析 location 前缀与 X-SERVER-NAME */
final class RestNginxLocationParser {

    private static final Pattern LOCATION = Pattern.compile("location\\s+([^\\s{]+)");
    private static final Pattern SERVER_NAME = Pattern.compile("X-SERVER-NAME\\s+'([^']+)'");
    private static final Pattern PROXY_PASS = Pattern.compile("proxy_pass\\s+http://[^/]+/([^/;'\"\\s]+)");
    /** 经网关共享、不宜作为分区 gatewayPrefix 的路径 */
    private static final Set<String> SHARED_PREFIXES = Set.of("/base", "/login");

    private RestNginxLocationParser() {}

    record LocationMapping(String regFrom, String location, String serverName, String proxyPassTarget) {
        LocationMapping(String regFrom, String location, String serverName) {
            this(regFrom, location, serverName, "");
        }
    }

    static List<LocationMapping> parseBlocks(String regFrom, Object rawBlocks) {
        List<String> blocks = toBlockStrings(rawBlocks);
        List<LocationMapping> out = new ArrayList<>();
        for (String block : blocks) {
            if (block == null || block.isBlank()) {
                continue;
            }
            Matcher loc = LOCATION.matcher(block);
            Matcher svc = SERVER_NAME.matcher(block);
            Matcher pass = PROXY_PASS.matcher(block);
            if (!loc.find() || !svc.find()) {
                continue;
            }
            String proxyTarget = pass.find() ? pass.group(1) : "";
            out.add(new LocationMapping(
                    regFrom,
                    normalizePrefix(loc.group(1)),
                    svc.group(1),
                    proxyTarget));
        }
        return out;
    }

    static Map<String, List<LocationMapping>> indexByRegFrom(Map<String, Object> raw) {
        Map<String, List<LocationMapping>> out = new LinkedHashMap<>();
        if (raw == null) {
            return out;
        }
        for (Map.Entry<String, Object> entry : raw.entrySet()) {
            List<LocationMapping> mappings = parseBlocks(entry.getKey(), entry.getValue());
            if (!mappings.isEmpty()) {
                out.put(entry.getKey(), mappings);
            }
        }
        return out;
    }

    static String resolvePrefix(String partitionCode, List<String> consulServices,
                                Map<String, List<LocationMapping>> byRegFrom) {
        List<String> prefixes = resolvePrefixes(partitionCode, partitionCode, consulServices, byRegFrom);
        return prefixes.isEmpty() ? "" : prefixes.get(0);
    }

    static String resolvePrefix(String partitionCode, String regFrom, List<String> consulServices,
                                Map<String, List<LocationMapping>> byRegFrom) {
        List<String> prefixes = resolvePrefixes(partitionCode, regFrom, consulServices, byRegFrom);
        return prefixes.isEmpty() ? "" : prefixes.get(0);
    }

    /** 收集分区在网关上的全部路由前缀（多数 aaio 分区对应多条 location） */
    static List<String> resolvePrefixes(String partitionCode, String regFrom, List<String> consulServices,
                                        Map<String, List<LocationMapping>> byRegFrom) {
        if (partitionCode == null || partitionCode.isBlank() || byRegFrom.isEmpty()) {
            return List.of();
        }
        List<LocationMapping> scoped = scopedMappings(partitionCode, regFrom, byRegFrom);
        List<String> fromScoped = collectPrefixes(scoped, partitionCode, consulServices);
        if (!fromScoped.isEmpty()) {
            return fromScoped;
        }
        if (!scoped.isEmpty()) {
            return allNonShared(scoped);
        }
        List<LocationMapping> all = byRegFrom.values().stream().flatMap(List::stream).toList();
        return collectPrefixes(all, partitionCode, consulServices);
    }

    private static List<String> allNonShared(List<LocationMapping> mappings) {
        LinkedHashSet<String> fallback = new LinkedHashSet<>();
        for (LocationMapping mapping : mappings) {
            if (!isSharedPrefix(mapping.location())) {
                fallback.add(mapping.location());
            }
        }
        return fallback.isEmpty() ? List.of() : List.copyOf(fallback);
    }

    private static List<String> collectPrefixes(List<LocationMapping> mappings, String partitionCode,
                                                List<String> consulServices) {
        if (mappings == null || mappings.isEmpty()) {
            return List.of();
        }
        LinkedHashSet<String> ordered = new LinkedHashSet<>();
        for (LocationMapping mapping : mappings) {
            if (isSharedPrefix(mapping.location())) {
                continue;
            }
            if (partitionCode.equals(mapping.serverName()) || partitionCode.equals(mapping.proxyPassTarget())) {
                ordered.add(mapping.location());
            }
        }
        if (consulServices != null) {
            for (String svc : consulServices) {
                for (LocationMapping mapping : mappings) {
                    if (isSharedPrefix(mapping.location())) {
                        continue;
                    }
                    if (svc.equals(mapping.serverName()) || svc.equals(mapping.proxyPassTarget())) {
                        ordered.add(mapping.location());
                    }
                }
            }
        }
        if (!ordered.isEmpty()) {
            return List.copyOf(ordered);
        }
        if (mappings.size() == 1) {
            String only = mappings.get(0).location();
            return isSharedPrefix(only) ? List.of() : List.of(only);
        }
        return List.of();
    }

    private static List<LocationMapping> scopedMappings(String partitionCode, String regFrom,
                                                        Map<String, List<LocationMapping>> byRegFrom) {
        List<LocationMapping> scoped = byRegFrom.getOrDefault(partitionCode, List.of());
        if (!scoped.isEmpty()) {
            return scoped;
        }
        if (regFrom != null && !regFrom.isBlank() && !regFrom.equals(partitionCode)) {
            return byRegFrom.getOrDefault(regFrom, List.of());
        }
        return scoped;
    }

    private static boolean isSharedPrefix(String location) {
        return location != null && SHARED_PREFIXES.contains(normalizePrefix(location));
    }

    private static List<String> toBlockStrings(Object rawBlocks) {
        if (rawBlocks instanceof List<?> list) {
            List<String> out = new ArrayList<>();
            for (Object item : list) {
                if (item != null) {
                    out.add(String.valueOf(item));
                }
            }
            return out;
        }
        if (rawBlocks instanceof String s) {
            return List.of(s);
        }
        return List.of();
    }

    static String normalizePrefix(String location) {
        if (location == null || location.isBlank()) {
            return "";
        }
        String trimmed = location.trim();
        if (trimmed.endsWith("/") && trimmed.length() > 1) {
            trimmed = trimmed.substring(0, trimmed.length() - 1);
        }
        return trimmed.startsWith("/") ? trimmed : "/" + trimmed;
    }
}
