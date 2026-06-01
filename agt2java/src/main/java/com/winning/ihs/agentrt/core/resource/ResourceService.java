package com.winning.ihs.agentrt.core.resource;

import com.winning.ihs.agentrt.core.config.AgentRTProp;
import com.winning.ihs.agentrt.core.config.McpConfig;
import com.winning.ihs.agentrt.core.digitalspace.DigitalSpacePathResolver;
import com.winning.ihs.agentrt.core.digitalspace.DigitalSpaceUserResolver;
import com.winning.ihs.agentrt.core.mcpsdk.McpClientService;
import com.winning.ihs.agentrt.core.skills.SkillService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * 数字空间资源扫描编排 — system / users 三层来源，分发给 SkillService / MCP / A2UI。
 *
 * <p>优先级（数值越小越优先，同名资源先注册者保留）：
 * system=0, user=1。</p>
 */
@Service
public class ResourceService {

    public static volatile ResourceService INSTANCE;

    private static final Logger log = LoggerFactory.getLogger(ResourceService.class);
    private static final int PRIORITY_SYSTEM = 0;
    private static final int PRIORITY_USER = 1;

    private final ResourceScanner scanner = new ResourceScanner();

    private volatile Map<ResourceType, List<ResourceEntry>> index = Map.of();
    private volatile List<DigitalSpaceMcpLoader.McpResource> mcpResources = List.of();
    private volatile List<ResourceScanner.A2uiScanDir> a2uiDirs = List.of();
    private final Map<String, Boolean> scannedUsers = new ConcurrentHashMap<>();

    public ResourceService() {
        INSTANCE = this;
    }

    public static boolean isDigitalSpaceEnabled() {
        return AgentRTProp.INSTANCE.getDigitalSpace().isConfigured();
    }

    /** 全量扫描 system + 已 checkout 的 users 仓库 */
    public synchronized void scanAll() {
        if (!isDigitalSpaceEnabled()) {
            index = Map.of();
            mcpResources = List.of();
            a2uiDirs = List.of();
            scannedUsers.clear();
            return;
        }
        AgentRTProp props = AgentRTProp.INSTANCE;
        List<ResourceEntry> allEntries = new ArrayList<>();
        List<DigitalSpaceMcpLoader.McpResource> mcps = new ArrayList<>();
        List<ResourceScanner.A2uiScanDir> a2ui = new ArrayList<>();

        scanRepoRoot(props, DigitalSpacePathResolver.systemRepo(props),
                "system", PRIORITY_SYSTEM, allEntries, mcps, a2ui);

        Path usersRoot = userReposRoot(props);
        if (Files.isDirectory(usersRoot)) {
            try (var stream = Files.list(usersRoot)) {
                for (Path userDir : stream.filter(Files::isDirectory).sorted().toList()) {
                    String userId = userDir.getFileName().toString();
                    if (userId.startsWith(".")) continue;
                    scanUserRepo(props, userId, allEntries, mcps, a2ui);
                }
            } catch (Exception e) {
                log.warn("Failed to list user repos: {}", e.getMessage());
            }
        }

        index = mergeByType(allEntries);
        mcpResources = List.copyOf(mcps);
        a2uiDirs = List.copyOf(a2ui);
        log.info("Digital space resources scanned: skills={}, mcp={}, a2uiDirs={}",
                listByType(ResourceType.SKILL).size(),
                mcpResources.size(),
                a2uiDirs.size());
        registerNewMcps(props);
        invalidateSkillCache();
    }

    /** 扫描单个用户仓（首次加载分身时调用） */
    public synchronized void scanUserRepo(String userId) {
        if (!isDigitalSpaceEnabled() || userId == null || userId.isBlank()) return;
        if (scannedUsers.putIfAbsent(userId, Boolean.TRUE) != null) return;

        AgentRTProp props = AgentRTProp.INSTANCE;
        List<ResourceEntry> merged = new ArrayList<>();
        for (List<ResourceEntry> list : index.values()) {
            merged.addAll(list);
        }
        List<DigitalSpaceMcpLoader.McpResource> mcps = new ArrayList<>(mcpResources);
        List<ResourceScanner.A2uiScanDir> a2ui = new ArrayList<>(a2uiDirs);

        scanUserRepo(props, userId, merged, mcps, a2ui);
        index = mergeByType(merged);
        mcpResources = List.copyOf(mcps);
        a2uiDirs = List.copyOf(a2ui);
        registerNewMcps(props);
        invalidateSkillCache();
    }

    public void invalidateUser(String userId) {
        if (userId != null) scannedUsers.remove(userId);
    }

    public void invalidateCache() {
        scannedUsers.clear();
        scanAll();
    }

    private static void invalidateSkillCache() {
        if (SkillService.INSTANCE != null) {
            SkillService.INSTANCE.invalidateCache();
        }
    }

    public List<ResourceEntry> listByType(ResourceType type) {
        return index.getOrDefault(type, List.of());
    }

    public List<ResourceScanner.A2uiScanDir> getA2uiDirs() {
        return a2uiDirs;
    }

    /** 将数字空间 MCP 合并进 AgentRTProp 并连接尚未连接的 server */
    public void registerNewMcps(AgentRTProp props) {
        if (McpClientService.INSTANCE == null) return;
        Map<String, McpConfig> configured = props.getMcp();
        for (DigitalSpaceMcpLoader.McpResource resource : mcpResources) {
            if (configured.containsKey(resource.name())) {
                continue;
            }
            configured.put(resource.name(), resource.config());
            if (!resource.config().isEnabled()) {
                McpClientService.INSTANCE.getStatusMap().put(resource.name(), "disabled");
                continue;
            }
            try {
                McpClientService.INSTANCE.connect(resource.name());
                log.info("Connected digital space MCP {} from {}", resource.name(), resource.sourceId());
            } catch (Exception e) {
                log.warn("Failed to connect digital space MCP {}: {}", resource.name(), e.getMessage());
            }
        }
    }

    private void scanUserRepo(AgentRTProp props, String userId,
                              List<ResourceEntry> allEntries,
                              List<DigitalSpaceMcpLoader.McpResource> mcps,
                              List<ResourceScanner.A2uiScanDir> a2ui) {
        Path userRepo = DigitalSpacePathResolver.userRepo(props, userId);
        scanRepoRoot(props, userRepo, "user-" + DigitalSpaceUserResolver.resolveUserCode(userId), PRIORITY_USER, allEntries, mcps, a2ui);
    }

    private void scanRepoRoot(AgentRTProp props, Path repoRoot, String sourceLabel, int priority,
                              List<ResourceEntry> allEntries,
                              List<DigitalSpaceMcpLoader.McpResource> mcps,
                              List<ResourceScanner.A2uiScanDir> a2ui) {
        if (!Files.isDirectory(repoRoot)) return;

        Path resourceRoot = DigitalSpacePathResolver.resolveResourceRoot(repoRoot);

        Path skillsRoot = resourceRoot.resolve(ResourceType.SKILL.dirName());
        allEntries.addAll(scanner.scanSkillRoots(skillsRoot, sourceLabel, priority));

        Path mcpRoot = resourceRoot.resolve(ResourceType.MCP.dirName());
        boolean userResourceLayout = !resourceRoot.equals(repoRoot);
        List<DigitalSpaceMcpLoader.McpResource> mcpScanned = userResourceLayout
                ? DigitalSpaceMcpLoader.scanUserMcpRoot(mcpRoot, sourceLabel, priority)
                : DigitalSpaceMcpLoader.scanMcpDir(mcpRoot, sourceLabel, priority);
        for (DigitalSpaceMcpLoader.McpResource mcp : mcpScanned) {
            if (mcps.stream().noneMatch(m -> m.name().equals(mcp.name()))) {
                mcps.add(mcp);
            }
        }

        Path a2uiRoot = resourceRoot.resolve(ResourceType.A2UI.dirName());
        if (Files.isDirectory(a2uiRoot)) {
            a2ui.add(new ResourceScanner.A2uiScanDir(sourceLabel, a2uiRoot));
            allEntries.addAll(scanner.scanA2uiRoots(a2uiRoot, sourceLabel, priority));
        }
    }

    private static Path userReposRoot(AgentRTProp props) {
        return DigitalSpacePathResolver.userRepo(props, "_placeholder").getParent();
    }

    private static Map<ResourceType, List<ResourceEntry>> mergeByType(List<ResourceEntry> entries) {
        Map<ResourceType, List<ResourceEntry>> map = new LinkedHashMap<>();
        for (ResourceEntry entry : entries) {
            map.computeIfAbsent(entry.getType(), k -> new ArrayList<>()).add(entry);
        }
        return Map.copyOf(map);
    }
}
