package com.winning.ihs.agentrt.core.bundle;

import com.winning.ihs.agentrt.core.dgspace.DgSpaceRuntimeContext;
import com.winning.ihs.agentrt.core.mcpsdk.McpRuntimeRegistry;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.IOException;
import java.util.List;

/**
 * 启动时扫描数字空间全部 bundle（system / agents / doppel）中的 MCP 声明并写入运行时配置。
 * application 配置已在 {@link com.winning.ihs.agentrt.core.config.AgentRTProp} 中；同名冲突由数字空间覆盖。
 */
public final class McpDgSpaceBootstrap {

    private static final Logger log = LoggerFactory.getLogger(McpDgSpaceBootstrap.class);

    private McpDgSpaceBootstrap() {
    }

    public static int registerAllFromDgSpace() {
        if (!BundleRuntime.isDgSpaceEnabled()) {
            return 0;
        }
        try {
            List<BundleRef> refs = DgSpaceRuntimeContext.resolveAllBundleRefs();
            ScopedBundle bundle = BundleScopeScanner.scan("startup", refs);
            int count = 0;
            for (BundleMcpLoader.McpResource resource : bundle.mcps()) {
                if (!McpRuntimeRegistry.isDgSpaceSource(resource.bundleId())) {
                    continue;
                }
                McpRuntimeRegistry.applyScopedMcp(resource);
                count++;
            }
            if (count > 0) {
                log.info("Bootstrapped {} MCP server(s) from digital space (refs={})", count, refs.size());
            }
            return count;
        } catch (IOException e) {
            log.warn("Failed to bootstrap MCP from digital space: {}", e.getMessage());
            return 0;
        }
    }
}
