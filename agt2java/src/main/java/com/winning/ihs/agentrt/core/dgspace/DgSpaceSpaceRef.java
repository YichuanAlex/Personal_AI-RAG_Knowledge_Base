package com.winning.ihs.agentrt.core.dgspace;

import java.nio.file.Path;

/**
 * 运行时数字空间引用 — 绑定到 {@link com.winning.ihs.agentrt.base.server.RequestCtx}，
 * 供 fs 护栏、MCP 注册与 system prompt 使用。
 * <p>
 * {@link #materialsRoot()} 即智能体工作空间根：对模型只暴露为 {@code <env>.cwd}（见
 * {@link com.winning.ihs.agentrt.chat.prompt.EnvPromptBuilder}），由
 * {@link DgSpaceRuntimeBinder} 同步到 {@link com.winning.ihs.agentrt.core.project.InstanceContext}；
 * fs 工具（read/list/grep/glob/write/edit）的读写边界亦以此为准。
 * <p>
 * 与会话目录 {@link com.winning.ihs.agentrt.base.server.RequestCtx#sessionDirectory()}（如前端 wspace）
 * 分离：绑定数字空间后工作空间切到 materialsRoot，sessionDirectory 仍保留供 UI/消息元数据使用。
 */
public record DgSpaceSpaceRef(
        /** 空间类型：应用智能体或用户分身。 */
        SpaceType type,
        /** 运行时标识：agent 为应用名，avatar 为 instanceId。 */
        String runtimeId,
        /**
         * 用户资料根 / LLM 工作空间（prompt 中统一称 cwd）。
         * 已解析的绝对路径，fs 工具读写边界以此为准。
         */
        Path materialsRoot,
        /**
         * agents 仓下的目录名（如 {@code mdtms}），非完整路径。
         * 用于 bundle/DB 等作用域解析；avatar 场景为 null。
         * 与 {@link #materialsRoot} 的关系：默认 {@code materialsRoot = agents/{agentDirId}/}。
         */
        String agentDirId,
        /**
         * doppel 仓下的分身目录名（如 {@code avatar-a}），非完整路径。
         * 用于 bundle/DB 等作用域解析；agent 场景为 null。
         * 与 {@link #materialsRoot} 的关系：默认 {@code materialsRoot = doppel/{user}/{avatarDir}/}；
         * 二者指向同一逻辑工作空间，但前者是路径、后者是标识符。
         */
        String avatarDir,
        /** 分身所属用户 ID；agent 场景为 null。 */
        String ownerUserId
) {
    /** 数字空间类型。 */
    public enum SpaceType {
        /** 应用智能体（agents 仓）。 */
        AGENT,
        /** 用户分身（doppel 仓）。 */
        AVATAR
    }
}
