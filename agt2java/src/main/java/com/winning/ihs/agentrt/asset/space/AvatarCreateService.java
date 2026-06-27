package com.winning.ihs.agentrt.asset.space;

import com.winning.ihs.agentrt.asset.avatar.AvatarRegistry;
import com.winning.ihs.agentrt.asset.avatar.AvatarService;
import com.winning.ihs.agentrt.asset.bundle.RuntimeAssetsLoader;
import com.winning.ihs.agentrt.asset.avatar.AvatarInfo;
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
 * 分身创建服务 — 由 BuildAgent 的 avatar_create 工具调用。
 *
 * <p>职责：校验 userId/avatarId → 生成 avatar agent.md（含 instance_id 等分身字段）→
 * staging 原子写入 dgspace/doppel/{userCode}/{avatarId}/.agent/ → 创建资源骨架子目录 → 触发热加载。
 */
@Service
public class AvatarCreateService {
    private static final Logger log = LoggerFactory.getLogger(AvatarCreateService.class);
    public static volatile AvatarCreateService INSTANCE;

    private static final Pattern AVATAR_ID_PATTERN = Pattern.compile("^[a-z0-9][a-z0-9-]{0,31}$");
    private static final List<String> SKELETON_DIRS = List.of("skills", "a2ui", "rest", "dbs", "jobs", "mcp");

    public AvatarCreateService() {
        INSTANCE = this;
    }

    public CreateResult create(AvatarCreateRequest req) {
        if (req == null) {
            return CreateResult.fail("请求为空");
        }
        String userId = trim(req.userId);
        if (userId == null || userId.isBlank()) {
            return CreateResult.fail("userId 为空");
        }
        String avatarId = trim(req.avatarId);
        if (avatarId == null || !AVATAR_ID_PATTERN.matcher(avatarId).matches()) {
            return CreateResult.fail("avatarId 非法（需小写字母/数字/中划线，长度 1–32，首字符非中划线）: " + req.avatarId);
        }
        AgentRTProp props = AgentRTProp.INSTANCE;
        if (props == null || !DgspaceService.isEnabled()) {
            return CreateResult.fail("数字空间未配置");
        }

        String userCode = UserCodeResolver.resolveUserCode(userId);
        Path userRepo = DgSpacePaths.doppelUserRepo(props, userCode);
        Path dotAgent = DgSpacePaths.avatarDotAgentDir(userRepo, avatarId);
        if (Files.exists(dotAgent)) {
            return CreateResult.fail("分身已存在: " + avatarId + " (user=" + userCode + ", path=" + dotAgent + ")");
        }
        // 重名检查：同用户下 instanceId/avatarDir 不重复
        for (AvatarInfo existing : AvatarRegistry.list(userId)) {
            String eid = existing.getInstanceId() != null ? existing.getInstanceId() : existing.getName();
            if (avatarId.equals(eid) || avatarId.equals(existing.getAvatarDir())) {
                return CreateResult.fail("分身已注册（重名）: " + avatarId);
            }
        }

        String displayName = trim(req.displayName);
        if (displayName == null) {
            displayName = avatarId;
        }
        String description = trim(req.description);
        if (description == null) {
            description = "";
        }
        String mode = trim(req.mode);
        if (mode == null || mode.isBlank()) {
            mode = "primary";
        }
        String prompt = req.prompt != null ? req.prompt : "";
        String instanceId = String.valueOf(System.currentTimeMillis());

        String agentMd = renderAvatarMd(instanceId, displayName, description, mode, prompt, req);

        try {
            writeAtomically(dotAgent, agentMd);
            log.info("Avatar created: user={} avatar={} path={}", userCode, avatarId, dotAgent);
        } catch (Exception e) {
            log.warn("Avatar create failed: user={} avatar={} {}", userCode, avatarId, e.getMessage());
            return CreateResult.fail("写入失败: " + e.getMessage());
        }

        // 触发该用户分身资产热加载：重扫 AvatarRegistry + 清 merged assets 缓存
        try {
            boolean enabled = AvatarService.isEnabled();
            AvatarService.invalidateUser(userId);     // 清 AvatarRegistry 该用户条目
            AvatarService.ensureUserLoaded(userId);   // 重扫 doppel/{user}/ 注册新分身
            int count = AvatarRegistry.list(userId).size();
            log.info("Avatar hot-reload: user={} avatarServiceEnabled={} registeredCount={}", userId, enabled, count);
            RuntimeAssetsLoader.invalidateForUserCode(userCode); // 清 merged assets cache
        } catch (Exception e) {
            log.warn("Reload after avatar create failed: {}", e.getMessage());
        }

        return CreateResult.ok(avatarId, dotAgent.toString());
    }

    private String renderAvatarMd(String instanceId, String displayName, String description,
                                   String mode, String prompt, AvatarCreateRequest req) {
        StringBuilder sb = new StringBuilder();
        sb.append("---\n");
        sb.append("instance_id: \"").append(instanceId).append("\"\n");
        sb.append("instance_name: ").append(escYaml(displayName)).append("\n");
        sb.append("display_name: ").append(escYaml(displayName)).append("\n");
        sb.append("description: ").append(escYaml(description)).append("\n");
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
        sb.append("appearance:\n");
        sb.append("  avatar_url: .agent/person/avatar.svg\n");
        sb.append("  voice: {}\n");
        sb.append("---\n\n");
        sb.append(prompt);
        if (!prompt.endsWith("\n")) {
            sb.append("\n");
        }
        return sb.toString();
    }

    private void writeAtomically(Path dotAgent, String agentMd) throws IOException {
        // dotAgent 即 .agent 目录；先建它，staging 放其内（同目录原子移动最稳）
        Files.createDirectories(dotAgent);
        Path staging = dotAgent.resolve(".staging-" + System.nanoTime());
        try {
            Files.createDirectories(staging);
            Files.writeString(staging.resolve("agent.md"), agentMd);
            Files.move(staging.resolve("agent.md"), dotAgent.resolve("agent.md"),
                    StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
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

    public static class AvatarCreateRequest {
        public String userId;
        public String avatarId;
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
        public final String avatarId;
        public final String path;

        private CreateResult(boolean success, String message, String avatarId, String path) {
            this.success = success;
            this.message = message;
            this.avatarId = avatarId;
            this.path = path;
        }

        static CreateResult ok(String avatarId, String path) {
            return new CreateResult(true, "created", avatarId, path);
        }

        static CreateResult fail(String message) {
            return new CreateResult(false, message, null, null);
        }
    }
}
