package com.winning.ihs.agentrt.core.mcpsdk;

import com.winning.ihs.agentrt.core.bundle.BundleMcpLoader;
import com.winning.ihs.agentrt.core.config.AgentRTProp;
import com.winning.ihs.agentrt.core.config.McpConfig;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.Map;
import java.util.Objects;
import java.util.concurrent.ConcurrentHashMap;

/**
 * 合并 application 与数字空间 MCP 配置，并驱动连接。
 * 冲突时以数字空间（非 platform bundle）为准。
 */
public final class McpRuntimeRegistry {

    public static final String PLATFORM_BUNDLE_ID = "platform";

    private static final Logger log = LoggerFactory.getLogger(McpRuntimeRegistry.class);

    private static final ConcurrentHashMap<String, String> CONNECTED_FINGERPRINTS = new ConcurrentHashMap<>();

    private McpRuntimeRegistry() {
    }

    public static boolean isDgSpaceSource(String bundleId) {
        return bundleId != null && !bundleId.isBlank() && !PLATFORM_BUNDLE_ID.equals(bundleId);
    }

    /**
     * 将 scope 内扫描到的 MCP 写入运行时配置。
     * 数字空间来源 {@code put} 覆盖；application/platform 来源 {@code putIfAbsent} 兜底。
     */
    public static void applyScopedMcp(BundleMcpLoader.McpResource resource) {
        if (resource == null || resource.name() == null || resource.config() == null) {
            return;
        }
        String name = resource.name();
        McpConfig incoming = resource.config();
        Map<String, McpConfig> runtime = AgentRTProp.INSTANCE.getMcp();
        if (isDgSpaceSource(resource.bundleId())) {
            runtime.put(name, incoming);
            log.debug("MCP {} overridden by dgspace bundle {}", name, resource.bundleId());
        } else {
            runtime.putIfAbsent(name, incoming);
            log.debug("MCP {} applied from platform config (if absent)", name);
        }
    }

    /** 配置指纹 — 用于判断是否需要因数字空间覆盖而重连。 */
    public static String fingerprint(McpConfig config) {
        if (config == null) {
            return "";
        }
        return config.getType() + "|" + config.getUrl() + "|" + config.isEnabled();
    }

    public static boolean configDiffers(McpConfig a, McpConfig b) {
        return !Objects.equals(fingerprint(a), fingerprint(b));
    }

    /**
     * 在 apply 之后确保 MCP 已连接；数字空间覆盖导致配置变化时会重连。
     */
    public static void recordConnectedFingerprint(String name) {
        McpConfig config = AgentRTProp.INSTANCE.getMcp().get(name);
        if (config != null && McpClientService.INSTANCE != null
                && "connected".equals(McpClientService.INSTANCE.getStatusMap().get(name))) {
            CONNECTED_FINGERPRINTS.put(name, fingerprint(config));
        }
    }

    public static void ensureConnected(BundleMcpLoader.McpResource resource) {
        if (resource == null || McpClientService.INSTANCE == null) {
            return;
        }
        String name = resource.name();
        McpConfig config = AgentRTProp.INSTANCE.getMcp().get(name);
        if (config == null) {
            return;
        }
        if (!config.isEnabled()) {
            McpClientService.INSTANCE.getStatusMap().putIfAbsent(name, "disabled");
            return;
        }

        boolean dgSpace = isDgSpaceSource(resource.bundleId());
        String status = McpClientService.INSTANCE.getStatusMap().get(name);
        String fp = fingerprint(config);
        boolean connected = "connected".equals(status);
        boolean fingerprintMatch = fp.equals(CONNECTED_FINGERPRINTS.get(name));

        if (connected && fingerprintMatch && !dgSpace) {
            return;
        }
        if (connected && fingerprintMatch) {
            return;
        }

//        try {
//            McpClientService.INSTANCE.connect(name);
//            if ("connected".equals(McpClientService.INSTANCE.getStatusMap().get(name))) {
//                CONNECTED_FINGERPRINTS.put(name, fp);
//                log.info("Connected scoped MCP {} from {} (dgspace={})", name, resource.bundleId(), dgSpace);
//            }
//        } catch (Exception e) {
//            log.warn("Failed to connect scoped MCP {} from {}: {}", name, resource.bundleId(), e.getMessage());
//        }
    }

    public static void clearFingerprintsForTest() {
        CONNECTED_FINGERPRINTS.clear();
    }
}
