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
import java.util.stream.Collectors;

/**
 * 压缩桥接层 — 连接引擎主循环与 CompactionPipeline 的中间层。
 * <p>
 * 提供三个核心方法：
 * - isOverflow(): 溢出检测（替代 SessionCompaction.isOverflow）
 * - runPipeline(): 执行五层压缩管道并替换消息列表
 * - postLoopPrune(): 后循环修剪
 * <p>
 * 所有方法内部先检查 usePipeline 开关：
 * false 时返回 null 或委托旧系统，确保降级兼容。
 */
@Component
public class CompactBridge {

    public CompactBridge() { INSTANCE = this; }
    public static volatile CompactBridge INSTANCE;

    private static final Logger log = LoggerFactory.getLogger(CompactBridge.class);

    private final CompactionPipelineFactory pipelineFactory = new CompactionPipelineFactory();

    // ===== 核心方法 =====

    /**
     * 检测会话消息是否溢出（超限）。
     * <p>
     * usePipeline=true 时使用 OverflowDetector（可配置阈值）；
     * usePipeline=false 时委托旧 SessionCompaction.isOverflow()。
     *
     * @param sessionId    会话 ID
     * @param msgs         消息列表
     * @param modelId      模型 ID
     * @param lastFinished 上一条已完成的助手消息（旧系统需要）
     * @return true=超限
     */
    public boolean isOverflow(String sessionId, List<ChatMessage> msgs,
                               String modelId, MessageInfo lastFinished) {
        CompactionConfig config = AgentRTProp.INSTANCE.getCompaction();

        if (!config.isUsePipeline()) {
            // 旧系统
            return SessionCompaction.INSTANCE.isOverflow(sessionId, lastFinished, modelId);
        }

        // 新系统：使用 OverflowDetector
        OverflowDetector detector = new OverflowDetector();
        int modelTokenLimit = L0TokenEstimatorV2.getModelTokenLimit(modelId);
        int threshold = detector.calculateThreshold(modelTokenLimit, EntryPoint.PRE_CHECK, config);
        boolean overflow = detector.isOverflow(msgs, threshold);
        if (overflow) {
            int estimated = L0TokenEstimatorV2.estimateTokens(msgs);
            log.info("[Bridge] 溢出检测: session={}, tokens={}, threshold={}, model={}",
                    sessionId, estimated, threshold, modelId);
        }
        return overflow;
    }

    /**
     * 执行五层压缩管道，替换消息列表，广播 SSE 事件，同步 DB。
     * <p>
     * usePipeline=false 时返回 null，由调用方降级到旧系统。
     *
     * @param sessionId  会话 ID
     * @param msgs       原始消息列表
     * @param modelId    模型 ID
     * @param entryPoint 入口类型（PRE_CHECK / POST_CHECK / PTL_ERROR）
     * @param replacer   消息替换函数（统一传 MessageService）
     * @return PipelineResult，或 null（usePipeline=false 时）
     */
    public PipelineResult runPipeline(String sessionId, List<ChatMessage> msgs,
                                       String modelId, EntryPoint entryPoint,
                                       MessageReplacer replacer) {
        CompactionConfig config = AgentRTProp.INSTANCE.getCompaction();

        if (!config.isUsePipeline()) {
            return null; // 调用方降级到旧系统
        }

        log.info("[Bridge] 开始执行压缩管道: session={}, entryPoint={}, msgs={}, model={}",
                sessionId, entryPoint, msgs.size(), modelId);

        try {
            // 创建管道实例（每个 session 独立熔断器）
            CompactionPipeline pipeline = pipelineFactory.create(sessionId);

            // 执行管道
            PipelineResult result = pipeline.execute(msgs, config, entryPoint, modelId, sessionId);

            if (result == null || result.getResultMessages() == null) {
                log.warn("[Bridge] 管道返回空结果: session={}", sessionId);
                return result;
            }

            List<ChatMessage> newMessages = result.getResultMessages();

            // 保证管道输出至少包含一条 USER 消息（L5 等深层压缩可能意外删除）
            newMessages = ensureUserMessagePreserved(newMessages, msgs);

            // 替换消息列表（通过 replacer 统一处理缓存 + DB）
            List<ChatMessage> oldMessages = new ArrayList<>(msgs);
            replacer.replace(sessionId, newMessages);

            // 广播 SSE 事件通知前端
            broadcastReplacementEvents(sessionId, oldMessages, newMessages);

            log.info("[Bridge] 压缩管道完成: session={}, layer={}, saved={} tokens, {}→{} msgs",
                    sessionId, result.getLayerReached(), result.getTotalTokensSaved(),
                    oldMessages.size(), newMessages.size());

            return result;

        } catch (Exception e) {
            log.error("[Bridge] 压缩管道异常: session={}, error={}", sessionId, e.getMessage(), e);
            return null;
        }
    }

    /**
     * 后循环修剪 — 清理旧的工具输出。
     * <p>
     * 当前阶段无论 usePipeline 是否开启，都委托 SessionCompaction.prune()，
     * 因为管道本身不包含修剪逻辑（修剪是正交的独立功能）。
     *
     * @param sessionId 会话 ID
     * @param msgs      消息列表
     * @param replacer  消息替换函数（当前未使用，预留）
     */
    public void postLoopPrune(String sessionId, List<ChatMessage> msgs,
                               MessageReplacer replacer) {
        // 修剪逻辑与压缩管道正交，当前统一委托旧系统
        SessionCompaction.INSTANCE.prune(sessionId, msgs);
    }

    /**
     * 清理 session 的熔断器资源。
     * 在 session 结束时调用。
     */
    public void removeSession(String sessionId) {
        pipelineFactory.removeSession(sessionId);
    }

    // ===== USER 消息保底保障 =====

    /**
     * 保证管道输出至少包含一条 USER 消息。
     * <p>
     * L5 紧急降级可能在 PTL 重试循环中意外删除所有 USER 消息，
     * 导致 MainLoopRunner.scanMessageState() 找不到 lastUser 而中断。
     * 本方法在管道输出后检查：如果没有 USER 消息，从原始列表中
     * 提取最后一条 USER 消息追加到结果末尾。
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

    // ===== SSE 广播（步骤 5.2） =====

    /**
     * 广播消息替换事件 — 通知前端旧消息已移除、新消息已更新。
     * <p>
     * 策略：
     * 1. 新消息中不存在的旧消息 → 广播 message.removed
     * 2. 所有新消息 → 广播 message.updated
     * 3. 广播 session.messages.replaced 自定义事件
     */
    private void broadcastReplacementEvents(String sessionId,
                                             List<ChatMessage> oldMessages,
                                             List<ChatMessage> newMessages) {
        try {
            // 收集新消息 ID 集合
            Set<String> newIds = newMessages.stream()
                    .filter(m -> m.getInfo() != null)
                    .map(m -> m.getInfo().getId())
                    .collect(Collectors.toSet());

            // 广播旧消息移除事件
            for (ChatMessage old : oldMessages) {
                if (old.getInfo() == null) continue;
                String msgId = old.getInfo().getId();
                if (!newIds.contains(msgId)) {
                    Map<String, Object> event = new LinkedHashMap<>();
                    event.put("type", "message.removed");
                    Map<String, Object> props = new LinkedHashMap<>();
                    props.put("sessionID", sessionId);
                    props.put("messageID", msgId);
                    event.put("properties", props);
                    GlobalBus.INSTANCE.broadcast("message.removed", event);
                }
            }

            // 广播新消息更新事件
            for (ChatMessage msg : newMessages) {
                if (msg.getInfo() == null) continue;
                Map<String, Object> event = new LinkedHashMap<>();
                event.put("type", "message.updated");
                Map<String, Object> props = new LinkedHashMap<>();
                props.put("sessionID", sessionId);
                props.put("info", msg.getInfo());
                event.put("properties", props);
                GlobalBus.INSTANCE.broadcast("message.updated", event);
            }

            // 广播整体替换事件（前端可选择性监听）
            Map<String, Object> replaceEvent = new LinkedHashMap<>();
            replaceEvent.put("type", "session.messages.replaced");
            Map<String, Object> replaceProps = new LinkedHashMap<>();
            replaceProps.put("sessionID", sessionId);
            replaceProps.put("messageCount", newMessages.size());
            replaceEvent.put("properties", replaceProps);
            GlobalBus.INSTANCE.broadcast("session.messages.replaced", replaceEvent);

        } catch (Exception e) {
            log.warn("[Bridge] SSE 广播失败: session={}, error={}", sessionId, e.getMessage());
            // SSE 广播失败不影响核心逻辑
        }
    }

    // ===== RecoveryContext 填充（步骤 5.1） =====

    /**
     * 构造 RecoveryContext — 从消息列表和其他数据源提取恢复上下文。
     * <p>
     * 当前实现：sessionId + userQuery 从消息列表提取，currentPlan 从 SessionTodo 获取，
     * recentFiles / activeSkillNames / predefinedMemories 暂时为 null（后续迭代接入）。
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
     * 从消息列表反向查找最后一条 USER 消息的文本。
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
     * 从 SessionTodo 获取当前计划文本。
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
