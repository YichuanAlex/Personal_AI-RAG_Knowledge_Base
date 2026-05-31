package com.winning.ihs.agentrt.core.memory;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import com.winning.ihs.agentrt.base.model.Memory;
import com.winning.ihs.agentrt.core.memory.search.FileKeywordStrategy;
import com.winning.ihs.agentrt.core.memory.search.HybridSearchOptions;
import com.winning.ihs.agentrt.core.memory.MemoryType;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.util.*;
import java.util.concurrent.ConcurrentHashMap;
import java.util.Map;

/**
 * 文件型记忆存储 — 与 TS memory/FileMemoryStore.ts 1:1 对应。
 * 将记忆条目以 Markdown 文件存储在磁盘上，路径格式为 {data}/memory/{directory}/{userId}/{path}.md。
 * 使用 java.nio.file API 实现持久化，ConcurrentHashMap 实现内存缓存加速读取。
 * 不支持语义搜索，退化为关键词匹配。
 */
public class FileMemoryStore implements MemoryStore {

    private static final Logger log = LoggerFactory.getLogger(FileMemoryStore.class);
    private static final String FILE_EXT = ".md";
    private static final String META_EXT = ".meta.json";
    private final FileKeywordStrategy keywordStrategy = new FileKeywordStrategy();

    private final Path baseDir; // 文件存储根目录
    private final Map<String, Memory> cache = new ConcurrentHashMap<>(); // 按组合 key 缓存的记忆条目

    public FileMemoryStore(Path baseDir) {
        this.baseDir = baseDir;
    }

    /** 获取指定 directory/userId 的 IndexManager — 索引文件存储在 .memory-index/ 子目录避免冲突 */
    private IndexManager getIndexManager(String directory, String userId) {
        Path indexFile = baseDir.resolve(directory).resolve(userId).resolve(".memory-index").resolve("INDEX.md");
        return new IndexManager(indexFile);
    }

    @Override
    public Memory get(String directory, String userId, String workspaceScope, String path) {
        String scope = MemoryWorkspaceScope.normalize(workspaceScope);
        String key = key(directory, userId, scope, path);
        Memory cached = cache.get(key);
        if (cached != null) return cached;

        Path filePath = resolvePath(directory, userId, scope, path);
        if (!Files.exists(filePath)) return null;

        try {
            String content = Files.readString(filePath, StandardCharsets.UTF_8);
            Memory entry = readMetaAndBuildMemory(directory, userId, scope, path, filePath, content);
            cache.put(key, entry);
            return entry;
        } catch (IOException e) {
            log.warn("FileMemoryStore get failed: " + e.getMessage());
            return null;
        }
    }

    @Override
    public Memory write(String directory, String userId, String path, String content,
                         MemoryType type, String description, double confidence, MemorySource source) {
        return writeScoped(directory, userId, MemoryWorkspaceScope.storageGlobal(), path, content,
                type, description, confidence, source);
    }

    public Memory writeScoped(String directory, String userId, String workspaceScope, String path, String content,
                              MemoryType type, String description, double confidence, MemorySource source) {
        String scope = MemoryWorkspaceScope.scopeForWrite(
                type != null ? type : MemoryType.inferFromPath(path), workspaceScope);
        Path filePath = resolvePath(directory, userId, scope, path);
        try {
            Files.createDirectories(filePath.getParent());
            Files.writeString(filePath, content, StandardCharsets.UTF_8);
            writeMeta(filePath, type, description, confidence, source);

            String key = key(directory, userId, scope, path);
            Memory entry = new Memory();
            entry.setPath(path);
            entry.setDirectory(directory);
            entry.setUserId(userId);
            entry.setWorkspaceScope(scope);
            entry.setContent(content);
            entry.setType(type != null ? type : MemoryType.inferFromPath(path));
            if (description != null && !description.isBlank()) entry.setDescription(description);
            entry.setConfidence(confidence);
            if (source != null) entry.setSource(source.name());
            entry.setCreatedAt(Long.valueOf(System.currentTimeMillis()));
            entry.setUpdatedAt(Long.valueOf(System.currentTimeMillis()));
            cache.put(key, entry);

            String desc = description != null ? description : (content.length() > 50 ? content.substring(0, 50) : content);
            getIndexManager(directory, userId).append("- [" + path + "](" + path + ".md) — " + desc);

            return entry;
        } catch (IOException e) {
            log.warn("FileMemoryStore write failed: " + e.getMessage());
            return null;
        }
    }

    @Override
    public Memory write(String directory, String userId, String path, String content,
                         MemoryType type, String description, double confidence) {
        return write(directory, userId, path, content, type, description, confidence, null);
    }

    @Override
    public Memory write(String directory, String userId, String path, String content) {
        return write(directory, userId, path, content, null, null, 1.0, MemorySource.ACTIVE);
    }

    @Override
    public Memory append(String directory, String userId, String path, String content,
                          MemoryType type, String description, MemorySource source) {
        return appendScoped(directory, userId, MemoryWorkspaceScope.storageGlobal(), path, content, type, description, source);
    }

    public Memory appendScoped(String directory, String userId, String workspaceScope, String path, String content,
                               MemoryType type, String description, MemorySource source) {
        String scope = MemoryWorkspaceScope.scopeForWrite(
                type != null ? type : MemoryType.inferFromPath(path), workspaceScope);
        Path filePath = resolvePath(directory, userId, scope, path);
        try {
            Files.createDirectories(filePath.getParent());

            // 读取已有元数据，保留衰减后的confidence而非重置为initConfidence
            double existingConfidence = source != null ? source.getInitConfidence() : MemorySource.ACTIVE.getInitConfidence();
            MemoryType existingType = type;
            String existingDescription = description;
            String existingSource = source != null ? source.name() : null;

            if (Files.exists(filePath)) {
                Path metaPath = resolveMetaPath(filePath);
                if (Files.exists(metaPath)) {
                    String metaJson = Files.readString(metaPath, StandardCharsets.UTF_8);
                    String confVal = extractJsonField(metaJson, "confidence");
                    if (confVal != null && !confVal.isEmpty()) {
                        try { existingConfidence = Double.parseDouble(confVal); } catch (Exception ignored) {}
                    }
                    String typeVal = extractJsonField(metaJson, "type");
                    if (existingType == null && typeVal != null && !typeVal.isEmpty()) {
                        try { existingType = MemoryType.valueOf(typeVal); } catch (Exception ignored) {}
                    }
                    String descVal = extractJsonField(metaJson, "description");
                    if (existingDescription == null && descVal != null && !descVal.isEmpty()) {
                        existingDescription = descVal;
                    }
                    String srcVal = extractJsonField(metaJson, "source");
                    if (existingSource == null && srcVal != null && !srcVal.isEmpty()) {
                        existingSource = srcVal;
                    }
                }

                String existing = Files.readString(filePath, StandardCharsets.UTF_8);
                String newContent = existing + "\n" + content;
                Files.writeString(filePath, newContent, StandardCharsets.UTF_8);
            } else {
                Files.writeString(filePath, content, StandardCharsets.UTF_8);
            }
            // 追加时保留已有confidence（衰减值），不重置
            writeMeta(filePath, existingType, existingDescription, existingConfidence, source);

            String fileContent = Files.readString(filePath, StandardCharsets.UTF_8);
            String key = key(directory, userId, scope, path);
            Memory entry = new Memory();
            entry.setPath(path);
            entry.setDirectory(directory);
            entry.setUserId(userId);
            entry.setWorkspaceScope(scope);
            entry.setContent(fileContent);
            entry.setType(existingType != null ? existingType : MemoryType.inferFromPath(path));
            if (existingDescription != null && !existingDescription.isBlank()) entry.setDescription(existingDescription);
            entry.setConfidence(existingConfidence); // 使用保留的confidence而非默认1.0
            if (existingSource != null) entry.setSource(existingSource);
            entry.setCreatedAt(Long.valueOf(System.currentTimeMillis()));
            entry.setUpdatedAt(Long.valueOf(System.currentTimeMillis()));
            cache.put(key, entry);
            return entry;
        } catch (IOException e) {
            log.warn("FileMemoryStore append failed: " + e.getMessage());
            return null;
        }
    }

    @Override
    public Memory append(String directory, String userId, String path, String content,
                          MemoryType type, String description) {
        return append(directory, userId, path, content, type, description, MemorySource.ACTIVE);
    }

    @Override
    public Memory append(String directory, String userId, String path, String content) {
        return append(directory, userId, path, content, null, null);
    }

    @Override
    public void remove(String directory, String userId, String workspaceScope, String path) {
        String scope = MemoryWorkspaceScope.normalize(workspaceScope);
        String key = key(directory, userId, scope, path);
        cache.remove(key);
        Path filePath = resolvePath(directory, userId, scope, path);
        Path metaPath = resolveMetaPath(filePath);
        try {
            Files.deleteIfExists(filePath);
            Files.deleteIfExists(metaPath);
        } catch (IOException ignored) {}
        // 同步删除索引行（不阻塞主流程）
        try {
            getIndexManager(directory, userId).remove(path + ".md");
        } catch (Exception ignored) {}
    }

    @Override
    public List<Memory> search(String query, String directory, String userId, int maxResults, double minScore) {
        if (directory == null || directory.isBlank() || userId == null || userId.isBlank()) {
            return List.of();
        }
        // 委托 FileKeywordStrategy 搜索 content + description
        List<Memory> allMemories = loadAllMemories(directory, userId);
        return keywordStrategy.search(query, allMemories, maxResults, minScore);
    }

    @Override
    public List<Memory> hybridSearch(String query, float[] queryVector, String directory, String userId,
                                     int maxResults, double minScore, HybridSearchOptions opts) {
        // 文件模式不支持向量搜索，降级为关键词搜索 + 可选 rerank
        List<Memory> results = search(query, directory, userId, maxResults, minScore);
        if (opts != null && opts.isRerankEnabled() && !results.isEmpty()) {
            results = com.winning.ihs.agentrt.core.memory.Reranker.rerank(new ArrayList<>(results), query);
        }
        return results;
    }

    @Override
    public List<String> listPaths(String directory, String userId) {
        // 优先从 MEMORY.md 索引读取
        IndexManager idx = getIndexManager(directory, userId);
        List<String> indexPaths = idx.listPaths();
        if (!indexPaths.isEmpty()) return indexPaths;

        // 无索引时遍历文件系统
        Path dirPath = baseDir.resolve(directory).resolve(userId);
        if (!Files.exists(dirPath)) return List.of();

        List<String> paths = new ArrayList<>();
        try {
            java.util.stream.Stream<Path> walk = Files.walk(dirPath);
            walk.filter(Files::isRegularFile)
                .filter(p -> p.getFileName().toString().endsWith(FILE_EXT))
                .filter(p -> !p.getParent().getFileName().toString().equals(".memory-index"))
                .filter(p -> !p.getFileName().toString().equals("INDEX.md"))
                .filter(p -> !p.getParent().getFileName().toString().equals(".memory-index"))
                .forEach(entry -> {
                    Path relative = dirPath.relativize(entry);
                    String fileName = relative.toString();
                    paths.add(fileName.substring(0, fileName.length() - FILE_EXT.length()));
                });
            walk.close();
        } catch (IOException ignored) {}
        return paths;
    }

    /** 解析文件路径 — 将 directory/userId/path 组合为完整的文件系统路径 */
    private Path resolvePath(String directory, String userId, String workspaceScope, String path) {
        return baseDir.resolve(directory).resolve(userId).resolve(scopeDirSegment(workspaceScope)).resolve(path + FILE_EXT);
    }

    private static String scopeDirSegment(String workspaceScope) {
        if (MemoryWorkspaceScope.isGlobal(workspaceScope)) {
            return "_global";
        }
        return workspaceScope.replace(':', '_');
    }

    private String key(String directory, String userId, String workspaceScope, String path) {
        return directory + "/" + userId + "/" + workspaceScope + "/" + path;
    }

    /** 从磁盘相对路径解析 scope 与逻辑 path（首段为 {@code _global} / {@code agent_*} / {@code avatar_*}）。 */
    private static ScopePath parseScopeFromRelativePath(String relNoExt) {
        int slash = relNoExt.indexOf('/');
        String first = slash >= 0 ? relNoExt.substring(0, slash) : relNoExt;
        String rest = slash >= 0 ? relNoExt.substring(slash + 1) : "";
        if ("_global".equals(first)) {
            return new ScopePath(MemoryWorkspaceScope.storageGlobal(), rest.isEmpty() ? first : rest);
        }
        if (first.startsWith("agent_")) {
            String id = first.substring("agent_".length());
            return new ScopePath(MemoryWorkspaceScope.agent(id), rest);
        }
        if (first.startsWith("avatar_")) {
            String id = first.substring("avatar_".length());
            return new ScopePath(MemoryWorkspaceScope.avatar(id), rest);
        }
        return new ScopePath(MemoryWorkspaceScope.storageGlobal(), relNoExt);
    }

    private record ScopePath(String workspaceScope, String memoryPath) {}

    /** 加载指定目录/用户下的所有记忆条目（用于委托搜索策略） */
    private List<Memory> loadAllMemories(String directory, String userId) {
        Path dirPath = baseDir.resolve(directory).resolve(userId);
        if (!Files.isDirectory(dirPath)) return List.of();

        List<Memory> all = new ArrayList<>();
        try (java.util.stream.Stream<Path> walk = Files.walk(dirPath)) {
            walk.filter(Files::isRegularFile)
                .filter(p -> p.getFileName().toString().endsWith(FILE_EXT))
                .filter(p -> !p.getParent().getFileName().toString().equals(".memory-index"))
                .forEach(entry -> {
                    try {
                        Path relative = dirPath.relativize(entry);
                        String fileName = relative.toString().replace('\\', '/');
                        String relNoExt = fileName.substring(0, fileName.length() - FILE_EXT.length());
                        ScopePath parsed = parseScopeFromRelativePath(relNoExt);
                        String content = Files.readString(entry, StandardCharsets.UTF_8);
                        Memory mem = readMetaAndBuildMemory(directory, userId,
                                parsed.workspaceScope(), parsed.memoryPath(), entry, content);
                        all.add(mem);
                    } catch (IOException ignored) {}
                });
        } catch (IOException e) {
            log.warn("loadAllMemories failed: " + e.getMessage());
        }
        return all;
    }

    // ── 元数据持久化辅助方法 ──

    /** 解析元数据文件路径 — {contentFile}.meta.json */
    private Path resolveMetaPath(Path contentFilePath) {
        return Path.of(contentFilePath.toString() + META_EXT);
    }

    /** 写入元数据JSON文件 — source/confidence/type/description */
    private void writeMeta(Path contentFilePath, MemoryType type, String description,
                            double confidence, MemorySource source) {
        Path metaPath = resolveMetaPath(contentFilePath);
        try {
            StringBuilder json = new StringBuilder("{");
            json.append("\"type\":\"").append(type != null ? type.name() : "").append("\"");
            json.append(",\"description\":\"").append(description != null ? escapeJson(description) : "").append("\"");
            json.append(",\"confidence\":").append(confidence);
            json.append(",\"source\":\"").append(source != null ? source.name() : "").append("\"");
            json.append("}");
            Files.writeString(metaPath, json.toString(), StandardCharsets.UTF_8);
        } catch (IOException e) {
            log.warn("writeMeta failed: " + e.getMessage());
        }
    }

    /** 读取元数据并构建Memory对象 — 从.meta.json还原source/confidence/type/description */
    private Memory readMetaAndBuildMemory(String directory, String userId, String workspaceScope, String path,
                                            Path contentFilePath, String content) {
        Memory entry = new Memory();
        entry.setPath(path);
        entry.setDirectory(directory);
        entry.setUserId(userId);
        entry.setWorkspaceScope(workspaceScope != null ? workspaceScope : MemoryWorkspaceScope.storageGlobal());
        entry.setContent(content);
        entry.setType(MemoryType.inferFromPath(path));
        entry.setCreatedAt(System.currentTimeMillis());
        entry.setUpdatedAt(System.currentTimeMillis());

        Path metaPath = resolveMetaPath(contentFilePath);
        if (Files.exists(metaPath)) {
            try {
                String metaJson = Files.readString(metaPath, StandardCharsets.UTF_8);
                // 简单JSON解析（无第三方依赖）
                String typeVal = extractJsonField(metaJson, "type");
                String descVal = extractJsonField(metaJson, "description");
                String confVal = extractJsonField(metaJson, "confidence");
                String sourceVal = extractJsonField(metaJson, "source");

                if (typeVal != null && !typeVal.isEmpty()) {
                    try { entry.setType(MemoryType.valueOf(typeVal)); } catch (Exception ignored) {}
                }
                if (descVal != null && !descVal.isEmpty()) entry.setDescription(descVal);
                if (confVal != null && !confVal.isEmpty()) {
                    try { entry.setConfidence(Double.parseDouble(confVal)); } catch (Exception ignored) {}
                }
                if (sourceVal != null && !sourceVal.isEmpty()) entry.setSource(sourceVal);
            } catch (IOException e) {
                log.warn("readMeta failed: " + e.getMessage());
            }
        }
        return entry;
    }

    /** 从简单JSON字符串提取字段值 — 无第三方依赖 */
    private String extractJsonField(String json, String fieldName) {
        String key = "\"" + fieldName + "\"";
        int keyIdx = json.indexOf(key);
        if (keyIdx < 0) return null;
        int colonIdx = json.indexOf(':', keyIdx + key.length());
        if (colonIdx < 0) return null;
        int valueStart = colonIdx + 1;
        // 跳过空白
        while (valueStart < json.length() && json.charAt(valueStart) == ' ') valueStart++;
        if (valueStart >= json.length()) return null;
        if (json.charAt(valueStart) == '"') {
            // 字符串值
            int end = json.indexOf('"', valueStart + 1);
            if (end < 0) return null;
            return json.substring(valueStart + 1, end);
        }
        // 数值值
        int end = valueStart;
        while (end < json.length() && json.charAt(end) != ',' && json.charAt(end) != '}') end++;
        return json.substring(valueStart, end).trim();
    }

    /** JSON字符串简单转义 */
    private String escapeJson(String s) {
        return s.replace("\\", "\\\\").replace("\"", "\\\"").replace("\n", "\\n");
    }

    public Path getBaseDir() { return baseDir; }
    public Map<String, Memory> getCache() { return cache; }
}