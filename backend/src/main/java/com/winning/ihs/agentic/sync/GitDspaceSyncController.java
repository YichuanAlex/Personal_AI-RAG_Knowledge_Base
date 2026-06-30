package com.winning.ihs.agentic.sync;

import com.winning.ihs.agentic.config.GitDspaceSyncProperties;
import com.winning.ihs.agentic.sync.dto.*;
import com.winning.ihs.agentic.common.response.ApiResponse;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.event.EventListener;
import org.springframework.scheduling.annotation.Scheduled;
import com.winning.ihs.agentrt.asset.space.DgspaceService;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/** 启动后异步同步 platform 仓；user 仓由前端注册 userCode 后触发；单 agent/avatar 同步由前端按钮触发。 */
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
            executor.submit(() -> {
                syncService.syncUserRepo(userCode);
                if (req.getUserId() != null && !req.getUserId().isBlank()) {
                    syncService.writeDoppelUserHealth(userCode, req.getUserId());
                }
            });
        }
        return ApiResponse.ok(new GitDspaceRegisterUserView(userCode, firstRegister, syncTriggered));
    }

    /** 把中心智能体同步到本地 dgspace（召唤前先 git pull 确保最新）。 */
    @PostMapping("/sync-agent")
    public ApiResponse<GitDspaceSyncAgentView> syncAgent(@RequestBody GitDspaceSyncAgentRequest req) {
        if (!props.isEnabled()) {
            return ApiResponse.fail("Git dspace sync disabled");
        }
        try {
            // 召唤前先拉取最新 platform 仓（agents + system）
            syncService.syncPlatformRepos();

            GitDspaceSyncService.SyncResult result = syncService.syncAgent(
                    req.getCode(), req.getName(), toBindings(req));
            boolean reloaded = result.synced && triggerDgspaceReload();
            return ApiResponse.ok(new GitDspaceSyncAgentView(
                    result.synced, result.localPath, result.matchedBy, result.resourcesCopied, reloaded));
        } catch (Exception e) {
            log.warn("sync-agent failed: {}", e.getMessage());
            return ApiResponse.fail("同步失败: " + e.getMessage());
        }
    }

    /** 把中心分身同步到本地 dgspace（召唤前先 git pull 确保最新）。 */
    @PostMapping("/sync-avatar")
    public ApiResponse<GitDspaceSyncAgentView> syncAvatar(@RequestBody GitDspaceSyncAgentRequest req) {
        if (!props.isEnabled()) {
            return ApiResponse.fail("Git dspace sync disabled");
        }
        if (req.getUserCode() == null || req.getUserCode().isBlank()) {
            return ApiResponse.fail("userCode 必填");
        }
        try {
            // 召唤分身前先拉取最新 platform 仓 + 用户 doppel 仓
            syncService.syncPlatformRepos();
            syncService.syncUserRepo(req.getUserCode());

            GitDspaceSyncService.SyncResult result = syncService.syncAvatar(
                    req.getCode(), req.getName(), req.getUserCode(), toBindings(req));
            if (result.synced && req.getUserId() != null && !req.getUserId().isBlank()) {
                syncService.writeDoppelUserHealth(req.getUserCode(), req.getUserId());
            }
            boolean reloaded = result.synced && triggerDgspaceReload();
            return ApiResponse.ok(new GitDspaceSyncAgentView(
                    result.synced, result.localPath, result.matchedBy, result.resourcesCopied, reloaded));
        } catch (Exception e) {
            log.warn("sync-avatar failed: {}", e.getMessage());
            return ApiResponse.fail("同步失败: " + e.getMessage());
        }
    }

    /** 单独 git pull 接口，供前端进度条分步调用。 */
    @PostMapping("/pull")
    public ApiResponse<GitDspacePullView> pull(@RequestBody GitDspacePullRequest req) {
        if (!props.isEnabled()) {
            return ApiResponse.fail("Git dspace sync disabled");
        }
        try {
            String scope = req.getScope(); // "platform" | "user" | "all"
            if ("platform".equals(scope) || "all".equals(scope)) {
                syncService.syncPlatformRepos();
            }
            if ("user".equals(scope) || "all".equals(scope)) {
                String userCode = req.getUserCode();
                if (userCode != null && !userCode.isBlank()) {
                    syncService.syncUserRepo(userCode);
                }
            }
            return ApiResponse.ok(new GitDspacePullView(true, scope));
        } catch (Exception e) {
            log.warn("pull failed: {}", e.getMessage());
            return ApiResponse.fail("拉取失败: " + e.getMessage());
        }
    }

    private GitDspaceSyncService.Bindings toBindings(GitDspaceSyncAgentRequest req) {
        return GitDspaceSyncService.Bindings.of(
                toRefs(req.getSkills()),
                toRefs(req.getTools()),
                toRefs(req.getMcp()),
                toRefs(req.getA2ui()));
    }

    private List<GitDspaceSyncService.ItemRef> toRefs(List<GitDspaceSyncAgentRequest.ItemRef> items) {
        if (items == null) return List.of();
        List<GitDspaceSyncService.ItemRef> refs = new ArrayList<>();
        for (GitDspaceSyncAgentRequest.ItemRef item : items) {
            if (item != null && item.getCode() != null && !item.getCode().isBlank()) {
                refs.add(new GitDspaceSyncService.ItemRef(item.getCode()));
            }
        }
        return refs;
    }

    /** 调 agentrt 的 DgspaceService 热加载（同进程，直接调用）。 */
    private boolean triggerDgspaceReload() {
        try {
            DgspaceService svc = DgspaceService.current();
            if (svc == null) {
                log.warn("DgspaceService not available, skip reload");
                return false;
            }
            svc.reload();
            log.info("agentrt dgspace reload triggered");
            return true;
        } catch (Exception e) {
            log.warn("agentrt dgspace reload failed: {}", e.getMessage());
            return false;
        }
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
