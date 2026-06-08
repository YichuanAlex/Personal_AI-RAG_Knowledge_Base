package com.winning.ihs.agentrt.core.bundle;

import java.nio.file.Path;

/**
    * 资源扫描索引条目 — 供 SkillService / MCP / A2UI 加载使用
 */
public final class BundleEntry {
    private final BundleAssetType type;
    private final String name;
    private final Path filePath;
    private final Path directory;
    private final String bundleId;
    private final int priority;

    public BundleEntry(BundleAssetType type, String name, Path filePath, Path directory,
                         String bundleId, int priority) {
        this.type = type;
        this.name = name;
        this.filePath = filePath;
        this.directory = directory;
        this.bundleId = bundleId;
        this.priority = priority;
    }

    public BundleAssetType getType() { return type; }
    public String getName() { return name; }
    public Path getFilePath() { return filePath; }
    public Path getDirectory() { return directory; }
    public String getBundleId() { return bundleId; }
    public int getPriority() { return priority; }
}
