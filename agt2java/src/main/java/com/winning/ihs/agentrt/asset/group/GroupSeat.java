package com.winning.ihs.agentrt.asset.group;

import com.winning.ihs.agentrt.asset.agent.AgentInfo;
import com.winning.ihs.agentrt.asset.bundle.BundleRef;
import com.winning.ihs.agentrt.asset.bundle.BundleAssets;
import com.winning.ihs.agentrt.asset.bundle.RuntimeAssetsLoader;
import com.winning.ihs.agentrt.base.server.RequestCtx;
import com.winning.ihs.agentrt.tools.base.ContextHolder;

import java.util.List;
import java.util.Objects;

/**
 * GroupSeat 运行时聚合 — 定义「群内一个席位是什么」：
 *
 * <ul>
 *   <li>{@link #group()} — 群组定义（{@link GroupInfo}）</li>
 *   <li>{@link #member()} — 席位配置与 policy overlay（{@link GroupMember} / seat.yaml）</li>
 *   <li>{@link #executor()} — 底层 agent/avatar 原始配置</li>
 *   <li>{@link #info()} — seat policy 合并后的有效配置（model/SOUL 仍来自 executor）</li>
 *   <li>{@link #assets()} — 成员池 + 群组池经合并 policy 裁剪的有效资源</li>
 * </ul>
 *
 * <p>静态 {@link #get}/{@link #getGroup} 仅返回配置；需要完整运行时视图时使用
 * {@link #resolve(String, String)}、{@link #of(GroupInfo, GroupMember)} 或 {@link #current()}。
 */
public final class GroupSeat {

    private final GroupInfo group;
    private final GroupMember member;
    private final AgentInfo executor;
    private final AgentInfo info;
    private final BundleAssets assets;

    private GroupSeat(GroupInfo group,
                      GroupMember member,
                      AgentInfo executor,
                      AgentInfo info,
                      BundleAssets assets) {
        this.group = Objects.requireNonNull(group, "group");
        this.member = Objects.requireNonNull(member, "member");
        this.executor = executor;
        this.info = Objects.requireNonNull(info, "info");
        this.assets = Objects.requireNonNull(assets, "assets");
    }

    /** 按群组 + 席位 id 解析完整 GroupSeat（配置 + 资源）。 */
    public static GroupSeat resolve(String groupId, String seatId) {
        GroupInfo group = getGroup(groupId);
        if (group == null) {
            return null;
        }
        GroupMember member = findMember(group, seatId);
        return of(group, member);
    }

    /** 由已有群组与席位配置构建运行时 GroupSeat（使用当前会话上下文解析 scope）。 */
    public static GroupSeat of(GroupInfo group, GroupMember member) {
        return of(group, member, RequestCtx.currentSessionId(), ContextHolder.getAgentName());
    }

    /** 由已有群组与席位配置构建运行时 GroupSeat。 */
    public static GroupSeat of(GroupInfo group, GroupMember member, String sessionId, String agentName) {
        if (group == null || member == null) {
            return null;
        }
        GroupMemberResolved resolved = GroupMemberResolver.resolve(member);
        AgentInfo executor = resolved != null ? resolved.agent() : null;
        AgentInfo info = GroupSeatScope.mergeSeatPolicy(executor, member);
        if (info == null) {
            return null;
        }

        List<BundleRef> roots = GroupSeatScope.resolveBundleRoots(member, sessionId, agentName);
        BundleAssets assets = RuntimeAssetsLoader.resolve(info, roots);
        return new GroupSeat(group, member, executor, info, assets);
    }

    /** 当前会话绑定的运行时 GroupSeat（群组会话 + 当前 agentName 对应席位）。 */
    public static GroupSeat current() {
        String sessionId = RequestCtx.currentSessionId();
        String agentName = ContextHolder.getAgentName();
        GroupInfo group = GroupSeatScope.findBoundGroup(sessionId);
        if (group == null) {
            return null;
        }
        GroupMember seat = GroupSeatScope.findSeat(sessionId, agentName);
        if (seat == null) {
            return null;
        }
        return of(group, seat, sessionId, agentName);
    }

    /** 按群组 id 获取群组配置 — 委托 {@link GroupRegistry}。 */
    public static GroupInfo getGroup(String groupId) {
        return GroupRegistry.get(groupId);
    }

    /** 按群组 + 席位 id 获取席位配置。 */
    public static GroupMember get(String groupId, String seatId) {
        GroupInfo group = getGroup(groupId);
        return group != null ? findMember(group, seatId) : null;
    }

    public String groupId() {
        return group.getId();
    }

    public String seatId() {
        return member.getId();
    }

    public GroupInfo group() {
        return group;
    }

    public GroupMember member() {
        return member;
    }

    /** 底层 agent/avatar 原始配置（未合并 seat policy）。 */
    public AgentInfo executor() {
        return executor;
    }

    /** seat policy 合并后的有效配置 — model/prompt/SOUL 来自 executor，skills/mcp/tools 来自 seat overlay。 */
    public AgentInfo info() {
        return info;
    }

    /** 成员池 + 群组池经合并 policy 裁剪的有效资源。 */
    public BundleAssets assets() {
        return assets;
    }

    private static GroupMember findMember(GroupInfo group, String seatId) {
        if (seatId == null || seatId.isBlank()) {
            return null;
        }
        GroupMember member = group.findMember(seatId);
        if (member != null) {
            return member;
        }
        if (group.isCoordinatorAgent(seatId)) {
            return group.getCoordinatorSeat();
        }
        return null;
    }
}
