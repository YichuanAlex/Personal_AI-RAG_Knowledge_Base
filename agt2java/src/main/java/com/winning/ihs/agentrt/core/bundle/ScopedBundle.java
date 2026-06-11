package com.winning.ihs.agentrt.core.bundle;

import com.winning.ihs.agentrt.tools.cli.CliToolEntry;

import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;

/** 单个 Scope（BundleRef 组合）下的数字空间资源快照。 */
public record ScopedBundle(
        String scopeKey,
        List<BundleRef> roots,
        List<BundleEntry> skillEntries,
        List<CliToolEntry> cliTools,
        List<BundleMcpLoader.McpResource> mcps,
        List<BundleContentScanner.A2uiScanDir> a2uiDirs,
        List<BundleEntry> a2uiEntries
) {
    public Set<String> mcpServerNames() {
        return mcps.stream().map(BundleMcpLoader.McpResource::name).collect(Collectors.toUnmodifiableSet());
    }
}
