package com.winning.ihs.agentrt.chat.group;

import com.winning.ihs.agentrt.base.server.RequestCtx;
import com.winning.ihs.agentrt.chat.service.ChatService;
import com.winning.ihs.agentrt.core.project.InstanceContext;
import com.winning.ihs.agentrt.core.provider.ChatModelFactory;
import com.winning.ihs.agentrt.sess.state.SessionStateTracker;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * 群组会商异步 prompt — 在主会话以合成 user 消息叫起下一席，不阻塞主持器线程。
 */
public final class GroupPromptDispatcher {

    private static final Logger log = LoggerFactory.getLogger(GroupPromptDispatcher.class);
    private static final ExecutorService EXECUTOR = Executors.newCachedThreadPool(r -> {
        Thread t = new Thread(r, "group-prompt");
        t.setDaemon(true);
        return t;
    });

    private GroupPromptDispatcher() {}

    public static void promptSyntheticUserAsync(
            String sessionId, String content, String agent, String modelId) {
        if (sessionId == null || sessionId.isBlank()) return;
        String userId = RequestCtx.currentUserId();
        String providerId = RequestCtx.currentProviderId();
        String workspaceDir = RequestCtx.sessionDirectory();
        String resolvedModel = modelId != null && !modelId.isBlank()
                ? modelId
                : ChatModelFactory.INSTANCE.getDefaultModelId();
        EXECUTOR.submit(() -> runPrompt(sessionId, content, agent, resolvedModel, userId, providerId, workspaceDir));
    }

    private static void runPrompt(
            String sessionId,
            String content,
            String agent,
            String modelId,
            String userId,
            String providerId,
            String workspaceDir) {
        RequestCtx.setCurrent(sessionId, userId, providerId);
        try {
            InstanceContext.run(workspaceDir, () -> {
                try {
                    ChatService.INSTANCE.promptSyntheticUser(sessionId, content, agent, modelId, null);
                } catch (Exception e) {
                    log.error("Group prompt async failed session={} agent={}: {}",
                            sessionId, agent, e.getMessage(), e);
                    if (SessionStateTracker.INSTANCE != null) {
                        SessionStateTracker.INSTANCE.finish(sessionId);
                    }
                }
            });
        } finally {
            RequestCtx.clear();
        }
    }
}
