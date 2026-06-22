package com.winning.ihs.agentrt.tools.group;

import com.winning.ihs.agentrt.base.server.RequestCtx;
import com.winning.ihs.agentrt.chat.group.GroupSessionBinder;
import com.winning.ihs.agentrt.chat.group.GroupSessionState;
import com.winning.ihs.agentrt.chat.group.RelayContextBuilder;
import com.winning.ihs.agentrt.chat.group.RelaySeat;
import com.winning.ihs.agentrt.core.config.AgentRTProp;
import com.winning.ihs.agentrt.msg.user.UserMessageQueueFlusher;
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
 * 叫席队列工具 {@code seat_queue} — 维护当前议题的成员发言顺序与叫席 hint。
 */
public class SeatQueueTool extends GroupTool {

    private static final Logger log = LoggerFactory.getLogger(SeatQueueTool.class);
    public static final String TOOL_ID = "seat_queue";

    private static final String PROMPT_ZH =
            "维护群组叫席队列（仅主持人可用）。设队后 GroupOrch 将自动按序叫席。\n\n" +
            "- action：set=设定顺序 | append=追加 | remove=移除 | clear=清空 | list=查看 | set_next_hint=改队首 hint | pause=暂停自动推进\n" +
            "- members：成员席位 id 列表（set/append/remove 时使用）\n" +
            "- hints：与 members 同序的叫席说明（须具体、可执行，勿写空泛「请发言」）\n" +
            "- nextHint：set_next_hint 时使用，仅覆盖队首下一席任务，不改顺序\n" +
            "- pauseOrchestrator：true 时 pause（与 action=pause 等效）\n\n" +
            "开题/评进展请先在正文中写完，再调用 seat_queue，然后直接 end_turn。\n" +
            "重要：seat_queue 成功后禁止第二段开题/表格/评进展复述；若 tool 前已写完，仅 end_turn。";

    private static final String PROMPT_EN =
            "Manage the group seat speaking queue (coordinator only). GroupOrch auto-calls seats.\n\n" +
            "- action: set | append | remove | clear | list | set_next_hint | pause\n" +
            "- members: seat id list\n" +
            "- hints: optional seat notes aligned with members\n" +
            "- nextHint: hint for queue head (set_next_hint only)\n" +
            "- pauseOrchestrator: pause until next user message\n\n" +
            "Open/review in normal assistant text, then seat_queue + end_turn.";

    @Override
    public ToolInfo info() {
        return infoFromPrompts(null, PROMPT_EN, PROMPT_ZH);
    }

    @Tool(name = TOOL_ID, description = "Manage seat speaking queue for group discussion. Coordinator-only.")
    public Map<String, Object> seatQueue(
            @ToolParam(description = "Action: set | append | remove | clear | list | set_next_hint | pause")
            String action,
            @ToolParam(description = "Member seat ids") List<String> members,
            @ToolParam(description = "Optional seat hints per member, same order as members") List<String> hints,
            @ToolParam(description = "Override hint for queue head (set_next_hint)") String nextHint,
            @ToolParam(description = "Pause orchestrator until next user message") Boolean pauseOrchestrator) {
        log.info("=== Tool call: seat_queue === action={}", action);
        return execute(action, members, hints, nextHint, pauseOrchestrator);
    }

    static Map<String, Object> execute(
            String action,
            List<String> members,
            List<String> hints,
            String nextHint,
            Boolean pauseOrchestrator) {
        try {
            String sessionId = ContextHolder.getSessionID();
            if (sessionId == null || sessionId.isBlank()) {
                return error("No active session");
            }
            String groupId = GroupSessionBinder.getBoundGroup(sessionId);
            if (groupId == null || !GroupSessionBinder.isGroupConsultationActive(sessionId)) {
                return error("Session not in group consultation mode");
            }
            GroupInfo group = GroupRegistry.get(groupId);
            if (group == null) {
                return error("Group not found: " + groupId);
            }

            GroupSessionState gdc = GroupSessionState.forSession(sessionId);
            String act = normalizeAction(action);
            List<String> queue;

            switch (act) {
                case "set" -> {
                    flushUserQueue(sessionId, group, gdc);
                    validateMembers(group, members);
                    queue = gdc.replaceRelaySeats(buildSeats(sessionId, group, members, hints));
                }
                case "append" -> {
                    validateMembers(group, members);
                    queue = gdc.appendRelaySeats(buildSeats(sessionId, group, members, hints));
                }
                case "remove" -> queue = gdc.removeFromRelayQueue(members);
                case "clear" -> queue = gdc.clearRelayQueue();
                case "list" -> queue = gdc.listRelayQueue();
                case "set_next_hint" -> {
                    if (nextHint == null || nextHint.isBlank()) {
                        return error("nextHint is required for set_next_hint");
                    }
                    if (!gdc.setNextHintForHead(nextHint)) {
                        return error("Queue empty — cannot set_next_hint");
                    }
                    queue = gdc.listRelayQueue();
                }
                case "pause" -> {
                    gdc.setAwaitingUser(true);
                    queue = gdc.listRelayQueue();
                }
                default -> {
                    return error("Unknown action: " + action);
                }
            }

            if (Boolean.TRUE.equals(pauseOrchestrator) && !"pause".equals(act)) {
                gdc.setAwaitingUser(true);
            }

            Map<String, Object> out = new LinkedHashMap<>();
            out.put("status", "ok");
            out.put("action", act);
            out.put("queue", queue);
            out.put("controlMode", gdc.getControlMode().name());
            out.put("seatQueueRemaining", queue.size());
            out.put("relayQueueRemaining", queue.size());
            out.put("awaitingUser", gdc.isAwaitingUser());
            out.put("orchestrator", "auto_advance_after_coordinator_end_turn");
            if ("set".equals(act) && AgentRTProp.INSTANCE.isZh()) {
                out.put("hint",
                        "叫席队列已设定。若开题正文已在调用本工具前输出，请直接 end_turn，勿再重复议题/表格/链路。");
            } else if ("set".equals(act)) {
                out.put("hint",
                        "Seat queue set. If opening text was already written, end_turn now; do not repeat the agenda.");
            }
            return out;
        } catch (Exception e) {
            log.error("seat_queue error: {}", e.getMessage(), e);
            return error(e.getMessage());
        }
    }

    private static void flushUserQueue(String sessionId, GroupInfo group, GroupSessionState gdc) {
        UserMessageQueueFlusher.flush(
                sessionId,
                ContextHolder.getAgentName(),
                ContextHolder.getModelID(),
                RequestCtx.sessionDirectory(),
                group,
                gdc);
    }

    private static List<RelaySeat> buildSeats(
            String sessionId, GroupInfo group, List<String> members, List<String> hints) {
        List<RelaySeat> seats = new ArrayList<>();
        if (members == null) return seats;
        String coordinator = ContextHolder.getAgentName();
        for (int i = 0; i < members.size(); i++) {
            String member = members.get(i);
            if (member == null || member.isBlank()) continue;
            String hint = hints != null && i < hints.size() ? hints.get(i) : null;
            String topic = null;
            if (hint == null || hint.isBlank()) {
                topic = RelayContextBuilder.enrichTopicWhenHintMissing(
                        sessionId, coordinator, member.trim(), group);
            }
            seats.add(new RelaySeat(member.trim(), hint, topic));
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
        return Map.of("status", "error", "error", msg == null ? "seat_queue failed" : msg);
    }
}
