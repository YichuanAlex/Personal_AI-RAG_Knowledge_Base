package com.winning.ihs.agentrt.tools.group;

import com.winning.ihs.agentrt.base.server.RequestCtx;
import com.winning.ihs.agentrt.chat.group.GroupSessionBinder;
import com.winning.ihs.agentrt.chat.hoster.GroupDiscussionController;
import com.winning.ihs.agentrt.chat.hoster.RelaySeat;
import com.winning.ihs.agentrt.chat.hoster.UserMessageQueueFlusher;
import com.winning.ihs.agentrt.core.config.AgentRTProp;
import com.winning.ihs.agentrt.asset.group.GroupInfo;
import com.winning.ihs.agentrt.asset.group.GroupRegistry;
import com.winning.ihs.agentrt.tools.base.ToolInfo;
import com.winning.ihs.agentrt.tools.base.ContextHolder;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.ai.tool.annotation.Tool;
import org.springframework.ai.tool.annotation.ToolParam;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 主持人接力队列工具 {@code relay_queue} — 维护当前议题的成员发言顺序与交棒 hint。
 */
public class RelayQueueTool extends GroupTool {

    private static final Logger log = LoggerFactory.getLogger(RelayQueueTool.class);
    public static final String TOOL_ID = "relay_queue";

    private static final String PROMPT_ZH =
            "维护群组讨论接力队列（仅主持人可用）。设队后主持器将自动按序叫席。\n\n" +
            "- action：set=设定顺序 | append=追加 | remove=移除 | clear=清空 | list=查看\n" +
            "- members：成员席位 id 列表（set/append/remove 时使用）\n" +
            "- hints：与 members 同序的交棒说明（可选），注入成员发言上下文\n" +
            "- pauseOrchestrator：true 时暂停主持器自动推进，直至用户再发消息（收尾时使用）\n\n" +
            "开题/评进展请先在正文中写完，再调用 relay_queue，然后直接 end_turn。\n" +
            "重要：relay_queue 成功后勿再重复议题、表格或接力顺序说明；若开题已在 tool 前写完，禁止第二段长文。";

    private static final String PROMPT_EN =
            "Manage the group relay speaking queue (coordinator only). Orchestrator auto-calls seats.\n\n" +
            "- action: set | append | remove | clear | list\n" +
            "- members: seat id list\n" +
            "- hints: optional relay notes aligned with members\n" +
            "- pauseOrchestrator: pause orchestrator until next user message\n\n" +
            "Open/review in normal assistant text, then relay_queue + end_turn.";

    @Deprecated
    public static String prompt() {
        return legacyPrompt(PROMPT_EN, PROMPT_ZH);
    }

    @Override
    public ToolInfo info() {
        return infoFromPrompts(null, PROMPT_EN, PROMPT_ZH);
    }


    @Tool(name = TOOL_ID, description = "Manage relay speaking queue for group discussion. Coordinator-only.")
    public Map<String, Object> relayQueue(
            @ToolParam(description = "Action: set | append | remove | clear | list") String action,
            @ToolParam(description = "Member seat ids") List<String> members,
            @ToolParam(description = "Optional relay hints per member, same order as members") List<String> hints,
            @ToolParam(description = "Pause orchestrator until next user message") Boolean pauseOrchestrator) {
        log.info("=== Tool call: relay_queue === action={}", action);
        try {
            String sessionId = ContextHolder.getSessionID();
            if (sessionId == null || sessionId.isBlank()) {
                return error("No active session");
            }
            String groupId = GroupSessionBinder.ensureBoundForCoordinatorAgent(
                    sessionId, ContextHolder.getAgentName());
            if (groupId == null) {
                return error("Session not bound to a group");
            }
            GroupInfo group = GroupRegistry.get(groupId);
            if (group == null) {
                return error("Group not found: " + groupId);
            }

            GroupDiscussionController gdc = GroupDiscussionController.forSession(sessionId);
            String act = normalizeAction(action);
            List<String> queue;

            switch (act) {
                case "set" -> {
                    flushUserQueue(sessionId, group, gdc);
                    validateMembers(group, members);
                    queue = gdc.replaceRelaySeats(buildSeats(members, hints));
                }
                case "append" -> {
                    validateMembers(group, members);
                    queue = gdc.appendRelaySeats(buildSeats(members, hints));
                }
                case "remove" -> queue = gdc.removeFromRelayQueue(members);
                case "clear" -> queue = gdc.clearRelayQueue();
                case "list" -> queue = gdc.listRelayQueue();
                default -> {
                    return error("Unknown action: " + action);
                }
            }

            if (Boolean.TRUE.equals(pauseOrchestrator)) {
                gdc.setAwaitingUser(true);
            }

            Map<String, Object> out = new LinkedHashMap<>();
            out.put("status", "ok");
            out.put("action", act);
            out.put("queue", queue);
            out.put("controlMode", gdc.getControlMode().name());
            out.put("relayQueueRemaining", queue.size());
            out.put("awaitingUser", gdc.isAwaitingUser());
            out.put("orchestrator", "auto_advance_after_coordinator_end_turn");
            if ("set".equals(act) && AgentRTProp.INSTANCE.isZh()) {
                out.put("hint",
                        "接力队列已设定。若开题正文已在调用本工具前输出，请直接 end_turn，勿再重复议题/表格/链路。");
            } else if ("set".equals(act)) {
                out.put("hint",
                        "Relay queue set. If opening text was already written, end_turn now; do not repeat the agenda.");
            }
            return out;
        } catch (Exception e) {
            log.error("relay_queue error: {}", e.getMessage(), e);
            return error(e.getMessage());
        }
    }

    private static void flushUserQueue(String sessionId, GroupInfo group, GroupDiscussionController gdc) {
        UserMessageQueueFlusher.flush(
                sessionId,
                ContextHolder.getAgentName(),
                ContextHolder.getModelID(),
                RequestCtx.sessionDirectory(),
                group,
                gdc);
    }

    private static List<RelaySeat> buildSeats(List<String> members, List<String> hints) {
        List<RelaySeat> seats = new ArrayList<>();
        if (members == null) return seats;
        for (int i = 0; i < members.size(); i++) {
            String member = members.get(i);
            if (member == null || member.isBlank()) continue;
            String hint = hints != null && i < hints.size() ? hints.get(i) : null;
            seats.add(new RelaySeat(member.trim(), hint, null));
        }
        return seats;
    }

    private static void validateMembers(GroupInfo group, List<String> members) {
        if (members == null || members.isEmpty()) {
            throw new IllegalArgumentException("members is required for this action");
        }
        List<String> unknown = new ArrayList<>();
        for (String m : members) {
            if (m == null || m.isBlank()) continue;
            if (group.findMember(m.trim()) == null) unknown.add(m);
        }
        if (!unknown.isEmpty()) {
            throw new IllegalArgumentException("Unknown members: " + unknown);
        }
    }

    private static String normalizeAction(String action) {
        if (action == null || action.isBlank()) return "list";
        return action.trim().toLowerCase();
    }

    private static Map<String, Object> error(String msg) {
        return Map.of("status", "error", "error", msg == null ? "relay_queue failed" : msg);
    }
}
