package com.winning.ihs.agentrt.chat.loop;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import com.winning.ihs.agentrt.base.model.MessageInfo;
import com.winning.ihs.agentrt.base.model.MessagePart;
import com.winning.ihs.agentrt.base.service.MessageService;
import com.winning.ihs.agentrt.core.provider.ChatModelFactory;
import com.winning.ihs.agentrt.msg.core.ChatMessage;
import com.winning.ihs.agentrt.msg.core.ChatMsgType;
import com.winning.ihs.agentrt.msg.core.MsgPartType;

import java.util.ArrayList;
import java.util.List;

/**
 * 主循环迭代执行器 — 负责单次迭代的完整流程：
 * 消息扫描 → 状态检查 → 分支路由。
 */
public class LoopIterExecutor {
    private static final Logger log = LoggerFactory.getLogger(LoopIterExecutor.class);
    private final MainTurnRouter turnRouter;

    public LoopIterExecutor(MainTurnRouter turnRouter) {
        this.turnRouter = turnRouter;
    }

    /**
     * 执行一次主循环迭代。
     *
     * @return true 表示应终止循环（break），false 表示继续下一轮（continue）
     */
    boolean execute(String sessionId, PromptStateEntry stateEntry,
                    String extraSystemPrompt, int step) {
        List<ChatMessage> msgs = new ArrayList<>(MessageService.INSTANCE.getMessages(sessionId));

        // 悬挂 assistant 修复
        if (LoopStateHelper.shouldRepairDanglingAssistant(msgs)) {
            LoopStateHelper.repairDanglingAssistant(msgs, sessionId);
            return true;
        }
        // 终态 assistant 检查
        if (LoopStateHelper.shouldStopForTerminalAssistant(msgs)) {
            log.info("Terminal assistant already completed for session {}, stop main loop", sessionId);
            return true;
        }

        // 消息状态扫描
        LoopScanResult scan = scanMessageState(msgs);
        if (scan.lastUser() == null) {
            log.error("No user message found in session {}", sessionId);
            return true;
        }

        // 完整回复检查
        if (turnRouter.checkReplyComplete(msgs, scan.lastUser(), scan.lastFinished())) {
            log.info("Complete reply found, exiting MainLoop for session {}", sessionId);
            return true;
        }

        // 步数限制检查
        String agentName = MainTurnRouter.resolveCurrentAgent(scan.lastUser(), sessionId);
        if (!turnRouter.checkStepLimit(sessionId, step, agentName)) {
            return true;
        }

        // 解析模型与 Provider
        String modelId = scan.lastUser().getModel() != null
                ? scan.lastUser().getModel()
                : ChatModelFactory.INSTANCE.getDefaultModelId();
        String providerId = AgentResolver.resolveProviderId(modelId);
        MessagePart task = scan.tasks().isEmpty() ? null : scan.tasks().get(scan.tasks().size() - 1);

        // 任务路由
        return turnRouter.routeTask(sessionId, stateEntry, extraSystemPrompt, step, agentName,
                scan.lastUser(), scan.lastFinished(), msgs, modelId, providerId, task);
    }

    /** 反向遍历消息列表，提取最近的用户消息、已完成助手消息和待处理任务 */
    private LoopScanResult scanMessageState(List<ChatMessage> msgs) {
        MessageInfo lastUser = null;
        MessageInfo lastFinished = null;
        List<MessagePart> tasks = new ArrayList<>();
        for (int i = msgs.size() - 1; i >= 0; i--) {
            ChatMessage msg = msgs.get(i);
            MessageInfo info = msg.getInfo();
            if (lastUser == null && info.getMessageType() == ChatMsgType.USER) lastUser = info;
            if (lastFinished == null && info.getMessageType() == ChatMsgType.ASSISTANT && info.getFinish() != null)
                lastFinished = info;
            if (lastUser != null && lastFinished != null) break;
            for (MessagePart part : msg.getParts()) {
                if (part.getType() == MsgPartType.COMPACT || part.getType() == MsgPartType.SUBTASK) {
                    tasks.add(part);
                }
            }
        }
        return new LoopScanResult(lastUser, lastFinished, tasks);
    }
}
