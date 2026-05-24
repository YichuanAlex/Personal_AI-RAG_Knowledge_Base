package com.winning.ihs.agentrt.core.memory;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import com.winning.ihs.agentrt.base.model.Memory;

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

    private final Path baseDir; // 文件存储根目录
    private final Map<String, Memory> cache = new ConcurrentHashMap<>(); // 按组合 key 缓存的记忆条目

    public FileMemoryStore(Path baseDir) {
        this.baseDir = baseDir;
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
    public Memory write(String directory, String userId, String path, String content) {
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
            entry.setCreatedAt(Long.valueOf(System.currentTimeMillis()));
            entry.setUpdatedAt(Long.valueOf(System.currentTimeMillis()));
            cache.put(key, entry);
            return entry;
        } catch (IOException e) {
            log.warn("FileMemoryStore write failed: " + e.getMessage());
            return null;
        }
    }

    @Override
    public Memory append(String directory, String userId, String path, String content) {
        Path filePath = resolvePath(directory, userId, path);
        try {
            Files.createDirectories(filePath.getParent());
            if (Files.exists(filePath)) {
                // 附加换行分隔符 — 对应 TS append 行为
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
    public void remove(String directory, String userId, String path) {
        Path filePath = resolvePath(directory, userId, path);
        try {
            Files.deleteIfExists(filePath);
            cache.remove(key(directory, userId, path));
        } catch (IOException ignored) {}
    }

    @Override
    public List<Memory> search(String query, String directory, String userId, int maxResults, double minScore) {
        // 文件型存储不支持语义搜索 — 退化为关键词匹配
        if (directory == null || directory.isBlank() || userId == null || userId.isBlank()) {
            return List.of();
        }
        List<Memory> results = new ArrayList<>();
        Path dirPath = baseDir.resolve(directory).resolve(userId);
        if (!Files.isDirectory(dirPath)) return List.of();

        String[] terms = query.toLowerCase().split("\\s+");
        try {
            // 递归遍历查找所有 .md 文件
            java.util.stream.Stream<Path> walk = Files.walk(dirPath);
            walk.filter(Files::isRegularFile)
                .filter(p -> p.getFileName().toString().endsWith(FILE_EXT))
                .forEach(entry -> {
                    try {
                        String content = Files.readString(entry, StandardCharsets.UTF_8).toLowerCase();
                        int matchScore = 0;
                        for (String term : terms) {
                            if (term.length() > 2 && content.contains(term)) {
                                matchScore++;
                            }
                        }
                        if (matchScore >= minScore * terms.length) {
                            // 从相对路径重建逻辑路径
                            Path relative = dirPath.relativize(entry);
                            String fileName = relative.toString();
                            // 去除 .md 后缀
                            String path = fileName.substring(0, fileName.length() - FILE_EXT.length());
                            Memory mem = new Memory();
                            mem.setPath(path);
                            mem.setDirectory(directory);
                            mem.setUserId(userId);
                            mem.setContent(content);
                            mem.setCreatedAt(Long.valueOf(System.currentTimeMillis()));
                            mem.setUpdatedAt(Long.valueOf(System.currentTimeMillis()));
                            results.add(mem);
                        }
                    } catch (IOException ignored) {}
                });
            walk.close();
        } catch (IOException e) {
            log.warn("FileMemoryStore search failed: " + e.getMessage());
        }
        return results.subList(0, Math.min(maxResults, results.size()));
    }

    @Override
    public List<String> listPaths(String directory, String userId) {
        Path dirPath = baseDir.resolve(directory).resolve(userId);
        if (!Files.exists(dirPath)) return List.of();

        List<String> paths = new ArrayList<>();
        try {
            // 递归遍历查找所有 .md 文件
            java.util.stream.Stream<Path> walk = Files.walk(dirPath);
            walk.filter(Files::isRegularFile)
                .filter(p -> p.getFileName().toString().endsWith(FILE_EXT))
                .forEach(entry -> {
                    // 从相对路径重建逻辑路径
                    Path relative = dirPath.relativize(entry);
                    String fileName = relative.toString();
                    // 去除 .md 后缀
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

    public Path getBaseDir() { return baseDir; }
    public Map<String, Memory> getCache() { return cache; }
}