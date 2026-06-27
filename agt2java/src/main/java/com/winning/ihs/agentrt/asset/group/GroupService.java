package com.winning.ihs.agentrt.asset.group;

import com.winning.ihs.agentrt.asset.agent.AgentInfo;
import com.winning.ihs.agentrt.asset.avatar.AvatarInfo;
import com.winning.ihs.agentrt.asset.space.DgspaceService;
import com.winning.ihs.agentrt.chat.group.GroupConvergence;
import com.winning.ihs.agentrt.chat.group.GroupRouting;
import com.winning.ihs.agentrt.chat.group.GroupSessionBinder;
import com.winning.ihs.agentrt.chat.group.GroupSessionState;
import com.winning.ihs.agentrt.msg.user.UserMessageQueue;
import com.winning.ihs.agentrt.core.config.AgentRTProp;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * 群组服务 — 列表、启动群组会话、状态查询、用户消息队列。
 */
@Service
public class GroupService {

    /** 群组列表（前端选择 / 侧栏入口）。 */
    public List<Map<String, Object>> listGroups() {
        List<Map<String, Object>> result = new ArrayList<>();
        for (GroupInfo g : groups()) {
            result.add(toSummary(g));
        }
        return result;
    }

    public Map<String, Object> getGroup(String groupId) {
        GroupInfo g = group(groupId);
        return g == null ? null : toDetail(g);
    }

    /**
     * 启动一个群组会话：绑定 groupId，初始化会商推进器，返回总管 agent 供前端打开。
     */
    public Map<String, Object> start(String groupId, String sessionId) {
        GroupInfo g = group(groupId);
        if (g == null) return null;
        String sid = (sessionId != null && !sessionId.isBlank()) ? sessionId : UUID.randomUUID().toString();
        GroupSessionBinder.bind(sid, groupId);
        GroupSessionState.forSession(sid).start(groupId);
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("sessionId", sid);
        out.put("groupId", groupId);
        out.put("coordinator", g.getCoordinatorAgent());
        out.put("displayName", g.getDisplayName());
        return out;
    }

    /** 解除会话与群组的绑定（用户切回单智能体模式）。 */
    public Map<String, Object> stop(String sessionId) {
        String groupId = GroupSessionBinder.getBoundGroup(sessionId);
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("sessionId", sessionId);
        if (groupId == null) {
            GroupSessionBinder.markCoordinatorAutoBindOptOut(sessionId);
            out.put("bound", false);
            return out;
        }
        GroupSessionBinder.stopGroupConsultation(sessionId);
        out.put("bound", false);
        out.put("releasedGroupId", groupId);
        return out;
    }

    /** 用户喊停（最高优先级）。 */
    public Map<String, Object> interrupt(String sessionId) {
        GroupSessionState gdc = GroupSessionState.forSession(sessionId);
        gdc.interrupt();
        GroupConvergence.Decision decision = GroupConvergence.evaluate(
                sessionId, gdc.getRound(),
                group(gdc.getGroupId()) != null
                        ? group(gdc.getGroupId()).getDiscussion().getConvergence()
                        : new GroupInfo.Convergence());
        gdc.updateConvergence(new GroupConvergence.Decision(true, decision.needsArbitration(), "user_interrupt"));
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("sessionId", sessionId);
        out.put("phase", gdc.getPhase().name());
        out.put("controlMode", gdc.getControlMode().name());
        out.put("interrupted", true);
        return out;
    }

    /** 会话的群组状态 + 会商推进器。 */
    public Map<String, Object> status(String sessionId) {
        String groupId = GroupSessionBinder.getBoundGroup(sessionId);
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("sessionId", sessionId);
        out.put("groupId", groupId);
        if (groupId == null) {
            out.put("bound", false);
            return out;
        }
        out.put("bound", true);
        GroupSessionState gdc = GroupSessionState.forSession(sessionId);
        out.putAll(gdc.toStatusMap());
        // GSS 在 stop 后内存 groupId 为 null，会覆盖 session.data 中的绑定 id
        out.put("groupId", groupId);

        GroupInfo g = group(groupId);
        if (g != null) out.put("group", toSummary(g));
        return out;
    }

    /** 用户消息入队（不打断当前发言席，P2 可携带 groupRouting）。 */
    public Map<String, Object> enqueueUserMessage(String sessionId, String text, GroupRouting groupRouting) {
        if (GroupSessionBinder.getBoundGroup(sessionId) == null) {
            return Map.of("status", "error", "error", "Session not bound to a group");
        }
        var item = UserMessageQueue.enqueue(sessionId, text, groupRouting);
        if (item == null) {
            return Map.of("status", "error", "error", "text is required");
        }
        Map<String, Object> itemMap = new LinkedHashMap<>();
        itemMap.put("id", item.id());
        itemMap.put("text", item.text());
        itemMap.put("createdAt", item.createdAt());
        if (item.groupRouting() != null) {
            itemMap.put("groupRouting", item.groupRouting());
        }
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("status", "ok");
        out.put("item", itemMap);
        out.put("depth", UserMessageQueue.depth(sessionId));
        return out;
    }

    /** 查询用户消息队列。 */
    public Map<String, Object> userQueueStatus(String sessionId) {
        List<Map<String, Object>> items = new ArrayList<>();
        for (var item : UserMessageQueue.list(sessionId)) {
            items.add(Map.of("id", item.id(), "text", item.text(), "createdAt", item.createdAt()));
        }
        return Map.of("sessionId", sessionId, "depth", items.size(), "items", items);
    }

    private Map<String, Object> toSummary(GroupInfo g) {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("id", g.getId());
        m.put("displayName", g.getDisplayName());
        m.put("description", g.getDescription());
        m.put("coordinator", g.getCoordinatorAgent());
        m.put("memberCount", g.getMembers().size());
        m.put("discussionEnabled", g.getDiscussion().isEnabled());
        return m;
    }

    private Map<String, Object> toDetail(GroupInfo g) {
        Map<String, Object> m = toSummary(g);
        List<Map<String, Object>> members = new ArrayList<>();
        for (GroupMember mem : g.getMembers()) {
            Map<String, Object> mm = new LinkedHashMap<>();
            mm.put("id", mem.getId());
            mm.put("kind", mem.getKind().name().toLowerCase());
            mm.put("executor", mem.resolveExecutorAgent());
            mm.put("role", mem.getRole());
            mm.put("capabilities", mem.getCapabilities());
            mm.put("skillFocus", mem.getSkillFocus());
            enrichMemberProfile(mm, mem);
            members.add(mm);
        }
        m.put("members", members);
        return m;
    }

    /** 为前端成员条 / 发言气泡解析展示名与头像（seat-{id} 分身）。 */
    private void enrichMemberProfile(Map<String, Object> mm, GroupMember mem) {
        String instanceId = resolveMemberInstanceId(mem);
        mm.put("instanceId", instanceId);
        AgentInfo agent = resolveMemberAgent(instanceId);
        // effective hidden：席位 hidden 覆盖实体 hidden（null=继承实体）；前端圆桌按此过滤展示
        boolean effHidden = mem.getHidden() != null
                ? mem.getHidden()
                : (agent != null && Boolean.TRUE.equals(agent.getHidden()));
        mm.put("hidden", effHidden);
        if (agent == null) return;
        if (mem.getDisplayName() != null && !mem.getDisplayName().isBlank()) {
            mm.put("displayName", mem.getDisplayName());
        } else if (agent.getDisplayName() != null && !agent.getDisplayName().isBlank()) {
            mm.put("displayName", agent.getDisplayName());
        }
        AvatarInfo avatar = AvatarInfo.fromAgentInfo(agent);
        if (avatar != null && avatar.getAvatarUrl() != null && !avatar.getAvatarUrl().isBlank()) {
            mm.put("avatarUrl", avatar.getAvatarUrl());
        }
    }

    private static String resolveMemberInstanceId(GroupMember mem) {
        if (mem.getKind() == GroupSeatRef.Kind.AVATAR) {
            String avatarId = mem.getAvatarId();
            if (avatarId != null && !avatarId.isBlank()) {
                return avatarId.startsWith("seat-") ? avatarId : "seat-" + avatarId;
            }
        }
        String id = mem.getId();
        return id != null && id.startsWith("seat-") ? id : "seat-" + id;
    }

    /** 解析完整运行时 GroupSeat（配置 + 资源快照）。 */
    public GroupSeat resolveGroupSeat(String groupId, String seatId) {
        DgspaceService svc = service();
        return svc != null ? svc.resolveGroupSeat(groupId, seatId) : GroupSeat.resolve(groupId, seatId);
    }

    private static List<GroupInfo> groups() {
        DgspaceService svc = service();
        return svc != null ? svc.listGroups() : GroupRegistry.list();
    }

    private static GroupInfo group(String groupId) {
        DgspaceService svc = service();
        return svc != null ? svc.getGroup(groupId) : GroupRegistry.get(groupId);
    }

    private static DgspaceService service() {
        DgspaceService current = DgspaceService.current();
        return current != null ? current : DgspaceService.view(AgentRTProp.INSTANCE);
    }

    private static AgentInfo resolveMemberAgent(String instanceId) {
        return EffectiveAgentResolver.resolveBase(instanceId);
    }
}
