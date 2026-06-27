package com.winning.ihs.agentic.sync;

import com.winning.ihs.agentic.config.GitDspaceSyncProperties;
import com.winning.ihs.agentic.sync.dto.GitDspaceRegisterUserRequest;
import com.winning.ihs.agentic.sync.dto.GitDspaceRegisterUserView;
import com.winning.ihs.agentic.common.response.ApiResponse;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.event.EventListener;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/** 启动后异步同步 platform 仓；user 仓由前端注册 userCode 后触发。 */
@RestController
@RequestMapping("/api/git-dspace")
@RequiredArgsConstructor
public class GitDspaceSyncController {

    private static final Logger log = LoggerFactory.getLogger(GitDspaceSyncController.class);

    private final GitDspaceSyncProperties props;
    private final GitDspaceSyncService syncService;
    private final GitDspaceUserRegistry userRegistry;
    private final ExecutorService executor = Executors.newSingleThreadExecutor(r -> {
        Thread t = new Thread(r, "git-dspace-sync");
        t.setDaemon(true);
        return t;
    });

    /**
     * 前端登录/初始化时注册 userCode。
     * 首次注册会异步 clone/pull 对应 doppel 仓；重复注册依赖定时 pull。
     */
    @PostMapping("/register-user")
    public ApiResponse<GitDspaceRegisterUserView> registerUser(
            @Valid @RequestBody GitDspaceRegisterUserRequest req) {
        String userCode = req.getUserCode().trim();
        boolean firstRegister = userRegistry.register(userCode);
        boolean syncTriggered = false;
        if (firstRegister && props.isEnabled()) {
            syncTriggered = true;
            executor.submit(() -> syncService.syncUserRepo(userCode));
        }
        return ApiResponse.ok(new GitDspaceRegisterUserView(userCode, firstRegister, syncTriggered));
    }

    @EventListener(ApplicationReadyEvent.class)
    public void onReady() {
        if (!props.isEnabled()) {
            log.info("Git dspace sync disabled");
            return;
        }
        executor.submit(() -> {
            log.info("Git dspace platform sync on startup (workspace={})", syncService.workspaceRoot());
            syncService.syncPlatformRepos();
        });
    }

    @Scheduled(fixedDelayString = "${git.dspace.sync-interval-ms:300000}")
    public void scheduledSync() {
        if (!props.isEnabled()) {
            return;
        }
        executor.submit(() -> {
            syncService.syncPlatformRepos();
            for (String userCode : userRegistry.registeredUserCodes()) {
                syncService.syncUserRepo(userCode);
            }
        });
    }
}
