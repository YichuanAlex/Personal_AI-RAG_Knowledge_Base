package com.winning.ihs.agentrt.asset.agent;

import com.winning.ihs.agentrt.asset.avatar.Avatar;
import com.winning.ihs.agentrt.asset.bundle.BundleAssets;
import com.winning.ihs.agentrt.asset.bundle.RuntimeAssetsLoader;
import com.winning.ihs.agentrt.tools.base.ContextHolder;

import java.util.Map;
import java.util.Objects;

/**
 * Agent 运行时聚合 — 定义「一个 Agent 是什么」：
 *
 * <ul>
 *   <li>{@link #info()} — 配置与 policy（{@link AgentInfo}）</li>
 *   <li>{@link #assets()} — system + agent bundle 合并后经 policy 裁剪的有效资源</li>
 * </ul>
 *
 * <p>对外获取运行时视图请优先使用 {@link AgentService}（返回完整 {@link Agent}）；
 * 静态 {@link #get}/{@link #list}/{@link #defaultAgent} 仍对齐 TS，仅返回 {@link AgentInfo} catalog。
 * 数字分身请使用 {@link com.winning.ihs.agentrt.asset.avatar.Avatar}；
 * 群组席位请使用 {@link com.winning.ihs.agentrt.asset.group.GroupSeat}。
 */
public final class Agent {

    private final AgentInfo info;
    private final BundleAssets assets;

    private Agent(AgentInfo info, BundleAssets assets) {
        this.info = Objects.requireNonNull(info, "info");
        this.assets = Objects.requireNonNull(assets, "assets");
    }

    /** 按名称解析完整 Agent（配置 + 资源）。 */
    public static Agent resolve(String name) {
        AgentInfo info = AgentRegistry.get(name);
        if (info == null) {
            return null;
        }
        return of(info);
    }

    /** 由已有 {@link AgentInfo} 构建运行时 Agent。 */
    public static Agent of(AgentInfo info) {
        if (info == null) {
            return null;
        }
        return new Agent(info, RuntimeAssetsLoader.resolveFor(info));
    }

    /** 当前会话绑定的运行时 Agent（来自 {@link ContextHolder}），无 agent 时为 null。 */
    public static Agent current() {
        Avatar avatar = Avatar.current();
        if (avatar != null) {
            return of(avatar.info());
        }
        String name = ContextHolder.getAgentName();
        if (name == null || name.isBlank()) {
            return null;
        }
        return resolve(name.trim());
    }

    /** 根据名称获取智能体配置 — 对应 TS Agent.get(name)。 */
    public static AgentInfo get(String name) {
        return AgentRegistry.get(name);
    }

    /** 列出所有已注册的智能体 — 对应 TS Agent.list()。 */
    public static Map<String, AgentInfo> list() {
        return AgentRegistry.list();
    }

    /** 获取默认智能体 — 对应 TS Agent.defaultAgent。 */
    public static AgentInfo defaultAgent() {
        return AgentRegistry.defaultAgent();
    }

    /** 通过 LLM 动态生成新智能体配置 — 对应 TS Agent.generate()。 */
    public static AgentInfo generate(String description) {
        if (AgentGenerator.INSTANCE != null) {
            return AgentGenerator.INSTANCE.generate(description);
        }
        return AgentInfo.builder()
                .name("generated_" + System.currentTimeMillis())
                .description(description)
                .mode("subagent")
                .prompt("You are a specialized agent. " + description)
                .options(Map.of())
                .build();
    }

    public String name() {
        return info.getName();
    }

    public AgentInfo info() {
        return info;
    }

    /** system + agent bundle 合并后经 policy 裁剪的有效资源。 */
    public BundleAssets assets() {
        return assets;
    }
}
