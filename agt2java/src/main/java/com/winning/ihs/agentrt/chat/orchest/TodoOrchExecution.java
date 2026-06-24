package com.winning.ihs.agentrt.chat.orchest;

import com.winning.ihs.agentrt.base.model.Session;
import com.winning.ihs.agentrt.base.server.RequestCtx;
import com.winning.ihs.agentrt.base.service.SessionService;
import com.winning.ihs.agentrt.chat.service.ChatService;
import com.winning.ihs.agentrt.core.config.AgentRTProp;
import com.winning.ihs.agentrt.core.gurad.TodoTurnGuard;
import com.winning.ihs.agentrt.core.project.Instance;
import com.winning.ihs.agentrt.core.project.InstanceContext;
import com.winning.ihs.agentrt.sess.content.SessionTodo;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/** 单条待办 LLM 执行与 prompt 构造 */
final class TodoOrchExecution {

    private static final Logger log = LoggerFactory.getLogger(TodoOrchExecution.class);

    private TodoOrchExecution() { }

    static String buildExecutionPrompt(SessionTodo.Info todo, int step, int total,
                                         String content, String enrichedContent) {
        if (AgentRTProp.INSTANCE.isZh()) {
            return "你现在只执行第 " + step + "/" + total + " 条待办。\n" +
                    "当前待办：" + content + "\n\n" +
                    "严格约束：\n" +
                    "1) 只能执行当前待办，不得开始或承诺下一条待办。\n" +
                    "2) 完成本待办后给出简要结果总结，然后结束本轮（不要再调用工具）。\n\n" +
                    enrichedContent;
        }
        return "You are now executing todo step " + step + "/" + total + ".\n" +
                "Current todo: " + content + "\n\n" +
                "Strict constraints:\n" +
                "1) Only execute the current todo. Do not start or promise to start the next one.\n" +
                "2) After completing this todo, give a brief summary and end this turn (no more tool calls).\n\n" +
                enrichedContent;
    }

    static void submit(TodoOrchContext ctx, TodoOrchHost host,
                       String executionPrompt, String agent) {
        TodoOrchPools.executionExecutor.submit(() -> runWithContext(ctx, () -> {
            try {
                ChatService.INSTANCE.promptSyntheticUser(ctx.sessionId, executionPrompt, agent, null, null);
            } catch (Throwable e) {
                log.error("Orchestrator execution failed for session {} at runIndex {}: {}",
                        ctx.sessionId, ctx.runIndex, e.getMessage(), e);
                ctx.reason = "execute_failed: " + e.getMessage();
                host.finishOrchestrator(false, ctx.reason);
            }
        }));
    }

    private static void runWithContext(TodoOrchContext ctx, Runnable action) {
        String userId = null;
        String workspaceDir = Instance.directory();
        if (SessionService.INSTANCE != null) {
            Session session = SessionService.INSTANCE.getById(ctx.sessionId);
            if (session != null) {
                userId = session.getUserId();
                if (session.getDirectory() != null && !session.getDirectory().isBlank()) {
                    workspaceDir = session.getDirectory().trim();
                }
            }
        }
        final String resolvedWorkspaceDir = workspaceDir;
        RequestCtx.setCurrent(ctx.sessionId, userId, null);
        try {
            InstanceContext.run(resolvedWorkspaceDir, action);
        } finally {
            RequestCtx.clear();
        }
    }
}
