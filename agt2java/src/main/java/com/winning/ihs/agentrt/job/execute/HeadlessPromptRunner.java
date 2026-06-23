package com.winning.ihs.agentrt.job.execute;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.winning.ihs.agentrt.base.mapper.MapperHolder;
import com.winning.ihs.agentrt.base.model.JobDef;
import com.winning.ihs.agentrt.base.model.MessagePart;
import com.winning.ihs.agentrt.msg.core.ChatMsgType;
import com.winning.ihs.agentrt.base.model.Session;
import com.winning.ihs.agentrt.asset.agent.AgentService;
import com.winning.ihs.agentrt.base.service.MessageService;
import com.winning.ihs.agentrt.base.store.SessionRowMapper;
import com.winning.ihs.agentrt.chat.loop.AbortReason;
import com.winning.ihs.agentrt.chat.service.ChatService;
import com.winning.ihs.agentrt.asset.agent.AgentInfo;
import com.winning.ihs.agentrt.core.project.Storage;
import com.winning.ihs.agentrt.msg.core.ChatMessage;
import com.winning.ihs.agentrt.sess.state.SessionStatus;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.*;

/**
 * prompt.run 无 UI 执行：系统 session（{@code ses_job_*}）+ {@link ChatService#promptSyntheticUser} MainLoop。
 */
@Component
public class HeadlessPromptRunner {

    private static final Logger log = LoggerFactory.getLogger(HeadlessPromptRunner.class);
    private static final ObjectMapper JSON = new ObjectMapper();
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

        String sessionId = jobSessionId(ctx.todo().getId());
        int timeoutSec = ctx.def().getTimeoutSec() > 0 ? ctx.def().getTimeoutSec() : 3600;
        ExecutorService runner = Executors.newSingleThreadExecutor(r -> {
            Thread t = new Thread(r, "headless-prompt-" + ctx.todo().getId());
            t.setDaemon(true);
            return t;
        });
        try {
            Future<JobResult> future = runner.submit(() ->
                    JobExecutionContextBinder.runWithContext(ctx.def(), agent, sessionId,
                            () -> executeMainLoop(ctx, agent, prompt, sessionId)));
            return future.get(timeoutSec, TimeUnit.SECONDS);
        } catch (TimeoutException e) {
            log.warn("prompt.run timeout todo={} session={} after {}s", ctx.todo().getId(), sessionId, timeoutSec);
            ChatService.INSTANCE.requestAbort(sessionId, AbortReason.JOB_TIMEOUT);
            return JobResult.fail("timeout after " + timeoutSec + "s");
        } catch (ExecutionException e) {
            Throwable cause = e.getCause() != null ? e.getCause() : e;
            log.error("prompt.run failed todo={}: {}", ctx.todo().getId(), cause.getMessage(), cause);
            return JobResult.fail(cause.getMessage() != null ? cause.getMessage() : "prompt.run failed");
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            ChatService.INSTANCE.requestAbort(sessionId, AbortReason.HEADLESS_INTERRUPTED);
            return JobResult.fail("interrupted");
        } finally {
            runner.shutdownNow();
        }
    }

    private JobResult executeMainLoop(ExecutionContext ctx, String agent, String prompt, String sessionId) {
        if (!ensureJobSession(sessionId, ctx.todo().getId(), agent, ctx.def())) {
            return JobResult.fail("Failed to create job session");
        }
        log.info("prompt.run todo={} session={} agent={} starting headless MainLoop", ctx.todo().getId(), sessionId, agent);
        try {
            ChatMessage result = ChatService.INSTANCE.promptSyntheticUser(sessionId, prompt, agent, null, null);
            String summary = extractSummary(sessionId, result);
            log.info("prompt.run todo={} session={} completed, summaryLen={}", ctx.todo().getId(), sessionId, summary.length());
            return JobResult.success(summary.isBlank() ? "prompt.run completed session=" + sessionId : summary);
        } catch (Exception e) {
            log.error("prompt.run MainLoop error todo={}: {}", ctx.todo().getId(), e.getMessage(), e);
            return JobResult.fail(e.getMessage() != null ? e.getMessage() : "MainLoop failed");
        }
    }

    public static Map<String, Object> parseParams(JobDef def) {
        if (def == null || def.getParamsJson() == null || def.getParamsJson().isBlank()) {
            return Map.of();
        }
        try {
            return JSON.readValue(def.getParamsJson(), new TypeReference<>() {});
        } catch (Exception e) {
            return Map.of();
        }
    }

    public static String jobSessionId(String todoId) {
        String base = todoId != null ? todoId.replace("job_", "") : UUID.randomUUID().toString().replace("-", "");
        if (base.length() > 22) {
            base = base.substring(0, 22);
        }
        return "ses_job_" + base;
    }

    private boolean ensureJobSession(String sessionId, String todoId, String agent, JobDef def) {
        if (Storage.isDisk()) {
            return true;
        }
        if (MapperHolder.INSTANCE == null || MapperHolder.INSTANCE.sessionMapper == null) {
            return false;
        }
        if (MapperHolder.INSTANCE.sessionMapper.getById(sessionId) != null) {
            return true;
        }
        long now = System.currentTimeMillis();
        String directory = JobExecutionContextBinder.resolveWorkspaceDirectory(def, agent);
        Session session = new Session();
        session.setId(sessionId);
        session.setUserId("usr_system");
        session.setProjectId("job");
        session.setDirectory(directory);
        session.setTitle("job:" + todoId);
        session.setStatus(SessionStatus.IDLE.getCode()); // 新建会话初始为空闲
        session.setCreatedAt(now);
        session.setUpdatedAt(now);
        session.setData("{\"jobExecutionId\":\"" + todoId + "\",\"agent\":\"" + agent + "\"}");
        session.setData(SessionRowMapper.sessionToDataJson(session));
        try {
            MapperHolder.INSTANCE.sessionMapper.insert(session);
            return true;
        } catch (Exception e) {
            log.warn("Job session insert failed {}: {}", sessionId, e.getMessage());
            return false;
        }
    }

    private static String extractSummary(String sessionId, ChatMessage result) {
        String fromResult = textFromMessage(result);
        if (!fromResult.isBlank()) {
            return truncate(fromResult);
        }
        List<ChatMessage> msgs = MessageService.INSTANCE.getMessages(sessionId);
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
