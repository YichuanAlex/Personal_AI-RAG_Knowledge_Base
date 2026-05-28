package com.winning.ihs.agentrt.core.skills;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.*;

/**
 * 技能发现实现类 — 从远程 URL 下载技能文件并缓存到本地 ~/.cache/agentrt/skills/ 目录。
 * 管道流程：拉取 index.json -> 下载技能文件 -> 扫描 SKILL.md。
 * 使用 JDK HttpClient + 线程池实现并发下载（skillConcurrency=4, fileConcurrency=8）。
 */
public class SkillDiscoveryImpl implements SkillDiscovery {

    private static final Logger log = LoggerFactory.getLogger(SkillDiscoveryImpl.class);
    private static final ObjectMapper MAPPER = new ObjectMapper();
    private static final int SKILL_CONCURRENCY = 4;  // 技能并发下载线程数
    private static final int FILE_CONCURRENCY = 8;  // 单个技能文件并发下载线程数

    private final HttpClient httpClient; // HTTP 客户端 — 支持重定向和30秒连接超时
    private final Path cacheDir;       // 本地缓存根目录

    public SkillDiscoveryImpl() {
        this.httpClient = HttpClient.newBuilder()
                .followRedirects(HttpClient.Redirect.NORMAL)
                .connectTimeout(Duration.ofSeconds(30))
                .build();
        String home = System.getProperty("user.home");
        this.cacheDir = Path.of(home, ".cache", "agentrt", "skills");
    }

    /**
     * 从远程 URL 拉取技能。
     * 流程：1. 拉取 index.json；2. 解析技能列表；3. 并发下载每个技能的文件。
     *
     * @param url 指向技能索引的基础 URL
     * @return 拉取到的技能所在本地目录列表
     */
    @Override
    public List<String> pull(String url) {
        String base = url.endsWith("/") ? url : url + "/";
        String indexUrl = URI.create(base).resolve("index.json").toString();
        String host = base.substring(0, base.length() - 1);

        log.info("Fetching skill index from: {}", indexUrl);

        // 1. 拉取 index.json
        JsonNode indexData = fetchIndex(indexUrl);
        if (indexData == null) return List.of();

        // 2. 从索引解析技能列表
        JsonNode skillsNode = indexData.get("skills");
        if (skillsNode == null || !skillsNode.isArray()) {
            log.warn("Invalid index.json: no 'skills' array at {}", indexUrl);
            return List.of();
        }

        List<SkillIndexEntry> entries = new ArrayList<>();
        for (JsonNode skillNode : skillsNode) {
            SkillIndexEntry entry = parseIndexEntry(skillNode);
            if (entry == null) continue;
            if (!entry.getFiles().contains("SKILL.md")) {
                log.warn("Skill entry missing SKILL.md: {} at {}", entry.getName(), indexUrl);
                continue;
            }
            entries.add(entry);
        }

        // 3. 并发下载每个技能的文件
        ExecutorService skillPool = Executors.newFixedThreadPool(SKILL_CONCURRENCY);
        List<Future<String>> futures = new ArrayList<>();

        for (SkillIndexEntry entry : entries) {
            futures.add(skillPool.submit(() -> downloadSkill(entry, host)));
        }

        List<String> dirs = new ArrayList<>();
        for (Future<String> future : futures) {
            try {
                String dir = future.get(60, TimeUnit.SECONDS);
                if (dir != null) dirs.add(dir);
            } catch (Exception e) {
                log.warn("Failed to download skill: {}", e.getMessage());
            }
        }
        skillPool.shutdown();

        log.info("Pulled {} skill directories from {}", dirs.size(), url);
        return dirs;
    }

    private JsonNode fetchIndex(String indexUrl) {
        try {
            HttpRequest request = HttpRequest.newBuilder()
                    .uri(URI.create(indexUrl))
                    .header("Accept", "application/json")
                    .GET()
                    .timeout(Duration.ofSeconds(30))
                    .build();
            HttpResponse<String> response = httpClient.send(request, HttpResponse.BodyHandlers.ofString());
            if (response.statusCode() != 200) {
                log.warn("Failed to fetch index: HTTP {} from {}", response.statusCode(), indexUrl);
                return null;
            }
            return MAPPER.readTree(response.body());
        } catch (Exception e) {
            log.warn("Failed to fetch index from {}: {}", indexUrl, e.getMessage());
            return null;
        }
    }

    private SkillIndexEntry parseIndexEntry(JsonNode node) {
        if (!node.has("name") || !node.has("files")) return null;
        String name = node.get("name").asText();
        List<String> files = new ArrayList<>();
        for (JsonNode fileNode : node.get("files")) {
            files.add(fileNode.asText());
        }
        return new SkillIndexEntry(name, files);
    }

    private String downloadSkill(SkillIndexEntry entry, String host) {
        Path skillRoot = cacheDir.resolve(entry.getName());

        ExecutorService filePool = Executors.newFixedThreadPool(FILE_CONCURRENCY);
        List<Future<Boolean>> fileFutures = new ArrayList<>();

        for (String file : entry.getFiles()) {
            String fileUrl = URI.create(host + "/" + entry.getName() + "/").resolve(file).toString();
            Path dest = skillRoot.resolve(file);
            fileFutures.add(filePool.submit(() -> downloadFile(fileUrl, dest)));
        }

        boolean allOk = true;
        for (Future<Boolean> future : fileFutures) {
            try {
                if (!future.get(30, TimeUnit.SECONDS)) allOk = false;
            } catch (Exception e) {
                allOk = false;
            }
        }
        filePool.shutdown();

        if (!allOk) return null;

        // 验证 SKILL.md 是否存在
        if (Files.exists(skillRoot.resolve("SKILL.md"))) {
            return skillRoot.toAbsolutePath().toString();
        }
        log.warn("SKILL.md missing after download for skill: {}", entry.getName());
        return null;
    }

    private boolean downloadFile(String url, Path dest) {
        // 跳过已缓存的文件
        if (Files.exists(dest)) return true;

        try {
            // 确保父目录存在
            Files.createDirectories(dest.getParent());

            HttpRequest request = HttpRequest.newBuilder()
                    .uri(URI.create(url))
                    .GET()
                    .timeout(Duration.ofSeconds(30))
                    .build();
            HttpResponse<byte[]> response = httpClient.send(request, HttpResponse.BodyHandlers.ofByteArray());
            if (response.statusCode() != 200) {
                log.warn("Failed to download {}: HTTP {}", url, response.statusCode());
                return false;
            }
            Files.write(dest, response.body());
            return true;
        } catch (Exception e) {
            log.warn("Failed to download {}: {}", url, e.getMessage());
            return false;
        }
    }
}