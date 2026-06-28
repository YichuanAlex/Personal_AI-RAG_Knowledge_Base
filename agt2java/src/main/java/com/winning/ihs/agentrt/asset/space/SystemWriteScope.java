package com.winning.ihs.agentrt.asset.space;

import com.winning.ihs.agentrt.asset.agent.AgentInfo;
import com.winning.ihs.agentrt.asset.agent.AgentRegistry;
import com.winning.ihs.agentrt.asset.avatar.AvatarInfo;
import com.winning.ihs.agentrt.asset.avatar.AvatarRegistry;
import com.winning.ihs.agentrt.asset.bundle.BundleAssetType;
import com.winning.ihs.agentrt.core.config.AgentRTProp;
import com.winning.ihs.agentrt.tools.base.ContextHolder;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.LinkedHashSet;
import java.util.Set;

/**
 * 当前调用方（普通 dgspace 智能体/分身）的 .agent bundle 写作用域。
 *
 * <p>解析调用方对应的 .agent 根，限定可写子目录为 {@link BundleAssetType} 的资源目录；
 * 路径校验绕过 {@code DgSpacePathGuard} 的 .agent 禁入段 —— 本作用域就是授权在 .agent 资源子目录内写入。
 *
 * <p>内置 fullAccess 智能体（build/plan/ask）没有自己的 .agent bundle，{@link #current()} 返回 null。
 * 越界（不在资源子目录内、跨出 .agent）路径一律拒绝。
 */
public final class SystemWriteScope {

    private final Path bundleRoot;
    private final String ownerLabel;

    private SystemWriteScope(Path bundleRoot, String ownerLabel) {
        this.bundleRoot = bundleRoot.toAbsolutePath().normalize();
        this.ownerLabel = ownerLabel;
    }

    public Path bundleRoot() {
        return bundleRoot;
    }

    public String ownerLabel() {
        return ownerLabel;
    }

    /** 允许写入的资源子目录名（对齐 BundleAssetType）。 */
    private static Set<String> allowedSubDirs() {
        Set<String> dirs = new LinkedHashSet<>();
        for (BundleAssetType t : BundleAssetType.values()) {
            dirs.add(t.dirName());
        }
        return dirs;
    }

    /**
     * 当前调用方的写作用域；非 dgspace 智能体/分身、内置 fullAccess、或 .agent 不存在时返回 null。
     */
    public static SystemWriteScope current() {
        String agentName = ContextHolder.getAgentName();
        if (agentName == null || agentName.isBlank()) {
            return null;
        }
        AgentInfo info;
        try {
            info = AgentRegistry.get(agentName.trim());
        } catch (Exception ignored) {
            info = null;
        }
        // 分身不在 AgentRegistry（仅含内置与 dgspace agents/ 仓），回退查 AvatarRegistry：
        // 按已缓存用户遍历 instanceId/name 匹配，命中即拿到带 avatarDir 的 AvatarInfo。
        if (info == null) {
            String name = agentName.trim();
            for (String uid : AvatarRegistry.snapshotCachedUserIds()) {
                AvatarInfo av = AvatarRegistry.getIfPresent(uid, name);
                if (av != null) {
                    info = av;
                    break;
                }
            }
        }
        if (info == null || info.isFullAccess()) {
            return null;
        }
        AgentRTProp props = AgentRTProp.INSTANCE;
        if (props == null || !DgspaceService.isEnabled()) {
            return null;
        }

        if (AvatarInfo.isAvatar(info)) {
            AvatarInfo avatar = AvatarInfo.fromAgentInfo(info);
            if (avatar == null) {
                return null;
            }
            String userId = avatar.getUserId();
            String avatarDir = avatar.getAvatarDir() != null && !avatar.getAvatarDir().isBlank()
                    ? avatar.getAvatarDir()
                    : avatar.getInstanceId();
            if (avatarDir == null || avatarDir.isBlank()) {
                return null;
            }
            Path userRepo = DgSpacePaths.doppelUserRepo(props, userId);
            Path dotAgent = DgSpacePaths.avatarDotAgentDir(userRepo, avatarDir);
            if (!Files.isDirectory(dotAgent)) {
                return null;
            }
            return new SystemWriteScope(dotAgent,
                    "avatar:" + (userId == null || userId.isBlank() ? "_" : userId) + "/" + avatarDir);
        }

        String agentId = info.getName();
        if (agentId == null || agentId.isBlank()) {
            return null;
        }
        Path dotAgent = DgSpacePaths.agentDotAgentDir(props, agentId);
        if (!Files.isDirectory(dotAgent)) {
            return null;
        }
        return new SystemWriteScope(dotAgent, "agent:" + agentId);
    }

    /**
     * 解析相对路径为 .agent 内绝对路径，并校验落在允许的资源子目录内。
     *
     * @param relPath 相对 .agent 根的路径（如 {@code skills/my-skill/SKILL.md}）
     * @throws IllegalArgumentException 路径为空、越界、或不在资源子目录内
     */
    public Path resolve(String relPath) {
        if (relPath == null || relPath.isBlank()) {
            throw new IllegalArgumentException("路径为空");
        }
        Path normalized = bundleRoot.resolve(relPath).normalize().toAbsolutePath();
        if (!normalized.startsWith(bundleRoot)) {
            throw new IllegalArgumentException("路径越界（不在 .agent 内）: " + relPath);
        }
        Path relToRoot = bundleRoot.relativize(normalized);
        if (relToRoot.getNameCount() == 0) {
            throw new IllegalArgumentException("不允许直接操作 .agent 根");
        }
        String first = relToRoot.getName(0).toString();
        if (!allowedSubDirs().contains(first)) {
            throw new IllegalArgumentException(
                    "不允许操作 .agent/" + first + "（仅允许资源子目录: " + allowedSubDirs() + "）");
        }
        return normalized;
    }

    /** 返回允许的资源子目录名集合（供 list 等操作展示）。 */
    public Set<String> allowedSubDirNames() {
        return allowedSubDirs();
    }
}
