package com.winning.ihs.agentrt.asset.space;

import com.winning.ihs.agentrt.asset.agent.AgentInfo;
import com.winning.ihs.agentrt.asset.agent.AgentRegistry;
import com.winning.ihs.agentrt.asset.builtin.DefaultAgentRegistry;
import com.winning.ihs.agentrt.core.config.AgentRTProp;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.List;
import java.util.regex.Pattern;

/**
 * 智能体创建服务 — 由 BuildAgent 的 agent_create 工具调用。
 *
 * <p>职责：校验 agentId → 生成 agent.md（YAML frontmatter + prompt 正文）→
 * staging 目录原子写入 dgspace/agents/{id}/.agent/ → 创建资源骨架子目录 → 触发热加载。
 *
 * <p>安全：仅 fullAccess 调用方可成功（guard 在工具层已放行 .agent 写入）；
 * 服务内部再次校验保留名与重名，避免覆盖既有智能体。
 */
@Service
public class AgentCreateService {
    private static final Logger log = LoggerFactory.getLogger(AgentCreateService.class);
    public static volatile AgentCreateService INSTANCE;

    /** agentId 命名规则：小写字母/数字/中划线，长度 1–32，首字符非中划线。 */
    private static final Pattern AGENT_ID_PATTERN = Pattern.compile("^[a-z0-9][a-z0-9-]{0,31}$");

    /** 资源骨架子目录（对齐 BundleAssetType）。 */
    private static final List<String> SKELETON_DIRS = List.of("skills", "a2ui", "rest", "dbs", "jobs", "mcp");

    public AgentCreateService() {
        INSTANCE = this;
    }

    public CreateResult create(AgentCreateRequest req) {
        if (req == null) {
            return CreateResult.fail("请求为空");
        }
        String agentId = trim(req.agentId);
        if (agentId == null || !AGENT_ID_PATTERN.matcher(agentId).matches()) {
            return CreateResult.fail("agentId 非法（需小写字母/数字/中划线，长度 1–32，首字符非中划线）: " + req.agentId);
        }
        if (DefaultAgentRegistry.isReservedName(agentId)) {
            return CreateResult.fail("agentId 为内置保留名，不可使用: " + agentId);
        }
        AgentRTProp props = AgentRTProp.INSTANCE;
        if (props == null || !DgspaceService.isEnabled()) {
            return CreateResult.fail("数字空间未配置");
        }
        Path dotAgent = DgSpacePaths.agentDotAgentDir(props, agentId);
        if (Files.exists(dotAgent)) {
            return CreateResult.fail("智能体已存在: " + agentId + " (path=" + dotAgent + ")");
        }
        if (AgentRegistry.get(agentId) != null) {
            return CreateResult.fail("智能体已注册（重名）: " + agentId);
        }

        String displayName = trim(req.displayName);
        if (displayName == null) {
            displayName = agentId;
        }
        String description = trim(req.description);
        if (description == null) {
            description = "";
        }
        String mode = normalizeCreateMode(trim(req.mode));
        String prompt = req.prompt != null ? req.prompt : "";

        String agentMd = renderAgentMd(agentId, displayName, description, mode, prompt, req);

        try {
            writeAtomically(dotAgent, agentMd);
            log.info("Agent created: id={} path={}", agentId, dotAgent);
        } catch (Exception e) {
            log.warn("Agent create failed: id={} {}", agentId, e.getMessage());
            return CreateResult.fail("写入失败: " + e.getMessage());
        }

        // 触发热加载
        try {
            if (DgspaceService.INSTANCE != null) {
                DgspaceService.INSTANCE.reload();
            }
        } catch (Exception e) {
            log.warn("Reload after agent create failed: {}", e.getMessage());
        }

        return CreateResult.ok(agentId, dotAgent.toString());
    }

    /**
     * dgspace/agents 用户智能体默认 primary（会话下拉可见）。
     * 模型常误传 subagent（把专项助手当成内置 explore 那类子智能体）；coordinator 保留。
     */
    static String normalizeCreateMode(String mode) {
        if (mode == null || mode.isBlank()) {
            return "primary";
        }
        String m = mode.trim().toLowerCase();
        if ("coordinator".equals(m)) {
            return "coordinator";
        }
        if ("subagent".equals(m)) {
            log.info("agent_create: normalize mode subagent -> primary (user agents belong in session picker)");
            return "primary";
        }
        if ("primary".equals(m)) {
            return "primary";
        }
        log.warn("agent_create: unknown mode {}, using primary", mode);
        return "primary";
    }

    /** 生成 agent.md 内容（YAML frontmatter + prompt 正文）。 */
    private String renderAgentMd(String agentId, String displayName, String description,
                                  String mode, String prompt, AgentCreateRequest req) {
        StringBuilder sb = new StringBuilder();
        sb.append("---\n");
        sb.append("name: ").append(agentId).append("\n");
        sb.append("description: ").append(escYaml(description)).append("\n");
        sb.append("display_name: ").append(escYaml(displayName)).append("\n");
        sb.append("mode: ").append(mode).append("\n");
        if (req.model != null && !req.model.isBlank()) {
            sb.append("model: ").append(req.model.trim()).append("\n");
        }
        if (req.steps != null && req.steps > 0) {
            sb.append("steps: ").append(req.steps).append("\n");
        }
        if (req.hidden != null && req.hidden) {
            sb.append("hidden: true\n");
        }
        sb.append("tools:\n");
        sb.append("  allow: ").append(yamlList(req.toolsAllow, "*")).append("\n");
        sb.append("  deny: ").append(yamlList(req.toolsDeny, null)).append("\n");
        sb.append("  ask: []\n");
        sb.append("skills:\n");
        sb.append("  allow: ").append(yamlList(req.skillsAllow, "*")).append("\n");
        sb.append("  deny: ").append(yamlList(req.skillsDeny, null)).append("\n");
        sb.append("  ask: []\n");
        sb.append("mcp:\n");
        sb.append("  allow: ").append(yamlList(req.mcpAllow, "*")).append("\n");
        sb.append("  deny: ").append(yamlList(req.mcpDeny, null)).append("\n");
        sb.append("  ask: []\n");
        sb.append("a2ui:\n");
        sb.append("  allow: ").append(yamlList(req.a2uiAllow, "*")).append("\n");
        sb.append("  deny: ").append(yamlList(req.a2uiDeny, null)).append("\n");
        sb.append("  ask: []\n");
        sb.append("---\n\n");
        sb.append(prompt);
        if (!prompt.endsWith("\n")) {
            sb.append("\n");
        }
        return sb.toString();
    }

    /** staging 目录原子写入 agent.md + 创建骨架子目录。 */
    private void writeAtomically(Path dotAgent, String agentMd) throws IOException {
        // dotAgent 即 .agent 目录；先建它，staging 放其内（同目录原子移动最稳）
        Files.createDirectories(dotAgent);
        Path staging = dotAgent.resolve(".staging-" + System.nanoTime());
        try {
            Files.createDirectories(staging);
            Files.writeString(staging.resolve("agent.md"), agentMd);
            Files.move(staging.resolve("agent.md"), dotAgent.resolve("agent.md"),
                    StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
            // 骨架子目录
            for (String dir : SKELETON_DIRS) {
                Files.createDirectories(dotAgent.resolve(dir));
            }
        } finally {
            try {
                if (Files.exists(staging)) {
                    Files.deleteIfExists(staging);
                }
            } catch (IOException ignored) {
            }
        }
    }

    private static String trim(String s) {
        return s == null ? null : s.trim().isEmpty() ? null : s.trim();
    }

    private static String escYaml(String s) {
        if (s == null) return "\"\"";
        // 简单处理：含特殊字符则用双引号包裹并转义内引号
        if (s.contains(":") || s.contains("#") || s.contains("\"") || s.startsWith(" ")
                || s.endsWith(" ") || s.contains("\n")) {
            return "\"" + s.replace("\"", "\\\"") + "\"";
        }
        return s;
    }

    private static String yamlList(List<String> items, String defaultVal) {
        if (items == null || items.isEmpty()) {
            return defaultVal != null ? "[\"" + defaultVal + "\"]" : "[]";
        }
        List<String> quoted = new ArrayList<>();
        for (String it : items) {
            if (it != null && !it.isBlank()) {
                quoted.add("\"" + it.trim().replace("\"", "\\\"") + "\"");
            }
        }
        if (quoted.isEmpty()) {
            return defaultVal != null ? "[\"" + defaultVal + "\"]" : "[]";
        }
        return "[" + String.join(", ", quoted) + "]";
    }

    // ── 结果与请求载体 ──

    public static class AgentCreateRequest {
        public String agentId;
        public String displayName;
        public String description;
        public String mode;
        public String prompt;
        public String model;
        public Integer steps;
        public Boolean hidden;
        public List<String> toolsAllow;
        public List<String> toolsDeny;
        public List<String> skillsAllow;
        public List<String> skillsDeny;
        public List<String> mcpAllow;
        public List<String> mcpDeny;
        public List<String> a2uiAllow;
        public List<String> a2uiDeny;
    }

    public static class CreateResult {
        public final boolean success;
        public final String message;
        public final String agentId;
        public final String path;

        private CreateResult(boolean success, String message, String agentId, String path) {
            this.success = success;
            this.message = message;
            this.agentId = agentId;
            this.path = path;
        }

        static CreateResult ok(String agentId, String path) {
            return new CreateResult(true, "created", agentId, path);
        }

        static CreateResult fail(String message) {
            return new CreateResult(false, message, null, null);
        }
    }
}
