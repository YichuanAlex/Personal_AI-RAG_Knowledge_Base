package com.winning.ihs.agentrt.base.action;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.Map;

import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import com.winning.ihs.agentrt.base.model.Result;
import com.winning.ihs.agentrt.base.utils.GlobalBus;
import com.winning.ihs.agentrt.core.project.Instance;
import com.winning.ihs.agentrt.core.provider.ProviderAuthManager;

/**
 * Auth + Instance HTTP 路由 — 从 RootController 拆分。
 *
 * 挂载在 /agentrt，提供鉴权设置/移除及实例销毁操作。
 */
@RestController
@RequestMapping("/")
public class AuthController {
    /** 服务端统一日志记录器 */
    private static final Logger log = LoggerFactory.getLogger(AuthController.class);

    /**
     * PUT /auth/{providerID} — 设置鉴权凭据
     * 对齐 TS: Auth.set(providerID, info) → true
     */
    @PutMapping("/auth/{providerID}")
    public Result<Boolean> setAuth(@PathVariable String providerID,
                                   @RequestBody Map<String, String> credentials) {
        // 提取 apiKey 凭据并构建 AuthState
        String apiKey = credentials.get("apiKey");
        if (apiKey != null && !apiKey.isEmpty()) {
            ProviderAuthManager.AuthState state = new ProviderAuthManager.AuthState();
            state.setAccessToken(apiKey);
            state.setAuthMethod("apikey");
            state.setLastUpdated(java.time.Instant.now());
            ProviderAuthManager.INSTANCE.getAuthStates().put(providerID, state);
            log.info("Auth set for provider: {}", providerID);
        }
        return Result.success(true);
    }

    /**
     * DELETE /auth/{providerID} — 移除鉴权凭据
     * 对齐 TS: Auth.remove(providerID) → true
     */
    @DeleteMapping("/auth/{providerID}")
    public Result<Boolean> removeAuth(@PathVariable String providerID) {
        ProviderAuthManager.INSTANCE.clearAuth(providerID);
        log.info("Auth removed for provider: {}", providerID);
        return Result.success(true);
    }

    /**
     * POST /instance/dispose — 清理并释放当前实例资源
     * 对齐 TS: Instance.dispose() → true
     */
    @PostMapping("/instance/dispose")
    public Result<Boolean> disposeInstance() {
        // 清除鉴权凭据并重置实例
        log.info("Disposing instance");
        Instance.get().reset();
        // 广播实例销毁事件通知前端
        GlobalBus.INSTANCE.broadcast("instance.disposed", Map.of("type", "instance.disposed"));
        return Result.success(true);
    }
}