package com.winning.ihs.agentrt.core.shedule;

import com.winning.ihs.agentrt.chat.resolve.BuiltinJobRegistry;
import com.winning.ihs.agentrt.rest.loader.RestAuthProvider;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

import jakarta.annotation.PostConstruct;
import jakarta.annotation.PreDestroy;
import org.springframework.context.annotation.DependsOn;
import java.time.Instant;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.ScheduledFuture;
import java.util.concurrent.TimeUnit;

/**
 * REST 认证 Token 定时刷新调度器。
 *
 * 在 Token 过期前主动重新登录获取新 Token，避免 API 调用时因 Token 过期
 * 额外等待一次 login 往返。登录失败后 30s 自动重试。
 */
@Component
@DependsOn("restAuthProvider")
public class TokenRefreshScheduler {

    private static final Logger log = LoggerFactory.getLogger(TokenRefreshScheduler.class);

    public static volatile TokenRefreshScheduler INSTANCE;

    private final ScheduledExecutorService scheduler =
            Executors.newSingleThreadScheduledExecutor(r -> {
                Thread t = new Thread(r, "token-refresh");
                t.setDaemon(true);
                return t;
            });
    private ScheduledFuture<?> scheduledRefresh;

    public TokenRefreshScheduler() {
        INSTANCE = this;
    }

    @PostConstruct
    void start() {
        boolean enabled = RestAuthProvider.INSTANCE != null && RestAuthProvider.INSTANCE.isEnabled();
        if (BuiltinJobRegistry.INSTANCE != null) {
            BuiltinJobRegistry.INSTANCE.registerInternal(
                    "internal.token-refresh", "event_driven", "on_login_success", enabled);
        }
        RestAuthProvider.INSTANCE.refresh(false);
    }

    /** 登录成功后调用，安排在 expireTime 到达时刷新 */
    public void onLoginSuccess(Instant expireTime) {
        cancel();
        if (expireTime == null) {
            return;
        }
        long delayMs = Instant.now().until(expireTime, java.time.temporal.ChronoUnit.MILLIS);
        if (delayMs < 1) {
            delayMs = 1;
        }
        scheduledRefresh = scheduler.schedule(this::doRefresh, delayMs, TimeUnit.MILLISECONDS);
        log.debug("Token refresh scheduled in {}s", delayMs / 1000);
    }

    /** 登录失败后调用，30s 后重试 */
    public void onLoginFailure() {
        cancel();
        scheduledRefresh = scheduler.schedule(this::doRefresh, 30, TimeUnit.SECONDS);
    }

    /** 认证禁用或使用静态 Token 时取消定时任务 */
    public void cancel() {
        if (scheduledRefresh != null && !scheduledRefresh.isDone()) {
            scheduledRefresh.cancel(false);
        }
    }

    @PreDestroy
    void destroy() {
        scheduler.shutdownNow();
    }

    private void doRefresh() {
        try {
            RestAuthProvider.INSTANCE.refresh(true);
        } catch (Exception e) {
            log.warn("Token refresh error: {}", e.getMessage());
            onLoginFailure();
        }
    }
}