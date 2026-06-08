package com.winning.ihs.agentrt.chat.loop;

import com.winning.ihs.agentrt.chat.compact.*;
import com.winning.ihs.agentrt.core.config.AgentRTProp;
import com.winning.ihs.agentrt.core.config.CompactionConfig;
import com.winning.ihs.agentrt.msg.core.ChatMessage;
import com.winning.ihs.agentrt.msg.core.ChatMsgType;
import com.winning.ihs.agentrt.base.model.MessageInfo;
import com.winning.ihs.agentrt.base.utils.GlobalBus;
import com.winning.ihs.agentrt.sess.content.SessionTodo;
import com.winning.ihs.agentrt.sess.flow.SessionCompaction;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

import java.util.*;

/**
    * 压缩桥接层 — 连接引擎主循环与 CompactionPipeline 的中间层
    * <p>
    * 提供三个核心方法：
    * - isOverflow(): 溢出检测（替代 SessionCompaction.isOverflow）
    * - runPipeline(): 执行五层压缩管道并替换消息列表
    * - postLoopPrune(): 后循环修剪
    * <p>
    * 所有方法内部先检查 usePipeline 开关：
    * false 时返回 null 或委托旧系统，确保降级兼容
 */
@Component
public class CompactBridge {

    public CompactBridge() { INSTANCE = this; }
    public static volatile CompactBridge INSTANCE;

    private static final Logger log = LoggerFactory.getLogger(CompactBridge.class);

    private final CompactPipelineFactory pipelineFactory = new CompactPipelineFactory();

    // ===== 核心方法 =====

    /**
        * 检测会话消息是否溢出（超限）
        * <p>
        * usePipeline=true 时使用 OverflowDetector（可配置阈值）；
        * usePipeline=false 时委托旧 SessionCompaction.isOverflow()
        * @param sessionId    会话 ID
        * @param msgs         消息列表
        * @param modelId      模型 ID
        * @param lastFinished 上一条已完成的助手消息（旧系统需要）
        * @return true=超限
     */
    public boolean isOverflow(String sessionId, List<ChatMessage> msgs,
                               String modelId, MessageInfo lastFinished) {
        return isOverflow(sessionId, msgs, modelId, lastFinished, EntryPoint.PRE_CHECK);
    }

    /**
        * 检测会话消息是否溢出（超限），按入口类型使用对应阈值
        * @param entryPoint PRE_CHECK / POST_CHECK（PTL_ERROR 不用于溢出预检）
     */
    public boolean isOverflow(String sessionId, List<ChatMessage> msgs,
                               String modelId, MessageInfo lastFinished,
                               EntryPoint entryPoint) {
        CompactionConfig config = AgentRTProp.INSTANCE.getCompaction();

        if (!config.isUsePipeline()) {
            // 旧系统
            return SessionCompaction.INSTANCE.isOverflow(sessionId, lastFinished, modelId);
        }

        // 新系统：使用 OverflowDetector
        OverflowDetector detector = new OverflowDetector();
        int modelTokenLimit = L0TokenEstimatorV2.getModelTokenLimit(modelId);
        EntryPoint effectiveEntry = entryPoint != null ? entryPoint : EntryPoint.PRE_CHECK;
        int threshold = detector.calculateThreshold(modelTokenLimit, effectiveEntry, config);
        int estimated = L0TokenEstimatorV2.estimateTokens(msgs);
        boolean overflow = detector.isOverflow(msgs, threshold);
        log.info("[Bridge] 溢出检测: session={}, entryPoint={}, tokens={}, threshold={}, overflow={}, model={}, msgsCount={}",
                sessionId, effectiveEntry, estimated, threshold, overflow, modelId, msgs.size());
        return overflow;
    }

    /**
        * Turn 开始前 PRE_CHECK：若 LLM 可见消息已溢出则执行压缩管道
        * @return PipelineResult（已压缩），或 null（未开启管道 / 未溢出）
     */
    public PipelineResult runPreCheckIfNeeded(String sessionId, String modelId) {
        CompactionConfig config = AgentRTProp.INSTANCE.getCompaction();
        if (!config.isUsePipeline()) {
            return null;
        }

        List<ChatMessage> msgs = CompactService.INSTANCE.getLLMMessages(sessionId);
        if (!isOverflow(sessionId, msgs, modelId, null, EntryPoint.PRE_CHECK)) {
            return null;
        }

        log.warn("[PRE_CHECK] Overflow detected before turn, session={}, running compaction pipeline", sessionId);
        return runPipeline(sessionId, msgs, modelId, EntryPoint.PRE_CHECK);
    }

    /**
        * StepFinish / POST_CHECK 入口：Turn 完成后执行压缩管道
        * <p>
        * 调用方（如 AfterLoopHandler → MainLoopRunner COMPACT 分支）已确认需要压缩时直接调用
        * 不再重复溢出检测（StepFinish 基于实际 token usage 判定）
        * @return PipelineResult（已压缩），或 null（未开启管道）
     */
    public PipelineResult runPostCheckCompaction(String sessionId, String modelId) {
        CompactionConfig config = AgentRTProp.INSTANCE.getCompaction();
        if (!config.isUsePipeline()) {
            return null;
        }

        List<ChatMessage> msgs = CompactService.INSTANCE.getLLMMessages(sessionId);
        log.warn("[POST_CHECK] StepFinish compaction triggered, session={}, running compaction pipeline", sessionId);
        return runPipeline(sessionId, msgs, modelId, EntryPoint.POST_CHECK);
    }

    /**
        * POST_CHECK 条件触发：工具执行后检测溢出再压缩（与 SessionProcessor 一致）
        * @return PipelineResult（已压缩），或 null（未开启管道 / 未溢出）
     */
    public PipelineResult runPostCheckIfNeeded(String sessionId, String modelId) {
        CompactionConfig config = AgentRTProp.INSTANCE.getCompaction();
        if (!config.isUsePipeline()) {
            return null;
        }

        List<ChatMessage> msgs = CompactService.INSTANCE.getLLMMessages(sessionId);
        if (!isOverflow(sessionId, msgs, modelId, null, EntryPoint.POST_CHECK)) {
            return null;
        }

        log.warn("[POST_CHECK] Overflow detected after turn, session={}, running compaction pipeline", sessionId);
        return runPipeline(sessionId, msgs, modelId, EntryPoint.POST_CHECK);
    }

    /**
        * 执行五层压缩管道，保存压缩上下文，广播 SSE 事件
        * <p>
        * usePipeline=false 时返回 null，由调用方降级到旧系统
        * 原始消息不再被替换，而是保存到 CompactService 供 LLM 读取路径拼接
        * @param sessionId  会话 ID
        * @param msgs       原始消息列表
        * @param modelId    模型 ID
        * @param entryPoint 入口类型（PRE_CHECK / POST_CHECK / PTL_ERROR）
        * @return PipelineResult，或 null（usePipeline=false 时）
     */
    public PipelineResult runPipeline(String sessionId, List<ChatMessage> msgs,
                                       String modelId, EntryPoint entryPoint) {
        CompactionConfig config = AgentRTProp.INSTANCE.getCompaction();

        if (!config.isUsePipeline()) {
            return null; // 调用方降级到旧系统
        }

        log.info("[Bridge] 开始执行压缩管道: session={}, entryPoint={}, msgs={}, model={}",
                sessionId, entryPoint, msgs.size(), modelId);

        try {
            // 创建管道实例（每个 session 独立熔断器）
            CompactPipeline pipeline = pipelineFactory.create(sessionId);

            // 执行管道
            PipelineResult result = pipeline.execute(msgs, config, entryPoint, modelId, sessionId);

            if (result == null || result.getResultMessages() == null) {
                log.warn("[Bridge] 管道返回空结果: session={}", sessionId);
                return result;
            }

            List<ChatMessage> newMessages = result.getResultMessages();

            // 保证管道输出至少包含一条 USER 消息（L5 等深层压缩可能意外删除）
            newMessages = ensureUserMessagePreserved(newMessages, msgs);

            // 保存压缩上下文到 CompactService（内存立即 + DB 异步）
            CompactContext ctx = CompactContext.fromPipelineResult(result, newMessages);
            CompactService.INSTANCE.save(sessionId, ctx);

            // 广播 SSE 事件通知前端
            broadcastCompactCreatedEvent(sessionId, ctx);

            log.info("[Bridge] 压缩管道完成: session={}, layer={}, saved={} tokens, {}→{} msgs",
                    sessionId, result.getLayerReached(), result.getTotalTokensSaved(),
                    msgs.size(), newMessages.size());

            return result;

        } catch (Exception e) {
            log.error("[Bridge] 压缩管道异常: session={}, error={}", sessionId, e.getMessage(), e);
            return null;
        }
    }

    /**
        * 后循环修剪 — 清理旧的工具输出
        * <p>
        * 当前阶段无论 usePipeline 是否开启，都委托 SessionCompaction.prune()
        * 因为管道本身不包含修剪逻辑（修剪是正交的独立功能）
        * @param sessionId 会话 ID
        * @param msgs      消息列表
     */
    public void postLoopPrune(String sessionId, List<ChatMessage> msgs) {
        // 修剪逻辑与压缩管道正交，当前统一委托旧系统
        SessionCompaction.INSTANCE.prune(sessionId, msgs);
    }

    /**
        * 清理 session 的熔断器资源
        * 在 session 结束时调用
     */
    public void removeSession(String sessionId) {
        pipelineFactory.removeSession(sessionId);
    }

    // ===== USER 消息保底保障 =====

    /**
        * 保证管道输出至少包含一条 USER 消息
        * <p>
        * L5 紧急降级可能在 PTL 重试循环中意外删除所有 USER 消息
        * 导致 MainLoopRunner.scanMessageState() 找不到 lastUser 而中断
        * 本方法在管道输出后检查：如果没有 USER 消息，从原始列表中
        * 提取最后一条 USER 消息追加到结果末尾
     */
    private List<ChatMessage> ensureUserMessagePreserved(List<ChatMessage> result, List<ChatMessage> original) {
        boolean hasUser = false;
        for (ChatMessage msg : result) {
            if (msg.getInfo() != null && msg.getInfo().getMessageType() == ChatMsgType.USER) {
                hasUser = true;
                break;
            }
        }
        if (hasUser) return result;

        log.warn("[Bridge] 管道输出无 USER 消息，从原始列表恢复最后一条 USER 消息");
        ChatMessage lastUserMsg = null;
        for (int i = original.size() - 1; i >= 0; i--) {
            ChatMessage msg = original.get(i);
            if (msg.getInfo() != null && msg.getInfo().getMessageType() == ChatMsgType.USER) {
                lastUserMsg = msg;
                break;
            }
        }
        if (lastUserMsg == null) {
            log.error("[Bridge] 原始列表也无 USER 消息，无法恢复");
            return result;
        }

        List<ChatMessage> fixed = new ArrayList<>(result);
        fixed.add(lastUserMsg);
        log.info("[Bridge] 已追加 USER 消息: id={}, 结果={}条", lastUserMsg.getInfo().getId(), fixed.size());
        return fixed;
    }

    // ===== SSE 广播 =====

    /**
        * 广播压缩上下文创建事件 — 通知前端压缩已完成
        * <p>
        * 原始消息不再被替换，前端通过 session.compact.created 事件
        * 得知压缩已完成，可选择性刷新消息列表或显示压缩摘要
     */
    private void broadcastCompactCreatedEvent(String sessionId, CompactContext ctx) {
        try {
            Map<String, Object> event = new LinkedHashMap<>();
            event.put("type", "session.compact.created");
            Map<String, Object> props = new LinkedHashMap<>();
            props.put("sessionID", sessionId);
            props.put("layer", ctx.getLayer());
            props.put("compactMsgCount", ctx.getCompactMessages().size());
            props.put("tokenCount", ctx.getTokenCount());
            props.put("lastOriginalMsgId", ctx.getLastOriginalMsgId());
            event.put("properties", props);
            GlobalBus.INSTANCE.broadcast("session.compact.created", event);

        } catch (Exception e) {
            log.warn("[Bridge] SSE 广播失败: session={}, error={}", sessionId, e.getMessage());
        }
    }

    // ===== RecoveryContext 填充（步骤 5.1） =====

    /**
        * 构造 RecoveryContext — 从消息列表和其他数据源提取恢复上下文
        * <p>
        * 当前实现：sessionId + userQuery 从消息列表提取，currentPlan 从 SessionTodo 获取
        * recentFiles / activeSkillNames / predefinedMemories 暂时为 null（后续迭代接入）
     */
    public RecoveryContext buildRecoveryContext(String sessionId, List<ChatMessage> msgs) {
        return RecoveryContext.builder()
                .sessionId(sessionId)
                .userQuery(findLastUserQuery(msgs))
                .currentPlan(findCurrentPlan(sessionId))
                // 以下数据源暂未接入，设为 null
                .recentFiles(null)
                .activeSkillNames(null)
                .predefinedMemories(null)
                .build();
    }

    /**
        * 从消息列表反向查找最后一条 USER 消息的文本
     */
    private String findLastUserQuery(List<ChatMessage> msgs) {
        if (msgs == null || msgs.isEmpty()) return null;
        for (int i = msgs.size() - 1; i >= 0; i--) {
            ChatMessage msg = msgs.get(i);
            if (msg.getInfo() != null && msg.getInfo().getMessageType() == ChatMsgType.USER) {
                StringBuilder sb = new StringBuilder();
                if (msg.getParts() != null) {
                    for (var part : msg.getParts()) {
                        if (part.getText() != null && !part.getText().isEmpty()) {
                            sb.append(part.getText());
                        }
                    }
                }
                String text = sb.toString().trim();
                return text.isEmpty() ? null : text;
            }
        }
        return null;
    }

    /**
        * 从 SessionTodo 获取当前计划文本
     */
    private String findCurrentPlan(String sessionId) {
        try {
            List<SessionTodo.Info> todos = SessionTodo.currentTodos(sessionId);
            if (todos == null || todos.isEmpty()) return null;
            StringBuilder sb = new StringBuilder();
            for (SessionTodo.Info todo : todos) {
                sb.append("- [").append(todo.getStatus() != null ? todo.getStatus() : "?").append("] ");
                sb.append(todo.getContent() != null ? todo.getContent() : "");
                sb.append("\n");
            }
            String text = sb.toString().trim();
            return text.isEmpty() ? null : text;
        } catch (Exception e) {
            log.debug("[Bridge] 获取 SessionTodo 失败: {}", e.getMessage());
            return null;
        }
    }
}
