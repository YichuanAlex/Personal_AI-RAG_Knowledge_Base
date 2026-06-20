package com.winning.ihs.agentrt.asset.agent;

import com.winning.ihs.agentrt.asset.dgspace.DgSpacePaths;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

public final class AgentSpaceScanner {

    private AgentSpaceScanner() {}

    public static List<Path> listAgentConfigFiles(Path agentsRoot) throws IOException {
        if (!Files.isDirectory(agentsRoot)) return List.of();
        List<Path> result = new ArrayList<>();
        try (var stream = Files.list(agentsRoot)) {
            for (Path dir : stream.filter(Files::isDirectory).toList()) {
                String name = dir.getFileName().toString();
                if (DgSpacePaths.isHiddenOrSharedDir(name)) continue;
                Path configFile = resolveAgentConfigFile(dir);
                if (configFile != null) {
                    result.add(configFile);
                }
            }
        }
        return result;
    }

    /**
     * 解析 agent 主配置：优先 {@code .agent/{agentId}.md}，否则 {@code .agent/*.md}（PRD xxx.md），
     * 最后 fallback 根目录 {@code {agentId}.md}。
     */
    static Path resolveAgentConfigFile(Path agentDir) throws IOException {
        String agentId = agentDir.getFileName().toString();
        Path dotAgent = agentDir.resolve(DgSpacePaths.AGENT_CONFIG_DIR);
        Path canonical = dotAgent.resolve(agentId + ".md");
        if (Files.isRegularFile(canonical)) {
            return canonical;
        }
        Path genericAgent = dotAgent.resolve("agent.md");
        if (Files.isRegularFile(genericAgent)) {
            return genericAgent;
        }
        if (Files.isDirectory(dotAgent)) {
            List<Path> mdFiles;
            try (var stream = Files.list(dotAgent)) {
                mdFiles = stream
                        .filter(Files::isRegularFile)
                        .filter(p -> p.getFileName().toString().endsWith(".md"))
                        .filter(p -> !"agent.md".equals(p.getFileName().toString()))
                        .sorted()
                        .toList();
            }
            if (!mdFiles.isEmpty()) {
                return mdFiles.get(0);
            }
        }
        Path legacy = agentDir.resolve(agentId + ".md");
        if (Files.isRegularFile(legacy)) {
            return legacy;
        }
        return null;
    }

    public static String agentIdFromConfigPath(Path configFile) {
        Path agentDir = configFile.getParent().getParent();
        return agentDir.getFileName().toString();
    }

    /**
     * 运行时 agent 名称：{@code {agentId}.md} / {@code coordinator.md} 等取文件名；
     * v2 通用 {@code agent.md} 取目录名 {@code agents/{agentId}/}，避免多个智能体都注册成 {@code agent}。
     */
    public static String agentNameFromConfigPath(Path configFile) {
        String agentDirId = agentIdFromConfigPath(configFile);
        String fileName = configFile.getFileName().toString();
        if (!fileName.endsWith(".md")) {
            return agentDirId;
        }
        String stem = fileName.substring(0, fileName.length() - 3);
        if ("agent".equals(stem)) {
            return agentDirId;
        }
        return stem;
    }
}
