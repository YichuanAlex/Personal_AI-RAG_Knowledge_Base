package com.winning.ihs.agentrt.core.bundle;

import com.winning.ihs.agentrt.core.config.AgentRTProp;
import com.winning.ihs.agentrt.core.config.McpConfig;
import com.winning.ihs.agentrt.core.dgspace.DgSpacePathResolver;
import com.winning.ihs.agentrt.tools.cli.CliToolEntry;
import com.winning.ihs.agentrt.tools.cli.CliToolScanner;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** 在 BundleRef 列表上扫描 skills / tools / mcp / a2ui，构建 ScopedBundle。 */
final class BundleScopeScanner {

    private static final Logger log = LoggerFactory.getLogger(BundleScopeScanner.class);
    private static final BundleContentScanner SCANNER = new BundleContentScanner();

    private BundleScopeScanner() {}

    static ScopedBundle scan(String scopeKey, List<BundleRef> roots) {
        List<BundleEntry> skillEntries = new ArrayList<>();
        List<CliToolEntry> cliTools = new ArrayList<>();
        List<BundleMcpLoader.McpResource> mcps = new ArrayList<>();
        List<BundleContentScanner.A2uiScanDir> a2uiDirs = new ArrayList<>();
        List<BundleEntry> a2uiEntries = new ArrayList<>();

        if (roots != null) {
            for (BundleRef root : roots) {
                if (root == null || root.path() == null) {
                    continue;
                }
                scanBundleRef(root.path(), root.bundleId(), root.priority(),
                        skillEntries, cliTools, mcps, a2uiDirs, a2uiEntries);
            }
        }

        appendPlatformMcps(mcps);

        return new ScopedBundle(
                scopeKey,
                List.copyOf(roots != null ? roots : List.of()),
                dedupeSkillEntries(skillEntries),
                CliToolScanner.dedupeByExposeAs(cliTools),
                dedupeMcps(mcps),
                List.copyOf(a2uiDirs),
                List.copyOf(a2uiEntries)
        );
    }

    private static void appendPlatformMcps(List<BundleMcpLoader.McpResource> mcps) {
        Map<String, McpConfig> configured = AgentRTProp.INSTANCE.getMcp();
        if (configured == null) {
            return;
        }
        for (Map.Entry<String, McpConfig> entry : configured.entrySet()) {
            String name = entry.getKey();
            McpConfig config = entry.getValue();
            if (config == null || !config.isEnabled()) {
                continue;
            }
            if (mcps.stream().anyMatch(m -> m.name().equals(name))) {
                continue;
            }
            mcps.add(new BundleMcpLoader.McpResource(name, config, "platform", 0));
        }
    }

    private static void scanBundleRef(Path root, String bundleId, int priority,
                                         List<BundleEntry> skillEntries,
                                         List<CliToolEntry> cliTools,
                                         List<BundleMcpLoader.McpResource> mcps,
                                         List<BundleContentScanner.A2uiScanDir> a2uiDirs,
                                         List<BundleEntry> a2uiEntries) {
        if (!Files.isDirectory(root)) {
            return;
        }
        scanBundleRefLayer(root, bundleId, priority, skillEntries, cliTools, mcps, a2uiDirs, a2uiEntries);
        Path nested = DgSpacePathResolver.nestedSharedDir(root);
        if (nested != null) {
            scanBundleRefLayer(nested, bundleId, priority, skillEntries, cliTools, mcps, a2uiDirs, a2uiEntries);
        }
    }

    private static void scanBundleRefLayer(Path root, String bundleId, int priority,
                                              List<BundleEntry> skillEntries,
                                              List<CliToolEntry> cliTools,
                                              List<BundleMcpLoader.McpResource> mcps,
                                              List<BundleContentScanner.A2uiScanDir> a2uiDirs,
                                              List<BundleEntry> a2uiEntries) {
        scanSkillsUnder(skillEntries, root, bundleId, priority);
        cliTools.addAll(CliToolScanner.scanResourceRoot(root, bundleId, priority));
        scanMcpUnder(mcps, root, bundleId, priority);

        Path a2uiRoot = root.resolve(BundleAssetType.A2UI.dirName());
        if (!Files.isDirectory(a2uiRoot)) {
            return;
        }
        boolean duplicateDir = a2uiDirs.stream()
                .anyMatch(d -> d.path().equals(a2uiRoot.toAbsolutePath().normalize()));
        if (!duplicateDir) {
            a2uiDirs.add(new BundleContentScanner.A2uiScanDir(bundleId, a2uiRoot));
        }
        for (BundleEntry entry : SCANNER.scanA2uiRoots(a2uiRoot, bundleId, priority)) {
            boolean exists = a2uiEntries.stream().anyMatch(
                    e -> e.getType() == BundleAssetType.A2UI
                            && e.getName().equals(entry.getName())
                            && e.getFilePath().equals(entry.getFilePath()));
            if (!exists) {
                a2uiEntries.add(entry);
            }
        }
    }

    private static void scanMcpUnder(List<BundleMcpLoader.McpResource> mcps, Path base,
                                     String bundleId, int priority) {
        Path mcpRoot = base.resolve(BundleAssetType.MCP.dirName());
        for (BundleMcpLoader.McpResource mcp :
                BundleMcpLoader.scanUserMcpRoot(mcpRoot, bundleId, priority)) {
            if (mcps.stream().noneMatch(m -> m.name().equals(mcp.name()))) {
                mcps.add(mcp);
            } else {
                log.warn("Skipping duplicate MCP {} from {}", mcp.name(), bundleId);
            }
        }
    }

    private static void scanSkillsUnder(List<BundleEntry> allEntries, Path base, String bundleId, int priority) {
        Path skillsRoot = base.resolve(BundleAssetType.SKILL.dirName());
        if (!Files.isDirectory(skillsRoot)) {
            return;
        }
        List<BundleEntry> found = SCANNER.scanSkillRoots(skillsRoot, bundleId, priority);
        for (BundleEntry entry : found) {
            boolean duplicate = allEntries.stream().anyMatch(
                    e -> e.getType() == BundleAssetType.SKILL && e.getName().equals(entry.getName()));
            if (!duplicate) {
                allEntries.add(entry);
            } else {
                log.warn("Skipping duplicate skill {} from {}", entry.getName(), bundleId);
            }
        }
    }

    private static List<BundleEntry> dedupeSkillEntries(List<BundleEntry> entries) {
        LinkedHashMap<String, BundleEntry> byName = new LinkedHashMap<>();
        for (BundleEntry entry : entries) {
            byName.putIfAbsent(entry.getName(), entry);
        }
        return List.copyOf(byName.values());
    }

    private static List<BundleMcpLoader.McpResource> dedupeMcps(
            List<BundleMcpLoader.McpResource> mcps) {
        LinkedHashMap<String, BundleMcpLoader.McpResource> byName = new LinkedHashMap<>();
        for (BundleMcpLoader.McpResource mcp : mcps) {
            byName.putIfAbsent(mcp.name(), mcp);
        }
        return List.copyOf(byName.values());
    }
}
