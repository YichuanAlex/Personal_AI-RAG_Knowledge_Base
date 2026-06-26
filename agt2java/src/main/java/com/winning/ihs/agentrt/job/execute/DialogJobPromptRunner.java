package com.winning.ihs.agentrt.job.execute;

import com.winning.ihs.agentrt.base.api.AgentRTApiImpl;
import com.winning.ihs.agentrt.base.api.ChatStateCallback;
import com.winning.ihs.agentrt.base.model.MessagePart;
import com.winning.ihs.agentrt.asset.agent.AgentService;
import com.winning.ihs.agentrt.base.service.MessageService;
import com.winning.ihs.agentrt.chat.loop.AbortReason;
import com.winning.ihs.agentrt.chat.service.ChatService;
import com.winning.ihs.agentrt.msg.core.ChatMessage;
import com.winning.ihs.agentrt.msg.core.ChatMsgType;
import com.winning.ihs.agentrt.tools.job.AutomationExecutionSupport;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;

/**
 * dialog 任务 prompt 执行 — 委托 {@link AgentRTApi}，同步等待完成/超时。
 */
@Component
public class DialogJobPromptRunner {

    private static final Logger log = LoggerFactory.getLogger(DialogJobPromptRunner.class);
    private static final int SUMMARY_MAX_LEN = 4000;

    public JobResult run(ExecutionContext ctx, String agent, String prompt) {
        if (agent == null || agent.isBlank()) {
            return JobResult.fail("Missing agent");
        }
        if (AgentService.INSTANCE.getAgent(agent) == null) {
            return JobResult.fail("Unknown agent: " + agent);
        }
        if (prompt == null || prompt.isBlank()) {
            return JobResult.fail("Missing prompt");
        }
        if (ChatService.INSTANCE == null) {
            return JobResult.fail("ChatService not initialized");
        }

        String sessionId = HeadlessPromptRunner.jobSessionId(ctx.todo().getId());
        int timeoutSec = ctx.def().getTimeoutSec() > 0 ? ctx.def().getTimeoutSec() : 3600;
        Map<String, Object> metadata = AutomationExecutionSupport.buildSyntheticMetadata(ctx.def(), ctx.todo());
        String workspace = JobExecutionContextBinder.resolveWorkspaceDirectory(ctx.def(), agent);
        String extraSystemPrompt = AutomationExecutionSupport.EXTRA_SYSTEM_PROMPT;

        try {
            return JobExecutionContextBinder.runWithContext(ctx.def(), agent, sessionId, () -> {
                try {
                    if (AgentRTApiImpl.INSTANCE != null) {
                        return runViaApi(ctx, agent, prompt, sessionId, workspace, extraSystemPrompt, metadata, timeoutSec);
                    }
                    return runViaChatService(ctx, agent, prompt, sessionId, extraSystemPrompt, metadata);
                } catch (TimeoutException e) {
                    log.warn("prompt.run timeout todo={} session={} after {}s", ctx.todo().getId(), sessionId, timeoutSec);
                    ChatService.INSTANCE.requestAbort(sessionId, AbortReason.JOB_TIMEOUT);
                    return JobResult.fail("timeout after " + timeoutSec + "s");
                } catch (Exception e) {
                    throw new RuntimeException(e);
                }
            });
        } catch (RuntimeException e) {
            Throwable cause = e.getCause() != null ? e.getCause() : e;
            log.error("prompt.run failed todo={}: {}", ctx.todo().getId(), cause.getMessage(), cause);
            return JobResult.fail(cause.getMessage() != null ? cause.getMessage() : "prompt.run failed");
        }
    }

    private JobResult runViaApi(ExecutionContext ctx, String agent, String prompt, String sessionId,
                                String workspace, String extraSystemPrompt, Map<String, Object> metadata,
                                int timeoutSec) throws Exception {
        CompletableFuture<JobResult> done = new CompletableFuture<>();
        ChatStateCallback callback = new ChatStateCallback() {
            @Override
            public void onBusy(String sid) {
            }

            @Override
            public void onIdle(String sid) {
                done.complete(buildSuccess(ctx, sessionId));
            }

            @Override
            public void onError(String sid, String error) {
                done.complete(JobResult.fail(error != null ? error : "prompt.run failed"));
            }
        };
        AgentRTApiImpl.INSTANCE.promptAsyncSynthetic(
                sessionId, prompt, agent, null, extraSystemPrompt, workspace,
                "usr_system", null, metadata, callback);
        return done.get(timeoutSec, TimeUnit.SECONDS);
    }

    private JobResult runViaChatService(ExecutionContext ctx, String agent, String prompt, String sessionId,
                                        String extraSystemPrompt, Map<String, Object> metadata) {
        ChatMessage result = ChatService.INSTANCE.promptSyntheticUser(
                sessionId, prompt, agent, null, extraSystemPrompt, metadata);
        return buildSuccess(ctx, sessionId, result);
    }

    private JobResult buildSuccess(ExecutionContext ctx, String sessionId) {
        return buildSuccess(ctx, sessionId, null);
    }

    private JobResult buildSuccess(ExecutionContext ctx, String sessionId, ChatMessage result) {
        String summary = extractSummary(sessionId, result);
        log.info("prompt.run todo={} session={} completed, summaryLen={}",
                ctx.todo().getId(), sessionId, summary.length());
        return JobResult.success(summary.isBlank()
                ? "prompt.run completed session=" + sessionId : summary);
    }

    static String extractSummary(String sessionId, ChatMessage result) {
        String fromResult = textFromMessage(result);
        if (!fromResult.isBlank()) {
            return truncate(fromResult);
        }
        var msgs = MessageService.INSTANCE.getMessages(sessionId);
        for (int i = msgs.size() - 1; i >= 0; i--) {
            ChatMessage msg = msgs.get(i);
            if (msg.getInfo() != null && msg.getInfo().getMessageType() == ChatMsgType.ASSISTANT) {
                String text = textFromMessage(msg);
                if (!text.isBlank()) {
                    return truncate(text);
                }
            }
        }
        return "";
    }

    private static String textFromMessage(ChatMessage msg) {
        if (msg == null || msg.getParts() == null) {
            return "";
        }
        StringBuilder sb = new StringBuilder();
        for (MessagePart part : msg.getParts()) {
            if (part != null && part.getText() != null && !part.getText().isBlank()) {
                sb.append(part.getText());
            }
        }
        return sb.toString().trim();
    }

    private static String truncate(String text) {
        if (text == null) {
            return "";
        }
        return text.length() <= SUMMARY_MAX_LEN ? text : text.substring(0, SUMMARY_MAX_LEN) + "...";
    }
}
