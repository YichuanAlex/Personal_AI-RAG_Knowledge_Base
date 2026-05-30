package com.winning.ihs.agentrt.core.resource;

import java.nio.file.Path;

/**
 * 资源扫描索引条目 — 供 SkillService / MCP / A2UI 加载使用。
 */
public final class ResourceEntry {
    private final ResourceType type;
    private final String name;
    private final Path filePath;
    private final Path directory;
    private final String sourceId;
    private final int priority;

    public ResourceEntry(ResourceType type, String name, Path filePath, Path directory,
                         String sourceId, int priority) {
        this.type = type;
        this.name = name;
        this.filePath = filePath;
        this.directory = directory;
        this.sourceId = sourceId;
        this.priority = priority;
    }

    public ResourceType getType() { return type; }
    public String getName() { return name; }
    public Path getFilePath() { return filePath; }
    public Path getDirectory() { return directory; }
    public String getSourceId() { return sourceId; }
    public int getPriority() { return priority; }
}
