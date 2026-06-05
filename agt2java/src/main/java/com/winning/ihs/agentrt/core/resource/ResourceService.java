package com.winning.ihs.agentrt.core.resource;

import com.winning.ihs.agentrt.core.config.AgentRTProp;
import com.winning.ihs.agentrt.core.config.DigitalSpaceConfig;
import com.winning.ihs.agentrt.core.config.McpConfig;
import com.winning.ihs.agentrt.core.digitalspace.DigitalSpaceRuntimeContext;
import com.winning.ihs.agentrt.core.digitalspace.DigitalSpacePathResolver;
import com.winning.ihs.agentrt.core.mcpsdk.McpClientService;
import com.winning.ihs.agentrt.core.job.def.JobDefScanner;
import com.winning.ihs.agentrt.core.skills.SkillService;
import com.winning.ihs.agentrt.tools.cli.CliToolService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * 数字空间资源扫描编排 — system / agents / doppel 资源组，分发给 SkillService / MCP / A2UI。
 */
@Service
public class ResourceService {

    public static volatile ResourceService INSTANCE;

    private static final Logger log = LoggerFactory.getLogger(ResourceService.class);

    private final ResourceScanner scanner = new ResourceScanner();

    private volatile Map<ResourceType, List<ResourceEntry>> index = Map.of();
    private volatile List<DigitalSpaceMcpLoader.McpResource> mcpResources = List.of();
    private volatile List<ResourceScanner.A2uiScanDir> a2uiDirs = List.of();
    private final Map<String, Boolean> scannedDoppelUsers = new ConcurrentHashMap<>();

    public ResourceService() {
        INSTANCE = this;
    }

    public static boolean isDigitalSpaceEnabled() {
        DigitalSpaceConfig cfg = AgentRTProp.INSTANCE.getDigitalSpace();
        if (cfg.isConfigured()) {
            return true;
        }
        String repoRoot = cfg.getRepoRoot();
        if (repoRoot == null || repoRoot.isBlank()) {
            return false;
        }
        return Files.isDirectory(DigitalSpacePathResolver.repoRoot(AgentRTProp.INSTANCE));
    }

    /** 全量扫描 system + agents + doppel */
    public synchronized void scanAll() {
        if (!isDigitalSpaceEnabled()) {
            clearIndex();
            return;
        }
        try {
            scanForRoots(DigitalSpaceRuntimeContext.resolveAllResourceRoots());
        } catch (Exception e) {
            log.warn("Digital space full scan failed: {}", e.getMessage());
            clearIndex();
        }
    }

    public synchronized void scanForRoots(List<ResourceRoot> roots) {
        if (!isDigitalSpaceEnabled()) {
            clearIndex();
            return;
        }
        List<ResourceEntry> allEntries = new ArrayList<>();
        List<DigitalSpaceMcpLoader.McpResource> mcps = new ArrayList<>();
        List<ResourceScanner.A2uiScanDir> a2ui = new ArrayList<>();

        for (ResourceRoot root : roots) {
            scanResourceRoot(root.path(), root.sourceId(), root.priority(), allEntries, mcps, a2ui);
        }

        index = mergeByType(allEntries);
        mcpResources = List.copyOf(mcps);
        a2uiDirs = List.copyOf(a2ui);
        log.info("Digital space resources scanned: roots={}, skills={}, mcp={}, a2uiDirs={}",
                roots.size(),
                listByType(ResourceType.SKILL).size(),
                mcpResources.size(),
                a2uiDirs.size());
        registerNewMcps(AgentRTProp.INSTANCE);
        refreshCliTools(roots);
        invalidateSkillCache();
        scanJobDefs();
    }

    /** 扫描单个 doppel 用户仓（首次加载分身时调用） */
    public synchronized void scanDoppelUserRepo(String userId) {
        if (!isDigitalSpaceEnabled() || userId == null || userId.isBlank()) {
            return;
        }
        if (scannedDoppelUsers.putIfAbsent(userId, Boolean.TRUE) != null) {
            return;
        }
        try {
            List<ResourceRoot> incremental = DigitalSpaceRuntimeContext.resolveDoppelUserResourceRoots(userId);
            List<ResourceEntry> merged = new ArrayList<>();
            for (List<ResourceEntry> list : index.values()) {
                merged.addAll(list);
            }
            List<DigitalSpaceMcpLoader.McpResource> mcps = new ArrayList<>(mcpResources);
            List<ResourceScanner.A2uiScanDir> a2ui = new ArrayList<>(a2uiDirs);
            for (ResourceRoot root : incremental) {
                if ("system".equals(root.sourceId())) {
                    continue;
                }
                scanResourceRoot(root.path(), root.sourceId(), root.priority(), merged, mcps, a2ui);
            }
            index = mergeByType(merged);
            mcpResources = List.copyOf(mcps);
            a2uiDirs = List.copyOf(a2ui);
            registerNewMcps(AgentRTProp.INSTANCE);
            try {
                refreshCliTools(DigitalSpaceRuntimeContext.resolveAllResourceRoots());
            } catch (IOException io) {
                log.warn("CLI tool refresh after doppel scan failed: {}", io.getMessage());
            }
            invalidateSkillCache();
            scanJobDefs();
        } catch (Exception e) {
            scannedDoppelUsers.remove(userId);
            log.warn("Failed to scan doppel user {}: {}", userId, e.getMessage());
        }
    }

    public void invalidateUser(String userId) {
        if (userId != null) {
            scannedDoppelUsers.remove(userId);
        }
    }

    public void invalidateCache() {
        scannedDoppelUsers.clear();
        scanAll();
    }

    private void clearIndex() {
        index = Map.of();
        mcpResources = List.of();
        a2uiDirs = List.of();
        scannedDoppelUsers.clear();
        if (CliToolService.INSTANCE != null) {
            CliToolService.INSTANCE.refresh(List.of());
        }
    }

    private static void refreshCliTools(List<ResourceRoot> roots) {
        if (CliToolService.INSTANCE == null) {
            return;
        }
        CliToolService.INSTANCE.refresh(roots);
    }

    private static void invalidateSkillCache() {
        if (SkillService.INSTANCE != null) {
            SkillService.INSTANCE.invalidateCache();
        }
    }

    private static void scanJobDefs() {
        if (JobDefScanner.INSTANCE != null) {
            JobDefScanner.INSTANCE.scanDigitalSpaceRepos();
        }
    }

    public List<ResourceEntry> listByType(ResourceType type) {
        return index.getOrDefault(type, List.of());
    }

    public List<ResourceScanner.A2uiScanDir> getA2uiDirs() {
        return a2uiDirs;
    }

    public void registerNewMcps(AgentRTProp props) {
        Map<String, McpConfig> configured = props.getMcp();
        for (DigitalSpaceMcpLoader.McpResource resource : mcpResources) {
            configured.putIfAbsent(resource.name(), resource.config());
        }
        if (McpClientService.INSTANCE == null) {
            return;
        }
        for (DigitalSpaceMcpLoader.McpResource resource : mcpResources) {
            String name = resource.name();
            if (!resource.config().isEnabled()) {
                McpClientService.INSTANCE.getStatusMap().putIfAbsent(name, "disabled");
                continue;
            }
            if ("connected".equals(McpClientService.INSTANCE.getStatusMap().get(name))) {
                continue;
            }
            try {
                McpClientService.INSTANCE.connect(name);
                log.info("Connected digital space MCP {} from {}", name, resource.sourceId());
            } catch (Exception e) {
                log.warn("Failed to connect digital space MCP {}: {}", name, e.getMessage());
            }
        }
    }

    private void scanResourceRoot(Path root, String sourceId, int priority,
                                  List<ResourceEntry> allEntries,
                                  List<DigitalSpaceMcpLoader.McpResource> mcps,
                                  List<ResourceScanner.A2uiScanDir> a2ui) {
        if (!Files.isDirectory(root)) {
            return;
        }
        scanResourceRootLayer(root, sourceId, priority, allEntries, mcps, a2ui);
        Path nested = DigitalSpacePathResolver.resolveResourceRoot(root);
        if (!nested.equals(root)) {
            scanResourceRootLayer(nested, sourceId, priority, allEntries, mcps, a2ui);
        }
    }

    private void scanResourceRootLayer(Path root, String sourceId, int priority,
                                       List<ResourceEntry> allEntries,
                                       List<DigitalSpaceMcpLoader.McpResource> mcps,
                                       List<ResourceScanner.A2uiScanDir> a2ui) {
        scanSkillsUnder(allEntries, root, sourceId, priority);
        scanMcpUnder(mcps, root, sourceId, priority);
        Path a2uiRoot = root.resolve(ResourceType.A2UI.dirName());
        if (!Files.isDirectory(a2uiRoot)) {
            return;
        }
        boolean duplicateDir = a2ui.stream()
                .anyMatch(d -> d.path().equals(a2uiRoot.toAbsolutePath().normalize()));
        if (!duplicateDir) {
            a2ui.add(new ResourceScanner.A2uiScanDir(sourceId, a2uiRoot));
        }
        for (ResourceEntry entry : scanner.scanA2uiRoots(a2uiRoot, sourceId, priority)) {
            boolean exists = allEntries.stream().anyMatch(
                    e -> e.getType() == ResourceType.A2UI
                            && e.getName().equals(entry.getName())
                            && e.getFilePath().equals(entry.getFilePath()));
            if (!exists) {
                allEntries.add(entry);
            }
        }
    }

    private void scanMcpUnder(List<DigitalSpaceMcpLoader.McpResource> mcps, Path base,
                              String sourceId, int priority) {
        Path mcpRoot = base.resolve(ResourceType.MCP.dirName());
        for (DigitalSpaceMcpLoader.McpResource mcp :
                DigitalSpaceMcpLoader.scanUserMcpRoot(mcpRoot, sourceId, priority)) {
            if (mcps.stream().noneMatch(m -> m.name().equals(mcp.name()))) {
                mcps.add(mcp);
            } else {
                log.warn("Skipping duplicate MCP {} from {}", mcp.name(), sourceId);
            }
        }
    }

    private void scanSkillsUnder(List<ResourceEntry> allEntries, Path base, String sourceId, int priority) {
        Path skillsRoot = base.resolve(ResourceType.SKILL.dirName());
        if (!Files.isDirectory(skillsRoot)) {
            return;
        }
        List<ResourceEntry> found = scanner.scanSkillRoots(skillsRoot, sourceId, priority);
        for (ResourceEntry entry : found) {
            boolean duplicate = allEntries.stream().anyMatch(
                    e -> e.getType() == ResourceType.SKILL && e.getName().equals(entry.getName()));
            if (!duplicate) {
                allEntries.add(entry);
            } else {
                log.warn("Skipping duplicate skill {} from {}", entry.getName(), sourceId);
            }
        }
        if (!found.isEmpty()) {
            log.debug("Scanned {} skills under {} (source={})", found.size(), skillsRoot, sourceId);
        }
    }

    private static Map<ResourceType, List<ResourceEntry>> mergeByType(List<ResourceEntry> entries) {
        Map<ResourceType, List<ResourceEntry>> map = new LinkedHashMap<>();
        for (ResourceEntry entry : entries) {
            map.computeIfAbsent(entry.getType(), k -> new ArrayList<>()).add(entry);
        }
        return Map.copyOf(map);
    }
}
