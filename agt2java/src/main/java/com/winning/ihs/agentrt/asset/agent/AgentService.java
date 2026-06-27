package com.winning.ihs.agentrt.asset.agent;

import com.winning.ihs.agentrt.asset.builtin.DefaultAgentRegistry;
import com.winning.ihs.agentrt.asset.agent.AgentSpaceScanner;
import com.winning.ihs.agentrt.rest.loader.DgSpaceAssetUrl;
import com.winning.ihs.agentrt.asset.space.DgspaceService;
import com.winning.ihs.agentrt.asset.space.DgSpacePaths;
import com.winning.ihs.agentrt.core.config.AgentRTProp;
import com.winning.ihs.agentrt.core.config.DgSpaceConfig;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Agent 核心服务 — 扫描、注册与运行时解析的统一入口。
 *
 * <p>仅覆盖内置与 dgspace {@code agents/} 仓；分身见 {@link com.winning.ihs.agentrt.asset.avatar.Avatar}。
 * 对外 API 一律返回 {@link Agent}（配置 + bundle + effective）；
 * 原始 {@link AgentInfo} 仅保留在内部注册表，供扫描与 {@link AgentRegistry} 索引。
 */
@Service
public class AgentService {

    public AgentService() {
        INSTANCE = this;
    }

    public static volatile AgentService INSTANCE;

    private static final Logger log = LoggerFactory.getLogger(AgentService.class);

    private final AgentFileParser fileParser = new AgentFileParser();
    /**
     * copy-on-write 注册表：扫描在临时 map 完成，最后一次 volatile 赋值原子替换，
     * 读端无锁读旧引用，避免 clear-then-rescan 的空窗与部分填充暴露。
     */
    private volatile Map<String, AgentInfo> agentRegistry = new ConcurrentHashMap<>();
    private volatile boolean scanned = false;

    /** 列出所有可用应用 Agent（内置 + dgspace agents 仓）。 */
    public List<Agent> listAgents() {
        ensureScanned();
        List<Agent> agents = new ArrayList<>();
        for (AgentInfo info : agentRegistry.values()) {
            Agent runtime = Agent.of(info);
            if (runtime != null) {
                agents.add(runtime);
            }
        }
        return agents.stream()
                .sorted(Comparator.comparingInt(a -> a.info().isDefault() ? 0 : 1))
                .toList();
    }

    /** 按名称解析应用 Agent（不含分身）。 */
    public Agent getAgent(String name) {
        AgentInfo info = lookupInfo(name);
        return info != null ? Agent.of(info) : null;
    }

    /** 获取默认运行时 Agent。 */
    public Agent getDefaultAgent() {
        return getAgent(AgentRTProp.INSTANCE.getDefaultAgent());
    }

    /** 标记注册表需重扫，下次访问时整体替换为新扫描结果。 */
    public void invalidateAgentRegistry() {
        scanned = false;
        log.info("Agent registry invalidated; will rescan on next access");
    }

    /** 注册表写入（测试 / 动态注册）；生产扫描结果亦存于此。 */
    public Map<String, AgentInfo> getAgentRegistry() {
        return agentRegistry;
    }

    private void ensureScanned() {
        if (!scanned) {
            synchronized (this) {
                if (!scanned) {
                    scanAgents();
                    scanned = true;
                }
            }
        }
    }

    private AgentInfo lookupInfo(String name) {
        if (name == null || name.isBlank()) {
            return null;
        }
        ensureScanned();
        return agentRegistry.get(name);
    }

    private void scanAgents() {
        // 在临时 map 构建完整结果，最后一次 volatile 赋值原子替换，
        // 读端要么看到旧引用（完整）要么看到新引用（完整），不会看到部分填充。
        Map<String, AgentInfo> next = new ConcurrentHashMap<>();
        Map<String, AgentInfo> builtIn = AgentStateBuilder.buildInfoState(AgentRTProp.INSTANCE);
        next.putAll(builtIn);

        scanDgSpaceAgents(next);

        Path defaultAgentsDir = Path.of(System.getProperty("user.dir")).resolve(".agentrt").resolve("agent");
        if (defaultAgentsDir.toFile().exists()) {
            scanDirectory(defaultAgentsDir, next);
        }
        Path altDefaultAgentsDir = Path.of(System.getProperty("user.dir")).resolve("agent");
        if (altDefaultAgentsDir.toFile().exists()) {
            scanDirectory(altDefaultAgentsDir, next);
        }

        if (next.isEmpty()) {
            AgentInfo defaultInfo = AgentInfo.builder()
                    .name(AgentRTProp.INSTANCE.getDefaultAgent())
                    .description("Default " + AgentRTProp.INSTANCE.getDefaultAgent() + " agent")
                    .mode("primary")
                    .native_(true)
                    .build();
            defaultInfo.setDefault(true);
            next.put(defaultInfo.getName(), defaultInfo);
        }
        agentRegistry = next;
    }

    private static Path agentsRepoRoot() {
        DgspaceService svc = DgspaceService.current();
        if (svc != null) {
            return svc.contentRoot(com.winning.ihs.agentrt.asset.space.ContentKind.AGENTS);
        }
        return DgSpacePaths.agentsRepo(AgentRTProp.INSTANCE);
    }

    private void scanDgSpaceAgents(Map<String, AgentInfo> target) {
        DgSpaceConfig ds = AgentRTProp.INSTANCE.getDgSpace();
        if (!ds.getAgents().isConfigured()) {
            return;
        }
        Path agentsRoot = agentsRepoRoot();
        try {
            for (Path configFile : AgentSpaceScanner.listAgentConfigFiles(agentsRoot)) {
                String agentDirId = AgentSpaceScanner.agentIdFromConfigPath(configFile);
                String name = AgentSpaceScanner.agentNameFromConfigPath(configFile);
                String content = Files.readString(configFile);
                AgentInfo info = fileParser.parseAgentMd(name, content);
                String registeredName = info.getName();
                if (DefaultAgentRegistry.isReservedName(registeredName)) {
                    log.debug("Skipping dgspace agent {} — reserved builtin name", registeredName);
                    continue;
                }
                info.setDefault(registeredName.equals(AgentRTProp.INSTANCE.getDefaultAgent()));
                Map<String, Object> opts = info.getOptions() != null
                        ? new LinkedHashMap<>(info.getOptions()) : new LinkedHashMap<>();
                Path agentDir = agentsRoot.resolve(agentDirId);
                opts.put("workspace_root", agentDir.toString());
                opts.put(com.winning.ihs.agentrt.core.memory.MemoryWorkspaceScope.OPTION_DGSPACE_AGENT_ID, agentDirId);
                resolveAgentAppearanceUrl(info, agentDir, opts);
                info.setOptions(opts);
                target.put(registeredName, info);
            }
        } catch (IOException e) {
            log.warn("Failed to scan digital space agents: {}", e.getMessage());
        }
    }

    private void scanDirectory(Path dir, Map<String, AgentInfo> target) {
        File[] files = dir.toFile().listFiles((d, name) -> name.endsWith(".md"));
        if (files == null) {
            return;
        }
        for (File file : files) {
            try {
                String name = file.getName().replace(".md", "");
                String content = Files.readString(file.toPath());
                AgentInfo info = fileParser.parseAgentMd(name, content);
                if (info.getTools() == null && info.getSkills() == null && info.getMcp() == null
                        && target.containsKey(name)) {
                    log.warn("Agent {} .md YAML parse failed (policies missing), keeping previous config", name);
                    continue;
                }
                info.setDefault(name.equals(AgentRTProp.INSTANCE.getDefaultAgent()));
                target.put(name, info);
            } catch (IOException e) {
                log.warn("Failed to read agent file: {}", file.getAbsolutePath());
            }
        }
    }

    @SuppressWarnings("unchecked")
    private static void resolveAgentAppearanceUrl(AgentInfo info, Path agentDir, Map<String, Object> opts) {
        Object avatarObj = opts.get("__avatar");
        if (!(avatarObj instanceof Map<?, ?> avatarMetaRaw)) {
            return;
        }
        Map<String, Object> avatarMeta = (Map<String, Object>) avatarMetaRaw;
        Object appearanceObj = avatarMeta.get("appearance");
        if (appearanceObj instanceof Map<?, ?> appearance) {
            DgSpaceAssetUrl.applyAppearanceToAvatarMeta(avatarMeta, agentDir, appearance);
            return;
        }
        Object rawUrl = avatarMeta.get("avatarUrl");
        if (rawUrl instanceof String s && !s.isBlank()) {
            String resolved = DgSpaceAssetUrl.resolve(agentDir, s);
            if (resolved != null) {
                avatarMeta.put("avatarUrl", resolved);
            }
        }
    }
}
