package com.winning.ihs.agentrt.chat.prompt;

import com.winning.ihs.agentrt.base.server.RequestCtx;
import com.winning.ihs.agentrt.chat.group.GroupMemberPromptBuilder;
import com.winning.ihs.agentrt.chat.group.UtteranceKind;
import com.winning.ihs.agentrt.chat.hoster.GroupDiscussionController;
import com.winning.ihs.agentrt.chat.group.GroupSessionBinder;
import com.winning.ihs.agentrt.asset.group.GroupInfo;
import com.winning.ihs.agentrt.asset.group.GroupMember;
import com.winning.ihs.agentrt.asset.group.GroupSeatRef;
import com.winning.ihs.agentrt.asset.group.GroupRegistry;

/**
 * 群组协作 {@code <group>} 块 — 当会话绑定 groupId 时，向总管注入成员名册、路由与讨论协议。
 *
 * <p>未绑定群组的会话返回空串，对普通会话零影响。
 */
final class GroupPromptBuilder extends AbsSysPromptBuilder {

    static final GroupPromptBuilder INSTANCE = new GroupPromptBuilder();

    private GroupPromptBuilder() {
        super("group");
    }

    @Override
    public String build(SysPromptContext ctx) {
        String sessionId = RequestCtx.currentSessionId();
        if (sessionId == null || sessionId.isBlank()) return "";
        String groupId = GroupSessionBinder.getBoundGroup(sessionId);
        if (groupId == null) return "";
        GroupInfo group = GroupRegistry.get(groupId);
        if (group == null) return "";

        GroupDiscussionController.restoreIfPresent(sessionId);
        GroupDiscussionController gdc = GroupDiscussionController.forSession(sessionId);

        boolean zh = zh();
        StringBuilder sb = new StringBuilder();
        sb.append("\n\n<group>\n");
        sb.append("  id: ").append(group.getId()).append("\n");
        if (group.getDisplayName() != null) sb.append("  name: ").append(group.getDisplayName()).append("\n");

        String currentTopic = GroupMemberPromptBuilder.resolveLatestUserTopic(sessionId);
        if (currentTopic != null && !currentTopic.isBlank()) {
            sb.append(zh ? "  当前议题: " : "  current_topic: ").append(currentTopic.trim()).append("\n");
            sb.append(zh
                    ? "  议题锚定: 以上来自主会话用户消息；勿写 goal.md；防跑题以此为准。\n"
                    : "  topic_anchor: from session user messages; do not write goal.md.\n");
        }

        UtteranceKind lastKind = gdc.getLastUtteranceKind();
        if (lastKind != null) {
            sb.append(zh ? "  last_user_utterance: " : "  last_user_utterance: ")
                    .append(lastKind.name()).append("\n");
            if (lastKind == UtteranceKind.CLOSE_REQUEST) {
                sb.append(zh
                        ? "  用户已请求结束会商：正文收尾后 relay_queue pauseOrchestrator=true。\n"
                        : "  user requested close: wrap up then relay_queue pauseOrchestrator=true.\n");
            } else if (lastKind == UtteranceKind.CONTINUE) {
                sb.append(zh
                        ? "  用户续议插话：结合主会话近期发言再 relay 或收尾。\n"
                        : "  user continue: review recent turns before relay or close.\n");
            }
        }

        sb.append(zh
                ? "  role: 你是本群组的圆桌主持人。讨论阶段用 relay_queue 设队并正常发言；主持器自动叫席；执行阶段用 task 派活。\n"
                : "  role: You are the round-table coordinator. Discussion: relay_queue + normal text; orchestrator auto-calls seats; execution: task.\n");
        sb.append(zh
                ? "  讨论链路（v0.4）:\n"
                  + "    1) 直接输出开题/评进展正文（主会话普通 assistant turn）\n"
                  + "    2) relay_queue action=set 设定接力顺序与 hints（第一席由你根据用户意图决定）\n"
                  + "    3) relay_queue 成功后若开题已写完，直接 end_turn，勿再重复议题/表格\n"
                  + "    4) end_turn 后主持器拟合 synthetic user 异步叫第一席；每席 end_turn 后再叫下一席\n"
                  + "    5) 队列空后主持器拟合唤醒你；可再 relay_queue 或 pauseOrchestrator=true 收尾\n"
                  + "    6) 执行阶段用 task 委派成员；讨论阶段禁止 task / group_dispatch（已废弃）\n"
                : "  discussion flow (v0.4):\n"
                  + "    1) open/review in normal assistant text\n"
                  + "    2) relay_queue action=set with member order and optional hints\n"
                  + "    3) orchestrator auto-calls seats after each end_turn\n"
                  + "    4) when queue empty orchestrator wakes you; pauseOrchestrator=true to stop\n"
                  + "    5) task for execution phase\n");
        sb.append(zh
                ? "  用户插话: 用户消息会进入队列，主持器叫席前自动 flush，不打断当前发言席。\n"
                : "  user interjections: queued and flushed before orchestrator seat call.\n");
        sb.append(zh
                ? "  当前状态: phase=" + gdc.getPhase().name()
                  + " controlMode=" + gdc.getControlMode().name()
                  + " round=" + gdc.getRound()
                  + " relay_remaining=" + gdc.relayQueueSize()
                  + " awaiting_user=" + gdc.isAwaitingUser()
                  + (gdc.getPhase() == GroupDiscussionController.Phase.EXECUTE
                      ? "（执行阶段：用 task 派活，勿用 relay_queue）" : "")
                  + "\n"
                : "  state: phase=" + gdc.getPhase().name()
                  + " controlMode=" + gdc.getControlMode().name()
                  + " round=" + gdc.getRound()
                  + " relay_remaining=" + gdc.relayQueueSize()
                  + " awaiting_user=" + gdc.isAwaitingUser() + "\n");

        sb.append(zh ? "  成员:\n" : "  members:\n");
        for (GroupMember m : group.getMembers()) {
            String kind = m.getKind() == GroupSeatRef.Kind.AVATAR ? "avatar" : "agent";
            sb.append("    - id: ").append(m.getId())
                    .append(" | kind: ").append(kind)
                    .append(" | executor: ").append(m.resolveExecutorAgent());
            if (m.getRole() != null) sb.append(" | role: ").append(m.getRole());
            if (!m.getCapabilities().isEmpty()) sb.append(" | capabilities: ").append(m.getCapabilities());
            if (!m.getSkillFocus().isEmpty()) sb.append(" | skill_focus: ").append(m.getSkillFocus());
            sb.append("\n");
        }

        if (!group.getDispatch().getRoutes().isEmpty()) {
            sb.append(zh ? "  路由提示:\n" : "  routing_hints:\n");
            for (GroupInfo.Route r : group.getDispatch().getRoutes()) {
                sb.append("    - when ").append(r.getWhen()).append(" -> ").append(r.getAssign()).append("\n");
            }
        }

        GroupInfo.DiscussionPolicy d = group.getDiscussion();
        sb.append(zh ? "  讨论协议: " : "  discussion: ");
        sb.append(d.isEnabled() ? (zh ? "启用" : "enabled") : (zh ? "关闭" : "disabled"));
        if (d.isEnabled()) {
            sb.append(zh
                    ? "（主持器主会话接力；一席 end_turn=一拍；合成 user 叫席；接力中途不截断；最多 "
                      + d.getConvergence().getMaxRounds()
                      + " 轮；用户插话入队优先级最高）"
                    : " (orchestrator auto-relay; one seat end_turn = one beat; user queue has top priority)");
        }
        sb.append("</group>");

        if (group.getRosterMarkdown() != null && !group.getRosterMarkdown().isBlank()) {
            sb.append("\n\n<group-roster>\n").append(group.getRosterMarkdown().trim()).append("\n</group-roster>");
        }
        return sb.toString();
    }

    static String buildGroupBlock() {
        return INSTANCE.buildOrEmpty(SysPromptContext.empty());
    }
}
