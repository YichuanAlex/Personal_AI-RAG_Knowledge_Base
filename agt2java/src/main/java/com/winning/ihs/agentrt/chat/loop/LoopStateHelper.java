package com.winning.ihs.agentrt.chat.loop;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import com.winning.ihs.agentrt.base.model.MessageInfo;
import com.winning.ihs.agentrt.base.utils.GlobalBus;
import com.winning.ihs.agentrt.base.service.MessageService;
import com.winning.ihs.agentrt.msg.core.ChatMessage;
import com.winning.ihs.agentrt.msg.core.ChatMsgType;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 主循环消息状态检查与修复 — 静态工具方法集合。
 * 包含终态判定、悬挂 assistant 修复等纯函数逻辑。
 */
public final class LoopStateHelper {
    private static final Logger log = LoggerFactory.getLogger(LoopStateHelper.class);

    private LoopStateHelper() {}

    /**
     * 与前端 end-turn 判定对齐：仅当「最后一条 user 之后已有终态 assistant」时收敛主循环。
     * 若仍有未回复的 user（含 execute_async 延迟入库的 synthetic user），不得因历史 assistant 提前退出。
     */
    public static boolean shouldStopForTerminalAssistant(List<ChatMessage> msgs) {
        if (msgs == null || msgs.isEmpty()) return false;
        int lastUserIdx = -1;
        int lastAssistantIdx = -1;
        for (int i = msgs.size() - 1; i >= 0; i--) {
            ChatMessage msg = msgs.get(i);
            if (msg == null || msg.getInfo() == null) continue;
            ChatMsgType type = msg.getInfo().getMessageType();
            if (lastAssistantIdx < 0 && type == ChatMsgType.ASSISTANT) {
                lastAssistantIdx = i;
            }
            if (lastUserIdx < 0 && type == ChatMsgType.USER) {
                lastUserIdx = i;
            }
            if (lastUserIdx >= 0 && lastAssistantIdx >= 0) break;
        }
        if (lastAssistantIdx < 0) return false;
        if (lastUserIdx > lastAssistantIdx) return false;
        MessageInfo info = msgs.get(lastAssistantIdx).getInfo();
        return isTerminalAssistantFinish(info.getFinish());
    }

    /** 与前端 isAssistantTurnComplete / MainLoop「完整回复」判定一致 */
    public static boolean isTerminalAssistantFinish(String finish) {
        if (finish == null || finish.isBlank()) return false;
        return !finish.equals("tool-calls") && !finish.equals("unknown");
    }

    /** 若尾消息是未完成 assistant（仅 step-start 等），修复为 error，避免 UI 一直显示运行中。 */
    public static boolean shouldRepairDanglingAssistant(List<ChatMessage> msgs) {
        if (msgs == null || msgs.isEmpty()) return false;
        ChatMessage tail = msgs.get(msgs.size() - 1);
        if (tail == null || tail.getInfo() == null) return false;
        MessageInfo info = tail.getInfo();
        if (info.getMessageType() != ChatMsgType.ASSISTANT) return false;
        return info.getFinish() == null || info.getFinish().isBlank();
    }

    /** 修复悬挂的 assistant 消息：设置 finish=error 并广播 SSE 事件 */
    public static void repairDanglingAssistant(List<ChatMessage> msgs, String sessionId) {
        ChatMessage tail = msgs.get(msgs.size() - 1);
        MessageInfo info = tail.getInfo();
        long now = System.currentTimeMillis();
        info.setFinish("error");
        info.setError("Recovered dangling assistant turn");
        info.setCompletedAt(now);
        info.setUpdatedAt(now);
        MessageService.INSTANCE.updateMessage(info);
        Map<String, Object> props = new LinkedHashMap<>();
        props.put("info", info);
        Map<String, Object> event = new LinkedHashMap<>();
        event.put("type", "message.updated");
        event.put("properties", props);
        GlobalBus.INSTANCE.broadcast("message.updated", event);
        log.warn("Recovered dangling assistant turn for session {}, message={}", sessionId, info.getId());
    }
}
