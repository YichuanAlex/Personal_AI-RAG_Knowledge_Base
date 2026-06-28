package com.winning.ihs.agentrt.asset.avatar;

import com.winning.ihs.agentrt.asset.agent.Agent;
import com.winning.ihs.agentrt.asset.agent.AgentInfo;
import com.winning.ihs.agentrt.asset.bundle.BundleAssets;
import com.winning.ihs.agentrt.asset.group.GroupSeat;
import com.winning.ihs.agentrt.asset.group.GroupSeatScope;
import com.winning.ihs.agentrt.asset.bundle.RuntimeAssetsLoader;
import com.winning.ihs.agentrt.base.server.RequestCtx;
import com.winning.ihs.agentrt.tools.base.ContextHolder;

import java.util.List;
import java.util.Objects;

/**
 * Avatar 运行时聚合 — 定义「一个数字分身是什么」：
 *
 * <ul>
 *   <li>{@link #info()} — 配置与 policy（{@link AvatarInfo}）</li>
 *   <li>{@link #assets()} — system + shared + avatar bundle 合并后经 policy 裁剪的有效资源</li>
 * </ul>
 *
 * <p>静态 {@link #get}/{@link #list} 仅返回 {@link AvatarInfo}；
 * 需要完整运行时视图时使用 {@link #resolve(String, String)}、{@link #of(AvatarInfo)} 或 {@link #current()}。
 */
public final class Avatar {

    private final AvatarInfo info;
    private final BundleAssets assets;

    private Avatar(AvatarInfo info, BundleAssets assets) {
        this.info = Objects.requireNonNull(info, "info");
        this.assets = Objects.requireNonNull(assets, "assets");
    }

    /** 按用户 + 实例 ID 解析完整 Avatar（配置 + 资源）。 */
    public static Avatar resolve(String userId, String instanceId) {
        return of(get(userId, instanceId));
    }

    /** 由已有 {@link AvatarInfo} 构建运行时 Avatar。 */
    public static Avatar of(AvatarInfo info) {
        if (info == null) {
            return null;
        }
        return new Avatar(info, RuntimeAssetsLoader.resolveFor(info));
    }

    /** 当前会话绑定的运行时 Avatar（分身 workspace 会话 + 当前 userId/agentName）。 */
    public static Avatar current() {
        if (!AvatarInfo.isAvatarSession()) {
            return null;
        }
        String userId = RequestCtx.currentUserId();
        String instanceId = ContextHolder.getAgentName();
        if (userId == null || userId.isBlank() || instanceId == null || instanceId.isBlank()) {
            return null;
        }
        return resolve(userId.trim(), instanceId.trim());
    }

    /** 按用户 + 实例 ID 获取分身配置 — 委托 {@link AvatarRegistry}。 */
    public static AvatarInfo get(String userId, String instanceId) {
        return AvatarRegistry.get(userId, instanceId);
    }

    /** 按 instance_id 全局查找已加载分身（不依赖 userId）— 委托 {@link AvatarRegistry}。 */
    public static AvatarInfo getByInstanceIdIfLoaded(String instanceId) {
        return AvatarRegistry.getByInstanceIdIfLoaded(instanceId);
    }

    /** 列出某用户全部分身配置 — 委托 {@link AvatarRegistry}。 */
    public static List<AvatarInfo> list(String userId) {
        return AvatarRegistry.list(userId);
    }

    /** 当前会话的有效资源（群组席位优先，其次分身、agent、scope）。 */
    public static BundleAssets currentAssets() {
        GroupSeat seat = GroupSeat.current();
        if (seat != null) {
            return seat.assets();
        }
        return currentAssetsWithoutGroup();
    }

    /** 当前会话 scope 合并快照（未 policy 裁剪，供缓存/溯源）。 */
    public static BundleAssets currentMergedAssets() {
        GroupSeat seat = GroupSeat.current();
        if (seat != null) {
            return RuntimeAssetsLoader.loadMerged(
                    GroupSeatScope.resolveBundleRoots(
                            seat.member(),
                            RequestCtx.currentSessionId(),
                            ContextHolder.getAgentName()));
        }
        return currentMergedAssetsWithoutGroup();
    }

    /** 当前会话绑定的有效配置（seat policy 已合并，或分身/agent）。 */
    public static AgentInfo currentInfo() {
        GroupSeat seat = GroupSeat.current();
        if (seat != null) {
            return seat.info();
        }
        return currentInfoWithoutGroup();
    }

    static BundleAssets currentAssetsWithoutGroup() {
        Avatar avatar = Avatar.current();
        if (avatar != null) {
            return avatar.assets();
        }
        Agent agent = Agent.current();
        if (agent != null) {
            return agent.assets();
        }
        return RuntimeAssetsLoader.loadMergedForCurrentRequest();
    }

    static BundleAssets currentMergedAssetsWithoutGroup() {
        Avatar avatar = Avatar.current();
        if (avatar != null) {
            return RuntimeAssetsLoader.loadMergedFor(avatar.info());
        }
        Agent agent = Agent.current();
        if (agent != null) {
            return RuntimeAssetsLoader.loadMergedFor(agent.info());
        }
        return RuntimeAssetsLoader.loadMergedForCurrentRequest();
    }

    static AgentInfo currentInfoWithoutGroup() {
        Avatar avatar = Avatar.current();
        if (avatar != null) {
            return avatar.info();
        }
        Agent agent = Agent.current();
        return agent != null ? agent.info() : null;
    }

    /** 由 {@link AgentInfo} 解析有效资源 — 分身走 Avatar，普通 agent 走 Agent。 */
    public static BundleAssets assetsFor(AgentInfo info) {
        if (info == null) {
            return BundleAssets.empty("empty");
        }
        AvatarInfo avatarInfo = info instanceof AvatarInfo ai ? ai : AvatarInfo.fromAgentInfo(info);
        if (avatarInfo != null) {
            return of(avatarInfo).assets();
        }
        return Agent.of(info).assets();
    }

    public String userId() {
        return info.getUserId();
    }

    public String instanceId() {
        if (info.getInstanceId() != null && !info.getInstanceId().isBlank()) {
            return info.getInstanceId();
        }
        return info.getName();
    }

    public String name() {
        return info.getName();
    }

    public String displayName() {
        return AvatarInfo.displayName(info);
    }

    public String workspaceRoot() {
        return info.getWorkspaceRoot();
    }

    public AvatarInfo info() {
        return info;
    }

    /** system + shared + avatar bundle 合并后经 policy 裁剪的有效资源。 */
    public BundleAssets assets() {
        return assets;
    }
}
