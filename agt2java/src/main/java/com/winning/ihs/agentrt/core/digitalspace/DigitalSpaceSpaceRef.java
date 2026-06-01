package com.winning.ihs.agentrt.core.digitalspace;

import java.nio.file.Path;

/** 运行时数字空间引用 — materialsRoot 为 LLM 可读用户资料根。 */
public record DigitalSpaceSpaceRef(
        SpaceType type,
        String runtimeId,
        Path materialsRoot,
        String agentDirId,
        String avatarDir,
        String ownerUserId
) {
    public enum SpaceType {
        AGENT,
        AVATAR
    }
}
