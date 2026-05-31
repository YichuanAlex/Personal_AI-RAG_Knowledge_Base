package com.winning.ihs.agentrt.base.service;

import com.winning.ihs.agentrt.core.agents.AgentInfo;
import com.winning.ihs.agentrt.core.agents.AgentStateBuilder;
import com.winning.ihs.agentrt.core.avatar.AvatarService;
import com.winning.ihs.agentrt.base.server.RequestCtx;
import com.winning.ihs.agentrt.core.config.AgentRTProp;
import com.winning.ihs.agentrt.core.config.BundleConfig;
import com.winning.ihs.agentrt.core.config.DigitalSpaceConfig;
import com.winning.ihs.agentrt.core.digitalspace.AgentSpaceScanner;
import com.winning.ihs.agentrt.core.digitalspace.DigitalSpacePathResolver;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.*;
import java.util.concurrent.ConcurrentHashMap;

import org.springframework.stereotype.Service;

/**
 * Agent 注册与扫描服务 — 管理 agent 定义信息的注册、扫描与获取。
 * 先注册内置 agent，再扫描 bundle 目录中的自定义 .md 文件覆盖内置。
 */
@Service
public class AgentService {

    /** Spring 构造后设置静态实例，便于非 Spring 管理的类访问 */
    public AgentService() { INSTANCE = this; }
    /** 全局静态实例，供非 Spring 管理类直接访问 */
    public static volatile AgentService INSTANCE;
    private static final Logger log = LoggerFactory.getLogger(AgentService.class);

    /** agent .md 文件解析器 */
    private final AgentFileParser fileParser = new AgentFileParser();
    /** agent 注册表：name → AgentInfo */
    private final Map<String, AgentInfo> agentRegistry = new ConcurrentHashMap<>();

    /**
     * 列出所有已注册的 agent，默认 agent 排在最前。
     */
    public List<AgentInfo> listAgents() {
        if (agentRegistry.isEmpty()) {
            scanAgents();
        }
        List<AgentInfo> agents = new ArrayList<>(agentRegistry.values());
        String userId = RequestCtx.currentUserId();
        if (userId != null && !userId.isBlank() && AvatarService.isEnabled()) {
            List<AgentInfo> avatars = AvatarService.listAvatars(userId);
            if (!avatars.isEmpty()) {
                log.debug("Listed {} avatar agent(s) for user {}", avatars.size(), userId);
            }
            agents.addAll(avatars);
        } else if (AvatarService.isEnabled()) {
            log.debug("Avatar enabled but no X-Agentrt-User-Id on request; skipping avatar list");
        }
        return agents.stream()
                .sorted(Comparator.comparingInt(a -> a.isDefault() ? 0 : 1))
                .toList();
    }

    /** 按名称获取 agent 信息（含数字分身） */
    public AgentInfo getAgent(String name) {
        if (agentRegistry.isEmpty()) scanAgents();
        AgentInfo agent = agentRegistry.get(name);
        if (agent != null) return agent;
        String userId = RequestCtx.currentUserId();
        if (userId != null && !userId.isBlank() && AvatarService.isEnabled()) {
            return AvatarService.getAvatar(userId, name);
        }
        return null;
    }

    /** 获取默认 agent */
    public AgentInfo getDefaultAgent() {
        return getAgent(AgentRTProp.INSTANCE.getDefaultAgent());
    }

    /**
     * 扫描并注册所有 agent：先注册内置，再扫描 bundle 目录中 .md 文件覆盖内置。
     */
    private void scanAgents() {
        // 1. 注册内置 agent（从 AgentStateBuilder 构建）
        Map<String, AgentInfo> builtIn = AgentStateBuilder.buildState(AgentRTProp.INSTANCE);
        agentRegistry.putAll(builtIn);

        // 2. 扫描 digital space agents-repo（优先于 bundle）
        scanDigitalSpaceAgents();

        // 3. 扫描 bundle 目录中的自定义 agent .md 文件（可覆盖内置，fallback）
        for (BundleConfig bundle : AgentRTProp.INSTANCE.getBundles()) {
            if (!bundle.isEnabled()) continue;
            Path bundlePath = Path.of(bundle.getPath());
            Path agentsDir = bundlePath.resolve(".agentrt").resolve("agent");
            if (agentsDir.toFile().exists()) {
                scanDirectory(agentsDir);
            }
            Path altAgentsDir = bundlePath.resolve("agent");
            if (altAgentsDir.toFile().exists()) {
                scanDirectory(altAgentsDir);
            }
        }

        // 同时扫描默认 agent 目录
        Path defaultAgentsDir = Path.of(System.getProperty("user.dir")).resolve(".agentrt").resolve("agent");
        if (defaultAgentsDir.toFile().exists()) {
            scanDirectory(defaultAgentsDir);
        }
        Path altDefaultAgentsDir = Path.of(System.getProperty("user.dir")).resolve("agent");
        if (altDefaultAgentsDir.toFile().exists()) {
            scanDirectory(altDefaultAgentsDir);
        }

        // 如果没找到任何 agent，添加默认 agent
        if (agentRegistry.isEmpty()) {
            AgentInfo defaultInfo = AgentInfo.builder()
                    .name(AgentRTProp.INSTANCE.getDefaultAgent())
                    .description("Default " + AgentRTProp.INSTANCE.getDefaultAgent() + " agent")
                    .mode("primary")
                    .native_(true)
                    .build();
            defaultInfo.setDefault(true);
            agentRegistry.put(defaultInfo.getName(), defaultInfo);
        }
    }

    private void scanDigitalSpaceAgents() {
        DigitalSpaceConfig ds = AgentRTProp.INSTANCE.getDigitalSpace();
        if (!ds.getAgents().isConfigured()) return;
        Path agentsRoot = DigitalSpacePathResolver.agentsRepo(AgentRTProp.INSTANCE);
        try {
            for (Path configFile : AgentSpaceScanner.listAgentConfigFiles(agentsRoot)) {
                String agentDirId = AgentSpaceScanner.agentIdFromConfigPath(configFile);
                String name = AgentSpaceScanner.agentNameFromConfigPath(configFile);
                String content = Files.readString(configFile);
                AgentInfo info = fileParser.parseAgentMd(name, content);
                String registeredName = info.getName();
                info.setDefault(registeredName.equals(AgentRTProp.INSTANCE.getDefaultAgent()));
                Map<String, Object> opts = info.getOptions() != null
                        ? new LinkedHashMap<>(info.getOptions()) : new LinkedHashMap<>();
                opts.put("workspace_root", agentsRoot.resolve(agentDirId).toString());
                opts.put(com.winning.ihs.agentrt.core.memory.MemoryWorkspaceScope.OPTION_DIGITAL_SPACE_AGENT_ID, agentDirId);
                info.setOptions(opts);
                agentRegistry.put(registeredName, info);
            }
        } catch (IOException e) {
            log.warn("Failed to scan digital space agents: {}", e.getMessage());
        }
    }

    /**
     * 扫描目录中所有 .md 文件，解析为 AgentInfo 并注册。
     * 如果 .md YAML 解析失败（策略字段缺失）且内置已存在同名 agent，则保留内置配置。
     */
    private void scanDirectory(Path dir) {
        File[] files = dir.toFile().listFiles((d, name) -> name.endsWith(".md"));
        if (files == null) return;
        for (File file : files) {
            try {
                String name = file.getName().replace(".md", "");
                String content = Files.readString(file.toPath());
                AgentInfo info = fileParser.parseAgentMd(name, content);
                if (info.getTools() == null && info.getSkills() == null && info.getMcp() == null
                        && agentRegistry.containsKey(name)) {
                    log.warn("Agent {} .md YAML parse failed (policies missing), keeping previous config", name);
                    continue;
                }
                info.setDefault(name.equals(AgentRTProp.INSTANCE.getDefaultAgent()));
                agentRegistry.put(name, info);
            } catch (IOException e) {
                log.warn("Failed to read agent file: {}", file.getAbsolutePath());
            }
        }
    }

    /** 获取 agent 注册表 */
    public Map<String, AgentInfo> getAgentRegistry() { return agentRegistry; }
}