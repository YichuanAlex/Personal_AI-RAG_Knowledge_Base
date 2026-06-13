package com.winning.ihs.agentrt.base.action;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import com.winning.ihs.agentrt.core.config.AgentRTProp;
import com.winning.ihs.agentrt.core.config.RestAuthConfig;
import com.winning.ihs.agentrt.core.config.RestConfig;
import com.winning.ihs.agentrt.core.shedule.BundlePullScheduler;
import com.winning.ihs.agentrt.core.bundle.BundleRuntime;
import com.winning.ihs.agentrt.core.avatar.AvatarService;
import com.winning.ihs.agentrt.core.dgspace.DgSpaceRepoType;
import com.winning.ihs.agentrt.core.dgspace.DgSpaceSyncService;
import com.winning.ihs.agentrt.rest.loader.RestAuthProvider;
import com.winning.ihs.agentrt.rest.loader.SessionRestAuthService;
import com.winning.ihs.agentrt.base.model.Result;
import com.winning.ihs.agentrt.base.service.ProviderService;
import org.springframework.web.bind.annotation.*;

import java.util.*;

/**
 * 配置路由 — 对齐 TS config segment: global.config。
 *
 * 提供运行时配置查询与更新、Provider 详情列表等端点。
 */
@RestController
@RequestMapping("/config")
public class ConfigController {
    /** 服务端统一日志记录器 */
    private static final Logger log = LoggerFactory.getLogger(ConfigController.class);


    /**
     * GET /config — 获取当前运行时核心配置
     * 返回默认 Agent/模型、启用 Provider 列表、内存压缩开关、部署模式及 UI 时间线配置。
     */
    @GetMapping
    public Result<Map<String, Object>> getConfig() {
        AgentRTProp props = AgentRTProp.INSTANCE;
        return Result.success(Map.of(
                "defaultAgent", props.getDefaultAgent(),
                "defaultModel", props.getModel() != null ? props.getModel() : "",
                "smallModel", props.getSmallModel() != null ? props.getSmallModel() : "",
                "enabledProviders", props.getEnabledProviders(),
                "memoryEnabled", props.getMemory().isEnabled(),
                "compactionAuto", props.getCompaction().isAuto(),
                "storeMode", props.getStore().getModeName(),
                "ui", Map.of(
                        "timeline", Map.of(
                                "expandShellTools", props.getUi().getTimeline().isExpandShellTools(),
                                "expandEditTools", props.getUi().getTimeline().isExpandEditTools(),
                                "showReasoningSummary", props.getUi().getTimeline().isShowReasoningSummary(),
                                "reasoningDisplay", props.getUi().getTimeline().getReasoningDisplay()
                        )
                )
        ));
    }

    /**
     * PATCH /config — 安全更新运行时配置
     * 仅支持 defaultAgent 和 defaultModel 的即时更新，其余配置需重启生效。
     */
    @PatchMapping
    public Result<Void> updateConfig(@RequestBody Map<String, Object> config) {
        log.info("Config update request: {}", config.keySet());
        // 仅允许安全的运行时配置即时更新
        if (config.containsKey("defaultAgent")) {
            AgentRTProp.INSTANCE.setDefaultAgent((String) config.get("defaultAgent"));
        }
        if (config.containsKey("defaultModel")) {
            AgentRTProp.INSTANCE.setModel((String) config.get("defaultModel"));
        }
        // 大部分配置变更需要重启应用才能生效（如数据源、Provider 密钥等）
        return Result.success();
    }

    /**
     * GET /config/providers — 列出 provider 详情，对齐 TS config.providers。
     * 返回每个 provider 的 id, name, models(含 thinking), connected 状态及默认模型。
     */
    @GetMapping("/providers")
    public Result<Map<String, Object>> listProviders() {
        var providers = ProviderService.INSTANCE.listProviders();

        // 构建 providers 数组：每个 provider 含 id, name, models(含 thinking), connected 状态
        List<Map<String, Object>> providerList = providers.stream()
                .map(p -> {
                    Map<String, Object> info = new LinkedHashMap<>();
                    info.put("id", p.id);
                    info.put("name", p.name);
                    info.put("connected", p.connected);

                    // 将 List<ModelInfo> 转为 Map<key, {id, name}> 格式
                    Map<String, Object> modelsMap = new LinkedHashMap<>();
                    for (var m : p.models) {
                        Map<String, Object> modelObj = new LinkedHashMap<>();
                        modelObj.put("id", m.id);
                        if (m.name != null) modelObj.put("name", m.name);
                        modelsMap.put(m.key, modelObj);
                    }
                    info.put("models", modelsMap);
                    return info;
                })
                .toList();

        // 构建默认模型映射
        Map<String, String> defaultModels = new LinkedHashMap<>();
        String defaultModel = AgentRTProp.INSTANCE.getModel();
        if (defaultModel != null && !defaultModel.isEmpty()) {
            defaultModels.put("default", defaultModel);
        }

        return Result.success(Map.of(
                "providers", providerList,
                "default", defaultModels
        ));
    }

    /**
     * POST /config/reload — 失效数字空间 Bundle 缓存并重扫 Agent。
     */
    @PostMapping("/reload")
    public Result<Map<String, String>> reloadConfig() {
        log.info("Config reload requested");
        try {
            BundlePullScheduler.reloadBundles();
        } catch (Exception e) {
            log.warn("Config reload partial failure: {}", e.getMessage());
        }
        return Result.success(Map.of("status", "reloaded"));
    }

    /**
     * POST /config/dgspace/sync — 同步数字空间 Git 仓库。
     */
    @PostMapping("/dgspace/sync")
    public Result<Map<String, String>> syncDgSpace(
            @RequestParam(defaultValue = "agents") String type,
            @RequestParam(required = false) String userId) {
        AgentRTProp props = AgentRTProp.INSTANCE;
        if (!props.getDgSpace().isConfigured()) {
            return Result.error(400, "dgspace not configured");
        }
        if (!DgSpaceSyncService.isGitSyncEnabled(props)) {
            return Result.error(400, "dgspace.sync.git_enabled is false");
        }
        DgSpaceRepoType repoType;
        try {
            repoType = DgSpaceRepoType.valueOf(type.toUpperCase());
        } catch (IllegalArgumentException e) {
            return Result.error(400, "type must be system, agents, or doppel");
        }
        if (repoType == DgSpaceRepoType.DOPPEL && (userId == null || userId.isBlank())) {
            return Result.error(400, "userId is required for type=doppel");
        }
        try {
            boolean changed = DgSpaceSyncService.pullRepo(props, repoType, userId);
            if (repoType == DgSpaceRepoType.AGENTS && changed) {
                BundlePullScheduler.reloadBundles();
            } else if (repoType == DgSpaceRepoType.SYSTEM && changed) {
                if (BundleRuntime.INSTANCE != null) {
                    BundleRuntime.INSTANCE.invalidateCache();
                }
            } else if (repoType == DgSpaceRepoType.DOPPEL && changed) {
                AvatarService.invalidateUser(userId);
            }
            Map<String, String> result = new LinkedHashMap<>();
            result.put("status", "synced");
            result.put("type", type);
            if (userId != null && !userId.isBlank()) {
                result.put("userId", userId);
            }
            return Result.success(result);
        } catch (Exception e) {
            log.error("Digital space sync failed for type={} userId={}: {}", type, userId, e.getMessage());
            return Result.error(500, "Digital space sync failed: " + e.getMessage());
        }
    }

    /**
     * POST /config/rest_auth — 前端注入 REST 认证上下文（明文凭据），代理内 AES 加密后触发 confusion_login。
     */
    @PostMapping("/rest_auth")
    public Result<Map<String, String>> injectRestAuth(@RequestBody Map<String, Object> body) {
        log.info("REST auth context injection: {}", body.keySet());

        Object sessionIdObj = body.get("sessionId");
        String sessionId = sessionIdObj != null ? String.valueOf(sessionIdObj).trim() : "";
        if (!sessionId.isBlank() && SessionRestAuthService.INSTANCE != null) {
            try {
                Map<String, String> result = SessionRestAuthService.INSTANCE.login(sessionId, body);
                return Result.success(result);
            } catch (IllegalArgumentException e) {
                return Result.error(400, e.getMessage());
            } catch (Exception e) {
                log.warn("Session REST auth login failed sessionId={}: {}", sessionId, e.getMessage());
                return Result.error(500, "登录失败: " + e.getMessage());
            }
        }

        RestAuthConfig auth = AgentRTProp.INSTANCE.getRest().getAuth();

        if (body.containsKey("loginUrl")) auth.setLoginUrl((String) body.get("loginUrl"));
        if (body.containsKey("username")) auth.setUsername((String) body.get("username"));
        if (body.containsKey("password")) auth.setPassword((String) body.get("password"));
        if (body.containsKey("currentOrgId")) auth.setCurrentOrgId((String) body.get("currentOrgId"));
        if (body.containsKey("orgName")) auth.setOrgName((String) body.get("orgName"));
        if (body.containsKey("hospitalSoid")) auth.setHospitalSoid((String) body.get("hospitalSoid"));
        if (body.containsKey("hospitalAreaId")) auth.setHospitalAreaId((String) body.get("hospitalAreaId"));
        if (body.containsKey("plaintextCredentials") && body.get("plaintextCredentials") instanceof Boolean b) {
            auth.setPlaintextCredentials(b);
        } else {
            auth.setPlaintextCredentials(true);
        }
        if (body.containsKey("loginTimeoutMs")) {
            Object timeout = body.get("loginTimeoutMs");
            if (timeout instanceof Number) {
                auth.setLoginTimeoutMs(((Number) timeout).intValue());
            }
        }

        auth.setEnabled(true);
        auth.setAutoLogin(true);
        auth.setToken("");

        try {
            RestAuthProvider.INSTANCE.refresh(true);
        } catch (Exception e) {
            log.warn("REST auth login after injection failed: {}", e.getMessage());
            return Result.error(500, "登录失败: " + e.getMessage());
        }

        if (!RestAuthProvider.INSTANCE.hasBearerToken()) {
            String reason = RestAuthProvider.INSTANCE.getLastFailureReason();
            return Result.error(401, reason != null ? reason : "登录未返回有效 Token");
        }

        Map<String, String> result = new LinkedHashMap<>();
        result.put("status", "logged_in");
        String userCode = RestAuthProvider.INSTANCE.getLastUserCode();
        if (userCode != null && !userCode.isBlank()) result.put("userCode", userCode);
        java.time.Instant expireTime = RestAuthProvider.INSTANCE.getExpireTime();
        if (expireTime != null) result.put("expireTime", expireTime.toString());
        return Result.success(result);
    }

    /**
     * POST /config/avatar-sync — 同步指定用户的数字分身仓库。
     */
    @PostMapping("/avatar-sync")
    public Result<Map<String, String>> syncAvatar(@RequestParam String userId) {
        if (userId == null || userId.isBlank()) {
            return Result.error(400, "userId is required");
        }
        if (!AvatarService.isEnabled()) {
            return Result.error(400, "Avatar config not enabled");
        }
        try {
            AvatarService.syncUser(userId);
            return Result.success(Map.of("status", "synced", "userId", userId));
        } catch (Exception e) {
            log.error("Avatar sync failed for {}: {}", userId, e.getMessage());
            return Result.error(500, "Avatar sync failed: " + e.getMessage());
        }
    }
}