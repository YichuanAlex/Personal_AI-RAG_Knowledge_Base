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
import java.util.concurrent.*;

/**
    * 技能发现 — 从远程 URL 下载技能文件并缓存到本地 ~/.cache/agentrt/skills/ 目录
    * <p>
    * <b>管道流程（3 步）：</b>
    * <ol>
    * <li>拉取 index.json — HTTP GET 远程索引文件，解析为 JSON</li>
    * <li>解析技能列表 — 提取 skills 数组中每个条目的 name + files</li>
    * <li>并发下载 — 使用两层线程池下载所有技能文件</li>
    * </ol>
    * <p>
    * <b>并发策略（两层线程池）：</b>
    * <ul>
    * <li>外层 skillPool（{@value #SKILL_CONCURRENCY} 线程）— 每个技能一个任务，并发下载不同技能</li>
    * <li>内层 filePool（{@value #FILE_CONCURRENCY} 线程）— 每个文件一个任务，并发下载同一技能的多个文件</li>
    * </ul>
    * <p>
    * <b>缓存策略：</b>
    * 已存在的本地文件跳过下载（增量更新），目录结构为 {cacheDir}/{skillName}/{file}
    * <p>
    * <b>容错策略：</b>
    * 单个文件下载失败时该技能整体标记为失败（返回 null），不影响其他技能
    * SKILL.md 不存在的技能也会被跳过
    * <p>
    * 非 Spring Bean，由 SkillService.listSkills() 按需 new 出
 */
public class SkillDiscovery {

    private static final Logger log = LoggerFactory.getLogger(SkillDiscovery.class);
    /** Jackson JSON 解析器 — 线程安全，全局复用 */
    private static final ObjectMapper MAPPER = new ObjectMapper();
    /** 技能级并发数 — 同时下载的技能数量上限 */
    private static final int SKILL_CONCURRENCY = 4;
    /** 文件级并发数 — 单个技能内同时下载的文件数量上限 */
    private static final int FILE_CONCURRENCY = 8;
    /** HTTP 超时时间（秒） — 连接超时和请求超时共用此值 */
    private static final int HTTP_TIMEOUT_SECONDS = 30;

    /** HTTP 客户端 — 全局单例，支持重定向（NORMAL 模式）和 30 秒连接超时。HttpClient 是重量级对象，内部维护线程池和连接池，故全局复用 */
    private static final HttpClient HTTP_CLIENT = HttpClient.newBuilder()
            .followRedirects(HttpClient.Redirect.NORMAL)
            .connectTimeout(Duration.ofSeconds(30))
            .build();
    /** 本地缓存根目录 — ~/.cache/agentrt/skills/ */
    private final Path cacheDir;
    /** 是否强制重新下载已缓存的文件（默认 false） */
    private final boolean forceRefresh;

    /**
        * 构造 — 默认不强制刷新缓存
     */
    public SkillDiscovery() {
        this(false);
    }

    /**
        * 构造 — 初始化缓存目录和强制刷新标志
        * 缓存目录固定为 ~/.cache/agentrt/skills/，与 XDG Base Directory 规范对齐
        * @param forceRefresh true 时忽略本地缓存，强制从远程重新下载所有文件
     */
    public SkillDiscovery(boolean forceRefresh) {
        this.forceRefresh = forceRefresh;
        String home = System.getProperty("user.home");
        this.cacheDir = Path.of(home, ".cache", "agentrt", "skills");
    }

    /**
        * 从远程 URL 拉取技能 — 完整的 3 步管道
        * <p>
        * 步骤：
        * <ol>
        * <li>拉取 index.json — 调用 {@link #fetchIndex}，解析 JSON</li>
        * <li>解析技能列表 — 从 skills 数组提取 SkillIndexEntry，过滤缺少 SKILL.md 的条目</li>
        * <li>并发下载 — 外层 skillPool（4 线程）并发处理每个技能
        * 内层 filePool（8 线程）并发下载同一技能的所有文件</li>
        * </ol>
        * <p>
        * 超时控制：每个技能的下载 Future 有 60 秒超时
        * @param url 指向技能索引的基础 URL（如 https://example.com/.well-known/skills/）
        * @return 成功下载的技能本地目录列表（绝对路径）；全部失败时返回空列表
     */
    public List<String> pull(String url) {
        // 规范化 base URL（确保以 "/" 结尾）
        String base = url.endsWith("/") ? url : url + "/";
        // 拼接 index.json 完整 URL
        String indexUrl = URI.create(base).resolve("index.json").toString();
        // host 用于后续拼接各技能文件的下载 URL（去掉末尾 "/"）
        String host = base.substring(0, base.length() - 1);

        log.info("Fetching skill index from: {}", indexUrl);

        // === 步骤 1：拉取 index.json ===
        JsonNode indexData = fetchIndex(indexUrl);
        if (indexData == null) return List.of();

        // === 步骤 2：从索引解析技能列表 ===
        // 验证 skills 字段存在且为数组
        JsonNode skillsNode = indexData.get("skills");
        if (skillsNode == null || !skillsNode.isArray()) {
            log.warn("Invalid index.json: no 'skills' array at {}", indexUrl);
            return List.of();
        }

        List<SkillIndexEntry> entries = new ArrayList<>();
        for (JsonNode skillNode : skillsNode) {
            SkillIndexEntry entry = parseIndexEntry(skillNode);
            if (entry == null) continue;
            // 技能必须包含 SKILL.md 入口文件，否则无法被 SkillScanner 识别
            if (!entry.getFiles().contains("SKILL.md")) {
                log.warn("Skill entry missing SKILL.md: {} at {}", entry.getName(), indexUrl);
                continue;
            }
            entries.add(entry);
        }

        // === 步骤 3：并发下载每个技能的文件 ===
        // 外层线程池：每个技能一个 Future 任务
        ExecutorService skillPool = Executors.newFixedThreadPool(SKILL_CONCURRENCY);
        List<Future<String>> futures = new ArrayList<>();

        for (SkillIndexEntry entry : entries) {
            futures.add(skillPool.submit(() -> downloadSkill(entry, host)));
        }

        // 收集结果：每个 Future 对应一个技能的本地目录路径
        List<String> dirs = new ArrayList<>();
        for (Future<String> future : futures) {
            try {
                // 每个技能 60 秒超时（含其内部所有文件的下载时间）
                String dir = future.get(60, TimeUnit.SECONDS);
                if (dir != null) dirs.add(dir);
            } catch (Exception e) {
                log.warn("Failed to download skill: {}", e.getMessage());
            }
        }
        skillPool.shutdown();
        try {
            if (!skillPool.awaitTermination(60, TimeUnit.SECONDS)) {
                skillPool.shutdownNow();
            }
        } catch (InterruptedException e) {
            skillPool.shutdownNow();
            Thread.currentThread().interrupt();
        }

        log.info("Pulled {} skill directories from {}", dirs.size(), url);
        return dirs;
    }

    /**
        * 拉取 index.json — HTTP GET 请求并解析为 Jackson JsonNode
        * @param indexUrl index.json 的完整 URL
        * @return 解析后的 JSON 根节点；HTTP 非 200 或解析失败时返回 null
     */
    private JsonNode fetchIndex(String indexUrl) {
        try {
            HttpRequest request = HttpRequest.newBuilder()
                    .uri(URI.create(indexUrl))
                    .header("Accept", "application/json")
                    .GET()
                    .timeout(Duration.ofSeconds(30))
                    .build();
            HttpResponse<String> response = HTTP_CLIENT.send(request, HttpResponse.BodyHandlers.ofString());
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

    /**
        * 解析索引中的单个技能条目 — 从 JSON 节点提取 name 和 files 字段
        * @param node JSON 技能节点（需包含 "name" 和 "files" 字段）
        * @return 解析后的 SkillIndexEntry；缺少必要字段时返回 null
     */
    private SkillIndexEntry parseIndexEntry(JsonNode node) {
        if (!node.has("name") || !node.has("files")) return null;
        String name = node.get("name").asText();
        List<String> files = new ArrayList<>();
        for (JsonNode fileNode : node.get("files")) {
            files.add(fileNode.asText());
        }
        return new SkillIndexEntry(name, files);
    }

    /**
        * 下载单个技能的全部文件 — 内层线程池并发下载，全部成功后验证 SKILL.md 存在
        * <p>
        * 文件 URL 拼接规则：{host}/{skillName}/{file}（如 https://example.com/skills/my-skill/SKILL.md）
        * <p>
        * 容错：任一文件下载失败 → 整个技能返回 null（不返回部分下载结果）
        * @param entry 技能索引条目（含 name + files 列表）
        * @param host  远程主机基础 URL（不含末尾 "/"）
        * @return 技能本地目录的绝对路径；下载失败或 SKILL.md 缺失时返回 null
     */
    private String downloadSkill(SkillIndexEntry entry, String host) {
        Path skillRoot = cacheDir.resolve(entry.getName());

        // 内层线程池：每个文件一个 Future 任务
        ExecutorService filePool = Executors.newFixedThreadPool(FILE_CONCURRENCY);
        List<Future<Boolean>> fileFutures = new ArrayList<>();

        for (String file : entry.getFiles()) {
            // 拼接文件下载 URL：{host}/{skillName}/{file}
            String fileUrl = URI.create(host + "/" + entry.getName() + "/").resolve(file).toString();
            Path dest = skillRoot.resolve(file);
            fileFutures.add(filePool.submit(() -> downloadFile(fileUrl, dest)));
        }

        // 等待所有文件下载完成，任一失败则标记 allOk = false
        boolean allOk = true;
        for (Future<Boolean> future : fileFutures) {
            try {
                // 单个文件 30 秒超时
                if (!future.get(30, TimeUnit.SECONDS)) allOk = false;
            } catch (Exception e) {
                allOk = false;
            }
        }
        filePool.shutdown();
        try {
            if (!filePool.awaitTermination(30, TimeUnit.SECONDS)) {
                filePool.shutdownNow();
            }
        } catch (InterruptedException e) {
            filePool.shutdownNow();
            Thread.currentThread().interrupt();
        }

        if (!allOk) return null;

        // 验证 SKILL.md 是否存在
        if (Files.exists(skillRoot.resolve("SKILL.md"))) {
            return skillRoot.toAbsolutePath().toString();
        }
        log.warn("SKILL.md missing after download for skill: {}", entry.getName());
        return null;
    }

    /**
        * 下载单个文件 — HTTP GET 并写入本地目标路径
        * <p>
        * 缓存优化：目标文件已存在时直接返回 true（跳过下载），实现增量更新
        * 下载前自动创建父目录（Files.createDirectories）
        * @param url  文件的完整下载 URL
        * @param dest 本地目标路径（如 ~/.cache/agentrt/skills/my-skill/SKILL.md）
        * @return true 下载成功或文件已缓存；false 下载失败（HTTP 非 200 或 IO 异常）
     */
    private boolean downloadFile(String url, Path dest) {
        // 缓存优化：已存在且不强制刷新时跳过下载
        if (Files.exists(dest) && !forceRefresh) return true;

        try {
            // 确保父目录存在（如 skills/my-skill/subdir/）
            Files.createDirectories(dest.getParent());

            HttpRequest request = HttpRequest.newBuilder()
                    .uri(URI.create(url))
                    .GET()
                    .timeout(Duration.ofSeconds(30))
                    .build();
            HttpResponse<byte[]> response = HTTP_CLIENT.send(request, HttpResponse.BodyHandlers.ofByteArray());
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