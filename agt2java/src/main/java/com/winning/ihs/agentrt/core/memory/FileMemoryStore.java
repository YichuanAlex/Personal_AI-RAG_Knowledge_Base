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
    public Memory get(String directory, String userId, String path) {
        String key = key(directory, userId, path);
        Memory cached = cache.get(key);
        if (cached != null) return cached;

        Path filePath = resolvePath(directory, userId, path);
        if (!Files.exists(filePath)) return null;

        try {
            String content = Files.readString(filePath, StandardCharsets.UTF_8);
            Memory entry = new Memory();
            entry.setPath(path);
            entry.setDirectory(directory);
            entry.setUserId(userId);
            entry.setContent(content);
            entry.setCreatedAt(Long.valueOf(System.currentTimeMillis()));
            entry.setUpdatedAt(Long.valueOf(System.currentTimeMillis()));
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
        Path filePath = resolvePath(directory, userId, path);
        try {
            Files.createDirectories(filePath.getParent());
            Files.writeString(filePath, content, StandardCharsets.UTF_8);

            String key = key(directory, userId, path);
            Memory entry = new Memory();
            entry.setPath(path);
            entry.setDirectory(directory);
            entry.setUserId(userId);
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
                          MemoryType type, String description) {
        Path filePath = resolvePath(directory, userId, path);
        try {
            Files.createDirectories(filePath.getParent());
            if (Files.exists(filePath)) {
                String existing = Files.readString(filePath, StandardCharsets.UTF_8);
                String newContent = existing + "\n" + content;
                Files.writeString(filePath, newContent, StandardCharsets.UTF_8);
            } else {
                Files.writeString(filePath, content, StandardCharsets.UTF_8);
            }

            String fileContent = Files.readString(filePath, StandardCharsets.UTF_8);
            String key = key(directory, userId, path);
            Memory entry = new Memory();
            entry.setPath(path);
            entry.setDirectory(directory);
            entry.setUserId(userId);
            entry.setContent(fileContent);
            entry.setType(type != null ? type : MemoryType.inferFromPath(path));
            if (description != null && !description.isBlank()) entry.setDescription(description);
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
    public Memory append(String directory, String userId, String path, String content) {
        return append(directory, userId, path, content, null, null);
    }

    @Override
    public void remove(String directory, String userId, String path) {
        String key = key(directory, userId, path);
        cache.remove(key); // 先清缓存
        Path filePath = resolvePath(directory, userId, path);
        try {
            Files.deleteIfExists(filePath);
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
    private Path resolvePath(String directory, String userId, String path) {
        return baseDir.resolve(directory).resolve(userId).resolve(path + FILE_EXT);
    }

    /** 构造缓存 key — 格式为 directory/userId/path */
    private String key(String directory, String userId, String path) {
        return directory + "/" + userId + "/" + path;
    }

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
                        String fileName = relative.toString();
                        String memPath = fileName.substring(0, fileName.length() - FILE_EXT.length());
                        String content = Files.readString(entry, StandardCharsets.UTF_8);
                        Memory mem = new Memory();
                        mem.setPath(memPath);
                        mem.setDirectory(directory);
                        mem.setUserId(userId);
                        mem.setContent(content);
                        mem.setCreatedAt(System.currentTimeMillis());
                        mem.setUpdatedAt(System.currentTimeMillis());
                        all.add(mem);
                    } catch (IOException ignored) {}
                });
        } catch (IOException e) {
            log.warn("loadAllMemories failed: " + e.getMessage());
        }
        return all;
    }

    public Path getBaseDir() { return baseDir; }
    public Map<String, Memory> getCache() { return cache; }
}