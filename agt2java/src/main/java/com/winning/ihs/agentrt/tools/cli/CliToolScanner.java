package com.winning.ihs.agentrt.tools.cli;

import com.winning.ihs.agentrt.core.config.AgentRTProp;
import com.winning.ihs.agentrt.core.config.BundleConfig;
import com.winning.ihs.agentrt.core.digitalspace.DigitalSpacePathResolver;
import com.winning.ihs.agentrt.core.resource.ResourceRoot;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Stream;

/**
 * 扫描数字空间 ResourceRoot 与 legacy Bundle 下的 tools/ 目录。
 *
 * <p>覆盖：system、agents 下 .agent、doppel 用户 resource（分身公共）、doppel 分身 .agent（分身专属）。
 */
public final class CliToolScanner {

    private static final Logger log = LoggerFactory.getLogger(CliToolScanner.class);

    private CliToolScanner() {}

    static List<CliToolEntry> scanAll(List<ResourceRoot> roots, List<BundleConfig> bundles) {
        List<CliToolEntry> collected = new ArrayList<>();
        if (roots != null) {
            for (ResourceRoot root : roots) {
                collected.addAll(scanResourceRoot(root.path(), root.sourceId(), root.priority()));
            }
        }
        if (bundles != null) {
            for (BundleConfig bundle : bundles) {
                if (bundle == null || !bundle.isEnabled() || bundle.getPath() == null || bundle.getPath().isBlank()) {
                    continue;
                }
                Path bundlePath = Path.of(bundle.getPath());
                if (!Files.isDirectory(bundlePath)) {
                    continue;
                }
                collected.addAll(scanResourceRoot(bundlePath, "bundle-" + bundle.getId(), 0));
            }
        }
        return dedupeByExposeAs(collected);
    }

    static List<CliToolEntry> scanResourceRoot(Path root, String sourceId, int priority) {
        if (root == null || !Files.isDirectory(root)) {
            return List.of();
        }
        List<CliToolEntry> found = new ArrayList<>();
        scanToolsAt(root.resolve("tools"), sourceId, priority, found);
        Path nested = DigitalSpacePathResolver.resolveResourceRoot(root);
        if (!nested.equals(root)) {
            scanToolsAt(nested.resolve("tools"), sourceId, priority, found);
        }
        return found;
    }

    private static void scanToolsAt(Path toolsRoot, String sourceId, int priority, List<CliToolEntry> found) {
        if (toolsRoot == null || !Files.isDirectory(toolsRoot)) {
            return;
        }
        try (Stream<Path> children = Files.list(toolsRoot)) {
            for (Path child : children.sorted().toList()) {
                if (!Files.isDirectory(child)) {
                    continue;
                }
                String name = child.getFileName().toString();
                if (name.startsWith(".") || DigitalSpacePathResolver.isHiddenOrResourceDir(name)) {
                    continue;
                }
                Path manifest = child.resolve("tool.yaml");
                if (Files.isRegularFile(manifest)) {
                    found.addAll(CliToolManifestParser.parseFile(manifest, sourceId, priority));
                }
            }
        } catch (IOException e) {
            log.warn("Failed to list tools under {}: {}", toolsRoot, e.getMessage());
        }
    }

    static List<CliToolEntry> dedupeByExposeAs(List<CliToolEntry> entries) {
        Map<String, CliToolEntry> map = new LinkedHashMap<>();
        for (CliToolEntry entry : entries) {
            if (entry.exposeAs() == null || entry.exposeAs().isBlank()) {
                continue;
            }
            if (map.containsKey(entry.exposeAs())) {
                log.warn("Skipping duplicate CLI tool {} from {} (kept {})",
                        entry.exposeAs(), entry.sourceId(), map.get(entry.exposeAs()).sourceId());
                continue;
            }
            map.put(entry.exposeAs(), entry);
        }
        return List.copyOf(map.values());
    }

    static List<CliToolEntry> scanConfiguredWorkspace() {
        AgentRTProp props = AgentRTProp.INSTANCE;
        List<ResourceRoot> roots = List.of();
        try {
            roots = com.winning.ihs.agentrt.core.digitalspace.DigitalSpaceRuntimeContext.resolveAllResourceRoots();
        } catch (IOException e) {
            log.warn("resolveAllResourceRoots failed: {}", e.getMessage());
        }
        return scanAll(roots, props.getBundles());
    }
}
