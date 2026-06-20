package com.winning.ihs.agentrt.tools.cli;

import com.winning.ihs.agentrt.asset.dgspace.DgSpacePaths;
import com.winning.ihs.agentrt.asset.bundle.BundleRef;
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
 * 扫描数字空间 BundleRef 下的 tools/ 目录。
 */
public final class CliToolScanner {

    private static final Logger log = LoggerFactory.getLogger(CliToolScanner.class);

    private CliToolScanner() {}

    public static List<CliToolEntry> scanRoots(List<BundleRef> roots) {
        List<CliToolEntry> collected = new ArrayList<>();
        if (roots != null) {
            for (BundleRef root : roots) {
                collected.addAll(scanResourceRoot(root.path(), root.bundleId(), root.priority()));
            }
        }
        return dedupeByExposeAs(collected);
    }

    public static List<CliToolEntry> scanResourceRoot(Path root, String bundleId, int priority) {
        if (root == null || !Files.isDirectory(root)) {
            return List.of();
        }
        List<CliToolEntry> found = new ArrayList<>();
        scanToolsAt(root.resolve("tools"), bundleId, priority, found);
        Path nested = DgSpacePaths.nestedSharedDir(root);
        if (nested != null) {
            scanToolsAt(nested.resolve("tools"), bundleId, priority, found);
        }
        return found;
    }

    /** 仅扫描 bundle 根 {@code tools/}，不含 nested {@code shared/}。 */
    public static List<CliToolEntry> loadBundleTools(Path bundleRoot, String bundleId, int priority) {
        if (bundleRoot == null || !Files.isDirectory(bundleRoot)) {
            return List.of();
        }
        List<CliToolEntry> found = new ArrayList<>();
        scanToolsAt(bundleRoot.resolve("tools"), bundleId, priority, found);
        return List.copyOf(found);
    }

    private static void scanToolsAt(Path toolsRoot, String bundleId, int priority, List<CliToolEntry> found) {
        if (toolsRoot == null || !Files.isDirectory(toolsRoot)) {
            return;
        }
        try (Stream<Path> children = Files.list(toolsRoot)) {
            for (Path child : children.sorted().toList()) {
                if (!Files.isDirectory(child)) {
                    continue;
                }
                String name = child.getFileName().toString();
                if (name.startsWith(".") || DgSpacePaths.isHiddenOrSharedDir(name)) {
                    continue;
                }
                Path manifest = child.resolve("tool.yaml");
                if (Files.isRegularFile(manifest)) {
                    found.addAll(CliToolManifestParser.parseFile(manifest, bundleId, priority));
                }
            }
        } catch (IOException e) {
            log.warn("Failed to list tools under {}: {}", toolsRoot, e.getMessage());
        }
    }

    public static List<CliToolEntry> dedupeByExposeAs(List<CliToolEntry> entries) {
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
}
